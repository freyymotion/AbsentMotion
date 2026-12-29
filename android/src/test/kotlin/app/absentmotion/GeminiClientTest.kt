package app.absentmotion

import app.absentmotion.assistant.AssistantActions
import app.absentmotion.assistant.AssistantError
import app.absentmotion.assistant.AssistantFailed
import app.absentmotion.assistant.AssistantRefusal
import app.absentmotion.assistant.AssistantRefused
import app.absentmotion.assistant.GeminiClient
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GeminiClientTest {
    private fun scene(): Scene = Scene(
        XmlNode(
            "scene",
            linkedMapOf("width" to "1080", "height" to "1920", "fps" to "30", "totalTime" to "5000"),
            listOf(
                XmlNode(
                    "text",
                    linkedMapOf("id" to "7", "startTime" to "0", "endTime" to "3000", "size" to "48.000000", "fillType" to "color"),
                    listOf(XmlNode("content", text = "Ola")),
                ),
            ),
        ),
    )

    @Test fun extractsStructuredJsonAcrossPartsSkippingThoughts() {
        val response = """{
          "candidates": [{
            "content": {"role": "model", "parts": [
              {"text": "thinking out loud", "thought": true},
              {"text": "{\"actions\":[{\"type\":\"set_text\",\"layerId\":7,\"text\":\"OI\",\"color\":null,\"size\":null},"},
              {"text": "{\"type\":\"set_color\",\"layerId\":7,\"color\":\"#FFFFFF\",\"text\":null},{\"type\":\"set_text_size\",\"layerId\":7,\"size\":\"80\"}]}"}
            ]},
            "finishReason": "STOP"
          }],
          "usageMetadata": {"promptTokenCount": 10, "candidatesTokenCount": 5}
        }"""
        val scene = scene()
        val actions = AssistantActions.parse(GeminiClient.extract(response), scene, scene.totalTime, 0)
        assertEquals(3, actions.size)
    }

    @Test fun acceptsCodeFencedJson() {
        val scene = scene()
        val raw = "```json\n{\"actions\":[{\"type\":\"set_text\",\"layerId\":7,\"text\":\"OI\"}]}\n```"
        assertEquals(1, AssistantActions.parse(raw, scene, scene.totalTime, 0).size)
    }

    @Test fun httpErrorsAreSpecific() {
        fun kind(code: Int, body: String): AssistantError = GeminiClient.httpError(code, body).error
        assertEquals(
            AssistantError.ModelUnavailable,
            kind(404, """{"error":{"code":404,"message":"model not found","status":"NOT_FOUND"}}"""),
        )
        assertEquals(
            AssistantError.Server,
            kind(503, """{"error":{"code":503,"message":"overloaded","status":"UNAVAILABLE"}}"""),
        )
        assertEquals(
            AssistantError.InvalidRequest,
            kind(400, """{"error":{"code":400,"message":"bad schema","status":"INVALID_ARGUMENT"}}"""),
        )
        assertEquals(
            AssistantError.InvalidKey,
            kind(400, """{"error":{"code":400,"message":"API key not valid","status":"INVALID_ARGUMENT"}}"""),
        )
        assertEquals(
            AssistantError.Quota,
            kind(429, """{"error":{"code":429,"message":"quota","status":"RESOURCE_EXHAUSTED"}}"""),
        )
        assertEquals("404 NOT_FOUND", GeminiClient.httpError(404, """{"error":{"status":"NOT_FOUND"}}""").detail)
        assertEquals(
            "400 INVALID_ARGUMENT too many states for serving",
            GeminiClient.httpError(
                400,
                """{"error":{"code":400,"message":"too many states for serving","status":"INVALID_ARGUMENT"}}""",
            ).detail,
        )
        assertEquals(
            "400 INVALID_ARGUMENT API key not valid: [redacted]",
            GeminiClient.httpError(
                400,
                """{"error":{"code":400,"message":"API key not valid: AIzaSyFakeKeyForTestOnly123","status":"INVALID_ARGUMENT"}}""",
            ).detail,
        )
    }

    @Test fun blockedAndTruncatedAreNotParsedAsActions() {
        fun errorOf(response: String): AssistantError = try {
            GeminiClient.extract(response)
            fail("expected failure")
            AssistantError.BadResponse
        } catch (e: AssistantFailed) {
            e.error
        }
        assertEquals(AssistantError.Refused, errorOf("""{"promptFeedback":{"blockReason":"SAFETY"}}"""))
        assertEquals(
            AssistantError.BadResponse,
            errorOf("""{"candidates":[{"content":{"parts":[{"text":"{\"actions\":["}]},"finishReason":"MAX_TOKENS"}]}"""),
        )
    }

    @Test fun schemaHasNoMaxItemsAndPromptCarriesManual() {
        assertFalse(GeminiClient.schema().toString().contains("maxItems"))
        assertTrue(GeminiClient.systemPrompt().contains("MANUAL DO EDITOR"))
        assertTrue(GeminiClient.systemPrompt().contains("add_effect"))
        assertTrue(GeminiClient.systemPrompt().contains("\"name\":\"FREY\",\"motionId\":\"lightglow\""))
    }

    @Test fun refusalFeedbackNamesTheProblem() {
        val feedback = GeminiClient.refusalFeedback(
            """{"actions":[{"type":"add_effect","motionId":"lightglow"}]}""",
            AssistantRefused(AssistantRefusal.BadValue, "add_effect:startMs"),
        )
        assertTrue(feedback.contains("add_effect:startMs"))
        assertTrue(feedback.contains("efeito não tem startMs"))
    }
}
