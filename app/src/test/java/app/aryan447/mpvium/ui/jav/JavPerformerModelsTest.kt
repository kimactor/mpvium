package app.aryan447.mpvium.ui.jav

import app.aryan447.mpvium.database.entities.JavFileEntity
import app.aryan447.mpvium.domain.jav.JavLibraryItem
import app.aryan447.mpvium.domain.jav.JavPerformerDisplay
import app.aryan447.mpvium.domain.media.model.Video
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JavPerformerModelsTest {
  @Test
  fun summariesMergeAliasesAndCountEachFilmOnce() {
    val alice = JavPerformerDisplay(key = "alice", name = "Alice")
    val items = listOf(
      item("AAA-001", listOf(alice), playCount = 2, watchedMs = 60_000L),
      item("AAA-002", listOf(alice), playCount = 1, watchedMs = 30_000L),
      item("AAA-002", listOf(alice), playCount = 1, watchedMs = 30_000L),
    )

    val summary = items.performerSummaries().single()

    assertEquals("alice", summary.key)
    assertEquals(2, summary.filmCount)
    assertEquals(2, summary.watchedFilmCount)
    assertEquals(3, summary.playCount)
    assertEquals(90_000L, summary.totalWatchedMs)
  }

  @Test
  fun rawActressNamesRemainTheFallbackBeforeProfilesExist() {
    val items = listOf(
      item("BBB-001", emptyList(), actresses = listOf("Alice")),
      item("BBB-002", emptyList(), actresses = listOf("alice")),
    )

    val summary = items.performerSummaries().single()

    assertEquals("alice", summary.key)
    assertEquals(2, summary.filmCount)
    assertEquals(2, items.forPerformer("alice").size)
  }

  private fun item(
    code: String,
    performers: List<JavPerformerDisplay>,
    actresses: List<String> = emptyList(),
    playCount: Int = 0,
    watchedMs: Long = 0L,
  ): JavLibraryItem = JavLibraryItem(
    file = JavFileEntity(
      path = "/tmp/$code.mp4",
      code = code,
      kind = "STANDARD",
      confidence = 1f,
      displayName = code,
      size = 0L,
      mtimeMs = 0L,
    ),
    metadata = null,
    video = Video(id = 0L, title = code, path = "/tmp/$code.mp4"),
    actresses = actresses,
    performers = performers,
    playCount = playCount,
    totalWatchedMs = watchedMs,
  )
}
