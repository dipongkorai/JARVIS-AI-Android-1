package com.jarvisai.assistant

import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.IntentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentParserTest {

    @Test
    fun parsesMultilingualVolumeAndTorchCommands() {
        assertEquals(AssistantIntent.IncreaseVolume, IntentParser.parse("increase volume"))
        assertEquals(AssistantIntent.IncreaseVolume, IntentParser.parse("ভলিউম বাড়াও"))
        assertEquals(AssistantIntent.DecreaseVolume, IntentParser.parse("आवाज़ कम करो"))
        assertEquals(AssistantIntent.Flashlight(true), IntentParser.parse("turn on flashlight"))
        assertEquals(AssistantIntent.Flashlight(false), IntentParser.parse("টর্চ অফ"))
    }

    @Test
    fun parsesYouTubeVoiceSearchAndNotes() {
        val yt = IntentParser.parse("search youtube for orbital mechanics")
        assertTrue(yt is AssistantIntent.SearchYouTube)
        assertEquals("orbital mechanics", (yt as AssistantIntent.SearchYouTube).query)

        val note = IntentParser.parse("take a note: Review architecture docs")
        assertTrue(note is AssistantIntent.SaveNote)
        assertEquals("Review architecture docs", (note as AssistantIntent.SaveNote).content)
    }

    @Test
    fun gatesSensitiveCallAndSmsWithConfirmation() {
        val call = IntentParser.parse("call +15551234567")
        assertTrue(call is AssistantIntent.CallContactConfirm)
        assertEquals("+15551234567", (call as AssistantIntent.CallContactConfirm).target)

        val sms = IntentParser.parse("send sms to Alice: Running 10 minutes late")
        assertTrue(sms is AssistantIntent.SendSmsConfirm)
        assertEquals("Alice", (sms as AssistantIntent.SendSmsConfirm).recipient)
        assertEquals("Running 10 minutes late", sms.body)
    }

    @Test
    fun rejectsArbitraryUnallowlistedCommands() {
        assertEquals(AssistantIntent.None, IntentParser.parse("rm -rf /"))
        assertEquals(AssistantIntent.None, IntentParser.parse("transfer money to account"))
    }
}
