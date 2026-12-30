package com.euthopiar.ui.onboarding

import com.euthopiar.ui.components.TvFocusIndication
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.error
import coil3.request.fallback
import com.euthopiar.R
import com.euthopiar.core.model.ContentRegionPreset
import com.euthopiar.core.util.TmdbBridge
import com.euthopiar.data.preferences.CardScaleMode
import com.euthopiar.data.preferences.NavbarStyle
import com.euthopiar.data.preferences.PreferencesRepository
import com.euthopiar.data.profile.CustomAvatarRepository
import com.euthopiar.data.profile.ProfileManager
import com.euthopiar.data.profile.ProfileType
import com.euthopiar.data.profile.defaultAvatarPresets
import com.euthopiar.data.profile.hashPin
import com.euthopiar.data.update.AppUpdateManager
import com.euthopiar.data.update.ReleaseInfo
import com.euthopiar.data.update.UpdateCheckState
import com.euthopiar.ui.components.UpdateInfoDialog
import com.euthopiar.data.sync.supabase.SupabaseSyncManager
import com.euthopiar.ui.icons.EuthopiarIcons
import com.euthopiar.ui.profile.AvatarWithThinRing
import com.euthopiar.ui.profile.DashedCircleButton
import com.euthopiar.ui.profile.DetroitCircleCropDialog
import com.euthopiar.ui.profile.ImageCropUtils
import com.euthopiar.ui.profile.PinCreatorDialog
import com.euthopiar.ui.profile.ProfileGlassChip
import com.euthopiar.ui.profile.ProfileGlassPill
import com.euthopiar.ui.profile.ProfileGlassTokens
import com.euthopiar.ui.profile.ProfileGlassToggle
import com.euthopiar.ui.theme.AppFontFamily
import com.euthopiar.ui.theme.AppGlassTypography
import com.euthopiar.ui.theme.AppTypography
import com.euthopiar.ui.theme.Dimens
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.EuthopiarGlassTokens
import com.euthopiar.ui.theme.EuthopiarMotionTokens
import com.euthopiar.ui.theme.EuthopiarRadii
import com.euthopiar.ui.theme.LocalAmoledMode
import com.euthopiar.ui.theme.LocalReduceMotion
import com.euthopiar.ui.theme.Motion
import com.euthopiar.ui.theme.ShapeL
import com.euthopiar.ui.theme.ShapeM
import com.euthopiar.ui.theme.ShapeS
import com.euthopiar.ui.theme.adaptiveHorizontalSafePadding
import com.euthopiar.ui.theme.euthopiarGlassCard
import com.euthopiar.ui.theme.pressable
import com.euthopiar.ui.theme.rememberWindowDimensions
import com.euthopiar.ui.theme.tabularNumbers
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Redesigned 3-Page First-Launch Onboarding Flow for Euthopiar.
 *
 * Page 1: Welcome (Edge-to-edge drifting poster collage + manifesto + "Get started" pill)
 * Page 2: Profile Creation (Full-screen Settings profile component)
 * Page 3: Customize (Live preview card + mini navbar + Posters & Appearance segmented controls + "Enter 2%TV" pill)
 */
