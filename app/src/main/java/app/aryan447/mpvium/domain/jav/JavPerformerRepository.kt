package app.aryan447.mpvium.domain.jav

import android.util.Log
import app.aryan447.mpvium.database.dao.JavPerformerDao
import app.aryan447.mpvium.database.entities.JavPerformerAliasEntity
import app.aryan447.mpvium.database.entities.JavPerformerEntity
import app.aryan447.mpvium.database.entities.JavPerformerSourceEntity
import app.aryan447.mpvium.domain.streaming.StreamingArtworkStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class JavPerformerAliasConflictException(
  val aliasName: String,
) : Exception("The alias \"$aliasName\" already belongs to another performer")

/**
 * Stores performer profiles, aliases, and source identities. JavBus exposes
 * the actress id and `/pics/actress/<id>_a.jpg` directly on the release page,
 * so a normal scrape usually provides everything needed without an extra
 * request.
 */
class JavPerformerRepository(
  private val dao: JavPerformerDao,
  private val artworkStore: StreamingArtworkStore,
  private val httpClientFactory: JavHttpClientFactory,
  private val javBusSource: JavBusSource,
) {
  private val attempted = mutableSetOf<String>()

  suspend fun index(): JavPerformerIndex = withContext(Dispatchers.IO) {
    JavPerformerIndex(
      performers = dao.getAll(),
      aliases = dao.getAllAliases(),
    )
  }

  suspend fun active(): List<JavPerformerEntity> = withContext(Dispatchers.IO) {
    dao.getActive()
  }

  suspend fun all(): List<JavPerformerEntity> = withContext(Dispatchers.IO) {
    dao.getAll()
  }

  suspend fun get(key: String): JavPerformerEntity? = withContext(Dispatchers.IO) {
    dao.get(key)
  }

  suspend fun aliasesFor(key: String): List<JavPerformerAliasEntity> = withContext(Dispatchers.IO) {
    dao.getAliasesFor(key)
  }

  suspend fun mergedInto(key: String): List<JavPerformerEntity> = withContext(Dispatchers.IO) {
    dao.getMergedInto(key)
  }

  /** Let the roster retry portraits that failed earlier in this process. */
  fun clearAvatarAttempts() {
    synchronized(attempted) { attempted.clear() }
  }

  suspend fun upsertRefs(refs: List<JavPerformerRef>) {
    if (refs.isEmpty()) return
    withContext(Dispatchers.IO) {
      refs.filter { it.name.isNotBlank() }.forEach { ref ->
        val now = System.currentTimeMillis()
        val rawKey = keyOf(ref.name)
        val alias = dao.getAlias(rawKey)
        val sourceMatch = ref.sourceId
          ?.takeIf { it.isNotBlank() }
          ?.let { sourceId ->
            ref.source?.takeIf { it.isNotBlank() }?.let { source -> dao.getSource(source, sourceId) }
          }
        val ownerKey = sourceMatch?.performerKey ?: alias?.performerKey ?: rawKey

        // A source id is stronger than a spelling. When the same JavBus star id
        // arrives under a new name, keep the existing profile and remember the
        // spelling as an alias instead of creating a second person.
        if (sourceMatch != null &&
          rawKey != sourceMatch.performerKey &&
          dao.getAlias(rawKey) == null &&
          dao.get(sourceMatch.performerKey) != null
        ) {
          dao.upsertAlias(
            JavPerformerAliasEntity(
              aliasKey = rawKey,
              aliasName = ref.name.trim(),
              performerKey = sourceMatch.performerKey,
              createdAt = now,
            ),
          )
        }

        val finalKey = resolveMergedKey(ownerKey)
        val existing = dao.get(finalKey)
        Log.d(
          TAG,
          "upsert ${ref.name} key=$finalKey avatar=${ref.avatarUrl ?: existing?.avatarUrl}",
        )
        dao.upsert(
          JavPerformerEntity(
            key = finalKey,
            name = existing?.name?.takeIf { it.isNotBlank() } ?: ref.name.trim(),
            avatarPath = existing?.avatarPath,
            avatarUrl = ref.avatarUrl ?: existing?.avatarUrl,
            profileUrl = ref.profileUrl ?: existing?.profileUrl,
            source = ref.source ?: existing?.source,
            sourceId = ref.sourceId ?: existing?.sourceId,
            description = existing?.description,
            mergedIntoKey = existing?.mergedIntoKey,
            updatedAt = now,
          ),
        )

        val source = ref.source
        val sourceId = ref.sourceId
        if (!source.isNullOrBlank() && !sourceId.isNullOrBlank()) {
          dao.upsertSource(
            JavPerformerSourceEntity(
              source = source,
              sourceId = sourceId,
              performerKey = finalKey,
              profileUrl = ref.profileUrl,
              avatarUrl = ref.avatarUrl,
              updatedAt = now,
            ),
          )
        }
      }
    }
  }

  suspend fun ensureNames(names: List<String>) {
    if (names.isEmpty()) return
    withContext(Dispatchers.IO) {
      names.filter { it.isNotBlank() }.forEach { name ->
        val rawKey = keyOf(name)
        val alias = dao.getAlias(rawKey)
        val finalKey = resolveMergedKey(alias?.performerKey ?: rawKey)
        if (dao.get(finalKey) == null) {
          dao.upsert(
            JavPerformerEntity(
              key = finalKey,
              name = name.trim(),
              updatedAt = System.currentTimeMillis(),
            ),
          )
        }
      }
    }
  }

  suspend fun updateProfile(
    key: String,
    name: String,
    aliases: List<String>,
    description: String?,
  ) {
    withContext(Dispatchers.IO) {
      val finalKey = resolveMergedKey(key)
      val existing = dao.get(finalKey) ?: return@withContext
      val cleanName = name.trim().ifBlank { existing.name }
      val now = System.currentTimeMillis()
      val cleanAliases = aliases
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinctBy { keyOf(it) }
        .filter { keyOf(it) != keyOf(cleanName) && keyOf(it) != finalKey }

      cleanAliases.forEach { aliasName ->
        val aliasKey = keyOf(aliasName)
        val otherAlias = dao.getAlias(aliasKey)
        if (otherAlias != null && otherAlias.performerKey != finalKey) {
          throw JavPerformerAliasConflictException(aliasName)
        }
        val otherPerformer = dao.get(aliasKey)
        if (otherPerformer != null &&
          aliasKey != finalKey &&
          resolveMergedKey(aliasKey) != finalKey
        ) {
          throw JavPerformerAliasConflictException(aliasName)
        }
      }

      dao.updateProfile(
        key = finalKey,
        name = cleanName,
        description = description?.trim()?.takeIf { it.isNotBlank() },
        updatedAt = now,
      )
      dao.deleteAliasesFor(finalKey)
      cleanAliases.forEach { aliasName ->
        dao.upsertAlias(
          JavPerformerAliasEntity(
            aliasKey = keyOf(aliasName),
            aliasName = aliasName,
            performerKey = finalKey,
            createdAt = now,
          ),
        )
      }
    }
  }

  suspend fun merge(
    sourceKey: String,
    targetKey: String,
  ): Boolean = withContext(Dispatchers.IO) {
    val source = resolveMergedKey(sourceKey)
    val target = resolveMergedKey(targetKey)
    if (source == target) return@withContext false
    val sourceRow = dao.get(source) ?: return@withContext false
    val targetRow = dao.get(target) ?: return@withContext false
    val now = System.currentTimeMillis()

    dao.setMergedInto(source, target, now)
    dao.upsert(
      targetRow.copy(
        avatarPath = targetRow.avatarPath ?: sourceRow.avatarPath,
        avatarUrl = targetRow.avatarUrl ?: sourceRow.avatarUrl,
        profileUrl = targetRow.profileUrl ?: sourceRow.profileUrl,
        source = targetRow.source ?: sourceRow.source,
        sourceId = targetRow.sourceId ?: sourceRow.sourceId,
        description = targetRow.description ?: sourceRow.description,
        updatedAt = now,
      ),
    )
    true
  }

  suspend fun unmerge(key: String): Boolean = withContext(Dispatchers.IO) {
    val performer = dao.get(key) ?: return@withContext false
    if (performer.mergedIntoKey.isNullOrBlank()) return@withContext false
    dao.clearMergedInto(key, System.currentTimeMillis())
    true
  }

  suspend fun avatarFor(
    nameOrKey: String,
    force: Boolean = false,
  ): String? = withContext(Dispatchers.IO) {
    val rawKey = keyOf(nameOrKey)
    val alias = dao.getAlias(rawKey)
    val key = resolveMergedKey(alias?.performerKey ?: rawKey)
    val performer = dao.get(key) ?: return@withContext null
    if (!force) {
      performer.avatarPath?.takeIf { File(it).isFile }?.let { return@withContext it }
    }
    val url = performer.avatarUrl
      ?: return@withContext performer.avatarPath?.takeIf { File(it).isFile }
    val attemptKey = "$key|$url"
    if (force) {
      synchronized(attempted) { attempted.add(attemptKey) }
    } else {
      val alreadyTried = synchronized(attempted) { !attempted.add(attemptKey) }
      if (alreadyTried) return@withContext null
    }
    Log.d(TAG, "avatarFor $nameOrKey key=$key url=$url")
    val path = artworkStore.downloadToLocal(
      url = url,
      headers = if (url.contains("javbus.com")) javBusSource.coverHeaders() else emptyMap(),
      keyHint = "jav_performer_$key",
      httpClient = httpClientFactory.build(),
    )
    Log.d(TAG, "avatarFor $nameOrKey downloaded=$path")
    if (path != null) {
      dao.updateAvatar(key, path, System.currentTimeMillis())
    }
    path
  }

  private suspend fun resolveMergedKey(key: String): String {
    var current = key
    var hops = 0
    while (hops < MAX_MERGE_HOPS) {
      val next = dao.get(current)?.mergedIntoKey
      if (next.isNullOrBlank() || next == current) break
      current = next
      hops++
    }
    return current
  }

  companion object {
    private const val TAG = "JavPerformerRepo"
    private const val MAX_MERGE_HOPS = 8

    fun keyOf(name: String): String = name.trim().lowercase(Locale.ROOT)
  }
}
