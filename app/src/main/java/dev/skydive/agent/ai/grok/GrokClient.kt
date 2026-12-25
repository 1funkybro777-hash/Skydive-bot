package dev.skydive.agent.ai.grok

import dev.skydive.agent.ai.ToolCatalog
import dev.skydive.agent.model.ProviderSettings
import dev.skydive.agent.model.ToolCall
import dev.skydive.agent.util.SecretRedactor
import dev.skydive.agent.util.UrlNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

data class GrokTurn(
    val text: String,
    val toolCalls: List<ToolCall>,
    val assistantMessage: JsonObject,
)

class GrokClient(
    private val http: OkHttpClient = defaultClient(),
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun testKey(settings: ProviderSettings): String = withContext(Dispatchers.IO) {
        val base = UrlNormalizer.normalizeHttpBase(settings.baseUrl, "https://api.x.ai/v1")
        val request = Request.Builder()
            .url(UrlNormalizer.join(base, "models"))
            .header("Authorization", "Bearer ${settings.apiKey}")
            .get()
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("Grok key test failed (${response.code}): ${SecretRedactor.redact(body).take(240)}")
            }
            "Grok key accepted."
        }
    }

    suspend fun complete(
        settings: ProviderSettings,
        messages: JsonArray,
    ): GrokTurn = withContext(Dispatchers.IO) {
        val base = UrlNormalizer.normalizeHttpBase(settings.baseUrl, "https://api.x.ai/v1")
        val payload = buildJsonObject {
            put("model", settings.model.ifBlank { "grok-4.7" })
            put("messages", messages)
            put("tools", ToolCatalog.grokToolsJson())
            put("tool_choice", "auto")
            put("parallel_tool_calls", false)
            put("temperature", 0.2)
        }
        val body = executeWithRetry(base, settings.apiKey, payload.toString())
        parseTurn(body)
    }

    private suspend fun executeWithRetry(base: String, apiKey: String, payload: String): String {
        var lastError: Exception? = null
        repeat(3) { attempt ->
            try {
                val request = Request.Builder()
                    .url(UrlNormalizer.join(base, "chat/completions"))
                    .header("Authorization", "Bearer $apiKey")
                    .header("Content-Type", "application/json")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
                http.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (response.code == 429 || response.code >= 500) {
                        throw IOException("Grok transient error ${response.code}: ${SecretRedactor.redact(text).take(180)}")
                    }
                    if (!response.isSuccessful) {
                        error("Grok request failed (${response.code}): ${SecretRedactor.redact(text).take(240)}")
                    }
                    return text
                }
            } catch (error: IOException) {
                lastError = error
                delay(400L * (attempt + 1))
            }
        }
        throw lastError ?: IOException("Grok request failed")
    }

    fun parseTurn(body: String): GrokTurn {
        val root = json.parseToJsonElement(body).jsonObject
        val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: error("Grok response missing choices")
        val message = choice["message"]?.jsonObject ?: error("Grok response missing message")
        val text = when (val content = message["content"]) {
            is JsonPrimitive -> content.contentOrNull.orEmpty()
            is JsonArray -> content.joinToString("") { part ->
                part.jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
            }
            else -> ""
        }
        val toolCalls = message["tool_calls"]?.jsonArray?.mapIndexed { index, element ->
            val obj = element.jsonObject
            val function = obj["function"]?.jsonObject
            val argsElement = function?.get("arguments")
            val args = when (argsElement) {
                is JsonPrimitive -> argsElement.contentOrNull ?: "{}"
                is JsonObject -> argsElement.toString()
                else -> "{}"
            }
            ToolCall(
                id = obj["id"]?.jsonPrimitive?.contentOrNull ?: "call_$index",
                name = function?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty(),
                argumentsJson = args,
            )
        }.orEmpty()
        return GrokTurn(text = text, toolCalls = toolCalls, assistantMessage = message)
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        fun userVisionMessage(text: String, jpegBase64: String): JsonObject = buildJsonObject {
            put("role", "user")
            putJsonArray("content") {
                add(
                    buildJsonObject {
                        put("type", "text")
                        put("text", text)
                    },
                )
                add(
                    buildJsonObject {
                        put("type", "image_url")
                        putJsonObject("image_url") {
                            put("url", "data:image/jpeg;base64,$jpegBase64")
                            put("detail", "high")
                        }
                    },
                )
            }
        }

        fun toolResultMessage(callId: String, output: String): JsonObject = buildJsonObject {
            put("role", "tool")
            put("tool_call_id", callId)
            put("content", output)
        }

        fun systemMessage(text: String): JsonObject = buildJsonObject {
            put("role", "system")
            put("content", text)
        }

        fun textUserMessage(text: String): JsonObject = buildJsonObject {
            put("role", "user")
            put("content", text)
        }

        fun messagesOf(items: List<JsonObject>): JsonArray = buildJsonArray {
            items.forEach { add(it) }
        }
    }
}
