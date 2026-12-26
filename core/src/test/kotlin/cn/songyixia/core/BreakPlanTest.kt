package cn.songyixia.core

import org.junit.Assert.*
import org.junit.Test

class BreakPlanTest {
    @Test fun tenMinuteBreakReservesTwoMinutesExactlyOnce() {
        val plan = BreakPlan(totalSec = 600, reserveSec = 120)
        assertEquals(480, plan.netSec)
        assertEquals(1_800_000_480_123L, plan.deadlineMs(1_800_000_000_123L))
        assertEquals(Demo.start.deadlineMs, plan.deadlineMs(Demo.START_MS))
    }

    @Test fun everyPresetUsesItsOwnNetDuration() {
        val expected = mapOf(
            300 to listOf(300, 240, 180),
            600 to listOf(600, 540, 480),
            900 to listOf(900, 840, 780)
        )
        for ((total, durations) in expected) {
            for ((reserve, seconds) in listOf(0, 60, 120).zip(durations)) {
                val plan = BreakPlan(total, reserve)
                assertEquals(plan.toString(), seconds, plan.netSec)
                assertEquals(plan.toString(), 123L + seconds * 1000L, plan.deadlineMs(123L))
            }
        }
    }

    @Test fun unsupportedTotalsAreRejectedEvenWhenTheyExceedTheReserve() {
        for (total in listOf(Int.MIN_VALUE, -1, 0, 10, 299, 301, 480, 901, Int.MAX_VALUE)) {
            assertThrows("totalSec=$total", IllegalArgumentException::class.java) {
                BreakPlan(total, 120)
            }
        }
    }

    @Test fun unsupportedReservesAreRejectedEvenWhenTheNetDurationIsPositive() {
        for (reserve in listOf(Int.MIN_VALUE, -1, 1, 30, 90, 121, 600, Int.MAX_VALUE)) {
            assertThrows("reserveSec=$reserve", IllegalArgumentException::class.java) {
                BreakPlan(600, reserve)
            }
        }
    }

    @Test fun deadlineAllowsLastRepresentableMillisecondAndRejectsOverflow() {
        val plan = BreakPlan(600, 120)
        val latestStart = Long.MAX_VALUE - 480_000L
        assertEquals(Long.MAX_VALUE, plan.deadlineMs(latestStart))
        assertThrows(ArithmeticException::class.java) { plan.deadlineMs(latestStart + 1L) }
    }

    @Test fun shortBreakAllowsQuietRestButNotTheDemoWalk() {
        val plan = BreakPlan(300, 120)
        val start = SessionState(
            sessionId = "short", scene = Scene.CLASS_BREAK, startMs = 0L,
            originalDeadlineMs = plan.deadlineMs(0L), reserveSec = plan.reserveSec,
            route = Demo.start.route
        )
        val decision = decide(start, 0L)
        assertEquals(180, decision.remainingSec)
        assertFalse(decision.canWalk)
        assertTrue(reduce(start, Action.StartRest(90), 0L).accepted)
    }
}
