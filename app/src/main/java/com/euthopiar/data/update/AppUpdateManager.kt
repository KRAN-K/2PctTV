package com.euthopiar.data.update

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.euthopiar.core.network.DohDns
import com.euthopiar.data.preferences.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object AppUpdateConfig {
    const val GITHUB_OWNER = "KRAN-K"
    const val GITHUB_REPO = "2PctTV"
    const val GITHUB_REPO_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO"
    const val GITHUB_RELEASES_URL = "$GITHUB_REPO_URL/releases"
    const val GITHUB_LATEST_API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val GITHUB_ALL_RELEASES_API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases"
}

/**
 * One-shot marker used only when an APK installer is launched from an in-app update.
 * The profile picker is skipped only if Android later starts the app at the exact
 * version that was being installed. A cancelled/failed install therefore cannot
 * leave a permanent profile-picker bypass.
 */
object UpdateInstallHandoff {
    private const val PREFS_NAME = "2pct_update_install_handoff"
    private const val KEY_TARGET_VERSION = "target_version"

    fun record(context: android.content.Context, targetVersion: String?) {
        val editor = context.applicationContext
            .getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
            .edit()
        if (targetVersion.isNullOrBlank()) {
            editor.remove(KEY_TARGET_VERSION).commit()
        } else {
            editor.putString(KEY_TARGET_VERSION, targetVersion).commit()
        }
    }

    fun consumeIfInstalled(context: android.content.Context, installedVersion: String): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
        val targetVersion = prefs.getString(KEY_TARGET_VERSION, null) ?: return false
        // Always consume the marker. If the installer was cancelled, the old version
        // remains installed and the normal profile picker must appear on next launch.
        prefs.edit().remove(KEY_TARGET_VERSION).commit()
        return targetVersion == installedVersion
    }
}

@Immutable
data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseTitle: String,
    val changelog: String,
    val publishedAt: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long = 0L,
    val isPrerelease: Boolean = false,
    val apkSha256Url: String? = null
)

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpdateAvailable(val release: ReleaseInfo, val currentVersion: String) : UpdateCheckState
    data class UpToDate(val currentVersion: String, val latestRelease: ReleaseInfo? = null) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}

sealed interface ApkDownloadState {
    data object Idle : ApkDownloadState
    data class Downloading(val progressFraction: Float, val downloadedBytes: Long, val totalBytes: Long) : ApkDownloadState
    data class ReadyToInstall(val apkFile: File) : ApkDownloadState
    data class Error(val message: String) : ApkDownloadState
    data class SavedToDownloads(val displayName: String) : ApkDownloadState
}

private data class ParsedAppVersion(
    val core: List<Int>,
    val prerelease: List<String>
)

private fun parseAppVersion(raw: String): ParsedAppVersion? {
    val suppliedValue = raw.trim().removePrefix("v").removePrefix("V")
    if (suppliedValue.isBlank() || suppliedValue.any(Char::isWhitespace)) return null

    // Older 2%TV builds exposed versions such as "1.737" for the
    // three-part release "1.7.37". Interpret only this known legacy
    // 1.7xx shape; leave ordinary two-part versions untouched.
    val legacyParts = suppliedValue.split(".")
    val value = if (legacyParts.size == 2 && legacyParts[0] == "1" &&
        legacyParts[1].length == 3 && legacyParts[1].startsWith("7") &&
        legacyParts[1].all(Char::isDigit)) {
        "1.7.${legacyParts[1].drop(1)}"
    } else suppliedValue
    if (value.count { it == '+' } > 1) return null
    val hasBuildMetadata = '+' in value
    val buildMetadata = value.substringAfter('+', missingDelimiterValue = "")
    if (hasBuildMetadata && buildMetadata.split(".").any { identifier ->
            identifier.isEmpty() || identifier.any { ch -> !ch.isLetterOrDigit() && ch != '-' }
        }
    ) return null
    val withoutBuild = value.substringBefore("+")
    val coreAndPrerelease = withoutBuild.split("-", limit = 2)
    val coreText = coreAndPrerelease.first()
    val coreTokens = coreText.split(".")
    if (coreTokens.isEmpty() || coreTokens.any { it.isEmpty() || it.any { ch -> !ch.isDigit() } }) return null
    val core = coreTokens.map { it.toIntOrNull() ?: return null }

    val prerelease = if (coreAndPrerelease.size == 1) {
        emptyList()
    } else {
        coreAndPrerelease[1].split(".").also { identifiers ->
            if (identifiers.any { id -> id.isEmpty() || id.any { ch -> !ch.isLetterOrDigit() && ch != '-' } }) {
                return null
            }
        }
    }
    return ParsedAppVersion(
        core,
        if (prerelease.size == 1 && prerelease.single().equals("stable", ignoreCase = true)) emptyList()
        else prerelease
    )
}

