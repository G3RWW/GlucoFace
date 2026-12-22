package com.g3rww.glucoface.shared

import org.junit.Assert.assertEquals
import org.junit.Test

class SnoozeTest {

    @Test fun endingASnoozeSendsZero() {
        assertEquals("snooze:0", Snooze.command(0))
        assertEquals(0, Snooze.minutesOf(Snooze.command(0)))
        assertEquals(0L, Snooze.until(now = 1_000L, minutes = 0))
    }

    @Test fun startingASnooze() {
        assertEquals(60, Snooze.minutesOf(Snooze.command(60)))
        assertEquals(1_000L + 30 * 60_000L, Snooze.until(now = 1_000L, minutes = 30))
    }

    @Test fun badOrMissingMinutes() {
        assertEquals(Snooze.DEFAULT_MINUTES, Snooze.minutesOf("snooze:"))
        assertEquals(Snooze.DEFAULT_MINUTES, Snooze.minutesOf("snooze:abc"))
        assertEquals(0, Snooze.minutesOf("snooze:-5"))
        assertEquals("snooze:0", Snooze.command(-5))
    }

    @Test fun minutesLeftRoundsUp() {
        val now = 10_000_000L
        assertEquals(28, Snooze.minutesLeft(now + 27 * 60_000L + 1, now))
        assertEquals(1, Snooze.minutesLeft(now + 1, now))
        assertEquals(0, Snooze.minutesLeft(now, now))
        assertEquals(0, Snooze.minutesLeft(now - 1, now))
    }
}
