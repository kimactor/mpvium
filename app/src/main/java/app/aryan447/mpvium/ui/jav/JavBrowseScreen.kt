package app.aryan447.mpvium.ui.jav

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.aryan447.mpvium.R
import app.aryan447.mpvium.domain.jav.JavEntityKind
import app.aryan447.mpvium.domain.jav.JavEntitySummary
import app.aryan447.mpvium.domain.jav.JavLibraryItem
import app.aryan447.mpvium.domain.jav.JavLibraryRepository
import app.aryan447.mpvium.domain.jav.entitySummaries
import app.aryan447.mpvium.presentation.Screen
import app.aryan447.mpvium.ui.browser.states.EmptyState
import app.aryan447.mpvium.ui.browser.states.LoadingState
import app.aryan447.mpvium.ui.preferences.PreferenceSectionHeader
import app.aryan447.mpvium.ui.preferences.SettingsTopBar
import app.aryan447.mpvium.ui.utils.LocalBackStack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
object JavBrowseScreen : Screen {
  @Composable
  override fun Content() {
    val repository = koinInject<JavLibraryRepository>()
    val backstack = LocalBackStack.current
    var items by remember { mutableStateOf<List<JavLibraryItem>?>(null) }

    LaunchedEffect(Unit) {
      items = withContext(Dispatchers.IO) {
        runCatching { repository.loadItems() }.getOrDefault(emptyList())
      }
    }

    val sections = remember(items) {
      JavEntityKind.entries.map { kind -> kind to items.orEmpty().entitySummaries(kind) }
    }

    Scaffold(
      containerColor = Color.Transparent,
      topBar = {
        SettingsTopBar(
          title = stringResource(R.string.jav_browse_title),
          actions = {
            IconButton(onClick = { backstack.add(JavStatsScreen) }) {
              Icon(
                Icons.Filled.Insights,
                contentDescription = stringResource(R.string.jav_stats_title),
              )
            }
          },
        )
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
        sections.all { it.second.isEmpty() } -> EmptyState(
          icon = Icons.Filled.Category,
          title = stringResource(R.string.jav_browse_empty_title),
          message = stringResource(R.string.jav_browse_empty_message),
          modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        )
        else -> LazyColumn(
          modifier = Modifier
            .fillMaxSize()
            .padding(padding),
          contentPadding = PaddingValues(bottom = 24.dp),
        ) {
          sections.forEach { (kind, summaries) ->
            if (summaries.isNotEmpty()) {
              item(key = "header_${kind.name}") {
                PreferenceSectionHeader(
                  title = stringResource(kind.labelRes()),
                  count = summaries.size,
                )
              }
              items(summaries, key = { "${kind.name}_${it.name}" }) { summary ->
                JavEntityRow(
                  summary = summary,
                  onClick = { backstack.add(JavEntityScreen(kind.name, summary.name)) },
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun JavEntityRow(
  summary: JavEntitySummary,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(horizontal = 24.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = summary.name,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = stringResource(
          R.string.jav_browse_entity_summary,
          summary.filmCount,
          summary.playCount,
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Icon(
      Icons.AutoMirrored.Filled.ArrowForwardIos,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
