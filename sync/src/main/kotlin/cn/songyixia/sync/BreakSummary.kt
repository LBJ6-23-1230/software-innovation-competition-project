package cn.songyixia.sync

import cn.songyixia.core.*
import java.util.UUID

/** A separate protocol from the synthetic v1 event log. No wall time, route or feedback. */
data class BreakSummary(val id: String, val walkSec: Int, val quietSec: Int, val outcome: Outcome) {
    init {
        require(UUID.fromString(id).toString() == id)
        require(walkSec in 0..86400 && quietSec in 0..86400 && walkSec + quietSec <= 86400)
    }

    fun encode() = "$id|$walkSec|$quietSec|${outcome.name}".encodeToByteArray()
    fun receipt(status: Status) = "$id|${status.name}".encodeToByteArray()
    fun verify(bytes: ByteArray): Status = listOf(Status.COMMITTED, Status.DISCARDED, Status.CONFLICT)
        .firstOrNull { bytes.contentEquals(receipt(it)) } ?: Status.OFFLINE

    companion object {
        const val PATH = "/v2/break-summary"

        fun decode(bytes: ByteArray): BreakSummary {
            require(bytes.size in 1..80)
            val parts = bytes.decodeToString(throwOnInvalidSequence = true).split('|')
            require(parts.size == 4)
            val result = BreakSummary(parts[0], parts[1].toInt(), parts[2].toInt(), Outcome.valueOf(parts[3]))
            require(result.encode().contentEquals(bytes))
            return result
        }

        fun from(state: SessionState): BreakSummary {
            require(state.phase == Phase.FINISHED && state.segments.isNotEmpty())
            fun seconds(kind: Activity) = Math.toIntExact(state.segments.filter { it.activity == kind }
                .sumOf { requireNotNull(it.endMs) - it.startMs } / 1000)
            return BreakSummary(state.sessionId, seconds(Activity.WALK), seconds(Activity.QUIET),
                requireNotNull(state.outcome))
        }
    }
}
