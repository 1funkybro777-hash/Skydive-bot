package dev.skydive.agent.ai.gemini

import android.util.Base64
import dev.skydive.agent.ai.ToolCatalog
import dev.skydive.agent.model.ProviderSettings
import dev.skydive.agent.model.ToolCall
import dev.skydive.agent.util.SecretRedactor
import dev.skydive.agent.util.UrlNormalizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

sealed class GeminiEvent {
    data class Audio(val pcm24k: ByteArray) : GeminiEvent()
    data class Transcript(val text: String, val fromUser: Boolean) : GeminiEvent()
    data class Tools(val calls: List<ToolCall>) : GeminiEvent()
    data class TurnComplete(val unused: Boolean = true) : GeminiEvent()
    data class Failure(val message: String) : GeminiEvent()
    data object Closed : GeminiEvent()
}

class GeminiLiveClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var socket: WebSocket? = null
    private val open = AtomicBoolean(false)
    private var setupDone: CompletableDeferred<Unit>? = null

    suspend fun testKey(settings: ProviderSettings): String = withContext(Dispatchers.IO) {
        val base = UrlNormalizer.normalizeHttpBase(settings.baseUrl, "https://generativelanguage.googleapis.com")
        val url = UrlNormalizer.join(base, "v1beta/models") + "?key=" + settings.apiKey
        val request = Request.Builder().url(url).get().build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("Gemini key test failed (${response.code}): ${SecretRedactor.redact(body).take(240)}")
            }
            "Gemini key accepted."
        }
    }

    suspend fun connect(
        settings: ProviderSettings,
        onEvent: (GeminiEvent) -> Unit,
    ) {
        close()
        val ready = CompletableDeferred<Unit>()
        setupDone = ready
        val base = UrlNormalizer.normalizeHttpBase(settings.baseUrl, "https://generativelanguage.googleapis.com")
        val wsBase = UrlNormalizer.toWebSocketBase(base)
        val model = settings.model.ifBlank { "gemini-live-1" }.removePrefix("models/")
        val url = "$wsBase/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=${settings.apiKey}"
        val request = Request.Builder().url(url).build()
        socket = http.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    open.set(true)
                    webSocket.send(setupMessage(model).toString())
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handleServerMessage(text, onEvent)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    open.set(false)
                    val message = SecretRedactor.redact(t.message ?: "Gemini Live connection failed")
                    if (ready.isActive) ready.completeExceptionally(t)
                    onEvent(GeminiEvent.Failure(message))
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    open.set(false)
                    onEvent(GeminiEvent.Closed)
                }
            },
        )
        withTimeout(15_000) { ready.await() }
    }

    fun sendText(text: String) {
        send(
            buildJsonObject {
                putJsonObject("realtimeInput") { put("text", text) }
            },
        )
    }

    fun sendAudio(pcm16k: ByteArray) {
        val encoded = Base64.encodeToString(pcm16k, Base64.NO_WRAP)
        send(
            buildJsonObject {
                putJsonObject("realtimeInput") {
                    putJsonObject("audio") {
                        put("mimeType", "audio/pcm;rate=16000")
                        put("data", encoded)
                    }
                }
            },
        )
    }

    fun sendVideo(jpeg: ByteArray) {
        val encoded = Base64.encodeToString(jpeg, Base64.NO_WRAP)
        send(
            buildJsonObject {
                putJsonObject("realtimeInput") {
                    putJsonObject("video") {
                        put("mimeType", "image/jpeg")
                        put("data", encoded)
                    }
                }
            },
        )
    }

    fun sendToolResponses(results: List<Pair<ToolCall, String>>) {
        send(
            buildJsonObject {
                putJsonObject("toolResponse") {
                    putJsonArray("functionResponses") {
                        results.forEach { (call, output) ->
                            add(
                                buildJsonObject {
                                    put("name", call.name)
                                    put("id", call.id)
                                    putJsonObject("response") { put("result", output) }
                                },
                            )
                        }
                    }
                }
            },
        )
    }

    fun close() {
        open.set(false)
        socket?.close(1000, "session ended")
        socket = null
    }

    private fun send(payload: JsonObject) {
        val current = socket
        if (current == null || !open.get()) {
            error("Gemini Live socket is not connected")
        }
        current.send(payload.toString())
    }

    private fun setupMessage(model: String): JsonObject = buildJsonObject {
        putJsonObject("setup") {
            put("model", "models/$model")
            putJsonObject("generationConfig") {
                putJsonArray("responseModalities") { add(kotlinx.serialization.json.JsonPrimitive("AUDIO")) }
            }
            putJsonObject("systemInstruction") {
                putJsonArray("parts") {
                    add(buildJsonObject { put("text", ToolCatalog.SYSTEM_PROMPT) })
                }
            }
            putJsonArray("tools") {
                add(
                    buildJsonObject {
                        put("functionDeclarations", ToolCatalog.geminiFunctionDeclarations())
                    },
                )
            }
            putJsonObject("inputAudioTranscription") {}
            putJsonObject("outputAudioTranscription") {}
        }
    }

    private fun handleServerMessage(text: String, onEvent: (GeminiEvent) -> Unit) {
        val root = try {
            json.parseToJsonElement(text).jsonObject
        } catch (error: Exception) {
            onEvent(GeminiEvent.Failure("Gemini sent unreadable JSON: ${error.message}"))
            return
        }
        if (root.containsKey("setupComplete")) {
            setupDone?.complete(Unit)
            return
        }
        root["toolCall"]?.jsonObject?.get("functionCalls")?.jsonArray?.let { calls ->
            val parsed = calls.mapIndexed { index, element ->
                val obj = element.jsonObject
                val args = obj["args"]?.toString() ?: "{}"
                ToolCall(
                    id = obj["id"]?.jsonPrimitive?.contentOrNull ?: "gemini_$index",
                    name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    argumentsJson = args,
                )
            }
            if (parsed.isNotEmpty()) onEvent(GeminiEvent.Tools(parsed))
        }
        val server = root["serverContent"]?.jsonObject ?: return
        server["inputTranscription"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull?.let {
            if (it.isNotBlank()) onEvent(GeminiEvent.Transcript(it, fromUser = true))
        }
        server["outputTranscription"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull?.let {
            if (it.isNotBlank()) onEvent(GeminiEvent.Transcript(it, fromUser = false))
        }
        server["modelTurn"]?.jsonObject?.get("parts")?.jsonArray?.forEach { part ->
            val inline = part.jsonObject["inlineData"]?.jsonObject ?: return@forEach
            val data = inline["data"]?.jsonPrimitive?.contentOrNull ?: return@forEach
            val bytes = Base64.decode(data, Base64.DEFAULT)
            onEvent(GeminiEvent.Audio(bytes))
        }
        if (server["turnComplete"]?.jsonPrimitive?.contentOrNull == "true" ||
            server["turnComplete"].toString() == "true"
        ) {
            onEvent(GeminiEvent.TurnComplete())
        }
    }
}
