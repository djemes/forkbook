package app.forkbook.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.data.settings.ImportSettings
import app.forkbook.core.data.video.VideoPreview
import app.forkbook.core.importer.VideoLinks
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.VideoFind
import app.forkbook.core.model.VideoFindState
import app.forkbook.testing.TestImages
import app.forkbook.ui.detail.DetailActions
import app.forkbook.ui.detail.DetailUiState
import app.forkbook.ui.detail.RecipeDetailScreen
import app.forkbook.ui.editor.EditorActions
import app.forkbook.ui.editor.EditorForm
import app.forkbook.ui.editor.EditorUiState
import app.forkbook.ui.editor.RecipeEditorScreen
import app.forkbook.ui.settings.FindVideosState
import app.forkbook.ui.settings.ImportSettingsScreen
import app.forkbook.ui.theme.ForkbookTheme
import app.forkbook.ui.video.VideoUi
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale

/**
 * Phase 8.15: the recipe page's video card (with a preview, without, a video that opens elsewhere, one whose uploader
 * turned embedding off, offline), the editor's Video link, and Settings › Imports' videos. Pictures show as
 * paper-colored squares ([TestImages]); playback itself is checked on the emulator.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class VideoScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

    @get:Rule val compose = createEmptyComposeRule()

    @Before fun images() = TestImages.install()

    private val name get() = "${size.name.lowercase()}_${if (night) "dark" else "light"}"

    private fun capture(file: String, fontScale: Float = 1f, before: () -> Unit = {}, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("${size.window}-${if (night) "night" else "notnight"}-${size.density}")
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(fontScale)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { ForkbookTheme(darkTheme = night) { content() } } }
            compose.waitForIdle()
            before()
            compose.waitForIdle()
            compose.onRoot().captureRoboImage("src/test/screenshots/screens/${file}.png")
        }
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(1f)
    }

    private val youtube = "https://www.youtube.com/watch?v=aBcDeFgHiJk"
    private val preview = VideoPreview(File("thumbnail.jpg"), "Chicken curry", embeddable = true)

    @Composable
    private fun detail(url: String, ui: VideoUi?, online: Boolean = true) = RecipeDetailScreen(
        DetailUiState(loaded = true, recipe = SampleRecipes.curry.copy(videoUrl = url), video = ui),
        DetailActions(onBack = {}, isOnline = { online }),
    )

    @Test fun videoCard() = capture("${name}_detail_video") {
        detail(youtube, VideoUi(VideoLinks.parse(youtube)!!, previews = true, preview = preview))
    }

    /** "Show video previews" off: a plain play button, nothing loaded. */
    @Test fun videoCardNoPreview() = capture("${name}_detail_video_no_preview") {
        detail(youtube, VideoUi(VideoLinks.parse(youtube)!!, previews = false))
    }

    @Test fun videoOutside() = capture("${name}_detail_video_outside") {
        val reel = "https://www.instagram.com/reel/Cabc123/"
        detail(reel, VideoUi(VideoLinks.parse(reel)!!, previews = true))
    }

    @Test fun videoBlocked() = capture("${name}_detail_video_blocked") {
        detail(youtube, VideoUi(VideoLinks.parse(youtube)!!, previews = true, preview = preview.copy(embeddable = false)))
    }

    @Test fun videoOffline() = capture(
        "${name}_detail_video_offline",
        before = { compose.onNodeWithContentDescription("Play recipe video from YouTube").performClick() },
    ) {
        detail(youtube, VideoUi(VideoLinks.parse(youtube)!!, previews = true, preview = preview), online = false)
    }

    @Test fun editorVideo() = capture("${name}_editor_video") {
        var n = 0
        val form = EditorForm.from(SampleRecipes.curry.copy(videoUrl = youtube), Locale.US) { "header${n++}" }
        RecipeEditorScreen(
            EditorUiState(loaded = true, isNew = false, form = form, video = VideoUi(VideoLinks.parse(youtube)!!, previews = true, preview = preview)),
            EditorActions(),
            remember { SnackbarHostState() },
        )
    }

    @Test fun editorVideoInvalid() = capture("${name}_editor_video_invalid") {
        var n = 0
        val form = EditorForm.from(SampleRecipes.curry, Locale.US) { "header${n++}" }.copy(video = "my video")
        RecipeEditorScreen(EditorUiState(loaded = true, isNew = false, form = form, showErrors = true), EditorActions(), remember { SnackbarHostState() })
    }

    @Test fun settingsVideos() = capture("${name}_settings_imports_videos") {
        val finds = List(23) { i ->
            val state = when {
                i < 4 -> VideoFindState.FOUND
                i < 6 -> VideoFindState.FAILED
                else -> VideoFindState.NONE
            }
            VideoFind("r$i", "Recipe $i", "https://example.com/$i", state)
        }
        val last = ImportJob(id = "v", createdAt = 0L, kind = ImportKind.VIDEOS, input = "", status = ImportStatus.SAVED, videos = finds)
        ImportSettingsScreen(ImportSettings(), {}, onBack = {}, videos = FindVideosState(latest = last))
    }

    @Test fun largeText() {
        if (size != ScreensScreenshotTest.ScreenSize.PHONE) return
        capture("${name}_detail_video_outside_font200", fontScale = 2f) {
            val reel = "https://www.instagram.com/reel/Cabc123/"
            detail(reel, VideoUi(VideoLinks.parse(reel)!!, previews = true))
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
