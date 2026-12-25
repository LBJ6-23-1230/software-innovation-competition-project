package cn.songyixia.mobile.data

import android.content.Context
import androidx.room.*

/**
 * 手机端 Room 表：events 存原始事件（去重、按序），control 存配对/授权与删除标记。
 * 活动段与回顾投影由 [RoomStore] 从事件按共享状态机（reduce）重放得出，不单独落表，
 * 保证「删除后从有效记录重算」。
 */
@Entity(tableName = "events", indices = [Index(value = ["sessionId", "seq"], unique = true)])
data class StoredEvent(
    @PrimaryKey val eventId: String,
    val sessionId: String,
    val seq: Int,
    val rev: Int,
    val body: String
)

@Entity(tableName = "control")
data class StoredControl(
    @PrimaryKey val sessionId: String,
    val pairEpoch: Int,
    val consentRev: Int,
    val deleted: Boolean
)

@Dao
interface EventDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(row: StoredEvent): Long

    @Query("SELECT * FROM events WHERE sessionId = :id ORDER BY seq")
    fun stream(id: String): List<StoredEvent>

    @Query("SELECT * FROM events WHERE eventId = :id")
    fun find(id: String): StoredEvent?

    @Query("SELECT * FROM events WHERE sessionId = :sessionId AND seq = :seq")
    fun findBySeq(sessionId: String, seq: Int): StoredEvent?

    @Query("DELETE FROM events WHERE sessionId = :id")
    fun clearSession(id: String)

    @Query("DELETE FROM events")
    fun clearAll()
}

@Dao
interface ControlDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(row: StoredControl)

    @Query("SELECT * FROM control WHERE sessionId = :id")
    fun get(id: String): StoredControl?

    @Query("DELETE FROM control")
    fun clearAll()
}

@Database(entities = [StoredEvent::class, StoredControl::class], version = 1, exportSchema = false)
abstract class EventDatabase : RoomDatabase() {
    abstract fun events(): EventDao
    abstract fun control(): ControlDao

    companion object {
        @Volatile private var instance: EventDatabase? = null
        fun build(context: Context): EventDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, EventDatabase::class.java, "songyixia.db")
                .build().also { instance = it }
        }
    }
}
