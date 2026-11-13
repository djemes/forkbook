package app.forkbook.ui.video

import android.app.Activity
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.forkbook.R
import app.forkbook.core.importer.VideoHost
import app.forkbook.core.importer.VideoLink
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.LocalHelp
import app.forkbook.ui.help.showError
import app.forkbook.ui.recipe.CoverImage
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import java.io.File

/**
 * The recipe's photo at the top of its page, which is also its video (Phase 8.15, owner's design of 2026-11-10). A
 * button in the bottom-right corner, off the food, says "Video · YouTube"; tapping it crossfades the photo into the
 * player in the same place, and the frame grows to 16:9 while it plays (on a wide pane the frame keeps its height and the
 * player sits in the middle of it). Under the player, never over it: Full screen, Open in YouTube and Close. Close and
 * the video's end bring the photo back. A recipe with no photo shows the video's picture, or a plain frame when there's
 * none to show. A video that plays elsewhere gets "Open in Instagram" on the same button. With no connection, tapping
 * says so and the photo stays.
 *
 * With no video it's the photo alone, as before. [session] keeps where the video is across rotation and full screen.
 */
@Composable
@Suppress("LongParameterList", "LongMethod") // The photo, the video and where it is; one place that switches between them.
fun RecipeHero(
    coverPath: String?,
    video: VideoUi?,
    wide: Boolean,
    isOnline: () -> Boolean,
    snackbar: SnackbarHostState,
    modifier: Modifier = Modifier,
    session: VideoSession? = null,
) {
    val photoRatio = if (wide) WIDE_RATIO else PHOTO_RATIO
    if (video == null) {
        coverPath?.let { CoverImage(it, modifier.fillMaxWidth().aspectRatio(photoRatio), corner = CORNER) }
        return
    }
    val kept = session ?: rememberSaveable(video.link.url, saver = VideoSession.Saver) { VideoSession(VideoPlayback.initial(video)) }
    val uri = LocalUriHandler.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val openHelp = LocalHelp.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var state by kept::state
    var seconds by kept::seconds
    var playing by kept::playing
    var generation by kept::generation
    // Leaving the page stops the video: coming back shows the photo, ready to go on from where it was. A rotation, which
    // can also move the page into the two-pane layout, is back within a moment, so the video goes on.
    DisposableEffect(kept) {
        if (kept.state == PlayState.PLAYING && kept.leftAt.let { it != 0L && SystemClock.elapsedRealtime() - it > BACK_WITHIN_MS }) {
            kept.state = PlayState.READY
            kept.playing = true
        }
        kept.leftAt = 0L
        onDispose { kept.leftAt = SystemClock.elapsedRealtime() }
    }
    // A preview that arrives later can say the video doesn't play here.
    LaunchedEffect(video.preview) { if (state == PlayState.READY && video.preview?.embeddable == false) state = PlayState.BLOCKED }
    val back = {
        state = PlayState.READY
        playing = true
    }
    val fullScreen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        if (VideoActivity.ended(result.data)) {
            seconds = 0
            back()
        } else {
            VideoActivity.spot(result.data)?.let {
                seconds = it.seconds
                playing = it.playing
                // A new player, from where full screen got to.
                generation++
            }
        }
    }
    val open = { uri.openUri(video.link.url) }
    val say = { message: Int -> scope.launch { snackbar.showError(resources.getString(message), resources.getString(R.string.help_link)) { openHelp(HelpEntry.RECIPE_VIDEO) } } }
    val isPlaying = state == PlayState.PLAYING
    val picture = coverPath?.let { File(context.filesDir, it) } ?: video.preview?.thumbnail?.takeIf { video.previews }
    val restRatio = if (picture != null || wide) photoRatio else VIDEO_RATIO
    val ratio by animateFloatAsState(if (isPlaying && !wide) VIDEO_RATIO else restRatio, tween(RESIZE_MS), label = "hero ratio")
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(CORNER))) {
            Crossfade(isPlaying, animationSpec = tween(FADE_MS), label = "hero") { showPlayer ->
                if (showPlayer) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxHeight().aspectRatio(VIDEO_RATIO).align(Alignment.Center).background(Color.Black)) {
                            key(generation) {
                                VideoPlayer(
                                    video.link,
                                    VideoSpot(seconds, playing),
                                    onSpot = {
                                        seconds = it.seconds
                                        // The pause on leaving the screen isn't the user's: a rotation goes on playing.
                                        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) playing = it.playing
                                    },
                                    onError = { code ->
                                        state = VideoPlayback.error(code)
                                        say(if (state == PlayState.BLOCKED) R.string.video_blocked else R.string.video_unplayable)
                                    },
                                    onEnded = {
                                        seconds = 0
                                        back()
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                } else {
                    HeroPicture(picture, isThumbnail = coverPath == null) {
                        HeroButton(video.link, opensOutside = VideoPlayback.opensOutside(video, state)) {
                            when {
                                VideoPlayback.opensOutside(video, state) -> open()
                                VideoPlayback.play(video, isOnline()) == PlayState.OFFLINE ->
                                    scope.launch { snackbar.showSnackbar(resources.getString(R.string.video_offline)) }
                                else -> state = PlayState.PLAYING
                            }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(isPlaying) {
            PlayingRow(
                video.link,
                onFullScreen = { fullScreen.launch(VideoActivity.intent(context, video.link.url, VideoSpot(seconds, playing))) },
                onOpen = open,
                onClose = back,
            )
        }
    }
}

/** The photo, or the video's own picture when the recipe has none, or a plain frame; [button] in its bottom-right corner. */
@Composable
private fun HeroPicture(picture: File?, isThumbnail: Boolean, button: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        if (picture != null) {
            AsyncImage(
                model = picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // YouTube's picture is 4:3 with the 16:9 frame inside: slightly enlarged, its black bands never show.
                modifier = Modifier.fillMaxSize().then(
                    if (isThumbnail) Modifier.graphicsLayer(scaleX = THUMBNAIL_SCALE, scaleY = THUMBNAIL_SCALE) else Modifier,
                ),
            )
        } else {
            Icon(
                painterResource(R.drawable.ic_videocam),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = FAINT),
                modifier = Modifier.align(Alignment.Center).size(40.dp),
            )
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(12.dp)) { button() }
    }
}

/**
 * "Video · YouTube" with a round play button, on a light see-through pill that reads on any photo, light or dark; for a
 * video that plays elsewhere, "Open in Instagram". One button for TalkBack: "Play recipe video".
 */
@Composable
private fun HeroButton(link: VideoLink, opensOutside: Boolean, onClick: () -> Unit) {
    val label = if (opensOutside) openLabel(link) else stringResource(R.string.video_label, sourceName(link))
    val description = if (opensOutside) label else stringResource(R.string.video_play)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(percent = 50),
        color = Color.White.copy(alpha = BACKING_ALPHA),
        contentColor = ON_BACKING,
        shadowElevation = 2.dp,
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = description },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                Icon(
                    painterResource(if (opensOutside) R.drawable.ic_open_in_new else R.drawable.ic_play_arrow),
                    contentDescription = null,
                    modifier = Modifier.padding(7.dp).size(if (opensOutside) 18.dp else 22.dp),
                )
            }
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/** Under a playing video: Full screen, "Open in …", and × to close, never over the player. Wraps at large text sizes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayingRow(link: VideoLink, onFullScreen: () -> Unit, onOpen: () -> Unit, onClose: () -> Unit) {
    val padding = PaddingValues(horizontal = 8.dp)
    FlowRow(itemVerticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = onFullScreen, contentPadding = padding, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.ic_fullscreen), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.video_fullscreen), modifier = Modifier.padding(start = 8.dp))
        }
        TextButton(onClick = onOpen, contentPadding = padding, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(openLabel(link), modifier = Modifier.padding(start = 8.dp))
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onClose) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.video_close), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/**
 * Where a recipe's video is: its state, the second it got to, whether it was playing, and which player this is. Held
 * by [VideoSessions] while the app runs, so a rotation that moves the page into another pane keeps it too.
 */
class VideoSession(state: PlayState = PlayState.READY, seconds: Int = 0, playing: Boolean = true, generation: Int = 0) {
    var state by mutableStateOf(state)
    var seconds by mutableIntStateOf(seconds)
    var playing by mutableStateOf(playing)
    var generation by mutableIntStateOf(generation)

    /** When the hero last left the screen ([SystemClock.elapsedRealtime]); 0 while it's shown. */
    var leftAt = 0L

    companion object {
        val Saver: Saver<VideoSession, List<Any>> = Saver(
            save = { listOf(it.state.name, it.seconds, it.playing, it.generation) },
            restore = { VideoSession(PlayState.valueOf(it[0] as String), it[1] as Int, it[2] as Boolean, it[3] as Int) },
        )
    }
}

/** Where a video is, as the button names it: "YouTube", "Instagram", or a site's address. */
@Composable
fun sourceName(link: VideoLink): String = when (link.host) {
    VideoHost.YOUTUBE -> stringResource(R.string.video_source_youtube)
    VideoHost.VIMEO -> stringResource(R.string.video_source_vimeo)
    VideoHost.FILE -> stringResource(R.string.video_source_file)
    VideoHost.INSTAGRAM -> stringResource(R.string.video_source_instagram)
    VideoHost.TIKTOK -> stringResource(R.string.video_source_tiktok)
    VideoHost.FACEBOOK -> stringResource(R.string.video_source_facebook)
    VideoHost.WEB -> (link as? VideoLink.Page)?.site ?: stringResource(R.string.video_source_file)
}

/** "Open in YouTube", or "Open in browser" for a file or a site. */
@Composable
fun openLabel(link: VideoLink): String = when (link.host) {
    VideoHost.FILE, VideoHost.WEB -> stringResource(R.string.video_open_browser)
    else -> stringResource(R.string.video_open_in, sourceName(link))
}

const val VIDEO_RATIO = 16f / 9f
private const val PHOTO_RATIO = 16f / 10f
private const val WIDE_RATIO = 21f / 9f
private val CORNER = 16.dp
private const val FADE_MS = 250
private const val RESIZE_MS = 300
private const val FAINT = 0.6f
private const val THUMBNAIL_SCALE = 1.03f
private const val BACKING_ALPHA = 0.82f

/** Dark text and icons on the light backing, in light and dark theme alike: it sits on a photo, not on the page. */
private val ON_BACKING = Color(0xFF1A1C1A)

/** A page back on screen within this long was only turned (or left for cooking mode), so its video goes on. */
internal const val BACK_WITHIN_MS = 4_000L
