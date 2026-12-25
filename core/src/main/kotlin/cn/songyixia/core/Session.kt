package cn.songyixia.core

enum class Scene { CLASS_BREAK, STUDY, AFTER_TASK, BEDTIME }
enum class Phase { READY, OUTBOUND, AT_POINT, RETURNING, HOME, RESTING, FINISHED }
enum class Activity { QUIET, LISTEN, WALK, WALK_THEN_REST }
enum class Outcome { CONFIRMED, EXITED, TIMEOUT }
enum class Point(val wire: String) { COURT("court"), SHADE("shade") }

data class RouteCosts(
    val outboundSec: Int,
    val returnSec: Int,
    val nextSec: Int? = null,
    val farReturnSec: Int? = null,
    val stopSec: Int = 0,
    val version: String = "demo-v1",
    val validUntilMs: Long = Long.MAX_VALUE,
    val origin: String = "study"
) {
    init {
        require(origin.isNotBlank() && version.isNotBlank())
        require((nextSec == null) == (farReturnSec == null))
        require(listOfNotNull(outboundSec, returnSec, nextSec, farReturnSec).all { it in 1..86400 })
        require(stopSec in 0..86400)
    }
}

data class Segment(val activity: Activity, val startMs: Long, val endMs: Long? = null)

data class SessionState(
    val sessionId: String,
    val scene: Scene,
    val startMs: Long,
    val originalDeadlineMs: Long,
    val route: RouteCosts? = null,
    val origin: String = "study",
    val reserveSec: Int = 0,
    val deadlineMs: Long = originalDeadlineMs,
    val version: Int = 0,
    val lastMs: Long = startMs,
    val phase: Phase = Phase.READY,
    val point: Point? = null,
    val target: Point = Point.COURT,
    val atOrigin: Boolean = true,
    val canLeave: Boolean = true,
    val routeOpen: Boolean = true,
    val declinedWalk: Boolean = false,
    val reminders: Boolean = false,
    val quiet: Boolean = false,
    val segments: List<Segment> = emptyList(),
    val restUntilMs: Long? = null,
    val outcome: Outcome? = null,
    val waitSinceMs: Long? = null,
    val returnFromKnownPoint: Boolean = false
) {
    init {
        require(sessionId.isNotBlank() && reserveSec >= 0 && lastMs >= startMs)
    }
    val mayNotify get() = reminders && !quiet && scene != Scene.BEDTIME && phase != Phase.FINISHED
}

sealed interface Action {
    data object Walk : Action
    data object DeclineWalk : Action
    data class Arrive(val point: Point) : Action
    data object WaitHere : Action
    data object Continue : Action
    data object Return : Action
    data object Lost : Action
    data object Home : Action
    data class StartRest(val durationSec: Int, val kind: Activity = Activity.QUIET) : Action
    data class ChangeDeadline(val deadlineMs: Long, val reason: String, val confirmed: Boolean = false) : Action
    data object End : Action
    data object Exit : Action
}

enum class EventType {
    WALK_STARTED, WALK_DECLINED, LANDMARK_CONFIRMED, STILL_HERE, LEG_STARTED,
    RETURN_STARTED, LOCATION_LOST, RETURN_CONFIRMED, REST_STARTED, DEADLINE_CHANGED, SESSION_ENDED
}
data class DomainEvent(
    val sessionId: String, val seq: Int, val atMs: Long, val type: EventType, val payload: Map<String, Any>
)
enum class ErrorCode { STALE, CLOCK_REVERSED, FINISHED, INVALID_ACTION, NEED_CONFIRMATION, NO_BUDGET }
data class Transition(val state: SessionState, val event: DomainEvent? = null, val error: ErrorCode? = null) {
    val accepted get() = event != null
}
