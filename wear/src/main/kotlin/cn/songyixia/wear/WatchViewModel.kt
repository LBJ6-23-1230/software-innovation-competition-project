package cn.songyixia.wear

import cn.songyixia.core.*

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
) {
    var controller: SessionController? = null
        private set
    var relaxed: Boolean? = null
        private set
    var willing: Boolean? = null
        private set
    private var outbox: MutableList<DomainEvent> = mutableListOf()

    enum class Screen { STATE, FEEDBACK }
    var screen: Screen = Screen.STATE
        private set
    var feedbackQuestion: Int = 0
        private set

    val hasSession: Boolean get() = controller != null
    val state: SessionState? get() = controller?.state
    val pendingCount: Int get() = outbox.size
    val nowMs: Long get() = wallClock()

    init {
        restore()
    }

    // ---- lifecycle ----

    /** Restore a persisted session if the clock anchor still validates (B3: 重开截止不变). */
    fun restore() {
        val snap = store.load() ?: return
        val now = wallClock()
        val projected = snap.anchor.restore(now, elapsedClock(), bootId())
        if (projected == null) {
            // Rebooted or the wall clock jumped: discard rather than trust a stale deadline.
            store.clear()
            return
        }
        controller = newController(snap.state)
        outbox = snap.outbox.toMutableList()
        relaxed = snap.relaxed
        willing = snap.willing
        screen = Screen.STATE
    }

    fun startSession(budgetSec: Int = 480, reserveSec: Int = 120) {
        val now = wallClock()
        val state = SessionState(
            sessionId = "live-${now}",
            scene = Scene.CLASS_BREAK,
            startMs = now,
            originalDeadlineMs = now + budgetSec * 1000L,
            route = RouteCosts(160, 190, 50, 250),
            reserveSec = reserveSec
        )
        outbox = mutableListOf()
        relaxed = null
        willing = null
        screen = Screen.STATE
        controller = newController(state)
        persist(state, outbox.toList())
    }

    fun reset() {
        controller = null
        outbox = mutableListOf()
        relaxed = null
        willing = null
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
            feedbackQuestion = 1
        }
    }

    fun answerFeedback(value: Boolean?) {
        if (screen != Screen.FEEDBACK) return
        when (feedbackQuestion) {
            1 -> { relaxed = value; feedbackQuestion = 2 }
            2 -> {
                willing = value
                feedbackQuestion = 0
                screen = Screen.STATE
                controller?.state?.let { persist(it, outbox.toList()) }
            }
        }
    }

    // ---- presentation ----

    fun page(): WatchPage {
        val c = controller ?: return WatchPage("松一下", "未开始", "开始一段课间休息", "开始")
        return watchPage(c.state, nowMs.coerceAtLeast(c.state.lastMs))
    }

    data class Command(val label: String, val run: () -> Unit)

    fun commands(): List<Command> {
        val c = controller ?: return emptyList()
        val s = c.state
        val d = decide(s, nowMs.coerceAtLeast(s.lastMs))
        return when (s.phase) {
            Phase.READY -> buildList {
                if (s.declinedWalk) {
                    add(Command("结束本轮") { dispatch(Action.Exit) })
                } else {
                    if (d.canWalk) add(Command("出发去中庭") { dispatch(Action.Walk) })
                    add(Command("本轮不走了") { dispatch(Action.DeclineWalk) })
                }
            }
            Phase.OUTBOUND -> listOf(Command("已到中庭") { dispatch(Action.Arrive(s.target)) })
            Phase.AT_POINT -> when (d.recommendation) {
                Recommendation.CAN_CONTINUE -> listOf(
                    Command("排队 60 秒") { dispatch(Action.WaitHere) },
                    Command("现在回去") { dispatch(Action.Return) }
                )
                else -> listOf(Command("现在回去") { dispatch(Action.Return) })
            }
            Phase.RETURNING -> listOf(Command("已回到座位") { dispatch(Action.Home) })
            Phase.HOME -> buildList {
                d.restSec?.let { add(Command("安静 $it 秒") { dispatch(Action.StartRest(it)) }) }
                add(Command("结束") { dispatch(Action.End) })
            }
            Phase.RESTING -> listOf(Command("到时确认结束") { dispatch(Action.End) })
            Phase.FINISHED -> listOf(
                Command("填写反馈") { openFeedback() },
                Command("重新开始") { reset() }
            )
        }
    }

    // ---- persistence ----

    private fun newController(initial: SessionState): SessionController =
        SessionController(initial, Clock { wallClock() }, SessionStore { _, next, event ->
            outbox += event
            persist(next, outbox.toList())
        })

    private fun persist(state: SessionState, outboxList: List<DomainEvent>) {
        store.save(Snapshot(state, ClockAnchor(wallClock(), elapsedClock(), bootId()), outboxList, relaxed, willing))
    }
}
