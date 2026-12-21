package com.jarvisai.assistant.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvisai.assistant.automation.AutomationOutcome
import com.jarvisai.assistant.automation.PendingSensitiveAction
import com.jarvisai.assistant.automation.PhoneAutomationManager
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.preferences.AssistantAvatarMode
import com.jarvisai.assistant.data.preferences.AssistantLanguage
import com.jarvisai.assistant.data.preferences.JarvisSettings
import com.jarvisai.assistant.data.repository.ChatRepository
import com.jarvisai.assistant.data.repository.ProductivityRepository
import com.jarvisai.assistant.database.ConversationEntity
import com.jarvisai.assistant.database.MemoryFactEntity
import com.jarvisai.assistant.domain.brain.BrainStateSnapshot
import com.jarvisai.assistant.domain.brain.MemoryCandidate
import com.jarvisai.assistant.domain.brain.MemoryFact
import com.jarvisai.assistant.domain.brain.MemoryRetention
import com.jarvisai.assistant.domain.brain.PersonalityProfile
import com.jarvisai.assistant.database.MessageEntity
import com.jarvisai.assistant.database.NoteEntity
import com.jarvisai.assistant.database.ReminderEntity
import com.jarvisai.assistant.database.VoiceProfileEntity
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.AssistantAgent
import com.jarvisai.assistant.domain.CognitiveBrain
import com.jarvisai.assistant.domain.CognitivePlan
import com.jarvisai.assistant.domain.DeviceActionPolicy
import com.jarvisai.assistant.domain.cognitive.BengaliIntelligence
import com.jarvisai.assistant.domain.cognitive.CognitiveOrchestrator
import com.jarvisai.assistant.domain.cognitive.LocalKnowledgeItem
import com.jarvisai.assistant.domain.cognitive.TurnOutcomeKind
import com.jarvisai.assistant.domain.PersonalizationReply
import com.jarvisai.assistant.domain.PersonalizationSettings
import com.jarvisai.assistant.domain.provider.ProviderFailureClassifier
import com.jarvisai.assistant.domain.provider.ProviderFailureKind
import com.jarvisai.assistant.network.EndpointSecurity
import com.jarvisai.assistant.network.ElevenLabsClient
import com.jarvisai.assistant.network.ElevenLabsRemoteVoice
import com.jarvisai.assistant.network.LlmChatClient
import com.jarvisai.assistant.network.NetworkAvailability
import com.jarvisai.assistant.network.StreamChunk
import com.jarvisai.assistant.network.WebResearchClient
import com.jarvisai.assistant.network.WebResearchResult
import com.jarvisai.assistant.providers.AiProviderType
import com.jarvisai.assistant.providers.ProviderRuntimeConfig
import com.jarvisai.assistant.security.PersonalizationStore
import com.jarvisai.assistant.security.SecretStore
import com.jarvisai.assistant.services.ServiceStatusBus
import com.jarvisai.assistant.services.WakeWordPhase
import com.jarvisai.assistant.services.WakeWordPolicy
import com.jarvisai.assistant.ui.components.OrbStateBus
import com.jarvisai.assistant.ui.components.OrbStateReducer
import com.jarvisai.assistant.ui.components.OrbVisualState
import com.jarvisai.assistant.ui.components.TermuxConnectionBus
import com.jarvisai.assistant.voice.MicOwner
import com.jarvisai.assistant.voice.TtsVoiceOption
import com.jarvisai.assistant.voice.VoiceEnginePreference
import com.jarvisai.assistant.voice.VoiceOutputEngine
import com.jarvisai.assistant.voice.VoiceRecognizerManager
import com.jarvisai.assistant.voice.VoiceSessionSnapshot
import com.jarvisai.assistant.voice.VoiceStatusSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class ChatUiState(
    val activeConversationId: Long? = null,
    val streamingBuffer: String = "",
    val isGenerating: Boolean = false,
    val statusBanner: String = "Systems Ready",
    val errorBanner: String? = null,
    val pendingSensitiveAction: PendingSensitiveAction? = null,
    val pendingDisambiguation: com.jarvisai.assistant.automation.DisambiguationRequest? = null,
    val navigationTrigger: String? = null,
    val activeAgent: AssistantAgent = AssistantAgent.PERSONAL
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val chatRepository: ChatRepository,
    private val productivityRepository: ProductivityRepository,
    private val settingsStore: AppSettingsStore,
    private val automationManager: PhoneAutomationManager,
    private val voiceRecognizer: VoiceRecognizerManager,
    private val voiceOutput: VoiceOutputEngine,
    private val webResearchClient: WebResearchClient,
    private val personalizationStore: PersonalizationStore,
    private val cognitiveBrain: CognitiveBrain,
    private val cognitiveOrchestrator: CognitiveOrchestrator,
    private val networkAvailability: NetworkAvailability,
    private val skillRegistry: com.jarvisai.assistant.domain.skills.SkillRegistry? = null,
    private val skillExecution: com.jarvisai.assistant.domain.cognitive.SkillExecutionAdapter? = null,
    private val toolCallingActionService: com.jarvisai.assistant.automation.ToolCallingActionService? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val _pendingMemoryCandidates = MutableStateFlow<List<MemoryCandidate>>(emptyList())
    val pendingMemoryCandidates: StateFlow<List<MemoryCandidate>> = _pendingMemoryCandidates.asStateFlow()

    val conversations: StateFlow<List<ConversationEntity>> =
        chatRepository.observeConversations()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeMessages: StateFlow<List<MessageEntity>> =
        _uiState.flatMapLatest { state ->
            val id = state.activeConversationId
            if (id == null) flowOf(emptyList()) else chatRepository.observeMessages(id)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isListening: StateFlow<Boolean> = voiceRecognizer.isListening
    val rmsLevel: StateFlow<Float> = voiceRecognizer.rmsLevel
    val partialTranscript: StateFlow<String> = voiceRecognizer.partialTranscript
    val isSpeaking: StateFlow<Boolean> = voiceOutput.isSpeaking
    val ttsEngineNote: StateFlow<String> = voiceOutput.lastEngineNote
    val voiceStatus: StateFlow<VoiceStatusSnapshot> = voiceOutput.voiceStatus
    val availableVoices: StateFlow<List<TtsVoiceOption>> = voiceOutput.availableVoices
    val voiceSession: StateFlow<VoiceSessionSnapshot> = voiceRecognizer.session

    private var streamJob: Job? = null
    private var generationCancelRequested = false

    // T5.4: guards for the multi-command sequence executor.
    private var sequenceRunning = false
    private var sequenceCancelled = false
    // Synchronous acceptance guard: the coroutine body has suspension points
    // before sequenceRunning becomes true, so a second utterance could slip in.
    private var sendInFlight = false

    /** Multi-turn clarification for incomplete voice commands (T5.3). */
    private val clarificationEngine = com.jarvisai.assistant.domain.cognitive.ClarificationEngine()

    init {
        // Restore JARVIS's own cognitive context from the previous process and
        // recent conversation context from Room history. Both are read-only:
        // restoring never writes messages back, so history cannot duplicate.
        viewModelScope.launch {
            runCatching {
                val saved = settingsStore.settingsFlow.first()
                val snapshot = BrainStateSnapshot.decode(saved.brainStateJson)
                if (snapshot != null) {
                    cognitiveOrchestrator.conversationEngine.restore(
                        goal = snapshot.goal?.let { name ->
                            com.jarvisai.assistant.domain.cognitive.ConversationGoal.values()
                                .firstOrNull { it.name == name }
                        },
                        facts = snapshot.facts
                    )
                    cognitiveOrchestrator.restoreTurnCount(snapshot.turnCount)
                }
            }
            runCatching {
                val latest = chatRepository.observeConversations().first().firstOrNull()
                if (latest != null && _uiState.value.activeConversationId == null) {
                    _uiState.value = _uiState.value.copy(activeConversationId = latest.id)
                    restoreConversationContext(latest.id)
                }
            }
        }
        viewModelScope.launch {
            combine(isListening, isSpeaking, uiState, ServiceStatusBus.wake) { listening, speaking, state, wake ->
                VoiceUiSignal(listening, speaking, state, wake)
            }.collect { signal ->
                val listening = signal.listening
                val speaking = signal.speaking
                val state = signal.state
                val wakePhase = WakeWordPolicy.phaseFor(signal.wake)
                val wakeOrb = WakeWordPolicy.orbStateFor(wakePhase)
                val wakeWordListening = wakePhase == WakeWordPhase.LISTENING &&
                    !listening && !speaking && !state.isGenerating && state.errorBanner == null
                val chatActive = listening || speaking || state.isGenerating || state.errorBanner != null
                val next = OrbStateReducer.resolve(
                    isListening = listening,
                    isSpeaking = speaking,
                    isGenerating = state.isGenerating,
                    hasStreamedOutput = state.streamingBuffer.isNotEmpty(),
                    status = state.statusBanner,
                    hasError = state.errorBanner != null,
                    isWakeWordActive = wakeWordListening,
                    isReasoning = state.isGenerating && state.streamingBuffer.isEmpty() &&
                        !state.statusBanner.contains("Researching", ignoreCase = true),
                    useSpeakingState = true
                )
                // Wake-word phases such as follow-up listening or a recoverable error map to
                // their own orb visuals when the foreground chat is not driving the orb.
                val resolved = if (!chatActive && wakeOrb != null) wakeOrb else next
                val current = OrbStateBus.state.value
                val preserveVision = !chatActive &&
                    (current == OrbVisualState.VISION || current == OrbVisualState.ANALYZING)
                if (!preserveVision) OrbStateBus.setState(resolved)
            }
        }
        viewModelScope.launch {
            rmsLevel.collect { OrbStateBus.setWaveform(it) }
        }
    }

    private data class VoiceUiSignal(
        val listening: Boolean,
        val speaking: Boolean,
        val state: ChatUiState,
        val wake: com.jarvisai.assistant.services.ServiceStatus
    )

    fun selectConversation(conversationId: Long?) {
        _uiState.value = _uiState.value.copy(
            activeConversationId = conversationId,
            errorBanner = null,
            streamingBuffer = ""
        )
        if (conversationId != null) {
            viewModelScope.launch {
                runCatching { restoreConversationContext(conversationId) }
            }
        }
    }

    fun startNewConversation() {
        _uiState.value = _uiState.value.copy(
            activeConversationId = null,
            streamingBuffer = "",
            errorBanner = null
        )
    }

    fun selectAgent(agent: AssistantAgent) {
        _uiState.value = _uiState.value.copy(
            activeAgent = agent,
            statusBanner = "${agent.title} agent ready"
        )
    }

    fun deleteConversation(conversationId: Long) {
        viewModelScope.launch {
            chatRepository.deleteConversation(conversationId)
            if (_uiState.value.activeConversationId == conversationId) {
                _uiState.value = _uiState.value.copy(activeConversationId = null)
            }
        }
    }

    private fun looksActionLike(text: String): Boolean {
        val l = text.lowercase()
        val keywords = listOf(
            "open","launch","turn on","turn off","flashlight","torch","volume","brightness","wifi","bluetooth",
            "settings","camera","youtube","facebook","whatsapp","chrome","gmail","maps","instagram","telegram",
            "click","tap","scroll","swipe","back","home","screenshot","type","search","play","pause",
            "ফ্ল্যাশ","টর্চ","লাইট","খোলো","খুল","ওপেন","চালু","বন্ধ","ভলিউম","আওয়াজ","ব্রাইটনেস","আলো","সেটিংস","ক্যামেরা","ইউটিউব","ফেসবুক","হোয়াটসঅ্যাপ","ক্লিক","ট্যাপ","স্ক্রিন","উপরে","নিচে"
        )
        return keywords.any { l.contains(it) }
    }

    private fun recordOutcome(kind: TurnOutcomeKind, languageCode: String) {
        cognitiveOrchestrator.recordTurnOutcome(kind, languageCode)
    }

    /** Persists real user turn count and context; never a fact count. */
    private suspend fun persistBrainState() {
        runCatching {
            val engine = cognitiveOrchestrator.conversationEngine
            settingsStore.setBrainState(
                BrainStateSnapshot(
                    goal = engine.currentGoal()?.name,
                    facts = engine.snapshotFacts(),
                    turnCount = cognitiveOrchestrator.turnCount(),
                    updatedAt = System.currentTimeMillis()
                ).encode()
            )
        }
    }

    /**
     * Reads saved notes plus only memory facts eligible under the shared
     * approved + enabled + non-expired rule. Used by offline and Termux fallback.
     */
    private suspend fun loadOfflineKnowledgeItems(nowMillis: Long): List<LocalKnowledgeItem> =
        runCatching {
            val savedNotes = productivityRepository.observeNotes().first()
            val eligibleFacts: List<MemoryFact> =
                productivityRepository.getEligibleMemoryFacts(nowMillis)
            savedNotes.map { note ->
                LocalKnowledgeItem("note-${note.id}", note.title, note.content, "Saved note", note.updatedAt)
            } + eligibleFacts.map { fact ->
                val separator = fact.text.indexOf(": ")
                val title = if (separator > 0) fact.text.substring(0, separator) else fact.text
                val content = if (separator > 0) fact.text.substring(separator + 2).trim() else fact.text
                LocalKnowledgeItem("memory-${fact.id}", title, content, "User memory", fact.timestamp)
            }
        }.getOrDefault(emptyList())

    /** Read-only restore of bounded recent context; never writes messages back. */
    private suspend fun restoreConversationContext(conversationId: Long) {
        if (cognitiveOrchestrator.restoredConversationId() == conversationId) return
        val history = chatRepository.getRecentMessages(conversationId, 20)
        cognitiveOrchestrator.restoreRecentConversation(
            conversationId = conversationId,
            messages = history.map { it.role to it.content }
        )
    }

    fun sendUserMessage(rawText: String, speakReply: Boolean = false) {
        val text = rawText.trim()
        // One busy path: no new command, clarification turn or sequence may start
        // while a multi-command sequence is executing.
        if (sequenceRunning) {
            _uiState.value = _uiState.value.copy(
                statusBanner = "A command sequence is running. Stop it before sending another command."
            )
            recordOutcome(TurnOutcomeKind.AUTOMATION, "")
            voiceRecognizer.markProcessingComplete()
            return
        }
        if (text.isEmpty() || _uiState.value.isGenerating) {
            voiceRecognizer.markProcessingComplete()
            return
        }
        // Closes the launch-to-running window: guards are checked and set
        // synchronously on the Main thread before any suspension can occur.
        if (sendInFlight) {
            _uiState.value = _uiState.value.copy(
                statusBanner = "Still processing the previous command. Please wait a moment."
            )
            voiceRecognizer.markProcessingComplete()
            return
        }
        sendInFlight = true

        viewModelScope.launch {
            try {
            val settings = settingsStore.settingsFlow.first()
            val personalization = personalizationStore.current()
            val selectedAgent = _uiState.value.activeAgent
            val effectiveLanguageCode = BengaliIntelligence.effectiveLanguageCode(
                settings.language.code,
                text
            )
            val screenContextModel = com.jarvisai.assistant.automation.ScreenContextProvider.currentModelFor(text)
            val plan = cognitiveBrain.plan(
                input = text,
                agent = selectedAgent,
                internetAvailable = networkAvailability.hasValidatedInternet(),
                languageCode = effectiveLanguageCode,
                screenContext = screenContextModel
            )
            val model = settingsStore.providerModelFlow(settings.activeProvider).first()
            val convId = _uiState.value.activeConversationId ?: chatRepository.createConversation(
                title = text.take(48),
                provider = settings.activeProvider,
                model = model
            )
            _uiState.value = _uiState.value.copy(
                activeConversationId = convId,
                errorBanner = null
            )

            chatRepository.saveMessage(convId, "user", text)
            cognitiveOrchestrator.observeUserTurn(text)
            persistBrainState()
            // R1: never start or continue clarification while a sequence is active.
            if (sequenceRunning) {
                val reply = "A command sequence is running. Stop it before sending another command."
                chatRepository.saveMessage(convId, "assistant", reply, "Device Automation")
                recordOutcome(TurnOutcomeKind.AUTOMATION, effectiveLanguageCode)
                _uiState.value = _uiState.value.copy(statusBanner = reply)
                if (speakReply) voiceOutput.speak(reply)
                return@launch
            }
            // Incomplete sensitive commands (send a message / call) are clarified
            // first; complete commands and ordinary chat fall through unchanged.
            if (handleClarificationTurn(text, convId, speakReply, effectiveLanguageCode)) return@launch

            // S9.1: real Skill turn - discovery, guarded declarative execution,
            // or untrusted prompt context. Never a parallel action executor.
            var skillContext: String? = null
            val registry = skillRegistry
            if (registry != null) {
                // The registry maps rows by reading SKILL.md from disk: never on Main.
                val installedSkills = runCatching {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        registry.observeAll().first()
                    }
                }.getOrDefault(emptyList())
                if (installedSkills.isNotEmpty()) {
                    val decision = com.jarvisai.assistant.domain.cognitive.SkillTurnRouter.decide(
                        requestText = text,
                        installed = installedSkills,
                        parserHandlesRequest = com.jarvisai.assistant.domain.IntentParser.parse(text) != AssistantIntent.None
                    )
                    when (decision) {
                        is com.jarvisai.assistant.domain.cognitive.SkillTurnDecision.UseContext ->
                            skillContext = decision.context
                        is com.jarvisai.assistant.domain.cognitive.SkillTurnDecision.Execute -> {
                            val result = skillExecution?.execute(
                                skillId = decision.skillId,
                                skillVersion = decision.version,
                                tool = decision.tool
                            )
                            when (result) {
                                is com.jarvisai.assistant.domain.cognitive.SkillActionResult.Executed -> {
                                    chatRepository.saveMessage(convId, "assistant", result.message, "Skill · ${decision.skillId}")
                                    cognitiveOrchestrator.observeAssistantReply(result.message)
                                    recordOutcome(TurnOutcomeKind.SKILL, effectiveLanguageCode)
                                    _uiState.value = _uiState.value.copy(statusBanner = result.message)
                                    if (speakReply) voiceOutput.speak(result.message)
                                    return@launch
                                }
                                is com.jarvisai.assistant.domain.cognitive.SkillActionResult.RequiresConfirmation -> {
                                    // Reuse the existing confirmation dialog; never execute here.
                                    val pending = when (val intent = result.intent) {
                                        is AssistantIntent.CallContactConfirm -> PendingSensitiveAction.Call(intent.target)
                                        is AssistantIntent.SendSmsConfirm -> PendingSensitiveAction.Sms(intent.recipient, intent.body)
                                        is AssistantIntent.WhatsAppMessageConfirm -> PendingSensitiveAction.WhatsAppMessage(intent.target, intent.body)
                                        is AssistantIntent.WhatsAppVideoCallConfirm -> PendingSensitiveAction.WhatsAppVideoCall(intent.target)
                                        is AssistantIntent.AccessibilityTapText -> PendingSensitiveAction.AccessibilityTap(intent.target)
                                        is AssistantIntent.AccessibilityTypeText -> PendingSensitiveAction.AccessibilityType(intent.text.take(40), intent.text)
                                        is AssistantIntent.AccessibilityLongPressText -> PendingSensitiveAction.AccessibilityLongPress(intent.target)
                                        is AssistantIntent.EmailConfirm -> PendingSensitiveAction.Email(intent.to, intent.subject, intent.body)
                                        else -> null
                                    }
                                    if (pending != null) {
                                        val reply = "Please confirm the action in JARVIS before I continue."
                                        chatRepository.saveMessage(convId, "assistant", reply, "Skill · ${decision.skillId}")
                                        cognitiveOrchestrator.observeAssistantReply(reply)
                                        recordOutcome(TurnOutcomeKind.SKILL, effectiveLanguageCode)
                                        _uiState.value = _uiState.value.copy(pendingSensitiveAction = pending)
                                        if (speakReply) voiceOutput.speak(reply)
                                        return@launch
                                    }
                                }
                                is com.jarvisai.assistant.domain.cognitive.SkillActionResult.Denied ->
                                    _uiState.value = _uiState.value.copy(statusBanner = result.reason)
                                is com.jarvisai.assistant.domain.cognitive.SkillActionResult.Unsupported ->
                                    _uiState.value = _uiState.value.copy(
                                        statusBanner = "${decision.skillId}: ${result.reason}"
                                    )
                                com.jarvisai.assistant.domain.cognitive.SkillActionResult.Cancelled -> {
                                    recordOutcome(TurnOutcomeKind.CANCELLED, effectiveLanguageCode)
                                    _uiState.value = _uiState.value.copy(statusBanner = "Skill action cancelled")
                                    return@launch
                                }
                                null -> Unit
                            }
                        }
                        com.jarvisai.assistant.domain.cognitive.SkillTurnDecision.None -> Unit
                    }
                }
            }
            // Conservative memory suggestions are only proposed; nothing is saved without user confirmation.
            // Automatic inference is screened so secrets (OTP, passwords, keys, card numbers)
            // are never proposed for durable storage.
            if (settings.memoryEnabled) {
                val candidates = com.jarvisai.assistant.domain.brain.MemoryEngine.screenCandidates(
                    sourceMessage = text,
                    candidates = cognitiveBrain.memoryInferenceEngine.inferCandidates(text, System.currentTimeMillis())
                )
                if (candidates.isNotEmpty()) {
                    val existing = _pendingMemoryCandidates.value
                    _pendingMemoryCandidates.value = existing + candidates.filter { candidate ->
                        existing.none { it.key == candidate.key && it.value == candidate.value }
                    }
                }
            }

            // Explicit command chains are validated as a whole, then executed step by step.
            // Repeated actions are intentional ("volume up" twice = two steps);
            // replay protection is the single-run guard below, not semantic dedupe.
            val commandSequence = (plan as? CognitivePlan.LocalActions)?.actions.orEmpty()
            if (commandSequence.size > 1) {
                if (!DeviceActionPolicy.allowsChain(commandSequence)) {
                    val reply = "This sequence places a sensitive action before its last step. I stopped without running it. Send that action separately."
                    chatRepository.saveMessage(convId, "assistant", reply, "Device Automation")
                    recordOutcome(TurnOutcomeKind.AUTOMATION, effectiveLanguageCode)
                    _uiState.value = _uiState.value.copy(statusBanner = reply)
                    if (speakReply) voiceOutput.speak(reply)
                    else voiceRecognizer.markProcessingComplete()
                    return@launch
                }
                if (sequenceRunning) {
                    val reply = "A command sequence is already running. Stop it before starting another."
                    chatRepository.saveMessage(convId, "assistant", reply, "Device Automation")
                    recordOutcome(TurnOutcomeKind.AUTOMATION, effectiveLanguageCode)
                    _uiState.value = _uiState.value.copy(statusBanner = reply)
                    if (speakReply) voiceOutput.speak(reply)
                    else voiceRecognizer.markProcessingComplete()
                    return@launch
                }

                sequenceRunning = true
                sequenceCancelled = false
                val completed = mutableListOf<String>()
                try {
                    for ((index, action) in commandSequence.withIndex()) {
                        if (sequenceCancelled) {
                            val pendingCount = commandSequence.size - index
                            val reply = buildString {
                                append("Stopped by user.")
                                if (completed.isNotEmpty()) append(" Done: ${completed.joinToString("; ")}.")
                                append(" Not run: $pendingCount step(s).")
                            }
                            chatRepository.saveMessage(convId, "assistant", reply, "Device Automation")
                            recordOutcome(TurnOutcomeKind.CANCELLED, effectiveLanguageCode)
                            _uiState.value = _uiState.value.copy(statusBanner = "Stopped by user")
                            if (speakReply) voiceOutput.speak(reply)
                            return@launch
                        }
                        _uiState.value = _uiState.value.copy(
                            statusBanner = "Step ${index + 1} of ${commandSequence.size}: working…"
                        )
                        if (action is AssistantIntent.SaveNote) {
                            productivityRepository.saveNote("Voice Note", action.content)
                            completed += "saved note"
                            continue
                        }
                        if (action is AssistantIntent.OpenOcrScanner || action is AssistantIntent.OpenQrScanner) {
                            val scanner = if (action is AssistantIntent.OpenQrScanner) "qr" else "ocr"
                            _uiState.value = _uiState.value.copy(navigationTrigger = scanner)
                            // The sequence ends here because the scanner takes over the UI.
                            // Never report the whole sequence as completed.
                            val notRun = commandSequence.size - index - 1
                            val reply = buildString {
                                append("Opened the $scanner scanner.")
                                if (completed.isNotEmpty()) append(" Done: ${completed.joinToString("; ")}.")
                                append(
                                    if (notRun > 0) " $notRun step(s) after it were not run."
                                    else " No steps remain."
                                )
                            }
                            chatRepository.saveMessage(convId, "assistant", reply, "Device Automation")
                            recordOutcome(TurnOutcomeKind.AUTOMATION, effectiveLanguageCode)
                            _uiState.value = _uiState.value.copy(statusBanner = "Scanner opened")
                            if (speakReply) voiceOutput.speak(reply)
                            return@launch
                        }

                        val outcome = automationManager.execute(action)
                        if (outcome.pendingConfirmation != null || outcome.disambiguation != null) {
                            val pendingCount = commandSequence.size - index - 1
                            val reply = buildString {
                                append(if (outcome.disambiguation != null) "Step ${index + 1} needs contact selection." else "Step ${index + 1} needs your confirmation. Review the details to continue.")
                                if (completed.isNotEmpty()) append(" Done: ${completed.joinToString("; ")}.")
                                if (pendingCount > 0) append(" $pendingCount step(s) after it are paused.")
                            }
                            chatRepository.saveMessage(convId, "assistant", reply, "Device Automation")
                            recordOutcome(TurnOutcomeKind.AUTOMATION, effectiveLanguageCode)
                            _uiState.value = _uiState.value.copy(
                                statusBanner = reply,
                                pendingSensitiveAction = outcome.pendingConfirmation,
                                pendingDisambiguation = outcome.disambiguation
                            )
                            if (speakReply) voiceOutput.speak(reply)
                            return@launch
                        }
                        if (!outcome.success) {
                            val pendingCount = commandSequence.size - index - 1
                            val reply = buildString {
                                append("Stopped at step ${index + 1}: ${outcome.message}")
                                if (completed.isNotEmpty()) append(" Done: ${completed.joinToString("; ")}.")
                                if (pendingCount > 0) append(" $pendingCount step(s) not run.")
                            }
                            chatRepository.saveMessage(convId, "assistant", reply, "Device Automation")
                            recordOutcome(TurnOutcomeKind.AUTOMATION, effectiveLanguageCode)
                            _uiState.value = _uiState.value.copy(statusBanner = reply)
                            if (speakReply) voiceOutput.speak(reply)
                            return@launch
                        }
                        completed += outcome.message
                    }
                    val reply = "Completed ${completed.size} steps: ${completed.joinToString("; ")}"
                    chatRepository.saveMessage(convId, "assistant", reply, "Device Automation")
                    recordOutcome(TurnOutcomeKind.AUTOMATION, effectiveLanguageCode)
                    _uiState.value = _uiState.value.copy(statusBanner = "Task complete")
                    if (speakReply) voiceOutput.speak(reply)
                    return@launch
                } finally {
                    sequenceRunning = false
                    sequenceCancelled = false
                }
            }

            // 1. Check allowlisted local device actions first (never triggers arbitrary LLM execution)
            val intent = (plan as? CognitivePlan.LocalActions)?.actions?.singleOrNull()
                ?: AssistantIntent.None
            if (intent != AssistantIntent.None) {
                if (intent is AssistantIntent.SaveNote) {
                    productivityRepository.saveNote("Voice Note", intent.content)
                    val reply = PersonalizationReply.decorate(
                        "Saved your note: \"${intent.content}\"",
                        personalization,
                        effectiveLanguageCode
                    )
                    chatRepository.saveMessage(convId, "assistant", reply, "Local Engine")
                    recordOutcome(TurnOutcomeKind.AUTOMATION, effectiveLanguageCode)
                    if (speakReply) voiceOutput.speak(reply)
                    return@launch
                }
                if (intent == AssistantIntent.OpenOcrScanner) {
                    recordOutcome(TurnOutcomeKind.AUTOMATION, effectiveLanguageCode)
                    _uiState.value = _uiState.value.copy(navigationTrigger = "ocr")
                    voiceRecognizer.markProcessingComplete()
                    return@launch
                }
                if (intent == AssistantIntent.OpenQrScanner) {
                    recordOutcome(TurnOutcomeKind.AUTOMATION, effectiveLanguageCode)
                    _uiState.value = _uiState.value.copy(navigationTrigger = "qr")
                    voiceRecognizer.markProcessingComplete()
                    return@launch
                }

                val outcome = automationManager.execute(intent)
                val reply = PersonalizationReply.decorate(
                    outcome.message,
                    personalization,
                    effectiveLanguageCode
                )
                chatRepository.saveMessage(convId, "assistant", reply, "Device Automation")
                recordOutcome(TurnOutcomeKind.AUTOMATION, effectiveLanguageCode)
                _uiState.value = _uiState.value.copy(
                    statusBanner = outcome.message,
                    pendingSensitiveAction = outcome.pendingConfirmation,
                    pendingDisambiguation = outcome.disambiguation
                )
                if (speakReply) voiceOutput.speak(reply)
                return@launch
            }

            if (plan is CognitivePlan.OfflineReply) {
                val now = System.currentTimeMillis()
                val knowledgeItems = loadOfflineKnowledgeItems(now)
                val enrichedReply = cognitiveOrchestrator.enrichOfflineReply(
                    baseMessage = plan.message,
                    userText = text,
                    languageCode = effectiveLanguageCode,
                    knowledgeItems = knowledgeItems,
                    nowMillis = now
                )
                val contextTurns = cognitiveOrchestrator.conversationEngine.contextTurns()
                val personaReply = com.jarvisai.assistant.domain.cognitive.PersonaEngine.shapeOfflineReply(
                    reply = enrichedReply,
                    emotion = com.jarvisai.assistant.domain.cognitive.EmotionEngine
                        .assessWithContext(text, contextTurns),
                    languageCode = effectiveLanguageCode,
                    variantSeed = contextTurns.size
                )
                cognitiveOrchestrator.observeAssistantReply(personaReply)
                chatRepository.saveMessage(convId, "assistant", personaReply, "Offline Brain")
                recordOutcome(TurnOutcomeKind.FALLBACK_REPLY, effectiveLanguageCode)
                _uiState.value = _uiState.value.copy(statusBanner = "Offline mode")
                if (speakReply) voiceOutput.speak(personaReply) else voiceRecognizer.markProcessingComplete()
                return@launch
            }

            // Explicit research commands retain their compact, source-first response.
            if (plan is CognitivePlan.Research && selectedAgent != AssistantAgent.RESEARCH) {
                _uiState.value = _uiState.value.copy(isGenerating = true, statusBanner = "Researching web...")
                val res = webResearchClient.search(plan.query)
                val rawReply = res.fold(
                    onSuccess = { "${it.sourceTitle}: ${it.summary}\n\nSource: ${it.sourceUrl}" },
                    onFailure = { "Web research failed: ${it.message}" }
                )
                val reply = PersonalizationReply.decorate(rawReply, personalization, effectiveLanguageCode)
                chatRepository.saveMessage(convId, "assistant", reply, "Web Research")
                cognitiveOrchestrator.observeAssistantReply(reply)
                recordOutcome(TurnOutcomeKind.RESEARCH, effectiveLanguageCode)
                _uiState.value = _uiState.value.copy(isGenerating = false, statusBanner = "Research complete")
                if (speakReply) voiceOutput.speak(reply.substringBefore("\n\nSource:"))
                return@launch
            }

            // 3. AI tool-calling for action-like commands when local parser didn't match.
            val localParsed = com.jarvisai.assistant.domain.IntentParser.parse(text)
            val actionLike = localParsed is com.jarvisai.assistant.domain.AssistantIntent.None && looksActionLike(text)
            if (actionLike && toolCallingActionService != null && selectedAgent != AssistantAgent.RESEARCH) {
                _uiState.value = _uiState.value.copy(isGenerating = true, streamingBuffer = "", statusBanner = "TOOL_REQUESTED • understanding command...")
                val toolSystemPrompt = "You are JARVIS, an Android assistant. Convert the user request into safe tool calls when an Android action is needed. " +
                    "Use only provided tools. Never claim success before tool result. Never perform sensitive actions (calls, SMS, WhatsApp send, payments, delete, buy). " +
                    "If action is unsupported/ambiguous, use answer_user with a short clear Bengali/English explanation."
                val historyPairs = runCatching {
                    chatRepository.getRecentMessages(convId, 10).map { it.role to it.content }
                }.getOrDefault(emptyList())
                val toolResult = runCatching { toolCallingActionService.tryHandle(text, toolSystemPrompt, historyPairs) }.getOrNull()
                if (toolResult != null && toolResult.handled && toolResult.reply.isNotBlank()) {
                    val finalReply = PersonalizationReply.decorate(toolResult.reply, personalization, effectiveLanguageCode)
                    com.jarvisai.assistant.services.FloatingOrbTranscriptStore.setAssistantText(finalReply)
                    chatRepository.saveMessage(convId, "assistant", finalReply, toolResult.sourceProviderName ?: "Tool Action")
                    cognitiveOrchestrator.observeAssistantReply(finalReply)
                    recordOutcome(TurnOutcomeKind.AUTOMATION, effectiveLanguageCode)
                    _uiState.value = _uiState.value.copy(isGenerating = false, streamingBuffer = "", statusBanner = if (toolResult.toolExecuted) "COMPLETED" else "Ready")
                    if (speakReply) voiceOutput.speak(finalReply) else voiceRecognizer.markProcessingComplete()
                    return@launch
                }
                // fall through to normal streaming if tool calling unsupported/no tool call
            }

            // 3b. Stream from configured AI provider
            streamJob?.cancel()
            generationCancelRequested = false
            _uiState.value = _uiState.value.copy(
                isGenerating = true,
                streamingBuffer = "",
                statusBanner = if (selectedAgent == AssistantAgent.RESEARCH) "Researching web..." else "${selectedAgent.title} agent • ${settings.activeProvider.displayName} thinking..."
            )

            val accumulated = StringBuilder()
            val streamOutcomeKind = if (selectedAgent == AssistantAgent.RESEARCH) {
                TurnOutcomeKind.RESEARCH
            } else {
                TurnOutcomeKind.STREAMED_REPLY
            }
            streamJob = viewModelScope.launch {
                var assistantPersisted = false
                var streamOutcomeRecorded = false
                var actualProviderName: String? = null
                var actualModel: String? = null
                fun actualAttribution(): String? = actualProviderName?.let { name ->
                    val model = actualModel?.takeIf { it.isNotBlank() }
                    if (model != null) "$name · $model" else name
                }
                fun recordStreamOutcome(kind: TurnOutcomeKind) {
                    if (streamOutcomeRecorded) return
                    streamOutcomeRecorded = true
                    recordOutcome(kind, effectiveLanguageCode)
                }
                suspend fun saveAssistantOnce(content: String, providerName: String?) {
                    withContext(NonCancellable) {
                        if (assistantPersisted) return@withContext
                        assistantPersisted = true
                        chatRepository.saveMessage(convId, "assistant", content, providerName)
                        cognitiveOrchestrator.observeAssistantReply(content)
                    }
                }
                fun interruptedPartial(): String =
                    accumulated.toString().trimEnd() + INTERRUPTED_MARKER

                try {
                    val researchContext = if (selectedAgent == AssistantAgent.RESEARCH) {
                        webResearchClient.search(text.removePrefix("research ").removePrefix("search web ").trim()).fold(
                            onSuccess = { result -> "${result.sourceTitle}\n${result.summary.take(3500)}\nSource: ${result.sourceUrl}" },
                            onFailure = { "Live web search unavailable: ${it.message}. State that no live results were retrieved." }
                        )
                    } else null
                    val screenContext = com.jarvisai.assistant.automation.ScreenContextProvider.currentContextFor(text)
                    chatRepository.sendPromptStreaming(convId, text, selectedAgent, researchContext, skillContext = skillContext, screenContext = screenContext).collect { chunk ->
                        when (chunk) {
                            is StreamChunk.SourceSelected -> {
                                actualProviderName = chunk.providerName
                                actualModel = chunk.model
                            }
                            is StreamChunk.Token -> {
                                accumulated.append(chunk.text)
                                _uiState.value = _uiState.value.copy(
                                    streamingBuffer = accumulated.toString(),
                                    statusBanner = "Response streaming"
                                )
                            }
                            StreamChunk.Completed -> {
                                if (!assistantPersisted) {
                                    val finalReply = PersonalizationReply.decorate(
                                        accumulated.toString().ifBlank { "No response received." },
                                        personalization,
                                        effectiveLanguageCode
                                    )
                                    // Attribute to the actual responding provider/model (never the configured active provider).
                                    val attribution = actualProviderName?.let { name ->
                                        val model = actualModel?.takeIf { it.isNotBlank() }
                                        if (model != null) "$name · $model" else name
                                    }
                                    com.jarvisai.assistant.services.FloatingOrbTranscriptStore.setAssistantText(finalReply)
                                    saveAssistantOnce(finalReply, attribution)
                                    recordStreamOutcome(streamOutcomeKind)
                                    _uiState.value = _uiState.value.copy(
                                        isGenerating = false,
                                        streamingBuffer = "",
                                        statusBanner = "Ready"
                                    )
                                    if (speakReply) {
                                        // Keeps the PROCESSING voice turn until TTS claims SPEAKING and
                                        // finishes, so wake-word monitoring cannot grab the microphone.
                                        voiceOutput.speak(finalReply)
                                    } else {
                                        voiceRecognizer.markProcessingComplete()
                                    }
                                }
                            }
                            is StreamChunk.Failure -> {
                                val partialText = accumulated.toString()
                                if (chunk.kind == ProviderFailureKind.CANCELLED) {
                                    if (partialText.isNotBlank()) {
                                        saveAssistantOnce(interruptedPartial(), actualAttribution())
                                    }
                                    recordStreamOutcome(TurnOutcomeKind.CANCELLED)
                                    _uiState.value = _uiState.value.copy(
                                        isGenerating = false,
                                        streamingBuffer = "",
                                        errorBanner = null,
                                        statusBanner = if (partialText.isNotBlank()) {
                                            "Generation stopped · partial response saved"
                                        } else {
                                            "Generation stopped"
                                        }
                                    )
                                    voiceRecognizer.markProcessingComplete()
                                } else if (partialText.isNotBlank()) {
                                    // Never discard tokens already streamed to the user.
                                    saveAssistantOnce(interruptedPartial(), actualAttribution())
                                    recordStreamOutcome(TurnOutcomeKind.INTERRUPTED)
                                    _uiState.value = _uiState.value.copy(
                                        isGenerating = false,
                                        streamingBuffer = "",
                                        errorBanner = chunk.message,
                                        statusBanner = "Interrupted · response incomplete"
                                    )
                                    voiceRecognizer.markProcessingComplete()
                                } else {
                                    val termuxUnavailable = settings.activeProvider == AiProviderType.TERMUX_LOCAL &&
                                        com.jarvisai.assistant.domain.termux.TermuxModelFailure.fromMessage(chunk.message)
                                            .let { it == com.jarvisai.assistant.domain.termux.TermuxModelFailure.UNAVAILABLE || it == com.jarvisai.assistant.domain.termux.TermuxModelFailure.TIMEOUT || it == com.jarvisai.assistant.domain.termux.TermuxModelFailure.SERVER_ERROR }
                                    if (termuxUnavailable) {
                                        val now = System.currentTimeMillis()
                                        val knowledgeItems = loadOfflineKnowledgeItems(now)
                                        val fallback = cognitiveOrchestrator.enrichOfflineReply(
                                            baseMessage = "Local Termux server is unavailable. Using local intelligence instead.",
                                            userText = text,
                                            languageCode = effectiveLanguageCode,
                                            knowledgeItems = knowledgeItems,
                                            nowMillis = now
                                        )
                                        saveAssistantOnce(fallback, "Local Brain (Termux fallback)")
                                        recordStreamOutcome(TurnOutcomeKind.FALLBACK_REPLY)
                                        _uiState.value = _uiState.value.copy(
                                            isGenerating = false,
                                            streamingBuffer = "",
                                            errorBanner = null,
                                            statusBanner = "Termux unavailable · local fallback"
                                        )
                                        if (speakReply) voiceOutput.speak(fallback) else voiceRecognizer.markProcessingComplete()
                                    } else {
                                        recordStreamOutcome(TurnOutcomeKind.PROVIDER_FAILURE)
                                        _uiState.value = _uiState.value.copy(
                                            isGenerating = false,
                                            streamingBuffer = "",
                                            errorBanner = chunk.message,
                                            statusBanner = "Error"
                                        )
                                        voiceRecognizer.markProcessingComplete()
                                    }
                                }
                            }
                        }
                    }
                } catch (cancel: CancellationException) {
                    val partialText = accumulated.toString()
                    if (generationCancelRequested) {
                        if (partialText.isNotBlank() && !assistantPersisted) {
                            saveAssistantOnce(interruptedPartial(), actualAttribution())
                        }
                        withContext(NonCancellable) {
                            recordStreamOutcome(TurnOutcomeKind.CANCELLED)
                            _uiState.value = _uiState.value.copy(
                                isGenerating = false,
                                streamingBuffer = "",
                                errorBanner = null,
                                statusBanner = if (partialText.isNotBlank()) {
                                    "Generation stopped · partial response saved"
                                } else {
                                    "Generation stopped"
                                }
                            )
                            voiceRecognizer.markProcessingComplete()
                        }
                    } else {
                        if (partialText.isNotBlank() && !assistantPersisted) {
                            // Non-user teardown still preserves generated output instead of losing it.
                            saveAssistantOnce(interruptedPartial(), actualAttribution())
                        }
                        recordStreamOutcome(
                            if (partialText.isNotBlank()) TurnOutcomeKind.INTERRUPTED else TurnOutcomeKind.CANCELLED
                        )
                    }
                    throw cancel
                } catch (err: Exception) {
                    val partialText = accumulated.toString()
                    if (partialText.isNotBlank() && !assistantPersisted) {
                        saveAssistantOnce(interruptedPartial(), actualAttribution())
                    }
                    withContext(NonCancellable) {
                        recordStreamOutcome(
                            if (partialText.isNotBlank()) TurnOutcomeKind.INTERRUPTED else TurnOutcomeKind.PROVIDER_FAILURE
                        )
                        _uiState.value = _uiState.value.copy(
                            isGenerating = false,
                            streamingBuffer = "",
                            errorBanner = err.message ?: "Response stream failed",
                            statusBanner = if (partialText.isNotBlank()) "Interrupted · response incomplete" else "Error"
                        )
                        voiceRecognizer.markProcessingComplete()
                    }
                } finally {
                    if (!streamOutcomeRecorded) {
                        recordStreamOutcome(
                            if (accumulated.isNotEmpty()) TurnOutcomeKind.INTERRUPTED else TurnOutcomeKind.PROVIDER_FAILURE
                        )
                    }
                    generationCancelRequested = false
                    streamJob = null
                    if (_uiState.value.isGenerating) {
                        _uiState.value = _uiState.value.copy(
                            isGenerating = false,
                            streamingBuffer = ""
                        )
                    }
                }
            }
            } catch (err: kotlinx.coroutines.CancellationException) {
                // Coroutine cancellation must propagate, never be swallowed as an error.
                recordOutcome(TurnOutcomeKind.CANCELLED, "")
                throw err
            } catch (err: Exception) {
                recordOutcome(TurnOutcomeKind.PROVIDER_FAILURE, "")
                _uiState.value = _uiState.value.copy(
                    isGenerating = false,
                    streamingBuffer = "",
                    errorBanner = err.message ?: "Request failed",
                    statusBanner = "Error"
                )
                voiceRecognizer.markProcessingComplete()
            } finally {
                // Released on success, error, cancellation and every early return.
                sendInFlight = false
            }
        }
    }

    fun startVoiceCapture(autoSendAndSpeak: Boolean = true) {
        viewModelScope.launch {
            val lang = settingsStore.settingsFlow.first().language
            _uiState.value = _uiState.value.copy(
                statusBanner = "Listening (${lang.displayName})...",
                errorBanner = null
            )
            // A user-initiated mic tap interrupts current speech (barge-in) before listening.
            voiceOutput.interruptByUser()
            voiceRecognizer.startListening(
                language = lang,
                onFinalResult = { transcript ->
                    _uiState.value = _uiState.value.copy(statusBanner = "Heard: $transcript")
                    if (autoSendAndSpeak) {
                        sendUserMessage(transcript, speakReply = true)
                    } else {
                        voiceRecognizer.markProcessingComplete()
                    }
                },
                onError = { msg ->
                    _uiState.value = _uiState.value.copy(statusBanner = msg, errorBanner = msg)
                },
                owner = MicOwner.CHAT
            )
        }
    }

    fun stopVoiceCapture() = voiceRecognizer.stopListening(MicOwner.CHAT)
    fun stopSpeaking() = voiceOutput.interruptByUser()

    /**
     * Stops only the active model generation. This is deliberately separate from
     * Stop Speaking (TTS interruption) and never counts as a provider failure.
     */
    fun cancelGeneration() {
        if (streamJob?.isActive == true) {
            generationCancelRequested = true
            streamJob?.cancel(CancellationException("Generation cancelled by user"))
        } else if (_uiState.value.isGenerating) {
            recordOutcome(TurnOutcomeKind.CANCELLED, "")
            _uiState.value = _uiState.value.copy(
                isGenerating = false,
                streamingBuffer = "",
                statusBanner = "Generation stopped"
            )
        }
    }

    /** Stops the running multi-command sequence after the current step. */
    fun stopSequence() {
        // Idle call must not interrupt unrelated speech output.
        if (!sequenceRunning) return
        sequenceCancelled = true
        voiceOutput.interruptByUser()
    }

    fun confirmSensitiveAction() {
        val pending = _uiState.value.pendingSensitiveAction ?: return
        val outcome = automationManager.confirmPendingAction(pending)
        _uiState.value = _uiState.value.copy(
            pendingSensitiveAction = null,
            statusBanner = outcome.message
        )
    }

    fun dismissSensitiveAction() {
        _uiState.value.pendingSensitiveAction?.let { automationManager.recordSensitiveCancellation(it) }
        _uiState.value = _uiState.value.copy(
            pendingSensitiveAction = null,
            statusBanner = "Sensitive action cancelled by user."
        )
    }

    fun selectDisambiguationCandidate(candidate: com.jarvisai.assistant.automation.ContactCandidate) {
        val request = _uiState.value.pendingDisambiguation ?: return
        val outcome = automationManager.createPendingActionFromDisambiguation(request, candidate)
        _uiState.value = _uiState.value.copy(
            pendingDisambiguation = null,
            pendingSensitiveAction = outcome.pendingConfirmation,
            statusBanner = outcome.message
        )
    }

    fun dismissDisambiguation() {
        _uiState.value = _uiState.value.copy(
            pendingDisambiguation = null,
            statusBanner = "Contact selection cancelled."
        )
    }

    fun requestWhatsAppMessageConfirmation(target: String, body: String) {
        val safeTarget = target.trim().take(160)
        val safeBody = body.trim().take(1000)
        if (safeTarget.isBlank() || safeBody.isBlank()) return
        val action = PendingSensitiveAction.WhatsAppMessage(safeTarget, safeBody)
        automationManager.registerPendingConfirmation(action)
        automationManager.recordSensitiveRequest(action)
        _uiState.value = _uiState.value.copy(
            statusBanner = "Review the WhatsApp recipient and message.",
            pendingSensitiveAction = action
        )
    }

    fun requestSensitiveActionConfirmation(kind: String, target: String, body: String) {
        val safeTarget = target.trim().take(160)
        val safeBody = body.trim().take(1000)
        if (safeTarget.isBlank()) return
        val action = when (kind.trim().lowercase()) {
            MainActivity.PENDING_ACTION_CALL -> PendingSensitiveAction.Call(safeTarget)
            MainActivity.PENDING_ACTION_SMS -> {
                if (safeBody.isBlank()) return
                PendingSensitiveAction.Sms(safeTarget, safeBody)
            }
            MainActivity.PENDING_ACTION_WHATSAPP_CALL -> PendingSensitiveAction.WhatsAppVideoCall(safeTarget)
            MainActivity.PENDING_ACTION_WHATSAPP_MESSAGE -> {
                if (safeBody.isBlank()) return
                PendingSensitiveAction.WhatsAppMessage(safeTarget, safeBody)
            }
            else -> null
        } ?: return
        automationManager.registerPendingConfirmation(action)
        automationManager.recordSensitiveRequest(action)
        _uiState.value = _uiState.value.copy(
            statusBanner = "Review and confirm the requested action.",
            pendingSensitiveAction = action
        )
    }

    fun confirmMemoryCandidate(candidate: MemoryCandidate) {
        viewModelScope.launch {
            val settings = settingsStore.settingsFlow.first()
            val expiresAt = MemoryRetention.expiryFor(System.currentTimeMillis(), settings.memoryRetentionDays)
            productivityRepository.saveMemoryFact(
                key = candidate.key,
                value = candidate.value,
                source = candidate.source,
                confidence = candidate.confidence,
                expiresAt = expiresAt
            )
            _pendingMemoryCandidates.value = _pendingMemoryCandidates.value.filterNot { it == candidate }
            _uiState.value = _uiState.value.copy(statusBanner = "Saved to memory: ${candidate.key}")
        }
    }

    fun dismissMemoryCandidate(candidate: MemoryCandidate) {
        _pendingMemoryCandidates.value = _pendingMemoryCandidates.value.filterNot { it == candidate }
        _uiState.value = _uiState.value.copy(statusBanner = "Memory suggestion dismissed.")
    }

    fun clearNavigationTrigger() {
        _uiState.value = _uiState.value.copy(navigationTrigger = null)
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(errorBanner = null)
        voiceRecognizer.clearError()
    }

    /** Releases foreground microphone/speech when the app leaves the foreground. */
    fun handleAppBackground() {
        com.jarvisai.assistant.services.LifecycleDiagnostics.record(
            "ChatViewModel",
            "release foreground mic/TTS (CHAT,VISION)"
        )
        voiceRecognizer.stopListening(MicOwner.CHAT)
        voiceRecognizer.stopListening(MicOwner.VISION)
        voiceOutput.interruptByUser()
        // Report the real wake-word service/mic state: the activity background path must
        // only release CHAT/VISION foreground sessions, never the WAKE_WORD service session.
        val wakeStatus = ServiceStatusBus.wake.value
        val mic = voiceRecognizer.session.value
        com.jarvisai.assistant.services.LifecycleDiagnostics.record(
            "ChatViewModel",
            "activity background: wake service state=${wakeStatus.state}, wake mic owner=${mic.owner}"
        )
    }

    /**
     * Feeds one turn to the clarification engine. Returns true when the turn was
     * consumed by clarification (question or draft), false to continue normally.
     */
    private suspend fun handleClarificationTurn(
        text: String,
        convId: Long,
        speakReply: Boolean,
        languageCode: String
    ): Boolean {
        val hasPending = clarificationEngine.current() != null
        if (!hasPending) {
            // Never start a second clarification while a confirmation is waiting.
            if (_uiState.value.pendingSensitiveAction != null) return false
            val kind = com.jarvisai.assistant.domain.cognitive.ClarificationEngine
                .detectIncompleteCommand(text) ?: return false
            // Complete commands are handled by the real parser, not clarification.
            if (com.jarvisai.assistant.domain.IntentParser.parse(text) != com.jarvisai.assistant.domain.AssistantIntent.None) {
                return false
            }
            respondToClarification(
                clarificationEngine.start(kind, languageCode),
                convId,
                speakReply,
                languageCode
            )
            return true
        }
        // A brand-new real command abandons the pending question instead of
        // being mistaken for a recipient or message body.
        if (com.jarvisai.assistant.domain.IntentParser.parse(text) != com.jarvisai.assistant.domain.AssistantIntent.None) {
            clarificationEngine.cancel()
            return false
        }
        respondToClarification(
            clarificationEngine.onAnswer(text),
            convId,
            speakReply,
            languageCode
        )
        return true
    }

    private suspend fun respondToClarification(
        result: com.jarvisai.assistant.domain.cognitive.ClarificationResult,
        convId: Long,
        speakReply: Boolean,
        languageCode: String
    ) {
        var message: String
        var pendingAction: PendingSensitiveAction? = null
        when (result) {
            is com.jarvisai.assistant.domain.cognitive.ClarificationResult.NeedsSlot ->
                message = result.question
            is com.jarvisai.assistant.domain.cognitive.ClarificationResult.ReadyForConfirmation -> {
                message = result.summary
                pendingAction = when (result.pending.kind) {
                    com.jarvisai.assistant.domain.cognitive.PendingCommandKind.CALL ->
                        result.pending.recipient?.let { PendingSensitiveAction.Call(it) }
                    com.jarvisai.assistant.domain.cognitive.PendingCommandKind.SMS ->
                        result.pending.recipient?.let { recipient ->
                            PendingSensitiveAction.Sms(recipient, result.pending.body.orEmpty())
                        }
                    com.jarvisai.assistant.domain.cognitive.PendingCommandKind.WHATSAPP_MESSAGE ->
                        result.pending.recipient?.let { recipient ->
                            PendingSensitiveAction.WhatsAppMessage(recipient, result.pending.body.orEmpty())
                        }
                    com.jarvisai.assistant.domain.cognitive.PendingCommandKind.OPEN_APP -> null
                    com.jarvisai.assistant.domain.cognitive.PendingCommandKind.NAVIGATE -> null
                }
                // The confirmation dialog's ID lifecycle must know this action,
                // otherwise confirming it would be rejected as an unknown ID.
                pendingAction?.let { pending ->
                    automationManager.registerPendingConfirmation(pending)
                    automationManager.recordSensitiveRequest(pending)
                }
                if (result.pending.kind == com.jarvisai.assistant.domain.cognitive.PendingCommandKind.NAVIGATE) {
                    val destination = result.pending.recipient?.trim().orEmpty()
                    if (destination.isNotBlank()) {
                        val outcome = automationManager.execute(
                            com.jarvisai.assistant.domain.AssistantIntent.NavigateTo(destination)
                        )
                        message = outcome.message
                    }
                }
                // Hand off to the confirmation dialog; the engine must not keep
                // the completed command as if it were still waiting for an answer.
                clarificationEngine.reset()
            }
            is com.jarvisai.assistant.domain.cognitive.ClarificationResult.Cancelled -> message = result.message
            is com.jarvisai.assistant.domain.cognitive.ClarificationResult.Expired -> message = result.message
            is com.jarvisai.assistant.domain.cognitive.ClarificationResult.Rejected -> message = result.reason
        }
        chatRepository.saveMessage(convId, "assistant", message, "Clarification")
        cognitiveOrchestrator.observeAssistantReply(message)
        recordOutcome(TurnOutcomeKind.CLARIFICATION, languageCode)
        if (pendingAction != null) {
            _uiState.value = _uiState.value.copy(pendingSensitiveAction = pendingAction)
        }
        if (speakReply) {
            voiceOutput.speak(message)
        } else {
            voiceRecognizer.markProcessingComplete()
        }
    }

    override fun onCleared() {
        handleAppBackground()
        super.onCleared()
    }

    private companion object {
        /** Persisted marker for a partial response kept after cancel or provider failure. */
        const val INTERRUPTED_MARKER = "\n\n[Interrupted]"
    }
}

