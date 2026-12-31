package com.euthopiar.ui.settings.pages

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.euthopiar.data.preferences.PreferencesRepository
import com.euthopiar.data.tuneup.Health
import com.euthopiar.data.tuneup.TuneUp
import com.euthopiar.data.tuneup.TuneUpReport
import com.euthopiar.ui.settings.components.MonochromeSegmentedPillRow
import com.euthopiar.ui.settings.components.OpenSettingsSectionHeader
import com.euthopiar.ui.settings.components.OpenSettingsToggleRow
import com.euthopiar.ui.settings.components.SettingsPillButton
import com.euthopiar.ui.settings.components.SettingsScaffold
import com.euthopiar.ui.theme.AppTypography
import com.euthopiar.ui.theme.EuthopiarColors
import com.euthopiar.ui.theme.TextSecondary
import kotlinx.coroutines.launch

private val nightHours = listOf(1, 2, 3, 4, 5)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TuneUpSettingsPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    tuneUp: TuneUp = TuneUp.getInstance(LocalContext.current)
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by tuneUp.state.collectAsState()
    val settings = remember(context) { PreferencesRepository.getInstance(context) }
    val switchSources by settings.smartFailoverEnabled.collectAsState(false)
    val step = state.step
    LaunchedEffect(tuneUp) { tuneUp.refresh() }

    SettingsScaffold(title = "Streaming tune-up", onBack = onBack, modifier = modifier) {
        Text(
            "Cleans up leftovers, updates plugins, checks your add-ons and connection, and adjusts playback when videos keep stopping.",
            style = AppTypography.bodyLarge,
            color = TextSecondary
        )
        // The buttons stay in place while it works, so that a remote doesn't lose its spot.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 16.dp)
        ) {
            SettingsPillButton(text = "Tune up now", isSolidWhite = true, onClick = tuneUp::start)
            SettingsPillButton(text = "Test my speed", onClick = tuneUp::startSpeedTest)
            if (state.canUndo) SettingsPillButton(text = "Undo playback changes", onClick = tuneUp::undo)
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }
        ) {
            val report = state.report
            when {
                step != null -> Text(step, style = AppTypography.bodyLarge, color = EuthopiarColors.TextWhite96)
                report != null -> {
                    Text(title(report), style = AppTypography.bodyMedium, color = TextSecondary)
                    report.lines.forEach { Text("•  $it", style = AppTypography.bodyLarge, color = EuthopiarColors.TextWhite96) }
                }
            }
        }

        OpenSettingsSectionHeader(title = "Late at night")
        OpenSettingsToggleRow(
            title = "Run by itself every night",
            subtitle = state.nightHour?.let { "Around ${clock(it)}. It waits if something is playing." } ?: "Off",
            checked = state.nightHour != null,
            onCheckedChange = { tuneUp.setNightHour(if (it) 3 else null) }
        )
        state.nightHour?.let { hour ->
            MonochromeSegmentedPillRow(
                options = nightHours,
                selected = hour,
                onSelected = { tuneUp.setNightHour(it) },
                labelProvider = ::clock,
                modifier = Modifier.padding(top = 10.dp)
            )
            Note("If this device is off then, it runs the next time it's on. The nightly run skips the speed test.")
        }

        OpenSettingsSectionHeader(title = "Less buffering")
        OpenSettingsToggleRow(
            title = "Adjust playback for me",
            subtitle = "Changes settings only when videos keep stopping or your connection is too slow",
            checked = state.adjusts,
            onCheckedChange = tuneUp::setAdjusts
        )
        OpenSettingsToggleRow(
            title = "Start later, stop less",
            subtitle = "Loads a few more seconds before playing",
            checked = state.steadyStart,
            onCheckedChange = tuneUp::setSteadyStart
        )
        OpenSettingsToggleRow(
            title = "Switch source when one stalls",
            subtitle = "Moves to a backup source by itself",
            checked = switchSources,
            onCheckedChange = { scope.launch { settings.setSmartFailoverEnabled(it) } }
        )
        Note("Changes apply to the next video you open.")

        OpenSettingsSectionHeader(title = "How playback has been")
        Note(healthText(state.health))
        Note("The speed test downloads up to 25 MB from Cloudflare. Only 2%TV is tuned, not your other apps.")
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = AppTypography.bodyMedium, color = TextSecondary, modifier = Modifier.padding(top = 12.dp))
}

private fun title(report: TuneUpReport): String {
    val now = System.currentTimeMillis()
    val ago = if (now - report.time < 60_000) "just now" else DateUtils.getRelativeTimeSpanString(report.time, now, DateUtils.MINUTE_IN_MILLIS)
    return if (report.atNight) "Last night run: $ago" else "Last run: $ago"
}

internal fun clock(hour: Int): String = "${if (hour % 12 == 0) 12 else hour % 12} ${if (hour < 12) "AM" else "PM"}"

internal fun healthText(health: Health): String {
    val minutes = health.watchedMs / 60_000
    if (minutes < 1) return "Nothing measured yet. Watch something and it shows here how often video stopped to load."
    val time = if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
    val stops = when (health.stalls) {
        0 -> "it never stopped to load"
        1 -> "it stopped to load once, for ${(health.stalledMs / 1000).coerceAtLeast(1)} seconds"
        else -> "it stopped to load ${health.stalls} times, ${(health.stalledMs / 1000).coerceAtLeast(1)} seconds in all"
    }
    return "In $time of watching, $stops. Counted over the last 7 days, or since playback was last adjusted."
}
