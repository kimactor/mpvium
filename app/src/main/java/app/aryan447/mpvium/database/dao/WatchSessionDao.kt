package app.aryan447.mpvium.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import app.aryan447.mpvium.database.entities.WatchSessionEntity

data class WatchSummary(
  val mediaTitle: String,
  val playCount: Int,
  val watchedMs: Long,
  val lastWatchedAt: Long?,
)

@Dao
interface WatchSessionDao {
  @Insert
  suspend fun insert(session: WatchSessionEntity): Long

  @Update
  suspend fun update(session: WatchSessionEntity)

  @Query("SELECT * FROM watch_sessions WHERE id = :id")
  suspend fun getById(id: Long): WatchSessionEntity?

  @Query("SELECT * FROM watch_sessions")
  suspend fun getAll(): List<WatchSessionEntity>

  @Query(
    """
    SELECT mediaTitle,
           COUNT(*) AS playCount,
           IFNULL(SUM(watchedMs), 0) AS watchedMs,
           MAX(endedAt) AS lastWatchedAt
    FROM watch_sessions
    WHERE watchedMs >= :minWatchedMs
    GROUP BY mediaTitle
    """,
  )
  suspend fun summaries(minWatchedMs: Long): List<WatchSummary>

  @Query("DELETE FROM watch_sessions")
  suspend fun clearAll()
}
