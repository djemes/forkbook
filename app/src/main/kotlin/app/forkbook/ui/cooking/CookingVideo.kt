package app.forkbook.ui.cooking

import android.app.Activity
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.cooking.DockCorner
import app.forkbook.core.domain.cooking.VideoDock
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.LocalHelp
import app.forkbook.ui.help.showError
import app.forkbook.ui.video.BACK_WITHIN_MS
import app.forkbook.ui.video.PlayState
import app.forkbook.ui.video.VIDEO_RATIO
import app.forkbook.ui.video.VideoActivity
import app.forkbook.ui.video.VideoPlayback
import app.forkbook.ui.video.VideoPlayer
import app.forkbook.ui.video.VideoSession
import app.forkbook.ui.video.VideoSpot
import app.forkbook.ui.video.VideoUi
import app.forkbook.ui.video.openLabel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Cooking mode's video (Phase 8.16): the recipe's video, its [session] (shared with the recipe page, so it goes on from
 * the same second), whether the player is open, where it rests, and how many times a ringing timer paused it.
 */
@Stable
class CookingVideo(ui: VideoUi, val session: VideoSession, shown: Boolean, corner: DockCorner, private val isOnline: () -> Boolean) {
    /** Updated when a preview arrives (it can say the video doesn't play here). */
    var ui by mutableStateOf(ui)
    var shown by mutableStateOf(shown)
    var corner by mutableStateOf(corner)
    var pauses by mutableIntStateOf(0)

    /** The top bar's button: open or close the player, or open a video that doesn't play here in its own app. */
    fun toggle(openOutside: () -> Unit, offline: () -> Unit) {
        when {
            VideoPlayback.opensOutside(ui, session.state) -> openOutside()
            shown -> close()
            VideoPlayback.play(ui, isOnline()) == PlayState.OFFLINE -> offline()
            else -> {
                session.state = PlayState.PLAYING
                shown = true
            }
        }
    }

    fun close() {
        shown = false
        if (session.state == PlayState.PLAYING) session.state = PlayState.READY
        session.playing = true
    }

    /** A timer started ringing: the video pauses, so the alarm is what's heard (owner's choice, Q1). */
    fun pause() {
        if (shown) pauses++
    }
}

/**
 * The video for cooking mode, or null when the recipe has none. A video still playing on the recipe page when cooking
 * started opens at once, at the same second.
 */
@Composable
fun rememberCookingVideo(ui: VideoUi?, session: (String) -> VideoSession, isOnline: () -> Boolean): CookingVideo? {
    if (ui == null) return null
    val kept = remember(ui.link.url) { session(ui.link.url) }
    var shown by rememberSaveable(ui.link.url) {
        val left = kept.leftAt
        // The recipe page is still on screen while cooking mode slides in (left is 0), or it just left.
        mutableStateOf(kept.state == PlayState.PLAYING && (left == 0L || SystemClock.elapsedRealtime() - left <= BACK_WITHIN_MS))
    }
    var corner by rememberSaveable { mutableStateOf(DockCorner.BOTTOM_END) }
    val video = remember(kept) { CookingVideo(ui, kept, shown, corner, isOnline) }
    SideEffect { video.ui = ui }
    // Kept across rotation and process death.
    LaunchedEffect(video) {
        snapshotFlow { video.shown to video.corner }.collect { (s, c) ->
            shown = s
            corner = c
        }
    }
    return video
}

