package com.socrateslever.alarmeaqui.time

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeLogicTest {

    private fun millisAt(
        year: Int, month: Int, day: Int, hour: Int, minute: Int,
    ): Long = Calendar.getInstance().apply {
        set(year, month - 1, day, hour, minute, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun dayOfWeek(millis: Long): Int =
        Calendar.getInstance().apply { timeInMillis = millis }
            .get(Calendar.DAY_OF_WEEK)

    @Test
    fun daysMaskRoundTrip() {
        val mask = TimeLogic.daysMask(setOf(2, 3, 4, 5, 6))
        assertEquals(setOf(2, 3, 4, 5, 6), TimeLogic.daysFromMask(mask))
        assertEquals(emptySet<Int>(), TimeLogic.daysFromMask(0))
    }

    @Test
    fun onceAlarmTodayOrTomorrow() {
        val now = millisAt(2026, 12, 28, 6, 0)
        assertEquals(
            millisAt(2026, 12, 28, 7, 30),
            TimeLogic.nextClockTriggerMillis(7, 30, 0, now),
        )
        // Horário já passou hoje: vai para amanhã.
        val later = millisAt(2026, 12, 28, 8, 0)
        assertEquals(
            millisAt(2026, 12, 29, 7, 30),
            TimeLogic.nextClockTriggerMillis(7, 30, 0, later),
        )
    }

    @Test
    fun weeklyAlarmLandsOnChosenDay() {
        // 28/12/2026 é segunda-feira; alarme só de sexta (6) às 7h.
        val now = millisAt(2026, 12, 28, 6, 0)
        assertEquals(Calendar.MONDAY, dayOfWeek(now))
        val trigger = TimeLogic.nextClockTriggerMillis(
            7, 0, TimeLogic.daysMask(setOf(Calendar.FRIDAY)), now,
        )!!
        assertEquals(Calendar.FRIDAY, dayOfWeek(trigger))
        assertEquals(millisAt(2027, 1, 1, 7, 0), trigger)
    }

    @Test
    fun weeklyAlarmSameDayBeforeTime() {
        val now = millisAt(2026, 12, 28, 6, 0) // segunda
        val trigger = TimeLogic.nextClockTriggerMillis(
            7, 0, TimeLogic.daysMask(setOf(Calendar.MONDAY)), now,
        )
        assertEquals(millisAt(2026, 12, 28, 7, 0), trigger)
        // Depois do horário na segunda: só na próxima segunda.
        val after = millisAt(2026, 12, 28, 8, 0)
        assertEquals(
            millisAt(2027, 1, 4, 7, 0),
            TimeLogic.nextClockTriggerMillis(
                7, 0, TimeLogic.daysMask(setOf(Calendar.MONDAY)), after,
            ),
        )
    }

    @Test
    fun invalidTimeAndSnooze() {
        assertNull(TimeLogic.nextClockTriggerMillis(24, 0, 0, 0L))
        assertNull(TimeLogic.nextClockTriggerMillis(7, 60, 0, 0L))
        assertEquals(600_000L, TimeLogic.snoozeTriggerMillis(0L, 10))
        assertEquals(60_000L, TimeLogic.snoozeTriggerMillis(0L, 0))
    }

    @Test
    fun staysEnabledOnlyWhenWeekly() {
        assertFalse(TimeLogic.staysEnabledAfterRing(0))
        assertTrue(TimeLogic.staysEnabledAfterRing(TimeLogic.daysMask(setOf(2))))
    }

    @Test
    fun timerEscalationSteps() {
        assertEquals(0, TimeLogic.timerEscalationStep(0))
        assertEquals(0, TimeLogic.timerEscalationStep(29_999))
        assertEquals(1, TimeLogic.timerEscalationStep(30_000))
        assertEquals(2, TimeLogic.timerEscalationStep(90_000))
        assertEquals(3, TimeLogic.timerEscalationStep(180_000))
        assertFalse(TimeLogic.timerRingExpired(14 * 60_000L))
        assertTrue(TimeLogic.timerRingExpired(15 * 60_000L))
        // Vibração do perigo é distinta da chegada.
        assertFalse(
            TimeLogic.DANGER_VIBRATION.contentEquals(TimeLogic.ARRIVAL_VIBRATION)
        )
    }

    @Test
    fun forgotExitWithMargin() {
        assertFalse(TimeLogic.hasLeftHome(200.0, 200.0))
        assertFalse(TimeLogic.hasLeftHome(225.0, 200.0))
        assertTrue(TimeLogic.hasLeftHome(231.0, 200.0))
        assertNull(TimeLogic.forgotTimerEndsAt(1_000L, 0))
        assertEquals(1_000L + 30 * 60_000L, TimeLogic.forgotTimerEndsAt(1_000L, 30))
    }

    @Test
    fun countdownText() {
        assertEquals("04:59", TimeLogic.countdownText(299_000L))
        assertEquals("00:00", TimeLogic.countdownText(0L))
        assertEquals("1:04:59", TimeLogic.countdownText(3_899_000L))
    }
}
