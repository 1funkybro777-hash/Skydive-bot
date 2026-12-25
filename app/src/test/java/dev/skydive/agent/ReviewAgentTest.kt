package dev.skydive.agent

import dev.skydive.agent.model.AgentAction
import dev.skydive.agent.model.ReviewVerdict
import dev.skydive.agent.model.ScreenFrame
import dev.skydive.agent.review.SkydiveReviewAgent
import org.junit.Assert.assertEquals
import org.junit.Test

class ReviewAgentTest {
    @Test
    fun postActionRetryWhenScreenUnchanged() {
        val agent = SkydiveReviewAgent()
        val action = AgentAction("tap", """{"x":1,"y":1}""", "tap")
        val before = frame(11)
        val after = frame(11)
        val decision = agent.reviewAfter(true, action, before, after, toolOk = true)
        assertEquals(ReviewVerdict.Retry, decision.verdict)
    }

    @Test
    fun detectsRepeatLoop() {
        val agent = SkydiveReviewAgent()
        val action = AgentAction("tap", """{"x":1,"y":1}""", "tap")
        val frame = frame(7)
        agent.reviewAfter(true, action, frame, frame, toolOk = true)
        agent.reviewAfter(true, action, frame, frame, toolOk = true)
        val third = agent.reviewAfter(true, action, frame, frame, toolOk = true)
        assertEquals(ReviewVerdict.LoopDetected, third.verdict)
    }

    @Test
    fun disabledReviewAlwaysApproves() {
        val agent = SkydiveReviewAgent()
        val action = AgentAction("tap", """{"x":1,"y":1}""", "Pay now")
        val decision = agent.reviewBefore(false, action, "Pay now", "wallet")
        assertEquals(ReviewVerdict.Approved, decision.verdict)
    }

    private fun frame(fingerprint: Long) = ScreenFrame(
        jpeg = byteArrayOf(1, 2, 3),
        width = 10,
        height = 10,
        screenWidth = 100,
        screenHeight = 100,
        capturedAtMs = fingerprint,
        fingerprint = fingerprint,
    )
}
