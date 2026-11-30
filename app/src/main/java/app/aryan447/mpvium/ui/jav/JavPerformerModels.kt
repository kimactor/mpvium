package app.aryan447.mpvium.ui.jav

import app.aryan447.mpvium.domain.jav.JavLibraryItem

data class JavPerformerSummary(
  val key: String,
  val name: String,
  val filmCount: Int,
  val watchedFilmCount: Int,
  val playCount: Int,
  val totalWatchedMs: Long,
)

/**
 * Aggregates the performer names already stored in `JavItemEntity.actressesJson`
 * with the watch summaries attached to each library item. No performer table is
 * needed for filtering; aliases will be merged later.
 */
fun List<JavLibraryItem>.performerSummaries(): List<JavPerformerSummary> =
  flatMap { item ->
    item.actresses
      .map { it.trim() }
      .filter { it.isNotBlank() }
      .map { name -> name to item }
  }
    .groupBy { (name, _) -> name.lowercase() }
    .map { (key, pairs) ->
      val films = pairs.map { it.second }.distinctBy { it.code }
      JavPerformerSummary(
        key = key,
        name = pairs.first().first,
        filmCount = films.size,
        watchedFilmCount = films.count { it.playCount > 0 || it.isWatched },
        playCount = films.sumOf { it.playCount },
        totalWatchedMs = films.sumOf { it.totalWatchedMs },
      )
    }
    .sortedBy { it.name.lowercase() }

fun List<JavLibraryItem>.forPerformer(name: String): List<JavLibraryItem> {
  val key = name.trim().lowercase()
  return filter { item ->
    item.actresses.any { it.trim().lowercase() == key }
  }
}
