package dev.skydive.agent

import dev.skydive.agent.model.AgentAction
import dev.skydive.agent.model.ReviewVerdict
import dev.skydive.agent.review.SafetyClassifier
import org.junit.Assert.assertEquals
import org.junit.Test

class SafetyClassifierTest {
    @Test
    fun flagsPaymentTap() {
        val decision = SafetyClassifier.review(
            action = AgentAction("tap", """{"x":500,"y":800}""", "tap Pay now"),
            uiSummary = "button text=\"Pay now\"",
            foregroundPackage = "com.shop.app",
        )
        assertEquals(ReviewVerdict.NeedsConfirmation, decision.verdict)
    }

    @Test
    fun flagsAccountDeletion() {
        val decision = SafetyClassifier.review(
            action = AgentAction("tap", """{"x":100,"y":100}""", "tap"),
            uiSummary = "text=\"Delete account\"",
            foregroundPackage = "com.example.app",
        )
        assertEquals(ReviewVerdict.NeedsConfirmation, decision.verdict)
    }

    @Test
    fun approvesOrdinaryHighlight() {
        val decision = SafetyClassifier.review(
            action = AgentAction("circle_highlight", """{"x":10,"y":10}""", "highlight"),
            uiSummary = "text=\"Pay now\"",
            foregroundPackage = "com.shop.app",
        )
        assertEquals(ReviewVerdict.Approved, decision.verdict)
    }

    @Test
    fun flagsSensitivePackageTap() {
        val decision = SafetyClassifier.review(
            action = AgentAction("tap", """{"x":10,"y":10}""", "tap"),
            uiSummary = "button text=\"Continue\"",
            foregroundPackage = "com.google.android.apps.walletnfcrel",
        )
        assertEquals(ReviewVerdict.NeedsConfirmation, decision.verdict)
    }
}
