package dev.skydive.agent.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.skydive.agent.runtime.SkydiveRuntime
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SessionLogScreen() {
    val entries by SkydiveRuntime.sessionLog.entries.collectAsState()
    val formatter = SimpleDateFormat("HH:mm:ss", Locale.US)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
    ) {
        Text("Session log", style = MaterialTheme.typography.headlineSmall)
        Text("What the agent saw, did, and how the review agent judged each step.", style = MaterialTheme.typography.bodySmall)
        if (entries.isEmpty()) {
            Text("No session activity yet.", modifier = Modifier.padding(top = 16.dp))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(entries.reversed(), key = { it.id }) { entry ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text("${formatter.format(Date(entry.atMs))} · ${entry.kind} · ${entry.title}")
                            entry.verdict?.let { Text("Verdict: $it", color = MaterialTheme.colorScheme.secondary) }
                            Text(entry.detail, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