data class ProviderUiItem(
    val type: AiProviderType,
    val model: String,
    val customEndpoint: String,
    val hasApiKey: Boolean
)

class SettingsViewModel(
    private val settingsStore: AppSettingsStore,
    private val secretStore: SecretStore,
    private val llmChatClient: LlmChatClient,
    private val elevenLabsClient: ElevenLabsClient,
    private val voiceOutput: VoiceOutputEngine,
    private val productivityRepository: ProductivityRepository,
    private val personalizationStore: PersonalizationStore
) : ViewModel() {

    val settings: StateFlow<JarvisSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), JarvisSettings())

    val personalization: StateFlow<PersonalizationSettings> = personalizationStore.settings
    val personality: StateFlow<PersonalityProfile> = personalizationStore.personality

    val voiceStatus: StateFlow<VoiceStatusSnapshot> = voiceOutput.voiceStatus
    val availableVoices: StateFlow<List<TtsVoiceOption>> = voiceOutput.availableVoices
    val voiceSession: StateFlow<VoiceSessionSnapshot> = voiceOutput.session

    init {
        viewModelScope.launch {
            settings.collect { OrbStateBus.setLowPower(it.lowPowerMode) }
        }
    }

    val voiceProfiles: StateFlow<List<VoiceProfileEntity>> =
        productivityRepository.observeVoiceProfiles()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _providerRefreshTick = MutableStateFlow(0)

    val providerConfigs: StateFlow<List<ProviderUiItem>> = combine(
        settingsStore.settingsFlow,
        _providerRefreshTick
    ) { _, _ ->
        AiProviderType.entries.map { type ->
            ProviderUiItem(
                type = type,
                model = settingsStore.providerModelFlow(type).first(),
                customEndpoint = settingsStore.providerEndpointFlow(type).first(),
                hasApiKey = secretStore.hasSecret(SecretStore.providerSlot(type.id))
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _remoteModels = MutableStateFlow<List<String>>(emptyList())
    val remoteModels: StateFlow<List<String>> = _remoteModels.asStateFlow()

    val termuxModels: StateFlow<List<String>> = settingsStore.termuxModelsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _remoteVoices = MutableStateFlow<List<ElevenLabsRemoteVoice>>(emptyList())
    val remoteVoices: StateFlow<List<ElevenLabsRemoteVoice>> = _remoteVoices.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    fun completeOnboarding() {
        viewModelScope.launch { settingsStore.setOnboardingCompleted(true) }
    }

    fun selectProvider(provider: AiProviderType) {
        viewModelScope.launch {
            settingsStore.setActiveProvider(provider)
            _remoteModels.value = emptyList()
        }
    }

    fun updateProviderModel(provider: AiProviderType, model: String) {
        viewModelScope.launch { settingsStore.setProviderModel(provider, model) }
    }

    fun updateProviderEndpoint(provider: AiProviderType, endpoint: String) {
        val trimmed = endpoint.trim()
        if (trimmed.isNotEmpty()) {
            val error = EndpointSecurity.validateEndpoint(trimmed)
            if (error != null) {
                _feedbackMessage.value = error
                return
            }
        }
        viewModelScope.launch { settingsStore.setProviderEndpoint(provider, trimmed) }
    }

    fun saveProviderApiKey(provider: AiProviderType, key: String) {
        secretStore.writeSecret(SecretStore.providerSlot(provider.id), key)
        _providerRefreshTick.value += 1
        _feedbackMessage.value = if (key.isBlank()) {
            "Cleared key for ${provider.displayName}"
        } else {
            "Encrypted key saved for ${provider.displayName}"
        }
    }

    fun readProviderKeyMasked(provider: AiProviderType): String {
        return secretStore.readSecret(SecretStore.providerSlot(provider.id)).orEmpty()
    }

    fun discoverModelsFor(provider: AiProviderType) {
        viewModelScope.launch {
            val key = secretStore.readSecret(SecretStore.providerSlot(provider.id)).orEmpty()
            if (key.isBlank() && provider != AiProviderType.TERMUX_LOCAL) {
                _feedbackMessage.value = "Enter a ${provider.displayName} API key first to fetch live models."
                return@launch
            }
            val model = settingsStore.providerModelFlow(provider).first()
            val endpoint = settingsStore.providerEndpointFlow(provider).first()
            val cfg = ProviderRuntimeConfig(provider, model, endpoint, key.isNotBlank())
            llmChatClient.fetchAvailableModels(cfg, key).fold(
                onSuccess = {
                    _remoteModels.value = it
                    if (provider == AiProviderType.TERMUX_LOCAL) {
                        viewModelScope.launch { settingsStore.setTermuxModels(it) }
                    }
                    _feedbackMessage.value = "Loaded ${it.size} models from ${provider.displayName}."
                },
                onFailure = {
                    _feedbackMessage.value = "Model fetch failed: ${it.message}"
                }
            )
        }
    }

    // Bounded auto-reconnect bookkeeping for the Termux gateway. The pure
    // TermuxConnectionClassifier decides delays and when to stop.
    private var termuxReconnectJob: Job? = null
    private var termuxReconnectAttempt = 0
    private var termuxCheckInFlight = false

    fun testConnectionFor(provider: AiProviderType) {
        // A manual check always wins over a pending automatic retry.
        termuxReconnectJob?.cancel()
        termuxReconnectAttempt = 0
        runConnectionCheck(provider, automatic = false)
    }

    private fun runConnectionCheck(provider: AiProviderType, automatic: Boolean) {
        if (termuxCheckInFlight) return // single flight: never duplicate requests
        termuxCheckInFlight = true
        viewModelScope.launch {
            try {
                val key = secretStore.readSecret(SecretStore.providerSlot(provider.id)).orEmpty()
                val model = settingsStore.providerModelFlow(provider).first()
                val endpoint = settingsStore.providerEndpointFlow(provider).first()
                val cfg = ProviderRuntimeConfig(provider, model, endpoint, key.isNotBlank())
                if (provider == AiProviderType.TERMUX_LOCAL) {
                    TermuxConnectionBus.update(
                        TermuxConnectionBus.state.value
                            .checking(cfg.effectiveBaseUrl, System.currentTimeMillis())
                    )
                }
                // Real measured round-trip of the /models check (monotonic clock).
                val startedAt = android.os.SystemClock.elapsedRealtime()
                llmChatClient.fetchAvailableModels(cfg, key).fold(
                    onSuccess = { models ->
                        if (provider == AiProviderType.TERMUX_LOCAL) {
                            settingsStore.setTermuxModels(models)
                            termuxReconnectAttempt = 0
                            TermuxConnectionBus.update(
                                TermuxConnectionBus.state.value.connected(
                                    discovered = models,
                                    authenticated = key.isNotBlank(),
                                    activeModel = com.jarvisai.assistant.domain.termux.TermuxModelRouter
                                        .select(com.jarvisai.assistant.domain.termux.TermuxTask.GENERAL, models)
                                        .orEmpty()
                                        .ifBlank { model },
                                    now = System.currentTimeMillis(),
                                    latencyMs = android.os.SystemClock.elapsedRealtime() - startedAt
                                )
                            )
                        }
                        if (!automatic) {
                            _feedbackMessage.value =
                                "Connection successful: ${models.size} model(s) available from ${provider.displayName}."
                        }
                    },
                    onFailure = { error ->
                        val message = error.message ?: "Unknown connection error"
                        if (provider == AiProviderType.TERMUX_LOCAL) {
                            TermuxConnectionBus.update(
                                TermuxConnectionBus.state.value.failed(message, System.currentTimeMillis())
                            )
                            scheduleTermuxReconnect(provider)
                        }
                        if (!automatic) {
                            _feedbackMessage.value = "Connection failed: $message"
                        }
                    }
                )
            } finally {
                termuxCheckInFlight = false
            }
        }
    }

    /** At most one pending retry, exponential backoff, hard attempt cap. */
    private fun scheduleTermuxReconnect(provider: AiProviderType) {
        val status = TermuxConnectionBus.state.value.status
        if (!com.jarvisai.assistant.domain.termux.TermuxConnectionClassifier.shouldReconnect(status)) return
        val delayMs = com.jarvisai.assistant.domain.termux.TermuxConnectionClassifier
            .nextReconnectDelay(termuxReconnectAttempt) ?: return
        termuxReconnectAttempt += 1
        termuxReconnectJob?.cancel()
        termuxReconnectJob = viewModelScope.launch {
            delay(delayMs)
            runConnectionCheck(provider, automatic = true)
        }
    }

    fun saveElevenLabsKey(key: String) {
        secretStore.writeSecret(SecretStore.SLOT_ELEVENLABS, key)
        _providerRefreshTick.value += 1
        _feedbackMessage.value = if (key.isBlank()) "ElevenLabs API key cleared" else "ElevenLabs API key encrypted"
    }

    fun hasElevenLabsKey(): Boolean = secretStore.hasSecret(SecretStore.SLOT_ELEVENLABS)

    fun setElevenLabsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setElevenLabsEnabled(enabled)
            if (!enabled && settings.value.voiceEngine == VoiceEnginePreference.ELEVENLABS_PREMIUM) {
                settingsStore.setVoiceEngine(VoiceEnginePreference.SYSTEM_TTS)
            }
            voiceOutput.refreshVoiceStatus()
        }
    }

    fun selectVoiceProfile(voiceId: String) {
        viewModelScope.launch { settingsStore.setActiveVoiceProfileId(voiceId) }
    }

    fun previewVoiceProfile(voiceId: String) {
        voiceOutput.previewElevenLabsProfile(voiceId)
    }

    fun addCustomVoiceProfile(voiceId: String, name: String, description: String) {
        viewModelScope.launch {
            if (voiceId.isBlank() || name.isBlank()) return@launch
            productivityRepository.saveVoiceProfile(
                VoiceProfileEntity(
                    voiceId = voiceId.trim(),
                    name = name.trim(),
                    description = description.ifBlank { "Custom ElevenLabs Voice ID" },
                    isCustom = true
                )
            )
            _feedbackMessage.value = "Saved custom voice profile '$name'"
        }
    }

    fun deleteVoiceProfile(profile: VoiceProfileEntity) {
        viewModelScope.launch { productivityRepository.deleteVoiceProfile(profile) }
    }

    fun syncAccountVoices() {
        viewModelScope.launch {
            val key = secretStore.readSecret(SecretStore.SLOT_ELEVENLABS).orEmpty()
            if (key.isBlank()) {
                _feedbackMessage.value = "Enter an ElevenLabs API key first."
                return@launch
            }
            elevenLabsClient.fetchAccountVoices(key).fold(
                onSuccess = { voices ->
                    _remoteVoices.value = voices
                    voices.take(12).forEach { v ->
                        productivityRepository.saveVoiceProfile(
                            VoiceProfileEntity(
                                voiceId = v.voiceId,
                                name = v.name,
                                description = v.description ?: v.category ?: "ElevenLabs Voice",
                                isCustom = false
                            )
                        )
                    }
                    _feedbackMessage.value = "Synced ${voices.size} voices from ElevenLabs account."
                },
                onFailure = {
                    _feedbackMessage.value = "Voice sync failed: ${it.message}"
                }
            )
        }
    }

    fun setLanguage(lang: AssistantLanguage) {
        viewModelScope.launch {
            settingsStore.setLanguage(lang)
            voiceOutput.refreshVoiceStatus()
        }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { settingsStore.setSpeechRate(rate) }
    }

    fun setSpeechPitch(pitch: Float) {
        viewModelScope.launch { settingsStore.setSpeechPitch(pitch) }
    }

    fun setVoiceEngine(engine: VoiceEnginePreference) {
        viewModelScope.launch {
            settingsStore.setVoiceEngine(engine)
            voiceOutput.refreshVoiceStatus()
        }
    }

    fun setSystemVoiceName(name: String) {
        viewModelScope.launch {
            settingsStore.setSystemVoiceName(name)
            voiceOutput.refreshVoiceStatus()
        }
    }

    fun setOnlineTtsEndpoint(endpoint: String) {
        viewModelScope.launch {
            settingsStore.setOnlineTtsEndpoint(endpoint)
            voiceOutput.refreshVoiceStatus()
        }
    }

    fun setInitiativeLevel(level: String) {
        viewModelScope.launch { settingsStore.setInitiativeLevel(level) }
    }

    fun setAvatarMode(mode: AssistantAvatarMode) {
        viewModelScope.launch { settingsStore.setAvatarMode(mode) }
    }

    fun setLowPowerMode(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setLowPowerMode(enabled)
            OrbStateBus.setLowPower(enabled)
        }
    }

    fun setOrbDoubleTapEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setOrbDoubleTapEnabled(enabled) }
    }

    fun setOrbLongPressEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setOrbLongPressEnabled(enabled) }
    }

    fun setFloatingOrbEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setFloatingOrbEnabled(enabled) }
    }

    fun setResumeAfterBoot(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setResumeAfterBoot(enabled) }
    }

    fun clearBootRecoveryPending() {
        viewModelScope.launch { settingsStore.setBootRecoveryPending(false) }
    }

    fun refreshVoiceDiagnostics() = voiceOutput.refreshVoiceStatus()

    fun setWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setWakeWordEnabled(enabled) }
    }

    fun setWakeWordPhrase(phrase: String) {
        viewModelScope.launch { settingsStore.setWakeWordPhrase(phrase) }
    }

    fun setProfessionalBengaliVoice(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setProfessionalBengaliVoice(enabled)
            voiceOutput.refreshVoiceStatus()
        }
    }

    fun setBackgroundCommandMode(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setBackgroundCommandMode(enabled) }
    }

    fun setStreamingEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setStreamingEnabled(enabled) }
    }

    fun setProviderFailoverPolicy(policy: com.jarvisai.assistant.data.preferences.ProviderFailoverPolicy) {
        viewModelScope.launch { settingsStore.setProviderFailoverPolicy(policy) }
    }

    fun setMemoryEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setMemoryEnabled(enabled) }
    }

    fun setMemoryRetentionDays(days: Int) {
        viewModelScope.launch { settingsStore.setMemoryRetentionDays(days) }
    }

    fun setResponseLengthPolicy(policy: String) {
        personalizationStore.setResponseLengthPolicy(policy)
    }

    fun setTone(tone: String) {
        personalizationStore.setTone(tone)
    }

    fun setEmotionTonePreference(preference: String) {
        personalizationStore.setEmotionTonePreference(preference)
    }

    fun setCustomSystemPrompt(prompt: String) {
        viewModelScope.launch { settingsStore.setCustomSystemPrompt(prompt) }
    }

    fun savePreferredName(name: String) {
        personalizationStore.setPreferredName(name)
        _feedbackMessage.value = if (name.isBlank()) {
            "Preferred name cleared; JARVIS will reply normally."
        } else {
            "Preferred name saved."
        }
    }

    fun setAlwaysAddress(enabled: Boolean) {
        personalizationStore.setAlwaysAddress(enabled)
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }
}

