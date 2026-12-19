package cn.songyixia.mobile.data

import androidx.room.*

/** Schema starting point only. Do not emit real ACKs until the projection and controls commit too. */
@Entity(tableName = "events", indices = [Index(value = ["sessionId", "seq"], unique = true)])
data class StoredEvent(
    @PrimaryKey val eventId: String, val sessionId: String, val seq: Int, val rev: Int, val body: String
)
@Dao
interface EventDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(row: StoredEvent): Long

    @Query("SELECT * FROM events WHERE sessionId = :id ORDER BY seq")
    fun stream(id: String): List<StoredEvent>

    @Query("SELECT * FROM events WHERE eventId = :id")
    fun find(id: String): StoredEvent?
}

@Database(entities = [StoredEvent::class], version = 1, exportSchema = false)
abstract class EventDatabase : RoomDatabase() {
    abstract fun events(): EventDao
}
