package com.euthopiar.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.euthopiar.R
import com.euthopiar.data.common.DonationConfig
import com.euthopiar.ui.icons.LucideIcons
import com.euthopiar.ui.theme.Accent
import com.euthopiar.ui.theme.AppGlassTypography
import com.euthopiar.ui.theme.Dimens
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.EuthopiarGlassTokens
import com.euthopiar.ui.theme.EuthopiarMotionTokens
import com.euthopiar.ui.theme.HudExitEasing
import com.euthopiar.ui.theme.LocalAmoledMode
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.Motion
import com.euthopiar.ui.theme.ShapeCard
import com.euthopiar.ui.theme.ShapeDialog
import com.euthopiar.ui.theme.ShapeFull
import com.euthopiar.ui.theme.ShapeS
import com.euthopiar.ui.theme.adaptiveHorizontalSafePadding
import com.euthopiar.ui.theme.euthopiarGlassCard
import com.euthopiar.ui.theme.pressable
import com.euthopiar.ui.theme.rememberWindowDimensions
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 24-Hour Home Donation Reminder Popup.
 *
 * Designed with frosted glassmorphism strictly matching [UpdateInfoDialog]:
 * - Tonal depth: Obsidian 85% alpha (92% AMOLED) with 24dp Haze background blur
 * - Specular border: 0.5dp at 16% white alpha
 * - Corner geometry: 28dp radius
 * - Header block: 20sp Bold title, 4dp gap, 13sp Normal subtitle (54% white)
 * - Subtle hairline divider: 0.5dp at 10% white alpha
 * - Primary action: 48dp solid white pill button with dark text
 * - Secondary action: Quiet text button with tactile touch feedback
 * - Organic spring entrance & dismiss physics
 */
@Composable
fun DonationReminderDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val isAmoled = LocalAmoledMode.current
    val windowDims = rememberWindowDimensions()
    val scrollState = rememberScrollState()
    val focusRequester = remember { FocusRequester() }

    val dialogProgress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    var isDismissing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (reduceMotion) {
            dialogProgress.snapTo(1f)
        } else {
            dialogProgress.animateTo(
                targetValue = 1f,
                animationSpec = EuthopiarMotionTokens.SpringDialogScale
            )
        }
        delay(60L)
        try {
            focusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    val dismissWithAnim: () -> Unit = {
        if (!isDismissing) {
            isDismissing = true
            coroutineScope.launch {
                if (reduceMotion) {
                    onDismiss()
                } else {
                    dialogProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = Motion.DurationExit, easing = HudExitEasing)
                    )
                    onDismiss()
                }
            }
        }
    }

    BackHandler { dismissWithAnim() }

    val animValue = dialogProgress.value
    val scrimAlpha = if (reduceMotion) EuthopiarGlassTokens.ScrimAlpha else (EuthopiarGlassTokens.ScrimAlpha * animValue).coerceIn(0f, EuthopiarGlassTokens.ScrimAlpha)
    val cardScale = if (reduceMotion) 1f else EuthopiarMotionTokens.DialogInitialScale + (1f - EuthopiarMotionTokens.DialogInitialScale) * animValue
    val cardTranslationY = if (reduceMotion) 0f else (1f - animValue) * 24f
    val cardAlpha = if (reduceMotion) 1f else animValue.coerceIn(0f, 1f)

    val maxDialogHeight = windowDims.dialogMaxHeight()

    val openDonationLink = {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(DonationConfig.BUY_ME_A_COFFEE_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = ClipData.newPlainText("Buy Me a Coffee Link", DonationConfig.BUY_ME_A_COFFEE_URL)
                clipboard.setPrimaryClip(clip)
                Toast.makeText(context, "No browser found. Link copied to clipboard", Toast.LENGTH_LONG).show()
            } catch (_: Exception) {
                Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show()
            }
        }
        dismissWithAnim()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .tvPopup()
            .zIndex(100f)
            .touchOnly()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = dismissWithAnim
            ),
        contentAlignment = Alignment.Center
    ) {
        // Scrim backdrop
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha))
        )

        // Modal Dialog Card
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = cardScale
                    scaleY = cardScale
                    translationY = cardTranslationY
                    alpha = cardAlpha
                }
                .adaptiveHorizontalSafePadding(baseStart = Dimens.spacing20, baseEnd = Dimens.spacing20, includeRailClearance = false)
                .widthIn(max = Dimens.maxDialogWidth)
                .fillMaxWidth()
                .heightIn(max = maxDialogHeight)
                .padding(vertical = Dimens.spacing16)
                .touchOnly()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { /* prevent modal dismiss on card click */ }
                )
                .euthopiarGlassCard(
                    shape = ShapeDialog,
                    hazeState = hazeState,
                    isAmoled = isAmoled,
                    useSpecularBrush = true
                )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                // Header Block matching UpdateInfoDialog
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Dimens.spacing24, vertical = Dimens.spacing20),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Enjoying 2%TV?",
                        style = AppGlassTypography.sheetTitle,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(Dimens.spacing4))

                    Text(
                        text = "Your support keeps 2%TV free & open source.",
                        style = AppGlassTypography.sheetSubtitle,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Subtle Hairline Divider
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(Dimens.HairlineWidth)
                        .background(EuthopiarColors.HairlineDivider)
                )

                // Scrollable Body Content
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = Dimens.spacing24, vertical = Dimens.spacing20),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // 160dp Rounded QR Card with Hairline
                    Box(
                        modifier = Modifier
                            .size(160.dp)
                            .clip(ShapeCard)
                            .background(Color.White)
                            .border(
                                width = Dimens.HairlineWidth,
                                color = EuthopiarColors.HairlineBorder,
                                shape = ShapeCard
                            )
                            .padding(Dimens.spacing8),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.qr_donation),
                            contentDescription = "Buy Me a Coffee QR Code",
                            modifier = Modifier.size(144.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(Dimens.spacing24))

                    // Primary Action: 48dp Solid White Pill
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(Dimens.buttonHeight)
                            .clip(ShapeFull)
                            .background(Color.White)
                            .focusRequester(focusRequester)
                            .tvFocusable(
                                shape = ShapeFull,
                                focusedScale = 1.02f,
                                focusedBorderColor = Accent
                            )
                            .pressable(
                                scaleDown = 0.98f,
                                onClickLabel = "Donate",
                                onClick = openDonationLink
                            )
                            .padding(horizontal = Dimens.spacing16),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "Donate",
                                style = AppGlassTypography.primaryButton,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(Dimens.spacing8))
                            Icon(
                                imageVector = LucideIcons.External,
                                contentDescription = null,
                                tint = EuthopiarColors.TextDark,
                                modifier = Modifier.size(Dimens.iconS)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(Dimens.spacing4))

                    // Secondary Action: Quiet Text Button with 48dp touch target
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = Dimens.minTouchTarget, minHeight = Dimens.minTouchTarget)
                            .clip(ShapeS)
                            .tvFocusable(shape = ShapeS, focusedScale = 1.02f)
                            .pressable(
                                scaleDown = 0.98f,
                                onClickLabel = "Maybe Later",
                                onClick = dismissWithAnim
                            )
                            .padding(horizontal = Dimens.spacing16, vertical = Dimens.spacing8),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Maybe Later",
                            style = AppGlassTypography.secondaryButton,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
