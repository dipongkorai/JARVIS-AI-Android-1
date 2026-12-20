package com.jarvisai.assistant

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jarvisai.assistant.automation.PhoneAutomationManager
import com.jarvisai.assistant.data.activity.FileActionLedger
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.repository.ChatRepository
import com.jarvisai.assistant.data.repository.ProductivityRepository
import com.jarvisai.assistant.data.skills.GitHubSkillImporter
import com.jarvisai.assistant.data.skills.GitHubSkillUpdater
import com.jarvisai.assistant.data.skills.RoomSkillRegistry
import com.jarvisai.assistant.database.SkillDao
import com.jarvisai.assistant.di.appModule
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.CognitiveBrain
import com.jarvisai.assistant.domain.cognitive.CognitiveOrchestrator
import com.jarvisai.assistant.domain.activity.ActionLedger
import com.jarvisai.assistant.domain.activity.ActionLedgerJson
import com.jarvisai.assistant.domain.activity.LedgerCategory
import com.jarvisai.assistant.domain.activity.LedgerOutcome
import com.jarvisai.assistant.domain.cognitive.SkillExecutionAdapter
import com.jarvisai.assistant.domain.skills.SkillCreator
import com.jarvisai.assistant.domain.skills.SkillRegistry
import com.jarvisai.assistant.network.NetworkAvailability
import com.jarvisai.assistant.network.WebResearchClient
import com.jarvisai.assistant.presentation.ActivityTimelineViewModel
import com.jarvisai.assistant.presentation.AutomationViewModel
import com.jarvisai.assistant.presentation.ChatViewModel
import com.jarvisai.assistant.presentation.SkillCenterViewModel
import com.jarvisai.assistant.security.PersonalizationStore
import com.jarvisai.assistant.voice.MicOwner
import com.jarvisai.assistant.voice.MicRequestResult
import com.jarvisai.assistant.voice.VoiceOutputEngine
import com.jarvisai.assistant.voice.VoiceRecognizerManager
import com.jarvisai.assistant.voice.VoiceSessionCoordinator
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Real Koin container resolution against the production [appModule], on a
 * Robolectric Android context. No static source parsing and no hand-built
 * duplicate module: every instance below comes from the real graph.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class KoinRuntimeTest : KoinComponent {

    @Before
    fun setUp() {
        startKoin {
            androidContext(ApplicationProvider.getApplicationContext<Context>())
            modules(appModule)
        }
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun skillRegistryResolvesAsRoomSingleton() {
        val first = get<SkillRegistry>()
        val second = get<SkillRegistry>()
        assertTrue("SkillRegistry must be backed by Room", first is RoomSkillRegistry)
        assertSame("SkillRegistry must be a singleton", first, second)
    }

    @Test
    fun concreteRegistryAliasResolvesToTheSameSingleton() {
        val byInterface = get<SkillRegistry>()
        val byConcrete = get<RoomSkillRegistry>()
        assertSame(
            "The concrete alias must not create a second registry instance",
            byInterface,
            byConcrete
        )
    }

    @Test
    fun skillExecutionAdapterResolvesAsSingleton() {
        val first = get<SkillExecutionAdapter>()
        val second = get<SkillExecutionAdapter>()
        assertNotNull(first)
        assertSame(first, second)
    }

    @Test
    fun skillCenterViewModelResolvesWithRealDependencies() {
        val viewModel = SkillCenterViewModel(
            get<SkillRegistry>(),
            get<RoomSkillRegistry>(),
            get<SkillCreator>(),
            get<GitHubSkillImporter>(),
            get<GitHubSkillUpdater>(),
            get<SkillDao>()
        )
        assertNotNull(viewModel)
        assertSame(get<SkillRegistry>(), get<RoomSkillRegistry>())
    }

    @Test
    fun activityLedgerResolvesAsSingletonAndViewModelBuilds() {
        val byInterface = get<ActionLedger>()
        val byConcrete = get<FileActionLedger>()
        assertSame("ActionLedger must be backed by FileActionLedger", byInterface, byConcrete)
        assertSame("ActionLedger must be a singleton", byInterface, get<ActionLedger>())

        val viewModel = ActivityTimelineViewModel(get<ActionLedger>(), get<SkillDao>())
        assertNotNull(viewModel)
    }

    @Test
    fun voiceRecognizerAndOutputShareOneCoordinatorSingleton() {
        val coordinator = get<VoiceSessionCoordinator>()
        assertSame(coordinator, get<VoiceSessionCoordinator>())
        val recognizer = get<VoiceRecognizerManager>()
        val output = get<VoiceOutputEngine>()
        coordinator.reset()
        val request = coordinator.requestListening(MicOwner.CHAT)
        assertTrue(request is MicRequestResult.Granted)
        assertEquals(MicOwner.CHAT, recognizer.session.value.owner)
        assertEquals(MicOwner.CHAT, output.session.value.owner)
        assertEquals(coordinator.current().sessionId, recognizer.session.value.sessionId)
        assertEquals(coordinator.current().sessionId, output.session.value.sessionId)
        coordinator.reset()
    }

    @Test
    fun chatViewModelResolvesWithRealDependencies() {
        assertNotNull(newChatViewModel())
    }

    @Test
    fun appBackgroundReleasesChatMicrophoneOwner() {
        val vm = newChatViewModel()
        val coordinator = get<VoiceSessionCoordinator>()
        val recognizer = get<VoiceRecognizerManager>()
        coordinator.reset()
        val request = coordinator.requestListening(MicOwner.CHAT)
        assertTrue(request is MicRequestResult.Granted)
        assertEquals(MicOwner.CHAT, recognizer.session.value.owner)

        vm.handleAppBackground()

        assertTrue(recognizer.session.value.owner != MicOwner.CHAT)
        coordinator.reset()
    }

    @Test
    fun confirmationHooksRecordSafePendingConfirmedAndCancelledEvents() = runBlocking {
        val ledger = get<ActionLedger>() as FileActionLedger
        val automationVm = AutomationViewModel(get<PhoneAutomationManager>())

        automationVm.runIntent(AssistantIntent.CallContactConfirm("+15551234567"))
        val pendingCall = automationVm.lastOutcome.value?.pendingConfirmation
        assertNotNull(pendingCall)
        ledger.awaitIdle()
        val requestEvent = ledger.events.value.last()
        assertEquals(LedgerCategory.CONFIRMATION, requestEvent.category)
        assertEquals("call_request", requestEvent.action)
        assertEquals(LedgerOutcome.AWAITING_CONFIRMATION, requestEvent.outcome)
        assertFalse(ActionLedgerJson.encodeEvent(requestEvent).contains("+15551234567"))

        automationVm.dismissPending()
        ledger.awaitIdle()
        val cancelledEvent = ledger.events.value.last()
        assertEquals("cancelled_call", cancelledEvent.action)
        assertEquals(LedgerOutcome.CANCELLED, cancelledEvent.outcome)
        assertFalse(ActionLedgerJson.encodeEvent(cancelledEvent).contains("+15551234567"))

        automationVm.runIntent(
            AssistantIntent.WhatsAppMessageConfirm("Secret Contact", "secret body")
        )
        val pendingWhatsApp = automationVm.lastOutcome.value?.pendingConfirmation
        assertNotNull(pendingWhatsApp)
        ledger.awaitIdle()
        assertEquals("whatsapp_message_request", ledger.events.value.last().action)

        automationVm.confirmAction(pendingWhatsApp!!)
        ledger.awaitIdle()
        val confirmedEvent = ledger.events.value.last()
        assertEquals("confirmed_whatsapp_message", confirmedEvent.action)
        assertTrue(
            confirmedEvent.outcome == LedgerOutcome.CONFIRMED ||
                confirmedEvent.outcome == LedgerOutcome.FAILED
        )
        listOf("Secret Contact", "secret body").forEach { secret ->
            assertFalse(ActionLedgerJson.encodeEvent(confirmedEvent).contains(secret))
        }

        val chatVm = newChatViewModel()
        val beforeChat = ledger.events.value.size
        chatVm.requestWhatsAppMessageConfirmation("Secret Contact", "secret body")
        ledger.awaitIdle()
        val chatPending = ledger.events.value.last()
        assertEquals(beforeChat + 1, ledger.events.value.size)
        assertEquals("whatsapp_message_request", chatPending.action)
        assertEquals(LedgerOutcome.AWAITING_CONFIRMATION, chatPending.outcome)

        chatVm.dismissSensitiveAction()
        ledger.awaitIdle()
        val chatCancelled = ledger.events.value.last()
        assertEquals(beforeChat + 2, ledger.events.value.size)
        assertEquals("cancelled_whatsapp_message", chatCancelled.action)
        assertEquals(LedgerOutcome.CANCELLED, chatCancelled.outcome)

        chatVm.requestWhatsAppMessageConfirmation("Secret Contact", "secret body")
        ledger.awaitIdle()
        chatVm.confirmSensitiveAction()
        ledger.awaitIdle()
        val chatConfirmed = ledger.events.value.last()
        assertEquals(beforeChat + 4, ledger.events.value.size)
        assertEquals("confirmed_whatsapp_message", chatConfirmed.action)
        assertTrue(
            chatConfirmed.outcome == LedgerOutcome.CONFIRMED ||
                chatConfirmed.outcome == LedgerOutcome.FAILED
        )
        listOf("Secret Contact", "secret body").forEach { secret ->
            ledger.events.value.takeLast(4).forEach { event ->
                assertFalse("Leaked secret in chat flow", ActionLedgerJson.encodeEvent(event).contains(secret))
            }
        }
    }

    @Test
    fun cognitiveOrchestratorAndBrainAreSharedSingletons() {
        val firstBrain = get<CognitiveBrain>()
        val secondBrain = get<CognitiveBrain>()
        val firstOrchestrator = get<CognitiveOrchestrator>()
        val secondOrchestrator = get<CognitiveOrchestrator>()
        assertSame(firstBrain, secondBrain)
        assertSame(firstOrchestrator, secondOrchestrator)
        assertSame("Orchestrator must use the shared CognitiveBrain", firstBrain, firstOrchestrator.brain)
        val vm = newChatViewModel()
        assertNotNull(vm)
    }

    private fun newChatViewModel(): ChatViewModel = ChatViewModel(
        chatRepository = get<ChatRepository>(),
        productivityRepository = get<ProductivityRepository>(),
        settingsStore = get<AppSettingsStore>(),
        automationManager = get<PhoneAutomationManager>(),
        voiceRecognizer = get<VoiceRecognizerManager>(),
        voiceOutput = get<VoiceOutputEngine>(),
        webResearchClient = get<WebResearchClient>(),
        personalizationStore = get<PersonalizationStore>(),
        cognitiveBrain = get<CognitiveBrain>(),
        cognitiveOrchestrator = get<CognitiveOrchestrator>(),
        networkAvailability = get<NetworkAvailability>(),
        skillRegistry = get<SkillRegistry>(),
        skillExecution = get<SkillExecutionAdapter>()
    )
}
