package com.euthopiar.ui.profile

import com.euthopiar.ui.components.tvPopup
import com.euthopiar.ui.components.touchOnly
import com.euthopiar.ui.components.TvFocusIndication
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.euthopiar.data.profile.CustomAvatarRepository
import com.euthopiar.data.profile.ProfileManager
import com.euthopiar.data.profile.ProfileType
import com.euthopiar.data.profile.UserProfile
import com.euthopiar.data.profile.defaultAvatarPresets
import com.euthopiar.data.profile.hashPin
import com.euthopiar.ui.theme.AppFontFamily
import com.euthopiar.ui.theme.AppGlassTypography
import com.euthopiar.ui.theme.ApplyWindowBlurEffect
import com.euthopiar.ui.theme.Dimens
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.EuthopiarGlassTokens
import com.euthopiar.ui.theme.EuthopiarMotionTokens
import com.euthopiar.ui.theme.LocalAmoledMode
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.LocalUiBlurEnabled
import com.euthopiar.ui.theme.Motion
import com.euthopiar.ui.theme.ShapeM
import com.euthopiar.ui.theme.ShapeSheet
import com.euthopiar.ui.theme.adaptiveHorizontalSafePadding
import com.euthopiar.ui.theme.euthopiarGlassCard
import com.euthopiar.ui.theme.isLowEndHardware
import com.euthopiar.ui.theme.pressable
import com.euthopiar.ui.theme.rememberWindowDimensions
import com.euthopiar.ui.theme.tabularNumbers
import kotlinx.coroutines.launch

/**
 * Screen 3: New Profile / Edit Profile Frosted Glass Bottom Sheet.
 * - Clean sentence-case section labels, tabular counters, >=48dp touch targets
 * - GPU-only sheet slide/drag, origin-aware role dropdown, and [LocalReduceMotion] compliance
 */
