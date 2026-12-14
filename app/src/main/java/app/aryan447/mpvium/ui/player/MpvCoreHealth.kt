package app.aryan447.mpvium.ui.player

import android.os.SystemClock

/**
 * Process-wide health signal for the single libmpv instance.
 *
 * The vendored libmpv can wedge its core after a Huawei audio HAL exception;
 * every JNI call then blocks forever. The 42 ms property poller marks progress
 * after each successful read, a watchdog marks the core wedged when progress
 * stops, and MPVView skips surface callbacks that would otherwise block the
 * main thread on the dead core.
 */
object MpvCoreHealth {
  private const val WEDGE_AFTER_MS = 3_000L

  @Volatile
  private var lastProgressAt = SystemClock.elapsedRealtime()

  @Volatile
  var isWedged: Boolean = false
    private set

  fun markProgress() {
    lastProgressAt = SystemClock.elapsedRealtime()
    isWedged = false
  }

  fun millisSinceProgress(): Long = SystemClock.elapsedRealtime() - lastProgressAt

  fun checkWedged(): Boolean {
    if (isWedged) return true
    if (millisSinceProgress() < WEDGE_AFTER_MS) return false
    isWedged = true
    return true
  }

  fun reset() {
    lastProgressAt = SystemClock.elapsedRealtime()
    isWedged = false
  }
}
