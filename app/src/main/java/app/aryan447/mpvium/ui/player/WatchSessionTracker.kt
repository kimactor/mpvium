package app.aryan447.mpvium.ui.player

import android.os.SystemClock
import app.aryan447.mpvium.database.dao.WatchSessionDao
import app.aryan447.mpvium.database.entities.WatchSessionEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Records one continuous viewing as a `watch_sessions` row.
 *
 * All state is owned by one IO actor. Callers only enqueue events, so a pause,
 * a seek, a checkpoint and a playlist switch cannot race the database. The
 * session stays open across pauses; reopening the file or switching media
 * finalizes it and starts a new one.
 */
class WatchSessionTracker(
  private val dao: WatchSessionDao,
  private val scope: CoroutineScope,
  private val now: () -> Long = System::currentTimeMillis,
  private val elapsed: () -> Long = SystemClock::elapsedRealtime,
) {
  private sealed interface Event {
    data class Start(
      val mediaTitle: String,
      val filePath: String?,
      val javCode: String?,
    ) : Event

    data class Playback(
      val playing: Boolean,
      val positionSec: Int,
      val durationSec: Int,
      val speed: Float,
    ) : Event

    data object Tick : Event

    data class Finish(
      val completed: Boolean,
      val positionSec: Int,
      val durationSec: Int,
    ) : Event
  }

  private val events = Channel<Event>(Channel.UNLIMITED)
  private var tickJob: Job? = null

  private val actorJob = scope.launch(Dispatchers.IO) {
    var session: WatchSessionEntity? = null
    var playing = false
    var lastTickAt = elapsed()

    suspend fun persist() {
      val current = session ?: return
      if (current.id == 0L) {
        session = current
        return
      }
      runCatching { dao.update(current) }
    }

    fun accumulate() {
      val current = session ?: return
      val tick = elapsed()
      if (playing && lastTickAt > 0) {
        session = current.copy(watchedMs = current.watchedMs + (tick - lastTickAt).coerceAtLeast(0))
      }
      lastTickAt = tick
    }

    for (event in events) {
      when (event) {
        is Event.Start -> {
          accumulate()
          session?.let { old ->
            runCatching { dao.update(old.copy(endedAt = now(), completed = false)) }
          }
          val created = WatchSessionEntity(
            mediaTitle = event.mediaTitle,
            filePath = event.filePath,
            javCode = event.javCode,
            startedAt = now(),
          )
          runCatching { dao.insert(created) }
            .onSuccess { id -> session = created.copy(id = id) }
          playing = false
          lastTickAt = elapsed()
        }

        is Event.Playback -> {
          accumulate()
          playing = event.playing
          session = session?.copy(
            positionSec = event.positionSec,
            durationSec = event.durationSec,
            playbackSpeed = event.speed,
          )
          if (event.playing) persist()
        }

        Event.Tick -> {
          accumulate()
          persist()
        }

        is Event.Finish -> {
          accumulate()
          session?.let { current ->
            val position = event.positionSec.coerceAtLeast(0)
            val duration = event.durationSec.coerceAtLeast(0)
            val completed = event.completed ||
              (duration > 0 && position >= duration * 0.9f)
            runCatching {
              dao.update(
                current.copy(
                  endedAt = now(),
                  positionSec = position,
                  durationSec = duration,
                  completed = completed,
                ),
              )
            }
          }
          session = null
          playing = false
        }
      }
    }
  }

  fun start(
    mediaTitle: String,
    filePath: String?,
    javCode: String?,
  ) {
    if (mediaTitle.isBlank()) return
    events.trySend(Event.Start(mediaTitle, filePath, javCode))
    startTicker()
  }

  fun updatePlayback(
    playing: Boolean,
    positionSec: Int,
    durationSec: Int,
    speed: Float,
  ) {
    events.trySend(Event.Playback(playing, positionSec, durationSec, speed))
  }

  fun finish(
    completed: Boolean,
    positionSec: Int,
    durationSec: Int,
  ) {
    events.trySend(Event.Finish(completed, positionSec, durationSec))
    tickJob?.cancel()
    tickJob = null
  }

  private fun startTicker() {
    tickJob?.cancel()
    tickJob = scope.launch {
      while (isActive) {
        delay(TICK_MS)
        events.trySend(Event.Tick)
      }
    }
  }

  private companion object {
    const val TICK_MS = 10_000L
  }
}
