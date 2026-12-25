package dev.skydive.agent.ai

import android.os.SystemClock
import dev.skydive.agent.accessibility.SkydiveAccessibilityService
import dev.skydive.agent.capture.ScreenCaptureSession
import dev.skydive.agent.model.AgentAction
import dev.skydive.agent.model.AnnotationKind
import dev.skydive.agent.model.OverlayAnnotation
import dev.skydive.agent.model.ToolCall
import dev.skydive.agent.model.ToolResult
import dev.skydive.agent.runtime.SkydiveRuntime
import dev.skydive.agent.util.CoordinateMapper
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject

class ToolExecutor(
    private val capture: () -> ScreenCaptureSession?,
) {
    suspend fun execute(call: ToolCall): ToolResult {
        val args = try {
            JsonArgs.parseObject(call.argumentsJson)
        } catch (error: Exception) {
            return ToolResult(call.id, call.name, false, "Invalid tool arguments: ${error.message}")
        }
        return try {
            when (call.name) {
                "tap" -> tap(call, args)
                "long_press" -> longPress(call, args)
                "swipe" -> swipe(call, args)
                "scroll" -> scroll(call, args)
                "type_text" -> typeText(call, args)
                "global_action" -> global(call, args)
                "open_app" -> openApp(call, args)
                "circle_highlight" -> highlight(call, args)
                "get_ui_tree" -> uiTree(call)
                "wait" -> waitFor(call, args)
                "done" -> ToolResult(call.id, call.name, true, JsonArgs.string(args, "summary", "Done"))
                else -> ToolResult(call.id, call.name, false, "Unknown tool ${call.name}")
            }
        } catch (error: Exception) {
            ToolResult(call.id, call.name, false, "Tool ${call.name} failed: ${error.message}")
        }
    }

    fun describe(call: ToolCall): AgentAction {
        val summary = "${call.name} ${call.argumentsJson}".take(180)
        return AgentAction(call.name, call.argumentsJson, summary)
    }

    private suspend fun tap(call: ToolCall, args: JsonObject): ToolResult {
        val service = requireService()
        val (x, y) = mapPoint(args, "x", "y")
        showAnnotation(x, y, "Tap", AnnotationKind.Tap)
        val ok = service.tap(x, y)
        return ToolResult(call.id, call.name, ok, if (ok) "Tapped ($x, $y)" else "Tap gesture failed")
    }

    private suspend fun longPress(call: ToolCall, args: JsonObject): ToolResult {
        val service = requireService()
        val (x, y) = mapPoint(args, "x", "y")
        val duration = JsonArgs.long(args, "duration_ms", 700L)
        showAnnotation(x, y, "Long press", AnnotationKind.Tap)
        val ok = service.longPress(x, y, duration)
        return ToolResult(call.id, call.name, ok, if (ok) "Long-pressed ($x, $y)" else "Long press failed")
    }

    private suspend fun swipe(call: ToolCall, args: JsonObject): ToolResult {
        val service = requireService()
        val (x1, y1) = mapPoint(args, "x1", "y1")
        val (x2, y2) = mapPoint(args, "x2", "y2")
        val duration = JsonArgs.long(args, "duration_ms", 350L)
        val ok = service.swipe(x1, y1, x2, y2, duration)
        return ToolResult(call.id, call.name, ok, if (ok) "Swiped" else "Swipe failed")
    }

    private suspend fun scroll(call: ToolCall, args: JsonObject): ToolResult {
        val service = requireService()
        val (width, height) = screenSize()
        val direction = JsonArgs.string(args, "direction", "down").lowercase()
        val cx = width / 2f
        val cy = height / 2f
        val distanceY = height * 0.35f
        val distanceX = width * 0.35f
        val ok = when (direction) {
            "down" -> service.swipe(cx, cy + distanceY / 2, cx, cy - distanceY / 2, 320)
            "up" -> service.swipe(cx, cy - distanceY / 2, cx, cy + distanceY / 2, 320)
            "left" -> service.swipe(cx - distanceX / 2, cy, cx + distanceX / 2, cy, 320)
            "right" -> service.swipe(cx + distanceX / 2, cy, cx - distanceX / 2, cy, 320)
            else -> return ToolResult(call.id, call.name, false, "Unknown scroll direction $direction")
        }
        return ToolResult(call.id, call.name, ok, if (ok) "Scrolled $direction" else "Scroll failed")
    }

    private fun typeText(call: ToolCall, args: JsonObject): ToolResult {
        val service = requireService()
        val text = JsonArgs.string(args, "text")
        val ok = service.typeText(text)
        return ToolResult(call.id, call.name, ok, if (ok) "Typed ${text.length} characters" else "No editable field accepted the text")
    }

    private fun global(call: ToolCall, args: JsonObject): ToolResult {
        val service = requireService()
        val action = JsonArgs.string(args, "action")
        val ok = service.global(action)
        return ToolResult(call.id, call.name, ok, if (ok) "Global action $action" else "Global action failed")
    }

    private fun openApp(call: ToolCall, args: JsonObject): ToolResult {
        val service = requireService()
        val query = JsonArgs.string(args, "app_name_or_package")
        val ok = service.openApp(query)
        return ToolResult(call.id, call.name, ok, if (ok) "Opened $query" else "No launchable app matched $query")
    }

    private fun highlight(call: ToolCall, args: JsonObject): ToolResult {
        val (x, y) = mapPoint(args, "x", "y")
        val label = JsonArgs.string(args, "label", "Tap here")
        showAnnotation(x, y, label, AnnotationKind.Highlight)
        return ToolResult(call.id, call.name, true, "Highlighted ($x, $y): $label")
    }

    private fun uiTree(call: ToolCall): ToolResult {
        val service = requireService()
        return ToolResult(call.id, call.name, true, service.uiTreeSummary())
    }

    private suspend fun waitFor(call: ToolCall, args: JsonObject): ToolResult {
        val duration = JsonArgs.long(args, "duration_ms", 600L).coerceIn(100L, 5_000L)
        delay(duration)
        return ToolResult(call.id, call.name, true, "Waited ${duration}ms")
    }

    private fun requireService(): SkydiveAccessibilityService {
        return SkydiveAccessibilityService.instance
            ?: error("Accessibility service is not enabled")
    }

    private fun mapPoint(args: JsonObject, xKey: String, yKey: String): Pair<Float, Float> {
        val (width, height) = screenSize()
        val x = CoordinateMapper.toPixel(JsonArgs.double(args, xKey).toFloat(), width)
        val y = CoordinateMapper.toPixel(JsonArgs.double(args, yKey).toFloat(), height)
        return x to y
    }

    private fun screenSize(): Pair<Int, Int> {
        val session = capture()
        if (session != null) {
            val size = session.screenSize()
            if (size.first > 0 && size.second > 0) return size
        }
        val frame = session?.latestFrame()
        if (frame != null) return frame.screenWidth to frame.screenHeight
        return 1080 to 1920
    }

    private fun showAnnotation(x: Float, y: Float, label: String, kind: AnnotationKind) {
        SkydiveRuntime.setAnnotation(
            OverlayAnnotation(
                xPx = x,
                yPx = y,
                label = label,
                kind = kind,
                shownAtMs = SystemClock.uptimeMillis(),
            ),
        )
    }
}
