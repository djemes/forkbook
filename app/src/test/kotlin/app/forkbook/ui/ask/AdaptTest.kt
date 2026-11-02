package app.forkbook.ui.ask

import android.content.Context
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.ai.AiProfileDraft
import app.forkbook.core.data.ai.AiRepository
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.imports.CookbookFiles
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportNotifications
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.model.AdaptGoal
import app.forkbook.core.model.AdaptPreset
import app.forkbook.core.model.AiRecipient
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Origin
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import app.forkbook.core.model.TierLabel
import app.forkbook.NoAi
import app.forkbook.testAiRepository
import app.forkbook.testing.TestRepositories
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * "Adapt…" (Phase 6.3, DSC-5): pick a goal on the sheet, Adapt, and it's queued as an import of the recipe, with its own
 * copy of the cover. Permission comes first; without AI the sheet explains it. Nothing leaves the machine.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-port-xxhdpi")
class AdaptTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: ForkbookDatabase
    private lateinit var imports: ImportRepository
    private lateinit var consent: ConsentRepository
    private lateinit var ai: AiRepository
    private lateinit var adapt: AdaptViewModel
    private val shown = mutableStateOf(true)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).allowMainThreadQueries().build()
        val repos = TestRepositories(context, db)
        val notifications = ImportNotifications(context, Notifier(context), repos.settings)
        imports = ImportRepository(db, {}, { true }, notifications, NoAi, CookbookFiles(context)) { 1_000L }
        val intake = ImportIntake(db, {}, { true }, NoAi, CookbookFiles(context)) { 1_000L }
        consent = ConsentRepository(DevicePrefs(context)) { 0L }
        ai = testAiRepository(context, repos.settings, consent)
        File(context.filesDir, "covers").mkdirs()
        File(context.filesDir, "covers/lasagna.webp").writeBytes(byteArrayOf(1, 2, 3))
        runBlocking {
            repos.recipes.save(
                Recipe(
                    id = "lasagna",
                    title = "Lasagna",
                    coverImagePath = "covers/lasagna.webp",
                    ingredients = listOf(Ingredient("i", "500 g ricotta")),
                    steps = listOf(Step("s", "Bake.")),
                ),
            )
        }
        adapt = AdaptViewModel(ai, repos.settings, consent, repos.recipes, CoverImageStore(context), intake)
    }

    @After fun tearDown() = db.close()

    private fun withGemini(allowed: Boolean) = runBlocking {
        ai.saveProfile(AiProfileDraft(null, "Gemini 3.5 Flash-Lite", ProviderId.GEMINI, "gemini-3.5-flash-lite", null, TierLabel.FREE), "k")
        if (allowed) consent.allowAi(AiRecipient.of(ai.profilesNow().single()))
    }

    private fun showSheet() = compose.setContent {
        // Taken off screen at the end, so nothing reads the database once it's closed.
        if (!shown.value) return@setContent
        val state by adapt.state.collectAsStateWithLifecycle()
        ForkbookTheme {
            state?.let {
                AdaptContent(it, AdaptActions(onPick = adapt::pick, onHave = adapt::setHave, onKcal = adapt::setKcal, onAdapt = adapt::adapt))
            }
        }
    }

    @Test fun pickAGoalAndItsQueuedAsAnAdaptation() {
        withGemini(allowed = true)
        adapt.open("lasagna", "Lasagna")
        showSheet()
        waitFor { adapt.state.value?.hasProfile == true }

        compose.onNodeWithText("Adapt this recipe").assertExists()
        // Nothing picked yet: nothing to send.
        compose.onNodeWithText("Adapt").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Use what I have").performClick()
        // That one needs what you have first.
        compose.onNodeWithText("Adapt").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("What do you have?").performTextInput("cottage cheese, spinach")
        compose.onNodeWithText("Adapt").performScrollTo().assertIsEnabled().performClick()

        waitFor { runBlocking { imports.jobs.first() }.isNotEmpty() }
        val job = runBlocking { imports.jobs.first() }.single()
        assertThat(job.kind).isEqualTo(ImportKind.ADAPT)
        assertThat(job.aiStep).isEqualTo(AiStep.ADAPT)
        assertThat(job.input).isEqualTo("Lasagna")
        with(job.draft!!) {
            assertThat(origin).isEqualTo(Origin.AI_ADAPTED)
            assertThat(parentRecipeId).isEqualTo("lasagna")
            assertThat(adaptGoal).isEqualTo(AdaptGoal(AdaptPreset.USE_WHAT_I_HAVE, "cottage cheese, spinach"))
            // Its own copy of the cover: discarding the draft never takes the original's.
            assertThat(coverPath).isNotEqualTo("covers/lasagna.webp")
            assertThat(File(context.filesDir, coverPath!!).readBytes()).isEqualTo(byteArrayOf(1, 2, 3))
        }
        // The sheet closes once it's queued.
        waitFor { adapt.state.value == null }
        shown.value = false
        compose.waitForIdle()
    }

    @Test fun aCalorieTargetIsAMealTargetInKcal() = runBlocking {
        withGemini(allowed = true)
        adapt.open("lasagna", "Lasagna")
        adapt.pick(AdaptPreset.CALORIE_TARGET)
        waitFor { adapt.state.value?.preset == AdaptPreset.CALORIE_TARGET }
        assertThat(adapt.state.value!!.canAdapt).isFalse()
        // Too small to be a serving.
        adapt.setKcal(5.0)
        waitFor { adapt.state.value?.kcal == 5.0 }
        assertThat(adapt.state.value!!.canAdapt).isFalse()
        adapt.setKcal(500.0)
        waitFor { adapt.state.value?.canAdapt == true }
        adapt.adapt()
        waitFor { runBlocking { imports.jobs.first() }.isNotEmpty() }
        val draft = imports.jobs.first().single().draft!!
        assertThat(draft.aim!!.targets.kcalMax).isEqualTo(500.0)
        assertThat(draft.adaptGoal).isEqualTo(AdaptGoal(AdaptPreset.CALORIE_TARGET))
    }

    @Test fun permissionIsAskedBeforeItsQueued() = runBlocking {
        withGemini(allowed = false)
        adapt.open("lasagna", "Lasagna")
        adapt.pick(AdaptPreset.VEGETARIAN)
        waitFor { adapt.state.value?.needsPermission != null && adapt.state.value?.canAdapt == true }
        adapt.adapt()
        waitFor { adapt.state.value?.asking == true }
        assertThat(imports.jobs.first()).isEmpty()
        // "Not now" goes back to the sheet with nothing sent.
        adapt.notNow()
        waitFor { adapt.state.value?.asking == false }
        assertThat(imports.jobs.first()).isEmpty()

        adapt.adapt()
        waitFor { adapt.state.value?.asking == true }
        adapt.allow()
        assertThat(consent.hasAiConsent(AiRecipient.of(ai.profilesNow().single()))).isTrue()
        waitFor { runBlocking { imports.jobs.first() }.isNotEmpty() }
        assertThat(imports.jobs.first().single().draft!!.adaptGoal).isEqualTo(AdaptGoal(AdaptPreset.VEGETARIAN))
    }

    @Test fun withoutAiTheSheetExplainsIt() = runBlocking {
        adapt.open("lasagna", "Lasagna")
        waitFor { adapt.state.value?.hasProfile == false }
        assertThat(adapt.state.value!!.aiReady).isFalse()
        adapt.pick(AdaptPreset.LIGHTER)
        adapt.adapt()
        assertThat(imports.jobs.first()).isEmpty()
    }

    // The view model resumes on the main looper, which Robolectric runs only when asked.
    private fun waitFor(condition: () -> Boolean) = compose.waitUntil(TIMEOUT_MS) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