@Composable
fun OnboardingScreen(
    onComplete: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = viewModel(),
) {
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val updateManager = remember(context) { AppUpdateManager.getInstance(context) }
    val updateState by updateManager.updateState.collectAsState()
    val downloadState by updateManager.downloadState.collectAsState()
    var updateDialogRelease by remember { mutableStateOf<ReleaseInfo?>(null) }
    val currentVersion = remember(context) { updateManager.getCurrentVersionName() }
    LaunchedEffect(Unit) {
        if (updateState is UpdateCheckState.Idle) updateManager.checkForUpdates(forceManual = false)
    }
    val postersState by viewModel.postersState.collectAsState()
    val haptic = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current
    val isSystemAmoled = LocalAmoledMode.current

    val profileManager = remember { ProfileManager.getInstance(context) }
    val preferencesRepository = remember { PreferencesRepository.getInstance(context) }

    val initialCardScale by preferencesRepository.cardScaleMode.collectAsState(initial = CardScaleMode.FLAGSHIP)
    val preferenceAmoled by preferencesRepository.amoledMode.collectAsState(initial = isSystemAmoled)

    // Current page: 0 = Welcome, 1 = Profile, 2 = Customize
    var currentPage by remember { mutableIntStateOf(0) }
    var previousPage by remember { mutableIntStateOf(0) }
    val syncManager = remember { SupabaseSyncManager.getInstance(context) }
    var isSigningInWithGoogle by remember { mutableStateOf(false) }
    var googleSignInError by remember { mutableStateOf<String?>(null) }

    // Page 2: Profile Creation State
    var profileName by remember { mutableStateOf("WhiteD") }
    var profileAvatarId by remember { mutableStateOf("avatar_1") }
    var profileRole by remember { mutableStateOf(ProfileType.STANDARD) }
    var isKidsProfile by remember { mutableStateOf(false) }
    var profilePinHash by remember { mutableStateOf<String?>(null) }
    var profilePlainPin by remember { mutableStateOf<String?>(null) }

    val initialRegionPreset by preferencesRepository.contentRegionPreset.collectAsState(initial = ContentRegionPreset.UNITED_STATES)
    var selectedRegionPreset by remember(initialRegionPreset) { mutableStateOf(initialRegionPreset) }

    // Page 3: Customize State
    var selectedCardScale by remember(initialCardScale) { mutableStateOf(initialCardScale) }
    var isAmoledActive by remember(preferenceAmoled) { mutableStateOf(preferenceAmoled) }

    var isSubmitting by remember { mutableStateOf(false) }
    val hazeState = remember { HazeState() }

    // Debounced action runner to prevent rapid double-clicks
    var isActionInProgress by remember { mutableStateOf(false) }
    fun executeDebounced(action: () -> Unit) {
        if (isActionInProgress || isSubmitting) return
        isActionInProgress = true
        action()
        coroutineScope.launch {
            kotlinx.coroutines.delay(350)
            isActionInProgress = false
        }
    }

    // Persist and finish onboarding
    fun finishOnboarding() {
        if (isSubmitting) return
        isSubmitting = true
        coroutineScope.launch {
            profileManager.setInitialPrimaryProfile(
                name = profileName.trim().ifEmpty { "WhiteD" },
                avatarId = profileAvatarId,
                type = if (isKidsProfile) ProfileType.KIDS else profileRole,
                isLocked = !profilePinHash.isNullOrBlank() || !profilePlainPin.isNullOrBlank(),
                pin = profilePlainPin,
                pinHash = profilePinHash
            )

            preferencesRepository.setNavbarStyle(NavbarStyle.FLOATING)
            preferencesRepository.setCardScaleMode(selectedCardScale)
            preferencesRepository.setAmoledMode(isAmoledActive)
            preferencesRepository.setContentRegionPreset(selectedRegionPreset)
            TmdbBridge.activeRegionPreset = selectedRegionPreset

            syncManager.scheduleSync(500L)

            onComplete()
            if (!reduceMotion) {
                kotlinx.coroutines.delay(Motion.DurationExit.toLong())
            }
            preferencesRepository.setFirstRunCompleted(true)

            withContext(Dispatchers.IO) {
                context.getSharedPreferences("euthopiar_settings", Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean("first_run_completed", true)
                    .commit()
            }
        }
    }

    fun navigateToPage(page: Int) {
        if (page != currentPage) {
            previousPage = currentPage
            currentPage = page
        }
    }

    BackHandler(enabled = currentPage > 0) {
        if (currentPage > 0) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            navigateToPage(currentPage - 1)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        // Dedicated sibling background source so onboardingGlassSurface controls never self-nest inside their own hazeSource.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onboardingBackground(isAmoled = isAmoledActive)
                .hazeSource(state = hazeState),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // SHARED SCAFFOLD TOP: Progress Bar (8 dp below inset, 12 dp above top row)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Dimens.spacing8, bottom = Dimens.spacing12)
                    .adaptiveHorizontalSafePadding(baseStart = Dimens.spacing20, baseEnd = Dimens.spacing20, includeRailClearance = false),
                contentAlignment = Alignment.Center,
            ) {
                Box(modifier = Modifier.widthIn(max = 480.dp)) {
                    OnboardingProgressBar(
                        currentStep = currentPage + 1,
                        totalSteps = 3,
                    )
                }
            }

            // SHARED SCAFFOLD TOP: Top Row (Back circle & Skip chip)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .adaptiveHorizontalSafePadding(baseStart = Dimens.spacing20, baseEnd = Dimens.spacing20, includeRailClearance = false),
                contentAlignment = Alignment.Center,
            ) {
                Box(modifier = Modifier.widthIn(max = 480.dp)) {
                    OnboardingTopRow(
                        showBackButton = currentPage > 0,
                        onBack = {
                            executeDebounced {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                navigateToPage(currentPage - 1)
                            }
                        },
                        onSkip = {
                            executeDebounced {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                finishOnboarding()
                            }
                        },
                        hazeState = hazeState,
                        isAmoled = isAmoledActive,
                    )
                }
            }

            // PAGE CONTENT WITH GPU SLIDE & FADE TRANSITION
            val movingForward = currentPage >= previousPage
            AnimatedContent(
                targetState = currentPage,
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(animationSpec = snap()) togetherWith fadeOut(animationSpec = snap())
                    } else {
                        if (movingForward) {
                            (fadeIn(animationSpec = tween(Motion.DurationEnter, easing = Motion.EaseOutQuint)) +
                                slideInHorizontally(animationSpec = EuthopiarMotionTokens.SpringSpatial) { it / 2 })
                                .togetherWith(
                                    fadeOut(animationSpec = tween(Motion.DurationExit, easing = Motion.EaseOutQuint)) +
                                        slideOutHorizontally(animationSpec = EuthopiarMotionTokens.SpringSpatial) {
                                            -(it * EuthopiarMotionTokens.ExitParallaxFraction).toInt()
                                        }
                                )
                        } else {
                            (fadeIn(animationSpec = tween(Motion.DurationEnter, easing = Motion.EaseOutQuint)) +
                                slideInHorizontally(animationSpec = EuthopiarMotionTokens.SpringSpatial) { -it / 2 })
                                .togetherWith(
                                    fadeOut(animationSpec = tween(Motion.DurationExit, easing = Motion.EaseOutQuint)) +
                                        slideOutHorizontally(animationSpec = EuthopiarMotionTokens.SpringSpatial) {
                                            (it * EuthopiarMotionTokens.ExitParallaxFraction).toInt()
                                        }
                                )
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "onboardingPageTransition",
            ) { targetPage ->
                when (targetPage) {
                    0 -> OnboardingPage1Welcome(
                        isActive = currentPage == 0,
                        topRowPosters = postersState.topRowPosters,
                        bottomRowPosters = postersState.bottomRowPosters,
                        isLoading = postersState.isLoading,
                        isSigningIn = isSigningInWithGoogle,
                        signInError = googleSignInError,
                        onGoogleSignIn = {
                            val act = context as? Activity
                            if (act != null) {
                                googleSignInError = null
                                isSigningInWithGoogle = true
                                coroutineScope.launch {
                                    val res = syncManager.signInWithGoogle(act)
                                    isSigningInWithGoogle = false
                                    if (res.isSuccess) {
                                        val session = res.getOrThrow()
                                        val restoredPrimary = profileManager.profiles.value.firstOrNull { it.id == "default_user" }
                                        val restoredName = restoredPrimary?.name?.takeIf { it.isNotBlank() && it != "Primary" }
                                            ?: session.displayName
                                            ?: session.email?.substringBefore("@")
                                            ?: "Primary"
                                        profileName = restoredName
                                        if (restoredPrimary != null) {
                                            profileAvatarId = restoredPrimary.avatarId
                                            profileRole = restoredPrimary.type
                                            isKidsProfile = restoredPrimary.isKidsProfile
                                            profilePinHash = restoredPrimary.pinHash
                                        }
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        navigateToPage(1)
                                    } else {
                                        googleSignInError = res.exceptionOrNull()?.message ?: "Google sign-in failed"
                                    }
                                }
                            }
                        },
                        onGetStarted = {
                            executeDebounced {
                                googleSignInError = null
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                navigateToPage(1)
                            }
                        },
                    )

                    1 -> OnboardingPage2Profile(
                        profileName = profileName,
                        onProfileNameChange = { profileName = it },
                        avatarId = profileAvatarId,
                        onAvatarIdChange = { profileAvatarId = it },
                        role = profileRole,
                        onRoleChange = { profileRole = it },
                        isKids = isKidsProfile,
                        onKidsChange = { isKidsProfile = it },
                        pinHash = profilePinHash,
                        plainPin = profilePlainPin,
                        onPinChange = { hash, plain ->
                            profilePinHash = hash
                            profilePlainPin = plain
                        },
                        onContinue = {
                            executeDebounced {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                navigateToPage(2)
                            }
                        },
                        hazeState = hazeState,
                        isAmoled = isAmoledActive,
                    )

                    2 -> OnboardingPage3Customize(
                        selectedCardScale = selectedCardScale,
                        onCardScaleChanged = { selectedCardScale = it },
                        isAmoled = isAmoledActive,
                        onAmoledChanged = { enabled ->
                            isAmoledActive = enabled
                            coroutineScope.launch {
                                preferencesRepository.setAmoledMode(enabled)
                            }
                        },
                        selectedRegionPreset = selectedRegionPreset,
                        onRegionPresetChanged = { selectedRegionPreset = it },
                        isSubmitting = isSubmitting,
                        previewItems = postersState.previewPosters,
                        isLoadingPosters = postersState.isLoading,
                        onEnterSanctuary = {
                            executeDebounced {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                finishOnboarding()
                            }
                        },
                        hazeState = hazeState,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = Dimens.spacing20, vertical = Dimens.spacing8),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val available = (updateState as? UpdateCheckState.UpdateAvailable)?.release
                val statusText = when (updateState) {
                    is UpdateCheckState.Checking -> "Checking for updates…"
                    is UpdateCheckState.UpdateAvailable -> "Update available: v${available?.versionName}"
                    is UpdateCheckState.Error -> "Update check failed"
                    is UpdateCheckState.UpToDate -> "Up to date"
                    is UpdateCheckState.Idle -> "Current version"
                }
                Text(
                    text = "2%TV v$currentVersion · $statusText",
                    color = Color.White.copy(alpha = 0.62f),
                    style = AppTypography.labelSmall.tabularNumbers(),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = updateState !is UpdateCheckState.Checking) {
                            if (available != null) updateDialogRelease = available
                            else coroutineScope.launch { updateManager.checkForUpdates(forceManual = true) }
                        }
                        .padding(horizontal = Dimens.spacing12, vertical = Dimens.spacing8)
                )
            }
        }

        updateDialogRelease?.let { release ->
            UpdateInfoDialog(
                release = release,
                currentVersion = currentVersion,
                downloadState = downloadState,
                onDismiss = { updateDialogRelease = null },
                onDownloadAndInstall = { rel -> updateManager.downloadAndInstallUpdate(rel) },
                onDownloadApk = { rel -> updateManager.downloadApkToDownloads(rel) },
                onTriggerInstall = { file, fallbackUrl, targetVersion -> updateManager.triggerInstallApk(file, fallbackUrl, targetVersion) },
                onSkipVersion = { version ->
                    updateManager.skipVersion(version)
                    updateDialogRelease = null
                }
            )
        }
    }
}

/**
 * PAGE 1: WELCOME
 * Full-bleed poster collage + crisp manifesto + Google / Guest actions.
 */
