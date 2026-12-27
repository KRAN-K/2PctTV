package com.euthopiar.ui.settings.pages

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.euthopiar.data.vpn.VpnException
import com.euthopiar.data.vpn.VpnManager
import com.euthopiar.data.vpn.VpnStatus
import com.euthopiar.data.vpn.VpnUiState
import com.euthopiar.ui.settings.components.OpenSettingsSectionHeader
import com.euthopiar.ui.settings.components.OpenSettingsToggleRow
import com.euthopiar.ui.settings.components.SettingsPillButton
import com.euthopiar.ui.settings.components.SettingsScaffold
import com.euthopiar.ui.theme.AppTypography
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.TextSecondary
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VpnSettingsPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    manager: VpnManager = VpnManager.getInstance(LocalContext.current)
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val state by manager.state.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var typing by remember { mutableStateOf(false) }
    // Holds a private key, so it is not kept when the page is recreated.
    var text by remember { mutableStateOf("") }

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) manager.connect() else error = "The VPN needs your permission in Android's message to work."
    }
    fun turnOn() {
        error = null
        val question = manager.permission() ?: return manager.connect()
        try {
            askPermission.launch(question)
        } catch (_: ActivityNotFoundException) {
            error = "This device does not support VPN apps."
        }
    }
    fun import(name: String?, read: suspend () -> String) {
        scope.launch {
            try {
                manager.import(read(), name)
                text = ""
                typing = false
                turnOn()
            } catch (e: VpnException) {
                error = e.message
            }
        }
    }
    fun importFile(uri: Uri?) {
        if (uri != null) import(fileName(context, uri)) { readFile(context, uri) }
    }
    val simplePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { importFile(it) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { importFile(it) }
    fun chooseFile() {
        error = null
        try {
            picker.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            try { // Many TVs have no file screen of their own, but a file manager app can fill in.
                simplePicker.launch("*/*")
            } catch (_: ActivityNotFoundException) {
                error = "This device has no app for choosing files. Paste the file's text instead."
                typing = true
            }
        }
    }

    LaunchedEffect(manager) {
        manager.loadDetails()
        while (true) {
            manager.refreshTraffic()
            delay(2_000)
        }
    }

    SettingsScaffold(title = "VPN", onBack = onBack, modifier = modifier) {
        Text(
            text = statusText(state),
            style = AppTypography.bodyLarge,
            color = EuthopiarColors.TextWhite96,
            modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }
        )
        (error ?: state.message)?.let {
            Text(text = it, style = AppTypography.bodyMedium, color = EuthopiarColors.TextWhite96, modifier = Modifier.padding(top = 8.dp))
        }

        if (state.hasConfig) {
            Spacer(Modifier.height(12.dp))
            OpenSettingsToggleRow(
                title = "VPN",
                subtitle = listOf(state.name, state.server).filter { it.isNotBlank() }.distinct().joinToString(" · "),
                checked = state.isOn,
                onCheckedChange = { if (it) turnOn() else { error = null; manager.disconnect() } }
            )
            OpenSettingsToggleRow(
                title = "Start with 2%TV",
                subtitle = "Connects when you open the app",
                checked = state.autoStart,
                onCheckedChange = manager::setAutoStart
            )
            OpenSettingsToggleRow(
                title = "No internet without the VPN",
                subtitle = if (state.coversEverything) "2%TV stays offline whenever the VPN is off" else "Not available: this file sends only some traffic through the VPN",
                checked = state.blockWithoutVpn && state.coversEverything,
                enabled = state.coversEverything,
                onCheckedChange = manager::setBlockWithoutVpn
            )
            Text(
                text = "Only 2%TV uses this VPN. Casting and pairing with devices at home may not work while it is on. Videos you open in another app, such as VLC, do not use it.",
                style = AppTypography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.padding(top = 16.dp)
            )
        } else {
            Text(
                text = "Import a WireGuard file from your VPN service. It usually ends in .conf, and you can download it from the service's website. 2%TV does not provide a VPN server.",
                style = AppTypography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.padding(top = 12.dp)
            )
        }

        OpenSettingsSectionHeader(title = if (state.hasConfig) "Change VPN file" else "Import WireGuard file")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 10.dp)
        ) {
            SettingsPillButton(text = "Choose file", isSolidWhite = !state.hasConfig, onClick = ::chooseFile)
            SettingsPillButton(text = "Paste text", onClick = {
                error = null
                typing = true
                clipboard.getText()?.text?.takeIf { it.contains("[Interface]", ignoreCase = true) }?.let { text = it }
            })
            if (state.hasConfig) SettingsPillButton(text = "Remove", onClick = { error = null; scope.launch { manager.remove() } })
        }
        if (typing) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("WireGuard file text") },
                supportingText = { Text("On a TV, you can paste from your phone with the keyboard in the Google TV or Google Home app.") },
                minLines = 3,
                maxLines = 6,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
            )
            Spacer(Modifier.height(8.dp))
            SettingsPillButton(text = "Import", enabled = text.isNotBlank(), isSolidWhite = true, onClick = { error = null; import(null) { text } })
        }
        Spacer(Modifier.height(32.dp))
    }
}

private fun statusText(state: VpnUiState): String = when (state.status) {
    VpnStatus.CONNECTED -> "Connected · ${size(state.received)} received, ${size(state.sent)} sent"
    VpnStatus.CONNECTING -> "Connecting…"
    VpnStatus.NO_ANSWER -> "No answer from the VPN server"
    VpnStatus.FAILED -> "Not connected"
    VpnStatus.OFF -> if (state.hasConfig) "Off" else "No VPN set up"
}

private fun size(bytes: Long): String =
    if (bytes < 1_000_000_000) String.format(Locale.US, "%.1f MB", bytes / 1e6) else String.format(Locale.US, "%.2f GB", bytes / 1e9)

private suspend fun readFile(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    try {
        val buffer = ByteArray(256 * 1024)
        var length = 0
        context.contentResolver.openInputStream(uri)?.use { input ->
            while (length < buffer.size) {
                val count = input.read(buffer, length, buffer.size - length)
                if (count < 0) break
                length += count
            }
        }
        String(buffer, 0, length)
    } catch (_: Exception) {
        throw VpnException("That file could not be opened.")
    }
}

private fun fileName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
}.getOrNull() ?: uri.lastPathSegment
