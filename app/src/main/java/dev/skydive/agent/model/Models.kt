package dev.skydive.agent.model

enum class AiProviderId {
    GROK,
    GEMINI,
}

enum class AgentState {
    Idle,
    Listening,
    Thinking,
    Acting,
    Paused,
    AwaitingConfirmation,
}

enum class ReviewVerdict {
    Approved,
    NeedsConfirmation,
    Retry,
    LoopDetected,
}

enum class InputMode {
    Voice,
    Text,
}

data class ProviderSettings(
    val apiKey: String = "",
    val model: String = "",
    val baseUrl: String = "",
)

data class AppSettings(
    val provider: AiProviderId = AiProviderId.GROK,
    val grok: ProviderSettings = ProviderSettings(
        model = Defaults.GROK_MODEL,
        baseUrl = Defaults.GROK_BASE_URL,
    ),
    val gemini: ProviderSettings = ProviderSettings(
        model = Defaults.GEMINI_MODEL,
        baseUrl = Defaults.GEMINI_BASE_URL,
    ),
    val grokVoiceModel: String = Defaults.GROK_VOICE_MODEL,
    val captureFps: Float = Defaults.CAPTURE_FPS,
    val jpegQuality: Int = Defaults.JPEG_QUALITY,
    val maxFrameEdge: Int = Defaults.MAX_FRAME_EDGE,
    val reviewAgentEnabled: Boolean = true,
    val voiceEnabled: Boolean = true,
    val preferRealtimeVoice: Boolean = true,
    val maxSteps: Int = Defaults.MAX_STEPS,
) {
    fun activeProvider(): ProviderSettings = when (provider) {
        AiProviderId.GROK -> grok
        AiProviderId.GEMINI -> gemini
    }
}

object Defaults {
    const val GROK_MODEL = "grok-4.7"
    const val GROK_BASE_URL = "https://api.x.ai/v1"
    const val GROK_VOICE_MODEL = "grok-voice-latest"
    const val GEMINI_MODEL = "gemini-live-1"
    const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com"
    const val CAPTURE_FPS = 1f
    const val JPEG_QUALITY = 55
    const val MAX_FRAME_EDGE = 720
    const val MAX_STEPS = 40
}

data class ScreenFrame(
    val jpeg: ByteArray,
    val width: Int,
    val height: Int,
    val screenWidth: Int,
    val screenHeight: Int,
    val capturedAtMs: Long,
    val fingerprint: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ScreenFrame) return false
        return fingerprint == other.fingerprint &&
            capturedAtMs == other.capturedAtMs &&
            width == other.width &&
            height == other.height &&
            jpeg.contentEquals(other.jpeg)
    }

    override fun hashCode(): Int {
        var result = jpeg.contentHashCode()
        result = 31 * result + fingerprint.hashCode()
        result = 31 * result + capturedAtMs.hashCode()
        return result
    }
}

data class ToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String,
)

data class ToolResult(
    val callId: String,
    val name: String,
    val ok: Boolean,
    val output: String,
)

data class AgentAction(
    val name: String,
    val argumentsJson: String,
    val summary: String,
)

data class ReviewDecision(
    val verdict: ReviewVerdict,
    val reason: String,
    val guidance: String = "",
)

data class OverlayAnnotation(
    val xPx: Float,
    val yPx: Float,
    val label: String,
    val kind: AnnotationKind,
    val shownAtMs: Long,
)

enum class AnnotationKind {
    Tap,
    Highlight,
}

data class PendingConfirmation(
    val action: AgentAction,
    val reason: String,
)

data class SessionLogEntry(
    val id: Long,
    val atMs: Long,
    val kind: LogKind,
    val title: String,
    val detail: String,
    val verdict: ReviewVerdict? = null,
)

enum class LogKind {
    System,
    User,
    Model,
    Action,
    Review,
    Error,
}

data class SessionUiState(
    val agentState: AgentState = AgentState.Idle,
    val inputMode: InputMode = InputMode.Voice,
    val statusLine: String = "Idle",
    val lastVerdict: ReviewVerdict? = null,
    val lastVerdictReason: String = "",
    val pendingConfirmation: PendingConfirmation? = null,
    val annotation: OverlayAnnotation? = null,
    val sessionActive: Boolean = false,
    val lastError: String? = null,
)
