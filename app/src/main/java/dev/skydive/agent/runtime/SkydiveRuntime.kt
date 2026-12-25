package dev.skydive.agent.runtime

import android.content.Context
import dev.skydive.agent.data.SecureSettingsStore
import dev.skydive.agent.data.SessionLogStore
import dev.skydive.agent.model.AgentState
import dev.skydive.agent.model.InputMode
import dev.skydive.agent.model.OverlayAnnotation
import dev.skydive.agent.model.PendingConfirmation
import dev.skydive.agent.model.ReviewVerdict
import dev.skydive.agent.model.SessionUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object SkydiveRuntime {
    lateinit var settingsStore: SecureSettingsStore
        private set
    val sessionLog = SessionLogStore()

    private val _ui = MutableStateFlow(SessionUiState())
    val ui: StateFlow<SessionUiState> = _ui.asStateFlow()

    @Volatile
    var appContext: Context? = null
        private set

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        settingsStore = SecureSettingsStore(context.applicationContext)
    }

    fun setState(state: AgentState, status: String) {
        _ui.update { it.copy(agentState = state, statusLine = status, lastError = null) }
    }

    fun setError(message: String) {
        _ui.update { it.copy(lastError = message, statusLine = message) }
    }

    fun setSessionActive(active: Boolean) {
        _ui.update {
            it.copy(
                sessionActive = active,
                agentState = if (active) it.agentState else AgentState.Idle,
                statusLine = if (active) it.statusLine else "Idle",
                pendingConfirmation = if (active) it.pendingConfirmation else null,
                annotation = if (active) it.annotation else null,
            )
        }
    }

    fun setInputMode(mode: InputMode) {
        _ui.update { it.copy(inputMode = mode) }
    }

    fun setVerdict(verdict: ReviewVerdict, reason: String) {
        _ui.update { it.copy(lastVerdict = verdict, lastVerdictReason = reason) }
    }

    fun setPendingConfirmation(pending: PendingConfirmation?) {
        _ui.update {
            it.copy(
                pendingConfirmation = pending,
                agentState = if (pending != null) AgentState.AwaitingConfirmation else it.agentState,
            )
        }
    }

    fun setAnnotation(annotation: OverlayAnnotation?) {
        _ui.update { it.copy(annotation = annotation) }
    }
}
