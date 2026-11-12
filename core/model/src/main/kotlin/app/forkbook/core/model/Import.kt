package app.forkbook.core.model

import kotlinx.serialization.Serializable

/**
 * One ingredient line as the source gives it, with its group heading. [inferred]: an AI added it, the source didn't
 * say it. [aiName], [aiQuery] and [aiGrams] are an AI's suggestion for matching the line to a food (NUT-3): a plain
 * English food name, a database search, and an amount in grams when the line's own amount can't be weighed. Never
 * nutrition (CLAUDE.md rule 2). [parts]: the line's parts when the source gave them (recipe format 2); null leaves
 * them to the rules when the recipe is saved.
 */
@Serializable
data class DraftIngredient(
    val text: String,
    val group: String? = null,
    val inferred: Boolean = false,
    val aiName: String? = null,
    val aiQuery: String? = null,
    val aiGrams: Double? = null,
    val parts: IngredientParts? = null,
)

/**
 * One step as the source gives it, with its section heading. [inferred]: an AI wrote it, the source didn't say it.
 * [timerSeconds]: a timer the source gives for a step whose words name no time (recipe format 2).
 */
@Serializable
data class DraftStep(val text: String, val section: String? = null, val inferred: Boolean = false, val timerSeconds: Int? = null)

/** What Forkbook's recipe JSON got wrong in one place (recipe format 2). Stored by name in a draft; add new ones at the end. */
@Serializable
enum class FormatProblemKind {
    /** An ingredient with no `text`: its line was put together from its parts. */
    TEXT_MISSING,

    /** A unit that isn't one of the format's. */
    UNIT,

    /** An amount that isn't a number above zero, or a range whose low end is above its high end. */
    QUANTITY,

    /** An aisle that isn't one of the app's. */
    AISLE,

    /** `buy` without a name. */
    BUY,

    /** An ingredient or step that is neither text nor an object with text: it couldn't be kept. */
    UNREADABLE,
}

/**
 * One thing a recipe's JSON got wrong, for review: the [line] it was on, as far as it could be read, and what was
 * written ([value], "glug"). The line itself is kept, with that part left to the rules.
 */
@Serializable
data class FormatProblem(val kind: FormatProblemKind, val line: String? = null, val value: String? = null)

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
    /** What it makes in parts, 24 and "cookies" (recipe format 2). */
    val yieldAmount: Double? = null,
    val yieldLabel: String? = null,
    /** How the source wrote its amounts (recipe format 2): US or METRIC. */
    val unitSystem: UnitSystem? = null,
    val prepMin: Int? = null,
    val cookMin: Int? = null,
    val totalMin: Int? = null,
    val cuisine: String? = null,
    val keywords: List<String> = emptyList(),
    /** The source's own course or category ("Dessert", "Main course"), kept as course tags: a hint for the Library's groups (LIB-12). */
    val categories: List<String> = emptyList(),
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
    /** The recipe's own video (Phase 8.15): found on its page, given by the post itself, or in recipe JSON. */
    val videoUrl: String? = null,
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
    /** The cookbook this came from and its page, "12" or "14–15" (IMP-8): such a recipe is personal-only. */
    val cookbookTitle: String? = null,
    val cookbookPage: String? = null,
    /** Set for a recipe an AI wrote (DSC-4): saved as [Origin.AI_GENERATED]. Null: from its source, as before. */
    val origin: Origin? = null,
    /** The meal targets and time it was written for, for review's check (DSC-4). */
    val aim: RecipeAim? = null,
    /** The language an AI was asked to write in, a BCP-47 tag ("pt-BR"); saved as the recipe's. */
    val language: String? = null,
    /** What "Make it fit" or Adapt changed, one line each ("200 g ricotta → 250 g part-skim ricotta"). */
    val changes: List<String> = emptyList(),
    /** For an adapted recipe (DSC-5): the recipe it was adapted from, saved as its parent, and that recipe's title then. */
    val parentRecipeId: String? = null,
    val parentTitle: String? = null,
    /** What Adapt was asked to do. */
    val adaptGoal: AdaptGoal? = null,
    /** The file's picture for this recipe couldn't be read (Phase 8.8): review says so, and one can be added there. */
    val pictureFailed: Boolean = false,
    /** Its picture is to be chosen from a PDF kept for it (Phase 8.11): review offers that PDF's pictures. */
    val pdfPicture: PdfPictureRef? = null,
    /** What its JSON got wrong (recipe format 2): review lists them. Nothing was dropped. */
    val formatProblems: List<FormatProblem> = emptyList(),
) {
    /** Enough to cook from. */
    val isRecipe: Boolean get() = !title.isNullOrBlank() && ingredients.isNotEmpty() && steps.isNotEmpty()
}

/**
 * A PDF kept in app storage while a recipe's picture is chosen from it (Phase 8.11): [source] names the copy, [page]
 * is the file's page, counted from 1, where the recipe's picture should be.
 */
@Serializable
data class PdfPictureRef(val source: String, val page: Int)

/**
 * Why a recipe from a file goes to review rather than straight into the Library (Phase 8.8). Shown on the file's
 * checklist; never stored.
 */
enum class ReviewNeed {
    /** No title, no ingredients or no steps: it couldn't be read as a whole recipe. */
    INCOMPLETE,

    /** Ingredient lines with no amount, other than "to taste", a pinch or optional. */
    NO_AMOUNT,

    /** It doesn't say how many servings it makes. */
    NO_SERVINGS,

    /** Already in the Library (IMP-10). */
    DUPLICATE,

    /** Its picture couldn't be read. */
    PICTURE,

