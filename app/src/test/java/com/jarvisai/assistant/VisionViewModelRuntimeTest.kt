package com.jarvisai.assistant

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.domain.activity.ActionLedger
import com.jarvisai.assistant.network.LlmChatClient
import com.jarvisai.assistant.network.NetworkAvailability
import com.jarvisai.assistant.presentation.VisionViewModel
import com.jarvisai.assistant.security.SecretStore
import io.mockk.every
import io.mockk.mockk
import io.mockk.coVerify
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VisionViewModelRuntimeTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var settingsStore: AppSettingsStore
    private lateinit var viewModel: VisionViewModel
    private lateinit var store: ViewModelStore
    private val llm = mockk<LlmChatClient>(relaxed = true)
    private val secrets = mockk<SecretStore>(relaxed = true)
    private val network = mockk<NetworkAvailability>()
    private val ledger = mockk<ActionLedger>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val context: Context = ApplicationProvider.getApplicationContext()
        settingsStore = AppSettingsStore(context)
        runBlocking { settingsStore.settingsFlow.first() } // warm the flow before assertions
        every { network.hasValidatedInternet() } returns true
        every { secrets.readSecret(any()) } returns "test-key"
        store = ViewModelStore()
        viewModel = retain(
            VisionViewModel(settingsStore, secrets, llm, network, ledger),
            store
        )
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun retain(instance: VisionViewModel, into: ViewModelStore): VisionViewModel {
        @Suppress("UNCHECKED_CAST")
        val factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T = instance as T
        }
        return ViewModelProvider(into, factory)[VisionViewModel::class.java]
    }

    private fun bitmap(): Bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)

    /** Settings reads hop to the DataStore IO dispatcher, so wait briefly for the state update. */
    private fun awaitState(timeoutMs: Long = 5_000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(10)
        }
        return condition()
    }

    @Test
    fun nullImageIsRejectedBeforeAnyProviderCall() = runBlocking {
        viewModel.requestCloudAnalysis(null)
        val state = viewModel.cloudState.value
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("image", ignoreCase = true))
        coVerify(exactly = 0) { llm.analyzeImageWithVisionModel(any(), any(), any(), any()) }
    }

    @Test
    fun cloudAnalysisRequiresExplicitConsentByDefault() = runBlocking {
        viewModel.requestCloudAnalysis(bitmap())
        assertTrue("Consent prompt must be shown", awaitState { viewModel.cloudState.value.consentPromptVisible })
        assertFalse(viewModel.cloudState.value.isAnalyzing)
        coVerify(exactly = 0) { llm.analyzeImageWithVisionModel(any(), any(), any(), any()) }
    }

    @Test
    fun dismissingConsentKeepsAnalysisBlocked() {
        viewModel.requestCloudAnalysis(bitmap())
        assertTrue(awaitState { viewModel.cloudState.value.consentPromptVisible })
        viewModel.dismissCloudConsent()
        assertFalse(viewModel.cloudState.value.consentPromptVisible)
        assertFalse(viewModel.cloudState.value.isAnalyzing)
    }

    @Test
    fun clearResultsResetsResultAndErrorButKeepsUnansweredConsent() {
        viewModel.requestCloudAnalysis(bitmap())
        assertTrue(awaitState { viewModel.cloudState.value.consentPromptVisible })
        viewModel.clearResults()
        // Consent is still undecided, so the prompt must stay until the user answers it.
        assertTrue(viewModel.cloudState.value.consentPromptVisible)
        assertEquals(null, viewModel.cloudState.value.resultText)
        assertEquals(null, viewModel.cloudState.value.errorMessage)
        assertFalse(viewModel.cloudState.value.isAnalyzing)
    }

    @Test
    fun localVisionEventIsRecordedPrivately() {
        viewModel.recordLocalVisionEvent("open_ocr_scanner", true)
        verify { ledger.record(any()) }
    }
}
