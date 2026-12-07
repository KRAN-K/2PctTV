package com.euthopiar.ui.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.euthopiar.data.update.AppUpdateManager
import com.euthopiar.data.update.ReleaseInfo
import com.euthopiar.data.update.UpdateCheckState
import com.euthopiar.ui.theme.AppTypography
import com.euthopiar.ui.theme.Outline
import com.euthopiar.ui.theme.SurfaceLow
import kotlinx.coroutines.launch

/**
 * Update checker shown at the top of the Profile page.
 * Big, clearly labelled status plus one large button: "Check for updates" -> "View and install".
 * [onOpenRelease] is called with the release when the user wants to see details / install it.
 */
@Composable
fun ProfileUpdateCard(
    onOpenRelease: (ReleaseInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val updateManager = remember(context) { AppUpdateManager.getInstance(context) }
    val state by updateManager.updateState.collectAsState()
    val currentVersion = remember(context) { updateManager.getCurrentVersionName() }

    // Opening the profile page runs a quiet check if nothing has been checked yet this session.
    LaunchedEffect(Unit) {
        if (state is UpdateCheckState.Idle) updateManager.checkForUpdates(forceManual = false)
    }

    val available = (state as? UpdateCheckState.UpdateAvailable)?.release
    val checking = state is UpdateCheckState.Checking
    val unchecked = state is UpdateCheckState.Idle

    val title = when {
        available != null -> "Update available: v${available.versionName}"
        checking -> "Checking for updates..."
        unchecked -> "Software updates"
        state is UpdateCheckState.Error -> "Couldn't check for updates"
        else -> "You're up to date"
    }
    val subtitle = when {
        available != null -> "You have v$currentVersion. Tap the button to see what's new and install."
        checking || unchecked -> "Euthopiar v$currentVersion"
        state is UpdateCheckState.Error -> (state as UpdateCheckState.Error).message
        else -> "Euthopiar v$currentVersion is the latest version."
    }
    val buttonText = when {
        available != null -> "View and install v${available.versionName}"
        checking -> "Checking..."
        state is UpdateCheckState.Error -> "Try again"
        else -> "Check for updates"
    }

    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .clip(shape)
            .background(SurfaceLow)
            .border(1.dp, if (available != null) Color.White else Outline, shape)
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "$title. $subtitle"
            }
        ) {
            Text(
                text = title,
                style = AppTypography.titleMedium.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = AppTypography.bodyMedium.copy(
                    fontSize = 14.sp,
                    color = Color.White.copy(alpha = 0.72f)
                )
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (checking) Color.White.copy(alpha = 0.35f) else Color.White)
                .clickable(
                    enabled = !checking,
                    role = Role.Button,
                    onClickLabel = buttonText,
                    onClick = {
                        val release = available
                        if (release != null) {
                            onOpenRelease(release)
                        } else {
                            scope.launch { updateManager.checkForUpdates(forceManual = true) }
                        }
                    }
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = buttonText,
                style = AppTypography.labelLarge.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.Black
                )
            )
        }
    }
}