private fun comparePrereleaseIdentifiers(current: List<String>, remote: List<String>): Int {
    val count = minOf(current.size, remote.size)
    for (index in 0 until count) {
        val left = current[index]
        val right = remote[index]
        val leftNumeric = left.all(Char::isDigit)
        val rightNumeric = right.all(Char::isDigit)
        val comparison = when {
            leftNumeric && rightNumeric -> {
                val normalizedLeft = left.trimStart('0').ifEmpty { "0" }
                val normalizedRight = right.trimStart('0').ifEmpty { "0" }
                compareValues(normalizedLeft.length, normalizedRight.length).takeIf { it != 0 }
                    ?: normalizedLeft.compareTo(normalizedRight)
            }
            leftNumeric -> -1
            rightNumeric -> 1
            else -> left.compareTo(right)
        }
        if (comparison != 0) return comparison
    }
    return compareValues(current.size, remote.size)
}

/** Strict numeric version comparison: malformed tags never become false positives. */
fun isRemoteVersionNewer(currentVersion: String, remoteTag: String): Boolean {
    val current = parseAppVersion(currentVersion) ?: return false
    val remote = parseAppVersion(remoteTag) ?: return false

    val maxCoreLength = maxOf(current.core.size, remote.core.size)
    for (index in 0 until maxCoreLength) {
        val currentPart = current.core.getOrElse(index) { 0 }
        val remotePart = remote.core.getOrElse(index) { 0 }
        if (remotePart > currentPart) return true
        if (remotePart < currentPart) return false
    }

    if (current.prerelease.isEmpty()) return false
    if (remote.prerelease.isEmpty()) return true
    return comparePrereleaseIdentifiers(current.prerelease, remote.prerelease) < 0
}

class AppUpdateManager private constructor(private val context: Context) {

