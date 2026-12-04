package app.aryan447.mpvium.database.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Maps a scraped performer name to the performer profile that owns it. The
 * alias key is the normalized name, so lookups never depend on capitalization
 * or surrounding whitespace.
 */
@Entity(
  tableName = "jav_performer_aliases",
  indices = [Index(value = ["performerKey"])],
)
data class JavPerformerAliasEntity(
  @PrimaryKey val aliasKey: String,
  val aliasName: String,
  val performerKey: String,
  val createdAt: Long = System.currentTimeMillis(),
)
