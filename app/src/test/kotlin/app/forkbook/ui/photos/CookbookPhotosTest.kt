package app.forkbook.ui.photos

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.NoAi
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.imports.CookbookFiles
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.model.ImportKind
import app.forkbook.testing.TestImages
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Cookbook page photos' happy path (IMP-8): two photos, the cookbook's name, Read pages. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class CookbookPhotosTest {

    @get:Rule val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: ForkbookDatabase
    private val books by lazy { CookbookFiles(context) }

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        TestImages.install()
        db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun shot(name: String, dir: File = context.cacheDir): Uri {
        val file = File(dir.apply { mkdirs() }, name)
        file.outputStream().use { Bitmap.createBitmap(30, 40, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    @Test fun twoPhotosAndANameGoToImports() {
        val intake = ImportIntake(db, {}, { true }, NoAi, books) { 1_000L }
        val viewModel = CookbookPhotosViewModel(context, intake)
        var queued = false
        compose.setContent {
            ForkbookTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.effect.collect { queued = true } }
                CookbookPhotosScreen(state, viewModel::onEvent, onBack = {})
            }
        }
        // No camera permission in a test: the screen says why, and the gallery still works.
        compose.onNodeWithText("Allow camera").assertExists()
        compose.onNodeWithText("Next").assertIsNotEnabled()
        val camera = shot("camera.jpg", File(context.cacheDir, CAPTURE_DIR))
        viewModel.onEvent(CookbookPhotosEvent.AddPhotos(listOf(shot("gallery.jpg"), camera)))
        compose.onNodeWithText("2 of 10 photos").assertExists()
        compose.onNodeWithText("Next").assertIsEnabled().performClick()

        compose.onNodeWithContentDescription("Page photo 2").assertExists()
        compose.onNodeWithText("Cookbook").performTextInput("The Weeknight Kitchen")
        compose.onNodeWithText("Read pages").performClick()
        compose.waitUntil(TIMEOUT) { queued }

        val job = runBlocking { db.importDao().unfinished().single() }
        assertThat(job.kind).isEqualTo(ImportKind.IMAGE)
        assertThat(job.bookTitle).isEqualTo("The Weeknight Kitchen")
        assertThat(runBlocking { books.photos(job.id) }).hasSize(2)
        // The camera's own shot goes once it's stored; a gallery photo is the user's and stays.
        assertThat(File(camera.path!!).exists()).isFalse()
        assertThat(File(context.cacheDir, "gallery.jpg").exists()).isTrue()
    }

    @Test fun aPhotoThatIsntAPictureIsSaidAndNothingIsQueued() {
        val intake = ImportIntake(db, {}, { true }, NoAi, books) { 1_000L }
        val viewModel = CookbookPhotosViewModel(context, intake)
        compose.setContent {
            ForkbookTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                CookbookPhotosScreen(state, viewModel::onEvent, onBack = {})
            }
        }
        val notAPicture = File(context.cacheDir, "notes.jpg").apply { writeText("not a picture") }
        viewModel.onEvent(CookbookPhotosEvent.AddPhotos(listOf(Uri.fromFile(notAPicture))))
        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Read pages").performClick()
        compose.waitUntil(TIMEOUT) { viewModel.state.value.photoUnreadable }
        compose.onNodeWithText("One of the photos couldn't be read", substring = true).assertExists()
        assertThat(runBlocking { db.importDao().observeActive().first() }).isEmpty()
    }

    private companion object {
        const val TIMEOUT = 5_000L
    }
}
