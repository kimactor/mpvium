package app.aryan447.mpvium.ui.jav

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.aryan447.mpvium.R
import app.aryan447.mpvium.database.entities.JavPerformerEntity
import app.aryan447.mpvium.domain.jav.JavLibraryItem
import app.aryan447.mpvium.domain.jav.JavLibraryRepository
import app.aryan447.mpvium.domain.jav.JavPerformerRepository
import app.aryan447.mpvium.presentation.Screen
import app.aryan447.mpvium.ui.browser.states.EmptyState
import app.aryan447.mpvium.ui.browser.states.LoadingState
import app.aryan447.mpvium.ui.preferences.SettingsTopBar
import app.aryan447.mpvium.ui.streaming.components.StreamingImage
import app.aryan447.mpvium.ui.utils.LocalBackStack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
object JavPerformersScreen : Screen {
  @Composable
  override fun Content() {
    val repository = koinInject<JavLibraryRepository>()
    val performerRepository = koinInject<JavPerformerRepository>()
    val backstack = LocalBackStack.current
    var items by remember { mutableStateOf<List<JavLibraryItem>?>(null) }
    var performers by remember { mutableStateOf<Map<String, JavPerformerEntity>>(emptyMap()) }

    LaunchedEffect(Unit) {
      items = withContext(Dispatchers.IO) {
        runCatching { repository.loadItems() }.getOrDefault(emptyList())
      }
    }

    val summaries = remember(items) { items.orEmpty().performerSummaries() }

    LaunchedEffect(summaries) {
      performerRepository.ensureNames(summaries.map { it.name })
      performers = performerRepository.all().associateBy { it.key }
    }

    Scaffold(
      containerColor = Color.Transparent,
      topBar = {
        SettingsTopBar(title = stringResource(R.string.jav_library_performers))
      },
    ) { padding ->
      when {
        items == null -> LoadingState(
          title = stringResource(R.string.jav_library_loading),
          message = stringResource(R.string.jav_library_loading_message),
          modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        )
        summaries.isEmpty() -> EmptyState(
          icon = Icons.Filled.Person,
          title = stringResource(R.string.jav_library_performers_empty_title),
          message = stringResource(R.string.jav_library_performers_empty_message),
          modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        )
        else -> LazyColumn(
          modifier = Modifier
            .fillMaxSize()
            .padding(padding),
          contentPadding = PaddingValues(vertical = 8.dp),
        ) {
          items(summaries, key = { it.key }) { summary ->
            JavPerformerRow(
              summary = summary,
              initialAvatarPath = performers[summary.key]?.avatarPath,
              onClick = { backstack.add(JavPerformerScreen(summary.name)) },
            )
          }
        }
      }
    }
  }
}

@Serializable
data class JavPerformerScreen(
  val name: String,
) : Screen {
  @Composable
  override fun Content() {
    val repository = koinInject<JavLibraryRepository>()
    val performerRepository = koinInject<JavPerformerRepository>()
    val backstack = LocalBackStack.current
    var items by remember { mutableStateOf<List<JavLibraryItem>?>(null) }
    var avatarPath by remember(name) { mutableStateOf<String?>(null) }

    LaunchedEffect(name) {
      items = withContext(Dispatchers.IO) {
        runCatching { repository.loadItems() }.getOrDefault(emptyList())
      }
      avatarPath = performerRepository.avatarFor(name)
    }

    val films = remember(items, name) { items.orEmpty().forPerformer(name) }

    Scaffold(
      containerColor = Color.Transparent,
      topBar = { SettingsTopBar(title = name) },
    ) { padding ->
      when {
        items == null -> LoadingState(
          title = stringResource(R.string.jav_library_loading),
          message = stringResource(R.string.jav_library_loading_message),
          modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        )
        films.isEmpty() -> EmptyState(
          icon = Icons.Filled.Person,
          title = stringResource(R.string.jav_library_no_matches),
          message = stringResource(R.string.jav_library_no_matches_message),
          modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        )
        else -> {
          val playCount = films.sumOf { it.playCount }
          val watchedMs = films.sumOf { it.totalWatchedMs }
          val watchedFilms = films.count { it.playCount > 0 || it.isWatched }
          LazyColumn(
            modifier = Modifier
              .fillMaxSize()
              .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            item(key = "performer_stats") {
              JavPerformerStatsCard(
                name = name,
                avatarPath = avatarPath,
                filmCount = films.size,
                watchedFilmCount = watchedFilms,
                playCount = playCount,
                totalWatchedMs = watchedMs,
              )
            }
            items(films, key = { it.file.path }) { film ->
              JavListRow(
                item = film,
                onClick = { backstack.add(JavDetailScreen(film.code)) },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun JavPerformerRow(
  summary: JavPerformerSummary,
  initialAvatarPath: String?,
  onClick: () -> Unit,
) {
  val performerRepository = koinInject<JavPerformerRepository>()
  var avatarPath by remember(summary.key, initialAvatarPath) {
    mutableStateOf(initialAvatarPath)
  }
  LaunchedEffect(summary.key, initialAvatarPath) {
    if (avatarPath == null) {
      avatarPath = performerRepository.avatarFor(summary.name)
    }
  }
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (avatarPath != null) {
      StreamingImage(
        url = avatarPath,
        isSeries = false,
        contentScale = ContentScale.Crop,
        contentDescription = summary.name,
        modifier = Modifier
          .size(44.dp)
          .clip(CircleShape),
      )
    } else {
      JavPerformerMonogram(summary.name, 44.dp)
    }
    Spacer(modifier = Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = summary.name,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = stringResource(
          R.string.jav_library_performer_summary,
          summary.filmCount,
          summary.watchedFilmCount,
          summary.playCount,
          DateUtils.formatElapsedTime(summary.totalWatchedMs / 1000),
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun JavPerformerStatsCard(
  name: String,
  avatarPath: String?,
  filmCount: Int,
  watchedFilmCount: Int,
  playCount: Int,
  totalWatchedMs: Long,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (avatarPath != null) {
        StreamingImage(
          url = avatarPath,
          isSeries = false,
          contentScale = ContentScale.Crop,
          contentDescription = name,
          modifier = Modifier
            .size(64.dp)
            .clip(CircleShape),
        )
      } else {
        JavPerformerMonogram(name, 64.dp)
      }
      Spacer(modifier = Modifier.width(14.dp))
      Column {
        Text(
          text = name,
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = stringResource(
            R.string.jav_library_performer_summary,
            filmCount,
            watchedFilmCount,
            playCount,
            DateUtils.formatElapsedTime(totalWatchedMs / 1000),
          ),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 6.dp),
        )
      }
    }
  }
}

@Composable
private fun JavPerformerMonogram(
  name: String,
  size: androidx.compose.ui.unit.Dp,
) {
  Surface(
    shape = CircleShape,
    color = MaterialTheme.colorScheme.primaryContainer,
    modifier = Modifier.size(size),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = name.take(1).uppercase(),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
      )
    }
  }
}
