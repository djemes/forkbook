package app.forkbook.ui.video

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import app.forkbook.core.importer.VideoLink
import kotlinx.coroutines.delay

/**
 * Where a video was, and whether it was playing, so rotation, full screen and coming back go on from there.
 * [seconds] is whole seconds from the start.
 */
data class VideoSpot(val seconds: Int = 0, val playing: Boolean = true)

/**
 * The player for [link] (Phase 8.15): YouTube's and Vimeo's own embedded players, or Media3 for a video file. It
 * starts at [start], tells [onSpot] where it is about once a second, and [onError] what went wrong (YouTube's error
 * code, or [VideoPlayback.GENERIC]). It pauses when the app goes to the background and stops when it leaves the screen.
 */
@Composable
fun VideoPlayer(link: VideoLink, start: VideoSpot, onSpot: (VideoSpot) -> Unit, onError: (Int) -> Unit, modifier: Modifier = Modifier) {
    when (link) {
        is VideoLink.YouTube, is VideoLink.Vimeo -> EmbeddedPlayer(link, start, onSpot, onError, modifier)
        is VideoLink.File -> FilePlayer(link.url, start, onSpot, onError, modifier)
        // Never shown: such a link opens in its app or the browser.
        is VideoLink.Page -> Unit
    }
}

/**
 * YouTube's IFrame player in its privacy-enhanced mode (youtube-nocookie.com) and Vimeo's player with Do Not Track,
 * in a WebView, as each documents it: nothing is drawn over the player, and its own controls stay. The page's base
 * address names the app, which is how YouTube's embedded player knows who's asking (its Required Minimum Functionality
 * for WebViews). The player's own full-screen button is off; the card has one, which keeps going after a rotation.
 * Links inside the player (the YouTube logo, "Watch on Vimeo") open outside, through [LocalUriHandler].
 */
@SuppressLint("SetJavaScriptEnabled") // The embedded players are JavaScript; the page is the app's own, below.
@Composable
private fun EmbeddedPlayer(link: VideoLink, start: VideoSpot, onSpot: (VideoSpot) -> Unit, onError: (Int) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val spot by rememberUpdatedState(onSpot)
    val error by rememberUpdatedState(onError)
    val opener by rememberUpdatedState(uri)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val web = remember(link) {
        WebView(context).apply {
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.setSupportMultipleWindows(false)
            // Only numbers come back: where the video is, whether it plays, and an error code.
            addJavascriptInterface(PlayerBridge({ s, p -> spot(VideoSpot(s, p)) }, { error(it) }), BRIDGE)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    opener.openUri(request.url.toString())
                    return true
                }
            }
            webChromeClient = WebChromeClient()
            loadDataWithBaseURL(BASE_URL, EmbedPages.page(link, start), "text/html", "utf-8", null)
        }
    }
    DisposableEffect(web, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) web.evaluateJavascript("pauseVideo()", null)
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            web.stopLoading()
            web.destroy()
        }
    }
    AndroidView(factory = { web }, modifier = modifier)
}

/** Called by the page's script, on WebView's own thread: everything goes back to the main thread. */
private class PlayerBridge(private val onSpot: (Int, Boolean) -> Unit, private val onError: (Int) -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun spot(seconds: Double, playing: Boolean) {
        val s = seconds.takeIf { it.isFinite() && it >= 0 }?.toInt() ?: return
        main.post { onSpot(s, playing) }
    }

    @JavascriptInterface
    fun error(code: Int) {
        main.post { onError(code) }
    }
}

/** A video file, streamed by Media3 with its own controls. It takes the audio focus as any video player does. */
@Composable
private fun FilePlayer(url: String, start: VideoSpot, onSpot: (VideoSpot) -> Unit, onError: (Int) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val spot by rememberUpdatedState(onSpot)
    val error by rememberUpdatedState(onError)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            setMediaItem(MediaItem.fromUri(url))
            seekTo(start.seconds * MILLIS)
            playWhenReady = start.playing
            prepare()
        }
    }
    DisposableEffect(player, lifecycle) {
        val listener = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) = error(VideoPlayback.GENERIC)
        }
        player.addListener(listener)
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) player.pause() }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player) {
        while (true) {
            spot(VideoSpot((player.currentPosition / MILLIS).toInt(), player.playWhenReady))
            delay(MILLIS)
        }
    }
    AndroidView(factory = { PlayerView(it).apply { this.player = player } }, modifier = modifier)
}

/** The base address of the player's page: the app's own id, so YouTube knows which app embeds it. */
internal const val BASE_URL = "https://app.forkbook/"
private const val BRIDGE = "Forkbook"
private const val MILLIS = 1000L

/** The players' pages. Ids come from [VideoLink], which takes only letters, digits, `-` and `_`, so nothing else gets in. */
internal object EmbedPages {

    fun page(link: VideoLink, start: VideoSpot): String = when (link) {
        is VideoLink.YouTube -> youtube(link.id, start)
        is VideoLink.Vimeo -> vimeo(link, start)
        else -> ""
    }

    private const val HEAD = """<!doctype html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden}
#p,iframe{position:absolute;top:0;left:0;width:100%;height:100%;border:0}</style></head><body>"""

    /**
     * YouTube's IFrame Player API, with `host` set to youtube-nocookie.com (privacy-enhanced mode). `fs=0`: the card's
     * Full screen button is used instead, `rel=0`: related videos are from the same channel, `playsinline=1`: it plays
     * in the card.
     */
    fun youtube(id: String, start: VideoSpot): String = HEAD + """<div id="p"></div><script>
var player;
function report(){if(player&&player.getCurrentTime){var s=player.getPlayerState();$BRIDGE.spot(player.getCurrentTime(),s===1||s===3);}}
function onYouTubeIframeAPIReady(){
player=new YT.Player('p',{host:'https://www.youtube-nocookie.com',videoId:'$id',width:'100%',height:'100%',
playerVars:{playsinline:1,rel:0,fs:0,autoplay:${if (start.playing) 1 else 0},start:${start.seconds},origin:'${BASE_URL.trimEnd('/')}'},
events:{onReady:function(e){${if (start.playing) "e.target.playVideo();" else ""}},onError:function(e){$BRIDGE.error(e.data);},onStateChange:report}});
setInterval(report,1000);}
function pauseVideo(){if(player&&player.pauseVideo){player.pauseVideo();}}
</script><script src="https://www.youtube.com/iframe_api"></script></body></html>"""

    /** Vimeo's player with Do Not Track (`dnt=1`), driven by Vimeo's Player SDK. */
    fun vimeo(link: VideoLink.Vimeo, start: VideoSpot): String {
        val src = link.embedUrl(start.seconds).replace("autoplay=1", "autoplay=${if (start.playing) 1 else 0}")
        return HEAD + """<iframe id="v" src="$src" allow="autoplay; encrypted-media"></iframe>
<script src="https://player.vimeo.com/api/player.js"></script><script>
var player=new Vimeo.Player(document.getElementById('v'));var playing=${start.playing};
player.on('play',function(){playing=true;});player.on('pause',function(){playing=false;});player.on('ended',function(){playing=false;});
player.on('timeupdate',function(d){$BRIDGE.spot(d.seconds,playing);});
player.on('error',function(){$BRIDGE.error(-1);});
function pauseVideo(){player.pause();}
</script></body></html>"""
    }
}
