package dev.skydive.agent.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import androidx.core.content.ContextCompat
import dev.skydive.agent.accessibility.SkydiveAccessibilityService

data class PermissionSnapshot(
    val accessibility: Boolean,
    val overlay: Boolean,
    val microphone: Boolean,
    val notifications: Boolean,
) {
    val readyForSession: Boolean
        get() = accessibility && overlay && microphone && notifications
}

object PermissionStatus {
    fun read(context: Context): PermissionSnapshot {
        return PermissionSnapshot(
            accessibility = isAccessibilityEnabled(context),
            overlay = Settings.canDrawOverlays(context),
            microphone = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
            notifications = if (Build.VERSION.SDK_INT >= 33) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                true
            },
        )
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        if (SkydiveAccessibilityService.instance != null) return true
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val expected = "${context.packageName}/${SkydiveAccessibilityService::class.java.name}"
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) return true
        }
        return false
    }
}
