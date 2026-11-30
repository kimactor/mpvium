package app.aryan447.mpvium.domain.jav

import app.aryan447.mpvium.database.dao.JavPerformerDao
import app.aryan447.mpvium.database.entities.JavPerformerEntity
import app.aryan447.mpvium.domain.streaming.StreamingArtworkStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Stores performer profile URLs and caches avatars locally. JavBus exposes the
 * actress id and `/pics/actress/<id>_a.jpg` directly on the release page, so a
 * normal scrape usually provides everything needed without an extra request.
 */
class JavPerformerRepository(
  private val dao: JavPerformerDao,
  private val artworkStore: StreamingArtworkStore,
  private val httpClientFactory: JavHttpClientFactory,
  private val javBusSource: JavBusSource,
) {
  private val attempted = mutableSetOf<String>()

  suspend fun upsertRefs(refs: List<JavPerformerRef>) {
    if (refs.isEmpty()) return
    withContext(Dispatchers.IO) {
      refs.filter { it.name.isNotBlank() }.forEach { ref ->
        val key = keyOf(ref.name)
        val existing = dao.get(key)
        Log.d(TAG, "upsert ${ref.name} key=$key avatar=${ref.avatarUrl ?: existing?.avatarUrl}")
        dao.upsert(
          JavPerformerEntity(
            key = key,
            name = ref.name,
            avatarPath = existing?.avatarPath,
            avatarUrl = ref.avatarUrl ?: existing?.avatarUrl,
            profileUrl = ref.profileUrl ?: existing?.profileUrl,
            source = ref.source ?: existing?.source,
            sourceId = ref.sourceId ?: existing?.sourceId,
            updatedAt = System.currentTimeMillis(),
          ),
        )
      }
    }
  }

  suspend fun ensureNames(names: List<String>) {
    if (names.isEmpty()) return
    withContext(Dispatchers.IO) {
      names.filter { it.isNotBlank() }.forEach { name ->
        val key = keyOf(name)
        if (dao.get(key) == null) {
          dao.upsert(
            JavPerformerEntity(
              key = key,
              name = name,
              updatedAt = System.currentTimeMillis(),
            ),
          )
        }
      }
    }
  }

  suspend fun all(): List<JavPerformerEntity> = withContext(Dispatchers.IO) {
    dao.getAll()
  }

  suspend fun avatarFor(name: String): String? = withContext(Dispatchers.IO) {
    val key = keyOf(name)
    val performer = dao.get(key) ?: return@withContext null
    performer.avatarPath?.takeIf { java.io.File(it).isFile }?.let { return@withContext it }
    val url = performer.avatarUrl ?: return@withContext null
    Log.d(TAG, "avatarFor $name key=$key url=$url")
    val alreadyTried = synchronized(attempted) { !attempted.add(key) }
    if (alreadyTried) return@withContext null
    val path = artworkStore.downloadToLocal(
      url = url,
      headers = if (url.contains("javbus.com")) javBusSource.coverHeaders() else emptyMap(),
      keyHint = "jav_performer_$key",
      httpClient = httpClientFactory.build(),
    )
    Log.d(TAG, "avatarFor $name downloaded=$path")
    if (path != null) {
      dao.updateAvatar(key, path, System.currentTimeMillis())
    }
    path
  }

  companion object {
    private const val TAG = "JavPerformerRepo"

    fun keyOf(name: String): String = name.trim().lowercase(Locale.ROOT)
  }
}
