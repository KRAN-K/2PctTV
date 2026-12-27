package com.euthopiar.ui.settings.pages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import com.euthopiar.ui.theme.SubtitleColors
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.euthopiar.ui.components.EuthopiarGlassDialog
import com.euthopiar.ui.settings.components.*
import com.euthopiar.ui.theme.AppFontFamily
import com.euthopiar.ui.theme.AppGlassTypography
import com.euthopiar.ui.theme.AppTypography
import com.euthopiar.ui.theme.Dimens
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.Motion
import com.euthopiar.ui.theme.ShapeL
import com.euthopiar.ui.theme.ShapeM
import com.euthopiar.ui.theme.ShapeS
import com.euthopiar.ui.theme.tabularNumbers
import dev.chrisbanes.haze.HazeState

/**
 * Subtitle color options helper.
 */
private fun resolveSubtitleColor(colorName: String): Color {
    return when (colorName.uppercase()) {
        "YELLOW" -> SubtitleColors.Yellow
        "CYAN" -> SubtitleColors.Cyan
        "GREEN" -> SubtitleColors.Green
        else -> SubtitleColors.White
    }
}

/**
 * Redesigned "Playback" Settings Screen (formerly "Playback & Subtitles").
 *
 * Strict High-Fidelity Design Specifications:
 * - Editorial Top Bar with 40x40dp glass back button & crossfading collapsed title.
 * - Bold 32sp Medium headline ("Playback").
 * - Upgraded "LIVE CINEMA & CAPTION STAGE" preview card:
 *   - Architectural glass container with resolution badge and GPU HW ACCEL indicator (monochrome glass chips).
 *   - Live caption viewport centered with sample dialogue reacting live to size, color, background box, and shadow outline.
 *   - Bottom telemetry with 2dp animated buffer meter and live seek readout chip.
 * - Section 1: STREAMING & QUALITY with Frosted Glass Dropdowns, Monochrome Segmented Buffer Row, and HW Acceleration toggle.
 * - Section 2: CONTROLS & AUTOMATIONS with Seek Interval popover, Auto-play toggle, Custom Glass Steppers, and smooth auto-skip sub-rows.
 * - Section 3: SUBTITLES & CAPTIONS with font size stepper, color dropdown with swatches, and high-contrast toggles.
 * - Bottom "Reset playback defaults" glass pill wired to shared Glass Confirmation Dialog.
 * - 100% monochrome design language, 98% press scale on all interactive elements.
 */
