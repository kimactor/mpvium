package app.aryan447.mpvium.ui.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import app.aryan447.mpvium.R

/**
 * Remembers the video that was playing when the mpv core wedged.
 *
 * The watchdog has to kill the process because every libmpv call blocks once
 * the Huawei audio HAL wedges the core (see [MpvCoreHealth]). Without this the
 * user lands back in the library and loses the position. The next launch
 * reopens the same file at the last position, and a notification offers the
 * same shortcut without opening the app.
 */
object PlaybackRecovery {
  const val EXTRA_RECOVERY = "playback_recovery"

  private const val PREFS = "playback_recovery"
  private const val GUARD_PREFS = "playback_recovery_guard"
  private const val KEY_GUARD_URI = "uri"
  private const val KEY_GUARD_AT = "at"
  private const val KEY_PENDING = "pending"
  private const val KEY_URI = "uri"
  private const val KEY_POSITION_MS = "position_ms"
  private const val KEY_TITLE = "title"
  private const val KEY_MEDIA_CODE = "media_code"
  private const val KEY_LAUNCH_SOURCE = "launch_source"
  private const val KEY_SAVED_AT = "saved_at"
  private const val KEY_AUTO_RESUMED = "auto_resumed"

  /** A recovery older than this is stale and silently dropped. */
  private const val FRESH_WINDOW_MS = 10 * 60 * 1000L

  /** Suppresses a second auto-resume of the same video after a fast re-wedge. */
  private const val REOPEN_GUARD_MS = 2 * 60 * 1000L

  private const val CHANNEL_ID = "mpvium_playback_recovery"
  private const val NOTIFICATION_ID = 0x52454356

  data class Snapshot(
    val uri: String,
    val positionMs: Long,
    val title: String?,
    val mediaCode: String?,
    val launchSource: String?,
    val savedAtMs: Long,
    val autoResumed: Boolean,
  )

  /**
   * Stores the current playback as a recovery candidate. Returns the snapshot
   * so the caller can post the notification, or null when the intent has no
   * playable URI.
   */
  fun save(
    context: Context,
    intent: Intent,
    positionMs: Long,
    title: String?,
  ): Snapshot? {
    val uri = intent.data?.toString() ?: intent.getStringExtra("uri")
    if (uri.isNullOrBlank()) return null

    // Re-wedging the same video right after an auto-resume must not reopen it
    // again; the notification stays available for a deliberate retry. The
    // guard lives in its own file so clearing the pending record (which the
    // player does on open) cannot re-enable the loop.
    val now = System.currentTimeMillis()
    val guard = guardPrefs(context)
    val autoResumed =
      guard.getString(KEY_GUARD_URI, null) == uri &&
        now - guard.getLong(KEY_GUARD_AT, 0L) < REOPEN_GUARD_MS

    val snapshot =
      Snapshot(
        uri = uri,
        positionMs = positionMs.coerceAtLeast(0L),
        title = title?.takeIf { it.isNotBlank() } ?: intent.getStringExtra("title"),
        mediaCode = intent.getStringExtra("media_code"),
        launchSource = intent.getStringExtra("launch_source"),
        savedAtMs = now,
        autoResumed = autoResumed,
      )

    // commit(), not apply(): the process is killed right after this call.
    prefs(context)
      .edit()
      .putBoolean(KEY_PENDING, true)
      .putString(KEY_URI, snapshot.uri)
      .putLong(KEY_POSITION_MS, snapshot.positionMs)
      .putString(KEY_TITLE, snapshot.title)
      .putString(KEY_MEDIA_CODE, snapshot.mediaCode)
      .putString(KEY_LAUNCH_SOURCE, snapshot.launchSource)
      .putLong(KEY_SAVED_AT, snapshot.savedAtMs)
      .putBoolean(KEY_AUTO_RESUMED, snapshot.autoResumed)
      .commit()

    return snapshot
  }

  /** Returns the pending snapshot, dropping it when it is stale. */
  fun peek(context: Context): Snapshot? {
    val prefs = prefs(context)
    if (!prefs.getBoolean(KEY_PENDING, false)) return null

    val uri = prefs.getString(KEY_URI, null)
    val savedAt = prefs.getLong(KEY_SAVED_AT, 0L)
    if (uri.isNullOrBlank() || System.currentTimeMillis() - savedAt > FRESH_WINDOW_MS) {
      clear(context)
      return null
    }

    return Snapshot(
      uri = uri,
      positionMs = prefs.getLong(KEY_POSITION_MS, 0L),
      title = prefs.getString(KEY_TITLE, null),
      mediaCode = prefs.getString(KEY_MEDIA_CODE, null),
      launchSource = prefs.getString(KEY_LAUNCH_SOURCE, null),
      savedAtMs = savedAt,
      autoResumed = prefs.getBoolean(KEY_AUTO_RESUMED, false),
    )
  }

  /**
   * Snapshot to reopen when the user launches the app, at most once per
   * interruption: a video that wedges again must not trap the app in a
   * restart loop. The notification keeps working for further attempts.
   */
  fun takeForAutoResume(context: Context): Snapshot? {
    val snapshot = peek(context) ?: return null
    if (snapshot.autoResumed) return null
    prefs(context).edit().putBoolean(KEY_AUTO_RESUMED, true).apply()
    guardPrefs(context)
      .edit()
      .putString(KEY_GUARD_URI, snapshot.uri)
      .putLong(KEY_GUARD_AT, System.currentTimeMillis())
      .apply()
    return snapshot
  }

  fun clear(context: Context) {
    prefs(context).edit().clear().apply()
    cancelNotification(context)
  }

  fun notifyInterrupted(
    context: Context,
    snapshot: Snapshot,
  ) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    manager.createNotificationChannel(
      NotificationChannel(
        CHANNEL_ID,
        context.getString(R.string.playback_recovery_channel_name),
        NotificationManager.IMPORTANCE_LOW,
      ).apply {
        description = context.getString(R.string.playback_recovery_channel_description)
        setShowBadge(false)
      },
    )

    val notification =
      NotificationCompat
        .Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setContentTitle(context.getString(R.string.playback_recovery_notification_title))
        .setContentText(
          snapshot.title?.let {
            context.getString(R.string.playback_recovery_notification_text, it)
          } ?: context.getString(R.string.playback_recovery_notification_text_generic),
        )
        .setContentIntent(
          PendingIntent.getActivity(
            context,
            0,
            intent(context, snapshot),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
          ),
        )
        .setAutoCancel(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .build()

    runCatching { manager.notify(NOTIFICATION_ID, notification) }
  }

  fun cancelNotification(context: Context) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    runCatching { manager.cancel(NOTIFICATION_ID) }
  }

  fun intent(
    context: Context,
    snapshot: Snapshot,
  ): Intent =
    Intent(context, PlayerActivity::class.java).apply {
      data = Uri.parse(snapshot.uri)
      putExtra("title", snapshot.title)
      putExtra("media_code", snapshot.mediaCode)
      putExtra("launch_source", snapshot.launchSource)
      putExtra("position", snapshot.positionMs.toInt())
      putExtra(EXTRA_RECOVERY, true)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

  private fun prefs(context: Context) =
    context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  private fun guardPrefs(context: Context) =
    context.applicationContext.getSharedPreferences(GUARD_PREFS, Context.MODE_PRIVATE)
}
