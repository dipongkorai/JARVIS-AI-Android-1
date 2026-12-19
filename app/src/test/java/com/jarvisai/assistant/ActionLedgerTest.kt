package com.jarvisai.assistant

import com.google.gson.JsonParser
import com.jarvisai.assistant.automation.PendingSensitiveAction
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.activity.ActionLedgerJson
import com.jarvisai.assistant.domain.activity.ActionLedgerPolicy
import com.jarvisai.assistant.domain.activity.LedgerCategory
import com.jarvisai.assistant.domain.activity.LedgerEvent
import com.jarvisai.assistant.domain.activity.LedgerFilter
import com.jarvisai.assistant.domain.activity.LedgerOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionLedgerTest {

    private fun assertContainsNone(text: String, secrets: List<String>) {
        secrets.forEach { secret ->
            assertFalse("Secret leaked into: $text", text.contains(secret, ignoreCase = true))
        }
    }

    @Test
    fun intentEventsUseClosedAllowlistAndNeverContainInputPayloads() {
        val secrets = listOf(
            "private-query-987",
            "Secret Bank App",
            "note body secret",
            "secret alarm label"
        )
        val cases = listOf(
            Triple(AssistantIntent.SearchYouTube("private-query-987"), "search_youtube", "Search YouTube"),
            Triple(AssistantIntent.LaunchAppByName("Secret Bank App"), "launch_app", "Launch app"),
            Triple(AssistantIntent.SaveNote("note body secret"), "save_note", "Save note"),
            Triple(
                AssistantIntent.SetAlarm(
                    triggerAtMillis = 123456789L,
                    label = "secret alarm label",
                    hasExplicitDate = true
                ),
                "set_alarm",
                "Set alarm"
            )
        )
        cases.forEach { (intent, action, label) ->
            val event = ActionLedgerPolicy.eventForIntent(intent, success = true)
            assertEquals(LedgerCategory.ACTION, event.category)
            assertEquals(action, event.action)
            assertEquals(label, event.label)
            assertEquals(LedgerOutcome.SUCCEEDED, event.outcome)
            val encoded = ActionLedgerJson.encodeEvent(event)
            assertContainsNone(encoded, secrets)
            assertContainsNone(event.label, secrets)
            assertTrue(ActionLedgerPolicy.isValid(event))
        }
    }

    @Test
    fun failedIntentMapsToFailedOutcome() {
        val event = ActionLedgerPolicy.eventForIntent(AssistantIntent.Flashlight(true), success = false)
        assertEquals("flashlight_on", event.action)
        assertEquals("Flashlight on", event.label)
        assertEquals(LedgerOutcome.FAILED, event.outcome)
    }

    @Test
    fun pendingConfirmationRequestsNeverStoreTargetRecipientOrBody() {
        val secrets = listOf("+15551234567", "secret sms body", "Secret Contact", "secret whatsapp body")
        val cases = listOf(
            PendingSensitiveAction.Call("+15551234567") to Triple("call_request", "Sensitive call", "confirmed_call"),
            PendingSensitiveAction.Sms("+15551234567", "secret sms body") to
                Triple("sms_request", "Sensitive SMS", "confirmed_sms"),
            PendingSensitiveAction.WhatsAppVideoCall("Secret Contact") to
                Triple("whatsapp_video_call_request", "Sensitive WhatsApp video call", "confirmed_whatsapp_video_call"),
            PendingSensitiveAction.WhatsAppMessage("Secret Contact", "secret whatsapp body") to
                Triple("whatsapp_message_request", "Sensitive WhatsApp message", "confirmed_whatsapp_message")
        )
        cases.forEach { (pending, expected) ->
            val event = ActionLedgerPolicy.eventForIntent(
                intent = AssistantIntent.None,
                success = true,
                pending = pending
            )
            assertEquals(LedgerCategory.CONFIRMATION, event.category)
            assertEquals(expected.first, event.action)
            assertEquals(expected.second, event.label)
            assertEquals(LedgerOutcome.AWAITING_CONFIRMATION, event.outcome)
            assertTrue(ActionLedgerPolicy.isValid(event))
            assertContainsNone(ActionLedgerJson.encodeEvent(event), secrets)

            val confirmed = ActionLedgerPolicy.eventForConfirmedAction(pending, success = true)
            assertEquals(LedgerCategory.CONFIRMATION, confirmed.category)
            assertEquals(expected.third, confirmed.action)
            assertEquals(LedgerOutcome.CONFIRMED, confirmed.outcome)
            assertTrue(ActionLedgerPolicy.isValid(confirmed))
            assertContainsNone(ActionLedgerJson.encodeEvent(confirmed), secrets)

            val failed = ActionLedgerPolicy.eventForConfirmedAction(pending, success = false)
            assertEquals(expected.third, failed.action)
            assertEquals(LedgerOutcome.FAILED, failed.outcome)
            assertContainsNone(ActionLedgerJson.encodeEvent(failed), secrets)

            val cancelled = ActionLedgerPolicy.eventForCancelledAction(pending)
            assertEquals(LedgerCategory.CONFIRMATION, cancelled.category)
            assertEquals(LedgerOutcome.CANCELLED, cancelled.outcome)
            assertTrue(ActionLedgerPolicy.isValid(cancelled))
            assertContainsNone(ActionLedgerJson.encodeEvent(cancelled), secrets)
        }
    }

    @Test
    fun directControlsProduceAllowlistedEvents() {
        val volume = ActionLedgerPolicy.eventForVolumeSet(success = true)
        assertEquals("set_volume", volume.action)
        assertEquals("Set media volume", volume.label)
        assertEquals(LedgerOutcome.SUCCEEDED, volume.outcome)

        val brightness = ActionLedgerPolicy.eventForBrightnessSet(success = false)
        assertEquals("set_brightness", brightness.action)
        assertEquals("Set brightness", brightness.label)
        assertEquals(LedgerOutcome.FAILED, brightness.outcome)

        val torchOn = ActionLedgerPolicy.eventForFlashlight(enabled = true, success = true)
        val torchOff = ActionLedgerPolicy.eventForFlashlight(enabled = false, success = false)
        assertEquals("flashlight_on", torchOn.action)
        assertEquals("Flashlight on", torchOn.label)
        assertEquals("flashlight_off", torchOff.action)
        assertEquals("Flashlight off", torchOff.label)
        assertEquals(LedgerOutcome.FAILED, torchOff.outcome)

        val battery = ActionLedgerPolicy.eventForBatteryCheck(success = true)
        assertEquals("battery_status", battery.action)
        assertEquals("Check battery", battery.label)

        listOf(volume, brightness, torchOn, torchOff, battery).forEach {
            assertTrue(ActionLedgerPolicy.isValid(it))
        }
    }

    @Test
    fun skillAuditRowsMapToSafeEvents() {
        val success = ActionLedgerPolicy.eventForSkill(7L, "skill-alpha", "success", 1000L)
        assertEquals("skill-7", success.id)
        assertEquals(LedgerCategory.SKILL, success.category)
        assertEquals("skill-alpha", success.skillId)
        assertEquals("Skill action succeeded", success.label)
        assertEquals(LedgerOutcome.SUCCEEDED, success.outcome)

        val confirmation = ActionLedgerPolicy.eventForSkill(8L, "skill-beta", "confirmation_required", 1001L)
        assertEquals(LedgerOutcome.AWAITING_CONFIRMATION, confirmation.outcome)
        assertEquals("Skill action needs confirmation", confirmation.label)

        val cancelled = ActionLedgerPolicy.eventForSkill(9L, "skill-beta", "cancelled", 1002L)
        assertEquals(LedgerOutcome.CANCELLED, cancelled.outcome)

        val failed = ActionLedgerPolicy.eventForSkill(10L, "skill-beta", "update_failed", 1003L)
        assertEquals(LedgerOutcome.FAILED, failed.outcome)
        assertEquals("Skill update failed", failed.label)

        val unknown = ActionLedgerPolicy.eventForSkill(11L, "skill\"gamma\n", "mystery", 1004L)
        assertEquals("Skill audit event", unknown.label)
        assertEquals(LedgerOutcome.FAILED, unknown.outcome)
        assertFalse("control characters must be stripped", unknown.skillId.orEmpty().contains('\n'))
        val encoded = ActionLedgerJson.encodeEvent(unknown)
        assertEquals(unknown, ActionLedgerJson.decodeEvent(encoded))
    }

    @Test
    fun jsonRoundTripAndTamperedOrMalformedLinesAreRejected() {
        val event = ActionLedgerPolicy.eventForIntent(AssistantIntent.Flashlight(true), success = true)
        val encoded = ActionLedgerJson.encodeEvent(event)
        assertEquals(event, ActionLedgerJson.decodeEvent(encoded))

        val tamperedLabel = encoded.replace("Flashlight on", "Leaked secret target")
        assertNull("labels outside the allowlist must be rejected", ActionLedgerJson.decodeEvent(tamperedLabel))
        val tamperedAction = encoded.replace("flashlight_on", "unknown_action")
        assertNull(ActionLedgerJson.decodeEvent(tamperedAction))
        val tamperedOutcome = encoded.replace("succeeded", "confirmed")
        assertNull(ActionLedgerJson.decodeEvent(tamperedOutcome))

        listOf(
            "",
            "   ",
            "not json",
            "{",
            "[]",
            "null",
            """{"id":"x"}""",
            """{"id":"x","timestampMillis":1,"category":"action","action":"flashlight_on","label":"Flashlight on","outcome":"succeeded""""
        ).forEach { line ->
            assertNull("malformed line must be ignored: $line", ActionLedgerJson.decodeEvent(line))
        }
    }

    @Test
    fun filtersAndSummaryCountRealRecords() {
        val events = listOf(
            ActionLedgerPolicy.eventForIntent(AssistantIntent.Flashlight(true), success = true, timestampMillis = 100L, id = "a"),
            ActionLedgerPolicy.eventForIntent(
                AssistantIntent.None,
                success = true,
                pending = PendingSensitiveAction.Call("+15550000000"),
                timestampMillis = 300L,
                id = "b"
            ),
            ActionLedgerPolicy.eventForConfirmedAction(
                PendingSensitiveAction.Call("+15550000000"),
                success = false,
                timestampMillis = 200L,
                id = "c"
            ),
            ActionLedgerPolicy.eventForSkill(42L, "skill-alpha", "success", 400L),
            ActionLedgerPolicy.eventForVolumeSet(success = false, timestampMillis = 500L, id = "d")
        )

        val sorted = ActionLedgerPolicy.sortNewestFirst(events)
        assertEquals(listOf("d", "skill-42", "b", "c", "a"), sorted.map { it.id })

        assertEquals(5, ActionLedgerPolicy.filterEvents(events, LedgerFilter.ALL).size)
        assertEquals(
            listOf("a", "d"),
            ActionLedgerPolicy.filterEvents(ActionLedgerPolicy.sortNewestFirst(events), LedgerFilter.ACTIONS)
                .map { it.id }
        )
        assertEquals(
            listOf("b", "c"),
            ActionLedgerPolicy.filterEvents(ActionLedgerPolicy.sortNewestFirst(events), LedgerFilter.CONFIRMATIONS)
                .map { it.id }
        )
        assertEquals(
            listOf("skill-42"),
            ActionLedgerPolicy.filterEvents(ActionLedgerPolicy.sortNewestFirst(events), LedgerFilter.SKILLS)
                .map { it.id }
        )

        val summary = ActionLedgerPolicy.summarize(events)
        assertEquals(5, summary.total)
        assertEquals(2, summary.actions)
        assertEquals(2, summary.confirmations)
        assertEquals(1, summary.skills)
        assertEquals(2, summary.succeeded)
        assertEquals(2, summary.failed)
        assertEquals(1, summary.awaitingConfirmation)
        assertEquals(0, summary.confirmed)
        assertEquals(0, summary.cancelled)
    }

    @Test
    fun exportIncludesFormatTimestampEventsAndNoSensitivePayloads() {
        val secrets = listOf("+15551234567", "secret sms body")
        val pending = ActionLedgerPolicy.eventForIntent(
            intent = AssistantIntent.None,
            success = true,
            pending = PendingSensitiveAction.Sms("+15551234567", "secret sms body"),
            timestampMillis = 10L,
            id = "event-1"
        )
        val skill = ActionLedgerPolicy.eventForSkill(99L, "skill-alpha", "success", 20L)
        val json = ActionLedgerJson.export(
            events = ActionLedgerPolicy.sortNewestFirst(listOf(pending, skill)),
            exportedAtMillis = 123456L
        )
        assertContainsNone(json, secrets)
        assertTrue(json.contains("Sensitive SMS"))
        assertTrue(json.contains("skill-alpha"))

        val root = JsonParser.parseString(json).asJsonObject
        assertEquals("jarvis-action-timeline", root.get("format").asString)
        assertEquals(1, root.get("version").asInt)
        assertEquals(123456L, root.get("exportedAtMillis").asLong)
        assertEquals(2, root.get("eventCount").asInt)
        val events = root.getAsJsonArray("events")
        assertEquals(2, events.size())
        assertEquals("skill-99", events[0].asJsonObject.get("id").asString)
        assertEquals("event-1", events[1].asJsonObject.get("id").asString)
        assertEquals("confirmation", events[1].asJsonObject.get("category").asString)
        assertEquals("awaiting_confirmation", events[1].asJsonObject.get("outcome").asString)
        assertFalse("non-skill events must not carry a skillId", events[1].asJsonObject.has("skillId"))
    }

    @Test
    fun eventForIntentWithoutPendingSensitiveStillNeverThrows() {
        val event: LedgerEvent = ActionLedgerPolicy.eventForIntent(
            intent = AssistantIntent.SendSmsConfirm("+15551234567", "body"),
            success = false
        )
        assertEquals(LedgerCategory.CONFIRMATION, event.category)
        assertEquals("Sensitive SMS", event.label)
        assertContainsNone(ActionLedgerJson.encodeEvent(event), listOf("+15551234567", "body"))
    }

    @Test
    fun everyAssistantIntentMapsToAnAllowlistedPrivacySafeEvent() {
        val intents = listOf(
            AssistantIntent.IncreaseVolume,
            AssistantIntent.DecreaseVolume,
            AssistantIntent.MuteMedia,
            AssistantIntent.IncreaseBrightness,
            AssistantIntent.DecreaseBrightness,
            AssistantIntent.Flashlight(true),
            AssistantIntent.Flashlight(false),
            AssistantIntent.BatteryStatus,
            AssistantIntent.ReadNotifications,
            AssistantIntent.OpenWifiSettings,
            AssistantIntent.OpenBluetoothSettings,
            AssistantIntent.OpenYouTube,
            AssistantIntent.SearchYouTube("private-query"),
            AssistantIntent.MediaPlayPause,
            AssistantIntent.MediaNext,
            AssistantIntent.OpenInstagram,
            AssistantIntent.TakeScreenshot,
            AssistantIntent.OpenPowerMenu,
            AssistantIntent.CallContactConfirm("+15551234567"),
            AssistantIntent.SendSmsConfirm("+15551234567", "secret sms body"),
            AssistantIntent.LaunchAppByName("Secret Bank App"),
            AssistantIntent.SaveNote("secret note body"),
            AssistantIntent.OpenOcrScanner,
            AssistantIntent.OpenQrScanner,
            AssistantIntent.OpenInstagramReels,
            AssistantIntent.WhatsAppVideoCallConfirm("Secret Contact"),
            AssistantIntent.WhatsAppMessageConfirm("Secret Contact", "secret whatsapp body"),
            AssistantIntent.SetAlarm(123L, "secret alarm", true),
            AssistantIntent.EnableBackgroundMode,
            AssistantIntent.DisableBackgroundMode,
            AssistantIntent.None
        )
        val secrets = listOf(
            "+15551234567",
            "secret sms body",
            "Secret Bank App",
            "secret note body",
            "Secret Contact",
            "secret whatsapp body",
            "secret alarm",
            "private-query"
        )
        intents.forEach { intent ->
            val event = ActionLedgerPolicy.eventForIntent(intent, success = true)
            assertTrue("Invalid ledger event for $intent", ActionLedgerPolicy.isValid(event))
            assertTrue(event.label.isNotBlank())
            assertContainsNone(ActionLedgerJson.encodeEvent(event), secrets)
        }
        listOf("take_screenshot", "open_power_menu").forEach { action ->
            val event = ActionLedgerPolicy.eventForIntent(
                if (action == "take_screenshot") AssistantIntent.TakeScreenshot else AssistantIntent.OpenPowerMenu,
                success = false
            )
            assertEquals(action, event.action)
            assertEquals(LedgerOutcome.FAILED, event.outcome)
        }
    }

    @Test
    fun tamperedInjectedSkillIdOnNonSkillEventIsRejected() {
        val safe = ActionLedgerPolicy.eventForVolumeSet(success = true, timestampMillis = 1L, id = "safe")
        val injected = safe.copy(skillId = "Secret Contact")
        assertFalse(ActionLedgerPolicy.isValid(injected))
        assertNull(ActionLedgerJson.decodeEvent(ActionLedgerJson.encodeEvent(injected)))

        val controlId = safe.copy(id = "line\nbreak")
        assertFalse(ActionLedgerPolicy.isValid(controlId))
        assertNull(ActionLedgerJson.decodeEvent(ActionLedgerJson.encodeEvent(controlId)))
    }
}
