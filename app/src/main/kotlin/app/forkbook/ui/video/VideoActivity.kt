package app.forkbook.ui.video

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.coerceAtLeast
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.forkbook.R
import app.forkbook.core.importer.VideoLinks
import app.forkbook.ui.common.ProvideLinkOpener
import app.forkbook.ui.theme.ForkbookTheme
import kotlinx.coroutines.delay

/**
 * A recipe's video full screen (Phase 8.15). An activity of its own, which turns with the phone without starting
 * again, so the video goes on playing through a rotation. It starts where the card's video was and hands back where
 * it got to. The player is sized to 16:9 inside the screen, and the exit button sits beside it, never over it, as
 * YouTube's rules for embedded players ask; so do Copy link and Share (owner, 2026-11-14). Back exits too.
 */
class VideoActivity : ComponentActivity() {

    private var spot = VideoSpot()
    private var ended = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = VideoLinks.parse(intent.getStringExtra(EXTRA_URL))?.takeIf { it.playsInApp }
        if (link == null) {
            finish()
            return
        }
        spot = VideoSpot(intent.getIntExtra(EXTRA_SECONDS, 0), intent.getBooleanExtra(EXTRA_PLAYING, true))
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            ForkbookTheme(darkTheme = true) {
                ProvideLinkOpener(darkTheme = true) {
                    var failed by rememberSaveable { mutableStateOf(false) }
                    // Inside the screen's cutouts, so the exit button never reaches the player.
                    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
                        val (w, h) = frame(maxWidth, maxHeight)
                        if (!failed) {
                            VideoPlayer(
                                link,
                                spot,
                                onSpot = { spot = it },
                                onError = { failed = true },
                                onEnded = {
                                    ended = true
                                    finish()
                                },
                                modifier = Modifier.size(w, h).align(Alignment.Center),
                            )
                        }
                        IconButton(
                            onClick = ::finish,
                            colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                            modifier = Modifier.align(Alignment.TopStart),
                        ) {
                            Icon(painterResource(R.drawable.ic_fullscreen_exit), contentDescription = stringResource(R.string.video_exit_fullscreen))
                        }
                        val sideways = maxWidth / maxHeight > VIDEO_RATIO
                        LinkButtons(link.url, sideways, room = if (sideways) (maxWidth - w) / 2 else maxWidth / 2, Modifier.align(Alignment.TopEnd))
                    }
                }
            }
        }
    }

    override fun finish() {
        setResult(RESULT_OK, Intent().putExtra(EXTRA_SECONDS, spot.seconds).putExtra(EXTRA_PLAYING, spot.playing).putExtra(EXTRA_ENDED, ended))
        super.finish()
    }

    companion object {
        private const val EXTRA_URL = "url"
        private const val EXTRA_SECONDS = "seconds"
        private const val EXTRA_PLAYING = "playing"
        private const val EXTRA_ENDED = "ended"

        /** Room left beside the player for the exit button. */
        private val BUTTON_ROOM = 56.dp

        fun intent(context: Context, url: String, spot: VideoSpot): Intent = Intent(context, VideoActivity::class.java)
            .putExtra(EXTRA_URL, url)
            .putExtra(EXTRA_SECONDS, spot.seconds)
            .putExtra(EXTRA_PLAYING, spot.playing)

        /** Whether the video played to its end in full screen: the page shows the photo again. */
        fun ended(data: Intent?): Boolean = data?.getBooleanExtra(EXTRA_ENDED, false) == true

        /** Where the video got to, from the activity's result. */
        fun spot(data: Intent?): VideoSpot? = data?.takeIf { it.hasExtra(EXTRA_SECONDS) }?.let {
            VideoSpot(it.getIntExtra(EXTRA_SECONDS, 0), it.getBooleanExtra(EXTRA_PLAYING, true))
        }

        /**
         * The largest 16:9 frame that leaves [BUTTON_ROOM] on both sides of a screen wider than 16:9, or above and
         * below one that's taller.
         */
        internal fun frame(width: Dp, height: Dp): Pair<Dp, Dp> = if (width / height > VIDEO_RATIO) {
            val w = min(width - BUTTON_ROOM * 2, height * VIDEO_RATIO)
            w to w / VIDEO_RATIO
        } else {
            val h = min(height - BUTTON_ROOM * 2, width / VIDEO_RATIO)
            h * VIDEO_RATIO to h
        }
    }
}

/** How long "Link copied" stays. */
private const val COPIED_MS = 2_000L

/**
 * Copy link and Share for the video's [url] (owner, 2026-11-14), beside the player: a row above an upright one, a
 * column in the side [room] of one on its side. "Link copied" shows beside them for a moment and TalkBack reads it;
 * never a snackbar or a toast, which would cover the player.
 */
@Composable
internal fun LinkButtons(url: String, column: Boolean, room: Dp, modifier: Modifier) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(COPIED_MS)
            copied = false
        }
    }
    val white = IconButtonDefaults.iconButtonColors(contentColor = Color.White)
    val copyLabel = stringResource(R.string.video_copy_link)
    val buttons: @Composable () -> Unit = {
        IconButton(
            onClick = {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(copyLabel, url))
                copied = true
            },
            colors = white,
        ) {
            Icon(painterResource(if (copied) R.drawable.ic_check else R.drawable.ic_content_copy), contentDescription = copyLabel)
        }
        IconButton(
            onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
                context.startActivity(Intent.createChooser(send, null))
            },
            colors = white,
        ) {
            Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.video_share))
        }
    }
    val note: @Composable () -> Unit = {
        Text(
            if (copied) stringResource(R.string.video_link_copied) else "",
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
            textAlign = if (column) TextAlign.Center else TextAlign.End,
            modifier = Modifier.widthIn(max = (room - 8.dp).coerceAtLeast(48.dp)).padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    if (column) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            buttons()
            note()
        }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            note()
            buttons()
        }
    }
}
