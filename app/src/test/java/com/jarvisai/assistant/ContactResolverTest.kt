package com.jarvisai.assistant

import com.jarvisai.assistant.automation.ContactResolver
import org.junit.Assert.assertEquals
import org.junit.Test

class ContactResolverTest {
    @Test
    fun normalizeNumberKeepsLeadingPlusAndDigits() {
        assertEquals("+8801712345678", ContactResolver.normalizeNumber("+880 1712-345678"))
        assertEquals("01712345678", ContactResolver.normalizeNumber("01712 345 678"))
        assertEquals("", ContactResolver.normalizeNumber("abc"))
    }

    @Test
    fun normalizeNumberSupportsBengaliAndDevanagariDigits() {
        assertEquals("01712345678", ContactResolver.normalizeNumber("০১৭১২৩৪৫৬৭৮"))
        assertEquals("0987654321", ContactResolver.normalizeNumber("०९८७६५४३२१"))
    }

    @Test
    fun normalizeDigitsConvertsLocalizedDigits() {
        assertEquals("call 0123", ContactResolver.normalizeDigits("call ০১২३"))
    }
}
