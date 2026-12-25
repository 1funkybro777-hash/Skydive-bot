package dev.skydive.agent

import dev.skydive.agent.util.SecretRedactor
import dev.skydive.agent.util.UrlNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class UrlAndRedactorTest {
    @Test
    fun normalizesHttpsBaseAndWebsocket() {
        val base = UrlNormalizer.normalizeHttpBase("https://api.x.ai/v1/", "https://fallback.example")
        assertEquals("https://api.x.ai/v1", base)
        assertEquals("wss://api.x.ai/v1", UrlNormalizer.toWebSocketBase(base))
        assertEquals("https://api.x.ai/v1/models", UrlNormalizer.join(base, "models"))
    }

    @Test
    fun redactsKeysFromLogs() {
        val redacted = SecretRedactor.redact("Authorization Bearer xai-secret-token-value and ?key=AIzaSyDummyKeyValue")
        assertFalse(redacted.contains("xai-secret-token-value"))
        assertFalse(redacted.contains("AIzaSyDummyKeyValue"))
    }
}
