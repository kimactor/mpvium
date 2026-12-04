package app.aryan447.mpvium.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.aryan447.mpvium.database.entities.JavPerformerAliasEntity
import app.aryan447.mpvium.database.entities.JavPerformerEntity
import app.aryan447.mpvium.database.entities.JavPerformerSourceEntity

@Dao
interface JavPerformerDao {
  @Query("SELECT * FROM jav_performers ORDER BY name COLLATE NOCASE")
  suspend fun getAll(): List<JavPerformerEntity>

  @Query("SELECT * FROM jav_performers WHERE mergedIntoKey IS NULL ORDER BY name COLLATE NOCASE")
  suspend fun getActive(): List<JavPerformerEntity>

  @Query("SELECT * FROM jav_performers WHERE key = :key")
  suspend fun get(key: String): JavPerformerEntity?

  @Query("SELECT * FROM jav_performers WHERE mergedIntoKey = :key ORDER BY name COLLATE NOCASE")
  suspend fun getMergedInto(key: String): List<JavPerformerEntity>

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

  @Query(
    """
    UPDATE jav_performers
    SET name = :name, description = :description, updatedAt = :updatedAt
    WHERE key = :key
    """,
  )
  suspend fun updateProfile(
    key: String,
    name: String,
    description: String?,
    updatedAt: Long,
  )

  @Query("UPDATE jav_performers SET mergedIntoKey = :targetKey, updatedAt = :updatedAt WHERE key = :key")
  suspend fun setMergedInto(
    key: String,
    targetKey: String,
    updatedAt: Long,
  )

  @Query("UPDATE jav_performers SET mergedIntoKey = NULL, updatedAt = :updatedAt WHERE key = :key")
  suspend fun clearMergedInto(
    key: String,
    updatedAt: Long,
  )

  @Query("SELECT * FROM jav_performer_aliases")
  suspend fun getAllAliases(): List<JavPerformerAliasEntity>

  @Query("SELECT * FROM jav_performer_aliases WHERE aliasKey = :aliasKey")
  suspend fun getAlias(aliasKey: String): JavPerformerAliasEntity?

  @Query("SELECT * FROM jav_performer_aliases WHERE performerKey = :performerKey ORDER BY aliasName COLLATE NOCASE")
  suspend fun getAliasesFor(performerKey: String): List<JavPerformerAliasEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAlias(alias: JavPerformerAliasEntity)

  @Query("DELETE FROM jav_performer_aliases WHERE performerKey = :performerKey")
  suspend fun deleteAliasesFor(performerKey: String)

  @Query("DELETE FROM jav_performer_aliases WHERE aliasKey = :aliasKey")
  suspend fun deleteAlias(aliasKey: String)

  @Query("SELECT * FROM jav_performer_sources")
  suspend fun getAllSources(): List<JavPerformerSourceEntity>

  @Query("SELECT * FROM jav_performer_sources WHERE source = :source AND sourceId = :sourceId")
  suspend fun getSource(
    source: String,
    sourceId: String,
  ): JavPerformerSourceEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSource(source: JavPerformerSourceEntity)
}