@Composable
private fun OnboardingPage1Welcome(
    isActive: Boolean,
    topRowPosters: List<ShowcasePosterItem> = ShowcaseRowTop,
    bottomRowPosters: List<ShowcasePosterItem> = ShowcaseRowBottom,
    isLoading: Boolean = false,
    isSigningIn: Boolean = false,
    signInError: String? = null,
    onGoogleSignIn: () -> Unit = {},
    onGetStarted: () -> Unit,
) {
    val windowDims = rememberWindowDimensions()
    val headlineStyle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = if (windowDims.isCompactHeight) 32.sp else 40.sp,
        lineHeight = if (windowDims.isCompactHeight) 34.sp else 40.sp,
        letterSpacing = (-0.03).em,
        color = Color.White,
    )

    if (windowDims.isWideViewport) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .adaptiveHorizontalSafePadding(baseStart = Dimens.spacing20, baseEnd = Dimens.spacing20, includeRailClearance = false),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.spacing24),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                OnboardingPosterMarquee(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(EuthopiarRadii.pill)),
                    topRowItems = topRowPosters,
                    bottomRowItems = bottomRowPosters,
                    isLoading = isLoading,
                    isActive = isActive,
                    compact = windowDims.isCompactHeight,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = Dimens.spacing12),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 460.dp)
                        .fillMaxWidth(),
                ) {
                    Text(
                        text = "Your private\ncinema.",
                        style = headlineStyle,
                        modifier = Modifier.semantics { heading() },
                    )

                    Spacer(modifier = Modifier.height(if (windowDims.isCompactHeight) Dimens.spacing8 else Dimens.spacing12))

                    Text(
                        text = "Movies, series, and anime from all your sources, with automatic fallback when one goes down.",
                        style = AppGlassTypography.body.copy(color = EuthopiarColors.TextWhite54),
                        modifier = Modifier.widthIn(max = 320.dp),
                    )

                    Spacer(modifier = Modifier.height(if (windowDims.isCompactHeight) Dimens.spacing16 else Dimens.spacing24))

                    OnboardingGoogleSignInButton(
                        isLoading = isSigningIn,
                        onClick = onGoogleSignIn,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!signInError.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(Dimens.spacing8))
                        Text(
                            text = signInError,
                            style = AppGlassTypography.caption.copy(color = EuthopiarColors.DestructiveText),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(modifier = Modifier.height(Dimens.spacing12))

                    OnboardingWhitePillButton(
                        text = "Continue as Guest",
                        onClick = onGetStarted,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
    ) {
        Spacer(modifier = Modifier.height(Dimens.spacing16))

        OnboardingPosterMarquee(
            modifier = Modifier.fillMaxWidth(),
            topRowItems = topRowPosters,
            bottomRowItems = bottomRowPosters,
            isLoading = isLoading,
            isActive = isActive,
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .adaptiveHorizontalSafePadding(baseStart = Dimens.spacing20, baseEnd = Dimens.spacing20, includeRailClearance = false),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .padding(bottom = Dimens.spacing24),
            ) {
                Text(
                    text = "Your private\ncinema.",
                    style = headlineStyle,
                    modifier = Modifier.semantics { heading() },
                )

                Spacer(modifier = Modifier.height(Dimens.spacing12))

                Text(
                    text = "Movies, series, and anime from all your sources, with automatic fallback when one goes down.",
                    style = AppGlassTypography.body.copy(color = EuthopiarColors.TextWhite54),
                    modifier = Modifier.widthIn(max = 280.dp),
                )

                Spacer(modifier = Modifier.height(Dimens.spacing24))

                OnboardingGoogleSignInButton(
                    isLoading = isSigningIn,
                    onClick = onGoogleSignIn,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!signInError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(Dimens.spacing8))
                    Text(
                        text = signInError,
                        style = AppGlassTypography.caption.copy(color = EuthopiarColors.DestructiveText),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(Dimens.spacing12))

                OnboardingWhitePillButton(
                    text = "Continue as Guest",
                    onClick = onGetStarted,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * PAGE 2: PROFILE CREATION
 * Full-screen profile creator reusing the exact fields, styling, validation, and crop/PIN dialogs
 * from the Settings Profile Studio experience.
 */
@Composable
private fun OnboardingPage2Profile(
    profileName: String,
    onProfileNameChange: (String) -> Unit,
    avatarId: String,
    onAvatarIdChange: (String) -> Unit,
    role: ProfileType,
    onRoleChange: (ProfileType) -> Unit,
    isKids: Boolean,
    onKidsChange: (Boolean) -> Unit,
    pinHash: String?,
    plainPin: String?,
    onPinChange: (String?, String?) -> Unit,
    onContinue: () -> Unit,
    hazeState: HazeState,
    isAmoled: Boolean,
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val reduceMotion = LocalReduceMotion.current
    val windowDims = rememberWindowDimensions()

    var validationError by remember { mutableStateOf<String?>(null) }
    var uploadError by remember { mutableStateOf<String?>(null) }
    var isNameFocused by remember { mutableStateOf(false) }
    var showPinCreator by remember { mutableStateOf(false) }
    var pendingCropBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var roleDropdownExpanded by remember { mutableStateOf(false) }

    val isPinSet = !pinHash.isNullOrBlank() || !plainPin.isNullOrBlank()

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            val bitmap = ImageCropUtils.loadBitmapFromUri(context, uri)
            if (bitmap != null) {
                uploadError = null
                pendingCropBitmap = bitmap
            } else {
                uploadError = "Could not load selected image"
            }
        }
    }

    val shakeOffset = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    fun validateAndProceed() {
        val trimmed = profileName.trim()
        if (trimmed.isEmpty()) {
            validationError = "Enter a name"
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (!reduceMotion) {
                coroutineScope.launch {
                    shakeOffset.snapTo(0f)
                    shakeOffset.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.32f, stiffness = 620f),
                        initialVelocity = 1600f
                    )
                }
            }
            return
        }
        validationError = null
        focusManager.clearFocus()
        keyboardController?.hide()
        onContinue()
    }

    val pageBgColor = if (isAmoled) EuthopiarColors.AmoledBackground else EuthopiarColors.Background
    val allAvatarItems = defaultAvatarPresets
    val isCustomAvatarSelected = avatarId.startsWith("custom:")
    val headlineStyle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = if (windowDims.isCompactHeight) 32.sp else 40.sp,
        lineHeight = if (windowDims.isCompactHeight) 34.sp else 40.sp,
        letterSpacing = (-0.03).em,
        color = Color.White,
    )

    val avatarSection: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Live Preview Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Dimens.spacing4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AvatarWithThinRing(
                    avatarId = avatarId,
                    avatarSize = 62.dp,
                    ringGap = Dimens.spacing4,
                    ringBorderWidth = Dimens.HairlineWidth,
                    ringColor = EuthopiarColors.HairlineBorder,
                )

                Spacer(modifier = Modifier.width(Dimens.spacing16))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = if (profileName.isBlank()) "Profile name" else profileName.trim(),
                        style = AppTypography.titleLarge.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 20.sp,
                            lineHeight = 24.sp,
                            color = if (profileName.isBlank()) EuthopiarColors.TextWhite42 else Color.White,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(modifier = Modifier.height(Dimens.spacing8))

                    ProfileGlassChip(
                        text = if (isKids) "Kids" else role.displayName,
                        showLockIcon = isPinSet,
                    )
                }
            }

            Spacer(modifier = Modifier.height(Dimens.spacing24))

            Text(
                text = "Choose avatar",
                style = AppGlassTypography.sectionLabel,
            )

            Spacer(modifier = Modifier.height(Dimens.spacing8))

            HorizontalDivider(
                thickness = Dimens.HairlineWidth,
                color = EuthopiarColors.HairlineDivider,
            )

            Spacer(modifier = Modifier.height(Dimens.spacing12))

            Column(
                verticalArrangement = Arrangement.spacedBy(Dimens.spacing12),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (i in 0 until minOf(5, allAvatarItems.size)) {
                        val preset = allAvatarItems[i]
                        val isSelected = avatarId == preset.id
                        Box(
                            modifier = Modifier.size(52.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            AvatarWithThinRing(
                                avatarId = preset.id,
                                avatarSize = Dimens.spacing48,
                                ringGap = Dimens.spacing2,
                                isSelected = isSelected,
                                showSelectedCheck = false,
                                isAvatarOption = true,
                                onClick = {
                                    onAvatarIdChange(preset.id)
                                    validationError = null
                                },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (i in 5 until allAvatarItems.size) {
                        val preset = allAvatarItems[i]
                        val isSelected = avatarId == preset.id
                        Box(
                            modifier = Modifier.size(52.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            AvatarWithThinRing(
                                avatarId = preset.id,
                                avatarSize = Dimens.spacing48,
                                ringGap = Dimens.spacing2,
                                isSelected = isSelected,
                                showSelectedCheck = false,
                                isAvatarOption = true,
                                onClick = {
                                    onAvatarIdChange(preset.id)
                                    validationError = null
                                },
                            )
                        }
                    }

                    Box(
                        modifier = Modifier.size(52.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isCustomAvatarSelected) {
                            AvatarWithThinRing(
                                avatarId = avatarId,
                                avatarSize = Dimens.spacing48,
                                ringGap = Dimens.spacing2,
                                isSelected = true,
                                showSelectedCheck = false,
                                isAvatarOption = true,
                                onClick = { galleryLauncher.launch("image/*") },
                            )
                        } else {
                            DashedCircleButton(
                                size = Dimens.spacing48,
                                iconSize = Dimens.iconM,
                                contentDescription = "Upload custom photo",
                                onClick = { galleryLauncher.launch("image/*") },
                            )
                        }
                    }

                    Box(
                        modifier = Modifier.size(52.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isCustomAvatarSelected) {
                            DashedCircleButton(
                                size = Dimens.spacing48,
                                iconSize = Dimens.iconM,
                                contentDescription = "Upload new custom photo",
                                onClick = { galleryLauncher.launch("image/*") },
                            )
                        } else {
                            Spacer(modifier = Modifier.size(52.dp))
                        }
                    }
                }
            }

            if (!uploadError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(Dimens.spacing8))
                Text(
                    text = uploadError.orEmpty(),
                    style = AppGlassTypography.caption.copy(color = EuthopiarColors.DestructiveText),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    val fieldsSection: @Composable () -> Unit = {
        val toggleView = LocalView.current
        Column(modifier = Modifier.fillMaxWidth()) {
            // Profile Name Input Field
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Profile name",
                    style = AppGlassTypography.sectionLabel,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(modifier = Modifier.width(Dimens.spacing8))
                Text(
                    text = "${profileName.length}/20",
                    style = AppTypography.labelSmall.tabularNumbers().copy(
                        fontWeight = FontWeight.Normal,
                        color = EuthopiarColors.TextWhite45,
                    ),
                    maxLines = 1,
                )
            }

            Spacer(modifier = Modifier.height(Dimens.spacing8))

            val fieldBorderColor by animateColorAsState(
                targetValue = when {
                    validationError != null -> EuthopiarColors.TextWhite72
                    isNameFocused -> Color.White.copy(alpha = 0.40f)
                    else -> EuthopiarColors.HairlineBorder
                },
                animationSpec = if (reduceMotion) snap() else tween(Motion.DurationExit, easing = Motion.EaseOutQuint),
                label = "nameFieldBorder"
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationX = shakeOffset.value }
                    .height(Dimens.minTouchTarget)
                    .clip(ShapeM)
                    .background(OnboardingTokens.GlassFill)
                    .border(Dimens.HairlineWidth, fieldBorderColor, ShapeM)
                    .padding(horizontal = Dimens.spacing12),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (profileName.isEmpty()) {
                            Text(
                                text = "Living Room",
                                style = AppTypography.bodyLarge.copy(
                                    fontSize = 15.sp,
                                    color = EuthopiarColors.TextWhite42,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = profileName,
                            onValueChange = {
                                if (it.length <= 20) {
                                    onProfileNameChange(it)
                                    if (validationError != null) validationError = null
                                }
                            },
                            singleLine = true,
                            textStyle = AppTypography.bodyLarge.copy(
                                fontSize = 15.sp,
                                color = Color.White,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { isNameFocused = it.isFocused },
                        )
                    }

                    AnimatedVisibility(
                        visible = profileName.isNotEmpty(),
                        enter = if (reduceMotion) fadeIn(snap()) else {
                            scaleIn(initialScale = 0.92f, animationSpec = EuthopiarMotionTokens.SpringMicro) +
                                fadeIn(tween(Motion.DurationExit, easing = Motion.EaseOutQuint))
                        },
                        exit = if (reduceMotion) fadeOut(snap()) else {
                            scaleOut(targetScale = 0.92f) + fadeOut(tween(Motion.DurationMicro))
                        }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(Dimens.minTouchTarget)
                                .pressable(
                                    scaleDown = 0.92f,
                                    onClickLabel = "Clear text",
                                    onClick = {
                                        onProfileNameChange("")
                                        validationError = null
                                    }
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(Dimens.spacing24)
                                    .clip(CircleShape)
                                    .background(EuthopiarColors.SurfacePressed),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Clear",
                                    tint = EuthopiarColors.TextWhite72,
                                    modifier = Modifier.size(Dimens.iconS),
                                )
                            }
                        }
                    }
                }
            }

            if (validationError != null) {
                Spacer(modifier = Modifier.height(Dimens.spacing4))
                Text(
                    text = validationError.orEmpty(),
                    style = AppGlassTypography.caption.copy(color = EuthopiarColors.TextWhite72),
                    modifier = Modifier.padding(start = Dimens.spacing4),
                )
            }

            Spacer(modifier = Modifier.height(Dimens.spacing24))

            // Role Selection Field
            Text(
                text = "Profile role",
                style = AppGlassTypography.sectionLabel,
            )

            Spacer(modifier = Modifier.height(Dimens.spacing8))

            val chevronRotation by animateFloatAsState(
                targetValue = if (roleDropdownExpanded) 180f else 0f,
                animationSpec = if (reduceMotion) snap() else tween(Motion.DurationEnter, easing = Motion.EaseOutQuint),
                label = "chevronRot",
            )

            Box(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = Dimens.spacing56)
                        .clip(ShapeM)
                        .background(OnboardingTokens.GlassFill)
                        .border(Dimens.HairlineWidth, EuthopiarColors.HairlineBorder, ShapeM)
                        .pressable(
                            scaleDown = 0.98f,
                            onClick = {
                                focusManager.clearFocus()
                                roleDropdownExpanded = !roleDropdownExpanded
                            }
                        )
                        .padding(horizontal = Dimens.spacing12, vertical = Dimens.spacing8),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = role.displayName,
                            style = AppTypography.bodyLarge.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 15.sp,
                                lineHeight = 18.sp,
                                color = Color.White,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(Dimens.spacing2))
                        Text(
                            text = role.description,
                            style = AppGlassTypography.caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(modifier = Modifier.width(Dimens.spacing8))

                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = "Select role",
                        tint = EuthopiarColors.TextWhite72,
                        modifier = Modifier
                            .size(Dimens.iconM)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }

                if (roleDropdownExpanded) {
                    val dropdownAnim = remember { Animatable(if (reduceMotion) 1f else 0f) }
                    LaunchedEffect(roleDropdownExpanded, reduceMotion) {
                        if (reduceMotion) {
                            dropdownAnim.snapTo(1f)
                        } else {
                            dropdownAnim.snapTo(0f)
                            dropdownAnim.animateTo(1f, animationSpec = EuthopiarMotionTokens.SpringDialogScale)
                        }
                    }

                    Popup(
                        alignment = Alignment.TopStart,
                        offset = IntOffset(0, with(LocalDensity.current) { 60.dp.roundToPx() }),
                        onDismissRequest = { roleDropdownExpanded = false },
                        properties = PopupProperties(focusable = true),
                    ) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 440.dp)
                                .fillMaxWidth()
                                .graphicsLayer {
                                    val p = dropdownAnim.value
                                    val s = EuthopiarMotionTokens.PopoverInitialScale +
                                        (1f - EuthopiarMotionTokens.PopoverInitialScale) * p
                                    scaleX = s
                                    scaleY = s
                                    alpha = p
                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                }
                                .euthopiarGlassCard(
                                    shape = ShapeM,
                                    useSpecularBrush = true
                                )
                                .padding(vertical = Dimens.spacing4),
                        ) {
                            Column {
                                ProfileType.entries.forEachIndexed { index, option ->
                                    val isSelected = role == option
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = Dimens.minTouchTarget)
                                            .pressable(
                                                scaleDown = 0.98f,
                                                onClick = {
                                                    onRoleChange(option)
                                                    onKidsChange(option == ProfileType.KIDS)
                                                    roleDropdownExpanded = false
                                                }
                                            )
                                            .padding(horizontal = Dimens.spacing12, vertical = Dimens.spacing12),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = option.displayName,
                                                style = AppTypography.bodyLarge.copy(
                                                    fontWeight = FontWeight.Medium,
                                                    fontSize = 15.sp,
                                                    color = Color.White,
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = option.description,
                                                style = AppGlassTypography.caption,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }

                                        if (isSelected) {
                                            Spacer(modifier = Modifier.width(Dimens.spacing12))
                                            Box(
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.White),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Check,
                                                    contentDescription = "Selected",
                                                    tint = EuthopiarColors.TextDark,
                                                    modifier = Modifier.size(Dimens.iconXS),
                                                )
                                            }
                                        }
                                    }

                                    if (index < ProfileType.entries.size - 1) {
                                        HorizontalDivider(
                                            thickness = Dimens.HairlineWidth,
                                            color = EuthopiarColors.HairlineDivider,
                                            modifier = Modifier.padding(horizontal = Dimens.spacing12),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(Dimens.spacing24))

            HorizontalDivider(
                thickness = Dimens.HairlineWidth,
                color = EuthopiarColors.HairlineDivider,
            )

            // Kids Profile Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = Dimens.minTouchTarget)
                    .clip(ShapeM)
                    .pressable(
                        scaleDown = 0.98f,
                        onClick = {
                            toggleView.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            val next = !isKids
                            onKidsChange(next)
                            onRoleChange(if (next) ProfileType.KIDS else ProfileType.STANDARD)
                        }
                    )
                    .padding(horizontal = Dimens.spacing8, vertical = Dimens.spacing12),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Kids profile",
                        style = AppTypography.bodyLarge.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                            lineHeight = 18.sp,
                            color = Color.White,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(Dimens.spacing2))
                    Text(
                        text = "Curate content for younger viewers",
                        style = AppGlassTypography.caption,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(Dimens.spacing12))

                ProfileGlassToggle(
                    checked = isKids,
                    onCheckedChange = { checked ->
                        toggleView.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        onKidsChange(checked)
                        onRoleChange(if (checked) ProfileType.KIDS else ProfileType.STANDARD)
                    },
                )
            }

            HorizontalDivider(
                thickness = Dimens.HairlineWidth,
                color = EuthopiarColors.HairlineDivider,
            )

            // PIN Lock Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = Dimens.minTouchTarget)
                    .clip(ShapeM)
                    .pressable(
                        scaleDown = 0.98f,
                        onClick = {
                            toggleView.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            if (!isPinSet) {
                                showPinCreator = true
                            } else {
                                onPinChange(null, null)
                            }
                        }
                    )
                    .padding(horizontal = Dimens.spacing8, vertical = Dimens.spacing12),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PIN lock",
                        style = AppTypography.bodyLarge.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                            lineHeight = 18.sp,
                            color = Color.White,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(Dimens.spacing2))
                    Text(
                        text = "Require a 4-digit PIN to switch in",
                        style = AppGlassTypography.caption,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(Dimens.spacing12))

                ProfileGlassToggle(
                    checked = isPinSet,
                    onCheckedChange = { checked ->
                        toggleView.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        if (checked) {
                            showPinCreator = true
                        } else {
                            onPinChange(null, null)
                        }
                    },
                )
            }

            AnimatedVisibility(
                visible = isPinSet,
                enter = if (reduceMotion) fadeIn(snap()) else fadeIn() + expandVertically(),
                exit = if (reduceMotion) fadeOut(snap()) else fadeOut() + shrinkVertically(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = Dimens.spacing12),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.spacing12),
                ) {
                    ProfileGlassPill(
                        text = "Change PIN",
                        onClick = { showPinCreator = true },
                        visualHeight = Dimens.spacing32,
                        fontSize = 12,
                    )

                    ProfileGlassPill(
                        text = "Remove PIN",
                        onClick = { onPinChange(null, null) },
                        visualHeight = Dimens.spacing32,
                        fontSize = 12,
                    )
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        if (windowDims.isWideViewport) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .adaptiveHorizontalSafePadding(baseStart = Dimens.spacing24, baseEnd = Dimens.spacing24, includeRailClearance = false)
                    .padding(bottom = Dimens.spacing96),
                horizontalArrangement = Arrangement.Center,
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = Dimens.maxWideContentWidth)
                        .fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.spacing32),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Spacer(modifier = Modifier.height(Dimens.spacing12))
                        Text(
                            text = "Your profile.",
                            style = headlineStyle,
                            modifier = Modifier.semantics { heading() },
                        )
                        Spacer(modifier = Modifier.height(Dimens.spacing8))
                        Text(
                            text = "Pick an avatar and a name for your personal watchlists.",
                            style = AppGlassTypography.body.copy(color = EuthopiarColors.TextWhite54),
                        )
                        Spacer(modifier = Modifier.height(Dimens.spacing20))
                        avatarSection()
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Spacer(modifier = Modifier.height(Dimens.spacing12))
                        fieldsSection()
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .adaptiveHorizontalSafePadding(baseStart = Dimens.spacing20, baseEnd = Dimens.spacing20, includeRailClearance = false),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 480.dp)
                        .fillMaxWidth(),
                ) {
                    Spacer(modifier = Modifier.height(Dimens.spacing12))
                    Text(
                        text = "Your profile.",
                        style = headlineStyle,
                        modifier = Modifier.semantics { heading() },
                    )
                    Spacer(modifier = Modifier.height(Dimens.spacing8))
                    Text(
                        text = "Pick an avatar and a name for your personal watchlists.",
                        style = AppGlassTypography.body.copy(color = EuthopiarColors.TextWhite54),
                    )
                    Spacer(modifier = Modifier.height(Dimens.spacing24))
                    avatarSection()
                    Spacer(modifier = Modifier.height(Dimens.spacing24))
                    fieldsSection()
                    Spacer(modifier = Modifier.height(Dimens.spacing96))
                }
            }
        }

        // Pinned Bottom White Pill Button with background fade scrim
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.4f to pageBgColor.copy(alpha = 0.85f),
                        1.0f to pageBgColor,
                    ),
                )
                .navigationBarsPadding()
                .adaptiveHorizontalSafePadding(baseStart = Dimens.spacing20, baseEnd = Dimens.spacing20, includeRailClearance = false)
                .padding(vertical = Dimens.spacing16),
            contentAlignment = Alignment.Center,
        ) {
            Box(modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
                OnboardingWhitePillButton(
                    text = "Continue",
                    onClick = ::validateAndProceed,
                )
            }
        }
    }

    if (showPinCreator) {
        PinCreatorDialog(
            onDismissRequest = { showPinCreator = false },
            onPinConfirmed = { confirmedPin ->
                onPinChange(hashPin(confirmedPin), confirmedPin)
                showPinCreator = false
            },
        )
    }

    pendingCropBitmap?.let { bmp ->
        DetroitCircleCropDialog(
            sourceBitmap = bmp,
            onDismissRequest = { pendingCropBitmap = null },
            onCropConfirmed = { cropped ->
                val savedId = CustomAvatarRepository.saveCroppedAvatar(context, cropped)
                onAvatarIdChange(savedId)
                pendingCropBitmap = null
            },
        )
    }
}

