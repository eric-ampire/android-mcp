package com.ericampire.demo.agent.llm

import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClaudeClientParseTest {
    @Test
    fun `GIVEN a response with text and a tool call WHEN parsed THEN both are extracted`() {
        val body =
            """
            {
              "stop_reason": "tool_use",
              "content": [
                {"type": "text", "text": "Let me check your garage."},
                {"type": "tool_use", "id": "toolu_1", "name": "garage__getVehicleStatus", "input": {"vehicleId": "jet-ski"}}
              ]
            }
            """.trimIndent()

        val turn = ClaudeClient.parseTurn(body)

        assertEquals("Let me check your garage.", turn.text)
        assertEquals("tool_use", turn.stopReason)
        assertEquals(1, turn.toolUses.size)
        assertEquals("garage__getVehicleStatus", turn.toolUses.first().name)
        assertEquals("jet-ski", turn.toolUses.first().input.getValue("vehicleId").jsonPrimitive.content)
        assertEquals(2, turn.rawContent.size)
    }

    @Test
    fun `GIVEN a final answer WHEN parsed THEN there is no tool call`() {
        val body = """{"stop_reason": "end_turn", "content": [{"type": "text", "text": "Done."}]}"""

        val turn = ClaudeClient.parseTurn(body)

        assertEquals("Done.", turn.text)
        assertTrue(turn.toolUses.isEmpty())
    }

    @Test
    fun `GIVEN a tool call without text WHEN parsed THEN text is null`() {
        val body =
            """{"stop_reason": "tool_use", "content": [{"type": "tool_use", "id": "t", "name": "garage__listVehicles", "input": {}}]}"""

        val turn = ClaudeClient.parseTurn(body)

        assertNull(turn.text)
        assertTrue(turn.toolUses.first().input.isEmpty())
    }
}
