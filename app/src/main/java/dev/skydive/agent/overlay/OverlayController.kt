package dev.skydive.agent.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.skydive.agent.agent.AgentSessionController
import dev.skydive.agent.util.AgentLog

class OverlayController(
    context: Context,
    private val session: AgentSessionController,
) {
    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(WindowManager::class.java)
    private var hudView: ComposeView? = null
    private var annotationView: ComposeView? = null
    private var hudOwner: OverlayLifecycleOwner? = null
    private var annotationOwner: OverlayLifecycleOwner? = null
    private var hudParams: WindowManager.LayoutParams? = null

    fun show() {
        if (hudView != null) return
        showAnnotation()
        showHud()
    }

    fun hide() {
        remove(hudView)
        remove(annotationView)
        hudOwner?.destroy()
        annotationOwner?.destroy()
        hudView = null
        annotationView = null
        hudOwner = null
        annotationOwner = null
        hudParams = null
    }

    private fun showHud() {
        val owner = OverlayLifecycleOwner().also { it.start() }
        hudOwner = owner
        val view = ComposeView(appContext).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                OverlayHud(session) { dx, dy -> moveHud(dx, dy) }
            }
        }
        val params = overlayParams(focusable = true).apply {
            width = WindowManager.LayoutParams.WRAP_CONTENT
            height = WindowManager.LayoutParams.WRAP_CONTENT
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 160
        }
        hudParams = params
        try {
            windowManager.addView(view, params)
            hudView = view
        } catch (error: Exception) {
            owner.destroy()
            hudOwner = null
            throw error
        }
    }

    private fun showAnnotation() {
        val owner = OverlayLifecycleOwner().also { it.start() }
        annotationOwner = owner
        val view = ComposeView(appContext).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent { AnnotationLayer() }
        }
        val params = overlayParams(focusable = false).apply {
            width = WindowManager.LayoutParams.MATCH_PARENT
            height = WindowManager.LayoutParams.MATCH_PARENT
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        try {
            windowManager.addView(view, params)
            annotationView = view
        } catch (error: Exception) {
            owner.destroy()
            annotationOwner = null
            throw error
        }
    }

    private fun moveHud(dx: Float, dy: Float) {
        val view = hudView ?: return
        val params = hudParams ?: return
        params.x += dx.toInt()
        params.y += dy.toInt()
        windowManager.updateViewLayout(view, params)
    }

    private fun remove(view: ComposeView?) {
        if (view == null) return
        try {
            windowManager.removeView(view)
        } catch (error: IllegalArgumentException) {
            AgentLog.warn("Overlay view was already detached", error)
        }
    }

    private fun overlayParams(focusable: Boolean): WindowManager.LayoutParams {
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            flags,
            PixelFormat.TRANSLUCENT,
        )
    }
}
