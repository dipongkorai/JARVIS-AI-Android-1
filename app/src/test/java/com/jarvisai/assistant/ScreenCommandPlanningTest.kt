package com.jarvisai.assistant

import com.jarvisai.assistant.automation.ScreenCommandPlanner
import com.jarvisai.assistant.automation.ScreenContext
import com.jarvisai.assistant.automation.ScreenElement
import com.jarvisai.assistant.automation.ScreenSnapshot
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.IntentParser
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** End-to-end EN/BN/HI parser → structured screen context → pre-execution resolution. */
class ScreenCommandPlanningTest {

    private fun context(vararg elements: ScreenElement, pkg: String = "com.example"): ScreenContext =
        ScreenContext.from(ScreenSnapshot(pkg, "Example", elements.toList(), 1L))

    private fun issueFor(command: String, context: ScreenContext): String? {
        val actions = IntentParser.parseSequence(command, 1L)
        assertTrue("Command must parse to a real action: $command", actions.any { it != AssistantIntent.None })
        return ScreenCommandPlanner.issueFor(actions, context)
    }

    @Test
    fun englishUniqueTargetProceeds() {
        val ctx = context(ScreenElement(text = "Search", clickable = true))
        assertNull(issueFor("tap Search", ctx))
    }

    @Test
    fun bengaliUniqueTargetProceedsAndAmbiguousOneIsClarified() {
        val unique = context(ScreenElement(text = "সার্চ", clickable = true))
        assertNull(issueFor("সার্চ বাটনে চাপ দাও", unique))

        val ambiguous = context(
            ScreenElement(text = "সার্চ", clickable = true),
            ScreenElement(text = "সার্চ ইতিহাস", clickable = true)
        )
        val issue = issueFor("সার্চ বাটনে চাপ দাও", ambiguous)
        assertNotNull(issue)
        assertTrue(issue!!.contains("Which one", ignoreCase = true))
        assertTrue(issue.contains("সার্চ"))
    }

    @Test
    fun hindiAmbiguousTargetIsClarified() {
        val ctx = context(
            ScreenElement(text = "Search", clickable = true),
            ScreenElement(text = "Search settings", clickable = true)
        )
        val issue = issueFor("टैप करो Search", ctx)
        assertNotNull(issue)
        assertTrue(issue!!.contains("2 matches", ignoreCase = true))
    }

    @Test
    fun missingTargetIsRejectedHonestly() {
        val issue = issueFor("tap Search", context(ScreenElement(text = "Inbox")))
        assertNotNull(issue)
        assertTrue(issue!!.contains("don't see", ignoreCase = true))
    }

    @Test
    fun protectedScreenBlocksAndWithholdsElements() {
        val snapshot = ScreenSnapshot(
            "com.example.bank", "Bank",
            listOf(ScreenElement(text = "Balance", password = true)), 1L
        )
        val ctx = ScreenContext.from(snapshot)
        assertTrue(ctx.protectedScreen)
        assertTrue(ctx.elements.isEmpty())

        val issue = issueFor("tap Balance", ctx)
        assertNotNull(issue)
        assertTrue(issue!!.contains("protected", ignoreCase = true))
    }

    @Test
    fun secureFieldTargetIsBlocked() {
        // Constructed directly: a secure element in an otherwise unprotected screen.
        val ctx = ScreenContext(
            packageName = "com.example",
            appLabel = "Example",
            protectedScreen = false,
            protectionReason = null,
            elements = listOf(
                com.jarvisai.assistant.automation.ScreenElementContext(
                    label = "Password",
                    editable = true,
                    secure = true
                )
            )
        )
        val issue = issueFor("tap Password", ctx)
        assertNotNull(issue)
        assertTrue(issue!!.contains("secure", ignoreCase = true))
    }
}
