package com.jarvisai.assistant.voice

import android.content.Context
import com.jarvisai.assistant.network.EndpointSecurity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder

/**
 * Optional cloud synthesis fallback. The default endpoint is a public Google Translate TTS
 * endpoint (unofficial, no API key). Users can supply their own endpoint template in Settings:
 * use {lang} and {text} placeholders, e.g. https://tts.example.com/speak?lang={lang}&q={text}
 *
 * Nothing here is used unless Voice Engine = Online TTS or the primary engine fails.
 */
class OnlineTtsClient(
    private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    suspend fun synthesizeToFile(
        text: String,
        languageCode: String,
        endpointTemplate: String = VoiceRouting.DEFAULT_ONLINE_ENDPOINT
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = text.trim().take(900)
            require(clean.isNotEmpty()) { "Text cannot be empty" }

            val url = buildValidatedEndpointUrl(clean, languageCode, endpointTemplate)

            val request = Request.Builder()
                .url(url)
                .header("Accept", "audio/mpeg, audio/*")
                .header("User-Agent", "JARVIS-AI/2.0 (Android)")
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Online TTS HTTP ${response.code}")
                }
                val contentType = response.header("Content-Type").orEmpty()
                val bytes = response.body?.bytes()
                    ?: throw IllegalStateException("Online TTS returned an empty audio stream.")
                require(bytes.size > 128) { "Online TTS returned no usable audio data." }
                require(
                    contentType.startsWith("audio", ignoreCase = true) ||
                        contentType.contains("octet-stream", ignoreCase = true) ||
                        contentType.isBlank()
                ) { "Online TTS returned non-audio content ($contentType)." }

                val outFile = File(context.cacheDir, "jarvis_online_tts_${System.currentTimeMillis()}.mp3")
                outFile.writeBytes(bytes)
                outFile
            }
        }
    }
    companion object {
        /**
         * S12.4: expands the configured template and applies the same endpoint
         * policy as chat providers before any network request is made. Valid
         * HTTPS and loopback endpoints are allowed; remote cleartext is rejected.
         * Error text never echoes the expanded URL, template or spoken text.
         */
        fun buildValidatedEndpointUrl(
            cleanText: String,
            languageCode: String,
            endpointTemplate: String
        ): String {
            val expanded = endpointTemplate
                .replace("{lang}", VoiceRouting.shortLanguageCode(languageCode))
                .replace("{text}", URLEncoder.encode(cleanText, "UTF-8"))
            val endpointError = EndpointSecurity.validateEndpoint(expanded)
            require(endpointError == null) { endpointError ?: "Online TTS endpoint is not allowed." }
            return expanded
        }
    }
}
