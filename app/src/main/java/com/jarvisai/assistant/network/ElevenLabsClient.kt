package com.jarvisai.assistant.network

import android.content.Context
import com.google.gson.Gson
import com.jarvisai.assistant.database.VoiceProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

class ElevenLabsClient(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val gson: Gson
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    /**
     * Synthesizes speech via ElevenLabs REST API using `eleven_multilingual_v2`
     * and writes the MP3 audio payload to a temporary cache file for MediaPlayer playback.
     */
    suspend fun synthesizeToFile(
        apiKey: String,
        profile: VoiceProfileEntity,
        text: String
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val sanitized = text.trim().take(2500)
            require(sanitized.isNotEmpty()) { "Text cannot be empty" }

            val payload = gson.toJson(
                ElevenLabsTtsRequest(
                    text = sanitized,
                    modelId = "eleven_multilingual_v2",
                    voiceSettings = ElevenLabsVoiceSettings(
                        stability = profile.stability,
                        similarityBoost = profile.similarityBoost,
                        style = profile.style
                    )
                )
            )

            val request = Request.Builder()
                .url("$BASE_URL/text-to-speech/${profile.voiceId}?output_format=mp3_44100_128")
                .header("xi-api-key", apiKey)
                .header("Accept", "audio/mpeg")
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val err = response.body?.string().orEmpty().take(240)
                    throw IllegalStateException("ElevenLabs HTTP ${response.code}: $err")
                }
                val bytes = response.body?.bytes()
                    ?: throw IllegalStateException("ElevenLabs returned an empty audio stream.")
                val outFile = File(context.cacheDir, "jarvis_tts_${System.currentTimeMillis()}.mp3")
                outFile.writeBytes(bytes)
                outFile
            }
        }
    }

    suspend fun fetchAccountVoices(apiKey: String): Result<List<ElevenLabsRemoteVoice>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url("$BASE_URL/voices")
                    .header("xi-api-key", apiKey)
                    .get()
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw IllegalStateException("ElevenLabs HTTP ${response.code}: ${body.take(240)}")
                    }
                    gson.fromJson(body, ElevenLabsVoicesResponse::class.java).voices.orEmpty()
                }
            }
        }

    companion object {
        private const val BASE_URL = "https://api.elevenlabs.io/v1"
    }
}
