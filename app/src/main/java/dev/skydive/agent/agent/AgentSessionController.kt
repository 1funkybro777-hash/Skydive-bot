package dev.skydive.agent.agent

import android.content.Context
import android.util.Base64
import dev.skydive.agent.accessibility.SkydiveAccessibilityService
import dev.skydive.agent.ai.ToolCatalog
import dev.skydive.agent.ai.ToolExecutor
import dev.skydive.agent.ai.gemini.GeminiEvent
import dev.skydive.agent.ai.gemini.GeminiLiveClient
import dev.skydive.agent.ai.grok.GrokClient
import dev.skydive.agent.ai.grok.GrokRealtimeVoice
import dev.skydive.agent.ai.grok.GrokVoiceEvent
import dev.skydive.agent.capture.ScreenCaptureSession
import dev.skydive.agent.data.SessionLogStore
import dev.skydive.agent.model.AgentState
import dev.skydive.agent.model.AiProviderId
import dev.skydive.agent.model.AppSettings
import dev.skydive.agent.model.InputMode
import dev.skydive.agent.model.LogKind
import dev.skydive.agent.model.PendingConfirmation
import dev.skydive.agent.model.ReviewVerdict
import dev.skydive.agent.model.ScreenFrame
import dev.skydive.agent.model.ToolCall
import dev.skydive.agent.model.ToolResult
import dev.skydive.agent.overlay.OverlayController
import dev.skydive.agent.review.SkydiveReviewAgent
import dev.skydive.agent.runtime.SkydiveRuntime
import dev.skydive.agent.util.SecretRedactor
import dev.skydive.agent.voice.PcmPlayer
import dev.skydive.agent.voice.PcmRecorder
import dev.skydive.agent.voice.SystemSpeech
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import java.util.concurrent.atomic.AtomicBoolean

