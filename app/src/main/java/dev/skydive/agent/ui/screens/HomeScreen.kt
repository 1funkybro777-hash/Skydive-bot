package dev.skydive.agent.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.skydive.agent.runtime.SkydiveRuntime
import dev.skydive.agent.ui.PermissionSnapshot

@Composable
fun HomeScreen(
    permissions: PermissionSnapshot,
    onStart: (String?) -> Unit,
    onStop: () -> Unit,
) {
    val ui by SkydiveRuntime.ui.collectAsState()
    val settings by SkydiveRuntime.settingsStore.settings.collectAsState()
    var prompt by remember { mutableStateOf("") }
    val keyReady = settings.activeProvider().apiKey.isNotBlank()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Skydive", style = MaterialTheme.typography.headlineMedium)
        Text("Real-time screen agent with Grok or Gemini.", style = MaterialTheme.typography.bodyMedium)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Provider: ${settings.provider}")
                Text("Model: ${settings.activeProvider().model}")
                Text("State: ${ui.agentState}")
                Text(ui.statusLine)
                ui.lastVerdict?.let { Text("Review: $it — ${ui.lastVerdictReason}") }
                ui.lastError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Optional first instruction") },
        )
        if (!keyReady) {
            Text("Add an API key for the selected provider in Settings before starting.", color = MaterialTheme.colorScheme.error)
        }
        Button(
            onClick = { onStart(prompt.ifBlank { null }) },
            enabled = !ui.sessionActive && keyReady && permissions.readyForSession,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Start session") }
        OutlinedButton(
            onClick = onStop,
            enabled = ui.sessionActive,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Stop session") }
        Spacer(Modifier.height(8.dp))
        Text(
            "The floating HUD stays above other apps. Use STOP on the overlay for an immediate emergency halt.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
