package com.jarvisai.assistant

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.gson.GsonBuilder
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.repository.ChatRepository
import com.jarvisai.assistant.database.JarvisDatabase
import com.jarvisai.assistant.database.MemoryFactEntity
import com.jarvisai.assistant.domain.provider.ProviderFailureKind
import com.jarvisai.assistant.domain.provider.ProviderHealthMonitor
import com.jarvisai.assistant.network.ChatMessageDto
import com.jarvisai.assistant.network.LlmChatClient
import com.jarvisai.assistant.network.NetworkAvailability
import com.jarvisai.assistant.network.StreamChunk
import com.jarvisai.assistant.providers.AiProviderType
import com.jarvisai.assistant.providers.ProviderRuntimeConfig
import com.jarvisai.assistant.security.PersonalizationStore
import com.jarvisai.assistant.security.SecretStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * S12.5 end-to-end integration: the real ChatRepository path
 * (routing policy -> provider availability -> LlmChatClient streaming) with
 * a real in-memory Room database and settings store.
 *
 * Memory eligibility is asserted through the real system prompt sent to the
 * provider: only user-approved, enabled, non-expired facts may appear.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class S12EndToEndIntegrationTest {

    private lateinit var context: Context
    private lateinit var db: JarvisDatabase
    private lateinit var settingsStore: AppSettingsStore
    private lateinit var secretStore: SecretStore
    private lateinit var net: NetworkAvailability
    private lateinit var server: MockWebServer
    private var internetAvailable = true
    private lateinit var mockClient: LlmChatClient

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, JarvisDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsStore = AppSettingsStore(context)
        secretStore = mockk(relaxed = true)
        every { secretStore.readSecret(SecretStore.providerSlot("openai")) } returns "sk-test"
        every { secretStore.readSecret(SecretStore.providerSlot("groq")) } returns "sk-test"
        net = mockk()
        mockClient = mockk()
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        runCatching { db.close() }
        runCatching { server.shutdown() }
    }

    private fun stubInternet(available: Boolean) {
        internetAvailable = available
        every { net.hasValidatedInternet() } returns available
    }

    private fun newRepo(client: LlmChatClient): ChatRepository {
        return ChatRepository(
            db.conversationDao(),
            db.memoryDao(),
            settingsStore,
            secretStore,
            PersonalizationStore(secretStore),
            client,
            net,
            ProviderHealthMonitor()
        )
    }

    private suspend fun configureCloud(vararg providers: AiProviderType) {
        for (p in providers) {
            settingsStore.setProviderModel(p, p.defaultModel)
        }
        settingsStore.setActiveProvider(providers.first())
    }

    private suspend fun insertIneligibleAndEligibleMemoryFacts() {
        val dao = db.memoryDao()
        dao.upsert(MemoryFactEntity(factKey = "Editor", factValue = "vim"))
        dao.upsert(MemoryFactEntity(factKey = "Editor", factValue = "emacs", approved = false))
        dao.upsert(MemoryFactEntity(factKey = "Editor", factValue = "nano", enabled = false))
        dao.upsert(MemoryFactEntity(factKey = "Editor", factValue = "old", expiresAt = System.currentTimeMillis() - 1))
    }

    private fun sseBody(vararg tokens: String): String {
        val sb = StringBuilder()
        for (t in tokens) {
            sb.append("data: {\"choices\":[{\"delta\":{\"content\":\"").append(t).append("\"}}]}\n\n")
        }
        sb.append("data: [DONE]\n\n")
        return sb.toString()
    }

    @Test
    fun completeProviderStreamingPathSendsOnlyEligibleMemory() = runBlocking {
        stubInternet(true)
        configureCloud(AiProviderType.OPENAI)
        insertIneligibleAndEligibleMemoryFacts()

        val repo = newRepo(mockClient)
        val convId = repo.createConversation("Test", AiProviderType.OPENAI, "gpt-4o-mini")

        val capturedMessages = mutableListOf<List<ChatMessageDto>>()
        val capturedModels = mutableListOf<String>()
        every { mockClient.streamChat(any(), any(), any()) } answers {
            val cfg = firstArg<ProviderRuntimeConfig>()
            capturedModels.add(cfg.model)
            capturedMessages.add(thirdArg<List<ChatMessageDto>>())
            flowOf(
                StreamChunk.Token("Hi"),
                StreamChunk.Token(" there"),
                StreamChunk.Completed
            )
        }

        val chunks = repo.sendPromptStreaming(convId, "Editor").toList()
        // S12.6: SourceSelected carries the actual responding provider (never fabricated).
        val source = chunks.filterIsInstance<StreamChunk.SourceSelected>().single()
        assertEquals("openai", source.providerId)
        assertEquals("OpenAI", source.providerName)
        assertEquals("gpt-4o-mini", source.model)
        assertEquals(false, source.failoverUsed)
        assertEquals(
            listOf(StreamChunk.Token("Hi"), StreamChunk.Token(" there"), StreamChunk.Completed),
            chunks.filterNot { it is StreamChunk.SourceSelected }
        )
        assertEquals(listOf("gpt-4o-mini"), capturedModels)

        val messages = capturedMessages.single()
        val systemPrompt = messages.first().content
        assertTrue("Eligible memory fact must be in the system prompt", systemPrompt.contains("Editor: vim"))
        assertFalse("Unapproved memory fact must not be sent", systemPrompt.contains("Editor: emacs"))
        assertFalse("Disabled memory fact must not be sent", systemPrompt.contains("Editor: nano"))
        assertFalse("Expired memory fact must not be sent", systemPrompt.contains("Editor: old"))
        assertEquals("Editor", messages.last().content)
    }

    @Test
    fun primaryFailureFailsOverToNextConfiguredProviderBeforeFirstToken() = runBlocking {
        stubInternet(true)
        configureCloud(AiProviderType.OPENAI, AiProviderType.GROQ)
        settingsStore.setProviderModel(AiProviderType.OPENAI, "m1")
        settingsStore.setProviderModel(AiProviderType.GROQ, "m2")
        // S12.6: cross-provider failover requires explicit user consent.
        settingsStore.setProviderFailoverPolicy(com.jarvisai.assistant.data.preferences.ProviderFailoverPolicy.CONSENTED_CLOUD_FAILOVER)
        val repo = newRepo(mockClient)
        val convId = repo.createConversation("Test", AiProviderType.OPENAI, "m1")

        val capturedModels = mutableListOf<String>()
        every { mockClient.streamChat(any(), any(), any()) } answers {
            val cfg = firstArg<ProviderRuntimeConfig>()
            capturedModels.add(cfg.model)
            val failureFlow: Flow<StreamChunk> = flowOf(
                StreamChunk.Failure("HTTP 500: primary failed", ProviderFailureKind.SERVER_ERROR)
            )
            val successFlow: Flow<StreamChunk> = flowOf(
                StreamChunk.Token("Hi"),
                StreamChunk.Completed
            )
            when (cfg.model) {
                "m1" -> failureFlow
                else -> successFlow
            }
        }

        val chunks = repo.sendPromptStreaming(convId, "hello").toList()
        val source = chunks.filterIsInstance<StreamChunk.SourceSelected>().single()
        assertEquals("groq", source.providerId)
        assertEquals("Groq", source.providerName)
        assertEquals("m2", source.model)
        assertEquals(true, source.failoverUsed)
        assertEquals(listOf(StreamChunk.Token("Hi"), StreamChunk.Completed), chunks.filterNot { it is StreamChunk.SourceSelected })
        assertEquals(listOf("m1", "m2"), capturedModels)
    }

    @Test
    fun termuxLoopbackStreamsWithoutInternetUsingLazyModelDiscovery() = runBlocking {
        stubInternet(false)
        settingsStore.setActiveProvider(AiProviderType.TERMUX_LOCAL)
        settingsStore.setProviderEndpoint(AiProviderType.TERMUX_LOCAL, server.url("/v1").toString())
        val realClient = LlmChatClient(OkHttpClient(), GsonBuilder().create())
        val repo = newRepo(realClient)
        val convId = repo.createConversation("Test", AiProviderType.TERMUX_LOCAL, "")

        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"data\":[{\"id\":\"llama-3.3\"}]}"))
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream").setBody(sseBody("Hi", " there"))
        )

        val chunks = repo.sendPromptStreaming(convId, "hello").toList()
        val source = chunks.filterIsInstance<StreamChunk.SourceSelected>().single()
        assertEquals("termux_local", source.providerId)
        assertEquals("llama-3.3", source.model)
        assertEquals(false, source.failoverUsed)
        assertEquals(
            listOf(StreamChunk.Token("Hi"), StreamChunk.Token(" there"), StreamChunk.Completed),
            chunks.filterNot { it is StreamChunk.SourceSelected }
        )

        val firstRequest = server.takeRequest()
        assertNotNull(firstRequest)
        assertNull(firstRequest.getHeader("Authorization"))
        val secondRequest = server.takeRequest()
        assertNotNull(secondRequest)
        assertNull(secondRequest.getHeader("Authorization"))
    }
}
