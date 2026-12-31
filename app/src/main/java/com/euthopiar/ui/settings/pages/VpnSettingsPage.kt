package com.euthopiar.ui.settings.pages

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.euthopiar.data.vpn.PhoneImport
import com.euthopiar.data.vpn.LanternVpn
import com.euthopiar.data.vpn.VpnException
import com.euthopiar.data.vpn.VpnJoin
import com.euthopiar.data.vpn.VpnManager
import com.euthopiar.data.vpn.VpnPlace
import com.euthopiar.data.vpn.VpnStatus
import com.euthopiar.data.vpn.VpnUiState
import com.euthopiar.ui.settings.components.OpenSettingsSectionHeader
import com.euthopiar.ui.settings.components.OpenSettingsToggleRow
import com.euthopiar.ui.settings.components.SettingsPillButton
import com.euthopiar.ui.settings.components.SettingsScaffold
import com.euthopiar.ui.theme.AppTypography
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.TextSecondary
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.util.Locale
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/** Switches the VPN on, asking for Android's permission the first time. */
@Composable
private fun rememberVpnTurnOn(manager: VpnManager, onProblem: (String?) -> Unit): () -> Unit {
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) manager.connect() else onProblem("To use the VPN, choose OK in Android's message.")
    }
    return {
        onProblem(null)
        val question = manager.permission()
        if (question == null) {
            manager.connect()
        } else {
            try {
                askPermission.launch(question)
            } catch (_: ActivityNotFoundException) {
                onProblem("This device does not support VPN apps.")
            }
        }
    }
}

/** What Android and Lantern's own app say. Checked again regularly, because the person goes to that app and back. */
private data class OtherVpn(val on: Boolean, val lanternInstalled: Boolean) {
    val name: String get() = if (lanternInstalled) "Lantern" else "another VPN app"
}

@Composable
private fun rememberOtherVpn(ours: VpnUiState): OtherVpn {
    val context = LocalContext.current
    fun look() = OtherVpn(LanternVpn.isAnyVpnOn(context), LanternVpn.isInstalled(context))
    var seen by remember { mutableStateOf(look()) }
    LaunchedEffect(context) {
        while (true) {
            delay(1_500)
            seen = withContext(Dispatchers.Default) { look() }
        }
    }
    // Our own tunnel looks the same to Android.
    return seen.copy(on = seen.on && !ours.isOn)
}

