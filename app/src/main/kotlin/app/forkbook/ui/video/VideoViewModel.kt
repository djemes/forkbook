package app.forkbook.ui.video

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.imports.OnlineCheck
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.video.PreviewResult
import app.forkbook.core.data.video.VideoPreview
import app.forkbook.core.data.video.VideoPreviews
import app.forkbook.core.importer.VideoLink
import app.forkbook.core.importer.VideoLinks
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A recipe video's preview for the recipe page and the editor (Phase 8.15): asked for only when the screen shows a
 * video link and "Show video previews" is on.
 */
@HiltViewModel
class VideoViewModel @Inject constructor(
    private val previews: VideoPreviews,
    settings: SettingsRepository,
    private val online: OnlineCheck,
    private val sessions: VideoSessions,
    private val device: DevicePrefs,
) : ViewModel() {

    /** "Show video previews"; null until the settings are read, so nothing loads before they are. */
    val previewsOn: StateFlow<Boolean?> = settings.settings.map { it.imports.videoPreviews }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val known = MutableStateFlow<Map<String, VideoPreview>>(emptyMap())
    val loaded: StateFlow<Map<String, VideoPreview>> = known

    fun load(link: VideoLink) {
        if (known.value.containsKey(link.url)) return
        previews.cached(link)?.let { cached -> known.update { it + (link.url to cached) } }
        viewModelScope.launch {
            (previews.preview(link) as? PreviewResult.Ready)?.let { ready -> known.update { it + (link.url to ready.preview) } }
        }
    }

    fun isOnline(): Boolean = online.isOnline()

    /** The video's session for [url], kept while the app runs: a rotation into the two-pane layout keeps the video going. */
    fun session(url: String, initial: () -> PlayState): VideoSession = sessions.session(url, initial)

    /** Cooking mode's one-time "Hold and drag to move" (owner, 2026-11-14): still to show on this phone. */
    fun moveHintDue(): Boolean = !device.state.value.videoMoveHintShown

    fun moveHintShown() = device.update { it.copy(videoMoveHintShown = true) }
}

/**
 * Where each recipe video is, while the app runs (Phase 8.15). Held here, not by a screen's view model: turning the
 * phone can move the recipe page into the two-pane layout, which is another screen. Leaving the page resets it
 * ([RecipeVideo]).
 */
@Singleton
class VideoSessions @Inject constructor() {
    private val sessions = mutableMapOf<String, VideoSession>()

    fun session(url: String, initial: () -> PlayState): VideoSession = sessions.getOrPut(url) { VideoSession(initial()) }
}

/** [url] as the card's state, with its preview loaded when previews are on. Null for no link, or one that isn't a link. */
@Composable
fun rememberVideoUi(url: String?, viewModel: VideoViewModel = hiltViewModel()): VideoUi? {
    val link = remember(url) { VideoLinks.parse(url) } ?: return null
    val previewsOn by viewModel.previewsOn.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val on = previewsOn ?: return null
    LaunchedEffect(link, on) { if (on) viewModel.load(link) }
    return VideoUi(link, on, loaded[link.url].takeIf { on })
}
