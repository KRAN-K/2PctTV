package com.euthopiar.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.euthopiar.data.profile.ProfileManager
import com.euthopiar.data.profile.ProfileType
import com.euthopiar.data.profile.UserProfile
import com.euthopiar.ui.components.tvFocusable
import com.euthopiar.ui.theme.AppFontFamily
import com.euthopiar.ui.theme.Dimens
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.EuthopiarGlassTokens
import com.euthopiar.ui.theme.LocalAmoledMode
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.Motion
import com.euthopiar.ui.theme.adaptiveHorizontalSafePadding
import com.euthopiar.ui.theme.euthopiarGlassCard
import com.euthopiar.ui.theme.rememberWindowDimensions
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Screen 2: "Who's watching?" Profile Screen.
 * - Static subtle indigo radial wash (disabled in AMOLED, zero idle animation loops).
 * - GPU-only phased entrance (`EaseOutQuint`) honoring [LocalReduceMotion] and proper `dp.toPx()` conversion.
 */
@Composable
fun ProfileManagementSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val profileManager = remember { ProfileManager.getInstance(context) }
    val profiles by profileManager.profiles.collectAsState()
    val activeProfile by profileManager.activeProfile.collectAsState()
    val haptic = LocalHapticFeedback.current

    val isAmoled = LocalAmoledMode.current
    val reduceMotion = LocalReduceMotion.current

    var editingProfile by remember { mutableStateOf<UserProfile?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }
    var pendingUnlockProfile by remember { mutableStateOf<UserProfile?>(null) }
    var profileToDelete by remember { mutableStateOf<UserProfile?>(null) }

    var enterTriggered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        enterTriggered = true
    }

    val coroutineScope = rememberCoroutineScope()
    var isDismissing by remember { mutableStateOf(false) }

    fun animateDismiss() {
        if (isDismissing) return
        isDismissing = true
        coroutineScope.launch {
            if (!reduceMotion) {
                delay(Motion.DurationExit.toLong())
            }
            onDismiss()
        }
    }

    BackHandler {
        animateDismiss()
    }

    val exitAlpha by animateFloatAsState(
        targetValue = if (isDismissing) 0f else 1f,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = Motion.DurationExit, easing = Motion.EaseOutQuint),
        label = "sheetExitAlpha"
    )

    val headlineAlpha by animateFloatAsState(
        targetValue = if (enterTriggered || reduceMotion) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = Motion.DurationEnter, easing = Motion.EaseOutQuint),
        label = "headlineAlpha"
    )

    val heroProgress by animateFloatAsState(
        targetValue = if (enterTriggered || reduceMotion) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = Motion.DurationEnter, delayMillis = 40, easing = Motion.EaseOutQuint),
        label = "heroProgress"
    )
    val heroScale = if (reduceMotion) 1f else (0.96f + 0.04f * heroProgress)

    val dockProgress by animateFloatAsState(
        targetValue = if (enterTriggered || reduceMotion) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = Motion.DurationEnter, delayMillis = 80, easing = Motion.EaseOutQuint),
        label = "dockProgress"
    )
    val dockSlidePx = with(density) { Dimens.spacing16.toPx() }

    val backgroundColor = if (isAmoled) ProfileGlassTokens.AmoledBackground else ProfileGlassTokens.BaseDarkBackground
    val sheetHazeState = rememberHazeState()

    Dialog(
        onDismissRequest = ::animateDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .graphicsLayer { alpha = exitAlpha }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(sheetHazeState)
                    .background(backgroundColor)
                    .then(
                        if (!isAmoled) {
                            Modifier.drawBehind {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        0.00f to ProfileGlassTokens.HazeIndigoBlob.copy(alpha = 0.14f),
                                        0.35f to ProfileGlassTokens.HazeIndigoBlob.copy(alpha = 0.07f),
                                        0.70f to ProfileGlassTokens.HazeIndigoBlob.copy(alpha = 0.02f),
                                        1.00f to Color.Transparent,
                                        center = Offset(size.width * 0.50f, size.height * 0.40f),
                                        radius = size.width * 0.75f
                                    )
                                )
                            }
                        } else Modifier
                    )
            )
            val windowDims = rememberWindowDimensions()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // 1. Top Area: Headline "Who's watching?" + "Done" glass pill
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .adaptiveHorizontalSafePadding(baseStart = Dimens.spacing24, baseEnd = Dimens.spacing24, includeRailClearance = false)
                        .padding(top = if (windowDims.isCompactHeight) Dimens.spacing12 else Dimens.spacing20),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = Dimens.maxContentWidth)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer { alpha = headlineAlpha }
                        ) {
                            if (windowDims.isCompactHeight) {
                                Text(
                                    text = "Who's watching?",
                                    style = TextStyle(
                                        fontFamily = AppFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 26.sp,
                                        lineHeight = 28.sp,
                                        letterSpacing = (-0.02).sp,
                                        color = Color.White
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Text(
                                    text = "Who's",
                                    style = TextStyle(
                                        fontFamily = AppFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 40.sp,
                                        lineHeight = 40.sp,
                                        letterSpacing = (-0.03).sp,
                                        color = Color.White
                                    ),
                                    maxLines = 1
                                )
                                Text(
                                    text = "watching?",
                                    style = TextStyle(
                                        fontFamily = AppFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 40.sp,
                                        lineHeight = 40.sp,
                                        letterSpacing = (-0.03).sp,
                                        color = Color.White
                                    ),
                                    maxLines = 1
                                )
                            }
                        }

                        ProfileGlassPill(
                            text = "Done",
                            onClick = ::animateDismiss,
                            visualHeight = 36.dp,
                            horizontalPadding = Dimens.spacing16,
                            fontSize = 13
                        )
                    }
                }

                // 2. Center Focus Area
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .adaptiveHorizontalSafePadding(baseStart = Dimens.spacing24, baseEnd = Dimens.spacing24, includeRailClearance = false),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = activeProfile,
                        transitionSpec = {
                            if (reduceMotion) {
                                EnterTransition.None.togetherWith(ExitTransition.None)
                            } else {
                                (fadeIn(tween(Motion.DurationEnter, easing = Motion.EaseOutQuint)) +
                                    scaleIn(tween(Motion.DurationEnter, easing = Motion.EaseOutQuint), initialScale = 0.96f))
                                    .togetherWith(fadeOut(tween(Motion.DurationExit, easing = Motion.EaseOutQuint)))
                            }
                        },
                        label = "HeroProfileCrossfade"
                    ) { currentProfile ->
                        if (windowDims.isCompactHeight) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Dimens.spacing24),
                                modifier = Modifier.graphicsLayer {
                                    alpha = heroProgress
                                    scaleX = heroScale
                                    scaleY = heroScale
                                }
                            ) {
                                AvatarWithThinRing(
                                    avatarId = currentProfile.avatarId,
                                    avatarSize = 104.dp,
                                    ringGap = Dimens.spacing8,
                                    ringBorderWidth = EuthopiarGlassTokens.HairlineWidth,
                                    ringColor = EuthopiarGlassTokens.HairlineBorder,
                                    onClick = {
                                        editingProfile = currentProfile
                                        isCreatingNew = false
                                    }
                                )

                                Column(
                                    horizontalAlignment = Alignment.Start,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = currentProfile.name,
                                        style = TextStyle(
                                            fontFamily = AppFontFamily,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 24.sp,
                                            lineHeight = 28.sp,
                                            letterSpacing = (-0.02).sp,
                                            color = Color.White
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Spacer(modifier = Modifier.height(Dimens.spacing8))

                                    ProfileGlassChip(
                                        text = if (currentProfile.isKids) "Kids" else currentProfile.type.displayName,
                                        showLockIcon = currentProfile.isPinLocked
                                    )

                                    Spacer(modifier = Modifier.height(Dimens.spacing12))

                                    ProfileGlassPill(
                                        text = "Edit profile",
                                        icon = Icons.Outlined.Edit,
                                        visualHeight = Dimens.spacing40,
                                        horizontalPadding = Dimens.spacing20,
                                        fontSize = 13,
                                        onClick = {
                                            try {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            } catch (_: Exception) {}
                                            editingProfile = currentProfile
                                            isCreatingNew = false
                                        }
                                    )
                                }
                            }
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.graphicsLayer {
                                    alpha = heroProgress
                                    scaleX = heroScale
                                    scaleY = heroScale
                                }
                            ) {
                                AvatarWithThinRing(
                                    avatarId = currentProfile.avatarId,
                                    avatarSize = 150.dp,
                                    ringGap = Dimens.spacing12,
                                    ringBorderWidth = EuthopiarGlassTokens.HairlineWidth,
                                    ringColor = EuthopiarGlassTokens.HairlineBorder,
                                    onClick = {
                                        editingProfile = currentProfile
                                        isCreatingNew = false
                                    }
                                )

                                Spacer(modifier = Modifier.height(Dimens.spacing24))

                                Text(
                                    text = currentProfile.name,
                                    style = TextStyle(
                                        fontFamily = AppFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 30.sp,
                                        lineHeight = 34.sp,
                                        letterSpacing = (-0.02).sp,
                                        color = Color.White
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Spacer(modifier = Modifier.height(Dimens.spacing8))

                                ProfileGlassChip(
                                    text = if (currentProfile.isKids) "Kids" else currentProfile.type.displayName,
                                    showLockIcon = currentProfile.isPinLocked
                                )

                                Spacer(modifier = Modifier.height(Dimens.spacing20))

                                ProfileGlassPill(
                                    text = "Edit profile",
                                    icon = Icons.Outlined.Edit,
                                    visualHeight = 44.dp,
                                    horizontalPadding = Dimens.spacing24,
                                    fontSize = 14,
                                    onClick = {
                                        try {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        } catch (_: Exception) {}
                                        editingProfile = currentProfile
                                        isCreatingNew = false
                                    }
                                )
                            }
                        }
                    }
                }

                // 3. Bottom Switcher Dock
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .adaptiveHorizontalSafePadding(baseStart = Dimens.spacing16, baseEnd = Dimens.spacing16, includeRailClearance = false)
                        .padding(bottom = if (windowDims.isCompactHeight) Dimens.spacing12 else Dimens.spacing40)
                        .graphicsLayer {
                            translationY = (1f - dockProgress) * dockSlidePx
                            alpha = dockProgress
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val dockScrollState = rememberScrollState()

                    LaunchedEffect(activeProfile.id, profiles) {
                        val selectedIndex = profiles.indexOfFirst { it.id == activeProfile.id }
                        if (selectedIndex >= 0 && dockScrollState.maxValue > 0) {
                            val itemPx = with(density) { 70.dp.toPx() }
                            val targetScroll = (selectedIndex * itemPx - itemPx).coerceIn(0f, dockScrollState.maxValue.toFloat()).toInt()
                            if (reduceMotion) {
                                dockScrollState.scrollTo(targetScroll)
                            } else {
                                dockScrollState.animateScrollTo(targetScroll)
                            }
                        }
                    }

                    val fadeBgColor = if (isAmoled) ProfileGlassTokens.AmoledBackground else ProfileGlassTokens.BaseDarkBackground
                    Box(
                        modifier = Modifier
                            .height(76.dp)
                            .euthopiarGlassCard(
                                shape = RoundedCornerShape(38.dp),
                                hazeState = sheetHazeState,
                                useSpecularBrush = true
                            )
                            .drawWithContent {
                                drawContent()
                                if (dockScrollState.maxValue > 0) {
                                    val fadeW = Dimens.spacing20.toPx()
                                    if (dockScrollState.value > 0) {
                                        drawRect(
                                            brush = Brush.horizontalGradient(
                                                0f to fadeBgColor.copy(alpha = 0.80f),
                                                1f to Color.Transparent,
                                                startX = 0f,
                                                endX = fadeW
                                            )
                                        )
                                    }
                                    if (dockScrollState.value < dockScrollState.maxValue) {
                                        drawRect(
                                            brush = Brush.horizontalGradient(
                                                0f to Color.Transparent,
                                                1f to fadeBgColor.copy(alpha = 0.80f),
                                                startX = size.width - fadeW,
                                                endX = size.width
                                            )
                                        )
                                    }
                                }
                            }
                            .padding(horizontal = Dimens.spacing16),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(dockScrollState),
                            horizontalArrangement = Arrangement.spacedBy(Dimens.spacing12),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            profiles.forEach { profile ->
                                val isSelected = profile.id == activeProfile.id

                                val avatarOpacity by animateFloatAsState(
                                    targetValue = if (isSelected) 1.0f else 0.70f,
                                    animationSpec = if (reduceMotion) snap() else tween(durationMillis = Motion.DurationExit, easing = Motion.EaseOutQuint),
                                    label = "dockAvatarOpacity_${profile.id}"
                                )

                                Box(
                                    modifier = Modifier
                                        .size(Dimens.spacing56)
                                        .semantics {
                                            this.role = Role.Tab
                                            this.selected = isSelected
                                            this.contentDescription = "${profile.name}, ${if (isSelected) "selected" else "not selected"}"
                                        }
                                        .tvFocusable(shape = CircleShape)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.Tab,
                                            onClick = {
                                                if (!isSelected) {
                                                    try {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    } catch (_: Exception) {}
                                                    if (profile.isPinLocked) {
                                                        pendingUnlockProfile = profile
                                                    } else {
                                                        profileManager.unlockProfile(profile.id)
                                                        profileManager.switchProfile(profile.id)
                                                    }
                                                }
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier.graphicsLayer { alpha = avatarOpacity },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AvatarWithThinRing(
                                            avatarId = profile.avatarId,
                                            avatarSize = Dimens.spacing48,
                                            ringGap = Dimens.spacing2,
                                            ringBorderWidth = EuthopiarGlassTokens.HairlineWidth,
                                            ringColor = Color.Transparent,
                                            isSelected = isSelected
                                        )

                                        if (profile.isPinLocked) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .size(Dimens.spacing16)
                                                    .clip(CircleShape)
                                                    .background(ProfileGlassTokens.BaseDarkBackground)
                                                    .border(ProfileGlassTokens.HairlineWidthDp, Color.White.copy(alpha = 0.25f), CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Lock,
                                                    contentDescription = "Locked",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(10.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (profiles.size < 5) {
                                DashedCircleButton(
                                    size = Dimens.spacing56,
                                    iconSize = Dimens.iconM,
                                    contentDescription = "Add Profile",
                                    onClick = {
                                        try {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        } catch (_: Exception) {}
                                        editingProfile = null
                                        isCreatingNew = true
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isCreatingNew || editingProfile != null) {
        ProfileStudioSheet(
            existingProfile = editingProfile,
            canDelete = editingProfile != null && profiles.size > 1 &&
                editingProfile?.type != ProfileType.ADMIN &&
                editingProfile?.id != "default_user" &&
                editingProfile?.id != "primary_profile",
            onDismiss = {
                editingProfile = null
                isCreatingNew = false
            },
            onSave = { name, avatarId, role, isKids, plainPin, pinHash ->
                if (editingProfile != null) {
                    val updated = editingProfile!!.copy(
                        name = name,
                        avatarId = avatarId,
                        avatarPresetId = avatarId,
                        type = role,
                        isKids = isKids,
                        pin = plainPin,
                        pinHash = pinHash,
                        isLocked = !pinHash.isNullOrBlank() || !plainPin.isNullOrBlank()
                    )
                    profileManager.updateProfile(updated)
                } else {
                    profileManager.addProfile(
                        name = name,
                        avatarPresetId = avatarId,
                        pin = plainPin,
                        pinHash = pinHash,
                        isKids = isKids,
                        type = role
                    )
                }
                editingProfile = null
                isCreatingNew = false
            },
            onDelete = {
                editingProfile?.let { prof ->
                    profileManager.deleteProfile(prof.id)
                }
                editingProfile = null
                isCreatingNew = false
            }
        )
    }

    pendingUnlockProfile?.let { targetProfile ->
        PinChallengeDialog(
            profile = targetProfile,
            onDismissRequest = { pendingUnlockProfile = null },
            onSuccess = {
                profileManager.unlockProfile(targetProfile.id)
                profileManager.switchProfile(targetProfile.id)
                pendingUnlockProfile = null
            }
        )
    }

    profileToDelete?.let { profile ->
        GlassConfirmDialog(
            title = "Delete this profile?",
            message = "Are you sure you want to delete profile \"${profile.name}\"? All history and watchlists associated with this profile will be permanently removed.",
            confirmText = "Delete",
            cancelText = "Keep",
            isDestructive = true,
            onConfirm = {
                profileManager.deleteProfile(profile.id)
                profileToDelete = null
            },
            onDismiss = { profileToDelete = null }
        )
    }
}
