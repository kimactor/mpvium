package app.aryan447.mpvium.database.entities

import androidx.room.Entity
import androidx.room.Index

/**
 * One source identity for a performer. A performer can appear in JavBus, DMM,
 * and JavDb with different ids, so the old single `source`/`sourceId` pair on
 * the profile is not enough to link repeated scrapes.
 */
@Entity(
  tableName = "jav_performer_sources",
  primaryKeys = ["source", "sourceId"],
  indices = [Index(value = ["performerKey"])],
)
data class JavPerformerSourceEntity(
  val source: String,
  val sourceId: String,
  val performerKey: String,
  val profileUrl: String? = null,
  val avatarUrl: String? = null,
  val updatedAt: Long = System.currentTimeMillis(),
)
