package com.studylock.app.verification

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiProtocolTest {

    private fun reply(text: String, thought: Boolean = false) = JSONObject().put(
        "candidates", listOf(
            mapOf(
                "content" to mapOf("parts" to listOf(mapOf("text" to text, "thought" to thought)), "role" to "model"),
                "finishReason" to "STOP",
            )
        )
    ).toString()

    private fun approved(text: String) =
        (GeminiProtocol.parseSuccess(reply(text)) as VisionResult.Answered).approved

    @Test fun onlyExactEvetUnlocks() {
        assertTrue(approved("EVET"))
        assertTrue(approved("  EVET\n"))
        assertFalse(approved("HAYIR"))
        assertFalse(approved("evet"))
        assertFalse(approved("EVET."))
        assertFalse(approved("EVET, ama emin değilim"))
        assertFalse(approved("Yes"))
    }

    @Test fun thoughtPartsAreIgnored() {
        val body = JSONObject().put(
            "candidates", listOf(
                mapOf(
                    "content" to mapOf(
                        "parts" to listOf(
                            mapOf("text" to "EVET", "thought" to true),
                            mapOf("text" to "HAYIR"),
                        )
                    )
                )
            )
        ).toString()
        assertFalse((GeminiProtocol.parseSuccess(body) as VisionResult.Answered).approved)
    }

    @Test fun emptyBlockedOrGarbageResponsesFail() {
        assertTrue(GeminiProtocol.parseSuccess("""{"candidates":[]}""") is VisionResult.Failed)
        assertTrue(GeminiProtocol.parseSuccess("""{"promptFeedback":{"blockReason":"SAFETY"}}""") is VisionResult.Failed)
        assertTrue(GeminiProtocol.parseSuccess("""{"candidates":[{"content":{"parts":[]},"finishReason":"MAX_TOKENS"}]}""") is VisionResult.Failed)
        assertTrue(GeminiProtocol.parseSuccess("<html>not json") is VisionResult.Failed)
    }

    @Test fun errorReasonsAreSpecific() {
        assertTrue(GeminiProtocol.errorReason(429, null).contains("limit"))
        assertTrue(GeminiProtocol.errorReason(400, """{"error":{"message":"API key not valid."}}""").contains("anahtar"))
        assertTrue(GeminiProtocol.errorReason(403, null).contains("anahtar"))
        assertTrue(GeminiProtocol.errorReason(503, null).contains("yoğun"))
    }

    @Test fun requestContainsSpecQuestionAndTask() {
        val req = JSONObject(GeminiProtocol.buildRequest("QUJD", "Matematik s.42", ImageSource.CAMERA))
        val parts = req.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals("image/jpeg", parts.getJSONObject(0).getJSONObject("inline_data").getString("mime_type"))
        assertEquals(
            "Bu fotoğraf, şu görevin gerçekten yapıldığını kanıtlıyor mu: Matematik s.42? Sadece EVET ya da HAYIR yaz.",
            parts.getJSONObject(1).getString("text"),
        )
        assertTrue(req.getJSONObject("systemInstruction").toString().contains("HAYIR"))
    }

    @Test fun galleryRulesAllowOnlineScreenshotsCameraRulesDont() {
        val gallery = GeminiProtocol.systemInstruction(ImageSource.GALLERY)
        val camera = GeminiProtocol.systemInstruction(ImageSource.CAMERA)
        assertTrue(gallery.contains("ekran görüntüsü"))
        assertTrue(gallery.contains("galerisinden"))
        assertFalse(camera.contains("galerisinden"))
        assertTrue(camera.endsWith("Başka hiçbir şey yazma."))
        assertTrue(gallery.endsWith("Başka hiçbir şey yazma."))
    }
}
