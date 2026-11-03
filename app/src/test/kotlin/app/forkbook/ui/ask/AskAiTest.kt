package app.forkbook.ui.ask

import android.content.Context
import android.os.Looper
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.ai.AiRun
import app.forkbook.core.data.ai.AiTasks
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.imports.CookbookFiles
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportNotifications
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.data.recipe.LibraryRepository
import app.forkbook.core.data.recipe.RecipeGroupsRepository
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.AiRecipient
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.MealTargets
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import app.forkbook.core.model.TierLabel
import app.forkbook.core.network.ai.AiChain
import app.forkbook.core.network.ai.AiTask
import app.forkbook.core.network.ai.IdeasInput
import app.forkbook.core.network.ai.RecipeIdea
import app.forkbook.testing.TestRepositories
import app.forkbook.ui.library.LibraryActions
import app.forkbook.ui.library.LibraryScreen
import app.forkbook.ui.library.LibraryViewModel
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

/**
 * Ideas from the Ask bar (Phase 6.2, DSC-3, DSC-4): ask, see the offer, get ideas in one call, and queue one to be
 * written. The AI is a stand-in; nothing leaves the machine.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-port-xxhdpi")
class AskAiTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: ForkbookDatabase
    private lateinit var library: LibraryViewModel
    private lateinit var ideas: IdeasViewModel
    private lateinit var imports: ImportRepository
    private lateinit var consent: ConsentRepository
    private val ai = StandInAi()
    private val shown = androidx.compose.runtime.mutableStateOf(true)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).allowMainThreadQueries().build()
        val repos = TestRepositories(context, db)
        val notifications = ImportNotifications(context, Notifier(context), repos.settings)
        imports = ImportRepository(db, {}, { true }, notifications, ai, CookbookFiles(context)) { 1_000L }
        val intake = ImportIntake(db, {}, { true }, ai, CookbookFiles(context)) { 1_000L }
        runBlocking { repos.recipes.save(Recipe(id = "stew", title = "Beef stew", steps = listOf(Step("s", "Cook.")))) }
        library = LibraryViewModel(LibraryRepository(db, RecipeGroupsRepository(db)), repos.recipes, imports, intake, SavedStateHandle(), repos.settings, repos.shopping)
        consent = ConsentRepository(DevicePrefs(context)) { 0L }
        ideas = IdeasViewModel(ai, repos.settings, consent, intake)
    }

    @After fun tearDown() = db.close()

    @Test fun ideasForARequestTheLibraryCantAnswerAndOneWritten() {
        compose.setContent {
            // Taken off screen at the end, so nothing reads the database once it's closed.
            if (!shown.value) return@setContent
            val state by library.state.collectAsStateWithLifecycle()
            val sheet by ideas.state.collectAsStateWithLifecycle()
            ForkbookTheme {
                LibraryScreen(
                    state,
                    LibraryActions(onText = library::setText, onIdeas = { ideas.open(it, "en") }),
                    remember { SnackbarHostState() },
                )
                sheet?.let { IdeasContent(it, IdeasActions(onWrite = ideas::write)) }
            }
        }
        compose.onNodeWithText("Ask for a recipe…").performTextInput("650 kcal chicken asian")

        // Nothing in the Library matches: the offer comes first, as Forkcast's "Describe it to AI".
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithText("Get ideas from AI").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Not finding it? The AI can suggest ideas for “650 kcal chicken asian”, or write the recipe.").assertIsDisplayed()
        compose.onNodeWithText("Get ideas from AI").performClick()

        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithText("Thai basil chicken").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Aimed at ≤ 650 kcal a serving").assertExists()
        compose.onNodeWithText("Ideas by Gemini 3.5 Flash-Lite").assertExists()
        // One call, with the targets as fields.
        assertThat(ai.asked.single()).isEqualTo(IdeasInput("650 kcal chicken asian", MealTargets(kcalMax = 650.0), null, "en"))

        compose.onAllNodesWithText("Write this recipe")[0].performScrollTo().performClick()
        compose.waitUntil(TIMEOUT_MS) { runBlocking { imports.jobs.first() }.isNotEmpty() }
        val job = runBlocking { imports.jobs.first() }.single()
        assertThat(job.kind).isEqualTo(ImportKind.WRITE)
        assertThat(job.input).isEqualTo("Thai basil chicken. Lean chicken and lots of herbs.")
        assertThat(job.draft!!.aim!!.targets.kcalMax).isEqualTo(650.0)
        // The sheet closes once it's queued.
        waitFor { ideas.state.value == null }
        shown.value = false
        compose.waitForIdle()
    }

    @Test fun withoutAiTheSheetExplainsIt() = runBlocking {
        ai.answer = AiRun.NotSetUp
        ideas.open("ramen", "en")
        waitFor { ideas.state.value?.phase is IdeasPhase.NotReady }
        assertThat(ideas.state.value!!.phase).isEqualTo(IdeasPhase.NotReady(off = false))
        ai.answer = AiRun.Off
        ideas.retry()
        waitFor { ideas.state.value?.phase == IdeasPhase.NotReady(off = true) }
    }

    @Test fun permissionIsAskedBeforeTheRequestGoes() = runBlocking {
        ai.answer = AiRun.NeedsConsent(GEMINI)
        ideas.open("ramen", "en")
        waitFor { ideas.askConsent.value != null }
        ai.answer = null
        ideas.allow()
        assertThat(consent.hasAiConsent(AiRecipient.of(GEMINI))).isTrue()
        waitFor { ideas.state.value?.phase is IdeasPhase.Ready }
    }

    // The view model resumes on the main looper, which Robolectric runs only when asked.
    private fun waitFor(condition: () -> Boolean) = compose.waitUntil(TIMEOUT_MS) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    /** Answers ideas with three dishes, or [answer] when set. */
    private class StandInAi : AiTasks {
        var answer: AiRun<Any>? = null
        val asked = mutableListOf<Any?>()

        override suspend fun available() = true

        @Suppress("UNCHECKED_CAST")
        override suspend fun <I, O> run(
            task: AiTask<I, O>,
            input: I,
            only: String?,
            ignoreCooldown: Boolean,
            onAttempt: suspend (AiProfile) -> Unit,
            onResult: suspend (AiChain.Attempt) -> Unit,
            onSent: (() -> Unit)?,
        ): AiRun<O> {
            asked += input
            return (answer ?: AiRun.Answered(IDEAS, emptyList(), GEMINI, GEMINI.model, emptyList())) as AiRun<O>
        }
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
        val GEMINI = AiProfile("p1", "Gemini 3.5 Flash-Lite", ProviderId.GEMINI, "gemini-3.5-flash-lite", null, TierLabel.FREE, 0, true, false, null)
        val IDEAS = listOf(
            RecipeIdea("Thai basil chicken", "Lean chicken and lots of herbs.", "Thai", 25, "thai basil chicken recipe"),
            RecipeIdea("Teriyaki salmon bowl", "Fish, rice and crisp vegetables.", "Japanese", 30, "teriyaki salmon bowl"),
        )
    }
}
