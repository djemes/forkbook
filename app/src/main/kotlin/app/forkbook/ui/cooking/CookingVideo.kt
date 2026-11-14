package app.forkbook.ui.cooking

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.cooking.DockColumn
import app.forkbook.core.domain.cooking.DockSpot
import app.forkbook.core.domain.cooking.VideoDock
import app.forkbook.core.importer.VideoLink
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.LocalHelp
import app.forkbook.ui.help.showError
import app.forkbook.ui.theme.Motion
import app.forkbook.ui.video.BACK_WITHIN_MS
import app.forkbook.ui.video.PlayState
import app.forkbook.ui.video.VIDEO_RATIO
import app.forkbook.ui.video.VideoControl
import app.forkbook.ui.video.VideoPlayback
import app.forkbook.ui.video.VideoPlayer
import app.forkbook.ui.video.VideoSession
import app.forkbook.ui.video.VideoSpot
import app.forkbook.ui.video.VideoUi
import app.forkbook.ui.video.openLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Cooking mode's video (Phase 8.16): the recipe's video, its [session] (shared with the recipe page, so it goes on from
 * the same second), whether the player is open, where it rests, and the [control] that plays, pauses and seeks it.
 */
@Stable
@Suppress("LongParameterList") // The video, its session, where it is, and the one-time hint.
class CookingVideo(
    ui: VideoUi,
    val session: VideoSession,
    shown: Boolean,
    spot: DockSpot,
    private val hint: MoveHint = MoveHint.NEVER,
    private val isOnline: () -> Boolean,
) {
    /** Updated when a preview arrives (it can say the video doesn't play here). */
    var ui by mutableStateOf(ui)
    var shown by mutableStateOf(shown)
    var spot by mutableStateOf(spot)

    /** How many times a ringing timer paused it. */
    var pauses by mutableIntStateOf(0)
    val control = VideoControl()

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
        if (!shown) return
        pauses++
        control.pause()
    }

    fun playOrPause() {
        if (session.playing) control.pause() else control.play()
        // Said at once, so the button changes before the player reports back.
        session.playing = !session.playing
    }

    fun seekBy(seconds: Int) {
        control.seekBy(seconds)
        session.seconds = (session.seconds + seconds).coerceAtLeast(0)
    }

    /** YouTube's and Vimeo's players: nothing of the app's may be drawn over them, so the controls sit beside them. */
    val controlsBeside: Boolean get() = ui.link !is VideoLink.File

    /** Whether "Hold and drag to move" is still to show; once asked and true, it's counted as shown on this phone. */
    fun takeMoveHint(): Boolean = hint.due().also { if (it) hint.shown() }
}

/** Cooking mode's one-time "Hold and drag to move" (owner, 2026-11-14): whether it's still due, and that it was shown. */
class MoveHint(val due: () -> Boolean, val shown: () -> Unit) {
    companion object {
        val NEVER = MoveHint({ false }, {})
    }
}

/**
 * The video for cooking mode, or null when the recipe has none. A video still playing on the recipe page when cooking
 * started opens at once, at the same second.
 */