    /** Its page of the PDF has no clear picture (Phase 8.11): one is chosen in review. */
    CHOOSE_PICTURE,

    /** Ingredient lines the rules couldn't split with confidence (Phase 8.17). */
    UNCLEAR_LINES,

    /** Its JSON has parts that don't follow the format (Phase 8.17): review lists them. */
    FORMAT,
}

/** Stored by enum name, so never rename an entry; add new ones at the end. */
enum class ImportKind {
    URL,
    TEXT,
    PDF,

    /** Photos of a cookbook's pages (IMP-8, Phase 5.4), kept in app storage until the recipes from them are done. */
    IMAGE,

    /** A recipe an AI writes from a request or an idea (DSC-4, Phase 6.2): [ImportJob.input] is the request. */
    WRITE,

    /** A recipe an AI adapts (DSC-5, Phase 6.3): [ImportJob.input] is the original's title. */
    ADAPT,

    /**
     * Pictures downloaded from their links after a recipe file's Add (Phase 8.10): [ImportJob.input] holds the
     * [PictureFetch]es as JSON, and [ImportJob.pictures] reads them.
     */
    PICTURES,

    /**
     * Retired (owner, 2026-11-10): beta 7 and 8's "Find videos for my recipes". Kept because kinds are stored by
     * name; a row of it is discarded at the next run.
     */
    VIDEOS,
    ;

    /** A cookbook whose pages Forkbook reads on the phone. */
    val isBook: Boolean get() = this == PDF || this == IMAGE
}

/** Stored by enum name, so never rename an entry; add new ones at the end. */
enum class ImportStatus { QUEUED, FETCHING, WAITING_NETWORK, NEEDS_INPUT, READY_FOR_REVIEW, SAVED, FAILED, DISCARDED, WAITING_AI_QUOTA, CANDIDATES_READY }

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

    /** The PDF is locked with a password. */
    PDF_LOCKED,

    /** The PDF couldn't be opened, or no text could be read on its pages, not even by text recognition. */
    PDF_UNREADABLE,

    /** The PDF is bigger than Forkbook reads ([CookbookLimits]). */
    PDF_TOO_LARGE,

    /** No page photo could be opened, or no words were found on them. */
    PHOTOS_UNREADABLE,

    /** Some of the pictures of recipes just added couldn't be downloaded (Phase 8.10). */
    PICTURES_FAILED,
}

/** Where a picture's download is. Stored by enum name; add new ones at the end. */
@Serializable
enum class PictureState { WAITING, DONE, FAILED }

/**
 * One picture to download from its [url] for a recipe just added from a file (Phase 8.10): for [recipeId] in the
 * Library, or for [importId], waiting in Imports for review. [title] is the recipe's, for the card's list.
 */
@Serializable
data class PictureFetch(
    val url: String,
    val title: String,
    val recipeId: String? = null,
    val importId: String? = null,
    val state: PictureState = PictureState.WAITING,
)

/** How much of a PDF Forkbook takes on. */
object CookbookLimits {
    const val MAX_BYTES = 200L * 1024 * 1024
    const val MAX_PAGES = 1_000

    /** Page photos in one import: a recipe can run over a few pages (owner, 2026-11-02). */
    const val MAX_PHOTOS = 10
}

/**
 * A recipe found in a cookbook, as its checklist shows it (IMP-8). Its text is kept in a file beside the queue, not in
 * the database row, since a whole book's worth would be too big for one. [childId]: the import made for it.
 */
@Serializable
data class CookbookCandidate(
    val title: String,
    val firstPage: Int? = null,
    val lastPage: Int? = null,
    val sure: Boolean = true,
    val childId: String? = null,
) {
    /** "12", or "14–15" when it runs onto the next page. Digits and a dash read the same in every language. */
    val pages: String? get() = firstPage?.let { first -> if (lastPage != null && lastPage != first) "$first–$lastPage" else "$first" }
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

    /** A recipe written from a request or an idea (DSC-4). */
    WRITE,

    /** "Make it fit": the draft again, changed to meet its meal targets (DSC-4). */
    FIT,

    /** "Adapt…": a saved recipe, changed toward the goal the user picked (DSC-5). */
    ADAPT,
}

/** What "Adapt…" can ask for (DSC-5). Stored by enum name in a draft's JSON, so never rename an entry; add new ones at the end. */
@Serializable
enum class AdaptPreset { LIGHTER, HIGHER_PROTEIN, FEWER_CARBS, VEGETARIAN, USE_WHAT_I_HAVE, CALORIE_TARGET, OWN_WORDS }

/**
 * One Adapt request. [words]: what the user has, for [AdaptPreset.USE_WHAT_I_HAVE], or their own words, for
 * [AdaptPreset.OWN_WORDS]. A calorie target travels in the draft's [RecipeAim], like any meal target.
 */
@Serializable
data class AdaptGoal(val preset: AdaptPreset, val words: String? = null)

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
    /** The recipes a cookbook holds, once found (IMP-8). */
    val candidates: List<CookbookCandidate> = emptyList(),
    /** The cookbook this recipe was found in. */
    val parentJobId: String? = null,
    /** A cookbook's title: the PDF's name until the user changes it. */
    val bookTitle: String? = null,
    val pagesRead: Int = 0,
    val pageCount: Int? = null,
    /** For [ImportKind.PICTURES]: each picture and where its download is. */
    val pictures: List<PictureFetch> = emptyList(),
) {
    /** A PDF or page photos still being read. */
    val readingBook: Boolean get() = kind.isBook && candidates.isEmpty() && draft == null && aiStep == null


    /** The run's start, for an entry older than the field. */
    val runStart: Long get() = runStartedAt ?: createdAt
}
