package com.jarvisai.assistant.domain.brain

import org.junit.Assert.*
import org.junit.Test

class ControlledSelfCorrectionTest {
    @Test fun picks_alternative_input() {
        val correction = ControlledSelfCorrection.correct("open app zzz", listOf("open app abc", "open app zzz"))
        assertEquals("open app abc", correction!!.retryInput)
    }

    @Test fun null_when_no_alternative() {
        assertNull(ControlledSelfCorrection.correct("open app zzz", listOf("open app zzz")))
    }
}
