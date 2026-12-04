package app.aryan447.mpvium.ui.jav

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.aryan447.mpvium.R
import app.aryan447.mpvium.domain.jav.JavEntityKind
import app.aryan447.mpvium.domain.jav.JavLibraryItem
import app.aryan447.mpvium.domain.jav.JavLibraryRepository
import app.aryan447.mpvium.domain.jav.forEntity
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
data class JavEntityScreen(
  val kind: String,
  val value: String,
) : Screen {
  @Composable
  override fun Content() {
    val repository = koinInject<JavLibraryRepository>()
    val backstack = LocalBackStack.current
    val entityKind = remember(kind) {
      runCatching { JavEntityKind.valueOf(kind) }.getOrDefault(JavEntityKind.GENRE)
    }
    var items by remember { mutableStateOf<List<JavLibraryItem>?>(null) }

    LaunchedEffect(kind, value) {
      items = withContext(Dispatchers.IO) {
        runCatching { repository.loadItems() }.getOrDefault(emptyList())
      }
    }

    val films = remember(items, entityKind, value) {
      items.orEmpty().forEntity(entityKind, value).sortedByJavSort(JavLibrarySort.RELEASE_DATE)
    }

    Scaffold(
      containerColor = Color.Transparent,
      topBar = { SettingsTopBar(title = value) },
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
          icon = Icons.Filled.Category,
          title = stringResource(R.string.jav_library_no_matches),
          message = stringResource(R.string.jav_library_no_matches_message),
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
          item(key = "entity_summary") {
            JavEntitySummaryCard(
              kind = entityKind,
              name = value,
              films = films,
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

@Composable
private fun JavEntitySummaryCard(
  kind: JavEntityKind,
  name: String,
  films: List<JavLibraryItem>,
) {
  val watched = films.count { it.playCount > 0 || it.isWatched }
  val plays = films.sumOf { it.playCount }
  val watchedMs = films.sumOf { it.totalWatchedMs }
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = stringResource(kind.labelRes()),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = name,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = stringResource(
          R.string.jav_library_performer_summary,
          films.size,
          watched,
          plays,
          DateUtils.formatElapsedTime(watchedMs / 1000),
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
