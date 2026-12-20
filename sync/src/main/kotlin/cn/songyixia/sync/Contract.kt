package cn.songyixia.sync

import cn.songyixia.core.*
import com.google.gson.JsonObject
import com.google.gson.GsonBuilder
import com.google.gson.Strictness

data class Envelope(
    val eventId: String, val event: DomainEvent, val pairEpoch: Int,
    val consentRev: Int, val rev: Int = 1, val dataset: String = "synthetic"
) {
    init {
        require(eventId.isNotBlank() && event.seq > 0 && event.sessionId.isNotBlank())
        require(rev > 0 && pairEpoch > 0 && consentRev > 0 && event.atMs >= 0)
        require(dataset == "synthetic") { "v1 integration sandbox accepts synthetic events only" }
    }
}

/** No reflection on Android model classes. Unknown schema or unsupported events fail closed. */
object Contract {
    private val json = GsonBuilder().setStrictness(Strictness.STRICT).create()

    private fun JsonObject.str(field: String): String {
        val value = requireNotNull(get(field)).asJsonPrimitive
        require(value.isString)
        return value.asString
    }
    private fun JsonObject.long(field: String): Long {
        val value = requireNotNull(get(field)).asJsonPrimitive
        require(value.isNumber)
        return value.asString.toLong()
    }
    private fun JsonObject.int(field: String) = Math.toIntExact(long(field))

    fun decode(source: String): Envelope = decode(json.fromJson(source, JsonObject::class.java))
    private fun decode(j: JsonObject): Envelope {
        require(j.int("schema") == 1) { "Unknown schema" }
        val payload = j.getAsJsonObject("payload")
        require(payload.long("elapsedSec") >= 0 && payload.int("remainingSec") >= 0)
        val data = payload.entrySet().associate { (k, entry) ->
            val v = entry.asJsonPrimitive
            val field: Any = when {
                v.isBoolean -> v.asBoolean
                v.isString -> v.asString
                else -> v.asString.toLong()
            }
            k to field
        }
        val type = EventType.valueOf(j.str("type"))
        when (type) {
            EventType.WALK_STARTED -> {
                Scene.valueOf(payload.str("scene"))
                require(payload.str("origin").isNotBlank())
                require(payload.int("budgetSec") > 0 && payload.int("reserveSec") >= 0)
                require(payload.long("deadlineMs") >= j.long("atMs"))
            }
            EventType.LANDMARK_CONFIRMED, EventType.STILL_HERE -> {
                require(Point.entries.any { it.wire == payload.str("point") })
                require(data["canContinue"] is Boolean)
                if (type == EventType.STILL_HERE) require(payload.int("waitSec") >= 0)
            }
            EventType.RETURN_STARTED -> {
                val from = payload.str("point")
                require(from == "unknown" || Point.entries.any { it.wire == from })
            }
            EventType.RETURN_CONFIRMED -> require(payload.str("routeVersion").isNotBlank())
            EventType.REST_STARTED -> {
                require(payload.int("durationSec") in 1..payload.int("remainingSec"))
                if (payload.has("kind")) require(payload.str("kind") in listOf("LISTEN", "QUIET"))
            }
            EventType.SESSION_ENDED -> Outcome.valueOf(payload.str("outcome"))
            EventType.DEADLINE_CHANGED -> {
                require(payload.str("reason").isNotBlank())
                require(payload.long("deadlineMs") >= 0)
            }
            EventType.LEG_STARTED -> require(Point.entries.any { it.wire == payload.str("target") })
            EventType.LOCATION_LOST, EventType.WALK_DECLINED -> Unit
        }
        return Envelope(j.str("eventId"), DomainEvent(j.str("sessionId"), j.int("seq"),
            j.long("atMs"), type, data), j.int("pairEpoch"), j.int("consentRev"), j.int("rev"), j.str("dataset"))
    }

    fun encode(e: Envelope): String = JsonObject().apply {
        addProperty("schema", 1)
        addProperty("dataset", e.dataset)
        addProperty("pairEpoch", e.pairEpoch)
        addProperty("consentRev", e.consentRev)
        addProperty("sessionId", e.event.sessionId)
        addProperty("eventId", e.eventId)
        addProperty("seq", e.event.seq)
        addProperty("rev", e.rev)
        addProperty("type", e.event.type.name)
        addProperty("atMs", e.event.atMs)
        add("payload", JsonObject().apply {
            e.event.payload.forEach { (key, value) ->
                when (value) {
                    is Number -> addProperty(key, value)
                    is Boolean -> addProperty(key, value)
                    is String -> addProperty(key, value)
                    else -> error("Non-scalar payload: $key")
                }
            }
        })
    }.toString()

    fun batch(text: String): List<Envelope> =
        json.fromJson(text, JsonObject::class.java).getAsJsonArray("events").map { decode(it.asJsonObject) }
}
