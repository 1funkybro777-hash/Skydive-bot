package dev.skydive.agent.data

import dev.skydive.agent.model.LogKind
import dev.skydive.agent.model.ReviewVerdict
import dev.skydive.agent.model.SessionLogEntry
import dev.skydive.agent.util.SecretRedactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

class SessionLogStore(
    private val maxEntries: Int = 250,
) {
    private val nextId = AtomicLong(1)
    private val _entries = MutableStateFlow<List<SessionLogEntry>>(emptyList())
    val entries: StateFlow<List<SessionLogEntry>> = _entries.asStateFlow()

    @Synchronized
    fun append(
        kind: LogKind,
        title: String,
        detail: String,
        verdict: ReviewVerdict? = null,
    ) {
        val entry = SessionLogEntry(
            id = nextId.getAndIncrement(),
            atMs = System.currentTimeMillis(),
            kind = kind,
            title = SecretRedactor.redact(title),
            detail = SecretRedactor.redact(detail),
            verdict = verdict,
        )
        val next = (_entries.value + entry).takeLast(maxEntries)
        _entries.value = next
    }

    @Synchronized
    fun clear() {
        _entries.value = emptyList()
    }
}
