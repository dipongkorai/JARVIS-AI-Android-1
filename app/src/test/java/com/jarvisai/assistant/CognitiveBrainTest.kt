package com.jarvisai.assistant

import com.jarvisai.assistant.domain.AssistantAgent
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.CognitiveBrain
import com.jarvisai.assistant.domain.CognitivePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CognitiveBrainTest {
    private val brain = CognitiveBrain()

    @Test
    fun recognizedPhoneCommandStaysLocalWhenOffline() {
        val plan = brain.plan("turn on flashlight", AssistantAgent.PERSONAL, false, "en-US")

        assertTrue(plan is CognitivePlan.LocalActions)
        assertEquals(AssistantIntent.Flashlight(true), (plan as CognitivePlan.LocalActions).actions.single())
    }

    @Test
    fun unknownOfflineRequestGetsLocalizedOfflineResponse() {
        val plan = brain.plan("explain photosynthesis", AssistantAgent.PERSONAL, false, "bn-BD")

        assertTrue(plan is CognitivePlan.OfflineReply)
        assertTrue((plan as CognitivePlan.OfflineReply).message.contains("ইন্টারনেট"))
    }

    @Test
    fun researchUsesResearchRouteOnlyWhenOnline() {
        val online = brain.plan("research Mars", AssistantAgent.PERSONAL, true, "en-US")
        val offline = brain.plan("What is new?", AssistantAgent.RESEARCH, false, "en-US")

        assertEquals(CognitivePlan.Research("Mars"), online)
        assertTrue(offline is CognitivePlan.OfflineReply)
    }

    @Test
    fun unknownOnlineRequestUsesSelectedSpecialist() {
        assertEquals(
            CognitivePlan.ProviderRequest(AssistantAgent.DEVELOPER),
            brain.plan("review this code", AssistantAgent.DEVELOPER, true, "en-US")
        )
    }
}
