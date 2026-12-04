package app.aryan447.mpvium

import android.app.Application
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.preference.PreferenceManager
import app.aryan447.mpvium.database.repository.VideoMetadataCacheRepository
import app.aryan447.mpvium.di.DatabaseModule
import app.aryan447.mpvium.di.FileManagerModule
import app.aryan447.mpvium.di.PreferencesModule
import app.aryan447.mpvium.presentation.crash.CrashActivity
import app.aryan447.mpvium.presentation.crash.GlobalExceptionHandler
import app.aryan447.mpvium.utils.locale.LocaleHelper
import app.aryan447.mpvium.utils.media.MediaLibraryEvents
import `is`.xyz.mpv.FastThumbnails
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.annotation.KoinExperimentalAPI

@OptIn(KoinExperimentalAPI::class)
class App : Application() {
  override fun attachBaseContext(base: Context) {
    super.attachBaseContext(LocaleHelper.wrap(base))
  }

  private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val metadataCache: VideoMetadataCacheRepository by inject()

  override fun onCreate() {
    super.onCreate()

    migrateLegacyLanguage()

    // Initialize Koin
    startKoin {
      androidContext(this@App)
      modules(
        PreferencesModule,
        DatabaseModule,
        FileManagerModule,
        app.aryan447.mpvium.di.domainModule,
      )
    }

    Thread.setDefaultUncaughtExceptionHandler(GlobalExceptionHandler(applicationContext, CrashActivity::class.java))

    FastThumbnails.initialize(this)

    // Perform cache maintenance on app startup (non-blocking)
    applicationScope.launch {
      runCatching {
        metadataCache.performMaintenance()
      }
    }

    // Trigger media scan on app launch to detect new videos
    applicationScope.launch {
      runCatching {
        triggerMediaScanOnLaunch()
      }
    }
  }

  /**
   * Moves the pre-1.6 three-choice language preference into AppCompat's
   * per-app locale storage, then removes the old key so it cannot override
   * the new 20-language picker.
   */
  private fun migrateLegacyLanguage() {
    if (!AppCompatDelegate.getApplicationLocales().isEmpty) return
    val prefs = PreferenceManager.getDefaultSharedPreferences(this)
    val stored = prefs.getString("app_language", null) ?: return
    val language = runCatching {
      app.aryan447.mpvium.preferences.AppLanguage.valueOf(stored)
    }.getOrNull() ?: return
    val tag = language.tag ?: return
    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
    prefs.edit().remove("app_language").apply()
  }

  /**
   * Trigger a media scan on app launch to ensure MediaStore is up-to-date
   * This helps detect videos added by external apps while the app was closed
   */
  private fun triggerMediaScanOnLaunch() {
    try {
      val externalStorage = android.os.Environment.getExternalStorageDirectory()

      android.media.MediaScannerConnection.scanFile(
        this,
        arrayOf(externalStorage.absolutePath),
        null, // Let MediaScanner detect all media types
      ) { path, uri ->
        android.util.Log.d("App", "Launch media scan completed for: $path")
        // Notify the app that media library may have changed
        MediaLibraryEvents.notifyChanged()
      }

      android.util.Log.d("App", "Triggered media scan on app launch")
    } catch (e: Exception) {
      android.util.Log.e("App", "Failed to trigger media scan on launch", e)
    }
  }
}
