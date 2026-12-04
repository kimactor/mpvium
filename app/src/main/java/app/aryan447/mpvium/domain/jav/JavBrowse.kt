package app.aryan447.mpvium.domain.jav

import app.aryan447.mpvium.database.entities.WatchSessionEntity
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

enum class JavEntityKind {
  STUDIO,
  LABEL,
  SERIES,
  DIRECTOR,
  GENRE,
}

data class JavEntitySummary(
  val kind: JavEntityKind,
  val name: String,
  val filmCount: Int,
  val watchedCount: Int,
  val playCount: Int,
  val totalWatchedMs: Long,
)

data class JavStatEntry(
  val key: String,
  val name: String,
  val filmCount: Int,
  val playCount: Int,
  val totalWatchedMs: Long,
)

data class JavLibraryStats(
  val totalFilms: Int,
  val watchedFilms: Int,
  val inProgressFilms: Int,
  val totalPlays: Int,
  val totalWatchedMs: Long,
  val totalStorageBytes: Long,
  val totalRuntimeMs: Long,
  val topPerformers: List<JavStatEntry>,
  val topStudios: List<JavStatEntry>,
  val topGenres: List<JavStatEntry>,
)

data class JavMonthActivity(
  val yearMonth: String,
  val plays: Int,
  val watchedMs: Long,
)

fun JavEntityKind.valuesFor(item: JavLibraryItem): List<String> {
  val raw = when (this) {
    JavEntityKind.STUDIO -> listOfNotNull(item.metadata?.studio)
    JavEntityKind.LABEL -> listOfNotNull(item.metadata?.label)
    JavEntityKind.SERIES -> listOfNotNull(item.metadata?.series)
    JavEntityKind.DIRECTOR -> listOfNotNull(item.metadata?.director)
    JavEntityKind.GENRE -> item.genres
  }
  return raw
    .map { it.trim() }
    .filter { it.isNotBlank() }
    .distinctBy { it.lowercase(Locale.ROOT) }
}

fun List<JavLibraryItem>.entitySummaries(kind: JavEntityKind): List<JavEntitySummary> =
  flatMap { item -> kind.valuesFor(item).map { name -> name to item } }
    .groupBy { (name, _) -> name.lowercase(Locale.ROOT) }
    .map { (_, pairs) ->
      val films = pairs.map { it.second }.distinctBy { it.code }
      JavEntitySummary(
        kind = kind,
        name = pairs.first().first,
        filmCount = films.size,
        watchedCount = films.count { it.playCount > 0 || it.isWatched },
        playCount = films.sumOf { it.playCount },
        totalWatchedMs = films.sumOf { it.totalWatchedMs },
      )
    }
    .sortedWith(
      compareByDescending<JavEntitySummary> { it.filmCount }
        .thenBy { it.name.lowercase(Locale.ROOT) },
    )

fun List<JavLibraryItem>.forEntity(
  kind: JavEntityKind,
  name: String,
): List<JavLibraryItem> {
  val normalized = name.trim().lowercase(Locale.ROOT)
  return filter { item ->
    kind.valuesFor(item).any { it.lowercase(Locale.ROOT) == normalized }
  }
}

fun List<JavLibraryItem>.libraryStats(topLimit: Int = 5): JavLibraryStats {
  val works = distinctBy { it.code }
  val topPerformers = works
    .flatMap { item ->
      val performers = item.performers.ifEmpty {
        item.actresses.map { JavPerformerDisplay(JavPerformerIndex.keyOf(it), it) }
      }
      performers.map { performer -> performer to item }
    }
    .groupBy { (performer, _) -> performer.key }
    .map { (key, pairs) ->
      val films = pairs.map { it.second }.distinctBy { it.code }
      JavStatEntry(
        key = key,
        name = pairs.first().first.name,
        filmCount = films.size,
        playCount = films.sumOf { it.playCount },
        totalWatchedMs = films.sumOf { it.totalWatchedMs },
      )
    }
    .sortedWith(statEntryOrder)
    .take(topLimit)

  val topStudios = works
    .mapNotNull { item ->
      item.metadata?.studio?.trim()?.takeIf { it.isNotBlank() }?.let { it to item }
    }
    .groupBy { (name, _) -> name.lowercase(Locale.ROOT) }
    .map { (key, pairs) ->
      val films = pairs.map { it.second }.distinctBy { it.code }
      JavStatEntry(
        key = key,
        name = pairs.first().first,
        filmCount = films.size,
        playCount = films.sumOf { it.playCount },
        totalWatchedMs = films.sumOf { it.totalWatchedMs },
      )
    }
    .sortedWith(statEntryOrder)
    .take(topLimit)

  val topGenres = works
    .flatMap { item -> item.genres.map { genre -> genre.trim() to item } }
    .filter { (genre, _) -> genre.isNotBlank() }
    .groupBy { (genre, _) -> genre.lowercase(Locale.ROOT) }
    .map { (key, pairs) ->
      val films = pairs.map { it.second }.distinctBy { it.code }
      JavStatEntry(
        key = key,
        name = pairs.first().first,
        filmCount = films.size,
        playCount = films.sumOf { it.playCount },
        totalWatchedMs = films.sumOf { it.totalWatchedMs },
      )
    }
    .sortedWith(statEntryOrder)
    .take(topLimit)

  return JavLibraryStats(
    totalFilms = works.size,
    watchedFilms = works.count { it.playCount > 0 || it.isWatched },
    inProgressFilms = works.count { !it.isWatched && it.resumePositionMs > 0L },
    totalPlays = works.sumOf { it.playCount },
    totalWatchedMs = works.sumOf { it.totalWatchedMs },
    totalStorageBytes = sumOf { it.video.size },
    totalRuntimeMs = works.sumOf { item ->
      item.video.duration.takeIf { it > 0L }
        ?: ((item.metadata?.runtimeMinutes ?: 0) * 60_000L)
    },
    topPerformers = topPerformers,
    topStudios = topStudios,
    topGenres = topGenres,
  )
}

fun List<WatchSessionEntity>.javMonthlyActivity(
  months: Int = 6,
  zoneId: ZoneId = ZoneId.systemDefault(),
  now: YearMonth = YearMonth.now(zoneId),
): List<JavMonthActivity> {
  if (months <= 0) return emptyList()
  val cutoff = now.minusMonths((months - 1).toLong())
  return filter { it.javCode?.isNotBlank() == true && it.watchedMs >= 60_000L }
    .groupBy { YearMonth.from(Instant.ofEpochMilli(it.startedAt).atZone(zoneId)) }
    .filterKeys { it in cutoff..now }
    .toSortedMap()
    .map { (month, sessions) ->
      JavMonthActivity(
        yearMonth = month.toString(),
        plays = sessions.size,
        watchedMs = sessions.sumOf { it.watchedMs },
      )
    }
}

private val statEntryOrder = compareByDescending<JavStatEntry> { it.playCount }
  .thenByDescending { it.filmCount }
  .thenBy { it.name.lowercase(Locale.ROOT) }
