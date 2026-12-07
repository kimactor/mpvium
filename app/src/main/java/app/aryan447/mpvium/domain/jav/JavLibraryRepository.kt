package app.aryan447.mpvium.domain.jav

import android.util.Log
import app.aryan447.mpvium.database.dao.JavDao
import app.aryan447.mpvium.database.dao.JavPerformerDao
import app.aryan447.mpvium.database.dao.LibraryIndexDao
import app.aryan447.mpvium.database.dao.PlaybackStateDao
import app.aryan447.mpvium.database.dao.WatchSessionDao
import app.aryan447.mpvium.database.dao.WatchSummary
import app.aryan447.mpvium.database.entities.JavFileEntity
import app.aryan447.mpvium.database.entities.JavItemEntity
import app.aryan447.mpvium.database.entities.PlaybackStateEntity
import app.aryan447.mpvium.domain.media.model.Video
import app.aryan447.mpvium.domain.streaming.StreamingArtworkStore
import app.aryan447.mpvium.domain.streaming.toVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.File

class JavLibraryRepository(
  private val javDao: JavDao,
  private val libraryIndexDao: LibraryIndexDao,
  private val playbackStateDao: PlaybackStateDao,
  private val watchSessionDao: WatchSessionDao,
  private val subtitleRepository: JavSubtitleRepository,
  private val javPerformerDao: JavPerformerDao,
  private val json: Json,
  private val artworkStore: StreamingArtworkStore,
) {
  suspend fun loadItems(): List<JavLibraryItem> = withContext(Dispatchers.IO) {
    pruneMissingSources()
    val metadata = javDao.getAllItems().associateBy { it.code }
    val identity = JavPerformerIndex(
      performers = javPerformerDao.getAll(),
      aliases = javPerformerDao.getAllAliases(),
    )
    val index = libraryIndexDao.getAll().associateBy { it.path }
    val playback = playbackStateDao.getAllPlaybackStates().associateBy { it.mediaTitle }
    val summaries = watchSessionDao.summaries(PLAY_COUNT_THRESHOLD_MS).associateBy { it.mediaTitle }
    val items = javDao.getAllFiles()
      .mapNotNull { file ->
        val entity = index[file.path] ?: return@mapNotNull null
        val video = entity.toVideo()
        val summary = summaries[video.displayName] ?: summaries[video.title]
        file.toItem(
          video = video,
          metadata = metadata[file.code],
          playbackState = playback[video.displayName] ?: playback[video.title],
          summary = summary,
          identity = identity,
        )
      }
    val subtitleCodes = subtitleRepository.codesWithChineseSubtitles(items.map { it.code to it.video.path })
    items
      .map { item ->
        if (subtitleCodes.contains(item.code)) item.copy(hasChineseSubtitle = true) else item
      }
      .sortedWith(compareBy({ it.title.lowercase() }, { it.code }))
  }

  suspend fun monthlyActivity(months: Int = 6): List<JavMonthActivity> = withContext(Dispatchers.IO) {
    watchSessionDao.getAll().javMonthlyActivity(months)
  }

  suspend fun getItem(code: String): JavLibraryItem? = withContext(Dispatchers.IO) {
    pruneMissingSources()
    val metadata = javDao.getItem(code)
    val file = javDao.getFilesForCode(code).firstOrNull() ?: return@withContext null
    val entity = libraryIndexDao.getByPath(file.path) ?: return@withContext null
    val video = entity.toVideo()
    val playback = playbackStateDao.getVideoDataByTitle(video.displayName)
      ?: playbackStateDao.getVideoDataByTitle(video.title)
    val summary = watchSessionDao.summaries(PLAY_COUNT_THRESHOLD_MS)
      .firstOrNull { it.mediaTitle == video.displayName || it.mediaTitle == video.title }
    val identity = JavPerformerIndex(
      performers = javPerformerDao.getAll(),
      aliases = javPerformerDao.getAllAliases(),
    )
    file.toItem(video, metadata, playback, summary, identity)
      .copy(hasChineseSubtitle = subtitleRepository.hasChinese(code, video.path))
  }

  private fun JavFileEntity.toItem(
    video: Video,
    metadata: JavItemEntity?,
    playbackState: PlaybackStateEntity?,
    summary: WatchSummary?,
    identity: JavPerformerIndex,
  ): JavLibraryItem {
    val actresses = metadata?.let { it.decodeList(it.actressesJson) }.orEmpty()
    return JavLibraryItem(
      file = this,
      metadata = metadata,
      video = video,
      actresses = actresses,
      performers = identity.resolveAll(actresses),
      genres = metadata?.let { it.decodeList(it.genresJson) }.orEmpty(),
      playbackState = playbackState,
      playCount = summary?.playCount ?: 0,
      totalWatchedMs = summary?.watchedMs ?: 0L,
      lastWatchedAt = summary?.lastWatchedAt,
    )
  }

  private fun JavItemEntity.decodeList(value: String?): List<String> {
    if (value.isNullOrBlank()) return emptyList()
    return runCatching { json.decodeFromString<List<String>>(value) }.getOrDefault(emptyList())
  }

  /**
   * Drops JAV rows whose local source file no longer exists. The library scan
   * only prunes on a full scan (and not at all in MANUAL mode), so the JAV
   * screens used to keep showing covers for videos deleted outside the app.
   *
   * Metadata and artwork are only removed once the remaining files still
   * prove the storage is readable: if every local path looks missing, assume
   * the volume is unmounted or a scan is mid-flight and leave the rows alone.
   */
  private suspend fun pruneMissingSources() {
    val files = javDao.getAllFiles()
    if (files.isEmpty()) return

    val localFiles = files.filter { it.isLocalSourcePath() }
    if (localFiles.isEmpty()) return
    val existingLocalCount = localFiles.count { runCatching { File(it.path).exists() }.getOrDefault(false) }
    if (existingLocalCount == 0) {
      Log.w(TAG, "Skipping JAV prune: no local sources are visible")
      return
    }

    val missingPaths = localFiles.filter { it.isMissingLocalSource() }.map { it.path }
    if (missingPaths.isNotEmpty()) {
      missingPaths.chunked(500).forEach { chunk ->
        javDao.deleteFiles(chunk)
        libraryIndexDao.deleteBatch(chunk)
      }
      Log.d(TAG, "Pruned ${missingPaths.size} JAV files with missing sources")
    }

    val orphanItems = javDao.getItemsWithoutFiles()
    if (orphanItems.isNotEmpty()) {
      artworkStore.delete(
        orphanItems.flatMap { item ->
          listOfNotNull(item.localCoverPath, item.manualCoverPath, item.coverUrl)
        },
      )
      javDao.deleteItems(orphanItems.map { it.code })
      Log.d(TAG, "Pruned ${orphanItems.size} JAV metadata rows without files")
    }
  }

  private companion object {
    const val TAG = "JavLibraryRepository"
    const val PLAY_COUNT_THRESHOLD_MS = 60_000L
  }
}

private fun JavFileEntity.isLocalSourcePath(): Boolean =
  path.startsWith("/") && !path.contains("://")

internal fun JavFileEntity.isMissingLocalSource(): Boolean =
  isLocalSourcePath() && runCatching { !File(path).exists() }.getOrDefault(false)
