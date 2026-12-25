package dev.skydive.agent.review

import dev.skydive.agent.model.ReviewDecision
import dev.skydive.agent.model.ReviewVerdict

data class ActionTrace(
    val signature: String,
    val fingerprintBefore: Long,
    val fingerprintAfter: Long,
)

/**
 * Detects stuck agent loops: the same action repeated while the screen
 * fingerprint stays effectively unchanged.
 */
class LoopDetector(
    private val repeatThreshold: Int = 3,
    private val historyLimit: Int = 12,
) {
    private val history = ArrayDeque<ActionTrace>()

    fun record(trace: ActionTrace): ReviewDecision {
        history.addLast(trace)
        while (history.size > historyLimit) {
            history.removeFirst()
        }
        val recent = history.takeLast(repeatThreshold)
        if (recent.size < repeatThreshold) {
            return ReviewDecision(ReviewVerdict.Approved, "Not enough history for a loop.")
        }
        val sameAction = recent.all { it.signature == recent.first().signature }
        val unchanged = recent.all { it.fingerprintBefore == it.fingerprintAfter }
        return if (sameAction && unchanged) {
            ReviewDecision(
                verdict = ReviewVerdict.LoopDetected,
                reason = "The same action repeated $repeatThreshold times without changing the screen.",
                guidance = "Stop repeating ${recent.first().signature}. Inspect the UI tree, try a different target, or ask the user.",
            )
        } else {
            ReviewDecision(ReviewVerdict.Approved, "No repeat loop detected.")
        }
    }

    fun reset() {
        history.clear()
    }
}
