package com.euthopiar.ui.settings.pages

import android.app.ActivityManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.euthopiar.app.DevicePerformanceProfile
import com.euthopiar.data.profile.ProfileManager
import com.euthopiar.data.profile.ProfileType
import com.euthopiar.ui.settings.components.OpenSettingsRow
import com.euthopiar.ui.settings.components.OpenSettingsSectionHeader
import com.euthopiar.ui.settings.components.SettingsPillButton
import com.euthopiar.ui.settings.components.SettingsScaffold
import com.euthopiar.ui.theme.AppGlassTypography
import com.euthopiar.ui.theme.EuthopiarColors

/**
 * Local owner tools. Access is granted only to the built-in Master profile after
 * its PIN has been configured and unlocked in this app installation.
 */
@Composable
fun OwnerAdminPage(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val profileManager = remember(context) { ProfileManager.getInstance(context) }
    val activeProfile by profileManager.activeProfile.collectAsState()
    val isAuthorized = activeProfile.id == "default_user" &&
        activeProfile.type == ProfileType.ADMIN &&
        activeProfile.isPinLocked &&
        profileManager.isProfileUnlocked(activeProfile.id)

    val appVersion = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "Unknown" }
            .getOrDefault("Unknown")
    }
    val deviceProfile = remember(context) { DevicePerformanceProfile.detect(context) }
    val activityManager = remember(context) {
        context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? ActivityManager
    }
    val totalRamMb = remember(activityManager) {
        val info = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(info)
        info.totalMem / (1024L * 1024L)
    }
    val diagnostics = remember(appVersion, deviceProfile, totalRamMb) {
        buildString {
            appendLine("Euthopiar diagnostics")
            appendLine("App version: $appVersion")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("RAM: ${totalRamMb} MB")
            appendLine("Android TV: ${deviceProfile.isAndroidTv}")
            appendLine("NVIDIA Shield: ${deviceProfile.isNvidiaShield}")
            appendLine("Raspberry Pi Android: ${deviceProfile.isRaspberryPiAndroid}")
            appendLine("Low RAM profile: ${deviceProfile.isLowRam}")
        }
    }

    SettingsScaffold(title = "Owner Admin", onBack = onBack, modifier = modifier) { hazeState ->
        if (!isAuthorized) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Owner access required", style = AppGlassTypography.sectionTitle, color = EuthopiarColors.TextWhite96)
                Text(
                    "This area is reserved for the built-in Master profile. Set a PIN on that profile, switch to it, and unlock it before opening Owner Admin.",
                    style = AppGlassTypography.body,
                    color = EuthopiarColors.TextWhite72
                )
            }
        } else {
            OpenSettingsSectionHeader(title = "Device & App")
            OpenSettingsRow(title = "App version", subtitle = appVersion)
            OpenSettingsRow(title = "Device", subtitle = "${Build.MANUFACTURER} ${Build.MODEL}")
            OpenSettingsRow(title = "Android version", subtitle = "${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
            OpenSettingsRow(title = "Installed RAM", subtitle = "${totalRamMb} MB")
            OpenSettingsSectionHeader(title = "Performance Profile")
            OpenSettingsRow(title = "Android TV", subtitle = if (deviceProfile.isAndroidTv) "Detected" else "Not detected")
            OpenSettingsRow(title = "NVIDIA Shield", subtitle = if (deviceProfile.isNvidiaShield) "Optimized profile active" else "Not detected")
            OpenSettingsRow(title = "Raspberry Pi Android", subtitle = if (deviceProfile.isRaspberryPiAndroid) "Detected" else "Not detected")
            OpenSettingsRow(title = "Low-memory mode", subtitle = if (deviceProfile.isLowRam) "Active" else "Not active")
            OpenSettingsSectionHeader(title = "Diagnostics")
            Text(
                "Copy a safe diagnostic summary for troubleshooting. It excludes account identifiers, stream URLs, cookies, and provider tokens.",
                style = AppGlassTypography.caption,
                color = EuthopiarColors.TextWhite72,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            SettingsPillButton(
                text = "Copy Diagnostics",
                onClick = {
                    clipboard.setText(AnnotatedString(diagnostics))
                    Toast.makeText(context, "Diagnostics copied", Toast.LENGTH_SHORT).show()
                },
                isSolidWhite = true,
                hazeState = hazeState,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
