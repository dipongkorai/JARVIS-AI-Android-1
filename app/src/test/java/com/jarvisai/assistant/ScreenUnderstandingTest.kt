package com.jarvisai.assistant

import com.jarvisai.assistant.automation.ScreenElement
import com.jarvisai.assistant.automation.ScreenSnapshot
import com.jarvisai.assistant.automation.SensitiveScreenPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenUnderstandingTest {

    private fun snapshot(
        pkg: String = "com.example.app",
        label: String = "Example",
        vararg elements: ScreenElement
    ) = ScreenSnapshot(pkg, label, elements.toList(), capturedAtMillis = 1L)

    @Test
    fun matchesByTextDescriptionAndViewId() {
        val snap = snapshot(
            elements = arrayOf(
                ScreenElement(text = "Search", clickable = true),
                ScreenElement(contentDescription = "Send message"),
                ScreenElement(viewId = "com.example:id/profile", clickable = true)
            )
        )
        assertEquals(1, snap.matches("search").size)
        assertEquals(1, snap.matches("send").size)
        assertEquals(1, snap.matches("profile").size)
        assertTrue(snap.matches("  ").isEmpty())
    }

    @Test
    fun summaryHidesSensitiveContentAndFlagsIt() {
        val snap = snapshot(
            elements = arrayOf(
                ScreenElement(text = "Login", password = true),
                ScreenElement(text = "Username")
            )
        )
        val summary = snap.summarize()
        assertTrue(summary.contains("sensitive fields present"))
        assertTrue(summary.contains("Username"))
        assertEquals(1, snap.sensitiveFields.size)
    }

    @Test
    fun elementCenterUsesBounds() {
        val e = ScreenElement(left = 10, top = 20, right = 30, bottom = 40)
        assertEquals(20, e.centerX)
        assertEquals(30, e.centerY)
    }

    @Test
    fun protectedPackagesAreBlocked() {
        assertTrue(SensitiveScreenPolicy.isProtectedPackage("com.example.bankapp"))
        assertTrue(SensitiveScreenPolicy.isProtectedPackage("com.google.android.apps.wallet"))
        assertTrue(SensitiveScreenPolicy.isProtectedPackage("com.android.systemui"))
        assertFalse(SensitiveScreenPolicy.isProtectedPackage("com.whatsapp"))
    }

    @Test
    fun passwordOrPaymentWordingProtectsTheScreen() {
        val password = snapshot(elements = arrayOf(ScreenElement(text = "Enter OTP")))
        assertTrue(SensitiveScreenPolicy.isProtected(password))
        assertEquals("Password or secure field is visible.", SensitiveScreenPolicy.protectionReason(
            snapshot(elements = arrayOf(ScreenElement(text = "x", password = true)))
        ))

        val payment = snapshot(elements = arrayOf(ScreenElement(text = "Pay amount ₹500")))
        assertTrue(SensitiveScreenPolicy.isProtected(payment))

        val normal = snapshot(elements = arrayOf(ScreenElement(text = "Chats")))
        assertFalse(SensitiveScreenPolicy.isProtected(normal))
        assertNull(SensitiveScreenPolicy.protectionReason(normal))
    }
}