@Composable
fun rememberCookingVideo(ui: VideoUi?, session: (String) -> VideoSession, isOnline: () -> Boolean, hint: MoveHint = MoveHint.NEVER): CookingVideo? {
    if (ui == null) return null
    val kept = remember(ui.link.url) { session(ui.link.url) }
    var shown by rememberSaveable(ui.link.url) {
        val left = kept.leftAt
        // The recipe page is still on screen while cooking mode slides in (left is 0), or it just left.
        mutableStateOf(kept.state == PlayState.PLAYING && (left == 0L || SystemClock.elapsedRealtime() - left <= BACK_WITHIN_MS))
    }
    var spot by rememberSaveable { mutableStateOf(DockSpot.BOTTOM_END) }
    val video = remember(kept) { CookingVideo(ui, kept, shown, spot, hint, isOnline) }
    SideEffect { video.ui = ui }
    // Kept across rotation and process death.
    LaunchedEffect(video) {
        snapshotFlow { video.shown to video.spot }.collect { (s, c) ->
            shown = s
            spot = c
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

/** The card's size in an area [areaWidth] wide: the video's width and height, with nothing else on it. */
@Composable
internal fun videoCardSize(areaWidth: Dp): Pair<Dp, Dp> {
    val density = LocalDensity.current.density
    val width = VideoDock.videoWidth(areaWidth.value, density, VIDEO_MARGIN.value).dp
    return width to VideoDock.videoHeight(width.value).dp
}

/** What the steps leave free above or below them while the floating video is open. */
@Composable
internal fun videoReserve(video: CookingVideo?, areaWidth: Dp): Pair<Dp, Dp> {
    if (video == null || !video.shown) return 0.dp to 0.dp
    val (_, height) = videoCardSize(areaWidth)
    // With TalkBack the controls beside the video stay, so the steps leave room for them too.
    val bar = if (video.controlsBeside && talkBackOn()) BAR_HEIGHT + BAR_GAP else 0.dp
    val room = VideoDock.reserved(height.value, VIDEO_MARGIN.value).dp + bar
    return if (video.spot.top) room to 0.dp else 0.dp to room
}

/**
 * The floating video over a single-pane cooking mode (Phase 8.16, owner's feedback of 2026-11-13 and 2026-11-14): only
 * the video, no bar. Press and hold, then drag it anywhere: a faint band across the top and the bottom shows where it
 * can rest, one outline the place it would settle in, with a light tick at each change; let go and it moves there, in the room the steps leave
 * free ([videoReserve]), so it never covers the step or the timers. A tap shows the controls. The first time on a phone,
 * "Hold and drag to move" shows beside it while it leans toward the next place. TalkBack moves it with an action per
 * place.
 */
@Composable
@Suppress("LongMethod") // The card, its slots, its controls and its hint share the card's position.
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
    val spots = VideoDock.spots(areaW, areaH, cardW, cardH, margin, rtl)
    fun target(spot: DockSpot): Offset = VideoDock.position(spot, areaW, areaH, cardW, cardH, margin, rtl).let { Offset(it.first, it.second) }
    fun nearest(at: Offset): DockSpot = VideoDock.nearest(at.x + cardW / 2, at.y + cardH / 2, areaW, areaH, cardW, cardH, margin, rtl)
    val offset = remember { Animatable(target(video.spot), Offset.VectorConverter) }
    var dragging by remember { mutableStateOf(false) }
    // While dragging: the place the card would settle in if let go now.
    var aim by remember { mutableStateOf(video.spot) }
    val scope = rememberCoroutineScope()
    val controls = rememberControls()
    val haptics = LocalHapticFeedback.current
    val talkBack = talkBackOn()
    var hint by remember { mutableStateOf(false) }
    LaunchedEffect(video.spot, areaW, areaH, cardW, cardH) {
        // A centre left out on a narrower window: the card goes to the nearest place there is.
        if (video.spot !in spots) video.spot = nearest(target(video.spot)) else if (!dragging) offset.animateTo(target(video.spot))
    }
    // The one-time hint, never with TalkBack (its actions move the card). The lean is a Compose animation, instant with
    // Android's Remove animations, so then only the words show.
    LaunchedEffect(Unit) {
        if (talkBack || !video.takeMoveHint()) return@LaunchedEffect
        hint = true
        launch {
            val next = VideoDock.neighbour(video.spot, spots) ?: return@launch
            val home = target(video.spot)
            val way = target(next) - home
            val lean = home + way * (with(density) { HINT_LEAN.toPx() } / way.getDistance()).coerceAtMost(HALF)
            repeat(2) {
                if (dragging) return@launch
                offset.animateTo(lean, tween(Motion.MEDIUM, easing = Motion.Standard))
                offset.animateTo(home, tween(Motion.MEDIUM, easing = Motion.Standard))
            }
        }
        delay(HINT_MS)
        hint = false
    }
    val gestures = Modifier.videoGestures(
        onTap = {
            hint = false
            controls.tap()
        },
        onDragStart = {
            // The hold became a drag: said by touch, as a long press is everywhere on Android.
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            hint = false
            aim = video.spot
            dragging = true
            controls.hide()
        },
        onDrag = { amount ->
            scope.launch { offset.snapTo(offset.value + amount) }
            val now = nearest(offset.value + amount)
            if (now != aim) {
                aim = now
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }
        },
        onDragEnd = {
            dragging = false
            video.spot = aim
            scope.launch { offset.animateTo(target(aim)) }
        },
    )
    // Under the card, so nothing is drawn over the player.
    val rows = spots.map { it.top }.distinct().map { top -> target(spots.first { it.top == top }).y }
    DockZones(dragging, rows, target(aim), width, height)
    val moves = moveActions(video, spots, rtl)
    val position = Modifier.absoluteOffset { IntOffset(offset.value.x.roundToInt(), offset.value.y.roundToInt()) }
    VideoFrame(video, snackbar, controls, gestures, moves, position.width(width).height(height), floating = true)
    // Beside the video, never over it: under a card at the top, over one at the bottom.
    val gap = with(density) { BAR_GAP.toPx() }
    if (video.controlsBeside) {
        val barH = with(density) { BAR_HEIGHT.toPx() }
        val barY = if (video.spot.top) offset.value.y + cardH + gap else offset.value.y - barH - gap
        AnimatedVisibility(
            controls.visible && !dragging,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.absoluteOffset { IntOffset(offset.value.x.roundToInt(), barY.roundToInt()) }.width(width),
        ) {
            ControlsBar(video, controls)
        }
    }
    MoveHintPill(hint && !controls.visible && !dragging, offset.value, video.spot.top, cardW, cardH, gap, width)
}

/**
 * While dragging (owner, 2026-11-14): a faint band across the top and one across the bottom, where the card can rest,
 * and one primary outline at the exact place it will settle in. They go the moment the drag ends.
 */
@Composable
private fun DockZones(visible: Boolean, rows: List<Float>, aim: Offset, width: Dp, height: Dp) {
    val colors = MaterialTheme.colorScheme
    AnimatedVisibility(visible, enter = fadeIn(tween(Motion.SHORT)), exit = ExitTransition.None) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // The band reaches [ZONE_PAD] past the places in it on every side.
            val inset = VIDEO_MARGIN - ZONE_PAD
            rows.forEach { y ->
                Box(
                    Modifier
                        .absoluteOffset { IntOffset(inset.roundToPx(), (y - ZONE_PAD.toPx()).roundToInt()) }
                        .size(maxWidth - inset * 2, height + ZONE_PAD * 2)
                        .background(colors.primary.copy(alpha = ZONE_FILL), RoundedCornerShape(ZONE_CORNER)),
                )
            }
            Box(
                Modifier
                    .absoluteOffset { IntOffset(aim.x.roundToInt(), aim.y.roundToInt()) }
                    .size(width, height)
                    .border(AIM_STROKE, colors.primary, RoundedCornerShape(12.dp)),
            )
        }
    }
}

