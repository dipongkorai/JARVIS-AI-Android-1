package com.jarvisai.assistant

import com.jarvisai.assistant.automation.PendingSensitiveAction
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.activity.ActionLedgerPolicy
import com.jarvisai.assistant.domain.activity.LedgerOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionLedgerPolicyS15Test {

    @Test
    fun communicationActionsHaveRequestConfirmedCancelledOutcomes() {
        val cases = listOf(
            PendingSensitiveAction.Call("+15551234567") to AssistantIntent.CallContactConfirm("+15551234567"),
            PendingSensitiveAction.Sms("+15551234567", "hello") to AssistantIntent.SendSmsConfirm("+15551234567", "hello"),
            PendingSensitiveAction.WhatsAppVideoCall("+15551234567") to AssistantIntent.WhatsAppVideoCallConfirm("+15551234567"),
            PendingSensitiveAction.WhatsAppMessage("+15551234567", "hello") to AssistantIntent.WhatsAppMessageConfirm("+15551234567", "hello"),
            PendingSensitiveAction.Email("a@example.com", "sub", "body") to AssistantIntent.EmailConfirm("a@example.com", "sub", "body")
        )

        cases.forEach { (action, intent) ->
            val requested = ActionLedgerPolicy.eventForIntent(intent = intent, success = true, pending = action)
            assertEquals(LedgerOutcome.AWAITING_CONFIRMATION, requested.outcome)
            assertTrue(requested.action.isNotBlank())
            assertTrue(requested.label.isNotBlank())

            val confirmed = ActionLedgerPolicy.eventForConfirmedAction(action, success = true)
            assertEquals(LedgerOutcome.CONFIRMED, confirmed.outcome)
            val failed = ActionLedgerPolicy.eventForConfirmedAction(action, success = false)
            assertEquals(LedgerOutcome.FAILED, failed.outcome)

            val cancelled = ActionLedgerPolicy.eventForCancelledAction(action)
            assertEquals(LedgerOutcome.CANCELLED, cancelled.outcome)
        }
    }
}