class AgentSessionController(
    context: Context,
    private val scope: CoroutineScope,
    private val log: SessionLogStore,
    private val onStopped: () -> Unit,
) {
    private val appContext = context.applicationContext
    private val reviewAgent = SkydiveReviewAgent()
    private val grok = GrokClient()
    private val gemini = GeminiLiveClient()
    private val grokVoice = GrokRealtimeVoice()
    private val speech = SystemSpeech(appContext)
    private val overlay = OverlayController(appContext, this)
    private val toolMutex = Mutex()

    private var capture: ScreenCaptureSession? = null
    private var executor: ToolExecutor? = null
    private var loopJob: Job? = null
    private var frameJob: Job? = null
    private var recorder: PcmRecorder? = null
    private var player: PcmPlayer? = null

    private val paused = AtomicBoolean(false)
    private val stopped = AtomicBoolean(false)
    private var confirmation: CompletableDeferred<Boolean>? = null
    private val userMessages = Channel<String>(Channel.BUFFERED)

    @Volatile
    private var settings: AppSettings = AppSettings()

    fun start(resultCode: Int, resultData: android.content.Intent, initialPrompt: String?) {
        stopped.set(false)
        paused.set(false)
        settings = SkydiveRuntime.settingsStore.current()
        reviewAgent.reset()
        log.clear()
        log.append(LogKind.System, "Session started", "Provider ${settings.provider}")
        SkydiveRuntime.setSessionActive(true)
        SkydiveRuntime.setState(AgentState.Thinking, "Starting screen capture")

        val session = ScreenCaptureSession(
            context = appContext,
            resultCode = resultCode,
            resultData = resultData,
            maxFrameEdge = settings.maxFrameEdge,
            jpegQuality = settings.jpegQuality,
            captureFps = settings.captureFps,
            onProjectionStopped = { stop("Screen capture ended") },
        )
        capture = session
        executor = ToolExecutor { capture }
        session.start()
        try {
            overlay.show()
        } catch (error: Exception) {
            stop("Overlay permission is required")
            throw error
        }
        speech.ensureTts()

        loopJob = scope.launch {
            try {
                waitForFirstFrame()
                when (settings.provider) {
                    AiProviderId.GROK -> runGrok(initialPrompt)
                    AiProviderId.GEMINI -> runGemini(initialPrompt)
                }
            } catch (error: Exception) {
                if (!stopped.get()) {
                    val message = SecretRedactor.redact(error.message ?: "Agent session failed")
                    log.append(LogKind.Error, "Session error", message)
                    SkydiveRuntime.setError(message)
                    stop(message)
                }
            }
        }
    }

    fun pause() {
        paused.set(true)
        SkydiveRuntime.setState(AgentState.Paused, "Paused")
        log.append(LogKind.System, "Paused", "Agent loop paused by user")
    }

    fun resume() {
        paused.set(false)
        SkydiveRuntime.setState(AgentState.Listening, "Listening")
        log.append(LogKind.System, "Resumed", "Agent loop resumed")
    }

    fun togglePause() {
        if (paused.get()) resume() else pause()
    }

    fun stop(reason: String = "Stopped") {
        if (!stopped.compareAndSet(false, true)) return
        paused.set(false)
        confirmation?.complete(false)
        userMessages.trySend("")
        loopJob?.cancel()
        frameJob?.cancel()
        recorder?.stop()
        player?.stop()
        grokVoice.close()
        gemini.close()
        speech.shutdown()
        overlay.hide()
        capture?.stop()
        capture = null
        SkydiveRuntime.setSessionActive(false)
        SkydiveRuntime.setState(AgentState.Idle, reason)
        log.append(LogKind.System, "Session stopped", reason)
        onStopped()
    }

    fun submitText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        log.append(LogKind.User, "User", trimmed)
        if (settings.provider == AiProviderId.GEMINI && !stopped.get()) {
            try {
                gemini.sendText(trimmed)
            } catch (error: Exception) {
                log.append(LogKind.Error, "Gemini", error.message ?: "Could not send text")
            }
        } else {
            userMessages.trySend(trimmed)
        }
    }

    fun confirmPending(approved: Boolean) {
        confirmation?.complete(approved)
    }

    fun setInputMode(mode: InputMode) {
        SkydiveRuntime.setInputMode(mode)
    }

    fun requestVoiceTurn() {
        if (SkydiveRuntime.ui.value.inputMode != InputMode.Voice) return
        scope.launch {
            SkydiveRuntime.setState(AgentState.Listening, "Listening")
            speech.listenOnce(
                onResult = { submitText(it) },
                onError = { message ->
                    log.append(LogKind.Error, "Speech", message)
                    SkydiveRuntime.setError(message)
                },
            )
        }
    }

    private suspend fun runGrok(initialPrompt: String?) {
        val provider = settings.grok
        if (provider.apiKey.isBlank()) error("Add a Grok API key in Settings.")
        val history = mutableListOf<JsonObject>(GrokClient.systemMessage(ToolCatalog.SYSTEM_PROMPT))
        var realtimeReady = false
        if (settings.voiceEnabled && settings.preferRealtimeVoice) {
            realtimeReady = startGrokRealtime()
        }
        if (!realtimeReady && settings.voiceEnabled) {
            log.append(LogKind.System, "Voice fallback", "Using Android speech recognition and TTS")
        }

        var prompt = initialPrompt?.trim().orEmpty()
        var steps = 0
        while (scope.isActive && !stopped.get() && steps < settings.maxSteps) {
            awaitIfPaused()
            if (prompt.isBlank()) {
                prompt = awaitUserUtterance(realtimeReady)
            }
            if (prompt.isBlank() || stopped.get()) break
            log.append(LogKind.User, "Instruction", prompt)
            steps += executeGrokInstruction(history, prompt)
            prompt = ""
        }
        if (steps >= settings.maxSteps) {
            log.append(LogKind.System, "Step limit", "Reached max steps ${settings.maxSteps}")
        }
        if (!stopped.get()) {
            SkydiveRuntime.setState(AgentState.Idle, "Task loop finished")
        }
    }

    private suspend fun executeGrokInstruction(history: MutableList<JsonObject>, prompt: String): Int {
        var steps = 0
        var guidance = ""
        var turnPrompt = prompt
        while (scope.isActive && !stopped.get() && steps < settings.maxSteps) {
            awaitIfPaused()
            steps++
            SkydiveRuntime.setState(AgentState.Thinking, "Thinking")
            val frame = requireFrame()
            val userText = buildString {
                append(turnPrompt)
                if (guidance.isNotBlank()) {
                    append("\nReview guidance: ")
                    append(guidance)
                }
                append("\nForeground package: ")
                append(SkydiveAccessibilityService.foregroundPackage)
            }
            trimHistory(history)
            history += GrokClient.userVisionMessage(userText, Base64.encodeToString(frame.jpeg, Base64.NO_WRAP))
            val turn = grok.complete(settings.grok, GrokClient.messagesOf(history))
            history += turn.assistantMessage
            if (turn.text.isNotBlank()) {
                log.append(LogKind.Model, "Grok", turn.text)
                speak(turn.text)
            }
            if (turn.toolCalls.isEmpty()) {
                return steps
            }
            var finished = false
            for (call in turn.toolCalls) {
                val result = executeReviewed(call)
                history += GrokClient.toolResultMessage(call.id, result.output)
                guidance = result.output.takeIf { result.ok.not() }.orEmpty()
                if (call.name == "done") finished = true
            }
            if (finished) return steps
            turnPrompt = "Continue the current task using the latest screenshot."
            guidance = SkydiveRuntime.ui.value.lastVerdictReason.takeIf {
                SkydiveRuntime.ui.value.lastVerdict == ReviewVerdict.Retry ||
                    SkydiveRuntime.ui.value.lastVerdict == ReviewVerdict.LoopDetected
            }.orEmpty()
        }
        return steps
    }

    private suspend fun runGemini(initialPrompt: String?) {
        val provider = settings.gemini
        if (provider.apiKey.isBlank()) error("Add a Gemini API key in Settings.")
        player = PcmPlayer(24_000).also { it.start() }
        gemini.connect(provider) { event ->
            scope.launch { handleGeminiEvent(event) }
        }
        startFramePump { frame -> gemini.sendVideo(frame.jpeg) }
        if (settings.voiceEnabled) {
            recorder = PcmRecorder(16_000).also { rec ->
                rec.start(scope) { chunk ->
                    if (!paused.get() && !stopped.get()) gemini.sendAudio(chunk)
                }
            }
        }
        SkydiveRuntime.setState(AgentState.Listening, "Gemini Live")
        val prompt = initialPrompt?.trim().orEmpty()
        if (prompt.isNotEmpty()) {
            gemini.sendText(prompt)
            log.append(LogKind.User, "Instruction", prompt)
        } else {
            gemini.sendText("The Android session is ready. Wait for the user, then use tools to help.")
        }
        while (scope.isActive && !stopped.get()) {
            awaitIfPaused()
            delay(250)
        }
    }

    private suspend fun handleGeminiEvent(event: GeminiEvent) {
        when (event) {
            is GeminiEvent.Audio -> player?.write(event.pcm24k)
            is GeminiEvent.Transcript -> {
                val kind = if (event.fromUser) LogKind.User else LogKind.Model
                log.append(kind, if (event.fromUser) "You" else "Gemini", event.text)
            }
            is GeminiEvent.Tools -> {
                val results = event.calls.map { call ->
                    val result = executeReviewed(call)
                    call to result.output
                }
                gemini.sendToolResponses(results)
            }
            is GeminiEvent.TurnComplete -> SkydiveRuntime.setState(AgentState.Listening, "Listening")
            is GeminiEvent.Failure -> {
                log.append(LogKind.Error, "Gemini", event.message)
                SkydiveRuntime.setError(event.message)
            }
            GeminiEvent.Closed -> {
                if (!stopped.get()) stop("Gemini Live closed")
            }
        }
    }

    private suspend fun startGrokRealtime(): Boolean {
        return try {
            player = PcmPlayer(24_000).also { it.start() }
            grokVoice.connect(settings.grok, settings.grokVoiceModel) { event ->
                scope.launch { handleGrokVoice(event) }
            }
            recorder = PcmRecorder(16_000).also { rec ->
                rec.start(scope) { chunk ->
                    if (!paused.get() && !stopped.get()) grokVoice.appendAudio(chunk)
                }
            }
            log.append(LogKind.System, "Grok voice", "Realtime voice connected")
            true
        } catch (error: Exception) {
            log.append(
                LogKind.System,
                "Grok voice fallback",
                SecretRedactor.redact(error.message ?: "Realtime voice unavailable"),
            )
            recorder?.stop()
            player?.stop()
            grokVoice.close()
            false
        }
    }

    private suspend fun handleGrokVoice(event: GrokVoiceEvent) {
        when (event) {
            is GrokVoiceEvent.Audio -> player?.write(event.pcm)
            is GrokVoiceEvent.Transcript -> log.append(LogKind.Model, "Grok voice", event.text)
            is GrokVoiceEvent.UserTranscript -> submitText(event.text)
            is GrokVoiceEvent.Tool -> {
                val result = executeReviewed(event.call)
                grokVoice.sendToolOutput(event.call.id, result.output)
            }
            is GrokVoiceEvent.Failure -> log.append(LogKind.Error, "Grok voice", event.message)
            GrokVoiceEvent.Closed -> Unit
        }
    }

    private suspend fun executeReviewed(call: ToolCall): ToolResult = toolMutex.withLock {
        awaitIfPaused()
        if (stopped.get()) {
            return ToolResult(call.id, call.name, false, "Session stopped")
        }
        val executor = executor ?: return ToolResult(call.id, call.name, false, "Session is not ready")
        val action = executor.describe(call)
        val ui = SkydiveAccessibilityService.instance?.uiTreeSummary().orEmpty()
        val pkg = SkydiveAccessibilityService.instance?.currentPackage().orEmpty()
        val beforeReview = reviewAgent.reviewBefore(settings.reviewAgentEnabled, action, ui, pkg)
        publishReview(beforeReview.verdict, beforeReview.reason)
        if (beforeReview.verdict == ReviewVerdict.NeedsConfirmation) {
            val approved = awaitConfirmation(PendingConfirmation(action, beforeReview.reason))
            if (!approved) {
                publishReview(ReviewVerdict.NeedsConfirmation, "User denied the action.")
                return ToolResult(call.id, call.name, false, "User denied this action: ${beforeReview.reason}")
            }
            publishReview(ReviewVerdict.Approved, "User confirmed the action.")
        }

        SkydiveRuntime.setState(AgentState.Acting, "Acting: ${call.name}")
        log.append(LogKind.Action, call.name, action.summary)
        val before = capture?.latestFrame()
        val result = executor.execute(call)
        delay(450)
        val after = capture?.latestFrame()
        val afterReview = reviewAgent.reviewAfter(
            enabled = settings.reviewAgentEnabled,
            action = action,
            before = before,
            after = after,
            toolOk = result.ok,
        )
        publishReview(afterReview.verdict, afterReview.reason)
        val output = buildString {
            append(result.output)
            append("\nReview: ")
            append(afterReview.verdict.name)
            append(" — ")
            append(afterReview.reason)
            if (afterReview.guidance.isNotBlank()) {
                append("\nGuidance: ")
                append(afterReview.guidance)
            }
        }
        return ToolResult(call.id, call.name, result.ok && afterReview.verdict != ReviewVerdict.LoopDetected, output)
    }

    private fun publishReview(verdict: ReviewVerdict, reason: String) {
        SkydiveRuntime.setVerdict(verdict, reason)
        log.append(LogKind.Review, verdict.name, reason, verdict)
    }

    private suspend fun awaitConfirmation(pending: PendingConfirmation): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        confirmation = deferred
        SkydiveRuntime.setPendingConfirmation(pending)
        SkydiveRuntime.setState(AgentState.AwaitingConfirmation, "Needs confirmation")
        return try {
            deferred.await()
        } finally {
            confirmation = null
            SkydiveRuntime.setPendingConfirmation(null)
        }
    }

    private suspend fun awaitUserUtterance(realtimeReady: Boolean): String {
        SkydiveRuntime.setState(AgentState.Listening, "Waiting for you")
        if (SkydiveRuntime.ui.value.inputMode == InputMode.Voice && settings.voiceEnabled && !realtimeReady) {
            requestVoiceTurn()
        }
        return userMessages.receive()
    }

    private suspend fun awaitIfPaused() {
        while (paused.get() && !stopped.get()) {
            delay(150)
        }
    }

    private suspend fun waitForFirstFrame() {
        repeat(40) {
            if (capture?.latestFrame() != null) return
            delay(100)
        }
        error("Timed out waiting for the first screen frame")
    }

    private suspend fun requireFrame(): ScreenFrame {
        capture?.latestFrame()?.let { return it }
        waitForFirstFrame()
        return capture?.latestFrame() ?: error("No screen frame available")
    }

    private fun startFramePump(send: (ScreenFrame) -> Unit) {
        frameJob?.cancel()
        frameJob = scope.launch {
            val interval = (1000f / settings.captureFps.coerceIn(0.2f, 2f)).toLong().coerceAtLeast(500L)
            var lastSent = 0L
            while (isActive && !stopped.get()) {
                val frame = capture?.latestFrame()
                if (frame != null && frame.capturedAtMs != lastSent) {
                    send(frame)
                    lastSent = frame.capturedAtMs
                }
                delay(interval)
            }
        }
    }

    private fun speak(text: String) {
        if (settings.voiceEnabled) speech.speak(text)
    }

    private fun trimHistory(history: MutableList<JsonObject>) {
        val maxMessages = 18
        if (history.size <= maxMessages) return
        // Drop older screenshot turns, but never split an assistant tool call from its results.
        var index = 1
        while (history.size > maxMessages && index < history.size - 6) {
            val role = history[index]["role"]?.toString().orEmpty()
            if (role.contains("user")) {
                history.removeAt(index)
            } else {
                index++
            }
        }
    }
}