/** The top bar's video button: "Show the video", "Hide the video", or "Open in Instagram" for one that plays elsewhere. */
@Composable
internal fun VideoButton(video: CookingVideo, snackbar: SnackbarHostState) {
    val uri = LocalUriHandler.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val outside = VideoPlayback.opensOutside(video.ui, video.session.state)
    val label = when {
        outside -> openLabel(video.ui.link)
        video.shown -> stringResource(R.string.cooking_video_hide)
        else -> stringResource(R.string.cooking_video_show)
    }
    IconButton(
        onClick = {
            video.toggle(
                openOutside = { uri.openUri(video.ui.link.url) },
                offline = { scope.launch { snackbar.showSnackbar(resources.getString(R.string.video_offline)) } },
            )
        },
    ) {
        Icon(
            painterResource(if (outside) R.drawable.ic_open_in_new else R.drawable.ic_videocam),
            contentDescription = label,
            tint = if (video.shown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** The card's size in a window [areaWidth] wide: the video's width, and the card's height with its button row. */
@Composable
internal fun videoCardSize(areaWidth: Dp): Pair<Dp, Dp> {
    val density = LocalDensity.current.density
    val width = VideoDock.videoWidth(areaWidth.value, density, VIDEO_MARGIN.value).dp
    return width to (VideoDock.videoHeight(width.value).dp + CONTROLS_HEIGHT)
}

/** What the steps leave free above or below them while the floating video is open. */
@Composable
internal fun videoReserve(video: CookingVideo?, areaWidth: Dp): Pair<Dp, Dp> {
    if (video == null || !video.shown) return 0.dp to 0.dp
    val (_, height) = videoCardSize(areaWidth)
    val room = VideoDock.reserved(height.value, VIDEO_MARGIN.value).dp
    return if (video.corner.top) room to 0.dp else 0.dp to room
}

/**
 * The floating video over a single-pane cooking mode (Phase 8.16): dragged anywhere, it settles in the nearest corner
 * when let go, in the room the steps leave free ([videoReserve]), so it never covers the step or the timers. TalkBack
 * moves it with an action per corner.
 */
@Composable
internal fun BoxWithConstraintsScope.FloatingVideo(video: CookingVideo, snackbar: SnackbarHostState) {
    if (!video.shown) return
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val (width, height) = videoCardSize(maxWidth)
    val areaW = constraints.maxWidth.toFloat()
    val areaH = constraints.maxHeight.toFloat()
    val cardW = with(density) { width.toPx() }
    val cardH = with(density) { height.toPx() }
    val margin = with(density) { VIDEO_MARGIN.toPx() }
    fun target(corner: DockCorner): Offset = VideoDock.position(corner, areaW, areaH, cardW, cardH, margin, rtl).let { Offset(it.first, it.second) }
    val offset = remember { Animatable(target(video.corner), Offset.VectorConverter) }
    var dragging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(video.corner, areaW, areaH, cardW, cardH) { if (!dragging) offset.animateTo(target(video.corner)) }
    val drag = Modifier.pointerInput(areaW, areaH, cardW, cardH, rtl) {
        detectDragGestures(
            onDragStart = { dragging = true },
            onDragEnd = {
                dragging = false
                val at = offset.value
                val corner = VideoDock.nearest(at.x + cardW / 2, at.y + cardH / 2, areaW, areaH, rtl)
                video.corner = corner
                scope.launch { offset.animateTo(target(corner)) }
            },
            onDragCancel = {
                dragging = false
                scope.launch { offset.animateTo(target(video.corner)) }
            },
        ) { change, amount ->
            change.consume()
            scope.launch { offset.snapTo(offset.value + amount) }
        }
    }
    val moves = moveActions(video, rtl)
    VideoCard(
        video,
        snackbar,
        handle = drag.then(Modifier.semantics { customActions = moves }),
        modifier = Modifier
            .absoluteOffset { IntOffset(offset.value.x.roundToInt(), offset.value.y.roundToInt()) }
            .width(width),
        draggable = true,
    )
}

/** The video at the top of the side pane, on windows wide enough for two panes: nothing to move. */
@Composable
internal fun DockedVideo(video: CookingVideo, snackbar: SnackbarHostState) {
    if (video.shown) VideoCard(video, snackbar, handle = Modifier, modifier = Modifier.fillMaxWidth(), draggable = false)
}

@Composable
private fun moveActions(video: CookingVideo, rtl: Boolean): List<CustomAccessibilityAction> = DockCorner.entries
    .filter { it != video.corner }
    .map { corner ->
        val left = corner.start != rtl
        val label = stringResource(
            when {
                corner.top && left -> R.string.cooking_video_move_top_left
                corner.top -> R.string.cooking_video_move_top_right
                left -> R.string.cooking_video_move_bottom_left
                else -> R.string.cooking_video_move_bottom_right
            },
        )
        CustomAccessibilityAction(label) {
            video.corner = corner
            true
        }
    }

/**
 * The card: a row of buttons above the 16:9 player, never over it (YouTube's rules for embedded players): the drag
 * handle, Full screen and ×. Errors close it and say why, as on the recipe page.
 */
@Composable
@Suppress("LongMethod") // The card, its player and what the player says back.
private fun VideoCard(video: CookingVideo, snackbar: SnackbarHostState, handle: Modifier, modifier: Modifier, draggable: Boolean) {
    val session = video.session
    val context = LocalContext.current
    val resources = LocalResources.current
    val openHelp = LocalHelp.current
    val scope = rememberCoroutineScope()
    val fullScreen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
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
    Surface(
        shape = RoundedCornerShape(12.dp),
        shadowElevation = if (draggable) 6.dp else 0.dp,
        tonalElevation = 3.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = CONTROLS_HEIGHT).then(handle)) {
                if (draggable) {
                    Icon(
                        painterResource(R.drawable.ic_drag_handle),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp).size(20.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { fullScreen.launch(VideoActivity.intent(context, video.ui.link.url, VideoSpot(session.seconds, session.playing))) }) {
                    Icon(painterResource(R.drawable.ic_fullscreen), contentDescription = stringResource(R.string.video_fullscreen))
                }
                IconButton(onClick = video::close) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.cooking_video_hide))
                }
            }
            Box(Modifier.fillMaxWidth().aspectRatio(VIDEO_RATIO).background(Color.Black)) {
                key(session.generation) {
                    VideoPlayer(
                        video.ui.link,
                        VideoSpot(session.seconds, session.playing),
                        onSpot = {
                            session.seconds = it.seconds
                            session.playing = it.playing
                        },
                        onError = { code ->
                            session.state = VideoPlayback.error(code)
                            video.shown = false
                            val message = if (session.state == PlayState.BLOCKED) R.string.video_blocked else R.string.video_unplayable
                            scope.launch { snackbar.showError(resources.getString(message), resources.getString(R.string.help_link)) { openHelp(HelpEntry.RECIPE_VIDEO) } }
                        },
                        onEnded = {
                            session.seconds = 0
                            video.close()
                        },
                        modifier = Modifier.fillMaxSize(),
                        pauses = video.pauses,
                    )
                }
            }
        }
    }
}

private val VIDEO_MARGIN = 12.dp
private val CONTROLS_HEIGHT = 48.dp
