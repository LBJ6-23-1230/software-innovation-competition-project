package cn.songyixia.mobile.data

import cn.songyixia.core.*
import cn.songyixia.sync.Envelope

/** 把一条事件还原成产生它的动作，用于按共享状态机重放会话。 */
fun DomainEvent.toAction(): Action = when (type) {
    EventType.WALK_STARTED -> Action.Walk
    EventType.WALK_DECLINED -> Action.DeclineWalk
    EventType.LANDMARK_CONFIRMED -> Action.Arrive(
        Point.entries.first { it.wire == payload["point"] as String })
    EventType.STILL_HERE -> Action.WaitHere
    EventType.LEG_STARTED -> Action.Continue
    EventType.RETURN_STARTED -> Action.Return
    EventType.LOCATION_LOST -> Action.Lost
    EventType.RETURN_CONFIRMED -> Action.Home
    EventType.REST_STARTED -> Action.StartRest(
        (payload["durationSec"] as Number).toInt(),
        (payload["kind"] as? String)?.let { Activity.valueOf(it) } ?: Activity.QUIET
    )
    EventType.DEADLINE_CHANGED -> Action.ChangeDeadline(
        (payload["deadlineMs"] as Number).toLong(),
        payload["reason"] as String,
        confirmed = true
    )
    EventType.SESSION_ENDED ->
        if (payload["outcome"] == Outcome.EXITED.name) Action.Exit else Action.End
}

/** 按 seq 从初始状态重放一组事件，得到会话投影（阶段、活动段、余量）。 */
fun replayProjection(initial: SessionState, events: List<Envelope>): SessionState {
    var state = initial
    events.sortedBy { it.event.seq }.forEach { e ->
        val step = reduce(state, e.event.toAction(), e.event.atMs)
        require(step.accepted) { "Event ${e.eventId} is not reproducible from current state" }
        state = step.state
    }
    return state
}

/** 连续序号前缀：从 1 开始数到第一个缺口。 */
fun contiguousSeq(seqs: Collection<Int>): Int {
    val set = seqs.toSet()
    var k = 0
    while (set.contains(k + 1)) k++
    return k
}