class ProductivityViewModel(
    private val repository: ProductivityRepository,
    private val webResearchClient: WebResearchClient,
    private val settingsStore: AppSettingsStore
) : ViewModel() {

    init {
        viewModelScope.launch { repository.purgeExpiredMemoryFacts() }
    }

    val notes: StateFlow<List<NoteEntity>> = repository.observeNotes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reminders: StateFlow<List<ReminderEntity>> = repository.observeReminders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val memoryFacts: StateFlow<List<MemoryFactEntity>> = repository.observeMemoryFacts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _researchResult = MutableStateFlow<WebResearchResult?>(null)
    val researchResult: StateFlow<WebResearchResult?> = _researchResult.asStateFlow()

    private val _researchLoading = MutableStateFlow(false)
    val researchLoading: StateFlow<Boolean> = _researchLoading.asStateFlow()

    fun addNote(title: String, content: String) {
        viewModelScope.launch { repository.saveNote(title, content) }
    }

    fun deleteNote(note: NoteEntity) {
        viewModelScope.launch { repository.deleteNote(note) }
    }

    fun addReminder(title: String, delayMinutes: Long) {
        viewModelScope.launch {
            val trigger = System.currentTimeMillis() + (delayMinutes.coerceAtLeast(1) * 60_000L)
            repository.saveReminder(title, trigger)
        }
    }

    fun toggleReminder(reminder: ReminderEntity) {
        viewModelScope.launch { repository.toggleReminder(reminder.id, !reminder.isCompleted) }
    }

    fun deleteReminder(reminder: ReminderEntity) {
        viewModelScope.launch { repository.deleteReminder(reminder) }
    }

    fun addMemoryFact(key: String, value: String, project: String = "") {
        viewModelScope.launch {
            if (key.isNotBlank() && value.isNotBlank()) {
                val retentionDays = settingsStore.settingsFlow.first().memoryRetentionDays
                repository.saveMemoryFact(
                    key = key,
                    value = value,
                    project = project,
                    source = "manual",
                    confidence = 1.0,
                    expiresAt = MemoryRetention.expiryFor(System.currentTimeMillis(), retentionDays)
                )
            }
        }
    }

    fun updateMemoryFact(fact: MemoryFactEntity, key: String, value: String, project: String) {
        viewModelScope.launch {
            if (key.isNotBlank() && value.isNotBlank()) {
                repository.updateMemoryFact(
                    fact.copy(
                        factKey = key.trim(),
                        factValue = value.trim(),
                        project = project.trim()
                    )
                )
            }
        }
    }

    fun toggleMemoryFact(fact: MemoryFactEntity) {
        viewModelScope.launch { repository.toggleMemoryFact(fact) }
    }

    fun deleteMemoryFact(fact: MemoryFactEntity) {
        viewModelScope.launch { repository.deleteMemoryFact(fact) }
    }

    fun forgetAllMemoryFacts() {
        viewModelScope.launch { repository.forgetAllMemoryFacts() }
    }

    fun exportMemoryFacts(onReady: (String) -> Unit) {
        viewModelScope.launch { onReady(repository.exportMemoryFacts()) }
    }

    fun runWebResearch(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _researchLoading.value = true
            webResearchClient.search(query).onSuccess {
                _researchResult.value = it
            }
            _researchLoading.value = false
        }
    }
}

