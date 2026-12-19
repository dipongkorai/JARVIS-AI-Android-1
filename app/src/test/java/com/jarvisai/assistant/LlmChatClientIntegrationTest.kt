package com.jarvisai.assistant

import com.google.gson.GsonBuilder
import com.jarvisai.assistant.domain.provider.ProviderFailureKind
import com.jarvisai.assistant.network.ChatMessageDto
import com.jarvisai.assistant.network.LlmChatClient
import com.jarvisai.assistant.network.StreamChunk
import com.jarvisai.assistant.providers.AiProviderType
import com.jarvisai.assistant.providers.ProviderRuntimeConfig
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LlmChatClientIntegrationTest {

    private lateinit var server: MockWebServer
    private lateinit var client: LlmChatClient

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        client = LlmChatClient(OkHttpClient(), GsonBuilder().create())
    }

    @After
    fun teardown() {
        server.shutdown()
    }

    @Test
    fun streamsSseTokensAndCompletes() = runTest {
        val sseBody = """
            data: {"choices":[{"delta":{"content":"Hello "}}]}

            data: {"choices":[{"delta":{"content":"Sir."}}]}

            data: [DONE]

        """.trimIndent()

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(sseBody)
        )

        val config = ProviderRuntimeConfig(
            provider = AiProviderType.OPENROUTER,
            model = "openai/gpt-4o-mini",
            customEndpoint = server.url("/v1").toString(),
            hasApiKey = true
        )

        val chunks = client.streamChat(
            config = config,
            apiKey = "test-key",
            messages = listOf(ChatMessageDto("user", "Hi"))
        ).toList()

        val recorded = server.takeRequest()
        assertEquals("Bearer test-key", recorded.getHeader("Authorization"))
        assertEquals("JARVIS AI Android", recorded.getHeader("X-Title"))

        val tokens = chunks.filterIsInstance<StreamChunk.Token>().joinToString("") { it.text }
        assertEquals("Hello Sir.", tokens)
        assertTrue(chunks.last() is StreamChunk.Completed)
    }

    @Test
    fun retriesOnTransient500AndSucceeds() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("Internal failure"))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"choices":[{"message":{"content":"Recovered reply"}}]}""")
        )

        val config = ProviderRuntimeConfig(
            provider = AiProviderType.GROQ,
            model = "llama-3.3-70b-versatile",
            customEndpoint = server.url("/v1").toString(),
            hasApiKey = true
        )

        val result = client.completeWithRetry(config, "groq-key", listOf(ChatMessageDto("user", "Ping")))
        assertTrue(result.isSuccess)
        assertEquals("Recovered reply", result.getOrNull())
    }

    @Test
    fun fetchesAvailableModelsList() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"data":[{"id":"deepseek-chat"},{"id":"deepseek-reasoner"}]}""")
        )

        val config = ProviderRuntimeConfig(
            provider = AiProviderType.DEEPSEEK,
            model = "deepseek-chat",
            customEndpoint = server.url("/v1").toString(),
            hasApiKey = true
        )

        val models = client.fetchAvailableModels(config, "ds-key")
        assertEquals(listOf("deepseek-chat", "deepseek-reasoner"), models.getOrNull())
    }

    @Test
    fun streamAuthFailureCarriesTypedClassification() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error":{"message":"bad key"}}""")
        )
        val config = ProviderRuntimeConfig(
            provider = AiProviderType.OPENAI,
            model = "gpt-4o-mini",
            customEndpoint = server.url("/v1").toString(),
            hasApiKey = true
        )
        val chunks = client.streamChat(
            config = config,
            apiKey = "test-key",
            messages = listOf(ChatMessageDto("user", "Hi"))
        ).toList()
        val failure = chunks.filterIsInstance<StreamChunk.Failure>().single()
        assertEquals(ProviderFailureKind.AUTHENTICATION, failure.kind)
        assertTrue(failure.message.contains("401"))
    }
}