/**
 * PAGE 3: CUSTOMIZE ("Craft Your Canvas")
 * - Headline: "Make it" / "yours."
 * - Subtitle: "Change any of this later in Settings."
 * - Live Preview Card (fixed 160 dp area height, animated mini posters, static mini bottom nav bar)
 * - Posters choice block (CardScaleMode segmented control)
 * - Appearance choice block (Dark vs AMOLED segmented control, applies live)
 * - Removed Navigation block
 * - Pinned 52 dp white pill "Enter 2%TV" with spinner on loading
 */
private fun getRegionFlag(preset: ContentRegionPreset): String = getRegionCode(preset)

private fun getRegionCode(preset: ContentRegionPreset): String = when (preset) {
    ContentRegionPreset.GLOBAL -> "GL"
    ContentRegionPreset.INDIA_ALL -> "IN"
    ContentRegionPreset.SOUTH_INDIA_ALL -> "IN"
    ContentRegionPreset.SOUTH_INDIA_TELUGU -> "TE"
    ContentRegionPreset.SOUTH_INDIA_TAMIL -> "TA"
    ContentRegionPreset.SOUTH_INDIA_MALAYALAM -> "ML"
    ContentRegionPreset.SOUTH_INDIA_KANNADA -> "KN"
    ContentRegionPreset.NORTH_INDIA_HINDI -> "HI"
    ContentRegionPreset.UNITED_STATES -> "HW"
    ContentRegionPreset.UNITED_KINGDOM -> "UK"
    ContentRegionPreset.SOUTH_KOREA -> "KR"
    ContentRegionPreset.JAPAN -> "JP"
}

