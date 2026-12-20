package com.jarvisai.assistant

import com.jarvisai.assistant.automation.ScreenElement
import com.jarvisai.assistant.automation.ScreenSnapshot
import com.jarvisai.assistant.automation.ScreenTargetResolver
import com.jarvisai.assistant.automation.ScreenTargetResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTargetResolverTest {

    private fun snap(vararg elements: ScreenElement, pkg: String = "com.example") =
        ScreenSnapshot(pkg, "Example", elements.toList(), 1L)

    @Test
    fun uniqueTargetIsResolvedExactly() {
        val result = ScreenTargetResolver.resolve(
            snap(ScreenElement(text = "Search", clickable = true), ScreenElement(text = "Send")),
            "search"
        )
        assertTrue(result is ScreenTargetResult.Unique)
        assertEquals("Search", (result as ScreenTargetResult.Unique).element.text)
    }

    @Test
    fun multipleMatchesAreNeverSilentlyPicked() {
        val result = ScreenTargetResolver.resolve(
            snap(
                ScreenElement(text = "Search", clickable = true),
                ScreenElement(text = "Search settings", clickable = true)
            ),
            "search"
        )
        assertTrue(result is ScreenTargetResult.Ambiguous)
        assertEquals(2, (result as ScreenTargetResult.Ambiguous).candidates.size)
    }

    @Test
    fun missingTargetIsNotFound() {
        assertTrue(ScreenTargetResolver.resolve(snap(ScreenElement(text = "Chats")), "search") is ScreenTargetResult.NotFound)
        assertTrue(ScreenTargetResolver.resolve(snap(ScreenElement(text = "Chats")), "  ") is ScreenTargetResult.NotFound)
    }

    @Test
    fun passwordTargetIsBlocked() {
        val result = ScreenTargetResolver.resolve(
            snap(ScreenElement(text = "Password", password = true)),
            "password"
        )
        assertTrue(result is ScreenTargetResult.Blocked)
    }

    @Test
    fun changedSinceDetectsNewOrRemovedContent() {
        val before = snap(ScreenElement(text = "Inbox"))
        assertFalse(ScreenTargetResolver.changedSince(before, snap(ScreenElement(text = "Inbox"))))
        assertTrue(ScreenTargetResolver.changedSince(before, snap(ScreenElement(text = "Sent"))))
        assertTrue(ScreenTargetResolver.changedSince(before, snap(ScreenElement(text = "Inbox"), pkg = "com.other")))
    }
}
