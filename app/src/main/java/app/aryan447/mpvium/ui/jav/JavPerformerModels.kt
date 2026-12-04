package app.aryan447.mpvium.ui.jav

import app.aryan447.mpvium.domain.jav.JavLibraryItem
import app.aryan447.mpvium.domain.jav.JavPerformerDisplay
import app.aryan447.mpvium.domain.jav.JavPerformerIndex
import java.util.Locale

data class JavPerformerSummary(
  val key: String,
  val name: String,
  val filmCount: Int,
  val watchedFilmCount: Int,
  val playCount: Int,
  val totalWatchedMs: Long,
)

/**
 * Aggregates the resolved performer identities attached to each library item.
 * Raw actress names remain the fallback for items loaded before the profile
 * table is populated.
 */
fun List<JavLibraryItem>.performerSummaries(): List<JavPerformerSummary> =
  flatMap { item ->
    val performers = item.performers.ifEmpty {
      item.actresses.map { JavPerformerDisplay(JavPerformerIndex.keyOf(it), it) }
    }
    performers.map { performer -> performer to item }
  }
    .groupBy { (performer, _) -> performer.key }
    .map { (key, pairs) ->
      val films = pairs.map { it.second }.distinctBy { it.code }
      JavPerformerSummary(
        key = key,
        name = pairs.first().first.name,
        filmCount = films.size,
        watchedFilmCount = films.count { it.playCount > 0 || it.isWatched },
        playCount = films.sumOf { it.playCount },
        totalWatchedMs = films.sumOf { it.totalWatchedMs },
      )
    }
    .sortedBy { it.name.lowercase(Locale.ROOT) }

fun List<JavLibraryItem>.forPerformer(key: String): List<JavLibraryItem> {
  val normalized = key.trim().lowercase(Locale.ROOT)
  return filter { item ->
    if (item.performers.isNotEmpty()) {
      item.performers.any { it.key == normalized }
    } else {
      item.actresses.any { it.trim().lowercase(Locale.ROOT) == normalized }
    }
  }
}
