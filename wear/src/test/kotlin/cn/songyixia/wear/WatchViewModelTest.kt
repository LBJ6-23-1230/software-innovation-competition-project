package cn.songyixia.wear

import cn.songyixia.core.Action
import cn.songyixia.core.Phase
import cn.songyixia.core.Point
import org.junit.Assert.*
import org.junit.Test

private class FakeStore : WatchStore {
    var snapshot: Snapshot? = null
    override fun load() = snapshot
    override fun save(snapshot: Snapshot) { this.snapshot = snapshot }
    override fun clear() { snapshot = null }
}

class WatchViewModelTest {
    private var wall = 1_000_000_000_000L
    private var elapsed = 50_000L
    private var boot = "boot-1"

    private fun vm(store: WatchStore) = WatchViewModel(
        wallClock = { wall },
        elapsedClock = { elapsed },
        bootId = { boot },
        store = store
    )

    @Test fun startSessionSetsRealDeadline() {
        val store = FakeStore()
        val v = vm(store)
        v.startSession(480, 120)
        assertTrue(v.hasSession)
        assertEquals(wall + 480_000L, v.state!!.deadlineMs)
        assertEquals("余 480 秒", v.page().time)
    }

    @Test fun actionAdvancesAndQueuesEvent() {
        val store = FakeStore()
        val v = vm(store)
        v.startSession(480)
        assertNotNull(v.dispatch(Action.Walk))
        assertEquals(Phase.OUTBOUND, v.state!!.phase)
        assertEquals(1, store.snapshot!!.outbox.size)
        wall += 160_000
        v.dispatch(Action.Arrive(Point.COURT))
        assertEquals("余 320 秒", v.page().time)
        assertEquals(2, store.snapshot!!.outbox.size)
    }

    @Test fun restartPreservesDeadline() {
        val store = FakeStore()
        val v = vm(store)
        v.startSession(480)
        v.dispatch(Action.Walk)
        wall += 30_000
        val deadlineBefore = v.state!!.deadlineMs
        // process death + relaunch, same boot, monotonic clock advanced
        elapsed += 30_000
        val v2 = vm(store)
        assertTrue(v2.hasSession)
        assertEquals(deadlineBefore, v2.state!!.deadlineMs)
        assertEquals("余 450 秒", v2.page().time)
        assertEquals(1, v2.pendingCount)
    }

    @Test fun rebootDiscardsSnapshot() {
        val store = FakeStore()
        val v = vm(store)
        v.startSession(480)
        v.dispatch(Action.Walk)
        boot = "boot-2"
        val v2 = vm(store)
        assertFalse(v2.hasSession)
        assertNull(store.snapshot)
    }

    @Test fun twoQuestionFeedbackNullForSkip() {
        val store = FakeStore()
        val v = vm(store)
        v.startSession(480)
        v.dispatch(Action.Exit)
        assertEquals(Phase.FINISHED, v.state!!.phase)
        v.openFeedback()
        assertEquals(1, v.feedbackQuestion)
        v.answerFeedback(null)   // 跳过第一问 → null
        assertEquals(2, v.feedbackQuestion)
        assertNull(v.relaxed)
        v.answerFeedback(true)   // 第二问：愿意
        assertEquals(0, v.feedbackQuestion)
        assertTrue(v.willing == true)
        assertNull(v.relaxed)
    }
}
