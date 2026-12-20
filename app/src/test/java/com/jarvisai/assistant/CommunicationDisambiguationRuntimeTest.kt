package com.jarvisai.assistant

import android.Manifest
import android.app.Application
import android.content.Context
import android.provider.ContactsContract
import androidx.test.core.app.ApplicationProvider
import com.jarvisai.assistant.automation.DisambiguationActionKind
import com.jarvisai.assistant.automation.PendingSensitiveAction
import com.jarvisai.assistant.automation.PhoneAutomationManager
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.activity.ActionLedger
import com.jarvisai.assistant.domain.activity.LedgerEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.Shadows
import org.robolectric.fakes.RoboCursor
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CommunicationDisambiguationRuntimeTest {

    private class SilentLedger : ActionLedger {
        override val events: StateFlow<List<LedgerEvent>> = MutableStateFlow(emptyList())
        override fun record(event: LedgerEvent) = Unit
        override suspend fun clear(): Boolean = true
    }

    private lateinit var context: Context
    private lateinit var manager: PhoneAutomationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        manager = PhoneAutomationManager(context, AppSettingsStore(context), SilentLedger())
    }

    private fun contactsCursor(vararg rows: Pair<String, String>): RoboCursor {
        val cursor = RoboCursor()
        cursor.setColumnNames(
            listOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
        )
        cursor.setResults(rows.map { (name, number) -> arrayOf<Any?>(name, number) }.toTypedArray())
        return cursor
    }

    private fun grantContacts() {
        Shadows.shadowOf(context as Application).grantPermissions(Manifest.permission.READ_CONTACTS)
    }

    private fun stubContacts(vararg rows: Pair<String, String>) {
        Shadows.shadowOf(context.contentResolver)
            .setCursor(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, contactsCursor(*rows))
    }

    @Test
    fun ambiguousContactReturnsSelectableCandidatesInsteadOfGuessing() {
        grantContacts()
        stubContacts("Rahul A" to "+880 1711", "Rahul B" to "+880 1722")

        val outcome = manager.execute(AssistantIntent.SendSmsConfirm("Rahul", "hello"))

        assertNotNull("Ambiguous contact must not silently pick one", outcome.disambiguation)
        assertNull(outcome.pendingConfirmation)
        val request = outcome.disambiguation!!
        assertEquals(DisambiguationActionKind.SMS, request.actionKind)
        assertEquals("hello", request.messageBody)
        assertEquals(2, request.candidates.size)
    }

    @Test
    fun selectingCandidateBindsExactNumberToFreshConfirmation() {
        grantContacts()
        stubContacts("Rahul A" to "+880 1711", "Rahul B" to "+880 1722")
        val request = manager.execute(AssistantIntent.SendSmsConfirm("Rahul", "hello")).disambiguation!!

        val selected = manager.createPendingActionFromDisambiguation(request, request.candidates[1])

        assertTrue(selected.success)
        val pending = selected.pendingConfirmation as PendingSensitiveAction.Sms
        assertEquals("+8801722", pending.recipient)
        assertEquals("hello", pending.body)
        assertTrue(pending.confirmationId.isNotBlank())
    }

    @Test
    fun singleContactResolvesToConfirmationWithoutAmbiguity() {
        grantContacts()
        stubContacts("Rahul" to "+880 1711")

        val outcome = manager.execute(AssistantIntent.SendSmsConfirm("Rahul", "hello"))

        assertNull(outcome.disambiguation)
        val pending = outcome.pendingConfirmation as PendingSensitiveAction.Sms
        assertEquals("+8801711", pending.recipient)
    }

    @Test
    fun contactsProviderFailureIsReportedWithoutRecipient() {
        grantContacts()
        Robolectric.setupContentProvider(ThrowingContactsProvider::class.java, ContactsContract.AUTHORITY)

        val outcome = manager.execute(AssistantIntent.SendSmsConfirm("Rahul", "hello"))

        assertNull(outcome.pendingConfirmation)
        assertNull(outcome.disambiguation)
        assertTrue(
            "Provider failure must be surfaced honestly: ${outcome.message}",
            outcome.message.contains("unavailable", ignoreCase = true) ||
                outcome.message.contains("provider", ignoreCase = true) ||
                outcome.message.contains("contacts", ignoreCase = true)
        )
    }

    @Test
    fun invalidSmsRecipientIsRejectedBeforeAnyHandoff() {
        val outcome = manager.execute(AssistantIntent.SendSmsConfirm("", "hello"))
        assertNull(outcome.pendingConfirmation)
        assertTrue(outcome.message.contains("recipient", ignoreCase = true))
    }

    @Test
    fun missingContactsPermissionDoesNotFabricateRecipient() {
        Shadows.shadowOf(context as Application).denyPermissions(Manifest.permission.READ_CONTACTS)
        stubContacts("Rahul" to "+880 1711")

        val outcome = manager.execute(AssistantIntent.SendSmsConfirm("Rahul", "hello"))

        assertNull(outcome.pendingConfirmation)
        assertNull(outcome.disambiguation)
        assertTrue(outcome.message.contains("permission", ignoreCase = true))
    }

    /** Simulates a Contacts provider that fails hard (not a permission error). */
    class ThrowingContactsProvider : android.content.ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun query(
            uri: android.net.Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): android.database.Cursor? = throw RuntimeException("contacts provider boom")
        override fun getType(uri: android.net.Uri): String? = null
        override fun insert(uri: android.net.Uri, values: android.content.ContentValues?): android.net.Uri? = null
        override fun delete(uri: android.net.Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: android.net.Uri, values: android.content.ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