/** The switch at the top of Settings. Before a VPN is set up it opens the setup page instead. */
@Composable
fun VpnQuickSwitch(
    onOpenVpnPage: () -> Unit,
    modifier: Modifier = Modifier,
    manager: VpnManager = VpnManager.getInstance(LocalContext.current),
    findPlace: suspend (connected: Boolean) -> VpnPlace? = VpnPlace::recent
) {
    val state by manager.state.collectAsState()
    var problem by remember { mutableStateOf<String?>(null) }
    val turnOn = rememberVpnTurnOn(manager) { problem = it }
    val context = LocalContext.current
    val other = rememberOtherVpn(state)
    // Only for people who use the VPN: nobody else's address is looked up.
    val town = if (state.hasConfig && !other.on) rememberPlace(state, findPlace).place?.town.orEmpty() else ""
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        OpenSettingsToggleRow(
            title = "VPN",
            subtitle = problem ?: when {
                other.on -> "Connected with ${other.name}"
                town.isNotEmpty() -> (if (state.isOn) "Connected" else "Off") + "\nWebsites see: $town"
                state.hasConfig -> statusText(state)
                other.lanternInstalled -> "Off · opens Lantern to connect"
                else -> "Not set up yet. Turn on to start."
            },
            checked = state.isOn || other.on,
            onCheckedChange = { on ->
                when {
                    // Only that app can switch its own VPN.
                    other.lanternInstalled && (other.on || !state.hasConfig) -> if (!LanternVpn.open(context)) onOpenVpnPage()
                    other.on || !state.hasConfig -> onOpenVpnPage()
                    on -> turnOn()
                    else -> { problem = null; manager.disconnect() }
                }
            },
            modifier = Modifier.weight(1f)
        )
        if (state.hasConfig || other.lanternInstalled) {
            Spacer(Modifier.width(12.dp))
            SettingsPillButton(text = "Options", onClick = onOpenVpnPage)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VpnSettingsPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    manager: VpnManager = VpnManager.getInstance(LocalContext.current),
    isTv: Boolean = LocalContext.current.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK),
    homeAddress: () -> InetAddress? = { PhoneImport.homeAddress() },
    join: suspend (home: String, code: String) -> String = { home, code -> VpnJoin().join(home, code, Build.MODEL.orEmpty()) },
    findPlace: suspend (connected: Boolean) -> VpnPlace? = VpnPlace::recent
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val state by manager.state.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var changing by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    // Holds a private key, so it is not kept when the page is recreated.
    var text by remember { mutableStateOf("") }
    val turnOn = rememberVpnTurnOn(manager) { error = it }
    val scroll = rememberScrollState()
    val other = rememberOtherVpn(state)

    fun imported() {
        text = ""
        typing = false
        changing = false
        scope.launch { scroll.scrollTo(0) } // The switch is at the top.
        turnOn()
    }
    fun import(name: String?, read: suspend () -> String) {
        scope.launch {
            try {
                manager.import(read(), name)
                imported()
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

    SettingsScaffold(title = "VPN", onBack = onBack, modifier = modifier, scrollState = scroll) {
        (error ?: state.message)?.let {
            Text(
                text = it,
                style = AppTypography.bodyLarge,
                color = EuthopiarColors.TextWhite96,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        if (other.on) {
            Text("Connected with ${other.name}", style = AppTypography.bodyLarge, color = EuthopiarColors.TextWhite96, modifier = Modifier.padding(top = 4.dp))
        }
        if (state.hasConfig) {
            OpenSettingsToggleRow(
                title = "VPN",
                subtitle = statusText(state),
                checked = state.isOn,
                onCheckedChange = { if (it) turnOn() else { error = null; manager.disconnect() } }
            )
            Note("Leave it on and it connects every time you open 2%TV. Only 2%TV uses it.")
            WhereItGoes(state, if (isTv) "This TV" else "This phone", findPlace)
        }

        if (!state.hasConfig || changing) {
            JoinWithCode { home, code ->
                error = null
                if (state.isOn) {
                    error = "Turn the VPN off first, then join again."
                } else {
                    try {
                        manager.import(join(home, code), home)
                        imported()
                    } catch (e: VpnException) {
                        error = e.message
                    }
                }
                if (error != null) scroll.scrollTo(0)
            }
            OpenSettingsSectionHeader(title = if (changing) "Or change the VPN file" else "Or use a VPN invite or file")
            if (isTv) {
                PhoneSetup(homeAddress) { sent, name ->
                    try {
                        runBlocking { manager.import(sent, name) }
                        scope.launch { imported() }
                        null
                    } catch (e: VpnException) {
                        e.message
                    }
                }
            } else {
                Note("Do this once: choose the invite file from the person who runs your VPN, or the WireGuard file from your VPN service. It ends in .conf. If you got text instead, copy it and choose Paste text.")
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 14.dp)
            ) {
                SettingsPillButton(text = if (isTv) "Choose file on this TV" else "Choose file", isSolidWhite = !isTv, onClick = ::chooseFile)
                SettingsPillButton(text = "Paste text", onClick = {
                    error = null
                    typing = true
                    clipboard.getText()?.text?.takeIf { it.contains("[Interface]", ignoreCase = true) }?.let { text = it }
                })
                if (changing) SettingsPillButton(text = "Cancel", onClick = { changing = false; typing = false; text = "" })
            }
            if (typing) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("WireGuard file text") },
                    minLines = 3,
                    maxLines = 6,
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                )
                Spacer(Modifier.height(8.dp))
                SettingsPillButton(text = "Import", enabled = text.isNotBlank(), isSolidWhite = true, onClick = { error = null; import(null) { text } })
            }
        } else {
            OpenSettingsSectionHeader(title = "Options")
            OpenSettingsToggleRow(
                title = "No internet without the VPN",
                subtitle = if (state.coversEverything) "2%TV stays offline whenever the VPN is off" else "Not available: this file sends only some traffic through the VPN",
                checked = state.blockWithoutVpn && state.coversEverything,
                enabled = state.coversEverything,
                onCheckedChange = manager::setBlockWithoutVpn
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 14.dp)) {
                SettingsPillButton(text = "Change VPN", onClick = { error = null; changing = true })
                SettingsPillButton(text = "Remove VPN", onClick = { error = null; scope.launch { manager.remove() } })
            }
            Note(
                listOf(state.name, state.server).filter { it.isNotBlank() }.distinct().joinToString(" · ") +
                    "\nCasting and pairing with devices at home may not work while the VPN is on. Videos you open in another app, such as VLC, do not use it."
            )
        }
        if (!state.hasConfig || other.on) {
            OpenSettingsSectionHeader(title = "No invite? Use the Lantern app")
            Note(
                "1. Open Lantern. In its VPN settings, set Routing Mode to Full Tunnel once. Otherwise most of 2%TV's traffic skips the VPN.\n" +
                    "2. Turn Lantern on or off there. The switch here opens it and shows whether it is on.\n" +
                    "Lantern's free plan has a daily data limit, which video can use up in about 10 minutes."
            )
            Spacer(Modifier.height(12.dp))
            SettingsPillButton(
                text = if (other.lanternInstalled) "Open Lantern" else "Get Lantern",
                onClick = { error = if (LanternVpn.open(context)) null else "Install Lantern from lantern.io/download, then come back here." }
            )
        }
        Spacer(Modifier.height(32.dp))
    }
}

