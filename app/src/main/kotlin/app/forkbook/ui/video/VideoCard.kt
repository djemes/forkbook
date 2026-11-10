package app.forkbook.ui.video

import android.app.Activity
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.forkbook.R
import app.forkbook.core.importer.VideoHost
import app.forkbook.core.importer.VideoLink
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import coil3.compose.AsyncImage
import java.io.File

/**
 * A recipe's video, under its photo (Phase 8.15). The card shows the video's picture with a round play button and
 * where it's from; Play plays it right there in a 16:9 frame, with Full screen and "Open in …" under it. A video that
 * plays elsewhere gets a small card that opens it. Where it was is kept across rotation, full screen and process death.
 * [isOnline] is asked when Play is tapped.
 */
@Composable
fun RecipeVideo(
    ui: VideoUi,
    isOnline: () -> Boolean,
    modifier: Modifier = Modifier,
    session: VideoSession = rememberSaveable(ui.link.url, saver = VideoSession.Saver) { VideoSession(VideoPlayback.initial(ui)) },
) {
    val uri = LocalUriHandler.current
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var state by session::state
    var seconds by session::seconds
    var playing by session::playing
    var generation by session::generation
    // Leaving the page stops the video: coming back shows the card, ready to go on from where it was. A rotation, which
    // can also move the page into the two-pane layout, is back within a moment, so the video goes on.
    DisposableEffect(session) {
        if (session.state == PlayState.PLAYING && session.leftAt.let { it != 0L && SystemClock.elapsedRealtime() - it > BACK_WITHIN_MS }) {
            session.state = PlayState.READY
            session.playing = true
        }
        session.leftAt = 0L
        onDispose { session.leftAt = SystemClock.elapsedRealtime() }
    }
    // A preview that arrives later can say the video doesn't play here.
    LaunchedEffect(ui.preview) { if (state == PlayState.READY && ui.preview?.embeddable == false) state = PlayState.BLOCKED }
    val fullScreen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            VideoActivity.spot(result.data)?.let {
                seconds = it.seconds
                playing = it.playing
                // A new player, from where full screen got to.
                generation++
            }
        }
    }
    val open = { uri.openUri(ui.link.url) }
    when {
        VideoPlayback.opensOutside(ui, state) -> OutsideCard(ui.link, state, open, modifier)
        state == PlayState.PLAYING -> Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Square corners: the player is shown as its service draws it, with nothing cut off.
            Box(Modifier.fillMaxWidth().aspectRatio(VIDEO_RATIO).background(Color.Black)) {
                key(generation) {
                    VideoPlayer(
                        ui.link,
                        VideoSpot(seconds, playing),
                        onSpot = {
                            seconds = it.seconds
                            // The pause on leaving the screen isn't the user's: a rotation goes on playing.
                            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) playing = it.playing
                        },
                        onError = { state = VideoPlayback.error(it) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            PlayingRow(
                ui.link,
                onFullScreen = { fullScreen.launch(VideoActivity.intent(context, ui.link.url, VideoSpot(seconds, playing))) },
                onOpen = open,
            )
        }
        state == PlayState.OFFLINE -> OfflineFrame(onRetry = { state = VideoPlayback.retry(ui, isOnline()) }, modifier)
        else -> PreviewCard(ui, onPlay = { if (ui.link.playsInApp) state = VideoPlayback.play(ui, isOnline()) else open() }, modifier)
    }
}

/**
 * Where a recipe's video is: its card's state, the second it got to, whether it was playing, and which player this is.
 * Kept by the page's view model while the app runs, so a rotation that moves the page into another pane keeps it too;
 * saved with the screen otherwise.
 */
class VideoSession(state: PlayState = PlayState.READY, seconds: Int = 0, playing: Boolean = true, generation: Int = 0) {
    var state by mutableStateOf(state)
    var seconds by mutableIntStateOf(seconds)
    var playing by mutableStateOf(playing)
    var generation by mutableIntStateOf(generation)

    /** When the card last left the screen ([SystemClock.elapsedRealtime]); 0 while it's shown. */
    var leftAt = 0L

    companion object {
        val Saver: Saver<VideoSession, List<Any>> = Saver(
            save = { listOf(it.state.name, it.seconds, it.playing, it.generation) },
            restore = { VideoSession(PlayState.valueOf(it[0] as String), it[1] as Int, it[2] as Boolean, it[3] as Int) },
        )
    }
}

/** The video's picture, a large round play button, and where it's from. With previews off, the play button alone. */
@Composable
fun PreviewCard(ui: VideoUi, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val source = sourceName(ui.link)
    val description = stringResource(R.string.video_play_from, source)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(VIDEO_RATIO)
            .clip(RoundedCornerShape(CORNER))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(role = Role.Button, onClick = onPlay)
            .semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        val thumbnail: File? = ui.preview?.thumbnail?.takeIf { ui.previews }
        if (thumbnail != null) {
            // Slightly enlarged: YouTube's picture is 4:3 with the 16:9 frame inside, and its black bands can show a pixel.
            AsyncImage(
                model = thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = THUMBNAIL_SCALE, scaleY = THUMBNAIL_SCALE),
            )
            // A shade under the label, so it reads on any picture.
            Box(
                Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = SHADE)), startY = SHADE_START)),
            )
        } else {
            Icon(
                painterResource(R.drawable.ic_videocam),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = FAINT),
                modifier = Modifier.align(Alignment.TopEnd).padding(16.dp).size(28.dp),
            )
        }
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, shadowElevation = 4.dp, modifier = Modifier.size(PLAY_SIZE)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_play_arrow),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(PLAY_ICON),
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = LABEL_ALPHA),
            modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
        ) {
            Text(
                source,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

/** Under a playing video: Full screen, and "Open in …" for its own app or site. Never over the player. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayingRow(link: VideoLink, onFullScreen: () -> Unit, onOpen: () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onFullScreen, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.ic_fullscreen), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.video_fullscreen), modifier = Modifier.padding(start = 8.dp))
        }
        TextButton(onClick = onOpen, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(openLabel(link), modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** "Video needs an internet connection", in the frame the video would play in. */
@Composable
fun OfflineFrame(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(VIDEO_RATIO)
            .clip(RoundedCornerShape(CORNER))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Icon(painterResource(R.drawable.ic_cloud_off), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
        Text(stringResource(R.string.video_offline), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.video_try_again)) }
    }
}

