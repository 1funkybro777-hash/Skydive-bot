package dev.skydive.agent

import android.Manifest
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.skydive.agent.runtime.SkydiveRuntime
import dev.skydive.agent.service.SkydiveAgentService
import dev.skydive.agent.ui.PermissionSnapshot
import dev.skydive.agent.ui.PermissionStatus
import dev.skydive.agent.ui.screens.HomeScreen
import dev.skydive.agent.ui.screens.OnboardingScreen
import dev.skydive.agent.ui.screens.SessionLogScreen
import dev.skydive.agent.ui.screens.SettingsScreen
import dev.skydive.agent.ui.theme.SkydiveTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SkydiveRuntime.init(this)
        setContent {
            SkydiveTheme {
                SkydiveRoot(
                    startSession = { prompt -> requestCapture(prompt) },
                    stopSession = { stopSession() },
                )
            }
        }
    }

    private var pendingPrompt: String? = null

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            val intent = Intent(this, SkydiveAgentService::class.java).apply {
                action = SkydiveAgentService.ACTION_START
                putExtra(SkydiveAgentService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(SkydiveAgentService.EXTRA_RESULT_DATA, data)
                putExtra(SkydiveAgentService.EXTRA_PROMPT, pendingPrompt)
            }
            ContextCompat.startForegroundService(this, intent)
        } else {
            SkydiveRuntime.setError("Screen capture permission was denied.")
        }
    }

    private fun requestCapture(prompt: String?) {
        pendingPrompt = prompt
        val manager = getSystemService(MediaProjectionManager::class.java)
        captureLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun stopSession() {
        startService(Intent(this, SkydiveAgentService::class.java).setAction(SkydiveAgentService.ACTION_STOP))
    }
}

@Composable
private fun SkydiveRoot(
    startSession: (String?) -> Unit,
    stopSession: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var permissions by remember { mutableStateOf(PermissionStatus.read(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissions = PermissionStatus.read(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissions = PermissionStatus.read(context)
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissions = PermissionStatus.read(context)
    }

    MainScaffold(
        permissions = permissions,
        startSession = startSession,
        stopSession = stopSession,
        onOpenAccessibility = {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        },
        onOpenOverlay = {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            context.startActivity(intent)
        },
        onRequestMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
        onRequestNotifications = {
            if (Build.VERSION.SDK_INT >= 33) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        },
        onRefreshPermissions = { permissions = PermissionStatus.read(context) },
    )
}

@Composable
private fun MainScaffold(
    permissions: PermissionSnapshot,
    startSession: (String?) -> Unit,
    stopSession: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlay: () -> Unit,
    onRequestMic: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRefreshPermissions: () -> Unit,
) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route ?: "home"
    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = route == "home",
                    onClick = { nav.navigate("home") { launchSingleTop = true; restoreState = true } },
                    icon = { Icon(Icons.Outlined.Home, contentDescription = "Home") },
                    label = { Text("Home") },
                )
                NavigationBarItem(
                    selected = route == "log",
                    onClick = { nav.navigate("log") { launchSingleTop = true; restoreState = true } },
                    icon = { Icon(Icons.Outlined.History, contentDescription = "Session log") },
                    label = { Text("Log") },
                )
                NavigationBarItem(
                    selected = route == "settings",
                    onClick = { nav.navigate("settings") { launchSingleTop = true; restoreState = true } },
                    icon = { Icon(Icons.Outlined.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") },
                )
            }
        },
    ) { padding ->
        NavHost(navController = nav, startDestination = "home", modifier = Modifier.padding(padding)) {
            composable("home") {
                if (!permissions.readyForSession) {
                    OnboardingScreen(
                        permissions = permissions,
                        onOpenAccessibility = onOpenAccessibility,
                        onOpenOverlay = onOpenOverlay,
                        onRequestMic = onRequestMic,
                        onRequestNotifications = onRequestNotifications,
                        onRefresh = onRefreshPermissions,
                    )
                } else {
                    HomeScreen(
                        permissions = permissions,
                        onStart = startSession,
                        onStop = stopSession,
                    )
                }
            }
            composable("log") { SessionLogScreen() }
            composable("settings") { SettingsScreen() }
        }
    }
}
