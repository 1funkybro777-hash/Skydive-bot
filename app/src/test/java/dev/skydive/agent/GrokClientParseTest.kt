package dev.skydive.agent

import dev.skydive.agent.ai.grok.GrokClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GrokClientParseTest {
    @Test
    fun parsesToolCallsAndText() {
        val body = """
            {
              "choices": [
                {
                  "message": {
                    "role": "assistant",
                    "content": "Opening settings.",
                    "tool_calls": [
                      {
                        "id": "call_1",
                        "type": "function",
                        "function": {
                          "name": "tap",
                          "arguments": "{\"x\":500,\"y\":250}"
                        }
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val turn = GrokClient().parseTurn(body)
        assertEquals("Opening settings.", turn.text)
        assertEquals(1, turn.toolCalls.size)
        assertEquals("tap", turn.toolCalls[0].name)
        assertTrue(turn.toolCalls[0].argumentsJson.contains("500"))
    }
}
