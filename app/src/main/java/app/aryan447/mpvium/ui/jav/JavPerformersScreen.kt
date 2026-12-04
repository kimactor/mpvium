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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import app.aryan447.mpvium.domain.jav.JavPerformerAliasConflictException
import app.aryan447.mpvium.domain.jav.JavPerformerRepository
import app.aryan447.mpvium.presentation.Screen
import app.aryan447.mpvium.ui.browser.states.EmptyState
import app.aryan447.mpvium.ui.browser.states.LoadingState
import app.aryan447.mpvium.ui.preferences.SettingsTopBar
import app.aryan447.mpvium.ui.streaming.components.StreamingImage
import app.aryan447.mpvium.ui.utils.LocalBackStack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
    var avatarAttempt by remember { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
      val loaded = withContext(Dispatchers.IO) {
        runCatching { repository.loadItems() }.getOrDefault(emptyList())
      }
      performerRepository.ensureNames(loaded.flatMap { it.actresses })
      items = withContext(Dispatchers.IO) {
        runCatching { repository.loadItems() }.getOrDefault(loaded)
      }
      performers = performerRepository.active().associateBy { it.key }
    }

    val summaries = remember(items) { items.orEmpty().performerSummaries() }

    Scaffold(
      containerColor = Color.Transparent,
      topBar = {
        SettingsTopBar(
          title = stringResource(R.string.jav_library_performers),
          actions = {
            IconButton(onClick = {
              performerRepository.clearAvatarAttempts()
              avatarAttempt++
              reload++
            }) {
              Icon(
                Icons.Filled.Refresh,
                contentDescription = stringResource(R.string.jav_performer_refresh_portraits),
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
              avatarAttempt = avatarAttempt,
              onClick = { backstack.add(JavPerformerScreen(summary.key, summary.name)) },
            )
          }
        }
      }
    }
  }
}

