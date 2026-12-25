package cn.songyixia.mobile.data

import android.content.Context
import androidx.room.*
import cn.songyixia.sync.BreakSummary
import cn.songyixia.sync.Status
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "reviews")
data class ReviewRow(
    @PrimaryKey val id: String,
    val walkSec: Int,
    val quietSec: Int,
    val outcome: String,
    val receivedMs: Long,
    val deleted: Boolean = false
)

@Dao
abstract class ReviewDao {
    @Query("SELECT * FROM reviews WHERE deleted = 0 ORDER BY receivedMs DESC")
    abstract fun active(): Flow<List<ReviewRow>>

    @Query("SELECT * FROM reviews WHERE id = :id")
    abstract fun find(id: String): ReviewRow?

    @Insert
    abstract fun insert(row: ReviewRow)

    @Query("UPDATE reviews SET deleted=1, walkSec=0, quietSec=0, outcome='', receivedMs=0 WHERE id=:id")
    abstract suspend fun delete(id: String)

    @Transaction
    open fun accept(summary: BreakSummary): Status {
        val old = find(summary.id)
        val row = ReviewRow(summary.id, summary.walkSec, summary.quietSec, summary.outcome.name,
            old?.receivedMs ?: System.currentTimeMillis())
        if (old?.deleted == true) return Status.DISCARDED
        if (old != null && old != row) return Status.CONFLICT
        if (old == null) insert(row)
        return Status.COMMITTED
    }
}

// Separate file ensures a demo reset never erases a real review or its deletion marker.
@Database(entities = [ReviewRow::class], version = 1, exportSchema = false)
abstract class ReviewDatabase : RoomDatabase() {
    abstract fun reviews(): ReviewDao

    companion object {
        @Volatile private var instance: ReviewDatabase? = null
        fun get(context: Context): ReviewDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, ReviewDatabase::class.java, "reviews.db")
                .build().also { instance = it }
        }
    }
}
