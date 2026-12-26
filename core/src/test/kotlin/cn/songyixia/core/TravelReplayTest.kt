package cn.songyixia.core

import org.junit.Assert.*
import org.junit.Test

class TravelReplayTest {
    private val lines = javaClass.getResourceAsStream("/trips.csv")!!.bufferedReader().use { it.readLines() }
    private val rows = TravelReplay.parse(lines)

    @Test fun t09ReplayIsChronologicalPerPersonAndLeg() {
        val results = TravelReplay.replay(rows)
        assertEquals(results, TravelReplay.replay(rows.reversed()))
        assertEquals(15, results.size)
        assertEquals(3, results.count { it.estimate.samples == 0 })
        val last = results.single { it.row.start == 6000000L }
        assertEquals(Estimate(200, 5, 210), last.estimate)
        assertEquals(190, results.single { it.row.owner == "a" && it.row.start == 2000000L }.actual)
        assertEquals(results.filter { it.row.start < 4000000L },
            TravelReplay.replay(rows.filter { it.start < 4000000L }))
    }

    @Test fun unfinishedAndSimultaneousArrivalsNeverTrainThePrediction() {
        val first = rows.first()
        for (start in listOf(first.start + 1, first.observation.atMs)) {
            val later = first.copy(start = start, observation = first.observation.copy(atMs = start + 180000))
            assertEquals(0, TravelReplay.replay(listOf(first, later)).last().estimate.samples)
        }
    }

    @Test fun duplicateAndInconsistentReferenceRejected() {
        assertThrows(IllegalArgumentException::class.java) { TravelReplay.parse(lines + lines.last()) }
        val changed = lines.toMutableList()
        changed[1] = changed[1].replace(",190,", ",195,")
        assertThrows(IllegalArgumentException::class.java) { TravelReplay.parse(changed) }
    }

    @Test fun underestimationIsStrictAndMaeIncludesColdStarts() {
        val result = TravelReplay.replay(rows.take(2))
        assertEquals("ALL,,,,2,1,5.00,5.50,0,1,0,1", TravelReplay.summary(result).trim().lines().last())
    }

    @Test fun maximumShortfallUsesNetSecondsAndNeverCountsAnOverestimate() {
        val trips = TravelReplay.parse(listOf(lines.first(),
            "x,v1,a,b,0,160,60,0,true",
            "x,v1,a,b,300000,160,230,60,true",
            "x,v1,b,a,800000,190,160,0,true"))
        val report = TravelReplay.summary(TravelReplay.replay(trips)).trim().lines()
        // Second outbound prediction is 144 seconds. Net travel is 170, not 230.
        assertTrue(report.first().endsWith(",fixedMaxUnderSec,personalMaxUnderSec"))
        assertEquals("x,v1,a,b,2,1,55.00,63.00,1,1,10,26", report[1])
        assertEquals("x,v1,b,a,1,1,30.00,30.00,0,0,0,0", report[2])
        assertEquals("ALL,,,,3,2,46.67,52.00,1,1,10,26", report.last())
    }

    @Test fun reportedWorstCaseIncludesColdStartsButExcludesInvalidObservations() {
        val report = TravelReplay.summary(TravelReplay.replay(rows)).trim().lines()
        assertEquals("a,demo-v1,court,study,6,1,20.00,16.33,4,5,50,41", report[1])
        assertEquals("a,demo-v1,study,court,4,1,4.25,4.50,1,2,2,2", report[2])
        assertEquals("b,demo-v1,court,study,5,1,29.00,30.60,4,3,50,50", report[3])
    }
}
