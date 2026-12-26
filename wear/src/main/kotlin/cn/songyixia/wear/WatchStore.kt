package cn.songyixia.wear

import android.content.Context
import androidx.core.content.edit
import cn.songyixia.core.ClockAnchor
import cn.songyixia.core.DomainEvent
import cn.songyixia.core.EventType
import cn.songyixia.core.SessionState
import com.google.gson.GsonBuilder
import com.google.gson.ToNumberPolicy

/**
 * What the watch persists for offline recovery (B3): the state machine snapshot, the clock
 * anchor used to validate it after a restart, the pending outbox and the two feedback answers.
 */
data class Snapshot(
    val state: SessionState,
    val anchor: ClockAnchor,
    val outbox: List<DomainEvent>,
    val relaxed: Boolean?,
    val willing: Boolean?,
    val feedbackSaved: Boolean = relaxed != null || willing != null
)

interface WatchStore {
    fun load(): Snapshot?
    fun save(snapshot: Snapshot)
    fun clear()
}

/**
 * SharedPreferences + Gson backend. The DTOs below use plain classes with `var` fields so Gson
 * can round-trip them without Kotlin reflection (no no-arg data-class constructor needed).
 */
class PrefsWatchStore(context: Context) : WatchStore {
    private val prefs = context.getSharedPreferences("syx_watch_state", Context.MODE_PRIVATE)
    private val gson = snapshotCodec

    override fun load(): Snapshot? {
        val raw = prefs.getString(KEY, null) ?: return null
        val dto = runCatching { gson.fromJson(raw, SnapshotDto::class.java) }.getOrNull() ?: return null
        return runCatching { dto.toSnapshot() }.getOrNull()
    }

    override fun save(snapshot: Snapshot) {
        prefs.edit { putString(KEY, gson.toJson(SnapshotDto.from(snapshot))) }
    }

    override fun clear() {
        prefs.edit { remove(KEY) }
    }

    private companion object {
        const val KEY = "snapshot_v1"
    }
}

internal val snapshotCodec = GsonBuilder().setObjectToNumberStrategy(ToNumberPolicy.LONG_OR_DOUBLE).create()

class SnapshotDto {
    var sessionId: String = ""
    var scene: String = ""
    var startMs: Long = 0
    var originalDeadlineMs: Long = 0
    var reserveSec: Int = 120
    var deadlineMs: Long = 0
    var version: Int = 0
    var lastMs: Long = 0
    var phase: String = ""
    var point: String? = null
    var target: String = ""
    var waitSinceMs: Long? = null
    var returnFromKnownPoint: Boolean = false
    var origin: String = "study"
    var routeOrigin: String = "study"
    var atOrigin: Boolean = true
    var canLeave: Boolean = true
    var routeOpen: Boolean = true
    var declinedWalk: Boolean = false
    var reminders: Boolean = false
    var quiet: Boolean = false
    var restUntilMs: Long? = null
    var outcome: String? = null
    var segments: MutableList<SegmentDto> = mutableListOf()
    // route
    var routeOutboundSec: Int = 0
    var routeReturnSec: Int = 0
    var routeNextSec: Int? = null
    var routeFarReturnSec: Int? = null
    var routeStopSec: Int = 0
    var routeVersion: String = "demo-v1"
    var routeValidUntilMs: Long = Long.MAX_VALUE
    var hasRoute: Boolean = false
    // anchor
    var anchorWallMs: Long = 0
    var anchorElapsedMs: Long = 0
    var anchorBootId: String = ""
    // outbox
    var outbox: MutableList<EventDto> = mutableListOf()
    // feedback
    var relaxed: Boolean? = null
    var willing: Boolean? = null
    var feedbackSaved: Boolean? = null