/** A video that plays in its own app or site: where it is, why when it's because it can't play here, and "Open in …". */
@Composable
fun OutsideCard(link: VideoLink, state: PlayState, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val reason = when (state) {
        PlayState.BLOCKED -> stringResource(R.string.video_blocked)
        PlayState.FAILED -> stringResource(R.string.video_unplayable)
        else -> null
    }
    Surface(
        shape = RoundedCornerShape(CORNER),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) { if (reason != null) liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top,
            modifier = Modifier.padding(16.dp),
        ) {
            Icon(painterResource(R.drawable.ic_videocam), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.video_on_source, sourceName(link)),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                reason?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                OutlinedButton(onClick = onOpen, modifier = Modifier.padding(top = 4.dp).heightIn(min = 48.dp)) {
                    Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(openLabel(link), modifier = Modifier.padding(start = 8.dp))
                }
                if (reason != null) HelpLink(HelpEntry.RECIPE_VIDEO)
            }
        }
    }
}

/** Where a video is, as the card names it: "YouTube", "Instagram", or a site's address. */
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

/** A card back on screen within this was only turned or moved between panes. */
private const val BACK_WITHIN_MS = 4_000L
private val CORNER = 16.dp
private val PLAY_SIZE = 72.dp
private val PLAY_ICON = 40.dp
private const val SHADE = 0.45f
private const val SHADE_START = 200f
private const val FAINT = 0.6f
private const val THUMBNAIL_SCALE = 1.03f
private const val LABEL_ALPHA = 0.9f
