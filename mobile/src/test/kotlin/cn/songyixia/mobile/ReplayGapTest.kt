package cn.songyixia.mobile

import cn.songyixia.core.Phase
import cn.songyixia.sync.Scenario
import org.junit.Assert.*
import org.junit.Test

class ReplayGapTest {
    @Test fun redeliveryCannotConfirmHomeBeforeUserAdvancesThere() = kotlinx.coroutines.runBlocking {
        val demo = Scenario(checkNotNull(javaClass.getResourceAsStream("/demo-01.json"))
            .bufferedReader().use { it.readText() })
        val replay = Replay(demo, TestStore())
        replay.redeliverHome()
        repeat(3) { replay.next() }
        val returning = replay.next()
        assertEquals(4, returning.count)
        assertEquals(Phase.RETURNING, returning.state.phase)
        assertEquals(Phase.HOME, replay.next().state.phase)
    }
}
