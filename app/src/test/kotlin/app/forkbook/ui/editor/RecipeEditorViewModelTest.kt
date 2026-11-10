package app.forkbook.ui.editor

import app.forkbook.core.data.imports.VideoFinder
import app.forkbook.core.network.PageClient
import app.forkbook.core.network.HttpClientFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.imports.DuplicateFinder
import app.forkbook.core.data.imports.CookbookFiles
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportNotifications
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.domain.EditorRow
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Recipe
import app.forkbook.NoAi
import app.forkbook.testAiRepository
import app.forkbook.testing.TestRepositories
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class RecipeEditorViewModelTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: ForkbookDatabase
    private lateinit var repos: TestRepositories

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).build()
        repos = TestRepositories(context, db)
    }

    @After fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private val imports by lazy {
        ImportRepository(db, {}, { true }, ImportNotifications(context, Notifier(context), repos.settings), NoAi, CookbookFiles(context)) { 1_000L }
    }

    private fun viewModel(recipeId: String? = null, importJob: String? = null) = RecipeEditorViewModel(
        SavedStateHandle(
            buildMap {
                recipeId?.let { put(RecipeEditorViewModel.ARG_RECIPE_ID, it) }
                importJob?.let { put(RecipeEditorViewModel.ARG_IMPORT_JOB, it) }
            },
        ),
        repos.recipes,
        CoverImageStore(context),
        repos.nutrition,
        imports,
        DuplicateFinder(db),
        VideoFinder(PageClient(HttpClientFactory.create("Test", MockEngine { respond("", HttpStatusCode.NotFound) }))) { true },
        testAiRepository(context, repos.settings),
        ConsentRepository(DevicePrefs(context)) { 0L },
    )

    private suspend fun ReceiveTurbine<EditorUiState>.await(predicate: (EditorUiState) -> Boolean): EditorUiState {
        while (true) {
            val state = awaitItem()
            if (predicate(state)) return state
        }
    }

    private fun EditorForm.setFirstIngredient(text: String) = setRowText(ingredients.first { it is EditorRow.Item }.key, text)

    @Test fun `the preview follows the ingredients as they're typed`() = runTest {
        val vm = viewModel()
        vm.load(Locale.US)
        vm.state.test {
            assertThat(await { it.nutrition != null }.nutrition!!.status).isEqualTo(NutritionStatus.UNAVAILABLE)
            vm.edit { it.setFirstIngredient("200 g white rice") }
            val result = await { it.nutrition?.status == NutritionStatus.CALCULATED }.nutrition!!
            assertThat(result[NutrientKey.ENERGY_KCAL].amount).isGreaterThan(0.0)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `empty rows don't count as missing ingredients`() = runTest {
        val vm = viewModel()
        vm.load(Locale.US)
        vm.state.test {
            vm.edit { it.setFirstIngredient("200 g white rice").addIngredient("empty") }
            val result = await { it.nutrition?.status == NutritionStatus.CALCULATED }.nutrition!!
            assertThat(result.missingLines).isEqualTo(0)
            assertThat(result.countedLines).isEqualTo(1)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `changing servings updates the numbers per serving`() = runTest {
        repos.recipes.save(Recipe(id = "r", title = "Rice", servings = 2.0, ingredients = listOf(Ingredient("a", "200 g white rice"))))
        val vm = viewModel("r")
        vm.load(Locale.US)
        vm.state.test {
            val two = await { it.nutrition?.status == NutritionStatus.CALCULATED }.nutrition!![NutrientKey.ENERGY_KCAL].amount!!
            vm.edit { it.copy(servings = "4") }
            val four = await { it.nutrition?.servings == 4.0 }.nutrition!![NutrientKey.ENERGY_KCAL].amount!!
            assertThat(four).isWithin(0.01).of(two / 2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `a cooked weight sets the numbers per 100 g`() = runTest {
        repos.recipes.save(Recipe(id = "r", title = "Rice", servings = 1.0, ingredients = listOf(Ingredient("a", "200 g white rice"))))
        val vm = viewModel("r")
        vm.load(Locale.US)
        vm.state.test {
            await { it.nutrition?.status == NutritionStatus.CALCULATED }
            vm.edit { it.copy(cookedWeight = "400") }
            val result = await { it.nutrition?.finalGrams == 400.0 }.nutrition!!
            val total = result.total.getValue(NutrientKey.ENERGY_KCAL).amount!!
            assertThat(result.per100g.getValue(NutrientKey.ENERGY_KCAL).amount).isWithin(0.01).of(total / 4)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `a food chosen earlier stays while its line is unchanged, and nothing is saved by the preview`() = runTest {
        repos.recipes.save(Recipe(id = "r", title = "Rice", servings = 1.0, ingredients = listOf(Ingredient("a", "200 g white rice"))))
        val lentils = repos.foods.searchLocal("lentils").first()
        val stored = repos.recipes.get("r")!!
        repos.recipes.save(repos.nutrition.choose(stored, "a", lentils))
        val chosen = repos.recipes.get("r")!!
        val expected = repos.nutrition.calculate(chosen, repos.nutrition.foodsFor(chosen))[NutrientKey.ENERGY_KCAL].amount!!

        val vm = viewModel("r")
        vm.load(Locale.US)
        vm.state.test {
            val preview = await { it.nutrition != null }.nutrition!!
            assertThat(preview[NutrientKey.ENERGY_KCAL].amount).isWithin(0.01).of(expected)
            vm.edit { it.setFirstIngredient("400 g white rice") }
            await { it.nutrition?.rawGrams == 400.0 }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(repos.recipes.get("r")).isEqualTo(chosen)
    }

    @Test fun `Save needs a title`() {
        assertThat(EditorUiState(loaded = true).canSave).isFalse()
        assertThat(EditorUiState(loaded = true, form = EditorForm(title = "Soup")).canSave).isTrue()
        assertThat(EditorUiState(loaded = true, saving = true, form = EditorForm(title = "Soup")).canSave).isFalse()
    }

    @Test fun `Delete hands the recipe to the Library, which offers Undo`() = runTest {
        val vm = viewModel("r1")
        vm.events.test {
            vm.delete()
            assertThat(awaitItem()).isEqualTo(EditorEvent.Deleted("r1"))
        }
    }

    private suspend fun importedJob(text: String = "Soup\nIngredients\n1 cup lentils\n2 carrots\nMethod\nSimmer until the lentils are soft."): String =
        ImportIntake(db, {}, { true }, NoAi, CookbookFiles(context)) { 1_000L }.add(text)

    @Test fun `review opens on what the import found, and Save makes it a recipe and clears the queue`() = runTest {
        val job = importedJob()
        val vm = viewModel(importJob = job)
        vm.load(Locale.US)
        vm.state.first { it.loaded }
        val state = vm.state.value
        assertThat(state.form.title).isEqualTo("Soup")
        assertThat(state.review!!.gaps).contains(ReviewGap.SERVINGS)
        assertThat(state.form.servings).isEmpty()

        vm.save(Locale.US)
        val saved = (vm.events.first() as EditorEvent.Saved).id
        assertThat(repos.recipes.get(saved)!!.ingredients).hasSize(2)
        assertThat(repos.recipes.get(saved)!!.origin).isEqualTo(Origin.MANUAL)
        assertThat(imports.job(job)!!.status).isEqualTo(ImportStatus.SAVED)
        assertThat(imports.job(job)!!.resultRecipeId).isEqualTo(saved)
    }

    @Test fun `Save as draft keeps the edits in the queue and adds nothing to the Library`() = runTest {
        val job = importedJob()
        val vm = viewModel(importJob = job)
        vm.load(Locale.US)
        vm.state.first { it.loaded }
        vm.edit { it.copy(title = "Better soup") }
        vm.endReview(Locale.US, keep = true)
        assertThat(vm.events.first()).isEqualTo(EditorEvent.Closed)
        assertThat(imports.job(job)!!.draft!!.title).isEqualTo("Better soup")
        assertThat(imports.job(job)!!.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
    }

    @Test fun `Correct it sends the form with the words, shows the status, then shows the answer`() = runTest {
        val job = importedJob()
        // Read by an AI, so review offers Correct it.
        imports.saveDraft(job, imports.job(job)!!.draft!!.copy(aiService = "Gemini"))
        val vm = viewModel(importJob = job)
        vm.load(Locale.US)
        vm.state.first { it.loaded }
        vm.edit { it.copy(title = "Lentil soup") }
        vm.correct("It serves 6", Locale.US)
        val waiting = vm.state.first { it.correcting != null }
        assertThat(waiting.canSave).isFalse()
        val sent = imports.job(job)!!
        assertThat(sent.aiStep).isEqualTo(AiStep.CORRECT)
        assertThat(sent.draft!!.title).isEqualTo("Lentil soup")

        // The answer comes back: the form shows it, and Save works again.
        imports.saveDraft(job, sent.draft!!.copy(servings = 6.0))
        val answered = vm.state.first { it.correcting == null && it.form.servings == "6" }
        assertThat(answered.form.title).isEqualTo("Lentil soup")
        assertThat(answered.canSave).isTrue()
    }

    @Test fun `Discard leaves the entry for Imports to discard, with Undo there`() = runTest {
        val job = importedJob()
        val vm = viewModel(importJob = job)
        vm.load(Locale.US)
        vm.state.first { it.loaded }
        vm.endReview(Locale.US, keep = false)
        assertThat(vm.events.first()).isEqualTo(EditorEvent.ImportDiscarded(job))
    }

    @Test fun `an old notification for an import already saved closes review`() = runTest {
        val job = importedJob()
        imports.markSaved(job, "r")
        val vm = viewModel(importJob = job)
        vm.load(Locale.US)
        assertThat(vm.events.first()).isEqualTo(EditorEvent.Closed)
    }

    @Test fun `a recipe already in the Library is pointed out until the user imports anyway`() = runTest {
        repos.recipes.save(Recipe(id = "r", title = "Soup", ingredients = listOf(Ingredient("i", "1 cup lentils"), Ingredient("j", "3 carrots"))))
        val vm = viewModel(importJob = importedJob())
        vm.load(Locale.US)
        vm.state.first { it.loaded }
        assertThat(vm.state.value.review!!.duplicateId).isEqualTo("r")
        vm.importAnyway()
        assertThat(vm.state.value.review!!.duplicateId).isNull()
    }
}