/** "Hold and drag to move", beside the card on the steps' side as the controls bar is, never over the player. */
@Composable
@Suppress("LongParameterList") // Where the card is, and how big.
private fun MoveHintPill(visible: Boolean, card: Offset, top: Boolean, cardW: Float, cardH: Float, gap: Float, maxWidth: Dp) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    AnimatedVisibility(
        visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier
            .absoluteOffset {
                val y = if (top) card.y + cardH + gap else card.y - size.height - gap
                IntOffset((card.x + (cardW - size.width) / 2).roundToInt(), y.roundToInt())
            }
            .onSizeChanged { size = it },
    ) {
        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface) {
            Text(
                stringResource(R.string.cooking_video_move_hint),
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = maxWidth).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

/** The video at the top of the side pane, on windows wide enough for two panes: nothing to move. */
@Composable
internal fun DockedVideo(video: CookingVideo, snackbar: SnackbarHostState) {
    if (!video.shown) return
    val controls = rememberControls()
    Column(verticalArrangement = Arrangement.spacedBy(BAR_GAP)) {
        VideoFrame(
            video,
            snackbar,
            controls,
            Modifier.videoGestures(onTap = controls::tap),
            emptyList(),
            Modifier.fillMaxWidth().aspectRatio(VIDEO_RATIO),
            floating = false,
        )
        if (video.controlsBeside) {
            AnimatedVisibility(controls.visible, enter = fadeIn(), exit = fadeOut()) { ControlsBar(video, controls) }
        }
    }
}

/**
 * Press and hold, then drag; a quick tap is a tap; a quick swipe does nothing. A hold that's let go without moving
 * settles where it was, never a tap, so the two can't be mixed up. Over the player, the only thing that takes its
 * touches: YouTube's and Vimeo's players then never act on a touch meant for the card.
 */
private fun Modifier.videoGestures(
    onTap: () -> Unit,
    onDragStart: (() -> Unit)? = null,
    onDrag: (Offset) -> Unit = {},
    onDragEnd: () -> Unit = {},
): Modifier = pointerInput(onDragStart != null) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        var moved = false
        val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                change.consume()
                if (!change.pressed) return@withTimeoutOrNull true
            }
        }
        when {
            released == true -> if (!moved) onTap()
            moved || onDragStart == null -> {
                // A swipe that started before the hold, or a card that doesn't move: wait for the finger to lift.
                do {
                    val event = awaitPointerEvent()
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
            else -> {
                onDragStart()
                drag(down.id) { change ->
                    onDrag(change.positionChange())
                    change.consume()
                }
                onDragEnd()
            }
        }
    }
}

