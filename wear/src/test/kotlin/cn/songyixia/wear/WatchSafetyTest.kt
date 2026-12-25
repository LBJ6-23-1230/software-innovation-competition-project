package cn.songyixia.wear

import cn.songyixia.core.*
import org.junit.Assert.*
import org.junit.Test

class WatchSafetyTest {
    @Test fun walkingIsNeverOfferedAtBedtime() {
        val page = watchPage(Demo.start.copy(scene = Scene.BEDTIME))
        assertFalse(page.primary.contains("出发"))
    }

    @Test fun insufficientReturnTimeIsExplicit() {
        val court = Demo.states[2]
        val page = watchPage(court.copy(deadlineMs = court.lastMs + 120000))
        assertTrue(page.title.contains("不足"))
    }

    @Test fun restingShowsOnlyTheMinuteOfQuietWithoutTheReserve() {
        assertEquals("01:00", watchPage(Demo.states[6]).time)
    }

    @Test fun partialSecondNeverLooksLikeTimeIsUp() {
        val s = Demo.states[6]
        assertEquals("00:01", watchPage(s.copy(lastMs = s.lastMs + 59999)).time)
        assertEquals("00:00", watchPage(s.copy(lastMs = s.lastMs + 60000)).time)
    }

    @Test fun unknownPointDoesNotLeakRouteEstimates() {
        val s = Demo.states[2].copy(point = null)
        assertEquals("仅计时", watchPage(s).title)
        assertFalse(watchPage(s).description.contains("190"))
    }
}
