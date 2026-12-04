package app.aryan447.mpvium.domain.jav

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
import app.aryan447.mpvium.domain.streaming.toVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

class JavLibraryRepository(
  private val javDao: JavDao,
  private val libraryIndexDao: LibraryIndexDao,
  private val playbackStateDao: PlaybackStateDao,
  private val watchSessionDao: WatchSessionDao,
  private val subtitleRepository: JavSubtitleRepository,
  private val javPerformerDao: JavPerformerDao,
  private val json: Json,
) {
  suspend fun loadItems(): List<JavLibraryItem> = withContext(Dispatchers.IO) {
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

  private companion object {
    const val PLAY_COUNT_THRESHOLD_MS = 60_000L
  }
}
