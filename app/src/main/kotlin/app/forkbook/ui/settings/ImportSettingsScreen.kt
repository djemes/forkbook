package app.forkbook.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.imports.VideoSearch
import app.forkbook.core.data.imports.VideoSearchPlan
import app.forkbook.core.data.settings.ImportSettings
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.VideoFindState
import app.forkbook.ui.common.ToggleRow
import app.forkbook.ui.format.Formats
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What "Find videos for my recipes" says when it starts: how many videos came from posts at once, and whether pages are read. */
data class FindVideosStarted(val fromPosts: Int, val readingPages: Boolean)

/** "Find videos for my recipes" (Phase 8.15): the plan shown before it runs, and the last run. */
@HiltViewModel
class FindVideosViewModel @Inject constructor(private val search: VideoSearch) : ViewModel() {
    val latest: StateFlow<ImportJob?> = search.latest.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    private val _plan = MutableStateFlow<VideoSearchPlan?>(null)
    val plan: StateFlow<VideoSearchPlan?> = _plan

    private val startedChannel = Channel<FindVideosStarted>(Channel.BUFFERED)
    val started = startedChannel.receiveAsFlow()

    /** Works out what it would look at, for the question. */
    fun ask() {
        viewModelScope.launch { _plan.value = search.plan() }
    }

    fun dismiss() {
        _plan.value = null
    }

    fun start() {
        val plan = _plan.value ?: return
        _plan.value = null
        viewModelScope.launch {
            val id = search.start(plan)
            startedChannel.send(FindVideosStarted(plan.posts.size, id != null))
        }
    }

    private companion object {
        const val STOP_MS = 5_000L
    }
}

@Composable
fun ImportSettingsRoute(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel(), videos: FindVideosViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val latest by videos.latest.collectAsStateWithLifecycle()
    val plan by videos.plan.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(videos) {
        videos.started.collect { started ->
            val words = listOfNotNull(
                started.fromPosts.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.find_videos_posts_done, it, it) },
                resources.getString(R.string.find_videos_started).takeIf { started.readingPages },
            )
            snackbar.showSnackbar(words.ifEmpty { listOf(resources.getString(R.string.find_videos_nothing)) }.joinToString(" "))
        }
    }
    settings?.let { s ->
        ImportSettingsScreen(
            s.imports,
            { change -> viewModel.setImports(change) },
            onBack,
            videos = FindVideosState(latest, plan),
            onFindVideos = videos::ask,
            onStartFindVideos = videos::start,
            onDismissFindVideos = videos::dismiss,
            snackbar = snackbar,
        )
    }
}

/** The last video search and the question before the next, for Settings › Imports. */
data class FindVideosState(val latest: ImportJob? = null, val plan: VideoSearchPlan? = null)

/** Settings › Imports (SET-12, Phase 8.10), laid out as Settings › Cooking; videos below pictures (Phase 8.15). */
@Composable
@Suppress("LongParameterList") // The settings, and Find videos' question and answers.
fun ImportSettingsScreen(
    settings: ImportSettings,
    onChange: ((ImportSettings) -> ImportSettings) -> Unit,
    onBack: () -> Unit,
    videos: FindVideosState = FindVideosState(),
    onFindVideos: () -> Unit = {},
    onStartFindVideos: () -> Unit = {},
    onDismissFindVideos: () -> Unit = {},
    snackbar: SnackbarHostState? = null,
) {
    SettingsScaffold(title = stringResource(R.string.settings_imports), onBack = onBack, snackbarHostState = snackbar) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            ToggleRow(stringResource(R.string.settings_download_pictures), stringResource(R.string.settings_download_pictures_summary), settings.downloadPictures) { on ->
                onChange { it.copy(downloadPictures = on) }
            }
            HelpLink(HelpEntry.IMPORT_PICTURES)
        }
        HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            stringResource(R.string.settings_videos),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
        )
        Column(Modifier.padding(horizontal = 16.dp)) {
            ToggleRow(stringResource(R.string.settings_video_previews), stringResource(R.string.settings_video_previews_summary), settings.videoPreviews) { on ->
                onChange { it.copy(videoPreviews = on) }
            }
        }
        ListItem(
            headlineContent = { Text(stringResource(R.string.settings_find_videos)) },
            supportingContent = {
                Column {
                    Text(stringResource(R.string.settings_find_videos_summary))
                    lastSearch(videos.latest)?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable(role = Role.Button, onClick = onFindVideos).padding(horizontal = 0.dp),
        )
        Column(Modifier.padding(horizontal = 16.dp)) { HelpLink(HelpEntry.RECIPE_VIDEO) }
    }
    videos.plan?.let { FindVideosDialog(it, onStartFindVideos, onDismissFindVideos) }
}

/** How the last search went, or how far the one running is. */
@Composable
private fun lastSearch(job: ImportJob?): String? {
    job ?: return null
    val locale = LocalConfiguration.current.locales[0]
    fun count(n: Int) = Formats.number(n.toDouble(), locale)
    val total = job.videos.size
    val looked = job.videos.count { it.state != VideoFindState.WAITING }
    return when (job.status) {
        ImportStatus.SAVED -> {
            val found = job.videos.count { it.state == VideoFindState.FOUND }
            val failed = job.videos.count { it.state == VideoFindState.FAILED }
            listOfNotNull(
                pluralStringResource(R.plurals.settings_find_videos_done, found, found, count(total)),
                failed.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.settings_find_videos_failed, it, it) },
            ).joinToString(" ")
        }
        ImportStatus.DISCARDED -> null
        else -> stringResource(R.string.settings_find_videos_running, count(looked), count(total))
    }
}

/** The question before a search: how many pages it opens and how many posts give their video at once. */
@Composable
private fun FindVideosDialog(plan: VideoSearchPlan, onStart: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.find_videos_title)) },
        text = {
            Column {
                val lines = buildList {
                    if (plan.total == 0) add(stringResource(R.string.find_videos_nothing))
                    if (plan.pages.isNotEmpty()) add(pluralStringResource(R.plurals.find_videos_pages, plan.pages.size, plan.pages.size))
                    if (plan.posts.isNotEmpty()) add(pluralStringResource(R.plurals.find_videos_posts, plan.posts.size, plan.posts.size))
                    if (plan.total > 0) add(stringResource(R.string.find_videos_only_recipes_without))
                }
                Text(lines.joinToString("\n\n"))
            }
        },
        confirmButton = {
            if (plan.total > 0) {
                TextButton(onClick = onStart) { Text(stringResource(R.string.find_videos_start)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.find_videos_ok)) }
            }
        },
        dismissButton = if (plan.total > 0) {
            { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
        } else {
            null
        },
    )
}
