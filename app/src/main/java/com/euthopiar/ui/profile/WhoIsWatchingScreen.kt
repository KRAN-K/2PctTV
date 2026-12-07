package com.euthopiar.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            items(profiles, key = { it.id }) { profile ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ShapeM)
                        .clickable {
                            if (!profile.isPinLocked) ProfileRepository.unlockProfile(profile.id)
                            ProfileRepository.selectProfile(profile.id)
                            onChosen()
                        }
                        .tvFocusable(shape = ShapeM)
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
    }
}
