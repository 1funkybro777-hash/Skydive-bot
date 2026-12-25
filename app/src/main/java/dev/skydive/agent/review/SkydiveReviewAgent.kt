package dev.skydive.agent.review

import dev.skydive.agent.model.AgentAction
import dev.skydive.agent.model.ReviewDecision
import dev.skydive.agent.model.ReviewVerdict
import dev.skydive.agent.model.ScreenFrame

/**
 * In-app critic that reviews every agent step.
 *
 * Pre-action: flag risky or destructive work and require overlay confirmation.
 * Post-action: verify the screen actually changed, and detect stuck loops.
 */
class SkydiveReviewAgent(
    private val loopDetector: LoopDetector = LoopDetector(),
) {
    fun reviewBefore(
        enabled: Boolean,
        action: AgentAction,
        uiSummary: String,
        foregroundPackage: String,
    ): ReviewDecision {
        if (!enabled) {
            return ReviewDecision(ReviewVerdict.Approved, "Review agent is disabled.")
        }
        return SafetyClassifier.review(action, uiSummary, foregroundPackage)
    }

    fun reviewAfter(
        enabled: Boolean,
        action: AgentAction,
        before: ScreenFrame?,
        after: ScreenFrame?,
        toolOk: Boolean,
    ): ReviewDecision {
        if (!enabled) {
            return ReviewDecision(ReviewVerdict.Approved, "Review agent is disabled.")
        }
        if (!toolOk) {
            return ReviewDecision(
                verdict = ReviewVerdict.Retry,
                reason = "The tool reported failure.",
                guidance = "Retry with updated coordinates from get_ui_tree, or choose another action.",
            )
        }
        if (action.name in NO_SCREEN_CHANGE_EXPECTED) {
            return ReviewDecision(ReviewVerdict.Approved, "Action does not need a screen change.")
        }
        if (before == null || after == null) {
            return ReviewDecision(
                verdict = ReviewVerdict.Retry,
                reason = "A screen frame was missing after the action.",
                guidance = "Capture a fresh frame and reassess the UI before continuing.",
            )
        }

        val loop = loopDetector.record(
            ActionTrace(
                signature = signature(action),
                fingerprintBefore = before.fingerprint,
                fingerprintAfter = after.fingerprint,
            ),
        )
        if (loop.verdict == ReviewVerdict.LoopDetected) {
            return loop
        }

        val unchanged = before.fingerprint == after.fingerprint
        if (unchanged && action.name in SCREEN_CHANGE_EXPECTED) {
            return ReviewDecision(
                verdict = ReviewVerdict.Retry,
                reason = "The screen did not change after ${action.name}.",
                guidance = "The intended step may have missed. Call get_ui_tree, adjust coordinates, and try once more.",
            )
        }
        return ReviewDecision(ReviewVerdict.Approved, "Post-action screen check passed.")
    }

    fun reset() {
        loopDetector.reset()
    }

    private fun signature(action: AgentAction): String =
        action.name + ":" + action.argumentsJson.trim()

    companion object {
        private val NO_SCREEN_CHANGE_EXPECTED = setOf(
            "get_ui_tree",
            "circle_highlight",
            "wait",
            "done",
        )
        private val SCREEN_CHANGE_EXPECTED = setOf(
            "tap",
            "long_press",
            "swipe",
            "scroll",
            "type_text",
            "global_action",
            "open_app",
        )
    }
}
