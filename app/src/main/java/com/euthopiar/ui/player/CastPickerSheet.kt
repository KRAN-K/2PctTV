package com.euthopiar.ui.player

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SettingsRemote
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.euthopiar.R
import com.euthopiar.core.model.StreamSource
import com.euthopiar.data.tv.TvCompanionManager
import com.euthopiar.data.tv.TvCompanionProtocol
import com.euthopiar.data.tv.TvConnectionState
import com.euthopiar.data.tv.TvDevice
import com.euthopiar.data.tv.TvHandoffPayload
import com.euthopiar.ui.components.LocalSnackbarController
import com.euthopiar.ui.icons.LucideIcons
import com.euthopiar.ui.theme.AppGlassTypography
import com.euthopiar.ui.theme.Dimens
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.tabularNumbers
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastPickerSheet(
    streamSource: StreamSource?,
    mediaTitle: String,
    onDismiss: () -> Unit,
    handoffContext: TvHandoffPayload? = null,
    onPlaybackHandedOffToTv: (() -> Unit)? = null,
    onOpenTvRemote: ((TvDevice?) -> Unit)? = null
) {
    val context = LocalContext.current
    val snackbarController = LocalSnackbarController.current
    val coroutineScope = rememberCoroutineScope()

    val isScanning by CastController.isScanning.collectAsState()
    val discoveredDevices by CastController.discoveredDevices.collectAsState()
    val activeDevice by CastController.activeCastDevice.collectAsState()
    val scanError by CastController.scanError.collectAsState()

    val tvManager = remember { TvCompanionManager.getInstance(context) }
    val tvConnectionState by tvManager.connectionState.collectAsState()
    val connectedTv by tvManager.connectedTv.collectAsState()
    val savedTv by tvManager.savedTv.collectAsState()
    val discoveredTvs by tvManager.discoveredTvs.collectAsState()
    val isDiscoveringTvs by tvManager.isDiscovering.collectAsState()

    var isSendingToTv by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        launch { CastController.scanDevices(context) }
        tvManager.refreshDiscovery()
    }

    PlayerGlassModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.spacing24)
                .padding(bottom = Dimens.spacing32)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.cast_title),
                        style = PlayerTokens.SheetHeadline.copy(fontSize = 20.sp, lineHeight = 24.sp),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.cast_subtitle),
                        style = PlayerTokens.SheetSubtitle,
                        color = EuthopiarColors.TextWhite72,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .size(PlayerTokens.TouchTargetMin)
                        .playerPressable(
                            role = Role.Button,
                            onClickLabel = "Scan for devices",
                            onClick = {
                                tvManager.refreshDiscovery()
                                coroutineScope.launch {
                                    CastController.scanDevices(context)
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isScanning || isDiscoveringTvs || isSendingToTv) {
                        BufferingSpinnerArc(modifier = Modifier.size(Dimens.iconM))
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Scan for devices",
                            tint = Color.White,
                            modifier = Modifier.size(Dimens.iconM)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Dimens.spacing16))

            // Active DLNA Cast Banner if connected
            if (activeDevice != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = Dimens.spacing12)
                        .videoOverlayGlass(PlayerTokens.RadiusMedium)
                        .padding(Dimens.spacing12)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).padding(end = Dimens.spacing8)
                        ) {
                            Icon(
                                imageVector = LucideIcons.CastConnected,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(Dimens.iconM)
                            )
                            Spacer(modifier = Modifier.width(Dimens.spacing12))
                            Text(
                                text = "Casting to ${activeDevice?.name}",
                                color = Color.White,
                                style = PlayerTokens.RowTitle.copy(fontSize = 14.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = Dimens.minTouchTarget)
                                .playerPressable(
                                    role = Role.Button,
                                    onClickLabel = "Disconnect",
                                    onClick = { CastController.disconnect() }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .videoOverlayGlass(shape = PlayerTokens.RadiusPill)
                                    .padding(horizontal = Dimens.spacing12, vertical = Dimens.spacing8),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Disconnect",
                                    color = EuthopiarColors.TextWhite88,
                                    style = PlayerTokens.PillText,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            // Section 1: Euthopiar TV Companion Handoff
            Text(
                text = "Euthopiar TV Companion",
                style = AppGlassTypography.sectionLabel,
                modifier = Modifier.padding(bottom = Dimens.spacing8)
            )

            val pairedTv = connectedTv ?: savedTv
            if (pairedTv != null) {
                val effectiveHandoff = handoffContext ?: TvHandoffPayload(
                    mediaId = mediaTitle.ifBlank { "direct_stream" },
                    title = mediaTitle.ifBlank { "Euthopiar Stream" },
                    mediaType = "MOVIE",
                    streamUrl = streamSource?.url,
                    streamHeaders = streamSource?.headers ?: emptyMap(),
                    isM3u8 = streamSource?.isM3u8 == true
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Dimens.spacing4)
                        .clip(PlayerTokens.RadiusMedium)
                        .background(Color.White)
                        .playerPressable(
                            enabled = !isSendingToTv,
                            isWhiteElement = true,
                            role = Role.Button,
                            onClickLabel = "Play on ${pairedTv.name}",
                            onClick = {
                                coroutineScope.launch {
                                    isSendingToTv = true
                                    val res = tvManager.playOnTv(effectiveHandoff)
                                    isSendingToTv = false
                                    res.fold(
                                        onSuccess = {
                                            onPlaybackHandedOffToTv?.invoke()
                                            snackbarController.show("Playing on ${pairedTv.name}")
                                            if (onOpenTvRemote != null) {
                                                onOpenTvRemote(pairedTv)
                                            } else {
                                                onDismiss()
                                            }
                                        },
                                        onFailure = { err ->
                                            snackbarController.show(err.message ?: "Unable to reach ${pairedTv.name}")
                                        }
                                    )
                                }
                            }
                        )
                        .padding(horizontal = Dimens.spacing16, vertical = Dimens.spacing12),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (tvConnectionState == TvConnectionState.CONNECTED) {
                                LucideIcons.CastConnected
                            } else {
                                Icons.Outlined.Tv
                            },
                            contentDescription = null,
                            tint = PlayerTokens.LabelDark,
                            modifier = Modifier.size(Dimens.iconM)
                        )
                        Spacer(modifier = Modifier.width(Dimens.spacing12))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Play on ${pairedTv.name}",
                                style = PlayerTokens.RowTitle.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = PlayerTokens.LabelDark,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val epTag = TvCompanionProtocol.formatEpisodeTag(
                                handoffContext?.seasonNumber,
                                handoffContext?.episodeNumber
                            )
                            val resumeText = handoffContext?.positionMs?.takeIf { it > 3_000L }?.let { ms ->
                                val totalSec = ms / 1000
                                val min = totalSec / 60
                                val sec = totalSec % 60
                                String.format(java.util.Locale.US, "%d:%02d", min, sec)
                            }
                            val handoffSummary = listOfNotNull(
                                epTag,
                                resumeText?.let { "Resumes at $it" }
                            ).joinToString(" · ")
                            val tvStatusLine = when (tvConnectionState) {
                                TvConnectionState.CONNECTED -> if (handoffSummary.isNotBlank()) {
                                    "Connected · $handoffSummary"
                                } else {
                                    "Connected · Instant handoff with resume"
                                }
                                TvConnectionState.RECONNECTING -> "Reconnecting to ${pairedTv.name}… tap to send"
                                else -> "${pairedTv.host}:${pairedTv.port} · Tap to wake & play on TV"
                            }
                            Text(
                                text = tvStatusLine,
                                style = PlayerTokens.SheetSubtitle.tabularNumbers(),
                                color = PlayerTokens.LabelDark.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (isSendingToTv) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(Dimens.iconM),
                            color = PlayerTokens.LabelDark,
                            strokeWidth = 2.dp
                        )
                    } else if (onOpenTvRemote != null) {
                        Box(
                            modifier = Modifier
                                .size(Dimens.minTouchTarget)
                                .playerPressable(
                                    isWhiteElement = true,
                                    role = Role.Button,
                                    onClickLabel = "Open TV Remote",
                                    onClick = { onOpenTvRemote(pairedTv) }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(Dimens.chipHeight)
                                    .clip(CircleShape)
                                    .background(PlayerTokens.LabelDark.copy(alpha = 0.08f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SettingsRemote,
                                    contentDescription = "Open TV Remote",
                                    tint = PlayerTokens.LabelDark,
                                    modifier = Modifier.size(Dimens.iconS)
                                )
                            }
                        }
                    }
                }
            } else {
                discoveredTvs.forEach { tv ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = Dimens.minTouchTarget)
                            .padding(vertical = Dimens.spacing4)
                            .videoOverlayGlass(shape = PlayerTokens.RadiusMedium)
                            .playerPressable(
                                role = Role.Button,
                                onClickLabel = "Pair ${tv.name}",
                                onClick = {
                                    if (onOpenTvRemote != null) {
                                        onOpenTvRemote(tv)
                                    } else {
                                        onDismiss()
                                    }
                                }
                            )
                            .padding(horizontal = Dimens.spacing16, vertical = Dimens.spacing12),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).padding(end = Dimens.spacing8)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tv,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(Dimens.iconM)
                            )
                            Spacer(modifier = Modifier.width(Dimens.spacing12))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tv.name,
                                    style = PlayerTokens.RowTitle.copy(fontSize = 14.sp),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${tv.host}:${tv.port} — tap to pair with PIN",
                                    style = PlayerTokens.SheetSubtitle.tabularNumbers(),
                                    color = EuthopiarColors.TextWhite72,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = "Pair",
                            style = PlayerTokens.PillText,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                if (onOpenTvRemote != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = Dimens.minTouchTarget)
                            .padding(vertical = Dimens.spacing4)
                            .videoOverlayGlass(shape = PlayerTokens.RadiusMedium)
                            .playerPressable(
                                role = Role.Button,
                                onClickLabel = "Pair or connect to Euthopiar TV",
                                onClick = { onOpenTvRemote(null) }
                            )
                            .padding(horizontal = Dimens.spacing16, vertical = Dimens.spacing12),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).padding(end = Dimens.spacing8)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SettingsRemote,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(Dimens.iconM)
                            )
                            Spacer(modifier = Modifier.width(Dimens.spacing12))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Pair or open Euthopiar TV remote",
                                    style = PlayerTokens.RowTitle.copy(fontSize = 14.sp),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Connect via Wi-Fi IP and 6-digit PIN shown on TV",
                                    style = PlayerTokens.SheetSubtitle.tabularNumbers(),
                                    color = EuthopiarColors.TextWhite72,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Outlined.OpenInNew,
                            contentDescription = null,
                            tint = EuthopiarColors.TextWhite54,
                            modifier = Modifier.size(Dimens.iconS)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Dimens.spacing16))

            // Section 2: External Player Apps
            Text(
                text = stringResource(R.string.cast_external_player_header),
                style = AppGlassTypography.sectionLabel,
                modifier = Modifier.padding(bottom = Dimens.spacing8)
            )

            ExternalPlaybackHelper.POPULAR_PLAYERS.forEach { player ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = Dimens.minTouchTarget)
                        .padding(vertical = Dimens.spacing4)
                        .videoOverlayGlass(shape = PlayerTokens.RadiusMedium)
                        .playerPressable(
                            role = Role.Button,
                            onClickLabel = player.name,
                            onClick = {
                                if (streamSource != null) {
                                    val launched = ExternalPlaybackHelper.launchExternalPlayer(
                                        context = context,
                                        streamSource = streamSource,
                                        title = mediaTitle,
                                        playerOption = player,
                                        onError = { msg -> snackbarController.show(msg) }
                                    )
                                    if (launched) onDismiss()
                                } else {
                                    snackbarController.show("Video source not loaded yet")
                                }
                            }
                        )
                        .padding(horizontal = Dimens.spacing16, vertical = Dimens.spacing12),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = Dimens.spacing8)
                    ) {
                        Icon(
                            imageVector = when (player.id) {
                                "vlc" -> Icons.Outlined.PlayCircle
                                "mx" -> Icons.Outlined.SmartDisplay
                                "system" -> Icons.Outlined.Share
                                else -> Icons.Outlined.PlayArrow
                            },
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(Dimens.iconM)
                        )
                        Spacer(modifier = Modifier.width(Dimens.spacing12))
                        Text(
                            text = player.name,
                            style = PlayerTokens.RowTitle.copy(fontSize = 14.sp),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = EuthopiarColors.TextWhite54,
                        modifier = Modifier.size(Dimens.iconS)
                    )
                }
            }

            Spacer(modifier = Modifier.height(Dimens.spacing16))

            // Section 3: Built-in wireless display routes (Google Cast / Miracast / OEM Smart View)
            Text(
                text = "More ways to connect",
                style = AppGlassTypography.sectionLabel,
                modifier = Modifier.padding(bottom = Dimens.spacing8)
            )

            listOf(
                Triple("Google Cast settings", "Open Android's Cast device picker", "android.settings.CAST_SETTINGS"),
                Triple("Wireless display / Smart View", "Use Miracast or your TV manufacturer's wireless display feature", "android.settings.WIFI_DISPLAY_SETTINGS")
            ).forEach { option ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = Dimens.minTouchTarget)
                        .padding(vertical = Dimens.spacing4)
                        .videoOverlayGlass(shape = PlayerTokens.RadiusMedium)
                        .playerPressable(
                            role = Role.Button,
                            onClickLabel = option.first,
                            onClick = {
                                val opened = ExternalPlaybackHelper.openSystemTvSettings(context, option.third)
                                if (!opened) {
                                    snackbarController.show("This wireless-display option is not available on this device. Try the other connection methods below.")
                                }
                            }
                        )
                        .padding(horizontal = Dimens.spacing16, vertical = Dimens.spacing12),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = Dimens.spacing8)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tv,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(Dimens.iconM)
                        )
                        Spacer(modifier = Modifier.width(Dimens.spacing12))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.first,
                                style = PlayerTokens.RowTitle.copy(fontSize = 14.sp),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = option.second,
                                style = PlayerTokens.SheetSubtitle,
                                color = EuthopiarColors.TextWhite54,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = EuthopiarColors.TextWhite54,
                        modifier = Modifier.size(Dimens.iconS)
                    )
                }
            }

            Spacer(modifier = Modifier.height(Dimens.spacing16))

            // Section 4: Discovered Smart TVs (DLNA / UPnP)
            Text(
                text = stringResource(R.string.cast_network_header),
                style = AppGlassTypography.sectionLabel,
                modifier = Modifier.padding(bottom = Dimens.spacing8)
            )

            if (discoveredDevices.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Dimens.spacing8)
                        .videoOverlayGlass(shape = PlayerTokens.RadiusMedium)
                        .padding(Dimens.spacing16),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = scanError ?: if (isScanning) {
                            stringResource(R.string.cast_searching_devices)
                        } else {
                            stringResource(R.string.cast_no_devices_found)
                        },
                        style = PlayerTokens.SheetSubtitle,
                        color = EuthopiarColors.TextWhite72
                    )
                }
            } else {
                discoveredDevices.forEach { device ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = Dimens.minTouchTarget)
                            .padding(vertical = Dimens.spacing4)
                            .videoOverlayGlass(shape = PlayerTokens.RadiusMedium)
                            .playerPressable(
                                enabled = !isSendingToTv,
                                role = Role.Button,
                                onClickLabel = device.name,
                                onClick = {
                                    if (streamSource == null) {
                                        snackbarController.show("Video source not loaded yet")
                                        return@playerPressable
                                    }
                                    coroutineScope.launch {
                                        isSendingToTv = true
                                        val res = CastController.castToDlnaDevice(
                                            device = device,
                                            streamUrl = streamSource.url,
                                            title = mediaTitle
                                        )
                                        isSendingToTv = false
                                        res.fold(
                                            onSuccess = {
                                                onPlaybackHandedOffToTv?.invoke()
                                                snackbarController.show("Casting to ${device.name}")
                                                onDismiss()
                                            },
                                            onFailure = { err ->
                                                snackbarController.show(err.message ?: "Failed to cast to ${device.name}")
                                            }
                                        )
                                    }
                                }
                            )
                            .padding(horizontal = Dimens.spacing16, vertical = Dimens.spacing12),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).padding(end = Dimens.spacing8)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tv,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(Dimens.iconM)
                            )
                            Spacer(modifier = Modifier.width(Dimens.spacing12))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = device.name,
                                    style = PlayerTokens.RowTitle.copy(fontSize = 14.sp),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${device.deviceType} (${device.ipAddress})",
                                    style = PlayerTokens.SheetSubtitle.tabularNumbers(),
                                    color = EuthopiarColors.TextWhite54,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Icon(
                            imageVector = LucideIcons.Cast,
                            contentDescription = null,
                            tint = EuthopiarColors.TextWhite54,
                            modifier = Modifier.size(Dimens.iconS)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Dimens.spacing12))

            val copyLinkCopiedMsg = stringResource(R.string.cast_stream_link_copied)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = Dimens.buttonHeight)
                    .videoOverlayGlass(shape = PlayerTokens.RadiusPill)
                    .playerPressable(
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.cast_copy_stream_link),
                        onClick = {
                            if (streamSource != null) {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = ClipData.newPlainText("Stream URL", streamSource.url)
                                clipboard.setPrimaryClip(clip)
                                snackbarController.show(copyLinkCopiedMsg)
                                onDismiss()
                            } else {
                                snackbarController.show("Video source not loaded yet")
                            }
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = Dimens.spacing16)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(Dimens.iconS)
                    )
                    Spacer(modifier = Modifier.width(Dimens.spacing8))
                    Text(
                        text = stringResource(R.string.cast_copy_stream_link),
                        style = PlayerTokens.RowTitle.copy(fontSize = 14.sp),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
