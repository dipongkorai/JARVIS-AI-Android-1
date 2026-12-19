package com.jarvisai.assistant

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.gson.GsonBuilder
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.preferences.ProviderFailoverPolicy
import com.jarvisai.assistant.data.repository.ChatRepository
import com.jarvisai.assistant.database.JarvisDatabase
import com.jarvisai.assistant.database.MessageEntity
import com.jarvisai.assistant.domain.provider.ProviderAvailability
import com.jarvisai.assistant.domain.provider.ProviderFailureClassifier
import com.jarvisai.assistant.domain.provider.ProviderFailureKind
import com.jarvisai.assistant.domain.provider.ProviderHealthMonitor
import com.jarvisai.assistant.domain.provider.ProviderRoutingPolicy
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
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class S126CorrectiveHardeningTest {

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
        every { secretStore.readSecret(SecretStore.providerSlot("termux_local")) } returns ""
        net = mockk()
        mockClient = mockk()
        server = MockWebServer()
        server.start()
        ProviderFailoverPolicy.values() // ensure enum loads
        every { net.hasValidatedInternet() } answers { internetAvailable }
    }

    @After
    fun tearDown() {
        server.shutdown()
        db.close()
    }

    private fun stubInternet(available: Boolean) { internetAvailable = available }

    private suspend fun configureCloud(vararg types: AiProviderType) {
        for (type in types) {
            settingsStore.setProviderEndpoint(type, "https://api.${type.id}.example/v1")
            settingsStore.setProviderModel(type, "model-${type.id}")
        }
        if (types.isNotEmpty()) settingsStore.setActiveProvider(types.first())
    }

    private fun newRepo(client: LlmChatClient = mockClient): ChatRepository {
        val personalization = PersonalizationStore(secretStore)
        return ChatRepository(db.conversationDao(), db.memoryDao(), settingsStore, secretStore, personalization, client, net)
    }

    private fun availability(provider: AiProviderType, credential: Boolean = true, endpointAllowed: Boolean = true, loopback: Boolean = provider == AiProviderType.TERMUX_LOCAL): ProviderAvailability =
        ProviderAvailability(provider, credential, endpointAllowed, loopback, false)

    // --- Finding 1: consent ---

    @Test
    fun defaultFailoverPolicyIsPrivacySafeDisabled() = runBlocking {
        val settings = settingsStore.settingsFlow.first()
        assertEquals(ProviderFailoverPolicy.DISABLED, settings.providerFailoverPolicy)
    }

    @Test
    fun failoverPolicyIsSavedAndRestored() = runBlocking {
        settingsStore.setProviderFailoverPolicy(ProviderFailoverPolicy.CONSENTED_CLOUD_FAILOVER)
        assertEquals(ProviderFailoverPolicy.CONSENTED_CLOUD_FAILOVER, settingsStore.settingsFlow.first().providerFailoverPolicy)
        settingsStore.setProviderFailoverPolicy(ProviderFailoverPolicy.LOCAL_ONLY)
        assertEquals(ProviderFailoverPolicy.LOCAL_ONLY, settingsStore.settingsFlow.first().providerFailoverPolicy)
        settingsStore.setProviderFailoverPolicy(ProviderFailoverPolicy.DISABLED)
        assertEquals(ProviderFailoverPolicy.DISABLED, settingsStore.settingsFlow.first().providerFailoverPolicy)
    }

    @Test
    fun localOnlyNeverSelectsCloudProvider() {
        val decision = ProviderRoutingPolicy.decide(
            availability = listOf(
                availability(AiProviderType.OPENAI),
                availability(AiProviderType.TERMUX_LOCAL, credential = true, loopback = true)
            ),
            activeProvider = AiProviderType.OPENAI,
            internetAvailable = true,
            failoverPolicy = ProviderFailoverPolicy.LOCAL_ONLY
        )
        assertEquals(listOf(AiProviderType.TERMUX_LOCAL), decision.orderedRoutes.map { it.provider })
        assertTrue(decision.skippedReasons[AiProviderType.OPENAI]?.contains("Local-only", ignoreCase = true) == true)
    }

    @Test
    fun cloudFailoverImpossibleWithoutExplicitConsent() {
        val decision = ProviderRoutingPolicy.decide(
            availability = listOf(
                availability(AiProviderType.OPENAI),
                availability(AiProviderType.GROQ),
                availability(AiProviderType.DEEPSEEK)
            ),
            activeProvider = AiProviderType.OPENAI,
            internetAvailable = true,
            failoverPolicy = ProviderFailoverPolicy.DISABLED
        )
        assertEquals(listOf(AiProviderType.OPENAI), decision.orderedRoutes.map { it.provider })
        assertTrue(decision.skippedReasons[AiProviderType.GROQ]?.contains("disabled", ignoreCase = true) == true)
    }

    @Test
    fun enablingConsentAllowsOnlyConfiguredEligibleCloudCandidates() {
        val decision = ProviderRoutingPolicy.decide(
            availability = listOf(
                availability(AiProviderType.OPENAI),
                availability(AiProviderType.GROQ, credential = false),
                availability(AiProviderType.DEEPSEEK, endpointAllowed = false),
                availability(AiProviderType.MISTRAL)
            ),
            activeProvider = AiProviderType.OPENAI,
            internetAvailable = true,
            failoverPolicy = ProviderFailoverPolicy.CONSENTED_CLOUD_FAILOVER
        )
        assertEquals(listOf(AiProviderType.OPENAI, AiProviderType.MISTRAL), decision.orderedRoutes.map { it.provider })
        assertTrue(decision.skippedReasons.containsKey(AiProviderType.GROQ))
        assertTrue(decision.skippedReasons.containsKey(AiProviderType.DEEPSEEK))
    }

    @Test
    fun apiKeyPresenceAloneDoesNotEnableFailover() {
        val decision = ProviderRoutingPolicy.decide(
            availability = listOf(
                availability(AiProviderType.OPENAI, credential = true),
                availability(AiProviderType.GROQ, credential = true)
            ),
            activeProvider = AiProviderType.OPENAI,
            internetAvailable = true,
            failoverPolicy = ProviderFailoverPolicy.DISABLED
        )
        assertEquals(listOf(AiProviderType.OPENAI), decision.orderedRoutes.map { it.provider })
    }

    @Test
    fun disablingFailoverPreventsCrossProviderRouting() {
        val decision = ProviderRoutingPolicy.decide(
            availability = listOf(
                availability(AiProviderType.OPENAI),
                availability(AiProviderType.TERMUX_LOCAL, credential = true, loopback = true)
            ),
            activeProvider = AiProviderType.OPENAI,
            internetAvailable = true,
            failoverPolicy = ProviderFailoverPolicy.DISABLED
        )
        assertEquals(listOf(AiProviderType.OPENAI), decision.orderedRoutes.map { it.provider })
    }

    @Test
    fun termuxLoopbackRemainsEligibleWithoutValidatedInternet() {
        val decision = ProviderRoutingPolicy.decide(
            availability = listOf(
                availability(AiProviderType.OPENAI),
                availability(AiProviderType.TERMUX_LOCAL, credential = true, loopback = true)
            ),
            activeProvider = AiProviderType.OPENAI,
            internetAvailable = false,
            failoverPolicy = ProviderFailoverPolicy.LOCAL_ONLY
        )
        assertEquals(listOf(AiProviderType.TERMUX_LOCAL), decision.orderedRoutes.map { it.provider })
    }

    @Test
    fun existingProviderSelectionIsNotSilentlyChanged() = runBlocking {
        stubInternet(true)
        configureCloud(AiProviderType.OPENAI, AiProviderType.GROQ)
        settingsStore.setActiveProvider(AiProviderType.OPENAI)
        settingsStore.setProviderFailoverPolicy(ProviderFailoverPolicy.CONSENTED_CLOUD_FAILOVER)

        every { mockClient.streamChat(any(), any(), any()) } answers {
            val cfg = firstArg<ProviderRuntimeConfig>()
            when (cfg.provider) {
                AiProviderType.OPENAI -> flowOf(StreamChunk.Failure("HTTP 500", ProviderFailureKind.SERVER_ERROR))
                else -> flowOf(StreamChunk.Token("ok"), StreamChunk.Completed)
            }
        }

        val repo = newRepo(mockClient)
        val convId = repo.createConversation("t", AiProviderType.OPENAI, "m1")
        repo.sendPromptStreaming(convId, "hi").toList()

        val settings = settingsStore.settingsFlow.first()
        assertEquals(AiProviderType.OPENAI, settings.activeProvider)
    }

    // --- Finding 2: actual responding provider attribution ---

    @Test
    fun primaryProviderSuccessRecordsPrimary() = runBlocking {
        stubInternet(true)
        configureCloud(AiProviderType.OPENAI)
        settingsStore.setProviderModel(AiProviderType.OPENAI, "gpt-primary")
        every { mockClient.streamChat(any(), any(), any()) } answers {
            flowOf(StreamChunk.Token("hello"), StreamChunk.Completed)
        }
        val repo = newRepo(mockClient)
        val convId = repo.createConversation("t", AiProviderType.OPENAI, "gpt-primary")
        val chunks = repo.sendPromptStreaming(convId, "hi").toList()
        val source = chunks.filterIsInstance<StreamChunk.SourceSelected>().single()
        assertEquals("openai", source.providerId)
        assertEquals("OpenAI", source.providerName)
        assertEquals("gpt-primary", source.model)
        assertFalse(source.failoverUsed)
    }

    @Test
    fun failoverToSecondaryRecordsActualSecondaryProvider() = runBlocking {
        stubInternet(true)
        configureCloud(AiProviderType.OPENAI, AiProviderType.GROQ)
        settingsStore.setProviderModel(AiProviderType.OPENAI, "m1")
        settingsStore.setProviderModel(AiProviderType.GROQ, "m2")
        settingsStore.setProviderFailoverPolicy(ProviderFailoverPolicy.CONSENTED_CLOUD_FAILOVER)
        every { mockClient.streamChat(any(), any(), any()) } answers {
            val cfg = firstArg<ProviderRuntimeConfig>()
            if (cfg.provider == AiProviderType.OPENAI) flowOf(StreamChunk.Failure("HTTP 500", ProviderFailureKind.SERVER_ERROR))
            else flowOf(StreamChunk.Token("from groq"), StreamChunk.Completed)
        }
        val repo = newRepo(mockClient)
        val convId = repo.createConversation("t", AiProviderType.OPENAI, "m1")
        val chunks = repo.sendPromptStreaming(convId, "hi").toList()
        val source = chunks.filterIsInstance<StreamChunk.SourceSelected>().single()
        assertEquals("groq", source.providerId)
        assertEquals("Groq", source.providerName)
        assertEquals("m2", source.model)
        assertTrue(source.failoverUsed)
        // configured active provider remains unchanged
        assertEquals(AiProviderType.OPENAI, settingsStore.settingsFlow.first().activeProvider)
    }

    @Test
    fun interruptedPartialResponseRetainsCorrectAttribution() = runBlocking {
        stubInternet(true)
        configureCloud(AiProviderType.OPENAI, AiProviderType.GROQ)
        settingsStore.setProviderModel(AiProviderType.OPENAI, "m1")
        settingsStore.setProviderModel(AiProviderType.GROQ, "m2")
        settingsStore.setProviderFailoverPolicy(ProviderFailoverPolicy.CONSENTED_CLOUD_FAILOVER)
        every { mockClient.streamChat(any(), any(), any()) } answers {
            val cfg = firstArg<ProviderRuntimeConfig>()
            if (cfg.provider == AiProviderType.OPENAI) {
                flowOf(StreamChunk.Failure("HTTP 503", ProviderFailureKind.SERVER_ERROR))
            } else {
                // secondary emits a token then fails mid-stream (no failover after first token)
                flowOf(StreamChunk.Token("partial"), StreamChunk.Failure("connection reset", ProviderFailureKind.CONNECTION))
            }
        }
        val repo = newRepo(mockClient)
        val convId = repo.createConversation("t", AiProviderType.OPENAI, "m1")
        val chunks = repo.sendPromptStreaming(convId, "hi").toList()
        val source = chunks.filterIsInstance<StreamChunk.SourceSelected>().single()
        assertEquals("groq", source.providerId)
        assertTrue(source.failoverUsed)
        val failure = chunks.filterIsInstance<StreamChunk.Failure>().single()
        assertEquals(ProviderFailureKind.CONNECTION, failure.kind)
        // no cross-provider failover after token: only m1 (failed before token) and m2 attempted
    }

    @Test
    fun legacyConversationMessagesStillLoad() = runBlocking {
        // Legacy rows may have null providerName/model; they must still load.
        val convId = db.conversationDao().insertConversation(
            com.jarvisai.assistant.database.ConversationEntity(title = "Legacy", providerId = "openai", modelName = "gpt-old")
        )
        db.conversationDao().insertMessage(MessageEntity(conversationId = convId, role = "user", content = "hi", providerName = null))
        db.conversationDao().insertMessage(MessageEntity(conversationId = convId, role = "assistant", content = "hello", providerName = null))
        val repo = newRepo(mockClient)
        val messages = repo.getRecentMessages(convId, 20)
        assertEquals(2, messages.size)
        assertEquals("hello", messages[1].content)
        assertNull(messages[1].providerName)
    }

    @Test
    fun providerMetadataNotFabricatedWhenUnknown() = runBlocking {
        stubInternet(true)
        configureCloud(AiProviderType.OPENAI)
        settingsStore.setProviderModel(AiProviderType.OPENAI, "m1")
        every { mockClient.streamChat(any(), any(), any()) } answers {
            flowOf(StreamChunk.Failure("bad request", ProviderFailureKind.INVALID_REQUEST))
        }
        val repo = newRepo(mockClient)
        val convId = repo.createConversation("t", AiProviderType.OPENAI, "m1")
        val chunks = repo.sendPromptStreaming(convId, "hi").toList()
        // No tokens emitted, no completion => no SourceSelected fabricated.
        assertTrue(chunks.filterIsInstance<StreamChunk.SourceSelected>().isEmpty())
        assertTrue(chunks.filterIsInstance<StreamChunk.Failure>().isNotEmpty())
    }

    // --- Finding 3: failure classification and retry rules ---

    @Test
    fun failoverAllowedOnlyForExplicitlyRetryableFailures() {
        val retryable = listOf(
            ProviderFailureKind.TIMEOUT,
            ProviderFailureKind.CONNECTION,
            ProviderFailureKind.RATE_LIMIT,
            ProviderFailureKind.SERVER_ERROR
        )
        val nonRetryable = listOf(
            ProviderFailureKind.CANCELLED,
            ProviderFailureKind.AUTHENTICATION,
            ProviderFailureKind.INVALID_REQUEST,
            ProviderFailureKind.CONFIGURATION,
            ProviderFailureKind.UNKNOWN
        )
        retryable.forEach { assertTrue("$it should allow failover", ProviderFailureClassifier.allowsFailover(it)) }
        nonRetryable.forEach { assertFalse("$it must NOT allow failover", ProviderFailureClassifier.allowsFailover(it)) }
    }

    @Test
    fun classifiesRetryableHttpCodes() {
        assertEquals(ProviderFailureKind.TIMEOUT, ProviderFailureClassifier.classify("Request timeout", 408))
        assertEquals(ProviderFailureKind.RATE_LIMIT, ProviderFailureClassifier.classify("Rate limit", 429))
        assertEquals(ProviderFailureKind.SERVER_ERROR, ProviderFailureClassifier.classify("Internal server error", 500))
        assertEquals(ProviderFailureKind.SERVER_ERROR, ProviderFailureClassifier.classify("Service unavailable", 503))
    }

    @Test
    fun classifiesNonRetryableClientAndConfigFailures() {
        assertEquals(ProviderFailureKind.INVALID_REQUEST, ProviderFailureClassifier.classify("Bad request", 400))
        assertEquals(ProviderFailureKind.AUTHENTICATION, ProviderFailureClassifier.classify("Unauthorized", 401))
        assertEquals(ProviderFailureKind.AUTHENTICATION, ProviderFailureClassifier.classify("Forbidden", 403))
        assertEquals(ProviderFailureKind.INVALID_REQUEST, ProviderFailureClassifier.classify("bad request malformed payload"))
        assertEquals(ProviderFailureKind.AUTHENTICATION, ProviderFailureClassifier.classify("missing api key"))
        assertEquals(ProviderFailureKind.CONFIGURATION, ProviderFailureClassifier.classify("Endpoint rejected by security policy"))
        assertEquals(ProviderFailureKind.CONFIGURATION, ProviderFailureClassifier.classify("No model configured for OpenAI."))
        assertEquals(ProviderFailureKind.CONFIGURATION, ProviderFailureClassifier.classify("unsupported model xyz"))
    }

    @Test
    fun unknownFailureIsConservativeNoFailover() {
        val kind = ProviderFailureClassifier.classify("something weird happened")
        assertEquals(ProviderFailureKind.UNKNOWN, kind)
        assertFalse(ProviderFailureClassifier.allowsFailover(kind))
        assertFalse(ProviderFailureClassifier.isRetryable(kind))
    }

    @Test
    fun cancellationNeverUpdatesProviderHealth() {
        val monitor = ProviderHealthMonitor(clock = { 1000L })
        monitor.recordFailure(AiProviderType.OPENAI, ProviderFailureKind.CANCELLED, "cancelled")
        val state = monitor.stateFor(AiProviderType.OPENAI)
        assertEquals(com.jarvisai.assistant.domain.provider.ProviderHealthStatus.UNKNOWN, state.status)
        assertEquals(0, state.consecutiveFailures)
        assertNull(state.lastFailureAtMillis)
    }

    @Test
    fun nonRetryableFailureDoesNotFailoverEvenWithConsent() = runBlocking {
        stubInternet(true)
        configureCloud(AiProviderType.OPENAI, AiProviderType.GROQ)
        settingsStore.setProviderModel(AiProviderType.OPENAI, "m1")
        settingsStore.setProviderModel(AiProviderType.GROQ, "m2")
        settingsStore.setProviderFailoverPolicy(ProviderFailoverPolicy.CONSENTED_CLOUD_FAILOVER)

        val attempted = mutableListOf<String>()
        every { mockClient.streamChat(any(), any(), any()) } answers {
            val cfg = firstArg<ProviderRuntimeConfig>()
            attempted.add(cfg.model)
            flowOf(StreamChunk.Failure("HTTP 401 unauthorized", ProviderFailureKind.AUTHENTICATION))
        }
        val repo = newRepo(mockClient)
        val convId = repo.createConversation("t", AiProviderType.OPENAI, "m1")
        val chunks = repo.sendPromptStreaming(convId, "hi").toList()
        assertEquals(listOf("m1"), attempted) // no failover to m2
        val failure = chunks.filterIsInstance<StreamChunk.Failure>().single()
        assertEquals(ProviderFailureKind.AUTHENTICATION, failure.kind)
    }

    @Test
    fun timeoutAndConnectionFailuresFailoverWhenConsented() = runBlocking {
        stubInternet(true)
        configureCloud(AiProviderType.OPENAI, AiProviderType.GROQ)
        settingsStore.setProviderModel(AiProviderType.OPENAI, "m1")
        settingsStore.setProviderModel(AiProviderType.GROQ, "m2")
        settingsStore.setProviderFailoverPolicy(ProviderFailoverPolicy.CONSENTED_CLOUD_FAILOVER)

        val attempted = mutableListOf<String>()
        every { mockClient.streamChat(any(), any(), any()) } answers {
            val cfg = firstArg<ProviderRuntimeConfig>()
            attempted.add(cfg.model)
            when (cfg.model) {
                "m1" -> flowOf(StreamChunk.Failure("timeout before first token", ProviderFailureKind.TIMEOUT))
                else -> flowOf(StreamChunk.Token("ok"), StreamChunk.Completed)
            }
        }
        val repo = newRepo(mockClient)
        val convId = repo.createConversation("t", AiProviderType.OPENAI, "m1")
        val chunks = repo.sendPromptStreaming(convId, "hi").toList()
        assertEquals(listOf("m1", "m2"), attempted)
        val source = chunks.filterIsInstance<StreamChunk.SourceSelected>().single()
        assertEquals("groq", source.providerId)
    }

    @Test
    fun midStreamDisconnectAfterFirstTokenDoesNotFailover() = runBlocking {
        stubInternet(true)
        configureCloud(AiProviderType.OPENAI, AiProviderType.GROQ)
        settingsStore.setProviderModel(AiProviderType.OPENAI, "m1")
        settingsStore.setProviderModel(AiProviderType.GROQ, "m2")
        settingsStore.setProviderFailoverPolicy(ProviderFailoverPolicy.CONSENTED_CLOUD_FAILOVER)

        val attempted = mutableListOf<String>()
        every { mockClient.streamChat(any(), any(), any()) } answers {
            val cfg = firstArg<ProviderRuntimeConfig>()
            attempted.add(cfg.model)
            flowOf(StreamChunk.Token("partial"), StreamChunk.Failure("connection reset", ProviderFailureKind.CONNECTION))
        }
        val repo = newRepo(mockClient)
        val convId = repo.createConversation("t", AiProviderType.OPENAI, "m1")
        val chunks = repo.sendPromptStreaming(convId, "hi").toList()
        // Must not try m2 after m1 already emitted a token.
        assertEquals(listOf("m1"), attempted)
        assertTrue(chunks.any { it is StreamChunk.Token })
        assertTrue(chunks.filterIsInstance<StreamChunk.Failure>().isNotEmpty())
    }

    @Test
    fun explicitRetryableAndNonRetryableClassificationMatrix() {
        // Retryable/failover-eligible
        assertEquals(ProviderFailureKind.TIMEOUT, ProviderFailureClassifier.classify("timeout", 408))
        assertEquals(ProviderFailureKind.RATE_LIMIT, ProviderFailureClassifier.classify("rate limit", 429))
        assertEquals(ProviderFailureKind.SERVER_ERROR, ProviderFailureClassifier.classify("server error", 500))
        assertEquals(ProviderFailureKind.SERVER_ERROR, ProviderFailureClassifier.classify("unavailable", 503))
        assertEquals(ProviderFailureKind.TIMEOUT, ProviderFailureClassifier.classify("request timed out before the first token"))
        assertEquals(ProviderFailureKind.CONNECTION, ProviderFailureClassifier.classify("connection refused"))
        listOf(408, 429, 500, 503).forEach { code ->
            val kind = ProviderFailureClassifier.classify("http $code", code)
            assertTrue("HTTP $code should failover", ProviderFailureClassifier.allowsFailover(kind))
        }

        // Never failover
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureClassifier.classify("bad request", 400)))
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureClassifier.classify("unauthorized", 401)))
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureClassifier.classify("forbidden", 403)))
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureClassifier.classify("cancelled")))
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureClassifier.classify("missing api key")))
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureClassifier.classify("Endpoint must use https://")))
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureClassifier.classify("malformed request body")))
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureClassifier.classify("unsupported model: foo")))
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureClassifier.classify("totally unknown", null)))

        // Health: cancellation never recorded
        val m = ProviderHealthMonitor(clock = { 1000L })
        m.recordFailure(AiProviderType.GROQ, ProviderFailureKind.CANCELLED, "cancelled")
        assertEquals(0, m.stateFor(AiProviderType.GROQ).consecutiveFailures)
        m.recordFailure(AiProviderType.GROQ, ProviderFailureKind.SERVER_ERROR, "HTTP 500")
        assertEquals(1, m.stateFor(AiProviderType.GROQ).consecutiveFailures)
    }
}
