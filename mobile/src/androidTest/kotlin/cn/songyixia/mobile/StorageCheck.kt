package cn.songyixia.mobile

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import androidx.room.Room
import cn.songyixia.core.Demo
import cn.songyixia.mobile.data.*
import cn.songyixia.sync.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.util.UUID

/** Offline on-device smoke check. Uses fresh, isolated databases, never the app history. */
class StorageCheck : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val result = runCatching { runBlocking { verifyStorage() } }
        val output = result.exceptionOrNull()?.stackTraceToString() ?: "PASS Room gap, reopen, deletion, summary"
        finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
            Bundle().apply { putString(REPORT_KEY_STREAMRESULT, output) })
    }

    private inline fun <T : androidx.room.RoomDatabase> T.withDatabase(block: (T) -> Unit) {
        try { block(this) } finally { close() }
    }

    private suspend fun verifyStorage() {
        val ctx = targetContext
        val demo = ctx.assets.open("demo-01.json").bufferedReader().use { Scenario(it.readText()) }
        val name = "check-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(ctx, EventDatabase::class.java, name).build()
        try {
            open().withDatabase { db ->
                val store = RoomStore(db, demo)
                // A conflicting later sequence must not leave earlier events committed.
                val last = demo.stream.last()
                db.events().insert(StoredEvent("other", demo.sessionId, last.event.seq, 1, Contract.encode(last)))
                check(store.importDemo(demo.stream).status == Status.CONFLICT)
                check(db.events().stream(demo.sessionId).single().eventId == "other")
                store.reset()
                val first = demo.stream.first()
                check(store.receive(first.copy(consentRev = 1)).status == Status.DISCARDED)
                repeat(2) { check(store.receive(demo.stream[1]).status == Status.GAP) }
                check(store.receive(first).status == Status.COMMITTED)
                check(store.receive(demo.stream[1]).status == Status.COMMITTED)
                val replay = Replay(demo, store)
                repeat(2) { check(replay.load().count == 7) }
            }
            open().withDatabase { db ->
                val replay = Replay(demo, RoomStore(db, demo))
                check(replay.current().state == Demo.states.last())
                replay.delete()
            }
            open().withDatabase { db ->
                val replay = Replay(demo, RoomStore(db, demo))
                check(replay.load().lastAck?.status == Status.DISCARDED)
                check(replay.current().count == 0)
                check(replay.reset().count == 0)
                check(replay.next().count == 1)
            }
        } finally {
            ctx.deleteDatabase(name)
        }

        Room.inMemoryDatabaseBuilder(ctx, ReviewDatabase::class.java).build().withDatabase { db ->
            val dao = db.reviews()
            val summary = BreakSummary.from(Demo.states.last().copy(sessionId = UUID.randomUUID().toString()))
            check(dao.accept(summary) == Status.COMMITTED)
            val firstMs = dao.active().first().single().receivedMs
            check(dao.accept(summary) == Status.COMMITTED)                    // same ID, same content
            check(dao.active().first().single().receivedMs == firstMs)        // re-send keeps receivedMs
            check(dao.accept(summary.copy(walkSec = 90)) == Status.CONFLICT)  // same ID, different content
            check(dao.active().first().single().walkSec == 410)               // conflict never overwrites
            // Resetting the synthetic demo store must not touch real watch summaries.
            Room.inMemoryDatabaseBuilder(ctx, EventDatabase::class.java).build().withDatabase { eventDb ->
                RoomStore(eventDb, demo).reset()
            }
            check(dao.active().first().single().walkSec == 410)
            dao.delete(summary.id)
            check(dao.active().first().isEmpty())
            check(dao.accept(summary) == Status.DISCARDED)                    // deleted summary rejected
        }
    }
}