@Serializable
data class JavPerformerScreen(
  val key: String,
  val name: String = "",
) : Screen {
  @Composable
  override fun Content() {
    val repository = koinInject<JavLibraryRepository>()
    val performerRepository = koinInject<JavPerformerRepository>()
    val backstack = LocalBackStack.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<JavLibraryItem>?>(null) }
    var profile by remember(key) { mutableStateOf<JavPerformerEntity?>(null) }
    var aliases by remember(key) { mutableStateOf<List<String>>(emptyList()) }
    var merged by remember(key) { mutableStateOf<List<JavPerformerEntity>>(emptyList()) }
    var allPerformers by remember { mutableStateOf<List<JavPerformerEntity>>(emptyList()) }
    var avatarPath by remember(key) { mutableStateOf<String?>(null) }
    var showEdit by remember { mutableStateOf(false) }
    var showMerge by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(key, reload) {
      items = withContext(Dispatchers.IO) {
        runCatching { repository.loadItems() }.getOrDefault(emptyList())
      }
      profile = performerRepository.get(key)
      aliases = performerRepository.aliasesFor(key).map { it.aliasName }
      merged = performerRepository.mergedInto(key)
      allPerformers = performerRepository.active()
      avatarPath = performerRepository.avatarFor(key)
    }

    val displayName = profile?.name?.takeIf { it.isNotBlank() }
      ?: name.ifBlank { key }
    val films = remember(items, key) { items.orEmpty().forPerformer(key) }

    if (showEdit && profile != null) {
      JavPerformerEditDialog(
        performer = profile!!,
        aliases = aliases,
        merged = merged,
        onDismiss = { showEdit = false },
        onSave = { newName, newAliases, description ->
          scope.launch {
            try {
              performerRepository.updateProfile(key, newName, newAliases, description)
              showEdit = false
              reload++
            } catch (conflict: JavPerformerAliasConflictException) {
              error = conflict.aliasName
            }
          }
        },
        onRefreshAvatar = {
          scope.launch {
            avatarPath = performerRepository.avatarFor(key, force = true)
          }
        },
        onUnmerge = { sourceKey ->
          scope.launch {
            performerRepository.unmerge(sourceKey)
            reload++
          }
        },
        onMerge = {
          showEdit = false
          showMerge = true
        },
      )
    }

    if (showMerge) {
      JavPerformerMergeDialog(
        performers = allPerformers.filter { it.key != key },
        onDismiss = { showMerge = false },
        onSelect = { target ->
          scope.launch {
            performerRepository.merge(key, target.key)
            showMerge = false
            backstack.removeLastOrNull()
            backstack.add(JavPerformerScreen(target.key, target.name))
          }
        },
      )
    }

    error?.let { aliasName ->
      AlertDialog(
        onDismissRequest = { error = null },
        title = { Text(stringResource(R.string.jav_performer_alias_conflict_title)) },
        text = { Text(stringResource(R.string.jav_performer_alias_conflict_message, aliasName)) },
        confirmButton = {
          TextButton(onClick = { error = null }) {
            Text(stringResource(R.string.jav_library_subtitle_close))
          }
        },
      )
    }

    Scaffold(
      containerColor = Color.Transparent,
      topBar = {
        SettingsTopBar(
          title = displayName,
          actions = {
            if (profile != null) {
              IconButton(onClick = { showEdit = true }) {
                Icon(
                  Icons.Filled.Edit,
                  contentDescription = stringResource(R.string.jav_performer_edit),
                )
              }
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
                name = displayName,
                avatarPath = avatarPath,
                filmCount = films.size,
                watchedFilmCount = watchedFilms,
                playCount = playCount,
                totalWatchedMs = watchedMs,
                description = profile?.description,
                aliases = aliases,
                mergedNames = merged.map { it.name },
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
  avatarAttempt: Int,
  onClick: () -> Unit,
) {
  val performerRepository = koinInject<JavPerformerRepository>()
  var avatarPath by remember(summary.key, initialAvatarPath) {
    mutableStateOf(initialAvatarPath)
  }
  LaunchedEffect(summary.key, initialAvatarPath, avatarAttempt) {
    if (avatarPath == null) {
      avatarPath = performerRepository.avatarFor(summary.key)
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
  description: String?,
  aliases: List<String>,
  mergedNames: List<String>,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(16.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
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
      if (!description.isNullOrBlank()) {
        Text(
          text = description,
          style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.padding(top = 12.dp),
        )
      }
      if (aliases.isNotEmpty()) {
        Text(
          text = stringResource(R.string.jav_performer_also_known_as, aliases.joinToString(" / ")),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 10.dp),
        )
      }
      if (mergedNames.isNotEmpty()) {
        Text(
          text = stringResource(R.string.jav_performer_merged_names, mergedNames.joinToString(" / ")),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 6.dp),
        )
      }
    }
  }
}

@Composable
private fun JavPerformerEditDialog(
  performer: JavPerformerEntity,
  aliases: List<String>,
  merged: List<JavPerformerEntity>,
  onDismiss: () -> Unit,
  onSave: (String, List<String>, String?) -> Unit,
  onRefreshAvatar: () -> Unit,
  onUnmerge: (String) -> Unit,
  onMerge: () -> Unit,
) {
  var name by remember(performer.key) { mutableStateOf(performer.name) }
  var aliasText by remember(performer.key, aliases) { mutableStateOf(aliases.joinToString(", ")) }
  var description by remember(performer.key) { mutableStateOf(performer.description.orEmpty()) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.jav_performer_edit_title)) },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text(stringResource(R.string.jav_performer_name)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = aliasText,
          onValueChange = { aliasText = it },
          label = { Text(stringResource(R.string.jav_performer_aliases)) },
          supportingText = { Text(stringResource(R.string.jav_performer_aliases_summary)) },
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = description,
          onValueChange = { description = it },
          label = { Text(stringResource(R.string.jav_performer_description)) },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          TextButton(onClick = onRefreshAvatar) {
            Text(stringResource(R.string.jav_performer_refresh_portrait))
          }
          TextButton(onClick = onMerge) {
            Text(stringResource(R.string.jav_performer_merge))
          }
        }
        if (merged.isNotEmpty()) {
          Text(
            text = stringResource(R.string.jav_performer_merged_into_this),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          merged.forEach { source ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = source.name,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
              )
              TextButton(onClick = { onUnmerge(source.key) }) {
                Text(stringResource(R.string.jav_performer_unmerge))
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          onSave(
            name,
            aliasText.split(',', '\n').map { it.trim() }.filter { it.isNotBlank() },
            description,
          )
        },
      ) {
        Text(stringResource(R.string.jav_performer_save))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.jav_library_subtitle_close))
      }
    },
  )
}

@Composable
private fun JavPerformerMergeDialog(
  performers: List<JavPerformerEntity>,
  onDismiss: () -> Unit,
  onSelect: (JavPerformerEntity) -> Unit,
) {
  var selected by remember { mutableStateOf<JavPerformerEntity?>(null) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.jav_performer_merge_title)) },
    text = {
      if (performers.isEmpty()) {
        Text(stringResource(R.string.jav_performer_merge_empty))
      } else {
        LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
          items(performers, key = { it.key }) { performer ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { selected = performer }
                .padding(vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              RadioButton(
                selected = selected?.key == performer.key,
                onClick = { selected = performer },
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(text = performer.name)
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        enabled = selected != null,
        onClick = { selected?.let(onSelect) },
      ) {
        Text(stringResource(R.string.jav_performer_merge))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.jav_library_subtitle_close))
      }
    },
  )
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
