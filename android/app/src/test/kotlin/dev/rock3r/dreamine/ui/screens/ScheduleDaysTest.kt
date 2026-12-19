package dev.rock3r.dreamine.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleDaysTest {
    @Test
    fun parsesKeywordsAndCustomWeekdayCombinations() {
        assertEquals(31, parseDaysMask("Weekdays (Mon–Fri)"))
        assertEquals(96, parseDaysMask("Weekends (Sat–Sun)"))
        assertEquals(127, parseDaysMask("Daily"))
        // Tuesday + Saturday + Sunday must not collapse to weekends only.
        assertEquals((1 shl 1) or (1 shl 5) or (1 shl 6), parseDaysMask("Tue, Sat, Sun"))
        assertEquals((1 shl 0) or (1 shl 2) or (1 shl 4), parseDaysMask("Mon, Wed, Fri"))
    }
}
