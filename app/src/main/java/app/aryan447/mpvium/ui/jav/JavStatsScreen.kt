package app.aryan447.mpvium.ui.jav

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.aryan447.mpvium.R
import app.aryan447.mpvium.domain.jav.JavEntityKind
import app.aryan447.mpvium.domain.jav.JavLibraryItem
import app.aryan447.mpvium.domain.jav.JavLibraryRepository
import app.aryan447.mpvium.domain.jav.JavLibraryStats
import app.aryan447.mpvium.domain.jav.JavMonthActivity
import app.aryan447.mpvium.domain.jav.JavStatEntry
import app.aryan447.mpvium.domain.jav.libraryStats
import app.aryan447.mpvium.presentation.Screen
import app.aryan447.mpvium.ui.browser.states.EmptyState
import app.aryan447.mpvium.ui.browser.states.LoadingState
import app.aryan447.mpvium.ui.preferences.SettingsTopBar
import app.aryan447.mpvium.ui.utils.LocalBackStack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
object JavStatsScreen : Screen {
  @Composable
  override fun Content() {
    val repository = koinInject<JavLibraryRepository>()
    val backstack = LocalBackStack.current
    var items by remember { mutableStateOf<List<JavLibraryItem>?>(null) }
    var months by remember { mutableStateOf<List<JavMonthActivity>>(emptyList()) }

    LaunchedEffect(Unit) {
      val loaded = withContext(Dispatchers.IO) {
        runCatching { repository.loadItems() }.getOrDefault(emptyList())
      }
      items = loaded
      months = withContext(Dispatchers.IO) {
        runCatching { repository.monthlyActivity(6) }.getOrDefault(emptyList())
      }
    }

    val stats = remember(items) { items.orEmpty().libraryStats() }

    Scaffold(
      containerColor = Color.Transparent,
      topBar = { SettingsTopBar(title = stringResource(R.string.jav_stats_title)) },
    ) { padding ->
      when {
        items == null -> LoadingState(
          title = stringResource(R.string.jav_library_loading),
          message = stringResource(R.string.jav_library_loading_message),
          modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        )
        stats.totalFilms == 0 -> EmptyState(
          icon = Icons.Filled.Insights,
          title = stringResource(R.string.jav_stats_empty_title),
          message = stringResource(R.string.jav_stats_empty_message),
          modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        )
        else -> LazyColumn(
          modifier = Modifier
            .fillMaxSize()
            .padding(padding),
          contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          item(key = "overview") {
            JavStatsOverviewCard(stats)
          }
          if (stats.topPerformers.isNotEmpty()) {
            item(key = "top_performers") {
              JavStatsSectionCard(
                title = stringResource(R.string.jav_stats_top_performers),
                entries = stats.topPerformers,
                onClick = { entry -> backstack.add(JavPerformerScreen(entry.key, entry.name)) },
              )
            }
          }
          if (stats.topStudios.isNotEmpty()) {
            item(key = "top_studios") {
              JavStatsSectionCard(
                title = stringResource(R.string.jav_stats_top_studios),
                entries = stats.topStudios,
                onClick = { entry ->
                  backstack.add(JavEntityScreen(JavEntityKind.STUDIO.name, entry.name))
                },
              )
            }
          }
          if (stats.topGenres.isNotEmpty()) {
            item(key = "top_genres") {
              JavStatsSectionCard(
                title = stringResource(R.string.jav_stats_top_genres),
                entries = stats.topGenres,
                onClick = { entry ->
                  backstack.add(JavEntityScreen(JavEntityKind.GENRE.name, entry.name))
                },
              )
            }
          }
          item(key = "recent_activity") {
            JavStatsMonthsCard(months)
          }
        }
      }
    }
  }
}

@Composable
private fun JavStatsOverviewCard(stats: JavLibraryStats) {
  val context = LocalContext.current
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        JavStatCell(
          value = stats.totalFilms.toString(),
          label = stringResource(R.string.jav_stats_films),
          modifier = Modifier.weight(1f),
        )
        JavStatCell(
          value = stats.watchedFilms.toString(),
          label = stringResource(R.string.jav_stats_watched),
          modifier = Modifier.weight(1f),
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        JavStatCell(
          value = stats.inProgressFilms.toString(),
          label = stringResource(R.string.jav_stats_in_progress),
          modifier = Modifier.weight(1f),
        )
        JavStatCell(
          value = stats.totalPlays.toString(),
          label = stringResource(R.string.jav_stats_plays),
          modifier = Modifier.weight(1f),
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        JavStatCell(
          value = DateUtils.formatElapsedTime(stats.totalWatchedMs / 1000),
          label = stringResource(R.string.jav_stats_watch_time),
          modifier = Modifier.weight(1f),
        )
        JavStatCell(
          value = Formatter.formatFileSize(context, stats.totalStorageBytes),
          label = stringResource(R.string.jav_stats_storage),
          modifier = Modifier.weight(1f),
        )
      }
      JavStatCell(
        value = DateUtils.formatElapsedTime(stats.totalRuntimeMs / 1000),
        label = stringResource(R.string.jav_stats_runtime),
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}

@Composable
private fun JavStatCell(
  value: String,
  label: String,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier) {
    Text(
      text = value,
      style = MaterialTheme.typography.headlineSmall,
      fontWeight = FontWeight.Bold,
    )
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun JavStatsSectionCard(
  title: String,
  entries: List<JavStatEntry>,
  onClick: (JavStatEntry) -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
      )
      entries.forEach { entry ->
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick(entry) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
          Text(
            text = entry.name,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
          )
          Text(
            text = stringResource(
              R.string.jav_stats_entry,
              entry.filmCount,
              entry.playCount,
              DateUtils.formatElapsedTime(entry.totalWatchedMs / 1000),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun JavStatsMonthsCard(months: List<JavMonthActivity>) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
      Text(
        text = stringResource(R.string.jav_stats_recent_activity),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
      )
      if (months.isEmpty()) {
        Text(
          text = stringResource(R.string.jav_stats_no_activity),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
      } else {
        months.asReversed().forEach { month ->
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 6.dp),
          ) {
            Text(
              text = month.yearMonth,
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.weight(1f),
            )
            Text(
              text = stringResource(
                R.string.jav_stats_month,
                month.plays,
                DateUtils.formatElapsedTime(month.watchedMs / 1000),
              ),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}
