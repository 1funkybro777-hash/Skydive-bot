package dev.skydive.agent.ai.grok

import android.util.Base64
import dev.skydive.agent.ai.ToolCatalog
import dev.skydive.agent.model.ProviderSettings
import dev.skydive.agent.model.ToolCall
import dev.skydive.agent.util.SecretRedactor
import dev.skydive.agent.util.UrlNormalizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

sealed class GrokVoiceEvent {
    data class Audio(val pcm: ByteArray) : GrokVoiceEvent()
    data class Transcript(val text: String) : GrokVoiceEvent()
    data class UserTranscript(val text: String) : GrokVoiceEvent()
    data class Tool(val call: ToolCall) : GrokVoiceEvent()
    data class Failure(val message: String) : GrokVoiceEvent()
    data object Closed : GrokVoiceEvent()
}

class GrokRealtimeVoice(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var socket: WebSocket? = null
    private val open = AtomicBoolean(false)

    suspend fun connect(
        settings: ProviderSettings,
        voiceModel: String,
        onEvent: (GrokVoiceEvent) -> Unit,
    ) {
        close()
        val ready = CompletableDeferred<Unit>()
        val base = UrlNormalizer.normalizeHttpBase(settings.baseUrl, "https://api.x.ai/v1")
        val wsBase = UrlNormalizer.toWebSocketBase(base)
        val model = voiceModel.ifBlank { "grok-voice-latest" }
        val url = "$wsBase/realtime?model=$model"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${settings.apiKey}")
            .build()
        socket = http.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    open.set(true)
                    webSocket.send(sessionUpdate().toString())
                    ready.complete(Unit)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handle(text, onEvent)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    open.set(false)
                    if (ready.isActive) ready.completeExceptionally(t)
                    onEvent(GrokVoiceEvent.Failure(SecretRedactor.redact(t.message ?: "Grok voice failed")))
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    open.set(false)
                    onEvent(GrokVoiceEvent.Closed)
                }
            },
        )
        withTimeout(12_000) { ready.await() }
    }

    fun appendAudio(pcm16k: ByteArray) {
        val current = socket ?: return
        if (!open.get()) return
        val payload = buildJsonObject {
            put("type", "input_audio_buffer.append")
            put("audio", Base64.encodeToString(pcm16k, Base64.NO_WRAP))
        }
        current.send(payload.toString())
    }

    fun sendToolOutput(callId: String, output: String) {
        val current = socket ?: return
        val item = buildJsonObject {
            put("type", "conversation.item.create")
            putJsonObject("item") {
                put("type", "function_call_output")
                put("call_id", callId)
                put("output", output)
            }
        }
        current.send(item.toString())
        current.send(buildJsonObject { put("type", "response.create") }.toString())
    }

    fun close() {
        open.set(false)
        socket?.close(1000, "session ended")
        socket = null
    }

    private fun sessionUpdate() = buildJsonObject {
        put("type", "session.update")
        putJsonObject("session") {
            put("voice", "eve")
            put("instructions", ToolCatalog.SYSTEM_PROMPT)
            putJsonObject("turn_detection") { put("type", "server_vad") }
            putJsonObject("audio") {
                putJsonObject("input") {
                    putJsonObject("format") {
                        put("type", "audio/pcm")
                        put("rate", 16000)
                    }
                }
                putJsonObject("output") {
                    putJsonObject("format") {
                        put("type", "audio/pcm")
                        put("rate", 24000)
                    }
                }
            }
            put("tools", ToolCatalog.grokVoiceToolsJson())
        }
    }

    private fun handle(text: String, onEvent: (GrokVoiceEvent) -> Unit) {
        val root = try {
            json.parseToJsonElement(text).jsonObject
        } catch (error: Exception) {
            onEvent(GrokVoiceEvent.Failure("Grok voice sent unreadable JSON"))
            return
        }
        when (root["type"]?.jsonPrimitive?.contentOrNull) {
            "response.output_audio.delta", "response.audio.delta" -> {
                val delta = root["delta"]?.jsonPrimitive?.contentOrNull ?: return
                onEvent(GrokVoiceEvent.Audio(Base64.decode(delta, Base64.DEFAULT)))
            }
            "response.output_audio_transcript.delta", "response.audio_transcript.delta" -> {
                val delta = root["delta"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (delta.isNotBlank()) onEvent(GrokVoiceEvent.Transcript(delta))
            }
            "conversation.item.input_audio_transcription.completed" -> {
                val transcript = root["transcript"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (transcript.isNotBlank()) onEvent(GrokVoiceEvent.UserTranscript(transcript))
            }
            "response.function_call_arguments.done" -> {
                onEvent(
                    GrokVoiceEvent.Tool(
                        ToolCall(
                            id = root["call_id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            name = root["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            argumentsJson = root["arguments"]?.jsonPrimitive?.contentOrNull ?: "{}",
                        ),
                    ),
                )
            }
            "error" -> {
                val message = root["error"]?.toString() ?: text
                onEvent(GrokVoiceEvent.Failure(SecretRedactor.redact(message).take(240)))
            }
        }
    }
}
