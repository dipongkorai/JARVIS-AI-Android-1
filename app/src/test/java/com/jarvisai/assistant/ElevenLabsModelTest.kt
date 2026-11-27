package com.jarvisai.assistant

import com.jarvisai.assistant.database.VoiceProfileEntity
import com.jarvisai.assistant.network.ElevenLabsVoiceSettings
import com.jarvisai.assistant.network.ElevenLabsTtsRequest
import com.jarvisai.assistant.network.ElevenLabsVoicesResponse
import com.google.gson.GsonBuilder
import org.junit.Assert.assertEquals
import org.junit.Test

class ElevenLabsModelTest {

    private val gson = GsonBuilder().create()

    @Test
    fun serializesElevenLabsMultilingualV2RequestCorrectly() {
        val profile = VoiceProfileEntity(
            voiceId = "onwK4e9ZLuTAKqWW03F9",
            name = "Daniel",
            description = "Butler",
            stability = 0.6f,
            similarityBoost = 0.8f,
            style = 0.2f
        )
        val req = ElevenLabsTtsRequest(
            text = "Systems operational.",
            voiceSettings = ElevenLabsVoiceSettings(
                stability = profile.stability,
                similarityBoost = profile.similarityBoost,
                style = profile.style
            )
        )
        val json = gson.toJson(req)
        assertEquals(true, "\"model_id\":\"eleven_multilingual_v2\"" in json)
        assertEquals(true, "\"similarity_boost\":0.8" in json)
    }

    @Test
    fun parsesRemoteVoicesListResponse() {
        val raw = """
            {
              "voices": [
                {"voice_id": "v123", "name": "Jarvis Prime", "category": "premade"}
              ]
            }
        """.trimIndent()
        val parsed = gson.fromJson(raw, ElevenLabsVoicesResponse::class.java)
        assertEquals(1, parsed.voices?.size)
        assertEquals("v123", parsed.voices?.first()?.voiceId)
        assertEquals("Jarvis Prime", parsed.voices?.first()?.name)
    }
}
