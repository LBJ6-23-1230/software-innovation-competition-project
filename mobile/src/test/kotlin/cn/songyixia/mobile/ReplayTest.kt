package cn.songyixia.mobile

import cn.songyixia.sync.*
import org.junit.Assert.*
import org.junit.Test

class ReplayTest {
    private val replay = Replay(Scenario(checkNotNull(javaClass.getResourceAsStream("/demo-01.json"))
        .bufferedReader().use { it.readText() }))

    @Test fun independentImportTwice() {
        repeat(2) {
            val row = replay.load()
            assertEquals(7, row.count)
            assertEquals(2, row.state.segments.size)
            assertEquals(10, row.decision.remainingSec)
        }
        assertEquals(7, replay.redeliverHome().count)
    }

    @Test fun resetIsExplicit() {
        replay.load()
        replay.delete()
        assertEquals(Status.DISCARDED, replay.load().lastAck?.status)
        assertEquals(0, replay.redeliverHome().count)
        replay.reset()
        assertEquals(1, replay.next().count)
    }
}
