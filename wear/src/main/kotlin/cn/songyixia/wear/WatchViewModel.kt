package cn.songyixia.wear

import cn.songyixia.core.*
import cn.songyixia.sync.BreakSummary
import cn.songyixia.sync.Status

/**
 * B3 腕上驱动：真实时钟 + 离线快照。每次点击派发一个 Action 到共享 reducer，成功后在同一
 * 事务里落盘（SessionState + 时钟锚点 + 待发事件 outbox + 双问反馈），重启后经 ClockAnchor
 * 校验恢复，截止时间不变。
 *
 * One tap dispatches exactly one [Action] through [reduce], then persists the new snapshot.
 * Time is the real wall clock; a monotonic elapsed clock backs the restore anchor.
 */
class WatchViewModel(
    private val wallClock: () -> Long,
    private val elapsedClock: () -> Long,
    private val bootId: () -> String,
    private val store: WatchStore,
    private val pendingStore: PendingSummaryStore,
) {
    var controller: SessionController? = null
        private set
    var relaxed: Boolean? = null
        private set
    var willing: Boolean? = null
        private set
    var feedbackSaved = false
        private set
    private var draftRelaxed: Boolean? = null
    private var outbox: MutableList<DomainEvent> = mutableListOf()

    enum class Screen { STATE, FEEDBACK }
    var screen: Screen = Screen.STATE
        private set
    var feedbackQuestion: Int = 0
        private set

    val hasSession: Boolean get() = controller != null
    val state: SessionState? get() = controller?.state
    val shouldResumeTimer: Boolean get() = hasSession && state?.phase != Phase.FINISHED
    val pendingCount: Int get() = outbox.size
    private var anchor: ClockAnchor? = null
    val nowMs: Long get() = state?.takeIf { it.phase == Phase.FINISHED }?.lastMs
        ?: anchor?.let { it.wallMs + (elapsedClock() - it.elapsedMs).coerceAtLeast(0) } ?: wallClock()

    init {
        restore()
    }

    // ---- lifecycle ----

    /** Only a running session depends on the old boot and monotonic clock. */
    fun restore() {
        val snap = store.load() ?: return
        val now = wallClock()
        val projected = snap.anchor.restore(now, elapsedClock(), bootId())
        if (snap.state.phase != Phase.FINISHED && projected == null) {
            // Rebooted or the wall clock jumped: discard rather than trust a stale deadline.
            store.clear()
            return
        }
        anchor = snap.anchor
        controller = newController(snap.state)
        outbox = snap.outbox.toMutableList()
        relaxed = snap.relaxed
        willing = snap.willing
        feedbackSaved = snap.feedbackSaved
        screen = Screen.STATE
    }

    fun startSession(budgetSec: Int = 480, reserveSec: Int = 120) {
        require(budgetSec > 0 && reserveSec >= 0)
        check(!hasSession)
        val now = wallClock()
        anchor = ClockAnchor(now, elapsedClock(), bootId())
        val state = SessionState(
            sessionId = java.util.UUID.randomUUID().toString(),
            scene = Scene.CLASS_BREAK,
            startMs = now,
            originalDeadlineMs = now + budgetSec * 1000L,
            route = RouteCosts(160, 190, 50, 250),
            reserveSec = reserveSec
        )
        outbox = mutableListOf()
        relaxed = null
        willing = null
        feedbackSaved = false
        draftRelaxed = null
        screen = Screen.STATE
        controller = newController(state)
        persist(state, outbox.toList())
    }

    /**
     * v0.3.0 课间选时入口：用 BreakPlan 的净时长开一轮。
     * [BreakPlan.netSec] 已扣除预留，直接作为 budgetSec，不能再扣一次。
     */
    fun startPlanned(plan: BreakPlan) {
        startSession(budgetSec = plan.netSec, reserveSec = plan.reserveSec)
    }

    // ---- pending summaries (v0.3.0 B3) ----

    /** 待发摘要列表，排除与当前已结束轮同 id 的条目（重启两处同 id 合并展示）。 */
    fun pendingSummaries(): List<BreakSummary> {
        val currentId = state?.takeIf { it.phase == Phase.FINISHED }?.sessionId
        return pendingStore.load().filter { it.id != currentId }
    }

    val pendingSummaryCount: Int get() = pendingSummaries().size

    /** 保存当前已结束轮为待发摘要并清空当前快照。先落盘、成功才清；写失败或已满返回 false。 */
    fun saveCurrentAsPending(): Boolean {
        val s = state ?: return false
        if (s.phase != Phase.FINISHED || s.segments.isEmpty()) return false
        val summary = runCatching { BreakSummary.from(s) }.getOrNull() ?: return false
        if (!pendingStore.save(summary)) return false
        reset()
        return true
    }

    /** 明确放弃一条待发摘要。 */
    fun abandonPending(id: String) {
        pendingStore.remove(id)
    }

    /** 收到回执：成功或已删除移除对应待发项；冲突/离线保留可重试。 */
    fun onPendingReceipt(id: String, status: Status) {
        if (status == Status.COMMITTED || status == Status.DISCARDED) {
            pendingStore.remove(id)
        }
    }

    fun reset() {
        anchor = null
        controller = null
        outbox = mutableListOf()
        relaxed = null
        willing = null
        feedbackSaved = false
        draftRelaxed = null
        screen = Screen.STATE
        feedbackQuestion = 0
        store.clear()
    }

    // ---- actions ----

    fun dispatch(action: Action): Transition? {
        val c = controller ?: return null
        return c.dispatch(c.state.version, action)
    }

    fun openFeedback() {
        if (controller?.state?.phase == Phase.FINISHED) {
            screen = Screen.FEEDBACK
            draftRelaxed = null
            feedbackQuestion = 1
        }
    }

    fun answerFeedback(value: Boolean?) {
        if (screen != Screen.FEEDBACK) return
        when (feedbackQuestion) {
            1 -> { draftRelaxed = value; feedbackQuestion = 2 }
            2 -> {
                relaxed = draftRelaxed
                willing = value
                feedbackSaved = true
                feedbackQuestion = 0
                screen = Screen.STATE
                controller?.state?.let { persist(it, outbox.toList()) }
            }
        }
    }

    fun cancelFeedback() {
        feedbackQuestion = 0
        draftRelaxed = null
        screen = Screen.STATE
    }

    // ---- presentation ----

    fun page(): WatchPage {
        val c = controller ?: return WatchPage("青禾心伴", "未开始", "开始一段课间休息", "开始")
        return watchPage(c.state, nowMs.coerceAtLeast(c.state.lastMs))
    }

    data class Command(val label: String, val run: () -> Unit)

    fun commands(): List<Command> {
        val s = state ?: return emptyList()
        val now = nowMs.coerceAtLeast(s.lastMs)
        val d = decide(s, now)
        val page = watchPage(s, now)
        fun button(label: String, action: Action) = Command(label) {
            if (state?.sessionId == s.sessionId) controller?.dispatch(s.version, action)
        }
        return buildList {
            when (s.phase) {
                Phase.READY -> {
                    if (d.canWalk) add(button(page.primary, Action.Walk))
                    if (!s.declinedWalk && d.canWalk) add(button("本轮不走了", Action.DeclineWalk))
                    else RestPolicy.offer(d.remainingSec)?.let { add(button("安静 $it 秒", Action.StartRest(it))) }
                }
                Phase.OUTBOUND -> {
                    if (d.recommendation == Recommendation.ON_ROUTE) add(button(page.primary, Action.Arrive(s.target)))
                    add(button("现在回去", Action.Return))
                }
                Phase.AT_POINT -> {
                    add(button("现在回去", Action.Return))
                    if (d.recommendation == Recommendation.CAN_CONTINUE) add(button("去树荫口", Action.Continue))
                    if (s.point != null && d.remainingSec > 0) add(button("确认仍在这里", Action.WaitHere))
                    if (s.point != null) add(button("位置不确定", Action.Lost))
                }
                Phase.RETURNING -> add(button("已回到座位", Action.Home))
                Phase.HOME -> {
                    d.restSec?.let { add(button("安静 $it 秒", Action.StartRest(it))) }
                    add(button("结束", Action.End))
                }
                Phase.RESTING -> add(button(page.primary, Action.End))
                Phase.FINISHED -> if (s.segments.isNotEmpty()) {
                    add(Command("填写反馈") { openFeedback() })
                }
            }
            if (s.phase !in listOf(Phase.HOME, Phase.RESTING, Phase.FINISHED))
                add(button("结束本轮", Action.Exit))
        }
    }

    // ---- persistence ----

    private fun newController(initial: SessionState): SessionController =
        SessionController(initial, Clock { nowMs }, SessionStore { _, next, event ->
            persist(next, outbox + event)
            outbox += event
        })

    private fun persist(state: SessionState, outboxList: List<DomainEvent>) {
        store.save(Snapshot(state, checkNotNull(anchor), outboxList, relaxed, willing, feedbackSaved))
    }
}
