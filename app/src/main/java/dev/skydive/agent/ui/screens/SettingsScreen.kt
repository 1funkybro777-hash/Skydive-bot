package dev.skydive.agent.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.skydive.agent.ai.gemini.GeminiLiveClient
import dev.skydive.agent.ai.grok.GrokClient
import dev.skydive.agent.model.AiProviderId
import dev.skydive.agent.runtime.SkydiveRuntime
import dev.skydive.agent.util.SecretRedactor
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen() {
    val settings by SkydiveRuntime.settingsStore.settings.collectAsState()
    val scope = rememberCoroutineScope()
    var testStatus by remember { mutableStateOf("") }
    var grokKey by remember(settings.grok.apiKey) { mutableStateOf(settings.grok.apiKey) }
    var geminiKey by remember(settings.gemini.apiKey) { mutableStateOf(settings.gemini.apiKey) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)
        Text("Provider", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = settings.provider == AiProviderId.GROK,
                onClick = { SkydiveRuntime.settingsStore.update { it.copy(provider = AiProviderId.GROK) } },
                label = { Text("xAI Grok") },
            )
            FilterChip(
                selected = settings.provider == AiProviderId.GEMINI,
                onClick = { SkydiveRuntime.settingsStore.update { it.copy(provider = AiProviderId.GEMINI) } },
                label = { Text("Google Gemini") },
            )
        }

        Text("Grok", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = grokKey,
            onValueChange = { grokKey = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Grok API key") },
            visualTransformation = PasswordVisualTransformation(),
            supportingText = { Text(SecretRedactor.maskKey(settings.grok.apiKey)) },
        )
        OutlinedTextField(
            value = settings.grok.model,
            onValueChange = { value ->
                SkydiveRuntime.settingsStore.update { it.copy(grok = it.grok.copy(model = value)) }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Grok model") },
        )
        OutlinedTextField(
            value = settings.grok.baseUrl,
            onValueChange = { value ->
                SkydiveRuntime.settingsStore.update { it.copy(grok = it.grok.copy(baseUrl = value)) }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Grok base URL") },
        )
        OutlinedTextField(
            value = settings.grokVoiceModel,
            onValueChange = { value -> SkydiveRuntime.settingsStore.update { it.copy(grokVoiceModel = value) } },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Grok voice model") },
        )
        Button(onClick = {
            SkydiveRuntime.settingsStore.update { it.copy(grok = it.grok.copy(apiKey = grokKey.trim())) }
            scope.launch {
                testStatus = "Testing Grok…"
                testStatus = runCatching {
                    GrokClient().testKey(SkydiveRuntime.settingsStore.current().grok)
                }.getOrElse { it.message ?: "Grok test failed" }
            }
        }) { Text("Save and test Grok key") }

        Text("Gemini", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = geminiKey,
            onValueChange = { geminiKey = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Gemini API key") },
            visualTransformation = PasswordVisualTransformation(),
            supportingText = { Text(SecretRedactor.maskKey(settings.gemini.apiKey)) },
        )
        OutlinedTextField(
            value = settings.gemini.model,
            onValueChange = { value ->
                SkydiveRuntime.settingsStore.update { it.copy(gemini = it.gemini.copy(model = value)) }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Gemini Live model") },
        )
        OutlinedTextField(
            value = settings.gemini.baseUrl,
            onValueChange = { value ->
                SkydiveRuntime.settingsStore.update { it.copy(gemini = it.gemini.copy(baseUrl = value)) }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Gemini base URL") },
        )
        Button(onClick = {
            SkydiveRuntime.settingsStore.update { it.copy(gemini = it.gemini.copy(apiKey = geminiKey.trim())) }
            scope.launch {
                testStatus = "Testing Gemini…"
                testStatus = runCatching {
                    GeminiLiveClient().testKey(SkydiveRuntime.settingsStore.current().gemini)
                }.getOrElse { it.message ?: "Gemini test failed" }
            }
        }) { Text("Save and test Gemini key") }

        if (testStatus.isNotBlank()) {
            Text(testStatus, style = MaterialTheme.typography.bodySmall)
        }

        SettingSwitch("Review agent", settings.reviewAgentEnabled) { enabled ->
            SkydiveRuntime.settingsStore.update { it.copy(reviewAgentEnabled = enabled) }
        }
        SettingSwitch("Voice input and output", settings.voiceEnabled) { enabled ->
            SkydiveRuntime.settingsStore.update { it.copy(voiceEnabled = enabled) }
        }
        SettingSwitch("Prefer realtime voice", settings.preferRealtimeVoice) { enabled ->
            SkydiveRuntime.settingsStore.update { it.copy(preferRealtimeVoice = enabled) }
        }

        OutlinedTextField(
            value = settings.captureFps.toString(),
            onValueChange = { value ->
                value.toFloatOrNull()?.let { fps ->
                    SkydiveRuntime.settingsStore.update { it.copy(captureFps = fps.coerceIn(0.2f, 2f)) }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Capture FPS") },
        )
        Text(
            "API keys stay in EncryptedSharedPreferences on this device and are never written into the APK.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label)
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}