@Composable
fun PlaybackSettingsPage(
    onBack: () -> Unit,
    viewModel: PlaybackSettingsViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current

    val defaultQuality by viewModel.defaultQuality.collectAsState()
    val autoPlayNext by viewModel.autoPlayNext.collectAsState()
    val autoSkipIntro by viewModel.autoSkipIntro.collectAsState()
    val skipIntroDuration by viewModel.skipIntroDuration.collectAsState()
    val skipOutroDuration by viewModel.skipOutroDuration.collectAsState()
    val countdownDuration by viewModel.countdownDuration.collectAsState()
    val seekInterval by viewModel.seekInterval.collectAsState()
    val subtitleSize by viewModel.subtitleSize.collectAsState()
    val subtitleBgEnabled by viewModel.subtitleBgEnabled.collectAsState()
    val subtitleColor by viewModel.subtitleColor.collectAsState()
    val subtitleOutline by viewModel.subtitleOutline.collectAsState()
    val externalSubtitlesEnabled by viewModel.externalSubtitlesEnabled.collectAsState()
    val bufferSizeMb by viewModel.bufferSizeMb.collectAsState()
    val hardwareAccel by viewModel.hardwareAcceleration.collectAsState()
    val smartFailover by viewModel.smartFailover.collectAsState()
    val audioPassthrough by viewModel.audioPassthrough.collectAsState()
    val englishOnlyStreams by viewModel.englishOnlyStreams.collectAsState()
    val p2pStreamsEnabled by viewModel.p2pStreamsEnabled.collectAsState()

    var showResetDialog by remember { mutableStateOf(false) }

    val qualityOptions = remember {
        listOf(
            PopoverOption("Auto", "Auto", "Adaptive resolution based on connection"),
            PopoverOption("1080p", "1080p FHD", "High-definition for Wi-Fi"),
            PopoverOption("720p", "720p HD", "Balanced for data saving"),
            PopoverOption("480p", "480p SD", "Low bandwidth on mobile")
        )
    }

    val seekOptions = remember {
        listOf(
            PopoverOption(5, "5 Seconds", "Precise scrub for short jumps"),
            PopoverOption(10, "10 Seconds", "Default double-tap jump"),
            PopoverOption(15, "15 Seconds", "Quick scene skip"),
            PopoverOption(30, "30 Seconds", "Extended jump")
        )
    }

    val colorOptions = remember {
        listOf(
            PopoverOption("WHITE", "White", "Classic clean subtitle", SubtitleColors.White),
            PopoverOption("YELLOW", "Yellow", "High-contrast cinema standard", SubtitleColors.Yellow),
            PopoverOption("CYAN", "Cyan", "Modern high-visibility blue", SubtitleColors.Cyan),
            PopoverOption("GREEN", "Green", "Retro high-contrast tint", SubtitleColors.Green)
        )
    }

    val bufferOptions = remember { listOf(25, 50, 75, 100) }

    SettingsScaffold(
        title = "Playback",
        onBack = onBack,
        modifier = modifier
    ) { hazeState ->

        // Upgraded Top Preview Card — "LIVE CINEMA & CAPTION STAGE"
        LiveCinemaCaptionStageCard(
            quality = defaultQuality,
            hardwareAcceleration = hardwareAccel,
            subtitleSize = subtitleSize,
            subtitleColorName = subtitleColor,
            subtitleBgEnabled = subtitleBgEnabled,
            subtitleOutline = subtitleOutline,
            bufferSizeMb = bufferSizeMb,
            seekInterval = seekInterval,
            hazeState = hazeState
        )

        // Section 1: Streaming & Quality
        OpenSettingsSectionHeader(title = "Streaming & Quality")

        // 1. Default Stream Quality Row
        OpenSettingsRow(
            title = "Default stream quality",
            subtitle = "Preferred video resolution when playback begins",
            trailingContent = {
                FrostedGlassDropdown(
                    options = qualityOptions,
                    selected = defaultQuality,
                    onSelected = { viewModel.setDefaultQuality(it) },
                    hazeState = hazeState,
                    popoverWidth = 240.dp
                )
            }
        )

        // 2. Video Buffer Size Row
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawLine(
                        color = SettingsTokens.HairlineDivider,
                        start = Offset(0f, size.height),
                        end = Offset(size.width, size.height),
                        strokeWidth = SettingsTokens.HairlineWidth.toPx()
                    )
                }
                .padding(vertical = 15.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(
                        text = "Video buffer size",
                        style = TextStyle(
                            fontFamily = AppFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                            lineHeight = 19.sp,
                            color = SettingsTokens.TextWhite96
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Pre-loads forward video stream into memory",
                        style = TextStyle(
                            fontFamily = AppFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = SettingsTokens.TextWhite54
                        )
                    )
                }

                SettingsMetadataChip(
                    text = "${bufferSizeMb} MB",
                    hazeState = hazeState
                )
            }

            MonochromeSegmentedPillRow(
                options = bufferOptions,
                selected = bufferSizeMb,
                onSelected = { viewModel.setBufferSizeMb(it) },
                hazeState = hazeState,
                labelProvider = { "${it}M" },
                isAllowed = { it <= viewModel.maxSupportedBufferSizeMb }
            )
        }

        // 3. Hardware Video Acceleration Row
        OpenSettingsToggleRow(
            title = "Hardware video acceleration",
            titleBadge = {
                SettingsMetadataChip(
                    text = "Restart required",
                    hazeState = hazeState
                )
            },
            subtitle = "Enables GPU surface decoding for 4K & HEVC",
            checked = hardwareAccel,
            onCheckedChange = { viewModel.setHardwareAcceleration(it) },
            hazeState = hazeState
        )

        // 4. Smart Stream Failover Row
        OpenSettingsToggleRow(
            title = "Smart stream failover",
            subtitle = "Switch to backup streams on stalls or dead links",
            checked = smartFailover,
            onCheckedChange = { viewModel.setSmartFailover(it) },
            hazeState = hazeState
        )

        // 5. Audio Passthrough Row
        OpenSettingsToggleRow(
            title = "Audio passthrough",
            subtitle = "Send Dolby and DTS audio directly to receivers",
            checked = audioPassthrough,
            onCheckedChange = { viewModel.setAudioPassthrough(it) },
            hazeState = hazeState
        )

        OpenSettingsToggleRow(
            title = "English-only streams",
            subtitle = "Hide streams identified as non-English; unknown audio is checked by the player",
            checked = englishOnlyStreams,
            onCheckedChange = { viewModel.setEnglishOnlyStreams(it) },
            hazeState = hazeState
        )

        // 6. Allow P2P Torrent Streams Row
        OpenSettingsToggleRow(
            title = "Allow P2P torrent streams",
            subtitle = "Include BitTorrent and magnet sources",
            checked = p2pStreamsEnabled,
            onCheckedChange = { viewModel.setP2pStreamsEnabled(it) },
            hazeState = hazeState
        )

        // Section 2: Controls & Automations
        OpenSettingsSectionHeader(title = "Controls & Automations")

        // 1. Seek Interval Row
        OpenSettingsRow(
            title = "Seek interval",
            subtitle = "Double tap to forward / rewind interval",
            trailingContent = {
                val currentSeekOption = seekOptions.firstOrNull { it.value == seekInterval }
                FrostedGlassDropdown(
                    options = seekOptions,
                    selected = seekInterval,
                    onSelected = { viewModel.setSeekInterval(it) },
                    hazeState = hazeState,
                    popoverWidth = 230.dp
                )
            }
        )

        // 2. Auto-Play Next Episode Row
        OpenSettingsToggleRow(
            title = "Auto-play next episode",
            subtitle = "Plays the subsequent chapter automatically",
            checked = autoPlayNext,
            onCheckedChange = { viewModel.setAutoPlayNext(it) },
            hazeState = hazeState
        )

        // 3. Next Episode Countdown Row
        OpenSettingsRow(
            title = "Next episode countdown",
            subtitle = "Seconds before next episode automatically starts",
            enabled = autoPlayNext,
            modifier = Modifier.alpha(if (autoPlayNext) 1f else 0.45f),
            trailingContent = {
                CustomGlassStepper(
                    value = countdownDuration,
                    unit = "s",
                    onValueChange = { viewModel.setCountdownDuration(it) },
                    min = 3,
                    max = 30,
                    step = 1,
                    enabled = autoPlayNext,
                    hazeState = hazeState
                )
            }
        )

        // 4. Auto-Skip Intro Row
        OpenSettingsToggleRow(
            title = "Auto-skip intro",
            subtitle = "Jumps past opening sequence automatically",
            checked = autoSkipIntro,
            onCheckedChange = { viewModel.setAutoSkipIntro(it) },
            hazeState = hazeState
        )

        // Sub-settings for Auto-Skip Intro (smooth spring expand/collapse)
        AnimatedVisibility(
            visible = autoSkipIntro,
            enter = if (reduceMotion) fadeIn(snap()) else expandVertically(tween(Motion.DurationEnter, easing = Motion.EaseOutQuint)) + fadeIn(tween(Motion.DurationEnter)),
            exit = if (reduceMotion) fadeOut(snap()) else shrinkVertically(tween(Motion.DurationExit)) + fadeOut(tween(Motion.DurationExit))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                OpenSettingsRow(
                    title = "Intro duration",
                    subtitle = "Seconds skipped on opening theme",
                    trailingContent = {
                        CustomGlassStepper(
                            value = skipIntroDuration,
                            unit = "s",
                            onValueChange = { viewModel.setSkipIntroDuration(it) },
                            min = 10,
                            max = 180,
                            step = 5,
                            hazeState = hazeState
                        )
                    }
                )

                OpenSettingsRow(
                    title = "Outro duration",
                    subtitle = "Seconds skipped at end credits",
                    trailingContent = {
                        CustomGlassStepper(
                            value = skipOutroDuration,
                            unit = "s",
                            onValueChange = { viewModel.setSkipOutroDuration(it) },
                            min = 10,
                            max = 180,
                            step = 5,
                            hazeState = hazeState
                        )
                    }
                )
            }
        }

        // Section 3: Subtitles & Captions
        OpenSettingsSectionHeader(title = "Subtitles & Captions")

        // 1. Caption Font Size Row
        OpenSettingsRow(
            title = "Caption font size",
            subtitle = "Display scale for dialogue text",
            trailingContent = {
                CustomGlassStepper(
                    value = subtitleSize,
                    unit = "sp",
                    onValueChange = { viewModel.setSubtitleSize(it) },
                    min = 12,
                    max = 34,
                    step = 2,
                    hazeState = hazeState
                )
            }
        )

        // 2. Subtitle Color Row
        OpenSettingsRow(
            title = "Subtitle color",
            subtitle = "Text foreground hue for closed captions",
            trailingContent = {
                FrostedGlassDropdown(
                    options = colorOptions,
                    selected = subtitleColor.uppercase(),
                    onSelected = { viewModel.setSubtitleColor(it) },
                    hazeState = hazeState,
                    popoverWidth = 230.dp
                )
            }
        )

        // 3. Dark Background Box Row
        OpenSettingsToggleRow(
            title = "Dark background box",
            subtitle = "Draws high-contrast pill behind caption lines",
            checked = subtitleBgEnabled,
            onCheckedChange = { viewModel.setSubtitleBgEnabled(it) },
            hazeState = hazeState
        )

        // 4. Text Edge Outline Row
        OpenSettingsToggleRow(
            title = "Text edge outline",
            subtitle = "Adds drop shadow and outline around caption text",
            checked = subtitleOutline,
            onCheckedChange = { viewModel.setSubtitleOutline(it) },
            hazeState = hazeState
        )

        // 5. External Online Subtitles Row
        OpenSettingsToggleRow(
            title = "External online subtitles",
            subtitle = "Auto-downloads OpenSubtitles & SubDL matching tracks",
            checked = externalSubtitlesEnabled,
            onCheckedChange = { viewModel.setExternalSubtitlesEnabled(it) },
            hazeState = hazeState
        )

        // Bottom "Reset playback defaults" pill
        SettingsResetPill(
            text = "Reset playback defaults",
            onClick = { showResetDialog = true },
            hazeState = hazeState
        )

        // Shared Glass Confirmation Dialog
        if (showResetDialog) {
            EuthopiarGlassDialog(
                title = "Reset playback defaults?",
                message = "This will return video stream quality, buffer memory allocation, seek jump intervals, countdown automations, and closed-caption styles to their original defaults.",
                confirmText = "Reset defaults",
                dismissText = "Cancel",
                onConfirm = {
                    try { haptic.performHapticFeedback(HapticFeedbackType.LongPress) } catch (_: Exception) {}
                    viewModel.resetDefaults()
                    showResetDialog = false
                },
                onDismiss = { showResetDialog = false }
            )
        }
    }
}

