package com.jarvisai.assistant

import com.jarvisai.assistant.domain.AlarmTimeParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AlarmTimeParserTest {

    private val fixedNow = Calendar.getInstance().apply {
        set(2026, Calendar.NOVEMBER, 27, 9, 15, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test
    fun normalizesBengaliAndDevanagariDigits() {
        assertEquals("01712345678", AlarmTimeParser.normalizeDigits("০১৭১২৩৪৫৬৭৮"))
        assertEquals("25", AlarmTimeParser.normalizeDigits("२५"))
    }

    @Test
    fun ignoresNonAlarmSentences() {
        assertNull(AlarmTimeParser.parse("open YouTube", fixedNow))
        assertNull(AlarmTimeParser.parse("set alarm", fixedNow))
    }

    @Test
    fun understandsHalfPastWordNumbers() {
        val parsed = AlarmTimeParser.parse("এলার্ম সেট করো সকাল সাড়ে সাত", fixedNow)
        assertNotNull(parsed)
        val cal = Calendar.getInstance().apply { timeInMillis = parsed!!.triggerAtMillis }
        assertEquals(7, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, cal.get(Calendar.MINUTE))
        assertTrue(!parsed!!.hasExplicitDate)
    }

    @Test
    fun rollsPastTimeToNextDayWithoutDate() {
        val parsed = AlarmTimeParser.parse("alarm at 8:00", fixedNow)
        assertNotNull(parsed)
        val cal = Calendar.getInstance().apply { timeInMillis = parsed!!.triggerAtMillis }
        assertEquals(28, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(8, cal.get(Calendar.HOUR_OF_DAY))
        assertTrue(!parsed!!.hasExplicitDate)
    }

    @Test
    fun nightPeriodMapsTwelveToMidnight() {
        val bengali = AlarmTimeParser.parse("এলার্ম রাত ১২টা", fixedNow)
        assertNotNull(bengali)
        val cal = Calendar.getInstance().apply { timeInMillis = bengali!!.triggerAtMillis }
        assertEquals(0, cal.get(Calendar.HOUR_OF_DAY))
    }
}
