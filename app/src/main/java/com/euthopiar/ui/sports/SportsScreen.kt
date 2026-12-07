package com.euthopiar.ui.sports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun SportsScreen(modifier: Modifier = Modifier, onManageSources: () -> Unit) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Sports", style = MaterialTheme.typography.headlineLarge)
        Text("Scores, schedules and teams in one place.", style = MaterialTheme.typography.bodyLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Live", "Upcoming", "Results").forEach { label ->
                OutlinedButton(onClick = {}, enabled = false) { Text(label) }
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Your sports feed is being set up", style = MaterialTheme.typography.titleLarge)
                Text("The independent Sports system is installed as a separate app feature. No Raspberry Pi is required. Live scores and schedules will appear here when a supported data provider is connected.", style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onManageSources) { Text("Manage Sports Sources") }
            }
        }
        Text("Planned feed", style = MaterialTheme.typography.titleMedium)
        Text("Live scores • Upcoming games • Final results • Standings • Teams and favorites", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun SportsSourcesScreen(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onBack) { Text("Back") }
            Text("Sports Sources", style = MaterialTheme.typography.headlineMedium)
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("No providers connected", style = MaterialTheme.typography.titleLarge)
                Text("Sports providers are managed separately from movie and TV plugins. The secure provider manifest format is in place; provider discovery, connection testing and saved source controls are the next implementation step.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text("Provider capabilities", style = MaterialTheme.typography.titleMedium)
        Text("Live scores • Schedules • Leagues • Teams • Standings • Stats • Replays • News", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
    }
}