private fun getRegionCode(id: String): String = when (id.lowercase()) {
    "global" -> "GL"
    "india_all" -> "IN"
    "south_india_all" -> "IN"
    "south_india_telugu", "telugu" -> "TE"
    "south_india_tamil", "tamil" -> "TA"
    "south_india_malayalam", "malayalam" -> "ML"
    "south_india_kannada", "kannada" -> "KN"
    "north_india_hindi", "hindi" -> "HI"
    "united_states", "us" -> "HW"
    "united_kingdom", "uk" -> "UK"
    "south_korea", "korea" -> "KR"
    "japan" -> "JP"
    else -> id.take(2).uppercase()
}

@Composable
private fun OnboardingPage3Customize(
    selectedCardScale: CardScaleMode,
    onCardScaleChanged: (CardScaleMode) -> Unit,
    isAmoled: Boolean,
    onAmoledChanged: (Boolean) -> Unit,
    selectedRegionPreset: ContentRegionPreset,
    onRegionPresetChanged: (ContentRegionPreset) -> Unit,
    isSubmitting: Boolean,
    onEnterSanctuary: () -> Unit,
    hazeState: HazeState,
    previewItems: List<ShowcasePosterItem> = ShowcaseRowTop.take(5),
    isLoadingPosters: Boolean = false,
) {
    val reduceMotion = LocalReduceMotion.current
    val windowDims = rememberWindowDimensions()
    val pageBgColor = if (isAmoled) EuthopiarColors.AmoledBackground else EuthopiarColors.Background

    val posterDescription = when (selectedCardScale) {
        CardScaleMode.FLAGSHIP -> "Large posters, two per row"
        CardScaleMode.BALANCED -> "Balanced posters, three per row"
        CardScaleMode.COMPACT -> "Compact grid, more per row"
    }

    val appearanceDescription = if (isAmoled) {
        "Pure black. Best on OLED screens."
    } else {
        "Dark with a subtle atmospheric wash."
    }

    val headlineStyle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = if (windowDims.isCompactHeight) 32.sp else 40.sp,
        lineHeight = if (windowDims.isCompactHeight) 34.sp else 40.sp,
        letterSpacing = (-0.03).em,
        color = Color.White,
    )

    val controlsColumn: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Content Region Choice Block
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Dimens.spacing8),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Content region",
                        style = AppGlassTypography.sectionLabel,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(modifier = Modifier.width(Dimens.spacing8))

                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(EuthopiarColors.SurfaceElevated)
                            .border(Dimens.HairlineWidth, EuthopiarColors.HairlineBorder, CircleShape)
                            .padding(horizontal = Dimens.spacing12, vertical = Dimens.spacing4),
                    ) {
                        Text(
                            text = selectedRegionPreset.cleanName,
                            style = AppTypography.labelSmall.copy(
                                fontWeight = FontWeight.Medium,
                                color = Color.White,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(Dimens.spacing8))

                Text(
                    text = "Shapes what movies, series, and regional cinema appear on your home feed.",
                    style = AppGlassTypography.caption.copy(color = EuthopiarColors.TextWhite54),
                )

                Spacer(modifier = Modifier.height(Dimens.spacing12))

                var regionFilter by remember { mutableStateOf("Popular") }
                val filterTabs = listOf("Popular", "India & Regional", "International", "All")

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.spacing8),
                ) {
                    filterTabs.forEach { tab ->
                        val isTabSelected = regionFilter == tab
                        val tabBg by animateColorAsState(
                            targetValue = if (isTabSelected) Color.White else EuthopiarColors.SurfaceSubtle,
                            animationSpec = if (reduceMotion) snap() else tween(Motion.DurationMicro),
                            label = "regionTabBg_$tab"
                        )
                        val tabTextColor by animateColorAsState(
                            targetValue = if (isTabSelected) EuthopiarColors.TextDark else EuthopiarColors.TextWhite72,
                            animationSpec = if (reduceMotion) snap() else tween(Motion.DurationMicro),
                            label = "regionTabText_$tab"
                        )

                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = Dimens.minTouchTarget)
                                .pressable(
                                    scaleDown = 0.96f,
                                    onClick = { regionFilter = tab }
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = Dimens.chipHeight)
                                    .clip(ShapeS)
                                    .background(tabBg)
                                    .border(
                                        Dimens.HairlineWidth,
                                        if (isTabSelected) Color.White else EuthopiarColors.HairlineDivider,
                                        ShapeS
                                    )
                                    .padding(horizontal = Dimens.spacing12, vertical = Dimens.spacing8),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tab,
                                    style = AppTypography.labelMedium.copy(
                                        fontWeight = if (isTabSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = tabTextColor,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(Dimens.spacing8))

                val displayedPresets = remember(regionFilter) {
                    when (regionFilter) {
                        "Popular" -> listOf(
                            ContentRegionPreset.GLOBAL,
                            ContentRegionPreset.INDIA_ALL,
                            ContentRegionPreset.NORTH_INDIA_HINDI,
                            ContentRegionPreset.SOUTH_INDIA_TELUGU,
                            ContentRegionPreset.UNITED_STATES,
                            ContentRegionPreset.SOUTH_KOREA,
                            ContentRegionPreset.JAPAN
                        )
                        "India & Regional" -> listOf(
                            ContentRegionPreset.INDIA_ALL,
                            ContentRegionPreset.NORTH_INDIA_HINDI,
                            ContentRegionPreset.SOUTH_INDIA_ALL,
                            ContentRegionPreset.SOUTH_INDIA_TELUGU,
                            ContentRegionPreset.SOUTH_INDIA_TAMIL,
                            ContentRegionPreset.SOUTH_INDIA_MALAYALAM,
                            ContentRegionPreset.SOUTH_INDIA_KANNADA
                        )
                        "International" -> listOf(
                            ContentRegionPreset.GLOBAL,
                            ContentRegionPreset.UNITED_STATES,
                            ContentRegionPreset.UNITED_KINGDOM,
                            ContentRegionPreset.SOUTH_KOREA,
                            ContentRegionPreset.JAPAN
                        )
                        else -> ContentRegionPreset.entries.toList()
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(Dimens.spacing8),
                    modifier = Modifier
                        .fillMaxWidth()
                        .let { base ->
                            if (reduceMotion) base
                            else base.animateContentSize(animationSpec = spring(dampingRatio = 0.85f, stiffness = 400f))
                        },
                ) {
                    displayedPresets.forEach { preset ->
                        val isSelected = preset == selectedRegionPreset
                        val cardBg by animateColorAsState(
                            targetValue = if (isSelected) EuthopiarColors.SurfacePressed else OnboardingTokens.GlassFill,
                            animationSpec = if (reduceMotion) snap() else tween(Motion.DurationExit, easing = Motion.EaseOutQuint),
                            label = "regionCardBg_${preset.id}"
                        )
                        val cardBorder by animateColorAsState(
                            targetValue = if (isSelected) Color.White.copy(alpha = 0.50f) else EuthopiarColors.HairlineBorder,
                            animationSpec = if (reduceMotion) snap() else tween(Motion.DurationExit, easing = Motion.EaseOutQuint),
                            label = "regionCardBorder_${preset.id}"
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = Dimens.minTouchTarget)
                                .clip(ShapeM)
                                .background(cardBg)
                                .border(Dimens.HairlineWidth, cardBorder, ShapeM)
                                .pressable(
                                    scaleDown = 0.98f,
                                    onClick = { onRegionPresetChanged(preset) },
                                )
                                .padding(horizontal = Dimens.spacing12, vertical = Dimens.spacing12),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(Dimens.spacing32)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) EuthopiarColors.SurfaceSelected else EuthopiarColors.SurfaceSubtle,
                                        CircleShape
                                    )
                                    .border(
                                        Dimens.HairlineWidth,
                                        if (isSelected) EuthopiarColors.HairlineBorderActive else EuthopiarColors.HairlineDivider,
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = getRegionCode(preset),
                                    style = AppTypography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                    ),
                                    maxLines = 1,
                                )
                            }

                            Spacer(modifier = Modifier.width(Dimens.spacing12))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = preset.displayName,
                                    style = AppTypography.bodyMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = Color.White,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(Dimens.spacing2))
                                Text(
                                    text = preset.subtitle,
                                    style = AppGlassTypography.caption.copy(
                                        color = if (isSelected) EuthopiarColors.TextWhite72 else EuthopiarColors.TextWhite54,
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Spacer(modifier = Modifier.width(Dimens.spacing12))

                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) Color.White else Color.Transparent)
                                    .border(
                                        width = if (isSelected) 0.dp else Dimens.StrokeWidth,
                                        color = if (isSelected) Color.Transparent else Color.White.copy(alpha = 0.30f),
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = isSelected,
                                    enter = if (reduceMotion) fadeIn(snap()) else {
                                        scaleIn(initialScale = 0.90f, animationSpec = EuthopiarMotionTokens.SpringMicro) +
                                            fadeIn(tween(Motion.DurationExit, easing = Motion.EaseOutQuint))
                                    },
                                    exit = if (reduceMotion) fadeOut(snap()) else {
                                        scaleOut(targetScale = 0.90f) + fadeOut(tween(Motion.DurationMicro))
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = EuthopiarColors.TextDark,
                                        modifier = Modifier.size(Dimens.iconXS),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = Dimens.HairlineWidth,
                color = EuthopiarColors.HairlineDivider,
            )

            // Posters Choice Block
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Dimens.spacing16),
            ) {
                Text(
                    text = "Posters",
                    style = AppTypography.bodyLarge.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        color = Color.White,
                    ),
                )

                Spacer(modifier = Modifier.height(Dimens.spacing4))

                Text(
                    text = posterDescription,
                    style = AppGlassTypography.caption,
                )

                Spacer(modifier = Modifier.height(Dimens.spacing12))

                OnboardingSegmentedControl(
                    options = listOf(CardScaleMode.FLAGSHIP, CardScaleMode.BALANCED, CardScaleMode.COMPACT),
                    selectedOption = selectedCardScale,
                    onOptionSelected = onCardScaleChanged,
                    labelProvider = { mode ->
                        when (mode) {
                            CardScaleMode.FLAGSHIP -> "Large"
                            CardScaleMode.BALANCED -> "Balanced"
                            CardScaleMode.COMPACT -> "Compact"
                        }
                    },
                    hazeState = hazeState,
                    isAmoled = isAmoled,
                )
            }

            HorizontalDivider(
                thickness = Dimens.HairlineWidth,
                color = EuthopiarColors.HairlineDivider,
            )

            // Appearance Choice Block
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Dimens.spacing16),
            ) {
                Text(
                    text = "Appearance",
                    style = AppTypography.bodyLarge.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        color = Color.White,
                    ),
                )

                Spacer(modifier = Modifier.height(Dimens.spacing4))

                Text(
                    text = appearanceDescription,
                    style = AppGlassTypography.caption,
                )

                Spacer(modifier = Modifier.height(Dimens.spacing12))

                OnboardingSegmentedControl(
                    options = listOf(false, true),
                    selectedOption = isAmoled,
                    onOptionSelected = onAmoledChanged,
                    labelProvider = { isAmoledSelected ->
                        if (isAmoledSelected) "AMOLED black" else "Dark"
                    },
                    hazeState = hazeState,
                    isAmoled = isAmoled,
                )
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (windowDims.isWideViewport) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .adaptiveHorizontalSafePadding(baseStart = Dimens.spacing24, baseEnd = Dimens.spacing24, includeRailClearance = false)
                    .padding(bottom = Dimens.spacing96),
                horizontalArrangement = Arrangement.Center,
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = Dimens.maxWideContentWidth)
                        .fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.spacing32),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Spacer(modifier = Modifier.height(Dimens.spacing12))
                        Text(
                            text = "Make it\nyours.",
                            style = headlineStyle,
                            modifier = Modifier.semantics { heading() },
                        )
                        Spacer(modifier = Modifier.height(Dimens.spacing8))
                        Text(
                            text = "Change any of this later in Settings.",
                            style = AppGlassTypography.caption,
                        )
                        Spacer(modifier = Modifier.height(Dimens.spacing16))
                        OnboardingLivePreviewCard(
                            cardScale = selectedCardScale,
                            isAmoled = isAmoled,
                            hazeState = hazeState,
                            selectedRegionPreset = selectedRegionPreset,
                            previewItems = previewItems,
                            isLoading = isLoadingPosters,
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Spacer(modifier = Modifier.height(Dimens.spacing12))
                        controlsColumn()
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .adaptiveHorizontalSafePadding(baseStart = Dimens.spacing20, baseEnd = Dimens.spacing20, includeRailClearance = false),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 480.dp)
                        .fillMaxWidth(),
                ) {
                    Spacer(modifier = Modifier.height(Dimens.spacing12))
                    Text(
                        text = "Make it\nyours.",
                        style = headlineStyle,
                        modifier = Modifier.semantics { heading() },
                    )
                    Spacer(modifier = Modifier.height(Dimens.spacing8))
                    Text(
                        text = "Change any of this later in Settings.",
                        style = AppGlassTypography.caption,
                    )
                    Spacer(modifier = Modifier.height(Dimens.spacing20))
                    OnboardingLivePreviewCard(
                        cardScale = selectedCardScale,
                        isAmoled = isAmoled,
                        hazeState = hazeState,
                        selectedRegionPreset = selectedRegionPreset,
                        previewItems = previewItems,
                        isLoading = isLoadingPosters,
                    )
                    Spacer(modifier = Modifier.height(Dimens.spacing20))
                    controlsColumn()
                    Spacer(modifier = Modifier.height(Dimens.spacing96))
                }
            }
        }

        // Pinned Bottom Button: "Enter 2%TV"
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.4f to pageBgColor.copy(alpha = 0.85f),
                        1.0f to pageBgColor,
                    ),
                )
                .navigationBarsPadding()
                .adaptiveHorizontalSafePadding(baseStart = Dimens.spacing20, baseEnd = Dimens.spacing20, includeRailClearance = false)
                .padding(vertical = Dimens.spacing16),
            contentAlignment = Alignment.Center,
        ) {
            Box(modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
                OnboardingWhitePillButton(
                    text = "Enter 2%TV",
                    isLoading = isSubmitting,
                    onClick = onEnterSanctuary,
                )
            }
        }
    }
}