@Composable
fun ProfileStudioSheet(
    existingProfile: UserProfile?,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, avatarId: String, role: ProfileType, isKids: Boolean, pin: String?, pinHash: String?) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isAmoled = LocalAmoledMode.current
    val reduceMotion = LocalReduceMotion.current

    val profileManager = remember { ProfileManager.getInstance(context) }
    val existingProfiles by profileManager.profiles.collectAsState()

    val initialName = remember { existingProfile?.name ?: "" }
    val initialAvatarId = remember { existingProfile?.avatarId ?: "avatar_1" }
    val initialRole = remember { existingProfile?.type ?: ProfileType.STANDARD }
    // Only the built-in Master profile may retain the owner role; new profiles cannot self-promote.
    val availableRoles = remember(existingProfile?.id) {
        if (existingProfile?.id == "default_user") ProfileType.entries else ProfileType.entries.filterNot { it == ProfileType.ADMIN }
    }
    val initialIsKids = remember { existingProfile?.isKidsProfile ?: false }
    val initialPinHash = remember { existingProfile?.pinHash }
    val initialPlainPin = remember { existingProfile?.pin }

    var name by remember { mutableStateOf(initialName) }
    var selectedAvatarId by remember { mutableStateOf(initialAvatarId) }
    var selectedRole by remember { mutableStateOf(initialRole) }
    var isKids by remember { mutableStateOf(initialIsKids) }
    var pinHash by remember { mutableStateOf(initialPinHash) }
    var plainPin by remember { mutableStateOf(initialPlainPin) }

    val isPinSet = !pinHash.isNullOrBlank() || !plainPin.isNullOrBlank()

    var showPinCreator by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var roleDropdownExpanded by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var avatarError by remember { mutableStateOf<String?>(null) }
    var isNameFocused by remember { mutableStateOf(false) }

    var pendingCropBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val bitmap = ImageCropUtils.loadBitmapFromUri(context, uri)
            if (bitmap != null) {
                avatarError = null
                pendingCropBitmap = bitmap
            } else {
                avatarError = "Unable to load that image. Choose another photo."
            }
        }
    }

    val hasUnsavedChanges = name.trim() != initialName.trim() ||
        selectedAvatarId != initialAvatarId ||
        selectedRole != initialRole ||
        isKids != initialIsKids ||
        pinHash != initialPinHash ||
        plainPin != initialPlainPin

    val coroutineScope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
    val initialOffsetPx = if (reduceMotion) 0f else (screenHeightPx * 1.15f).coerceAtLeast(2400f)

    val sheetAnimOffsetY = remember { Animatable(initialOffsetPx) }
    val scrimAnimAlpha = remember { Animatable(if (reduceMotion) EuthopiarGlassTokens.ScrimAlpha else 0f) }
    var isClosingSheet by remember { mutableStateOf(false) }
    val velocityTracker = remember { VelocityTracker() }

    LaunchedEffect(Unit) {
        if (!reduceMotion && !isClosingSheet) {
            launch {
                scrimAnimAlpha.animateTo(
                    targetValue = EuthopiarGlassTokens.ScrimAlpha,
                    animationSpec = tween(durationMillis = Motion.DurationEnter, easing = Motion.EaseOutQuint)
                )
            }
            sheetAnimOffsetY.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = Motion.DurationSheetEnter, easing = Motion.EaseOutQuint)
            )
        } else {
            scrimAnimAlpha.snapTo(EuthopiarGlassTokens.ScrimAlpha)
            sheetAnimOffsetY.snapTo(0f)
        }
    }

    fun animateDismiss(initialVelocity: Float = 0f, onComplete: () -> Unit) {
        if (isClosingSheet) return
        isClosingSheet = true
        focusManager.clearFocus()
        keyboardController?.hide()
        coroutineScope.launch {
            if (!reduceMotion) {
                val exitTarget = (screenHeightPx * 1.15f).coerceAtLeast(2400f)
                val scrimJob = launch {
                    scrimAnimAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = Motion.DurationExit, easing = LinearEasing)
                    )
                }
                val sheetJob = launch {
                    if (initialVelocity > 0f) {
                        sheetAnimOffsetY.animateTo(
                            targetValue = exitTarget,
                            initialVelocity = initialVelocity,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    } else {
                        sheetAnimOffsetY.animateTo(
                            targetValue = exitTarget,
                            animationSpec = tween(durationMillis = Motion.DurationSheetExit, easing = Motion.DrawerCurve)
                        )
                    }
                }
                scrimJob.join()
                sheetJob.join()
            }
            onComplete()
        }
    }

    fun attemptDismiss(initialVelocity: Float = 0f) {
        if (isClosingSheet) return
        if (hasUnsavedChanges) {
            showDiscardConfirm = true
        } else {
            animateDismiss(initialVelocity = initialVelocity) { onDismiss() }
        }
    }

    BackHandler {
        attemptDismiss()
    }

    fun handleSave() {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            validationError = "Enter a name"
            return
        }

        val isDuplicate = existingProfiles.any {
            it.id != existingProfile?.id && it.name.trim().equals(trimmedName, ignoreCase = true)
        }
        if (isDuplicate) {
            validationError = "That name is already taken"
            return
        }

        validationError = null
        isSaving = true
        animateDismiss {
            onSave(trimmedName, selectedAvatarId, selectedRole, isKids, plainPin, pinHash)
        }
    }

    Dialog(
        onDismissRequest = { attemptDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = true
        )
    ) {
        ApplyWindowBlurEffect()
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize()
        ) {
            val fullHeightPx = constraints.maxHeight.toFloat()
            val effectiveTargetExit = (fullHeightPx * 1.15f).coerceAtLeast(screenHeightPx)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .tvPopup()
                    .drawBehind {
                        drawRect(Color.Black.copy(alpha = scrimAnimAlpha.value))
                    }
                    .touchOnly()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { attemptDismiss() }
                    ),
                contentAlignment = Alignment.BottomCenter
            ) {
                val windowDims = rememberWindowDimensions()
                val sheetBlurEnabled = LocalUiBlurEnabled.current && !LocalContext.current.isLowEndHardware()
                Box(
                    modifier = modifier
                        .adaptiveHorizontalSafePadding(includeRailClearance = false)
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .fillMaxHeight(if (windowDims.isCompactHeight) 0.94f else 0.90f)
                        .graphicsLayer {
                            translationY = sheetAnimOffsetY.value
                        }
                        .euthopiarGlassCard(
                            shape = ShapeSheet,
                            blurRadius = EuthopiarGlassTokens.BlurRadius,
                            useSpecularBrush = true
                        )
                        .touchOnly()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .statusBarsPadding()
                        .imePadding()
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // 1. Drag Handle & Header Area
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(Unit) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            velocityTracker.resetTracking()
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            if (isClosingSheet) return@detectVerticalDragGestures
                                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                                            val newY = (sheetAnimOffsetY.value + dragAmount).coerceAtLeast(0f)
                                            coroutineScope.launch {
                                                sheetAnimOffsetY.snapTo(newY)
                                                val dragProgress = (newY / (effectiveTargetExit * 0.40f)).coerceIn(0f, 1f)
                                                scrimAnimAlpha.snapTo((1f - dragProgress) * EuthopiarGlassTokens.ScrimAlpha)
                                            }
                                        },
                                        onDragEnd = {
                                            if (isClosingSheet) return@detectVerticalDragGestures
                                            val velocityY = velocityTracker.calculateVelocity().y
                                            val dismissThresholdPx = with(density) { 110.dp.toPx() }
                                            if (sheetAnimOffsetY.value > dismissThresholdPx || velocityY > 1200f) {
                                                attemptDismiss(initialVelocity = velocityY.coerceAtLeast(0f))
                                            } else {
                                                coroutineScope.launch {
                                                    launch {
                                                        sheetAnimOffsetY.animateTo(
                                                            targetValue = 0f,
                                                            animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringSheet
                                                        )
                                                    }
                                                    launch {
                                                        scrimAnimAlpha.animateTo(
                                                            targetValue = EuthopiarGlassTokens.ScrimAlpha,
                                                            animationSpec = tween(durationMillis = Motion.DurationEnter, easing = Motion.EaseOutQuint)
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        onDragCancel = {
                                            if (isClosingSheet) return@detectVerticalDragGestures
                                            coroutineScope.launch {
                                                launch {
                                                    sheetAnimOffsetY.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringSheet
                                                    )
                                                }
                                                launch {
                                                    scrimAnimAlpha.animateTo(
                                                        targetValue = EuthopiarGlassTokens.ScrimAlpha,
                                                        animationSpec = tween(durationMillis = Motion.DurationEnter, easing = Motion.EaseOutQuint)
                                                    )
                                                }
                                            }
                                        }
                                    )
                                }
                                .padding(horizontal = Dimens.spacing24)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = Dimens.spacing12, bottom = Dimens.spacing12),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = Dimens.dragHandleWidth, height = Dimens.dragHandleHeight)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.30f))
                                )
                            }

                            Text(
                                text = if (existingProfile != null) "Edit profile" else "New profile",
                                style = TextStyle(
                                    fontFamily = AppFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 26.sp,
                                    lineHeight = 30.sp,
                                    letterSpacing = (-0.02).sp,
                                    color = Color.White
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(modifier = Modifier.height(Dimens.spacing4))

                            Text(
                                text = if (existingProfile != null) existingProfile.name else "Customize avatar and preferences",
                                style = AppGlassTypography.caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(modifier = Modifier.height(Dimens.spacing16))
                        }

                        // 2. Scrollable Middle Body
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = Dimens.spacing24)
                        ) {
                            // Live Preview Row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = Dimens.spacing4),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AvatarWithThinRing(
                                    avatarId = selectedAvatarId,
                                    avatarSize = Dimens.spacing64,
                                    ringGap = Dimens.spacing4,
                                    ringBorderWidth = EuthopiarGlassTokens.HairlineWidth,
                                    ringColor = EuthopiarGlassTokens.HairlineBorder
                                )

                                Spacer(modifier = Modifier.width(Dimens.spacing16))

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = if (name.isBlank()) "Profile name" else name.trim(),
                                        style = TextStyle(
                                            fontFamily = AppFontFamily,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 20.sp,
                                            lineHeight = 24.sp,
                                            color = if (name.isBlank()) EuthopiarColors.TextWhite42 else Color.White
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Spacer(modifier = Modifier.height(Dimens.spacing8))

                                    ProfileGlassChip(
                                        text = if (isKids) "Kids" else selectedRole.displayName,
                                        showLockIcon = isPinSet
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(Dimens.spacing24))

                            // 3. Avatar Section
                            Text(
                                text = "Avatar",
                                style = AppGlassTypography.sectionLabel
                            )

                            Spacer(modifier = Modifier.height(Dimens.spacing8))
                            HairlineDivider()
                            Spacer(modifier = Modifier.height(Dimens.spacing16))

                            val allAvatarItems = defaultAvatarPresets
                            val isCustomAvatarSelected = selectedAvatarId.startsWith("custom:")

                            Column(
                                verticalArrangement = Arrangement.spacedBy(Dimens.spacing12),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    for (i in 0 until minOf(5, allAvatarItems.size)) {
                                        val preset = allAvatarItems[i]
                                        val isSelected = selectedAvatarId == preset.id
                                        Box(
                                            modifier = Modifier.size(52.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            AvatarWithThinRing(
                                                avatarId = preset.id,
                                                avatarSize = Dimens.spacing48,
                                                ringGap = Dimens.spacing2,
                                                isSelected = isSelected,
                                                showSelectedCheck = true,
                                                isAvatarOption = true,
                                                onClick = {
                                                    selectedAvatarId = preset.id
                                                    validationError = null
                                                    avatarError = null
                                                }
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    for (i in 5 until allAvatarItems.size) {
                                        val preset = allAvatarItems[i]
                                        val isSelected = selectedAvatarId == preset.id
                                        Box(
                                            modifier = Modifier.size(52.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            AvatarWithThinRing(
                                                avatarId = preset.id,
                                                avatarSize = Dimens.spacing48,
                                                ringGap = Dimens.spacing2,
                                                isSelected = isSelected,
                                                showSelectedCheck = true,
                                                isAvatarOption = true,
                                                onClick = {
                                                    selectedAvatarId = preset.id
                                                    validationError = null
                                                    avatarError = null
                                                }
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier.size(52.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isCustomAvatarSelected) {
                                            AvatarWithThinRing(
                                                avatarId = selectedAvatarId,
                                                avatarSize = Dimens.spacing48,
                                                ringGap = Dimens.spacing2,
                                                isSelected = true,
                                                showSelectedCheck = true,
                                                isAvatarOption = true,
                                                onClick = {
                                                    galleryLauncher.launch("image/*")
                                                }
                                            )
                                        } else {
                                            DashedCircleButton(
                                                size = Dimens.spacing48,
                                                iconSize = Dimens.iconM,
                                                contentDescription = "Upload custom photo",
                                                onClick = {
                                                    galleryLauncher.launch("image/*")
                                                }
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier.size(52.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isCustomAvatarSelected) {
                                            DashedCircleButton(
                                                size = Dimens.spacing48,
                                                iconSize = Dimens.iconM,
                                                contentDescription = "Upload new custom photo",
                                                onClick = {
                                                    galleryLauncher.launch("image/*")
                                                }
                                            )
                                        } else {
                                            Spacer(modifier = Modifier.size(52.dp))
                                        }
                                    }
                                }
                            }

                            if (avatarError != null) {
                                Spacer(modifier = Modifier.height(Dimens.spacing8))
                                Text(
                                    text = avatarError!!,
                                    style = AppGlassTypography.caption.copy(color = EuthopiarColors.DestructiveText)
                                )
                            }

                            Spacer(modifier = Modifier.height(Dimens.spacing24))

                            // 4. Profile Name Section
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Profile name",
                                    style = AppGlassTypography.sectionLabel
                                )

                                Text(
                                    text = "${name.length}/20",
                                    style = AppGlassTypography.caption.copy(
                                        fontSize = 11.sp,
                                        color = EuthopiarColors.TextWhite45
                                    ).tabularNumbers(),
                                    modifier = Modifier.semantics {
                                        this.contentDescription = if (name.length >= 18) {
                                            "${name.length} of 20 characters, approaching limit"
                                        } else {
                                            "${name.length} of 20 characters"
                                        }
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(Dimens.spacing8))

                            val fieldBorderColor = when {
                                validationError != null -> EuthopiarColors.DestructiveText
                                isNameFocused -> EuthopiarColors.HairlineBorderActive
                                else -> EuthopiarGlassTokens.HairlineBorder
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(Dimens.buttonHeight)
                                    .clip(ShapeM)
                                    .background(EuthopiarColors.SurfaceSubtle)
                                    .border(EuthopiarGlassTokens.HairlineWidth, fieldBorderColor, ShapeM)
                                    .padding(start = Dimens.spacing16, end = Dimens.spacing4),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (name.isEmpty()) {
                                            Text(
                                                text = "Living Room",
                                                style = TextStyle(
                                                    fontFamily = AppFontFamily,
                                                    fontWeight = FontWeight.Normal,
                                                    fontSize = 15.sp,
                                                    color = EuthopiarColors.TextWhite42
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        BasicTextField(
                                            value = name,
                                            onValueChange = {
                                                if (it.length <= 20) {
                                                    name = it
                                                    if (validationError != null) validationError = null
                                                }
                                            },
                                            singleLine = true,
                                            cursorBrush = SolidColor(Color.White),
                                            textStyle = TextStyle(
                                                fontFamily = AppFontFamily,
                                                fontWeight = FontWeight.Normal,
                                                fontSize = 15.sp,
                                                color = Color.White
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .onFocusChanged { isNameFocused = it.isFocused }
                                        )
                                    }

                                    if (name.isNotEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .size(Dimens.minTouchTarget)
                                                .pressable(
                                                    scaleDown = EuthopiarMotionTokens.PressScaleCompact,
                                                    role = Role.Button,
                                                    onClickLabel = "Clear text",
                                                    onClick = {
                                                        name = ""
                                                        validationError = null
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = "Clear",
                                                tint = EuthopiarColors.TextWhite54,
                                                modifier = Modifier.size(Dimens.iconM)
                                            )
                                        }
                                    }
                                }
                            }

                            if (validationError != null) {
                                Spacer(modifier = Modifier.height(Dimens.spacing4))
                                Text(
                                    text = validationError ?: "",
                                    style = AppGlassTypography.caption.copy(color = EuthopiarColors.DestructiveText),
                                    modifier = Modifier.padding(start = Dimens.spacing4)
                                )
                            }

                            Spacer(modifier = Modifier.height(Dimens.spacing24))

                            // 5. Profile Role Section
                            Text(
                                text = "Profile role",
                                style = AppGlassTypography.sectionLabel
                            )

                            Spacer(modifier = Modifier.height(Dimens.spacing8))

                            var fieldWidthPx by remember { mutableStateOf(0) }
                            var isRolePopupRendered by remember { mutableStateOf(false) }
                            val rolePopupProgress = remember { Animatable(0f) }

                            val chevronRotation by animateFloatAsState(
                                targetValue = if (roleDropdownExpanded) 180f else 0f,
                                animationSpec = if (reduceMotion) snap() else tween(Motion.DurationPopoverEnter, easing = Motion.EaseOutQuint),
                                label = "chevronRotation"
                            )

                            LaunchedEffect(roleDropdownExpanded, reduceMotion) {
                                if (roleDropdownExpanded) {
                                    isRolePopupRendered = true
                                    if (reduceMotion) {
                                        rolePopupProgress.snapTo(1f)
                                    } else {
                                        rolePopupProgress.animateTo(1f, EuthopiarMotionTokens.SpringDialogScale)
                                    }
                                } else if (isRolePopupRendered) {
                                    if (reduceMotion) {
                                        rolePopupProgress.snapTo(0f)
                                        isRolePopupRendered = false
                                    } else {
                                        rolePopupProgress.animateTo(0f, tween(Motion.DurationPopoverExit, easing = Motion.EaseOutQuint))
                                        isRolePopupRendered = false
                                    }
                                }
                            }

                            Box(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(Dimens.spacing56)
                                        .onGloballyPositioned { fieldWidthPx = it.size.width }
                                        .pressable(
                                            scaleDown = EuthopiarMotionTokens.PressScaleLarge,
                                            role = Role.DropdownList,
                                            onClick = { roleDropdownExpanded = !roleDropdownExpanded }
                                        )
                                        .clip(ShapeM)
                                        .background(EuthopiarColors.SurfaceSubtle)
                                        .border(EuthopiarGlassTokens.HairlineWidth, EuthopiarGlassTokens.HairlineBorder, ShapeM)
                                        .padding(horizontal = Dimens.spacing16),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = selectedRole.displayName,
                                            style = TextStyle(
                                                fontFamily = AppFontFamily,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 15.sp,
                                                lineHeight = 18.sp,
                                                color = Color.White
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(Dimens.spacing2))
                                        Text(
                                            text = selectedRole.description,
                                            style = AppGlassTypography.caption,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(Dimens.spacing8))

                                    Icon(
                                        imageVector = Icons.Outlined.KeyboardArrowDown,
                                        contentDescription = "Select role",
                                        tint = EuthopiarColors.TextWhite54,
                                        modifier = Modifier
                                            .size(Dimens.iconM)
                                            .graphicsLayer { rotationZ = chevronRotation }
                                    )
                                }

                                if (isRolePopupRendered) {
                                    val progress = rolePopupProgress.value
                                    val menuAlpha = progress.coerceIn(0f, 1f)
                                    val menuScale = if (reduceMotion) 1f else EuthopiarMotionTokens.PopoverInitialScale + (1f - EuthopiarMotionTokens.PopoverInitialScale) * progress
                                    val menuTranslationY = if (reduceMotion) 0f else (1f - progress) * with(density) { (-6).dp.toPx() }

                                    Popup(
                                        alignment = Alignment.TopStart,
                                        offset = IntOffset(0, with(density) { 60.dp.roundToPx() }),
                                        onDismissRequest = { roleDropdownExpanded = false },
                                        properties = PopupProperties(focusable = true)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .then(if (fieldWidthPx > 0) Modifier.width(with(density) { fieldWidthPx.toDp() }) else Modifier.fillMaxWidth())
                                                .graphicsLayer {
                                                    alpha = menuAlpha
                                                    scaleX = menuScale
                                                    scaleY = menuScale
                                                    translationY = menuTranslationY
                                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                                }
                                                .euthopiarGlassCard(
                                                    shape = ShapeM,
                                                    useSpecularBrush = true
                                                )
                                                .padding(vertical = Dimens.spacing4)
                                        ) {
                                            Column {
                                                availableRoles.forEachIndexed { index, roleOption ->
                                                    val isSelected = selectedRole == roleOption
                                                    val itemInteractionSource = remember { MutableInteractionSource() }
                                                    val isItemPressed by itemInteractionSource.collectIsPressedAsState()
                                                    val itemScale by animateFloatAsState(
                                                        targetValue = if (isItemPressed && !reduceMotion) 0.98f else 1f,
                                                        animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringPress,
                                                        label = "roleItemScale_${roleOption.name}"
                                                    )

                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .defaultMinSize(minHeight = Dimens.minTouchTarget)
                                                            .graphicsLayer {
                                                                scaleX = itemScale
                                                                scaleY = itemScale
                                                            }
                                                            .clickable(
                                                                interactionSource = itemInteractionSource,
                                                                indication = TvFocusIndication,
                                                                role = Role.Button,
                                                                onClick = {
                                                                    selectedRole = roleOption
                                                                    isKids = (roleOption == ProfileType.KIDS)
                                                                    roleDropdownExpanded = false
                                                                }
                                                            )
                                                            .padding(horizontal = Dimens.spacing16, vertical = Dimens.spacing12),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = roleOption.displayName,
                                                                style = TextStyle(
                                                                    fontFamily = AppFontFamily,
                                                                    fontWeight = FontWeight.Medium,
                                                                    fontSize = 15.sp,
                                                                    color = Color.White
                                                                ),
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                text = roleOption.description,
                                                                style = AppGlassTypography.caption,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }

                                                        if (isSelected) {
                                                            Spacer(modifier = Modifier.width(Dimens.spacing8))
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(Dimens.spacing20)
                                                                    .aspectRatio(1f)
                                                                    .clip(CircleShape)
                                                                    .background(Color.White),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Outlined.Check,
                                                                    contentDescription = "Selected",
                                                                    tint = EuthopiarColors.TextDark,
                                                                    modifier = Modifier.size(Dimens.iconXS)
                                                                )
                                                            }
                                                        }
                                                    }

                                                    if (index < availableRoles.size - 1) {
                                                        HorizontalDivider(
                                                            thickness = EuthopiarGlassTokens.HairlineWidth,
                                                            color = EuthopiarGlassTokens.HairlineDivider,
                                                            modifier = Modifier.padding(horizontal = Dimens.spacing16)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(Dimens.spacing24))

                            // 6. Hairline-divided Toggle Rows
                            HairlineDivider()

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = Dimens.spacing12),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = Dimens.spacing12)
                                ) {
                                    Text(
                                        text = "Kids profile",
                                        style = TextStyle(
                                            fontFamily = AppFontFamily,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 15.sp,
                                            lineHeight = 18.sp,
                                            color = Color.White
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(Dimens.spacing2))
                                    Text(
                                        text = "Filter catalog for younger viewers",
                                        style = AppGlassTypography.caption,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                ProfileGlassToggle(
                                    checked = isKids,
                                    onCheckedChange = { checked ->
                                        isKids = checked
                                        selectedRole = if (checked) ProfileType.KIDS else ProfileType.STANDARD
                                    }
                                )
                            }

                            HairlineDivider()

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = Dimens.spacing12),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = Dimens.spacing12)
                                ) {
                                    Text(
                                        text = "PIN lock",
                                        style = TextStyle(
                                            fontFamily = AppFontFamily,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 15.sp,
                                            lineHeight = 18.sp,
                                            color = Color.White
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(Dimens.spacing2))
                                    Text(
                                        text = "Require a 4-digit PIN to switch in",
                                        style = AppGlassTypography.caption,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                ProfileGlassToggle(
                                    checked = isPinSet,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            showPinCreator = true
                                        } else {
                                            pinHash = null
                                            plainPin = null
                                        }
                                    }
                                )
                            }

                            AnimatedVisibility(
                                visible = isPinSet,
                                enter = if (reduceMotion) fadeIn(snap()) else fadeIn(tween(Motion.DurationEnter, easing = Motion.EaseOutQuint)),
                                exit = if (reduceMotion) fadeOut(snap()) else fadeOut(tween(Motion.DurationExit, easing = Motion.EaseOutQuint))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = Dimens.spacing12),
                                    horizontalArrangement = Arrangement.spacedBy(Dimens.spacing8)
                                ) {
                                    ProfileGlassPill(
                                        text = "Change PIN",
                                        onClick = { showPinCreator = true },
                                        visualHeight = Dimens.spacing32,
                                        fontSize = 12
                                    )

                                    ProfileGlassPill(
                                        text = "Remove PIN",
                                        onClick = {
                                            pinHash = null
                                            plainPin = null
                                        },
                                        visualHeight = Dimens.spacing32,
                                        fontSize = 12
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(Dimens.spacing16))
                        }

                        // 7. Pinned Footer
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = Dimens.spacing24)
                        ) {
                            HairlineDivider()

                            Spacer(modifier = Modifier.height(Dimens.spacing12))

                            ProfileWhitePillButton(
                                text = if (existingProfile != null) "Save changes" else "Create profile",
                                onClick = ::handleSave,
                                isLoading = isSaving
                            )

                            if (canDelete) {
                                Spacer(modifier = Modifier.height(Dimens.spacing8))

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = Dimens.minTouchTarget)
                                        .pressable(
                                            scaleDown = EuthopiarMotionTokens.PressScaleLarge,
                                            role = Role.Button,
                                            onClickLabel = "Delete profile",
                                            onClick = { showDeleteConfirm = true }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Delete profile",
                                        style = TextStyle(
                                            fontFamily = AppFontFamily,
                                            fontWeight = FontWeight.Normal,
                                            fontSize = 13.sp,
                                            color = EuthopiarColors.DestructiveText
                                        )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(Dimens.spacing20))
                        }
                    }
                }
            }
        }
    }

    if (showPinCreator) {
        PinCreatorDialog(
            onDismissRequest = { showPinCreator = false },
            onPinConfirmed = { confirmedPin ->
                plainPin = null
                pinHash = hashPin(confirmedPin)
                showPinCreator = false
            }
        )
    }

    pendingCropBitmap?.let { bitmap ->
        DetroitCircleCropDialog(
            sourceBitmap = bitmap,
            onDismissRequest = { pendingCropBitmap = null },
            onCropConfirmed = { cropped ->
                val savedId = CustomAvatarRepository.saveCroppedAvatar(context, cropped)
                selectedAvatarId = savedId
                pendingCropBitmap = null
            }
        )
    }

    if (showDeleteConfirm) {
        GlassConfirmDialog(
            title = "Delete this profile?",
            message = "Watch history and personal settings will be permanently removed. This cannot be undone.",
            confirmText = "Delete",
            cancelText = "Cancel",
            isDestructive = true,
            onConfirm = {
                showDeleteConfirm = false
                animateDismiss { onDelete() }
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    if (showDiscardConfirm) {
        GlassConfirmDialog(
            title = "Discard changes?",
            message = "You have unsaved changes that will be lost.",
            confirmText = "Keep editing",
            cancelText = "Discard",
            onConfirm = { showDiscardConfirm = false },
            onDismiss = { showDiscardConfirm = false },
            onCancelAction = {
                showDiscardConfirm = false
                animateDismiss { onDismiss() }
            }
        )
    }
}
