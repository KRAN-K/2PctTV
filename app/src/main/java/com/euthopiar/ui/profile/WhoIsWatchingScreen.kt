package com.euthopiar.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.euthopiar.data.update.AppUpdateManager
import com.euthopiar.data.update.ReleaseInfo
import com.euthopiar.ui.components.UpdateInfoDialog
import com.euthopiar.ui.settings.components.ProfileUpdateCard
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.euthopiar.data.profile.ProfileRepository
import com.euthopiar.ui.components.tvFocusable
import com.euthopiar.ui.theme.AppFontFamily
import com.euthopiar.ui.theme.ShapeM

/** Remembers, for this process only, that a profile was picked on cold start. */
object ProfileGate {
    var chosen: Boolean = false
}

/**
 * Cold-start "Who's watching today?" screen shown after the 2% splash.
 * Picking a profile selects it; the existing PIN gate then handles locked profiles.
 */
@Composable
fun WhoIsWatchingScreen(onChosen: () -> Unit) {
    val profiles by ProfileRepository.profiles.collectAsState()
    val context = LocalContext.current
    val updateManager = remember(context) { AppUpdateManager.getInstance(context) }
    val downloadState by updateManager.downloadState.collectAsState()
    var updateDialogRelease by remember { mutableStateOf<ReleaseInfo?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(96.dp))
        Text(
            text = "Who's watching today?",
            color = Color.White,
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 26.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(40.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            items(profiles, key = { it.id }) { profile ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ShapeM)
                        .tvFocusable(shape = ShapeM)
                        .clickable {
                            if (!profile.isPinLocked) ProfileRepository.unlockProfile(profile.id)
                            ProfileRepository.selectProfile(profile.id)
                            onChosen()
                        }
                        .padding(vertical = 8.dp)
                ) {
                    AvatarWithThinRing(
                        avatarId = profile.avatarId,
                        avatarSize = 104.dp,
                        ringGap = 3.dp,
                        isSelected = false,
                        showSelectedCheck = false
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = profile.name,
                        color = Color(0xFFB3B3B3),
                        fontFamily = AppFontFamily,
                        fontSize = 16.sp,
                        maxLines = 1
                    )
                }
            }
        }
        ProfileUpdateCard(
            onOpenRelease = { updateDialogRelease = it },
            modifier = Modifier.navigationBarsPadding().padding(vertical = 16.dp)
        )
    }

    updateDialogRelease?.let { release ->
        UpdateInfoDialog(
            release = release,
            currentVersion = updateManager.getCurrentVersionName(),
            downloadState = downloadState,
            onDismiss = { updateDialogRelease = null },
            onDownloadAndInstall = { rel -> updateManager.downloadAndInstallUpdate(rel) },
            onDownloadApk = { rel -> updateManager.downloadApkToDownloads(rel) },
            onTriggerInstall = { file, fallbackUrl, targetVersion -> updateManager.triggerInstallApk(file, fallbackUrl, targetVersion) },
            onSkipVersion = { ver ->
                updateManager.skipVersion(ver)
                updateDialogRelease = null
            }
        )
    }
}
