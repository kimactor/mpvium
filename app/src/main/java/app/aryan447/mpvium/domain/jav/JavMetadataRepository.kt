package app.aryan447.mpvium.domain.jav

import app.aryan447.mpvium.database.dao.JavDao
import app.aryan447.mpvium.database.entities.JavItemEntity
import app.aryan447.mpvium.domain.streaming.StreamingArtworkStore
import app.aryan447.mpvium.preferences.JavPreferences
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class JavScrapeResult(
  val item: JavItemEntity,
  val errorKind: JavSourceFailureKind? = null,
  val errorMessage: String? = null,
)

class JavMetadataRepository(
  private val javDao: JavDao,
  private val javBusSource: JavBusSource,
  private val javDbSource: JavDbPublicSource,
  private val javDbPageSource: JavDbPageSource,
  private val dmmSource: DmmSource,
  private val artworkStore: StreamingArtworkStore,
  private val performerRepository: JavPerformerRepository,
  private val preferences: JavPreferences,
  private val httpClientFactory: JavHttpClientFactory,
  private val json: Json,
) {
  companion object {
    private const val CACHE_TTL_MS = 7L * 24 * 60 * 60 * 1000
    private const val NOT_FOUND_RETRY_MS = 7L * 24 * 60 * 60 * 1000
    private const val AUTH_RETRY_MS = 6L * 60 * 60 * 1000
    private const val BLOCKED_RETRY_MS = 6L * 60 * 60 * 1000
    private const val NETWORK_RETRY_MS = 15L * 60 * 1000
    private const val PARSE_RETRY_MS = 60L * 60 * 1000
  }

  suspend fun getItem(code: String): JavItemEntity? = withContext(Dispatchers.IO) {
    javDao.getItem(code)
  }

  suspend fun scrape(code: String, force: Boolean = false): JavScrapeResult = withContext(Dispatchers.IO) {
    val existing = javDao.getItem(code)
    val now = System.currentTimeMillis()
    if (!force && existing != null && existing.isFresh(now)) {
      return@withContext JavScrapeResult(existing)
    }

    try {
      val metadata = fetchMetadata(code)
      val localCoverPath = metadata.coverUrl?.let { coverUrl ->
        artworkStore.downloadToLocal(
          url = coverUrl,
          headers = coverHeadersFor(coverUrl),
          keyHint = code,
          httpClient = httpClientFactory.build(),
        )
      }
      val item = metadata.toEntity(
        existing = existing,
        localCoverPath = localCoverPath,
        now = now,
      )
      javDao.upsertItem(item)
      val performers = metadata.performers.ifEmpty {
        metadata.actresses.map { JavPerformerRef(name = it, source = metadata.source) }
      }
      android.util.Log.d(
        "JavMetadataRepo",
        "scraped $code performers=${performers.size} avatars=${performers.count { !it.avatarUrl.isNullOrBlank() }}",
      )
      performerRepository.upsertRefs(performers)
      JavScrapeResult(item)
    } catch (error: JavSourceException) {
      val item = (existing ?: JavItemEntity(code = code)).copy(
        status = if (error.kind == JavSourceFailureKind.NOT_FOUND) {
          JavItemEntity.STATUS_NOT_FOUND
        } else {
          JavItemEntity.STATUS_FAILED
        },
        lastError = error.message,
        nextRetryAt = now + retryDelay(error.kind),
        updatedAt = now,
      )
      javDao.upsertItem(item)
      JavScrapeResult(item, error.kind, error.message)
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (error: Exception) {
      val item = (existing ?: JavItemEntity(code = code)).copy(
        status = JavItemEntity.STATUS_FAILED,
        lastError = error.message ?: "JAV request failed",
        nextRetryAt = now + NETWORK_RETRY_MS,
        updatedAt = now,
      )
      javDao.upsertItem(item)
      JavScrapeResult(item, JavSourceFailureKind.NETWORK, item.lastError)
    }
  }

  fun coverHeadersFor(coverUrl: String?): Map<String, String> {
    val host = runCatching { URI(coverUrl.orEmpty()).host?.lowercase() }.getOrNull().orEmpty()
    return when {
      host == "dmm.co.jp" || host.endsWith(".dmm.co.jp") -> dmmSource.coverHeaders()
      host == "javbus.com" || host.endsWith(".javbus.com") -> javBusSource.coverHeaders()
      host == "javdb.com" ||
        host.endsWith(".javdb.com") ||
        host.endsWith(".spfcas.com") -> javDbSource.coverHeaders()
      host.endsWith(".jdbstatic.com") -> javDbPageSource.coverHeaders()
      else -> emptyMap()
    }
  }

  private suspend fun fetchMetadata(code: String): JavMetadata {
    val javDbEnabled = preferences.javDbEnabled.get()
    val kind = JavCodeParser.parse(code)?.kind
    val preferJavDb = kind == JavCodeKind.FC2 ||
      kind == JavCodeKind.AMATEUR ||
      kind == JavCodeKind.DATED

    var best: JavMetadata? = null
    var dmmTried = false
    val errors = mutableListOf<JavSourceException>()

    suspend fun trySource(recordError: Boolean = true, block: suspend () -> JavMetadata) {
      attempt(block)
        .onSuccess { metadata -> best = best?.let { merge(it, metadata) } ?: metadata }
        .onFailure { error ->
          if (recordError) (error as? JavSourceException)?.let { errors += it }
        }
    }

    suspend fun tryJavDb(recordError: Boolean) {
      val api = attempt { javDbSource.fetch(code) }
      if (api.isSuccess) {
        val metadata = api.getOrThrow()
        best = best?.let { merge(it, metadata) } ?: metadata
        return
      }
      val apiError = api.exceptionOrNull() as? JavSourceException
      if (apiError != null && apiError.kind == JavSourceFailureKind.NOT_FOUND) {
        if (recordError) errors += apiError
        return
      }

      // The API now asks for a login. Its pages still answer anonymously, so a failed or
      // cooling-down API call falls through to the search page and detail page instead.
      val page = attempt { javDbPageSource.fetch(code) }
      if (page.isSuccess) {
        val metadata = page.getOrThrow()
        best = best?.let { merge(it, metadata) } ?: metadata
        return
      }
      if (recordError) {
        val pageError = page.exceptionOrNull() as? JavSourceException
        (pageError ?: apiError)?.let { errors += it }
      }
    }

    suspend fun finishIfComplete(): JavMetadata? {
      val current = best?.takeIf { it.isComplete() } ?: return null
      if (kind == JavCodeKind.STANDARD &&
        !dmmTried &&
        current.performers.none { !it.avatarUrl.isNullOrBlank() }
      ) {
        dmmTried = true
        trySource(recordError = false) { dmmSource.fetch(code) }
      }
      return best ?: current
    }

    // FC2, amateur and dated codes are not in the DMM catalogue; JavDB is their only source.
    // Try it first when enabled, then keep the JavBus fallback for codes it does not carry.
    if (javDbEnabled && preferJavDb) {
      tryJavDb(recordError = true)
      finishIfComplete()?.let { return it }
    }

    trySource { javBusSource.fetch(code) }
    finishIfComplete()?.let { return it }

    if (kind == JavCodeKind.STANDARD) {
      dmmTried = true
      trySource { dmmSource.fetch(code) }
      finishIfComplete()?.let { return it }
    }

    if (javDbEnabled && !preferJavDb) {
      // JavDB is optional enrichment for standard codes. The page fallback keeps it useful
      // without an account and never hides a real JavBus/DMM answer.
      tryJavDb(recordError = false)
      finishIfComplete()?.let { return it }
    }

    best?.let { return it }
    throw bestError(errors)
  }

  private suspend fun <T> attempt(block: suspend () -> T): Result<T> =
    try {
      Result.success(block())
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (error: Exception) {
      Result.failure(error)
    }

  private fun bestError(errors: List<JavSourceException>): JavSourceException {
    val priority = listOf(
      JavSourceFailureKind.AUTH_REQUIRED,
      JavSourceFailureKind.BLOCKED,
      JavSourceFailureKind.NETWORK,
      JavSourceFailureKind.PARSE,
      JavSourceFailureKind.NOT_FOUND,
    )
    for (kind in priority) {
      errors.firstOrNull { it.kind == kind }?.let { return it }
    }
    return JavSourceException(JavSourceFailureKind.NETWORK, "JAV scrape failed")
  }

  private fun JavMetadata.isComplete(): Boolean =
    title.isNotBlank() && !coverUrl.isNullOrBlank()

  private fun merge(primary: JavMetadata, fallback: JavMetadata): JavMetadata = primary.copy(
    title = primary.title.ifBlank { fallback.title },
    originalTitle = primary.originalTitle ?: fallback.originalTitle,
    overview = primary.overview ?: fallback.overview,
    releaseDate = primary.releaseDate ?: fallback.releaseDate,
    runtimeMinutes = primary.runtimeMinutes ?: fallback.runtimeMinutes,
    studio = primary.studio ?: fallback.studio,
    label = primary.label ?: fallback.label,
    series = primary.series ?: fallback.series,
    director = primary.director ?: fallback.director,
    genres = primary.genres.ifEmpty { fallback.genres },
    actresses = primary.actresses.ifEmpty { fallback.actresses },
    performers = mergePerformers(primary.performers, fallback.performers),
    coverUrl = primary.coverUrl ?: fallback.coverUrl,
    source = listOf(primary.source, fallback.source).distinct().joinToString("+"),
    sourceUrl = primary.sourceUrl ?: fallback.sourceUrl,
    sourceId = primary.sourceId ?: fallback.sourceId,
  )

  private fun mergePerformers(
    primary: List<JavPerformerRef>,
    fallback: List<JavPerformerRef>,
  ): List<JavPerformerRef> {
    val merged = linkedMapOf<String, JavPerformerRef>()
    (primary + fallback).forEach { ref ->
      if (ref.name.isBlank()) return@forEach
      val key = ref.name.trim().lowercase()
      val existing = merged[key]
      merged[key] = if (existing == null) {
        ref
      } else {
        existing.copy(
          sourceId = existing.sourceId ?: ref.sourceId,
          profileUrl = existing.profileUrl ?: ref.profileUrl,
          avatarUrl = existing.avatarUrl ?: ref.avatarUrl,
        )
      }
    }
    return merged.values.toList()
  }

  private fun JavItemEntity.isFresh(now: Long): Boolean {
    val fetched = fetchedAt ?: return false
    val age = now - fetched
    return status == JavItemEntity.STATUS_OK &&
      !localCoverPath.isNullOrBlank() &&
      age >= 0 &&
      age < CACHE_TTL_MS
  }

  private fun JavMetadata.toEntity(
    existing: JavItemEntity?,
    localCoverPath: String?,
    now: Long,
  ): JavItemEntity {
    val resolvedTitle = title.trim().ifBlank { existing?.title.orEmpty().ifBlank { code } }
    val resolvedCover = existing?.manualCoverPath?.takeIf { it.isNotBlank() }
      ?: localCoverPath
      ?: existing?.localCoverPath

    return (existing ?: JavItemEntity(code = code)).copy(
      code = code,
      title = resolvedTitle,
      originalTitle = originalTitle ?: existing?.originalTitle,
      overview = overview ?: existing?.overview,
      releaseDate = releaseDate ?: existing?.releaseDate,
      runtimeMinutes = runtimeMinutes ?: existing?.runtimeMinutes,
      studio = studio ?: existing?.studio,
      label = label ?: existing?.label,
      series = series ?: existing?.series,
      director = director ?: existing?.director,
      genresJson = json.encodeToString(genres).takeIf { genres.isNotEmpty() } ?: existing?.genresJson,
      actressesJson = json.encodeToString(actresses).takeIf { actresses.isNotEmpty() } ?: existing?.actressesJson,
      coverUrl = coverUrl ?: existing?.coverUrl,
      localCoverPath = resolvedCover,
      source = source,
      sourceUrl = sourceUrl ?: existing?.sourceUrl,
      sourceId = sourceId ?: existing?.sourceId,
      status = if (resolvedTitle.isNotBlank() && !resolvedCover.isNullOrBlank()) {
        JavItemEntity.STATUS_OK
      } else {
        JavItemEntity.STATUS_PARTIAL
      },
      lastError = null,
      nextRetryAt = null,
      fetchedAt = now,
      updatedAt = now,
    )
  }

  private fun retryDelay(kind: JavSourceFailureKind): Long = when (kind) {
    JavSourceFailureKind.NOT_FOUND -> NOT_FOUND_RETRY_MS
    JavSourceFailureKind.AUTH_REQUIRED -> AUTH_RETRY_MS
    JavSourceFailureKind.BLOCKED -> BLOCKED_RETRY_MS
    JavSourceFailureKind.NETWORK -> NETWORK_RETRY_MS
    JavSourceFailureKind.PARSE -> PARSE_RETRY_MS
  }
}
