package app.forkbook.ui.editor

import app.forkbook.core.data.recipe.DraftRecipes
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.ai.AiRepository
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.imports.DuplicateFinder
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.nutrition.NutritionRepository
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.recipe.newRecipeId
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.domain.RecipeRules
import app.forkbook.core.domain.ask.AimCheck
import app.forkbook.core.domain.ask.AimChecks
import app.forkbook.core.domain.nutrition.NutritionCalculator
import app.forkbook.core.model.Food
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientValue
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeDraft
import app.forkbook.ui.format.Formats
import app.forkbook.ui.imports.ImportAiActions
import app.forkbook.ui.imports.ImportAiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import app.forkbook.core.data.imports.FoundVideo
import app.forkbook.core.data.imports.VideoFinder
import app.forkbook.ui.video.VideoUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.util.Locale
import javax.inject.Inject

data class EditorUiState(
    val loaded: Boolean = false,
    val isNew: Boolean = true,
    val form: EditorForm = EditorForm(),
    /** Errors are shown once the user has tried to save. */
    val showErrors: Boolean = false,
    val saving: Boolean = false,
    val importingCover: Boolean = false,
    val dirty: Boolean = false,
    /** What the form adds up to right now (NUT-6). Null until worked out. */
    val nutrition: NutritionCalculator.Result? = null,
    /** Set when this is the review screen for an import (IMP-9). */
    val review: ReviewState? = null,
    /** Each ingredient's food and weight while reviewing, by ingredient id: null means it needs a food (IMP-9). */
    val lineMatches: Map<String, LineMatch?> = emptyMap(),
    /** "Correct it" or "Make it fit" is running: the import's status card shows in place of the form until the answer comes. */
    val correcting: ImportJob? = null,
    /** A written recipe against the meal targets it was written for (DSC-4); null when it had none or nothing is known yet. */
    val aimCheck: AimCheck? = null,
    /** The video link's preview (Phase 8.15), filled in by the screen. */
    val video: VideoUi? = null,
    /** The recipe's source page, for "Find video"; null when it has none. */
    val sourceUrl: String? = null,
    /** "Find video" is reading the source page. */
    val findingVideo: Boolean = false,
) {
    val canSave: Boolean get() = loaded && !saving && form.title.isNotBlank() && correcting == null
}

/** What an ingredient line counts as. [estimated]: the weight is an AI's estimate, shown "≈ … estimate" (NUT-4). */
data class LineMatch(val food: String, val grams: Double?, val estimated: Boolean = false)

private fun lineMatches(recipe: Recipe, foods: Map<String, Food>): Map<String, LineMatch?> = recipe.ingredients.associate { line ->
    line.id to line.foodId?.let { foods[it] }?.let { LineMatch(it.name, line.grams, line.gramsSource == GramsSource.AI_ESTIMATE) }
}

sealed interface EditorEvent {
    data class Saved(val id: String) : EditorEvent
    data object CoverFailed : EditorEvent
    data object Closed : EditorEvent

    /** ⋮ Delete: the Library deletes the recipe, so its Undo shows there. */
    data class Deleted(val id: String) : EditorEvent

    /** ⋮ Discard in review: Imports discards it, so its Undo shows there. */
    data class ImportDiscarded(val jobId: String) : EditorEvent

    /** "Find video" found none, or couldn't look (Phase 8.15). */
    data class VideoNotFound(val reason: FoundVideo) : EditorEvent
}

