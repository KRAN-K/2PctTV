package com.euthopiar.core.debrid

import com.euthopiar.core.network.DohDns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Premiumize API client. API keys are sent only in the Authorization header.
 */
class PremiumizeClient(
    private val httpClient: OkHttpClient = DohDns.createOkHttpClient()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun getAccountInfo(apiKey: String): Result<PremiumizeAccountResponse> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext Result.failure(IllegalArgumentException("Empty API key"))
        try {
            val request = Request.Builder()
                .url("https://www.premiumize.me/api/account/info")
                .header("Authorization", "Bearer $apiKey")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    Result.failure(IOException("Premiumize account check failed: HTTP ${response.code}"))
                } else {
                    val account = json.decodeFromString<PremiumizeAccountResponse>(raw)
                    if (!account.status.equals("success", ignoreCase = true)) {
                        Result.failure(IOException("Premiumize rejected the API key"))
                    } else Result.success(account)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun resolveDirectDownload(apiKey: String, source: String): Result<PremiumizeDirectDownloadItem> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext Result.failure(IllegalArgumentException("Empty API key"))
        if (source.isBlank()) return@withContext Result.failure(IllegalArgumentException("Source link is empty"))
        try {
            val form = FormBody.Builder().add("src", source).build()
            val request = Request.Builder()
                .url("https://www.premiumize.me/api/transfer/directdl")
                .header("Authorization", "Bearer $apiKey")
                .post(form)
                .build()
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    Result.failure(IOException("Premiumize direct download failed: HTTP ${response.code}"))
                } else {
                    val parsed = json.decodeFromString<PremiumizeDirectDownloadResponse>(raw)
                    val videos = parsed.content.filter { item ->
                        item.link.isNotBlank() && listOf(".mp4", ".mkv", ".m4v", ".mov", ".webm", ".avi", ".ts", ".m3u8")
                            .any { item.path.substringBefore("?").endsWith(it, ignoreCase = true) }
                    }
                    val selected = (videos.ifEmpty { parsed.content.filter { it.link.isNotBlank() } })
                        .maxByOrNull { it.size }
                    if (!parsed.status.equals("success", ignoreCase = true) || selected == null) {
                        Result.failure(IOException(parsed.message.ifBlank { "Premiumize returned no playable download link" }))
                    } else Result.success(selected)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
