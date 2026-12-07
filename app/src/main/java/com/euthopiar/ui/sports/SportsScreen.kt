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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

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
                Text("Sports runs independently inside the app. No Raspberry Pi is required. Connect a supported sports data repository to begin adding feeds.", style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onManageSources) { Text("Manage Sports Sources") }
            }
        }
        Text("Sports coverage", style = MaterialTheme.typography.titleMedium)
        Text("Live scores • Upcoming games • Final results • Standings • Teams and favorites", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun SportsSourcesScreen(onBack: () -> Unit, viewModel: SportsRepositoryManagerViewModel = viewModel()) {
    val repositoryUrls by viewModel.repositoryUrls.collectAsState()
    val entries by viewModel.entries.collectAsState()
    val busy by viewModel.busy.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }
    var urlInput by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onBack) { Text("Back") }
            Text("Sports Sources", style = MaterialTheme.typography.headlineMedium)
        }
        Text("These sources are stored separately from movie and TV plugins.", style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { showAddDialog = true }, enabled = !busy) { Text("Add Sports Repository") }
        if (busy) CircularProgressIndicator()
        if (repositoryUrls.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No sports repositories added", style = MaterialTheme.typography.titleLarge)
                    Text("Add the HTTPS address of a Sports repository manifest. The app checks its format before saving it.", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        repositoryUrls.sorted().forEach { url ->
            val entry = entries[url]
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(entry?.manifest?.name ?: url, style = MaterialTheme.typography.titleMedium)
                    Text(url, style = MaterialTheme.typography.bodySmall)
                    when {
                        entry?.checking == true -> Text("Checking repository…")
                        entry?.manifest != null -> {
                            Text(entry.manifest.description.ifBlank { "Sports repository connected" }, style = MaterialTheme.typography.bodyMedium)
                            Text("${entry.manifest.plugins.size} provider(s) listed", style = MaterialTheme.typography.bodySmall)
                        }
                        entry?.error != null -> Text("Connection error: ${entry.error}", color = MaterialTheme.colorScheme.error)
                        else -> Text("Loading repository…")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.refresh(url) }) { Text("Check again") }
                        TextButton(onClick = { viewModel.removeRepository(url) }) { Text("Remove") }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Sports Repository") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter an HTTPS URL that serves a Sports repository JSON manifest.")
                    OutlinedTextField(value = urlInput, onValueChange = { urlInput = it },
                        label = { Text("Manifest URL") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addRepository(urlInput)
                    urlInput = ""
                    showAddDialog = false
                }, enabled = urlInput.isNotBlank() && !busy) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }
}