    fun toSnapshot(): Snapshot {
        val route = if (hasRoute) cn.songyixia.core.RouteCosts(
            routeOutboundSec, routeReturnSec, routeNextSec, routeFarReturnSec,
            routeStopSec, routeVersion, routeValidUntilMs, routeOrigin
        ) else null
        val state = SessionState(
            sessionId = sessionId,
            scene = cn.songyixia.core.Scene.valueOf(scene),
            startMs = startMs,
            originalDeadlineMs = originalDeadlineMs,
            route = route,
            reserveSec = reserveSec,
            deadlineMs = deadlineMs,
            version = version,
            lastMs = lastMs,
            phase = cn.songyixia.core.Phase.valueOf(phase),
            point = point?.let { cn.songyixia.core.Point.valueOf(it) },
            target = cn.songyixia.core.Point.valueOf(target),
            origin = origin,
            waitSinceMs = waitSinceMs,
            returnFromKnownPoint = returnFromKnownPoint,
            atOrigin = atOrigin,
            canLeave = canLeave,
            routeOpen = routeOpen,
            declinedWalk = declinedWalk,
            reminders = reminders,
            quiet = quiet,
            segments = segments.map { cn.songyixia.core.Segment(
                cn.songyixia.core.Activity.valueOf(it.activity), it.startMs, it.endMs) },
            restUntilMs = restUntilMs,
            outcome = outcome?.let { cn.songyixia.core.Outcome.valueOf(it) }
        )
        return Snapshot(
            state = state,
            anchor = ClockAnchor(anchorWallMs, anchorElapsedMs, anchorBootId),
            outbox = outbox.map { it.toEvent() },
            relaxed = relaxed,
            willing = willing,
            feedbackSaved = feedbackSaved ?: (relaxed != null || willing != null)
        )
    }

    companion object {
        fun from(s: Snapshot): SnapshotDto = SnapshotDto().apply {
            val st = s.state
            sessionId = st.sessionId
            scene = st.scene.name
            startMs = st.startMs
            originalDeadlineMs = st.originalDeadlineMs
            reserveSec = st.reserveSec
            deadlineMs = st.deadlineMs
            version = st.version
            lastMs = st.lastMs
            phase = st.phase.name
            point = st.point?.name
            target = st.target.name
            origin = st.origin
            waitSinceMs = st.waitSinceMs
            returnFromKnownPoint = st.returnFromKnownPoint
            atOrigin = st.atOrigin
            canLeave = st.canLeave
            routeOpen = st.routeOpen
            declinedWalk = st.declinedWalk
            reminders = st.reminders
            quiet = st.quiet
            restUntilMs = st.restUntilMs
            outcome = st.outcome?.name
            segments = st.segments.map {
                SegmentDto().apply { activity = it.activity.name; startMs = it.startMs; endMs = it.endMs }
            }.toMutableList()
            hasRoute = st.route != null
            st.route?.let {
                routeOutboundSec = it.outboundSec
                routeReturnSec = it.returnSec
                routeNextSec = it.nextSec
                routeFarReturnSec = it.farReturnSec
                routeStopSec = it.stopSec
                routeVersion = it.version
                routeOrigin = it.origin
                routeValidUntilMs = it.validUntilMs
            }
            anchorWallMs = s.anchor.wallMs
            anchorElapsedMs = s.anchor.elapsedMs
            anchorBootId = s.anchor.bootId
            outbox = s.outbox.map { e ->
                EventDto().apply {
                    sessionId = e.sessionId; seq = e.seq; atMs = e.atMs; type = e.type.name
                    payload = e.payload.mapValues { it.value }.toMutableMap()
                }
            }.toMutableList()
            relaxed = s.relaxed
            willing = s.willing
            feedbackSaved = s.feedbackSaved
        }
    }
}

class SegmentDto {
    var activity: String = ""
    var startMs: Long = 0
    var endMs: Long? = null
}

class EventDto {
    var sessionId: String = ""
    var seq: Int = 0
    var atMs: Long = 0
    var type: String = ""
    var payload: MutableMap<String, Any> = mutableMapOf()

    fun toEvent(): DomainEvent =
        DomainEvent(sessionId, seq, atMs, EventType.valueOf(type), payload.toMap())
}
