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
}
