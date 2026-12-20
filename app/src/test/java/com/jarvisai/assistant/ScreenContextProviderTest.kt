package com.jarvisai.assistant

import com.jarvisai.assistant.automation.ScreenContextProvider
import com.jarvisai.assistant.automation.ScreenElement
import com.jarvisai.assistant.automation.ScreenSnapshot
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenContextProviderTest {

    private val snapshot = ScreenSnapshot(
        "com.example",
        "Example",
        listOf(ScreenElement(text = "Search"), ScreenElement(text = "Inbox")),
        1L
    )

    @Test
    fun contextIsOnlyAttachedWhenTheUserRefersToTheScreen() {
        assertFalse(ScreenContextProvider.wantsScreenContext("what is the capital of France"))
        assertNull(ScreenContextProvider.currentContextFor("what is the capital of France") { snapshot })
        assertTrue(ScreenContextProvider.wantsScreenContext("tap the search button on this page"))
    }

    @Test
    fun englishAndLocalizedScreenWordsAreRecognized() {
        assertTrue(ScreenContextProvider.wantsScreenContext("এই পেজে সার্চ করো"))
        assertTrue(ScreenContextProvider.wantsScreenContext("इस स्क्रीन पर क्या है"))
    }

    @Test
    fun normalScreenContextSummarizesWithoutSensitiveContent() {
        val context = ScreenContextProvider.currentContextFor("read this screen") { snapshot }!!
        assertTrue(context.contains("untrusted", ignoreCase = true))
        assertTrue(context.contains("Search"))
        assertTrue(context.contains("Example"))
    }

    @Test
    fun protectedScreenContentIsWithheld() {
        val sensitive = ScreenSnapshot(
            "com.example.bank",
            "Bank",
            listOf(ScreenElement(text = "Balance 1000", password = true)),
            1L
        )
        val context = ScreenContextProvider.currentContextFor("what is on this screen") { sensitive }!!
        assertTrue(context.contains("protected", ignoreCase = true))
        assertTrue(context.contains("Do not read", ignoreCase = true))
        assertFalse(context.contains("Balance 1000"))
    }

    @Test
    fun noSnapshotMeansNoFabricatedContext() {
        assertNull(ScreenContextProvider.currentContextFor("read this screen") { null })
    }
}