/**
 * Cinema Viewport Glass Card — "LIVE CINEMA & CAPTION STAGE"
 */
@Composable
private fun LiveCinemaCaptionStageCard(
    quality: String,
    hardwareAcceleration: Boolean,
    subtitleSize: Int,
    subtitleColorName: String,
    subtitleBgEnabled: Boolean,
    subtitleOutline: Boolean,
    bufferSizeMb: Int,
    seekInterval: Int,
    hazeState: HazeState,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val activeColor = remember(subtitleColorName) { resolveSubtitleColor(subtitleColorName) }

    // Smooth buffer progress fraction
    val targetBufferProgress = (bufferSizeMb.coerceIn(0, 100) / 100f)
    val animatedBufferProgress by animateFloatAsState(
        targetValue = targetBufferProgress,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.85f, stiffness = 400f),
        label = "bufferProgress"
    )

    // Hardware acceleration chip opacity
    val hwChipAlpha by animateFloatAsState(
        targetValue = if (hardwareAcceleration) 1f else 0.38f,
        animationSpec = if (reduceMotion) snap() else tween(Motion.DurationPopoverEnter),
        label = "hwChipAlpha"
    )

    // Caption background box alpha
    val captionBgAlpha by animateFloatAsState(
        targetValue = if (subtitleBgEnabled) 0.72f else 0.0f,
        animationSpec = if (reduceMotion) snap() else tween(Motion.DurationPopoverEnter),
        label = "captionBgAlpha"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(ShapeL)
            .background(EuthopiarColors.SurfaceLow)
            .border(Dimens.HairlineWidth, EuthopiarColors.HairlineBorder, ShapeL)
            .padding(Dimens.spacing16)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Dimens.spacing12)
        ) {
            // Top Telemetry Row: Resolution Badge + HW Accel Chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Resolution Badge
                SettingsMetadataChip(
                    text = if (quality == "Auto") "Auto (1080p)" else "$quality HD",
                    hazeState = hazeState
                )

                // HW Accel Chip
                Box(
                    modifier = Modifier
                        .graphicsLayer { alpha = hwChipAlpha }
                        .clip(ShapeS)
                        .background(EuthopiarColors.SurfaceMid)
                        .border(Dimens.HairlineWidth, EuthopiarColors.HairlineBorder, ShapeS)
                        .padding(horizontal = Dimens.spacing8, vertical = Dimens.spacing4),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.spacing4)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Memory,
                            contentDescription = null,
                            tint = EuthopiarColors.TextWhite96,
                            modifier = Modifier.size(Dimens.iconXS)
                        )
                        Text(
                            text = "HW Accel",
                            style = AppTypography.labelSmall.copy(
                                fontWeight = FontWeight.Medium,
                                color = EuthopiarColors.TextWhite82
                            )
                        )
                    }
                }
            }

            // Center Live Caption Viewport (80-112dp height, 12dp radius, dark cinema frame)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 80.dp, max = 112.dp)
                    .clip(ShapeM)
                    .background(Color.Black.copy(alpha = 0.48f))
                    .border(
                        Dimens.HairlineWidth,
                        EuthopiarColors.HairlineDividerSubtle,
                        ShapeM
                    )
                    .padding(horizontal = Dimens.spacing12, vertical = Dimens.spacing8),
                contentAlignment = Alignment.Center
            ) {
                // Caption Container Box
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = captionBgAlpha))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "\"I'm going to make him an offer he can't refuse.\"",
                        style = TextStyle(
                            fontFamily = AppFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = subtitleSize.coerceIn(12, 34).sp,
                            lineHeight = (subtitleSize + 4).coerceIn(16, 38).sp,
                            textAlign = TextAlign.Center,
                            color = activeColor,
                            shadow = if (subtitleOutline) {
                                Shadow(
                                    color = Color.Black.copy(alpha = 0.90f),
                                    offset = Offset(2f, 2f),
                                    blurRadius = 4f
                                )
                            } else null
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Bottom Telemetry Row: Buffer Meter + Seek Readout
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Buffer Readout
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.spacing8)
                ) {
                    Text(
                        text = "Buffer",
                        style = AppGlassTypography.sectionLabel.copy(
                            color = EuthopiarColors.TextWhite45
                        )
                    )

                    // 2dp Monochrome Progress Bar (GPU scaleX)
                    Box(
                        modifier = Modifier
                            .width(Dimens.spacing56)
                            .height(Dimens.spacing2)
                            .clip(CircleShape)
                            .background(EuthopiarColors.HairlineBorder)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = animatedBufferProgress
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                                .clip(CircleShape)
                                .background(EuthopiarColors.TextWhite88)
                        )
                    }

                    Text(
                        text = "$bufferSizeMb MB",
                        style = AppTypography.labelSmall.copy(
                            fontWeight = FontWeight.Medium,
                            color = EuthopiarColors.TextWhite88
                        ).tabularNumbers()
                    )
                }

                // Seek Interval Chip
                Box(
                    modifier = Modifier
                        .clip(ShapeS)
                        .background(EuthopiarColors.SurfaceMid)
                        .border(Dimens.HairlineWidth, EuthopiarColors.HairlineBorder, ShapeS)
                        .padding(horizontal = Dimens.spacing8, vertical = Dimens.spacing4),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.spacing4)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Speed,
                            contentDescription = null,
                            tint = EuthopiarColors.TextWhite72,
                            modifier = Modifier.size(Dimens.iconXS)
                        )
                        Text(
                            text = "Seek ±${seekInterval}s",
                            style = AppTypography.labelSmall.copy(
                                fontWeight = FontWeight.Medium,
                                color = EuthopiarColors.TextWhite82
                            ).tabularNumbers()
                        )
                    }
                }
            }
        }
    }
}
