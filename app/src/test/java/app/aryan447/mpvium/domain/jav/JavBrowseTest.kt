package app.aryan447.mpvium.domain.jav

import app.aryan447.mpvium.database.entities.JavFileEntity
import app.aryan447.mpvium.database.entities.JavItemEntity
import app.aryan447.mpvium.database.entities.WatchSessionEntity
import app.aryan447.mpvium.domain.media.model.Video
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JavBrowseTest {
  @Test
  fun entitySummariesGroupNamesCaseInsensitively() {
    val items = listOf(
      item("AAA-001", studio = "S1", genres = listOf("Drama"), playCount = 1),
      item("AAA-002", studio = "s1", genres = listOf("drama"), playCount = 2),
    )

    val studios = items.entitySummaries(JavEntityKind.STUDIO).single()
    val genres = items.entitySummaries(JavEntityKind.GENRE).single()

    assertEquals("S1", studios.name)
    assertEquals(2, studios.filmCount)
    assertEquals(3, studios.playCount)
    assertEquals(2, genres.filmCount)
    assertEquals(3, genres.playCount)
    assertEquals(2, items.forEntity(JavEntityKind.STUDIO, "s1").size)
  }

  @Test
  fun libraryStatsCountWorksAndRankPerformers() {
    val alice = JavPerformerDisplay("alice", "Alice")
    val items = listOf(
      item(
        "BBB-001",
        studio = "Studio A",
        genres = listOf("Drama"),
        performers = listOf(alice),
        playCount = 2,
        watchedMs = 120_000L,
      ),
      item(
        "BBB-002",
        studio = "Studio A",
        genres = listOf("Comedy"),
        performers = listOf(alice),
        playCount = 1,
        watchedMs = 60_000L,
      ),
    )

    val stats = items.libraryStats()

    assertEquals(2, stats.totalFilms)
    assertEquals(2, stats.watchedFilms)
    assertEquals(3, stats.totalPlays)
    assertEquals(180_000L, stats.totalWatchedMs)
    assertEquals("Alice", stats.topPerformers.single().name)
    assertEquals(2, stats.topPerformers.single().filmCount)
    assertEquals("Studio A", stats.topStudios.single().name)
    assertEquals(2, stats.topStudios.single().filmCount)
  }

  @Test
  fun monthlyActivityKeepsOnlyJavSessionsAtLeastOneMinute() {
    val sessions = listOf(
      session("JAV-001", "2026-01-15T00:00:00Z", 90_000L),
      session("JAV-002", "2026-01-20T00:00:00Z", 30_000L),
      session(null, "2026-01-21T00:00:00Z", 90_000L),
      session("JAV-003", "2026-02-10T00:00:00Z", 90_000L),
    )

    val activity = sessions.javMonthlyActivity(
      months = 2,
      zoneId = ZoneOffset.UTC,
      now = YearMonth.of(2026, 2),
    )

    assertEquals(listOf("2026-01", "2026-02"), activity.map { it.yearMonth })
    assertEquals(listOf(1, 1), activity.map { it.plays })
    assertEquals(listOf(90_000L, 90_000L), activity.map { it.watchedMs })
  }

  private fun session(
    code: String?,
    startedAt: String,
    watchedMs: Long,
  ): WatchSessionEntity = WatchSessionEntity(
    mediaTitle = code ?: "movie",
    javCode = code,
    startedAt = Instant.parse(startedAt).toEpochMilli(),
    watchedMs = watchedMs,
    positionSec = 0,
    durationSec = 0,
    completed = false,
    playbackSpeed = 1f,
  )

  private fun item(
    code: String,
    studio: String? = null,
    genres: List<String> = emptyList(),
    performers: List<JavPerformerDisplay> = emptyList(),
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
    metadata = JavItemEntity(code = code, title = code, studio = studio),
    video = Video(id = 0L, title = code, path = "/tmp/$code.mp4"),
    performers = performers,
    genres = genres,
    playCount = playCount,
    totalWatchedMs = watchedMs,
  )
}
