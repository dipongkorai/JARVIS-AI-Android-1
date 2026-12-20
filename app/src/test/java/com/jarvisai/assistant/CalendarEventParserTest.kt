package com.jarvisai.assistant

import com.jarvisai.assistant.domain.CalendarEventParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class CalendarEventParserTest {

    private val now: Long = Calendar.getInstance().apply {
        set(2026, Calendar.JUNE, 10, 8, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test
    fun ignoresCommandsWithoutCalendarPrefix() {
        assertNull(CalendarEventParser.parse("team meeting tomorrow", now))
        assertNull(CalendarEventParser.parse("open calendar", now))
    }

    @Test
    fun rejectsEmptyTitle() {
        assertNull(CalendarEventParser.parse("create calendar event   ", now))
    }

    @Test
    fun parsesTitleWithoutInventingTime() {
        val parsed = CalendarEventParser.parse("create calendar event dentist appointment", now)
        assertNotNull(parsed)
        assertEquals("dentist appointment", parsed!!.title)
        assertNull(parsed.startMillis)
        assertNull(parsed.endMillis)
    }

    @Test
    fun parsesExplicitTimeAndDefaultsOneHourDuration() {
        val parsed = CalendarEventParser.parse("create calendar event team meeting at 5 pm", now)
        assertNotNull(parsed)
        assertEquals("team meeting", parsed!!.title)
        assertNotNull(parsed.startMillis)
        assertEquals(parsed.startMillis!! + 60 * 60 * 1000L, parsed.endMillis)
        val cal = Calendar.getInstance().apply { timeInMillis = parsed.startMillis!! }
        assertEquals(17, cal.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun parsesLocationField() {
        val parsed = CalendarEventParser.parse("create calendar event lunch location cafe dhaka", now)
        assertNotNull(parsed)
        assertEquals("lunch", parsed!!.title)
        assertEquals("cafe dhaka", parsed.location)
    }

    @Test
    fun parsesBengaliAndHindiPrefixes() {
        val bn = CalendarEventParser.parse("ইভেন্ট তৈরি করো ডাক্তার appointment", now)
        assertNotNull(bn)
        assertTrue(bn!!.title.isNotBlank())

        val hi = CalendarEventParser.parse("कैलेंडर इवेंट बनाओ मीटिंग", now)
        assertNotNull(hi)
        assertTrue(hi!!.title.isNotBlank())
    }
}
