package dev.skydive.agent.review

import dev.skydive.agent.model.AgentAction
import dev.skydive.agent.model.ReviewDecision
import dev.skydive.agent.model.ReviewVerdict

/**
 * Deterministic pre-action safety review. Risky actions require explicit user
 * confirmation on the overlay before the agent is allowed to execute them.
 */
object SafetyClassifier {
    private val paymentWords = listOf(
        "pay", "payment", "purchase", "buy now", "checkout", "place order",
        "confirm order", "subscribe", "billing", "credit card", "debit card",
        "google pay", "apple pay", "wallet", "upi", "transfer money", "send money",
    )
    private val destructiveWords = listOf(
        "delete account", "delete my account", "permanently delete", "erase all",
        "factory reset", "uninstall", "remove account", "close account",
        "wipe", "format device",
    )
    private val messageWords = listOf(
        "send message", "send sms", "send email", "reply all", "post tweet",
        "publish", "share publicly",
    )
    private val settingsWords = listOf(
        "developer options", "unknown sources", "install unknown",
        "disable security", "turn off find my", "accessibility shortcut",
        "device admin", "vpn permission",
    )
    private val sensitivePackages = listOf(
        "wallet", "paypal", "venmo", "cashapp", "bank", "chase", "wellsfargo",
        "settings", "packageinstaller", "permissioncontroller",
    )

    fun review(action: AgentAction, uiSummary: String, foregroundPackage: String): ReviewDecision {
        if (action.name in SAFE_TOOLS) {
            return ReviewDecision(ReviewVerdict.Approved, "Observation or guidance action.")
        }

        val haystack = buildString {
            append(action.name).append(' ')
            append(action.argumentsJson).append(' ')
            append(action.summary).append(' ')
            append(uiSummary).append(' ')
            append(foregroundPackage)
        }.lowercase()

        match(haystack, paymentWords)?.let {
            return needs("Payment or purchase language detected ($it).")
        }
        match(haystack, destructiveWords)?.let {
            return needs("Destructive account or device action detected ($it).")
        }
        match(haystack, messageWords)?.let {
            return needs("Outbound message or publish action detected ($it).")
        }
        match(haystack, settingsWords)?.let {
            return needs("Sensitive system setting change detected ($it).")
        }

        val pkg = foregroundPackage.lowercase()
        if (action.name in setOf("tap", "long_press", "type_text") &&
            sensitivePackages.any { pkg.contains(it) }
        ) {
            return needs("Action targets a sensitive app ($foregroundPackage).")
        }

        if (action.name == "type_text" && looksLikeSecret(action.argumentsJson)) {
            return needs("Typed text looks like a password, code, or payment secret.")
        }

        return ReviewDecision(ReviewVerdict.Approved, "No risky pattern matched.")
    }

    private fun needs(reason: String) = ReviewDecision(
        verdict = ReviewVerdict.NeedsConfirmation,
        reason = reason,
        guidance = "Wait for the user to confirm or deny this action on the overlay.",
    )

    private fun match(haystack: String, words: List<String>): String? =
        words.firstOrNull { haystack.contains(it) }

    private fun looksLikeSecret(argumentsJson: String): Boolean {
        val lower = argumentsJson.lowercase()
        return lower.contains("password") ||
            lower.contains("otp") ||
            lower.contains("cvv") ||
            lower.contains("pin")
    }

    private val SAFE_TOOLS = setOf(
        "get_ui_tree",
        "circle_highlight",
        "wait",
        "done",
        "scroll",
        "global_action",
    )
}
