package cn.songyixia.wear

import cn.songyixia.core.Action
import cn.songyixia.core.BreakPlan
import cn.songyixia.core.Outcome
import cn.songyixia.core.Phase
import cn.songyixia.core.Point
import cn.songyixia.sync.BreakSummary
import cn.songyixia.sync.Status
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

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

    private fun vm(store: WatchStore, pending: PendingSummaryStore = FakePendingStore()) = WatchViewModel(
        wallClock = { wall },
        elapsedClock = { elapsed },
        bootId = { boot },
        store = store,
        pendingStore = pending
    )

    @Test fun startSessionSetsRealDeadline() {
        val store = FakeStore()
        val v = vm(store)
        v.startSession(480, 120)
        assertTrue(v.hasSession)
        assertEquals(wall + 480_000L, v.state!!.deadlineMs)
        assertEquals("08:00", v.page().time)
    }

    @Test fun startPlannedUsesNetDurationNotTotal() {
        // BreakPlan(600,120) 的净时长是 480 秒，startPlanned 只按净时长建截止，不能再扣预留。
        val v = vm(FakeStore())
        v.startPlanned(BreakPlan(600, 120))
        assertEquals(wall + 480_000L, v.state!!.deadlineMs)
        assertEquals(120, v.state!!.reserveSec)
        assertEquals("08:00", v.page().time)
    }

    @Test fun startPlannedFiveMinuteNetCannotWalk() {
        // G1：5 分钟空档 + 2 分钟预留 → 净 180 秒，走不了示例往返，只能原地静休。
        val v = vm(FakeStore())
        v.startPlanned(BreakPlan(300, 120))
        assertEquals(wall + 180_000L, v.state!!.deadlineMs)
        val labels = v.commands().map { it.label }
        assertTrue(labels.none { it.contains("出发") })
        assertTrue(labels.any { it.startsWith("安静") })
    }

    @Test fun startPlannedFifteenMinuteNetIs780() {
        val v = vm(FakeStore())
        v.startPlanned(BreakPlan(900, 120))
        assertEquals(wall + 780_000L, v.state!!.deadlineMs)
        assertEquals("13:00", v.page().time)
    }

    @Test fun actionAdvancesAndQueuesEvent() {
        val store = FakeStore()
        val v = vm(store)
        v.startSession(480)
        assertNotNull(v.dispatch(Action.Walk))
        assertEquals(Phase.OUTBOUND, v.state!!.phase)
        assertEquals(1, store.snapshot!!.outbox.size)
        elapsed += 160_000
        wall += 160_000
        v.dispatch(Action.Arrive(Point.COURT))
        assertEquals("05:20", v.page().time)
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
        assertTrue(v2.shouldResumeTimer)
        assertEquals(deadlineBefore, v2.state!!.deadlineMs)
        assertEquals("07:30", v2.page().time)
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

    @Test fun restartRestoresWaitAndReturnAndUsesMonotonicTime() {
        val store = FakeStore()
        val v = vm(store)
        v.startSession()
        val start = wall
        v.dispatch(Action.Walk)
        wall += 160000
        elapsed += 160000
        v.dispatch(Action.Arrive(Point.COURT))
        fun reload(): WatchViewModel {
            val json = snapshotCodec.toJson(SnapshotDto.from(store.snapshot!!))
            store.snapshot = snapshotCodec.fromJson(json, SnapshotDto::class.java).toSnapshot()
            return vm(store)
        }
        val after = reload()
        assertEquals(start + 160000, after.state!!.waitSinceMs)
        wall -= 300000
        elapsed += 60000
        assertEquals("04:20", after.page().time)
        assertEquals(60L, after.dispatch(Action.WaitHere)!!.event!!.payload["waitSec"])
        wall = start + 220000
        after.dispatch(Action.Return)
        assertTrue(reload().state!!.returnFromKnownPoint)
        assertEquals(4, store.snapshot!!.outbox.size)
    }

    @Test fun staleTapDoesNotAdvanceNewPhase() {
        val v = vm(FakeStore())
        v.startSession()
        val actions = v.commands()
        actions.first().run()
        actions.last().run()
        assertEquals(Phase.OUTBOUND, v.state!!.phase)
        assertFalse(v.commands().any { "安静" in it.label })
    }

    @Test fun completedBreakSurvivesRebootAndWallClockCorrection() {
        val store = FakeStore()
        val v = vm(store)
        v.startSession()
        v.dispatch(Action.Walk)
        elapsed += 32000
        v.dispatch(Action.Home)
        v.dispatch(Action.StartRest(180))
        elapsed += 18000
        v.dispatch(Action.End)
        v.openFeedback()
        v.answerFeedback(null)
        v.answerFeedback(true)
        val result = v.state!!
        boot = "boot-2"
        elapsed = 10
        wall -= 7200000
        val restored = vm(store)
        assertTrue(restored.feedbackSaved)
        assertFalse(restored.shouldResumeTimer)
        assertEquals(result, restored.state)
        assertEquals(Phase.FINISHED, restored.state!!.phase)
        assertEquals(true, restored.willing)
        assertEquals(v.page(), restored.page())
        assertEquals(cn.songyixia.sync.BreakSummary.from(result),
            cn.songyixia.sync.BreakSummary.from(restored.state!!))
        restored.reset()
        assertFalse(vm(store).hasSession)
    }

    @Test fun clockJumpCannotResumeAnActiveBreak() {
        val store = FakeStore()
        vm(store).startSession()
        wall -= 300000
        assertFalse(vm(store).hasSession)
    }

    @Test fun skippedFeedbackIsSavedAndCancelledEditDoesNotReplaceIt() {
        val store = FakeStore()
        val v = vm(store)
        v.startSession()
        v.dispatch(Action.StartRest(20))
        v.dispatch(Action.End)
        v.openFeedback()
        v.answerFeedback(null)
        v.answerFeedback(null)
        val dto = SnapshotDto.from(store.snapshot!!)
        store.snapshot = snapshotCodec.fromJson(snapshotCodec.toJson(dto), SnapshotDto::class.java).toSnapshot()
        val restored = vm(store)
        assertTrue(restored.feedbackSaved)
        restored.openFeedback()
        restored.answerFeedback(true)
        restored.cancelFeedback()
        assertNull(restored.relaxed)
        assertEquals(WatchViewModel.Screen.STATE, restored.screen)
        assertNull(vm(store).relaxed)
    }

    @Test fun legacyFinishedSnapshotInfersAnAnsweredQuestion() {
        val dto = SnapshotDto.from(Snapshot(cn.songyixia.core.Demo.states.last(),
            cn.songyixia.core.ClockAnchor(wall, elapsed, boot), emptyList(), null, false))
        dto.feedbackSaved = null
        assertTrue(dto.toSnapshot().feedbackSaved)
        dto.willing = null
        assertFalse(dto.toSnapshot().feedbackSaved)
    }

    @Test fun savePendingAThenStartBRestartAndLateAckKeepsB() {
        val store = FakeStore()
        val pending = FakePendingStore()
        val v = vm(store, pending)
        v.startSession(480)
        v.dispatch(Action.Walk)
        elapsed += 30_000
        v.dispatch(Action.Home)
        v.dispatch(Action.End)
        assertEquals(Phase.FINISHED, v.state!!.phase)
        // 保存 A 为待发并清空当前快照
        assertTrue(v.saveCurrentAsPending())
        assertFalse(v.hasSession)
        val aId = pending.load().single().id
        // 开 B
        v.startPlanned(BreakPlan(600, 120))
        val bId = v.state!!.sessionId
        // 强停重开（同次开机）
        val v2 = vm(store, pending)
        assertTrue(v2.hasSession)
        assertEquals(bId, v2.state!!.sessionId)
        assertEquals(listOf(aId), v2.pendingSummaries().map { it.id })
        // A 回执迟到 → 只移除 A，B 的倒计时/状态不受影响
        v2.onPendingReceipt(aId, Status.COMMITTED)
        assertTrue(v2.pendingSummaries().isEmpty())
        assertEquals(bId, v2.state!!.sessionId)
        assertEquals(Phase.READY, v2.state!!.phase)
    }

    @Test fun savePendingWriteFailureStaysOnResult() {
        val store = FakeStore()
        val pending = FakePendingStore().apply { failWrites = true }
        val v = vm(store, pending)
        v.startSession(480)
        v.dispatch(Action.Walk)
        elapsed += 30_000
        v.dispatch(Action.Home)
        v.dispatch(Action.End)
        assertFalse(v.saveCurrentAsPending())   // 写失败
        assertTrue(v.hasSession)                // 留在结果页，未清当前轮
        assertTrue(pending.load().isEmpty())
    }

    @Test fun savePendingFullStaysOnResult() {
        val store = FakeStore()
        val pending = FakePendingStore()
        repeat(MAX_PENDING) {
            pending.save(BreakSummary(UUID.randomUUID().toString(), 1, 1, Outcome.EXITED))
        }
        val v = vm(store, pending)
        v.startSession(480)
        v.dispatch(Action.Walk)
        elapsed += 30_000
        v.dispatch(Action.Home)
        v.dispatch(Action.End)
        assertFalse(v.saveCurrentAsPending())   // 满 5 条
        assertTrue(v.hasSession)
        assertEquals(MAX_PENDING, pending.load().size)
    }

    @Test fun interruptedSaveMergeOnRestart() {
        // 进程在「已落盘待发、尚未清当前快照」之间被打断：重启后两处同 id 合并展示，不重复。
        val store = FakeStore()
        val pending = FakePendingStore()
        val v = vm(store, pending)
        v.startSession(480)
        v.dispatch(Action.Walk)
        elapsed += 30_000
        v.dispatch(Action.Home)
        v.dispatch(Action.End)
        pending.save(BreakSummary.from(v.state!!))   // 只落盘，没 reset
        val v2 = vm(store, pending)
        assertTrue(v2.hasSession)                    // 当前快照 A 仍在
        assertEquals(Phase.FINISHED, v2.state!!.phase)
        assertTrue(v2.pendingSummaries().isEmpty())  // 待发列表排除当前 A（合并）
    }
}
