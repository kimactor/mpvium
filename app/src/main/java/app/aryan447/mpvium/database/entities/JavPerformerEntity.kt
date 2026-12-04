package app.aryan447.mpvium.database.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Performer profile data keyed by the normalized name used in the JAV library.
 * Avatar files are cached under app-private storage; the URL is kept so a
 * missing file can be fetched again.
 */
@Entity(
  tableName = "jav_performers",
  indices = [Index(value = ["name"])],
)
data class JavPerformerEntity(
  @PrimaryKey val key: String,
  val name: String,
  val avatarPath: String? = null,
  val avatarUrl: String? = null,
  val profileUrl: String? = null,
  val source: String? = null,
  val sourceId: String? = null,
  val description: String? = null,
  val mergedIntoKey: String? = null,
  val updatedAt: Long = System.currentTimeMillis(),
)
