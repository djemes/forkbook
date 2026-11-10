package app.forkbook.ui.imports

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.settings.ImportSettings
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.PictureFetch
import app.forkbook.core.model.PictureState
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.settings.ImportSettingsScreen
import app.forkbook.ui.settings.SettingsActions
import app.forkbook.ui.settings.SettingsScreen
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Phase 8.10: the Imports entry that downloads a file's pictures, and Settings › Imports. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class PicturesCardTest {

    @get:Rule val compose = createComposeRule()

    private fun pictures(status: ImportStatus, vararg states: PictureState, problem: ImportProblem? = null) = ImportJob(
        id = "p",
        createdAt = 0L,
        kind = ImportKind.PICTURES,
        input = "",
        status = status,
        problem = problem,
        pictures = states.mapIndexed { i, s -> PictureFetch("https://example.com/$i.jpg", "Recipe $i", recipeId = "r$i", state = s) },
    )

    @Test fun itsStagesFollowTheDownloads() {
        val running = pictures(ImportStatus.FETCHING, PictureState.DONE, PictureState.FAILED, PictureState.WAITING)
        assertThat(ImportStage.of(running)).isEqualTo(ImportStage.Pictures(done = 2, total = 3))
        assertThat(ImportStage.of(running.copy(status = ImportStatus.QUEUED))).isEqualTo(ImportStage.Pictures(2, 3))
        assertThat(ImportStage.of(running.copy(status = ImportStatus.WAITING_NETWORK))).isEqualTo(ImportStage.WaitingForConnection)
        val failed = pictures(ImportStatus.NEEDS_INPUT, PictureState.FAILED, problem = ImportProblem.PICTURES_FAILED)
        assertThat(ImportStage.of(failed)).isEqualTo(ImportStage.NeedsText(ImportProblem.PICTURES_FAILED))
        assertThat(failed.help(ImportProblem.PICTURES_FAILED)).isEqualTo(HelpEntry.IMPORT_PICTURES)
    }

    @Test fun whileDownloadingItCountsUp() {
        compose.setContent {
            ForkbookTheme { ImportsScreen(listOf(pictures(ImportStatus.FETCHING, PictureState.DONE, PictureState.WAITING, PictureState.WAITING)), {}, ImportActions()) }
        }
        compose.onNodeWithText("Downloading pictures").assertIsDisplayed()
        compose.onNodeWithText("1 of 3").assertIsDisplayed()
    }

    @Test fun whatFailedCanBeRetriedOrGivenAPhoto() {
        var retried: String? = null
        compose.setContent {
            ForkbookTheme {
                ImportsScreen(
                    listOf(pictures(ImportStatus.NEEDS_INPUT, PictureState.DONE, PictureState.FAILED, PictureState.FAILED, problem = ImportProblem.PICTURES_FAILED)),
                    {},
                    ImportActions(onRetry = { retried = it }),
                )
            }
        }
        compose.onNodeWithText("2 pictures couldn’t be downloaded").assertIsDisplayed()
        // Only the ones that failed, each with its own Add photo.
        compose.onNodeWithText("Recipe 1").assertIsDisplayed()
        compose.onNodeWithText("Recipe 2").assertIsDisplayed()
        compose.onNodeWithText("Recipe 0").assertDoesNotExist()
        compose.onNodeWithContentDescription("Add photo for Recipe 2").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Retry now").performClick()
        assertThat(retried).isEqualTo("p")
    }

    @Test fun settingsLeadsToImportsAndItsSwitch() {
        var opened by mutableStateOf(false)
        var settings by mutableStateOf(ImportSettings())
        compose.setContent {
            ForkbookTheme {
                if (!opened) {
                    SettingsScreen(onBack = {}, actions = SettingsActions(imports = { opened = true }))
                } else {
                    ImportSettingsScreen(settings, { change -> settings = change(settings) }, onBack = {})
                }
            }
        }
        compose.onNodeWithText("Pictures and videos from links").performScrollTo().performClick()
        compose.onNodeWithText("Download recipe pictures").performClick()
        assertThat(settings.downloadPictures).isFalse()
        // Phase 8.15: Show video previews, below.
        compose.onNodeWithText("Show video previews").performScrollTo().performClick()
        assertThat(settings.videoPreviews).isFalse()
    }
}
