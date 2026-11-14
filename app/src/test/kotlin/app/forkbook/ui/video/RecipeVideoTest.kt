package app.forkbook.ui.video

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.video.VideoPreview
import app.forkbook.core.importer.VideoLinks
import app.forkbook.ui.editor.EditorForm
import app.forkbook.ui.editor.FormError
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Locale

/** Phase 8.15: the video card's states, its fallbacks, the full-screen frame, and the editor's field. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class RecipeVideoTest {

    @get:Rule val compose = createComposeRule()

    private val youtube = VideoLinks.parse("https://youtu.be/aBcDeFgHiJk")!!
    private val vimeo = VideoLinks.parse("https://vimeo.com/76979871")!!
    private val reel = VideoLinks.parse("https://www.instagram.com/reel/Cabc123/")!!
    private val opened = mutableListOf<String>()
    private val uris = object : UriHandler {
        override fun openUri(uri: String) {
            opened += uri
        }
    }

    private val snackbar = SnackbarHostState()

    private fun show(ui: VideoUi, cover: String? = "covers/cake.jpg", online: () -> Boolean = { true }) = compose.setContent {
        ForkbookTheme {
            CompositionLocalProvider(LocalUriHandler provides uris) {
                Column {
                    RecipeHero(cover, ui, wide = false, isOnline = online, snackbar = snackbar)
                    SnackbarHost(snackbar)
                }
            }
        }
    }

    @Test fun playbackStates() {
        val ready = VideoUi(youtube, previews = true, preview = VideoPreview(null, "Curry", embeddable = true))
        assertThat(VideoPlayback.initial(ready)).isEqualTo(PlayState.READY)
        assertThat(VideoPlayback.play(ready, online = true)).isEqualTo(PlayState.PLAYING)
        assertThat(VideoPlayback.play(VideoUi(vimeo, previews = false), online = true)).isEqualTo(PlayState.PLAYING)
        assertThat(VideoPlayback.play(ready, online = false)).isEqualTo(PlayState.OFFLINE)
        // The uploader turned embedding off: known from the preview, or from YouTube's player.
        val off = ready.copy(preview = ready.preview!!.copy(embeddable = false))
        assertThat(VideoPlayback.initial(off)).isEqualTo(PlayState.BLOCKED)
        assertThat(VideoPlayback.play(off, online = true)).isEqualTo(PlayState.BLOCKED)
        assertThat(VideoPlayback.error(150)).isEqualTo(PlayState.BLOCKED)
        assertThat(VideoPlayback.error(101)).isEqualTo(PlayState.BLOCKED)
        assertThat(VideoPlayback.error(100)).isEqualTo(PlayState.FAILED)
        assertThat(VideoPlayback.error(VideoPlayback.GENERIC)).isEqualTo(PlayState.FAILED)
        assertThat(VideoPlayback.opensOutside(VideoUi(reel, previews = true), PlayState.READY)).isTrue()
        assertThat(VideoPlayback.opensOutside(ready, PlayState.FAILED)).isTrue()
        assertThat(VideoPlayback.opensOutside(ready, PlayState.PLAYING)).isFalse()
    }

    @Test fun theButtonOnThePhotoSaysWhereTheVideoIs() {
        show(VideoUi(youtube, previews = true))
        compose.onNodeWithText("Video · YouTube").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play recipe video").assertIsDisplayed().assertHasClickAction()
    }

    @Test fun offlineItSaysSoAndThePhotoStays() {
        show(VideoUi(youtube, previews = true), online = { false })
        compose.onNodeWithContentDescription("Play recipe video").performClick()
        compose.onNodeWithText("Video needs an internet connection").assertIsDisplayed()
        compose.onNodeWithText("Video · YouTube").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close").assertDoesNotExist()
        assertThat(opened).isEmpty()
    }

    @Test fun anUnsupportedSourceOpensInItsApp() {
        show(VideoUi(reel, previews = true))
        compose.onNodeWithText("Open in Instagram").performClick()
        assertThat(opened).containsExactly("https://www.instagram.com/reel/Cabc123/")
    }

    @Test fun embeddingTurnedOffOpensOnYoutube() {
        show(VideoUi(youtube, previews = true, preview = VideoPreview(null, null, embeddable = false)))
        compose.onNodeWithText("Video · YouTube").assertDoesNotExist()
        compose.onNodeWithText("Open in YouTube").performClick()
        assertThat(opened).containsExactly("https://www.youtube.com/watch?v=aBcDeFgHiJk")
    }

    @Test fun aSiteOpensInTheBrowser() {
        show(VideoUi(VideoLinks.parse("https://example.com/videos/pie")!!, previews = true), cover = null)
        compose.onNodeWithText("Open in browser").performClick()
        assertThat(opened).containsExactly("https://example.com/videos/pie")
    }

    @Test fun noPhotoAndNoPictureStillHasTheButton() {
        show(VideoUi(youtube, previews = false), cover = null)
        compose.onNodeWithContentDescription("Play recipe video").assertIsDisplayed()
    }

    @Test fun fullScreenFramesNeverCoverTheButton() {
        // A phone on its side, wider than 16:9: room on both sides.
        val (w, h) = VideoActivity.frame(915.dp, 412.dp)
        assertThat(h.value).isWithin(0.5f).of(412f)
        assertThat(w.value).isWithin(0.5f).of(412f * 16 / 9)
        assertThat((915.dp - w).value / 2).isAtLeast(56f)
        // Upright: room above and below.
        val (pw, ph) = VideoActivity.frame(411.dp, 891.dp)
        assertThat(pw.value).isWithin(0.5f).of(411f)
        assertThat(ph.value).isWithin(0.5f).of(411f * 9 / 16)
        // A screen just about 16:9 shrinks the frame to leave the room.
        val (sw, _) = VideoActivity.frame(1280.dp, 720.dp)
        assertThat(sw.value).isAtMost(1280f - 112f)
        // Always above YouTube's 200 × 200 px minimum on a phone.
        assertThat(ph.value * 2.6f).isAtLeast(200f)
    }

    @Test fun theEditorChecksTheLink() {
        val blank = EditorForm(title = "Curry")
        assertThat(blank.errors(Locale.US)).doesNotContain(FormError.VIDEO_INVALID)
        assertThat(blank.copy(video = "my video").errors(Locale.US)).contains(FormError.VIDEO_INVALID)
        val form = blank.copy(video = "https://youtu.be/aBcDeFgHiJk")
        assertThat(form.errors(Locale.US)).doesNotContain(FormError.VIDEO_INVALID)
        val saved = form.toRecipe(app.forkbook.core.model.Recipe(id = "r", title = ""), Locale.US) { "x" }
        assertThat(saved.videoUrl).isEqualTo("https://www.youtube.com/watch?v=aBcDeFgHiJk")
        assertThat(blank.toRecipe(saved, Locale.US) { "x" }.videoUrl).isNull()
    }

    @Test fun theFieldSaysWhereALinkPlaysAndRemovesIt() {
        var text by mutableStateOf("")
        compose.setContent { ForkbookTheme { app.forkbook.ui.editor.VideoField(text, null, showErrors = false, onChange = { text = it }) } }
        compose.onNodeWithText("YouTube and Vimeo play in Forkbook. Other links open in their app.").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("https://vimeo.com/76979871")
        compose.onNodeWithText("Plays in Forkbook, from Vimeo").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("https://www.tiktok.com/@cook/video/1")
        compose.onNodeWithText("Opens in TikTok").assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove video link").performClick()
        assertThat(text).isEmpty()
        // No source page: no Find video.
        compose.onNodeWithText("Find video").assertDoesNotExist()
    }

    @Test fun findVideoShowsOnlyWithASourcePage() {
        var asked = 0
        compose.setContent { ForkbookTheme { app.forkbook.ui.editor.VideoField("", null, showErrors = false, onChange = {}, onFind = { asked++ }) } }
        compose.onNodeWithText("Find video").performClick()
        assertThat(asked).isEqualTo(1)
    }

    @Test fun thePlayersPagesAreTheOfficialOnes() {
        val yt = EmbedPages.page(youtube, VideoSpot(30, playing = true))
        assertThat(yt).contains("src=\"https://www.youtube-nocookie.com/embed/aBcDeFgHiJk?enablejsapi=1")
        assertThat(yt).contains("&start=30")
        assertThat(yt).contains("&fs=0")
        assertThat(yt).contains("&autoplay=1")
        assertThat(yt).contains("&origin=https://app.forkbook")
        // The player fills the view whatever height the page thinks it has (a 100 % body was 0 px tall on the emulator).
        assertThat(yt).contains("position:fixed")
        assertThat(yt).contains("<script src=\"https://www.youtube.com/iframe_api\"></script>")
        val vm = EmbedPages.page(vimeo, VideoSpot(0, playing = false))
        assertThat(vm).contains("https://player.vimeo.com/video/76979871?dnt=1")
        assertThat(vm).contains("autoplay=0")
        assertThat(vm).contains("https://player.vimeo.com/api/player.js")
    }

    @Test fun thePlayersShowAsLittleAsTheyAllow() {
        val yt = EmbedPages.page(youtube, VideoSpot(0, playing = true), controls = false)
        assertThat(yt).contains("&rel=0")
        assertThat(yt).contains("&iv_load_policy=3")
        assertThat(yt).contains("&controls=0")
        // The player's own Copy link reaches the clipboard only when the page delegates it to the frame.
        assertThat(yt).contains("clipboard-write")
        val vm = EmbedPages.page(vimeo, VideoSpot(0, playing = true))
        assertThat(vm).contains("title=0&byline=0&portrait=0")
        assertThat(vm).contains("clipboard-write")
    }

    @Test fun fullScreenCopiesAndSharesTheLink() {
        val url = "https://www.youtube.com/watch?v=aBcDeFgHiJk"
        compose.setContent { ForkbookTheme { LinkButtons(url, column = false, room = 200.dp, modifier = Modifier) } }
        compose.onNodeWithContentDescription("Copy link").performClick()
        val clipboard = ApplicationProvider.getApplicationContext<Context>().getSystemService(ClipboardManager::class.java)
        assertThat(clipboard.primaryClip?.getItemAt(0)?.text.toString()).isEqualTo(url)
        compose.onNodeWithText("Link copied").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(2_500)
        compose.onNodeWithText("Link copied").assertDoesNotExist()
        compose.onNodeWithContentDescription("Share").performClick()
        val chooser = shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity
        assertThat(chooser.action).isEqualTo(Intent.ACTION_CHOOSER)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertThat(send.getStringExtra(Intent.EXTRA_TEXT)).isEqualTo(url)
    }

}
