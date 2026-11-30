package app.aryan447.mpvium.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.aryan447.mpvium.database.entities.JavPerformerEntity

@Dao
interface JavPerformerDao {
  @Query("SELECT * FROM jav_performers")
  suspend fun getAll(): List<JavPerformerEntity>

  @Query("SELECT * FROM jav_performers WHERE key = :key")
  suspend fun get(key: String): JavPerformerEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(performer: JavPerformerEntity)

  @Query(
    """
    UPDATE jav_performers
    SET avatarPath = :path, updatedAt = :updatedAt
    WHERE key = :key
    """,
  )
  suspend fun updateAvatar(
    key: String,
    path: String,
    updatedAt: Long,
  )
}
