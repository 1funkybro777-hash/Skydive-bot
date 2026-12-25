package dev.skydive.agent.ai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

object ToolCatalog {
    const val SYSTEM_PROMPT = """
You are Skydive, an Android computer-use agent. You watch the phone screen and operate the UI for the user.
Coordinates are normalized from 0 to 1000, where (0,0) is the top-left and (1000,1000) is the bottom-right.
Prefer get_ui_tree before tapping when the target is unclear. Use circle_highlight when the user asks where to tap.
Never perform payments, purchases, account deletion, sending messages, or sensitive setting changes unless the user explicitly asked and confirmed.
If a review verdict says Retry or Loop Detected, change strategy instead of repeating the same action.
When the task is finished, call done with a short summary. Speak briefly.
"""

    data class ToolSpec(
        val name: String,
        val description: String,
        val properties: JsonObject,
        val required: List<String>,
    )

    val tools: List<ToolSpec> = listOf(
        tool("tap", "Tap a point on the screen.", props("x" to "number", "y" to "number"), listOf("x", "y")),
        tool(
            "long_press",
            "Long-press a point.",
            props("x" to "number", "y" to "number", "duration_ms" to "integer"),
            listOf("x", "y"),
        ),
        tool(
            "swipe",
            "Swipe from one point to another.",
            props(
                "x1" to "number",
                "y1" to "number",
                "x2" to "number",
                "y2" to "number",
                "duration_ms" to "integer",
            ),
            listOf("x1", "y1", "x2", "y2"),
        ),
        tool(
            "scroll",
            "Scroll the current screen.",
            buildJsonObject {
                putJsonObject("direction") {
                    put("type", "string")
                    putJsonArray("enum") {
                        add(JsonPrimitive("up"))
                        add(JsonPrimitive("down"))
                        add(JsonPrimitive("left"))
                        add(JsonPrimitive("right"))
                    }
                }
            },
            listOf("direction"),
        ),
        tool("type_text", "Type text into the focused editable field.", props("text" to "string"), listOf("text")),
        tool(
            "global_action",
            "Run a system navigation action.",
            buildJsonObject {
                putJsonObject("action") {
                    put("type", "string")
                    putJsonArray("enum") {
                        add(JsonPrimitive("back"))
                        add(JsonPrimitive("home"))
                        add(JsonPrimitive("recents"))
                        add(JsonPrimitive("notifications"))
                    }
                }
            },
            listOf("action"),
        ),
        tool(
            "open_app",
            "Open an installed app by name or package.",
            props("app_name_or_package" to "string"),
            listOf("app_name_or_package"),
        ),
        tool(
            "circle_highlight",
            "Draw a guide circle without clicking, so the user can see where to tap.",
            props("x" to "number", "y" to "number", "label" to "string"),
            listOf("x", "y"),
        ),
        tool("get_ui_tree", "Return a compact summary of visible clickable and editable nodes.", buildJsonObject {}, emptyList()),
        tool("wait", "Wait briefly for the UI to settle.", props("duration_ms" to "integer"), emptyList()),
        tool("done", "Finish the current task.", props("summary" to "string"), listOf("summary")),
    )

    fun grokToolsJson(): JsonArray = buildJsonArray {
        tools.forEach { spec ->
            add(
                buildJsonObject {
                    put("type", "function")
                    putJsonObject("function") {
                        put("name", spec.name)
                        put("description", spec.description)
                        put("parameters", parameterSchema(spec))
                    }
                },
            )
        }
    }

    fun geminiFunctionDeclarations(): JsonArray = buildJsonArray {
        tools.forEach { spec ->
            add(
                buildJsonObject {
                    put("name", spec.name)
                    put("description", spec.description)
                    put("parameters", parameterSchema(spec))
                },
            )
        }
    }

    fun grokVoiceToolsJson(): JsonArray = buildJsonArray {
        tools.forEach { spec ->
            add(
                buildJsonObject {
                    put("type", "function")
                    put("name", spec.name)
                    put("description", spec.description)
                    put("parameters", parameterSchema(spec))
                },
            )
        }
    }

    private fun parameterSchema(spec: ToolSpec): JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", spec.properties)
        putJsonArray("required") {
            spec.required.forEach { add(JsonPrimitive(it)) }
        }
    }

    private fun tool(
        name: String,
        description: String,
        properties: JsonObject,
        required: List<String>,
    ) = ToolSpec(name, description, properties, required)

    private fun props(vararg fields: Pair<String, String>): JsonObject = buildJsonObject {
        fields.forEach { (name, type) ->
            putJsonObject(name) { put("type", type) }
        }
    }
}