class AutomationViewModel(
    private val automationManager: PhoneAutomationManager
) : ViewModel() {

    val flashlightOn: StateFlow<Boolean> = automationManager.flashlightOn

    /** Verified execution audit trail (success, message, time, confirmation flag). */
    val auditLog = automationManager.auditLog

    private val _lastOutcome = MutableStateFlow<AutomationOutcome?>(null)
    val lastOutcome: StateFlow<AutomationOutcome?> = _lastOutcome.asStateFlow()

    private val taskRunner = com.jarvisai.assistant.automation.TaskAutomationRunner(
        timeoutMillis = 10 * 60_000L,
        stopBeforeSensitive = false,
        onLifecycle = { action, success -> automationManager.recordTaskLifecycle(action, success) },
        captureSnapshot = { com.jarvisai.assistant.automation.JarvisAccessibilityService.instance?.captureScreenModel() },
        replan = { remaining -> com.jarvisai.assistant.automation.ScreenGroundedPlanner.plan(
            remaining,
            com.jarvisai.assistant.automation.JarvisAccessibilityService.instance?.captureScreenModel()
        ) },
        execute = { automationManager.execute(it) }
    )
    /** Live multi-step task progress (real execution state, not a fake animation). */
    val taskProgress = taskRunner.progress
    /** True only while a task is actually executing. */
    val taskRunning = taskRunner.isRunning

    fun runTask(commandText: String) {
        val text = commandText.trim()
        if (text.isBlank()) return
        viewModelScope.launch {
            val intents = com.jarvisai.assistant.domain.IntentParser.parseSequence(text, System.currentTimeMillis())
            if (intents.isEmpty()) {
                _lastOutcome.value = AutomationOutcome(false, "No supported steps found in that task.")
                return@launch
            }
            val result = taskRunner.run(intents)
            result.steps.lastOrNull()?.outcome?.let { _lastOutcome.value = it }
                ?: run { _lastOutcome.value = AutomationOutcome(result.completed, result.statusMessage) }
        }
    }

    init {
        // The floating orb can pause/resume/cancel this runner through the process-wide bus.
        com.jarvisai.assistant.automation.ScreenAgentBus.registerController(
            object : com.jarvisai.assistant.automation.ScreenTaskController {
                override fun pause() { pauseTask() }
                override fun resume() { resumeTask() }
                override fun cancel() { cancelTask() }
            }
        )
        viewModelScope.launch {
            taskRunner.progress.collect { com.jarvisai.assistant.automation.ScreenAgentBus.update(it, taskRunner.isRunning.value) }
        }
        viewModelScope.launch {
            taskRunner.isRunning.collect { running ->
                com.jarvisai.assistant.automation.ScreenAgentBus.update(taskRunner.progress.value, running)
            }
        }
    }

    override fun onCleared() {
        com.jarvisai.assistant.automation.ScreenAgentBus.registerController(null)
        super.onCleared()
    }

    fun pauseTask() { viewModelScope.launch { taskRunner.pause() } }
    fun resumeTask() { viewModelScope.launch { taskRunner.resume() } }
    fun cancelTask() { viewModelScope.launch { taskRunner.cancel() } }

    fun getVolumePercent(): Int = automationManager.getCurrentVolumePercent()
    fun setVolumePercent(pct: Int) {
        _lastOutcome.value = automationManager.setVolumePercent(pct)
    }
    fun getVolumePercent(stream: com.jarvisai.assistant.automation.PhoneAutomationManager.VolumeStream): Int = automationManager.getVolumePercent(stream)
    fun setVolumePercent(stream: com.jarvisai.assistant.automation.PhoneAutomationManager.VolumeStream, pct: Int) {
        _lastOutcome.value = automationManager.setVolumePercent(stream, pct)
    }
    fun readVolumeStates() = automationManager.readVolumeStates()

    fun getBrightnessPercent(): Int = automationManager.getCurrentBrightnessPercent()
    fun readBrightnessState() = automationManager.readBrightnessState()
    fun setBrightnessPercent(pct: Int) {
        _lastOutcome.value = automationManager.setBrightnessPercent(pct)
    }

    fun toggleFlashlight() {
        _lastOutcome.value = automationManager.setFlashlight(!flashlightOn.value)
    }

    fun checkBattery() {
        _lastOutcome.value = automationManager.readBatteryStatus()
    }

    fun checkConnectivity() {
        _lastOutcome.value = automationManager.readConnectivityStatus()
    }

    fun runIntent(intent: AssistantIntent) {
        _lastOutcome.value = automationManager.execute(intent)
    }

    fun confirmAction(action: PendingSensitiveAction) {
        _lastOutcome.value = automationManager.confirmPendingAction(action)
    }

    fun dismissPending() {
        _lastOutcome.value?.pendingConfirmation?.let {
            automationManager.recordSensitiveCancellation(it)
        }
        _lastOutcome.value = _lastOutcome.value?.copy(pendingConfirmation = null, disambiguation = null)
    }

    fun selectDisambiguationCandidate(candidate: com.jarvisai.assistant.automation.ContactCandidate) {
        val request = _lastOutcome.value?.disambiguation ?: return
        _lastOutcome.value = automationManager.createPendingActionFromDisambiguation(request, candidate)
    }

    fun dismissDisambiguation() {
        _lastOutcome.value = _lastOutcome.value?.copy(disambiguation = null, message = "Contact selection cancelled.")
    }
}