/** Create or edit a recipe (LIB-2). The `recipeId` navigation argument is absent for a new one. */
@Suppress("TooManyFunctions") // The editor and the import review are one form: one function per thing the user does on it.
@HiltViewModel
class RecipeEditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val recipes: RecipeRepository,
    private val covers: CoverImageStore,
    private val nutrition: NutritionRepository,
    private val imports: ImportRepository,
    private val duplicates: DuplicateFinder,
    private val videoFinder: VideoFinder,
    ai: AiRepository,
    consent: ConsentRepository,
) : ViewModel() {

    private val recipeId: String? = savedState[ARG_RECIPE_ID]
    private val importJob: String? = savedState[ARG_IMPORT_JOB]
    private var base = Recipe(id = recipeId ?: newRecipeId(), title = "")
    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    private val eventChannel = Channel<EditorEvent>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    /** Cover files added in this session; the ones not saved are deleted when the editor closes. */
    private val addedCovers = mutableSetOf<String>()

    private var foundFrom: (String) -> String = { it }
    private var following: Job? = null

    /** The status card's AI actions while "Correct it" runs, shared with Imports. */
    val ai = ImportAiActions(ai, consent, imports, viewModelScope)

    /** The services the status card can offer. */
    val aiState: StateFlow<ImportAiState> = this.ai.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ImportAiState())

    /** Reads the recipe once; the editor doesn't follow later changes, so typing is never overwritten. */
    fun load(locale: Locale, foundFromLine: (String) -> String = { it }) {
        if (_state.value.loaded) return
        foundFrom = foundFromLine
        viewModelScope.launch {
            val job = importJob?.let { imports.job(it) }
            val draft = job?.takeIf { it.status == ImportStatus.READY_FOR_REVIEW }?.draft
            if (draft != null) {
                loadDraft(job.id, draft, locale, foundFromLine)
            } else if (importJob != null) {
                // An old notification: this import was already saved or discarded. Imports is underneath.
                eventChannel.send(EditorEvent.Closed)
                return@launch
            } else {
                val existing = recipeId?.let { recipes.get(it) }
                if (existing != null) base = existing
                val form = existing?.let { EditorForm.from(it, locale, ::newRecipeId) } ?: EditorForm.blank(::newRecipeId)
                _state.value = EditorUiState(loaded = true, isNew = existing == null, form = form, sourceUrl = existing?.source?.url)
            }
            followNutrition(locale)
        }
    }

    /** The review screen is this form, filled from the import. Nothing is a recipe until Save. */
    private suspend fun loadDraft(job: String, draft: RecipeDraft, locale: Locale, foundFromLine: (String) -> String) {
        base = DraftRecipes.toRecipe(draft, foundFromLine)
        // Servings the import didn't find are an estimate, so the field starts empty with 4 as its hint.
        val form = EditorForm.from(base, locale, ::newRecipeId)
        val review = ReviewState.of(job, draft, duplicates.find(draft), base, imports.photos(job), imports.pdfPicture(draft)).copy(before = before(draft))
        _state.value = EditorUiState(loaded = true, isNew = true, form = form, review = review, sourceUrl = base.source.url)
    }

    /**
     * "Find video" (owner, 2026-11-10): the source page read again for this recipe's own video, which fills Video link.
     * Nothing is saved until Save.
     */
    fun findVideo() {
        val url = _state.value.sourceUrl ?: return
        if (_state.value.findingVideo) return
        _state.update { it.copy(findingVideo = true) }
        viewModelScope.launch {
            val found = videoFinder.find(url)
            _state.update { it.copy(findingVideo = false) }
            if (found is FoundVideo.Found) edit { it.copy(video = found.url) } else eventChannel.send(EditorEvent.VideoNotFound(found))
        }
    }

    /** An adapted recipe's original, a serving as it's saved now (DSC-5); null when it isn't adapted or the original is gone. */
    private suspend fun before(draft: RecipeDraft): Map<NutrientKey, NutrientValue>? {
        val parent = draft.parentRecipeId?.let { recipes.get(it) } ?: return null
        return nutrition.calculate(parent, nutrition.foodsFor(parent)).perServing
    }

    // ---- "Correct it" (Forkcast's follow-up on its AI review)

    /** The form as it is goes back to the AI with the user's words; its status shows here until the answer comes. */
    fun correct(text: String, locale: Locale) {
        val current = _state.value
        val review = current.review ?: return
        if (text.isBlank() || current.correcting != null) return
        viewModelScope.launch {
            val draft = DraftRecipes.toDraft(current.form.toRecipe(base, locale, ::newRecipeId), review.draft)
            imports.correct(review.jobId, draft, text)
            follow(review.jobId, locale)
        }
    }

    /**
     * "Make it fit" (DSC-4): the form as it is goes to the AI with the targets it misses, and comes back changed. Its
     * status shows here until then, as with "Correct it".
     */
    fun fit(locale: Locale) {
        val current = _state.value
        val review = current.review ?: return
        val misses = current.aimCheck?.misses?.map { it.key }?.toSet().orEmpty()
        if (misses.isEmpty() || current.correcting != null) return
        viewModelScope.launch {
            val draft = DraftRecipes.toDraft(current.form.toRecipe(base, locale, ::newRecipeId), review.draft)
            imports.fit(review.jobId, draft, misses)
            follow(review.jobId, locale)
        }
    }

    /** "Make 5 servings": the same recipe split into more servings, on the form; nothing is sent (DSC-4). */
    fun makeServings(servings: Int, locale: Locale) = edit { it.copy(servings = Formats.number(servings.toDouble(), locale)) }

    /** Until the import is ready again: then its new draft replaces the form, which was sent with the correction. */
    private fun follow(jobId: String, locale: Locale) {
        following?.cancel()
        following = viewModelScope.launch {
            imports.observe(jobId).filterNotNull().transformWhile { job ->
                emit(job)
                job.status != ImportStatus.READY_FOR_REVIEW
            }.collect { job ->
                val draft = job.draft
                if (job.status == ImportStatus.READY_FOR_REVIEW && draft != null) {
                    loadDraft(job.id, draft, locale, foundFrom)
                } else {
                    _state.update { it.copy(correcting = job) }
                }
            }
        }
    }

    /** Recalculates shortly after the ingredients, servings or cooked weight change. Nothing is written until the user saves. */
    @OptIn(FlowPreview::class)
    private suspend fun followNutrition(locale: Locale) {
        _state.map { Triple(it.form.ingredients, it.form.servings, it.form.cookedWeight) }
            .distinctUntilChanged()
            .debounce(NUTRITION_DEBOUNCE_MS)
            .collectLatest {
                val draft = RecipeRules.normalizedForSave(_state.value.form.toRecipe(base, locale, ::newRecipeId), base.updatedAt)
                val resolved = nutrition.resolve(draft, previous = base, persist = false)
                val result = nutrition.calculate(resolved.recipe, resolved.foods)
                _state.update { state ->
                    val aim = state.review?.draft?.aim
                    state.copy(
                        nutrition = result,
                        lineMatches = if (state.review == null) emptyMap() else lineMatches(resolved.recipe, resolved.foods),
                        aimCheck = aim?.let { AimChecks.check(it.targets, result.perServing, resolved.recipe.servings) },
                    )
                }
            }
    }

    fun edit(transform: (EditorForm) -> EditorForm) = _state.update { it.copy(form = transform(it.form), dirty = true) }

    // ---- Cover image (LIB-6)

    /** Copies the picked or captured picture into app storage. [temporary] is deleted afterwards (a camera capture). */
    fun setCover(uri: Uri, temporary: File? = null) {
        _state.update { it.copy(importingCover = true) }
        viewModelScope.launch {
            try {
                val path = covers.import(uri)
                addedCovers += path
                edit { it.copy(coverPath = path) }
            } catch (ignored: IOException) {
                // Unreadable or unsupported picture: say so, keep the old cover.
                eventChannel.send(EditorEvent.CoverFailed)
            } catch (ignored: IllegalStateException) {
                eventChannel.send(EditorEvent.CoverFailed)
            } finally {
                temporary?.delete()
                _state.update { it.copy(importingCover = false) }
            }
        }
    }

    // ---- Save and close

    fun save(locale: Locale) {
        val current = _state.value
        if (current.saving || !current.loaded) return
        if (current.form.errors(locale).isNotEmpty()) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val saved = recipes.save(current.form.toRecipe(base, locale, ::newRecipeId))
            current.review?.let { imports.markSaved(it.jobId, saved.id) }
            discardCoversExcept(saved.coverImagePath)
            _state.update { it.copy(saving = false, dirty = false) }
            eventChannel.send(EditorEvent.Saved(saved.id))
        }
    }

    /** Leave without saving. The UI asks first when [EditorUiState.dirty]. */
    fun discard() {
        viewModelScope.launch {
            discardCoversExcept(base.coverImagePath)
            eventChannel.send(EditorEvent.Closed)
        }
    }

    /**
     * ⋮ Save as draft ([keep]): the edits stay with the import, in the queue, and the Library doesn't change (IMP-9).
     * ⋮ Discard: Imports, underneath, discards it and offers Undo.
     */
    fun endReview(locale: Locale, keep: Boolean) {
        val current = _state.value
        val review = current.review ?: return
        viewModelScope.launch {
            if (keep) {
                imports.saveDraft(review.jobId, DraftRecipes.toDraft(current.form.toRecipe(base, locale, ::newRecipeId), review.draft))
                _state.update { it.copy(dirty = false) }
                eventChannel.send(EditorEvent.Closed)
            } else {
                discardCoversExcept(null)
                eventChannel.send(EditorEvent.ImportDiscarded(review.jobId))
            }
        }
    }

    fun importAnyway() = _state.update { state -> state.copy(review = state.review?.copy(duplicateId = null)) }

    /** ⋮ Delete, for a saved recipe. Unsaved edits go with it. */
    fun delete() {
        viewModelScope.launch {
            discardCoversExcept(base.coverImagePath)
            eventChannel.send(EditorEvent.Deleted(base.id))
        }
    }

    private suspend fun discardCoversExcept(kept: String?) {
        addedCovers.filter { it != kept }.forEach { covers.delete(it) }
        addedCovers.clear()
    }

    companion object {
        const val ARG_RECIPE_ID = "recipeId"
        const val ARG_IMPORT_JOB = "importJob"
        private const val NUTRITION_DEBOUNCE_MS = 300L
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
