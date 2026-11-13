package app.forkbook.ui.cooking

import android.app.Activity
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.ui.video.VideoActivity
import app.forkbook.ui.video.VideoSpot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Whether the controls show: a tap shows them, and they go after [HIDE_AFTER_MS] without a touch, or at the next tap.
 * With TalkBack on they stay, as buttons it can reach.
 */
@Stable
internal class VideoControlsState(private val alwaysOn: Boolean) {
    var visible by mutableStateOf(alwaysOn)
        private set
    var touched by mutableIntStateOf(0)
        private set
    val stays: Boolean get() = alwaysOn

    fun tap() {
        visible = alwaysOn || !visible
        touched++
    }

    fun used() {
        touched++
    }

    fun hide() {
        if (!alwaysOn) visible = false
    }
}

/** TalkBack (or another touch-exploring service) is on: the controls stay, as buttons it can reach. */
@Composable
internal fun talkBackOn(): Boolean {
    val context = LocalContext.current
    return remember(context) { context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true }
}

@Composable
internal fun rememberControls(): VideoControlsState {
    val talkBack = talkBackOn()
    val state = remember(talkBack) { VideoControlsState(talkBack) }
    LaunchedEffect(state, state.visible, state.touched) {
        if (state.visible && !state.stays) {
            delay(HIDE_AFTER_MS)
            state.hide()
        }
    }
    return state
}

/** A video file's controls over it: close and full screen at the top, back 10 s, play or pause and forward 10 s across the middle. */
@Composable
internal fun BoxScope.OverlayControls(video: CookingVideo, controls: VideoControlsState) {
    val white = IconButtonDefaults.iconButtonColors(contentColor = Color.White)
    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = SCRIM))) {
        IconButton(onClick = video::close, colors = white, modifier = Modifier.align(Alignment.TopStart)) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.cooking_video_hide))
        }
        FullScreenButton(video, white, Modifier.align(Alignment.TopEnd))
        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            SeekButton(video, controls, -SEEK_SECONDS, white)
            PlayPauseButton(video, controls, white, large = true)
            SeekButton(video, controls, SEEK_SECONDS, white)
        }
    }
}

/** YouTube's and Vimeo's controls, beside the video: close, back 10 s, play or pause, forward 10 s, full screen. */
@Composable
internal fun ControlsBar(video: CookingVideo, controls: VideoControlsState) {
    val colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
    Surface(
        shape = RoundedCornerShape(BAR_HEIGHT / 2),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 3.dp,
        modifier = Modifier.fillMaxWidth().height(BAR_HEIGHT),
    ) {
        Row(horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = video::close, colors = colors) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.cooking_video_hide)) }
            SeekButton(video, controls, -SEEK_SECONDS, colors)
            PlayPauseButton(video, controls, colors, large = false)
            SeekButton(video, controls, SEEK_SECONDS, colors)
            FullScreenButton(video, colors, Modifier)
        }
    }
}

@Composable
private fun PlayPauseButton(video: CookingVideo, controls: VideoControlsState, colors: IconButtonColors, large: Boolean) {
    val playing = video.session.playing
    IconButton(
        onClick = {
            video.playOrPause()
            controls.used()
        },
        colors = colors,
        modifier = if (large) Modifier.size(56.dp) else Modifier,
    ) {
        Icon(
            painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow),
            stringResource(if (playing) R.string.cooking_video_pause else R.string.cooking_video_play),
            modifier = if (large) Modifier.size(36.dp) else Modifier,
        )
    }
}

@Composable
private fun SeekButton(video: CookingVideo, controls: VideoControlsState, seconds: Int, colors: IconButtonColors) {
    IconButton(
        onClick = {
            video.seekBy(seconds)
            controls.used()
        },
        colors = colors,
    ) {
        val back = seconds < 0
        Icon(
            painterResource(if (back) R.drawable.ic_replay_10 else R.drawable.ic_forward_10),
            stringResource(if (back) R.string.cooking_video_back_10 else R.string.cooking_video_forward_10),
        )
    }
}

@Composable
private fun FullScreenButton(video: CookingVideo, colors: IconButtonColors, modifier: Modifier) {
    val context = LocalContext.current
    val session = video.session
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        if (VideoActivity.ended(result.data)) {
            session.seconds = 0
            video.close()
        } else {
            VideoActivity.spot(result.data)?.let {
                session.seconds = it.seconds
                session.playing = it.playing
                session.generation++
            }
        }
    }
    IconButton(
        onClick = { launcher.launch(VideoActivity.intent(context, video.ui.link.url, VideoSpot(session.seconds, session.playing))) },
        colors = colors,
        modifier = modifier,
    ) {
        Icon(painterResource(R.drawable.ic_fullscreen), stringResource(R.string.video_fullscreen))
    }
}

private const val HIDE_AFTER_MS = 3_000L
private const val SEEK_SECONDS = 10
private const val SCRIM = 0.35f
