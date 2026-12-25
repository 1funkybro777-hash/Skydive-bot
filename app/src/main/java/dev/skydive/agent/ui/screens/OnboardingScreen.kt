package dev.skydive.agent.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.skydive.agent.ui.PermissionSnapshot

@Composable
fun OnboardingScreen(
    permissions: PermissionSnapshot,
    onOpenAccessibility: () -> Unit,
    onOpenOverlay: () -> Unit,
    onRequestMic: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRefresh: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Set up Skydive", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Skydive watches the screen and can operate other apps. Grant each permission below. Screen capture is requested when you start a session.",
            style = MaterialTheme.typography.bodyMedium,
        )
        PermissionCard(
            title = "Accessibility service",
            detail = "Required so the agent can tap, type, scroll, and read the UI.",
            granted = permissions.accessibility,
            actionLabel = "Open Accessibility settings",
            onAction = onOpenAccessibility,
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Sideload tip", style = MaterialTheme.typography.titleSmall)
                Text(
                    "If this APK was installed outside the Play Store, Android may block the accessibility toggle. Open App info, tap the overflow menu, and choose Allow restricted settings. End any active phone call before turning the service on.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        PermissionCard(
            title = "Display over other apps",
            detail = "Shows the floating HUD, emergency stop, and tap highlights.",
            granted = permissions.overlay,
            actionLabel = "Allow overlay",
            onAction = onOpenOverlay,
        )
        PermissionCard(
            title = "Microphone",
            detail = "Used for live voice input to Grok or Gemini.",
            granted = permissions.microphone,
            actionLabel = "Allow microphone",
            onAction = onRequestMic,
        )
        if (Build.VERSION.SDK_INT >= 33) {
            PermissionCard(
                title = "Notifications",
                detail = "Required for the persistent session notification and Stop action.",
                granted = permissions.notifications,
                actionLabel = "Allow notifications",
                onAction = onRequestNotifications,
            )
        }
        PermissionCard(
            title = "Screen capture",
            detail = "Android asks for this when a session starts. Skydive captures downscaled frames for the model.",
            granted = false,
            actionLabel = "Requested on Start",
            onAction = onRefresh,
            pending = true,
        )
        OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
            Text("Refresh permission status")
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun PermissionCard(
    title: String,
    detail: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    pending: Boolean = false,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    text = when {
                        pending -> "On start"
                        granted -> "Granted"
                        else -> "Needed"
                    },
                    color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                )
            }
            Text(detail, style = MaterialTheme.typography.bodySmall)
            if (!granted && !pending) {
                Button(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}
