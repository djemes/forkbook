package app.forkbook.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.SourcePlatform
import app.forkbook.ui.editor.DraftRecipes
import app.forkbook.ui.editor.EditorActions
import app.forkbook.ui.editor.EditorForm
import app.forkbook.ui.editor.EditorUiState
import app.forkbook.ui.editor.RecipeEditorScreen
import app.forkbook.ui.editor.ReviewState
import app.forkbook.ui.photos.CookbookPhotosScreen
import app.forkbook.ui.photos.CookbookPhotosUiState
import app.forkbook.ui.photos.PhotoStep
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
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
 * Cookbook page photos (Phase 5.4): the camera screen, the step after it, and the review with its photos. Coil's
 * pictures don't draw under Robolectric, so the photos show as their frames; the emulator check covers the pictures.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PhotosScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

    @get:Rule val compose = createEmptyComposeRule()

    private val name get() = "${size.name.lowercase()}_${if (night) "dark" else "light"}"

    private fun capture(file: String, window: String = size.window, fontScale: Float = 1f, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("$window-${if (night) "night" else "notnight"}-${size.density}")
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(fontScale)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { ForkbookTheme(darkTheme = night) { content() } } }
            compose.waitForIdle()
            compose.onRoot().captureRoboImage("src/test/screenshots/screens/${file}.png")
        }
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(1f)
    }

    /** A page-like picture: paper with lines of print, so the shots show what a page photo looks like. */
    private fun page(n: Int): File {
        val file = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "page-$n.jpg")
        if (file.exists()) return file
        val bitmap = Bitmap.createBitmap(PAGE_W, PAGE_H, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.rgb(245, 240, 228))
            val ink = Paint().apply { color = Color.rgb(60, 50, 40) }
            drawRect(60f, 70f, 420f, 110f, ink)
            for (line in 0 until 18) {
                val y = 160f + line * 34f
                drawRect(60f, y, if (line % 4 == 3) 300f else 540f, y + 12f, ink)
            }
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return file
    }

    private val shots get() = List(3) { Uri.fromFile(page(it)) }

    private val details get() = CookbookPhotosUiState(
        step = PhotoStep.DETAILS,
        photos = shots,
        bookTitle = "The Weeknight Kitchen",
        recentBooks = listOf("The Weeknight Kitchen", "Grandma's notebook", "Cozinha de Domingo"),
    )

    @Test fun camera() = capture("${name}_photos_camera") { CookbookPhotosScreen(CookbookPhotosUiState(), {}, {}) }

    @Test fun cameraWithPhotos() = capture("${name}_photos_camera_shots") { CookbookPhotosScreen(CookbookPhotosUiState(photos = shots), {}, {}) }

    /** A phone on its side: the bar moves to the right, as in Forkcast. */
    @Test fun cameraLandscape() {
        if (size != ScreensScreenshotTest.ScreenSize.PHONE) return
        capture("${name}_photos_camera_land", window = "w891dp-h411dp-land") { CookbookPhotosScreen(CookbookPhotosUiState(photos = shots), {}, {}) }
    }

    @Test fun detailsStep() = capture("${name}_photos_details") { CookbookPhotosScreen(details, {}, {}) }

    @Test fun review() = capture("${name}_review_photos") {
        var n = 0
        val draft = RecipeDraft(
            title = "Roasted Tomato Soup",
            servings = 4.0,
            ingredients = listOf(DraftIngredient("1 kg ripe tomatoes"), DraftIngredient("1 onion"), DraftIngredient("2 tbsp olive oil")),
            steps = listOf(DraftStep("Roast the tomatoes and onion for 40 minutes."), DraftStep("Blend with the oil and season.")),
            cookbookTitle = "The Weeknight Kitchen",
            platform = SourcePlatform.PHOTO,
        )
        val recipe = DraftRecipes.toRecipe(draft) { it }
        val form = EditorForm.from(recipe, Locale.US) { "row${n++}" }
        RecipeEditorScreen(
            EditorUiState(loaded = true, isNew = true, form = form, review = ReviewState.of("j", draft, null, recipe, photos = listOf(page(0), page(1)))),
            EditorActions(),
            remember { SnackbarHostState() },
        )
    }

    @Test fun largeText() {
        if (size != ScreensScreenshotTest.ScreenSize.PHONE) return
        capture("${name}_photos_camera_font200", fontScale = 2f) { CookbookPhotosScreen(CookbookPhotosUiState(photos = shots), {}, {}) }
        capture("${name}_photos_details_font200", fontScale = 2f) { CookbookPhotosScreen(details.copy(photoUnreadable = true), {}, {}) }
    }

    companion object {
        private const val PAGE_W = 600
        private const val PAGE_H = 800

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
