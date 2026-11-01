package app.forkbook.core.model

import kotlinx.serialization.Serializable

/**
 * One ingredient line as the source gives it, with its group heading. [inferred]: an AI added it, the source didn't
 * say it. [aiName], [aiQuery] and [aiGrams] are an AI's suggestion for matching the line to a food (NUT-3): a plain
 * English food name, a database search, and an amount in grams when the line's own amount can't be weighed. Never
 * nutrition (CLAUDE.md rule 2).
 */
@Serializable
data class DraftIngredient(
    val text: String,
    val group: String? = null,
    val inferred: Boolean = false,
    val aiName: String? = null,
    val aiQuery: String? = null,
    val aiGrams: Double? = null,
)

/** One step as the source gives it, with its section heading. [inferred]: an AI wrote it, the source didn't say it. */
@Serializable
data class DraftStep(val text: String, val section: String? = null, val inferred: Boolean = false)

/** A field of a draft an AI filled in although the source didn't say it, for the marks in review (IMP-9). */
@Serializable
enum class DraftField { TITLE, SERVINGS, TIME, DESCRIPTION }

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
    /** The AI service that read this, by its name: set means review shows `AI·review` until Save. */
    val aiService: String? = null,
    /** What that AI filled in that the source didn't say. */
    val aiFilled: List<DraftField> = emptyList(),
    /** An AI's search for the full recipe behind a post (IMP-7). */
    val searchQuery: String? = null,
    /** What the user pasted for this import, for "You wrote" in review. */
    val userText: String? = null,
) {
    /** Enough to cook from. */
    val isRecipe: Boolean get() = !title.isNullOrBlank() && ingredients.isNotEmpty() && steps.isNotEmpty()
}

/** Stored by enum name, so never rename an entry; add new ones at the end. */
enum class ImportKind { URL, TEXT }

/** Stored by enum name, so never rename an entry; add new ones at the end. */
enum class ImportStatus { QUEUED, FETCHING, WAITING_NETWORK, NEEDS_INPUT, READY_FOR_REVIEW, SAVED, FAILED, DISCARDED, WAITING_AI_QUOTA }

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

    /** No AI service could read it: [ImportJob.aiError] says why. */
    AI_FAILED,

    /** An AI service could read it, once the user allows it to receive recipes. */
    AI_NEEDS_PERMISSION,

    /** It waited past the 25-hour cap and was stopped (Forkcast's `EstimatePolicy`). */
    STOPPED,
}

/** What an import is asking an AI to do next. Stored by enum name; add new ones at the end. */
enum class AiStep {
    /** A page's text, which the rules couldn't read. */
    PARSE_PAGE,

    /** A post's caption, which looks like a recipe the rules couldn't read. */
    PARSE_CAPTION,

    /** Text the user pasted. */
    PARSE_TEXT,

    /** "Use what's there": build a recipe from a post's words, marking what's added (IMP-7). */
    FILL,

    /** "Correct it": the draft again, with the user's correction. */
    CORRECT,

    /** A search for the full recipe behind a post (IMP-7). */
    FIND_SOURCE,
}

/** Where a running AI request is, for the status card's labeled steps. Stored by enum name. */
enum class ImportPhase { SENDING, WAITING, MATCHING }

/**
 * One request to an AI service, for an import's Details, Forkcast's `AttemptRecord`. [result] is "OK" or an error
 * code such as "Timeout" or "RateLimited". [message] is the service's own words, shortened, without the key.
 */
@Serializable
data class AttemptRecord(
    val atMs: Long,
    val serviceId: String,
    val serviceName: String,
    val model: String,
    val durationMs: Long,
    val result: String,
    val httpStatus: Int? = null,
    val providerCode: String? = null,
    val quota: String? = null,
    val message: String? = null,
    val retryAfterMs: Long? = null,
) {
    val ok: Boolean get() = result == OK

    companion object {
        const val OK = "OK"
    }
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
    /** What an AI is asked to do next, when anything. */
    val aiStep: AiStep? = null,
    /** Every AI request for this import, oldest first. */
    val attempts: List<AttemptRecord> = emptyList(),
    /** When the current run began: the 25-hour cap counts from here. */
    val runStartedAt: Long? = null,
    val phase: ImportPhase? = null,
    val phaseSince: Long? = null,
    /** The AI service being asked right now. */
    val activeService: String? = null,
    /** Why AI couldn't read it: an error code like "QuotaExhausted", and the service's words. */
    val aiError: String? = null,
    val aiErrorDetail: String? = null,
    /** The service that gave [aiError], by name. */
    val aiErrorService: String? = null,
) {
    /** The run's start, for an entry older than the field. */
    val runStart: Long get() = runStartedAt ?: createdAt
}