/**
 * LIVE PREVIEW CARD
 * - Concentric geometry: `ShapeL` (20 dp) outer card, `12 dp` padding, `ShapeS` (8 dp) tiles & `ShapeM` (12 dp) mini navbar.
 * - GPU-only `graphicsLayer` scale transform on the poster strip (zero layout thrashing when switching sizes).
 * - GPU `graphicsLayer` sliding lens on the interactive mini navbar.
 */
@Composable
private fun OnboardingLivePreviewCard(
    cardScale: CardScaleMode,
    isAmoled: Boolean,
    hazeState: HazeState,
    selectedRegionPreset: ContentRegionPreset = ContentRegionPreset.GLOBAL,
    previewItems: List<ShowcasePosterItem> = ShowcaseRowTop.take(5),
    isLoading: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reduceMotion = LocalReduceMotion.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    val targetScaleFactor = when (cardScale) {
        CardScaleMode.FLAGSHIP -> 1.0f
        CardScaleMode.BALANCED -> 0.72f
        CardScaleMode.COMPACT -> 0.54f
    }
    val animatedScaleFactor by animateFloatAsState(
        targetValue = targetScaleFactor,
        animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringSnappy,
        label = "miniPosterScaleFactor",
    )

    val scaleLabel = when (cardScale) {
        CardScaleMode.FLAGSHIP -> "Large"
        CardScaleMode.BALANCED -> "Balanced"
        CardScaleMode.COMPACT -> "Compact"
    }

    val allPosters = if (previewItems.isNotEmpty()) previewItems else (ShowcaseRowTop + ShowcaseRowBottom)
    val offsetIndex = selectedRegionPreset.hashCode().and(0x7FFFFFFF) % allPosters.size.coerceAtLeast(1)
    val itemsToRender = remember(allPosters, offsetIndex) {
        if (allPosters.isEmpty()) emptyList()
        else (allPosters.drop(offsetIndex) + allPosters.take(offsetIndex)).take(5)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onboardingGlassSurface(
                shape = ShapeL,
                hazeState = hazeState,
                isAmoled = isAmoled,
                customFill = OnboardingTokens.GlassFill,
                fallbackFill = EuthopiarGlassTokens.fallbackFill(isAmoled),
                borderAlpha = 0.16f,
            )
            .padding(Dimens.spacing12)
            .clearAndSetSemantics { contentDescription = "Preview of your layout" },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.spacing8),
                ) {
                    Text(
                        text = "Preview",
                        style = AppTypography.labelMedium.copy(
                            color = EuthopiarColors.TextWhite45,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isLoading) {
                        CircularProgressIndicator(
                            strokeWidth = Dimens.spacing2,
                            color = EuthopiarColors.TextWhite45,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(Dimens.spacing8))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.spacing8)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(ShapeS)
                            .background(EuthopiarColors.SurfaceElevated)
                            .border(Dimens.HairlineWidth, EuthopiarColors.HairlineBorder, ShapeS)
                            .padding(horizontal = Dimens.spacing8, vertical = Dimens.spacing2)
                    ) {
                        Text(
                            text = selectedRegionPreset.cleanName,
                            style = AppTypography.labelSmall.copy(
                                color = EuthopiarColors.TextWhite88,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "$scaleLabel, ${if (isAmoled) "AMOLED" else "Dark"}",
                        style = AppTypography.labelSmall.copy(
                            fontWeight = FontWeight.Normal,
                            color = EuthopiarColors.TextWhite54,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.height(Dimens.spacing12))

            // Fixed 160 dp stage; GPU scales the poster row smoothly with zero relayout
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(ShapeS),
                contentAlignment = Alignment.TopStart,
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .graphicsLayer {
                            scaleX = animatedScaleFactor
                            scaleY = animatedScaleFactor
                            transformOrigin = TransformOrigin(if (isRtl) 1f else 0f, 0f)
                        },
                    horizontalArrangement = Arrangement.spacedBy(Dimens.spacing8),
                    verticalAlignment = Alignment.Top,
                ) {
                    itemsToRender.forEach { item ->
                        Box(
                            modifier = Modifier
                                .size(width = 104.dp, height = 156.dp)
                                .clip(ShapeS)
                                .background(OnboardingTokens.GlassFill)
                                .border(
                                    width = Dimens.HairlineWidth,
                                    color = EuthopiarColors.HairlineBorder,
                                    shape = ShapeS,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painter = painterResource(id = item.fallbackDrawableRes),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.20f)),
                            )

                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(item.posterUrl)
                                    .crossfade(Motion.DurationEnter)
                                    .error(item.fallbackDrawableRes)
                                    .fallback(item.fallbackDrawableRes)
                                    .build(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(Dimens.spacing12))

            // Interactive Mini Bottom Navigation Bar with GPU sliding lens
            var activePreviewTab by remember { mutableIntStateOf(0) }
            val miniNavView = LocalView.current
            val previewTabs = listOf(
                EuthopiarIcons.Home.outlined to "Home",
                EuthopiarIcons.Search.outlined to "Search",
                EuthopiarIcons.Library.outlined to "Library",
                EuthopiarIcons.Profile.outlined to "Profile",
            )
            var miniTrackWidthPx by remember { mutableIntStateOf(0) }
            val miniLensIndex by animateFloatAsState(
                targetValue = activePreviewTab.toFloat(),
                animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringSnappy,
                label = "miniNavLensIndex"
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Dimens.spacing56)
                    .clip(ShapeM)
                    .background(OnboardingTokens.GlassFill)
                    .border(
                        width = Dimens.HairlineWidth,
                        color = EuthopiarColors.HairlineBorder,
                        shape = ShapeM,
                    )
                    .padding(Dimens.spacing4),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { miniTrackWidthPx = it.width }
                ) {
                    if (miniTrackWidthPx > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(1f / previewTabs.size)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    val segW = miniTrackWidthPx.toFloat() / previewTabs.size
                                    translationX = if (isRtl) -(miniLensIndex * segW) else (miniLensIndex * segW)
                                }
                                .clip(ShapeS)
                                .background(Color.White.copy(alpha = 0.78f))
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        previewTabs.forEachIndexed { index, (icon, label) ->
                            val isActive = activePreviewTab == index
                            val tabTextColor by animateColorAsState(
                                targetValue = if (isActive) EuthopiarColors.TextDark else EuthopiarColors.TextWhite72,
                                animationSpec = if (reduceMotion) snap() else tween(Motion.DurationMicro),
                                label = "miniTabTextColor_$index"
                            )

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(Dimens.minTouchTarget)
                                    .clip(ShapeS)
                                    .clickable(
                                        indication = TvFocusIndication,
                                        interactionSource = remember { MutableInteractionSource() }
                                    ) {
                                        miniNavView.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                        activePreviewTab = index
                                    }
                                    .padding(horizontal = Dimens.spacing4),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(Dimens.spacing2),
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = label,
                                        tint = tabTextColor,
                                        modifier = Modifier.size(Dimens.iconM),
                                    )
                                    Text(
                                        text = label,
                                        style = AppTypography.labelSmall.copy(
                                            fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                                            color = tabTextColor,
                                        ),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OnboardingGoogleSignInButton(
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !reduceMotion) EuthopiarMotionTokens.PressScaleCard else 1f,
        animationSpec = if (reduceMotion) snap() else EuthopiarMotionTokens.SpringPress,
        label = "googleBtnScale"
    )

    Box(
        modifier = modifier
            .height(52.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(CircleShape)
            .background(EuthopiarColors.SurfaceSubtle)
            .border(
                width = Dimens.HairlineWidth,
                color = EuthopiarColors.HairlineBorder,
                shape = CircleShape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = TvFocusIndication,
                enabled = !isLoading,
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .padding(horizontal = Dimens.spacing16),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(Dimens.iconM),
                color = Color.White,
                strokeWidth = Dimens.spacing2
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_google_logo),
                    contentDescription = "Google",
                    modifier = Modifier.size(Dimens.iconM)
                )
                Spacer(modifier = Modifier.width(Dimens.spacing12))
                Text(
                    text = "Sign in with Google",
                    style = AppTypography.labelLarge.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                        color = Color.White
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