@Composable
private fun moveActions(video: CookingVideo, spots: List<DockSpot>, rtl: Boolean): List<CustomAccessibilityAction> = spots
    .filter { it != video.spot }
    .map { spot ->
        val left = (spot.column == DockColumn.START) != rtl
        val label = stringResource(
            when {
                spot.column == DockColumn.CENTER -> if (spot.top) R.string.cooking_video_move_top_center else R.string.cooking_video_move_bottom_center
                spot.top && left -> R.string.cooking_video_move_top_left
                spot.top -> R.string.cooking_video_move_top_right
                left -> R.string.cooking_video_move_bottom_left
                else -> R.string.cooking_video_move_bottom_right
            },
        )
        CustomAccessibilityAction(label) {
            video.spot = spot
            true
        }
    }

/**
 * The video and the layer over it that takes its touches; a video file's controls drawn over it, on a light scrim.
 * Errors close it and say why, as on the recipe page.
 */
@Composable
@Suppress("LongParameterList", "LongMethod") // The frame, its player, its gestures and what the player says back.
private fun VideoFrame(
    video: CookingVideo,
    snackbar: SnackbarHostState,
    controls: VideoControlsState,
    gestures: Modifier,
    moves: List<CustomAccessibilityAction>,
    modifier: Modifier,
    floating: Boolean,
) {
    val session = video.session
    val resources = LocalResources.current
    val openHelp = LocalHelp.current
    val scope = rememberCoroutineScope()
    val label = stringResource(R.string.cooking_video_label)
    val showControls = stringResource(R.string.cooking_video_controls)
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .then(if (floating) Modifier.shadow(6.dp, shape) else Modifier)
            .clip(shape)
            .background(Color.Black),
    ) {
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
                control = video.control,
                nativeControls = false,
            )
        }
        // Transparent: it takes the touches, never draws over the player.
        Box(
            Modifier
                .fillMaxSize()
                .then(gestures)
                .semantics {
                    contentDescription = label
                    customActions = moves
                    onClick(showControls) {
                        controls.tap()
                        true
                    }
                },
        )
        if (!video.controlsBeside) {
            AnimatedVisibility(controls.visible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.matchParentSize()) {
                OverlayControls(video, controls)
            }
        }
    }
}

private val VIDEO_MARGIN = 12.dp

/** How far the card leans toward the next place while the hint shows, and for how long the hint stays. */
private val HINT_LEAN = 24.dp
private const val HINT_MS = 4_000L
private const val HALF = 0.5f
private const val ZONE_FILL = 0.08f
private val ZONE_PAD = 8.dp
private val ZONE_CORNER = 20.dp
private val AIM_STROKE = 2.5.dp
internal val BAR_HEIGHT = 48.dp
internal val BAR_GAP = 8.dp
