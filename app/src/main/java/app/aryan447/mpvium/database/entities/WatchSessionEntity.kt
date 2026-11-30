package app.aryan447.mpvium.database.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One continuous viewing of a media title. Pauses stay inside the same session;
 * reopening the file or switching playlist items starts a new one.
 */
@Entity(
  tableName = "watch_sessions",
  indices = [
    Index(value = ["mediaTitle"]),
    Index(value = ["javCode"]),
    Index(value = ["startedAt"]),
  ],
)
data class WatchSessionEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val mediaTitle: String,
  val filePath: String? = null,
  val javCode: String? = null,
  val startedAt: Long,
  val endedAt: Long? = null,
  val watchedMs: Long = 0,
  val positionSec: Int = 0,
  val durationSec: Int = 0,
  val completed: Boolean = false,
  val playbackSpeed: Float = 1f,
)