    private val preferencesRepository = PreferencesRepository.getInstance(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _updateState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val updateState: StateFlow<UpdateCheckState> = _updateState.asStateFlow()

    private val _downloadState = MutableStateFlow<ApkDownloadState>(ApkDownloadState.Idle)
    val downloadState: StateFlow<ApkDownloadState> = _downloadState.asStateFlow()

    private val _bannerDismissedForSession = MutableStateFlow(false)
    val bannerDismissedForSession: StateFlow<Boolean> = _bannerDismissedForSession.asStateFlow()

    private val _autoPopupShownForSession = MutableStateFlow(false)
    val autoPopupShownForSession: StateFlow<Boolean> = _autoPopupShownForSession.asStateFlow()

    fun getCurrentVersionName(): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
        } catch (_: Exception) {
            "1.0.0"
        }
    }

    private val checkLock = Any()
    private var check: Job? = null

    /**
     * Waits for the check to end. The check itself belongs to the app, not to the page that asked: when
     * that page closes it still finishes, so the state never stays at "Checking". Several pages share one.
     */
    suspend fun checkForUpdates(forceManual: Boolean = false) {
        val running = synchronized(checkLock) {
            check?.takeIf { it.isActive } ?: run {
                _updateState.value = UpdateCheckState.Checking
                scope.launch(Dispatchers.IO) { runCheck(forceManual) }.also { check = it }
            }
        }
        running.join()
    }

    private suspend fun runCheck(forceManual: Boolean) {
        val currentVersion = getCurrentVersionName()

        withContext(Dispatchers.IO) {
            try {
                val includePrereleases = preferencesRepository.includePrereleases.first()
                val client = DohDns.sharedBaseClient

                var releaseJson: JSONObject? = null

                if (!includePrereleases) {
                    val request = Request.Builder()
                        .url(AppUpdateConfig.GITHUB_LATEST_API_URL)
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", "2PercentTV-Android")
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            val body = response.body?.string()
                            if (!body.isNullOrBlank()) {
                                releaseJson = JSONObject(body)
                            }
                        } else if (response.code != 404) {
                            throw IOException("GitHub update check failed (HTTP ${response.code})")
                        }
                    }
                }

                // If latest release was not found (404, or prereleases requested), query all releases
                if (releaseJson == null) {
                    val request = Request.Builder()
                        .url(AppUpdateConfig.GITHUB_ALL_RELEASES_API_URL)
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", "2PercentTV-Android")
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            val body = response.body?.string()
                            if (!body.isNullOrBlank()) {
                                val array = JSONArray(body)
                                for (i in 0 until array.length()) {
                                    val obj = array.getJSONObject(i)
                                    if (obj.optBoolean("draft", false)) continue
                                    val isPre = obj.optBoolean("prerelease", false)
                                    if (includePrereleases || !isPre) {
                                        releaseJson = obj
                                        break
                                    }
                                }
                            }
                        } else if (response.code != 404) {
                            throw IOException("GitHub releases request failed (HTTP ${response.code})")
                        }
                    }
                }

                preferencesRepository.setLastUpdateCheckTimestamp(System.currentTimeMillis())

                if (releaseJson == null) {
                    _updateState.value = UpdateCheckState.UpToDate(currentVersion, null)
                    return@withContext
                }

                val release = parseReleaseInfo(releaseJson)
                if (isRemoteVersionNewer(currentVersion, release.tagName)) {
                    _updateState.value = UpdateCheckState.UpdateAvailable(release, currentVersion)
                } else {
                    _updateState.value = UpdateCheckState.UpToDate(currentVersion, release)
                }
            } catch (e: Exception) {
                val detail = e.message ?: "Unknown network or GitHub error"
                val prefix = if (forceManual) "Update check failed" else "Automatic update check failed"
                _updateState.value = UpdateCheckState.Error("$prefix: $detail")
            }
        }
    }

    private fun parseReleaseInfo(json: JSONObject): ReleaseInfo {
        val tagName = json.optString("tag_name", "").trim()
        if (tagName.isBlank() || parseAppVersion(tagName) == null) {
            throw IOException("GitHub returned an invalid release version")
        }
        val versionName = tagName.removePrefix("v").removePrefix("V")
        val releaseTitle = json.optString("name", "").ifBlank { tagName }
        val changelog = json.optString("body", "").ifBlank { "Bug fixes and performance improvements." }
        val rawPublishedAt = json.optString("published_at", "")
        val publishedAt = formatPublishedDate(rawPublishedAt)
        val htmlUrl = json.optString("html_url", AppUpdateConfig.GITHUB_RELEASES_URL)
        val isPrerelease = json.optBoolean("prerelease", false)

        var apkDownloadUrl: String? = null
        var apkSizeBytes = 0L
        var apkSha256Url: String? = null

        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                val assetName = asset.optString("name", "")
                // Never select an arbitrary APK when a release contains multiple
                // variants. Accept only the established 2%TV release asset names.
                val isExpectedApk = assetName == "2.TV-$versionName.apk" ||
                    assetName == "2%TV-$versionName.apk"
                if (isExpectedApk && apkDownloadUrl == null) {
                    apkDownloadUrl = asset.optString("browser_download_url", null)
                    apkSizeBytes = asset.optLong("size", 0L)
                }
                if (assetName == "2pct-tv-$versionName.apk.sha256") {
                    apkSha256Url = asset.optString("browser_download_url", null)
                }
            }
        }

        if (apkDownloadUrl.isNullOrBlank() || apkSizeBytes <= 0L) {
            throw IOException("Release $tagName does not contain a valid 2%TV APK asset")
        }

        return ReleaseInfo(
            tagName = tagName,
            versionName = versionName,
            releaseTitle = releaseTitle,
            changelog = changelog,
            publishedAt = publishedAt,
            htmlUrl = htmlUrl,
            apkDownloadUrl = apkDownloadUrl,
            apkSizeBytes = apkSizeBytes,
            isPrerelease = isPrerelease,
            apkSha256Url = apkSha256Url
        )
    }

    private fun formatPublishedDate(isoStr: String): String {
        if (isoStr.isBlank()) return "Recently"
        return try {
            val instant = Instant.parse(isoStr)
            val zdt = instant.atZone(ZoneId.systemDefault())
            DateTimeFormatter.ofPattern("MMM dd, yyyy", Locale.US).format(zdt)
        } catch (_: Exception) {
            isoStr.substringBefore("T")
        }
    }

    /**
     * Verify release APK bytes against the SHA-256 sidecar published alongside
     * current releases. Older releases without a sidecar remain supported.
     */
    private fun verifyReleaseChecksum(
        apkInput: java.io.InputStream,
        checksumUrl: String?,
        downloadClient: okhttp3.OkHttpClient
    ) {
        if (checksumUrl.isNullOrBlank()) return // Legacy release without a manifest.

        val checksumUri = Uri.parse(checksumUrl)
        if (checksumUri.scheme != "https" || checksumUri.host != "github.com" ||
            !checksumUri.path.orEmpty().contains("/releases/download/")) {
            throw IOException("GitHub provided an untrusted checksum link")
        }

        val checksumRequest = Request.Builder()
            .url(checksumUrl)
            .header("User-Agent", "2PercentTV-Android")
            .header("Accept", "text/plain, application/octet-stream")
            .build()
        val expected = downloadClient.newCall(checksumRequest).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Could not download the release checksum (HTTP ${response.code})")
            }
            val finalUrl = response.request.url
            if (!finalUrl.isHttps || finalUrl.host !in setOf(
                    "github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com"
                )) {
                throw IOException("GitHub redirected the checksum to an untrusted host")
            }
            val text = response.body?.string().orEmpty()
            Regex("(?i)\\b[0-9a-f]{64}\\b").find(text)?.value?.lowercase(Locale.US)
                ?: throw IOException("The release checksum manifest is invalid")
        }

        val digest = MessageDigest.getInstance("SHA-256")
        apkInput.use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actual = digest.digest().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        if (actual != expected) {
            throw IOException("APK SHA-256 verification failed. The download was rejected for safety.")
        }
    }

    fun downloadAndInstallUpdate(release: ReleaseInfo) {
        val downloadUrl = release.apkDownloadUrl
        if (downloadUrl.isNullOrBlank()) {
            openInBrowser(release.htmlUrl)
            return
        }

        scope.launch(Dispatchers.IO) {
            val apkFile = File(File(context.cacheDir, "updates"), "2%TV.apk")
            try {
                _downloadState.value = ApkDownloadState.Downloading(0f, 0L, release.apkSizeBytes)
                val updatesDir = apkFile.parentFile
                    ?: throw IOException("Could not create the update cache directory")
                if (!updatesDir.exists() && !updatesDir.mkdirs()) {
                    throw IOException("Could not create the update cache directory")
                }
                apkFile.delete()

                val sourceUri = Uri.parse(downloadUrl)
                if (sourceUri.scheme != "https" || sourceUri.host !in setOf(
                        "github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com"
                    )) {
                    throw IOException("GitHub provided an untrusted APK download link")
                }

                // Release assets redirect to GitHub's signed object-storage hosts. The
                // shared DoH client may intentionally disable redirects, so use a dedicated
                // client for this trusted, HTTPS-only download.
                val downloadClient = okhttp3.OkHttpClient.Builder()
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(90, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                val request = Request.Builder()
                    .url(downloadUrl)
                    .header("User-Agent", "2PercentTV-Android")
                    .header("Accept", "application/octet-stream")
                    .build()

                downloadClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("GitHub APK download failed (HTTP ${response.code})")
                    }
                    if (response.request.url.isHttps.not() || response.request.url.host !in setOf(
                            "github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com"
                        )) {
                        throw IOException("GitHub redirected the APK download to an untrusted host")
                    }
                    val body = response.body ?: throw IOException("GitHub returned an empty APK response")
                    val totalBytes = if (body.contentLength() > 0) body.contentLength() else release.apkSizeBytes
                    var downloadedBytes = 0L
                    body.byteStream().use { input ->
                        FileOutputStream(apkFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            var count: Int
                            var lastProgress = 0L
                            while (input.read(buffer).also { count = it } != -1) {
                                output.write(buffer, 0, count)
                                downloadedBytes += count
                                val now = System.currentTimeMillis()
                                if (now - lastProgress >= 120L || (totalBytes > 0L && downloadedBytes >= totalBytes)) {
                                    lastProgress = now
                                    val fraction = if (totalBytes > 0L) {
                                        (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
                                    } else 0f
                                    _downloadState.value = ApkDownloadState.Downloading(fraction, downloadedBytes, totalBytes)
                                }
                            }
                            output.flush()
                        }
                    }
                }

                if (apkFile.length() < 1_000_000L) {
                    throw IOException("Downloaded file is too small to be a valid APK")
                }
                if (release.apkSizeBytes > 0L && apkFile.length() != release.apkSizeBytes) {
                    throw IOException("APK download was incomplete. Expected ${release.apkSizeBytes} bytes, received ${apkFile.length()}")
                }
                val header = apkFile.inputStream().use { input ->
                    ByteArray(4).also { bytes ->
                        var offset = 0
                        while (offset < bytes.size) {
                            val count = input.read(bytes, offset, bytes.size - offset)
                            if (count < 0) break
                            offset += count
                        }
                    }
                }
                if (header.size < 4 || header[0] != 0x50.toByte() || header[1] != 0x4B.toByte()) {
                    throw IOException("GitHub did not return a valid APK file")
                }

                if (release.apkSha256Url != null) {
                    verifyReleaseChecksum(apkFile.inputStream(), release.apkSha256Url, downloadClient)
                }

                _downloadState.value = ApkDownloadState.ReadyToInstall(apkFile)
                withContext(Dispatchers.Main) {
                    triggerInstallApk(apkFile, release.htmlUrl, release.versionName)
                }
            } catch (e: Exception) {
                apkFile.delete()
                _downloadState.value = ApkDownloadState.Error(e.message ?: "Download failed")
            }
        }
    }

    /**
     * Downloads the release APK into the public Downloads collection without launching
     * the package installer. MediaStore handles scoped storage on Android 10+.
     */
    fun downloadApkToDownloads(release: ReleaseInfo) {
        val downloadUrl = release.apkDownloadUrl
        if (downloadUrl.isNullOrBlank()) {
            openInBrowser(release.htmlUrl)
            return
        }
        val sourceUri = Uri.parse(downloadUrl)
        if (sourceUri.scheme != "https" || sourceUri.host !in setOf(
                "github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com"
            )) {
            _downloadState.value = ApkDownloadState.Error("GitHub provided an untrusted APK download link")
            return
        }

        scope.launch(Dispatchers.IO) {
            var pendingUri: Uri? = null
            try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    _downloadState.value = ApkDownloadState.Error("Direct Downloads saving requires Android 10 or newer. Opening the APK link in your browser instead.")
                    withContext(Dispatchers.Main) { openInBrowser(downloadUrl) }
                    return@launch
                }
                val displayName = "2%TV.apk"
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/2%TV")
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                }
                val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                pendingUri = context.contentResolver.insert(collection, values)
                    ?: throw IllegalStateException("Android could not create the Downloads file")
                _downloadState.value = ApkDownloadState.Downloading(0f, 0L, release.apkSizeBytes)

                // GitHub release assets redirect to a signed objects.githubusercontent.com URL.
                // Use a dedicated redirect-following client so custom DNS/client policies cannot
                // leave the request at the redirect response instead of the APK bytes.
                val downloadClient = okhttp3.OkHttpClient.Builder()
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(90, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                val request = Request.Builder()
                    .url(downloadUrl)
                    .header("User-Agent", "2PercentTV-Android")
                    .header("Accept", "application/octet-stream")
                    .build()
                downloadClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("GitHub APK download failed (HTTP ${response.code})")
                    if (!response.request.url.isHttps || response.request.url.host !in setOf(
                            "github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com"
                        )) {
                        throw IOException("GitHub redirected the APK download to an untrusted host")
                    }
                    val body = response.body ?: throw IOException("Empty response body from GitHub")
                    val totalBytes = if (body.contentLength() > 0) body.contentLength() else release.apkSizeBytes
                    var downloadedBytes = 0L
                    val output = context.contentResolver.openOutputStream(pendingUri!!, "w")
                        ?: throw IOException("Could not open the Downloads file")
                    body.byteStream().use { input ->
                        output.use { stream ->
                            val buffer = ByteArray(16 * 1024)
                            var count: Int
                            var lastProgress = 0L
                            while (input.read(buffer).also { count = it } != -1) {
                                stream.write(buffer, 0, count)
                                downloadedBytes += count
                                val now = System.currentTimeMillis()
                                if (now - lastProgress >= 120L || (totalBytes > 0L && downloadedBytes >= totalBytes)) {
                                    lastProgress = now
                                    val fraction = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
                                    _downloadState.value = ApkDownloadState.Downloading(fraction, downloadedBytes, totalBytes)
                                }
                            }
                            stream.flush()
                        }
                    }
                }

                // Reject HTML/error pages or truncated responses before exposing a broken APK.
                val savedSize = pendingUri?.let { uri ->
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
                } ?: -1L
                if (savedSize < 1_000_000L) throw IOException("Downloaded file is too small to be a valid APK")
                val verifyStream = context.contentResolver.openInputStream(pendingUri!!)
                    ?: throw IOException("Could not verify the downloaded APK")
                val apkHeader = verifyStream.use { input -> ByteArray(4).also { buffer ->
                    var offset = 0
                    while (offset < buffer.size) {
                        val count = input.read(buffer, offset, buffer.size - offset)
                        if (count < 0) break
                        offset += count
                    }
                } }
                if (apkHeader.size < 4 || apkHeader[0] != 0x50.toByte() || apkHeader[1] != 0x4B.toByte()) {
                    throw IOException("GitHub did not return a valid APK file")
                }
                if (release.apkSizeBytes > 0L && savedSize != release.apkSizeBytes) {
                    throw IOException("APK download was incomplete. Expected ${release.apkSizeBytes} bytes, received $savedSize")
                }

                if (release.apkSha256Url != null) {
                    val checksumInput = context.contentResolver.openInputStream(pendingUri!!)
                        ?: throw IOException("Could not verify the downloaded APK checksum")
                    verifyReleaseChecksum(checksumInput, release.apkSha256Url, downloadClient)
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val complete = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                    context.contentResolver.update(pendingUri!!, complete, null, null)
                }
                _downloadState.value = ApkDownloadState.SavedToDownloads(displayName)
            } catch (e: Exception) {
                pendingUri?.let { try { context.contentResolver.delete(it, null, null) } catch (_: Exception) {} }
                _downloadState.value = ApkDownloadState.Error(e.message ?: "APK download failed")
            }
        }
    }

    /**
     * Validate the downloaded package before handing it to Android's installer.
     * This turns common package/signature failures into actionable messages.
     */
    private fun validateApkForInstall(apkFile: File): String? {
        if (!apkFile.exists() || apkFile.length() < 1_000_000L) {
            return "The downloaded APK is missing or incomplete. Download it again."
        }

        val signingFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val archiveInfo = context.packageManager.getPackageArchiveInfo(
            apkFile.absolutePath,
            signingFlags
        ) ?: return "Android could not read this APK. It may be damaged or invalid."

        if (archiveInfo.packageName != context.packageName) {
            return "This APK is for ${archiveInfo.packageName}, but this installation is ${context.packageName}. It cannot update this app."
        }

        val installedInfo = context.packageManager.getPackageInfo(
            context.packageName,
            signingFlags
        )
        val installedVersion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) installedInfo.longVersionCode else {
            @Suppress("DEPRECATION")
            installedInfo.versionCode.toLong()
        }
        val downloadedVersion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) archiveInfo.longVersionCode else {
            @Suppress("DEPRECATION")
            archiveInfo.versionCode.toLong()
        }
        if (downloadedVersion < installedVersion) {
            return "This APK is older than the installed version. Android will not install it as an update."
        }

        fun certificates(info: android.content.pm.PackageInfo): Set<String> {
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.signingInfo?.apkContentsSigners
            } else {
                @Suppress("DEPRECATION")
                info.signatures
            }
            return signatures.orEmpty().map { it.toCharsString() }.toSet()
        }

        val installedCertificates = certificates(installedInfo)
        val downloadedCertificates = certificates(archiveInfo)
        if (installedCertificates.isEmpty() || downloadedCertificates.isEmpty()) {
            return "Android could not verify the APK signing certificate. The update was stopped for safety."
        }
        if (installedCertificates != downloadedCertificates) {
            return "Android cannot update this installation because the APK was signed with a different certificate. Keep the installed app; do not uninstall it until we confirm the correct signing key."
        }
        return null
    }

    fun triggerInstallApk(apkFile: File, fallbackUrl: String, targetVersion: String? = null) {
        try {
            if (!apkFile.exists()) {
                _downloadState.value = ApkDownloadState.Error("The downloaded APK could not be found. Download it again.")
                return
            }

            validateApkForInstall(apkFile)?.let { message ->
                _downloadState.value = ApkDownloadState.Error(message)
                return
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (!context.packageManager.canRequestPackageInstalls()) {
                    val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(settingsIntent)
                    return
                }
            }

            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )

            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            // Persist only after validation and permission checks, immediately before
            // opening Android's installer. The marker is consumed on the next app start.
            UpdateInstallHandoff.record(context, targetVersion)
            context.startActivity(installIntent)
        } catch (e: Exception) {
            UpdateInstallHandoff.record(context, null)
            _downloadState.value = ApkDownloadState.Error(
                "Android could not start the package installer: ${e.message ?: e.javaClass.simpleName}. The APK is still available in the app's update cache; try again after checking install-permission settings."
            )
        }
    }

    fun openInBrowser(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }

    fun dismissBannerForSession() {
        _bannerDismissedForSession.value = true
    }

    fun markAutoPopupShownForSession() {
        _autoPopupShownForSession.value = true
    }

    fun skipVersion(versionName: String) {
        scope.launch {
            preferencesRepository.setSkippedUpdateVersion(versionName)
        }
    }

    fun resetDownloadState() {
        _downloadState.value = ApkDownloadState.Idle
    }

    companion object {
        @Volatile
        private var instance: AppUpdateManager? = null

        fun getInstance(context: Context): AppUpdateManager {
            return instance ?: synchronized(this) {
                instance ?: AppUpdateManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