/** The easiest way in: the home name is filled in, so only the code is needed. */
@Composable
private fun JoinWithCode(onJoin: suspend (home: String, code: String) -> Unit) {
    val scope = rememberCoroutineScope()
    var home by remember { mutableStateOf(VpnJoin.HOME) }
    var code by remember { mutableStateOf("") }
    var joining by remember { mutableStateOf(false) }
    val ready = !joining && code.length >= 4 && home.isNotBlank()
    fun join() {
        if (!ready) return
        joining = true
        scope.launch {
            try {
                onJoin(home.trim(), code)
            } finally {
                joining = false
            }
        }
    }
    OpenSettingsSectionHeader(title = "Join with a code")
    Note("Type the code you were given. The VPN then sets itself up.")
    OutlinedTextField(
        value = code,
        onValueChange = { typed -> code = typed.filter { it in '0'..'9' }.take(12) },
        label = { Text("Code") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { defaultKeyboardAction(ImeAction.Done); join() }),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
    )
    OutlinedTextField(
        value = home,
        onValueChange = { home = it },
        label = { Text("Home name") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
    )
    Spacer(Modifier.height(8.dp))
    SettingsPillButton(text = if (joining) "Joining…" else "Join", enabled = ready, isSolidWhite = true, onClick = ::join)
}

private data class SeenPlace(val place: VpnPlace? = null, val looking: Boolean = true)

/** Looks the place up again each time the VPN goes on or off. */
@Composable
private fun rememberPlace(state: VpnUiState, findPlace: suspend (connected: Boolean) -> VpnPlace?): SeenPlace {
    val connected = state.status == VpnStatus.CONNECTED
    // Nothing is asked while the VPN is on its way up or down: the answer could belong to either side.
    val settled = connected || state.status == VpnStatus.OFF || state.status == VpnStatus.FAILED
    // Starts empty for each side, so that the switch never shows the other side's place.
    var seen by remember(connected, settled) { mutableStateOf(SeenPlace()) }
    LaunchedEffect(connected, settled) { if (settled) seen = SeenPlace(findPlace(connected), looking = false) }
    return seen
}

/** The path the app's traffic takes, and what websites see at the end of it. */
@Composable
private fun WhereItGoes(state: VpnUiState, device: String, findPlace: suspend (connected: Boolean) -> VpnPlace?) {
    val (place, looking) = rememberPlace(state, findPlace)
    val connected = state.status == VpnStatus.CONNECTED
    var direct by remember { mutableStateOf<VpnPlace?>(null) }
    LaunchedEffect(place) { if (!connected && place != null) direct = place }
    val server = state.server.ifBlank { state.name }
    val shown = when {
        place != null -> place.town.ifEmpty { "a place that could not be found" }
        looking -> "checking…"
        else -> "could not be checked"
    }
    OpenSettingsSectionHeader(title = "Where your traffic goes")
    Text(
        text = (if (connected) "$device  →  $server  →  Internet" else "$device  →  Internet") + "\nWebsites see: $shown",
        style = AppTypography.bodyLarge,
        color = EuthopiarColors.TextWhite96,
        modifier = Modifier.padding(top = 8.dp)
    )
    if (place != null) {
        Note("Internet address: ${place.address}" + if (place.provider.isEmpty()) "" else "\nInternet provider: ${place.provider}")
    }
    val before = direct
    Note(
        when {
            !connected -> "The VPN is off, so websites see your own internet address."
            !state.coversEverything -> "This VPN file sends only some traffic through the VPN."
            before != null && before.address == place?.address -> "This is the same address as without the VPN. That is normal in the home where the VPN runs."
            before != null && before.town.isNotEmpty() -> "Without the VPN they saw: ${before.town}"
            else -> "Your traffic makes one stop, at the VPN, and leaves from there."
        } + when {
            place == null -> ""
            place.disagree -> " Two location services disagree, so websites may show either place."
            place.confirmed -> " Two location services agree on this town. It is where the address is registered, so the real spot can be nearby."
            else -> " This is a guess from the address and can be off."
        }
    )
}

/** Shows a code to scan. The phone's web page then sends the VPN file here. */
@Composable
private fun PhoneSetup(homeAddress: () -> InetAddress?, receive: (text: String, name: String?) -> String?) {
    val current by rememberUpdatedState(receive)
    var url by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val server = withContext(Dispatchers.IO) {
            runCatching {
                PhoneImport(homeAddress() ?: return@runCatching null) { text, name -> current(text, name) }.apply { start() }
            }.getOrNull()
        }
        try {
            url = server?.url
            awaitCancellation()
        } finally {
            server?.close()
        }
    }
    val address = url
    if (address == null) {
        Note("Connect this TV to your home network to send the VPN file from your phone.")
        return
    }
    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        QrCode(address, Modifier.size(190.dp))
        Spacer(Modifier.width(28.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Set up once with your phone", style = AppTypography.titleLarge, color = EuthopiarColors.TextWhite96)
            Text(
                "1. Have your VPN invite on your phone, as a file or as text. A WireGuard file from a VPN service works too.\n" +
                    "2. With the phone on your home Wi-Fi, point its camera at this code.\n" +
                    "3. Choose the file or paste the text. The VPN then turns on here.",
                style = AppTypography.bodyLarge,
                color = EuthopiarColors.TextWhite96
            )
            Text("Or type this in the phone's browser: ${address.removePrefix("http://")}", style = AppTypography.bodyMedium, color = TextSecondary)
        }
    }
}

@Composable
private fun QrCode(content: String, modifier: Modifier) {
    val grid = remember(content) { QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 4)) }
    Canvas(modifier.background(Color.White).semantics { contentDescription = "Code to scan with your phone" }) {
        val cell = size.width / grid.width
        for (y in 0 until grid.height) for (x in 0 until grid.width) {
            // A little larger than the cell, so that no light lines show between neighbours.
            if (grid.get(x, y)) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text = text, style = AppTypography.bodyMedium, color = TextSecondary, modifier = Modifier.padding(top = 14.dp))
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
