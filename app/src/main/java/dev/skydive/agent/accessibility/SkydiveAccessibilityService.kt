package dev.skydive.agent.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class SkydiveAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()
            if (!pkg.isNullOrBlank()) {
                foregroundPackage = pkg
            }
        }
    }

    override fun onInterrupt() {
        // Gestures are cancelled by the system; the agent loop observes the failed result.
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) {
            instance = null
        }
        return super.onUnbind(intent)
    }

    suspend fun tap(x: Float, y: Float): Boolean = stroke(x, y, x, y, 60L)

    suspend fun longPress(x: Float, y: Float, durationMs: Long): Boolean =
        stroke(x, y, x, y, durationMs.coerceIn(400L, 3_000L))

    suspend fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean =
        stroke(x1, y1, x2, y2, durationMs.coerceIn(80L, 2_500L))

    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        val target = focused ?: findEditable(root)
        if (target == null) {
            recycleQuietly(root)
            return false
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) ||
            target.performAction(AccessibilityNodeInfo.ACTION_FOCUS) &&
            target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (target !== root && target !== focused) recycleQuietly(target)
        if (focused != null && focused !== root) recycleQuietly(focused)
        recycleQuietly(root)
        return ok
    }

    fun global(action: String): Boolean {
        val mapped = when (action.lowercase()) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            else -> return false
        }
        return performGlobalAction(mapped)
    }

    fun openApp(query: String): Boolean {
        val pm = packageManager
        val launch = pm.getLaunchIntentForPackage(query)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launch)
            return true
        }
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val matches = pm.queryIntentActivities(launcher, 0)
        val needle = query.trim().lowercase()
        val found = matches.firstOrNull { info ->
            val label = info.loadLabel(pm).toString().lowercase()
            val pkg = info.activityInfo.packageName.lowercase()
            label == needle || label.contains(needle) || pkg == needle
        } ?: return false
        val intent = pm.getLaunchIntentForPackage(found.activityInfo.packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        return true
    }

    fun uiTreeSummary(maxNodes: Int = 40): String {
        val root = rootInActiveWindow ?: return "ui_tree unavailable: no active window"
        val builder = StringBuilder()
        builder.append("package=").append(foregroundPackage.ifBlank { root.packageName ?: "unknown" })
        builder.append('\n')
        var count = 0
        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (count >= maxNodes || depth > 12) return
            val interesting = node.isClickable || node.isEditable || node.isCheckable || node.isScrollable
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            if (interesting || text.isNotEmpty() || desc.isNotEmpty()) {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                builder.append("  ".repeat(depth.coerceAtMost(4)))
                builder.append(node.className?.toString()?.substringAfterLast('.') ?: "node")
                if (node.isClickable) builder.append(" clickable")
                if (node.isEditable) builder.append(" editable")
                if (node.isScrollable) builder.append(" scrollable")
                if (text.isNotEmpty()) builder.append(" text=\"").append(text.take(80)).append('"')
                if (desc.isNotEmpty()) builder.append(" desc=\"").append(desc.take(80)).append('"')
                builder.append(" bounds=")
                    .append(bounds.left).append(',').append(bounds.top).append(',')
                    .append(bounds.right).append(',').append(bounds.bottom)
                builder.append('\n')
                count++
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                walk(child, depth + 1)
                recycleQuietly(child)
            }
        }
        try {
            walk(root, 0)
        } finally {
            recycleQuietly(root)
        }
        if (count == 0) builder.append("(no labeled nodes)\n")
        return builder.toString()
    }

    fun currentPackage(): String = foregroundPackage

    private suspend fun stroke(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        durationMs: Long,
    ): Boolean {
        val path = Path().apply {
            moveTo(x1, y1)
            if (x1 != x2 || y1 != y2) lineTo(x2, y2)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        val completed = withTimeoutOrNull(durationMs + 1_500L) {
            suspendCancellableCoroutine { cont ->
                val dispatched = dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(false)
                        }
                    },
                    null,
                )
                if (!dispatched && cont.isActive) {
                    cont.resume(false)
                }
            }
        }
        return completed == true
    }

    private fun findEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable) {
            @Suppress("DEPRECATION")
            return AccessibilityNodeInfo.obtain(node)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findEditable(child)
            recycleQuietly(child)
            if (found != null) return found
        }
        return null
    }

    private fun recycleQuietly(node: AccessibilityNodeInfo) {
        try {
            @Suppress("DEPRECATION")
            node.recycle()
        } catch (error: Exception) {
            // A node can already be recycled after the window changes. Keep the service alive.
            android.util.Log.d("Skydive", "Accessibility node recycle skipped: ${error.message}")
        }
    }

    companion object {
        @Volatile
        var instance: SkydiveAccessibilityService? = null
            private set

        @Volatile
        var foregroundPackage: String = ""
            private set
    }
}
