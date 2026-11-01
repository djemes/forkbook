package app.forkbook.core.model

import kotlinx.serialization.Serializable

/** One ingredient line as the source gives it, with its group heading. */
@Serializable
data class DraftIngredient(val text: String, val group: String? = null)

/** One step as the source gives it, with its section heading. */
@Serializable
data class DraftStep(val text: String, val section: String? = null)

/**
 * What an import found, before the user reviews it (IMP-9). Null or empty means the source didn't say, which is
 * how the review screen knows what's missing. Stored as JSON in `import_job.draftJson`, so a new field needs a default.
 */
@Serializable
data class RecipeDraft(
    val title: String? = null,
    val description: String? = null,
    val servings: Double? = null,
    val yieldText: String? = null,
    val prepMin: Int? = null,
    val cookMin: Int? = null,
    val totalMin: Int? = null,
    val cuisine: String? = null,
    val keywords: List<String> = emptyList(),
    val ingredients: List<DraftIngredient> = emptyList(),
    val steps: List<DraftStep> = emptyList(),
    val notes: String? = null,
    val imageUrl: String? = null,
    /** The picture, once saved in app storage. */
    val coverPath: String? = null,
    val author: String? = null,
    val siteName: String? = null,
    val sourceUrl: String? = null,
    val platform: SourcePlatform? = null,
    /** The post that led to this page (IMP-7). */
    val foundFrom: String? = null,
    /** The source's own numbers per serving, by [NutrientKey] name. */
    val statedNutritionJson: String? = null,
) {
    /** Enough to cook from. */
    val isRecipe: Boolean get() = !title.isNullOrBlank() && ingredients.isNotEmpty() && steps.isNotEmpty()
}

/** Stored by enum name, so never rename an entry; add new ones at the end. */
enum class ImportKind { URL, TEXT }

/** Stored by enum name, so never rename an entry; add new ones at the end. */
enum class ImportStatus { QUEUED, FETCHING, WAITING_NETWORK, NEEDS_INPUT, READY_FOR_REVIEW, SAVED, FAILED, DISCARDED }

/** Why an import stopped or needs a hand. Stored by enum name; each has its words and a Help entry in the app. */
enum class ImportProblem {
    /** The page or the service couldn't be reached after every try. */
    UNREACHABLE,

    /** The site refused: a login, a bot check, or it's gone. */
    REFUSED,

    /** A link that can't be read as a page. */
    NOT_A_PAGE,

    /** The page opened and holds no recipe. */
    NO_RECIPE,

    /** Instagram hid the caption. */
    CAPTION_HIDDEN,

    /** The post says too little to make a recipe of. */
    POST_HAS_NO_RECIPE,
}

/** One entry in the Imports queue (IMP-1). */
data class ImportJob(
    val id: String,
    val createdAt: Long,
    val kind: ImportKind,
    /** The link, or the pasted text. */
    val input: String,
    val platform: SourcePlatform? = null,
    val status: ImportStatus = ImportStatus.QUEUED,
    val draft: RecipeDraft? = null,
    val problem: ImportProblem? = null,
    /** Tries used, for the plain line that says what happened. */
    val tries: Int = 0,
    /** When the next try runs. */
    val nextTryAt: Long? = null,
    /** The social post this page was found from (IMP-7). */
    val linkedJobId: String? = null,
    val resultRecipeId: String? = null,
)
