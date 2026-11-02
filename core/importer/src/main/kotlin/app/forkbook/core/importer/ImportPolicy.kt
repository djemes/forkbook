package app.forkbook.core.importer

import app.forkbook.core.domain.ingredient.IngredientNames
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.SourcePlatform

/**
 * When an import tries again and when it gives up: Forkcast's `EstimatePolicy`, so an import never sits in limbo. Each
 * run schedules its own next try with a time the screen can show, never WorkManager's hidden backoff.
 *
 * - Unreachable, or an AI service slow or busy: up to [MAX_TRIES] tries, [backoffMs] apart (or the service's own
 *   delay), within [TRANSIENT_CAP_MS] of the run's start; then Failed.
 * - Offline, or every AI service at its daily limit: waits, saying until when, and gives up after [HARD_CAP_MS].
 */
object ImportPolicy {
    const val MAX_TRIES = 3
    const val TRANSIENT_CAP_MS = 15 * 60_000L
    const val HARD_CAP_MS = 25 * 60 * 60_000L

    /** A limit wait longer than this is a daily limit, not a busy minute. */
    const val SHORT_WAIT_MS = 10 * 60_000L

    /** Keep the newest requests only, so the row stays small. */
    const val MAX_ATTEMPT_RECORDS = 30

    /**
     * A cookbook's recipes go to an AI one at a time, at least this far apart: 15 a minute, under the free tiers'
     * per-minute limits. Daily limits are the chain's to handle, as for any import. VERIFY against Gemini's free-tier
     * numbers for the set-up models (planning/TECHNICAL_DECISIONS.md O4).
     */
    const val BATCH_PACE_MS = 4_000L

    /** 30 s, 2 min, 5 min after the 1st, 2nd and 3rd try. */
    fun backoffMs(tries: Int): Long = when (tries) {
        0, 1 -> SHORT_MS
        2 -> MEDIUM_MS
        else -> LONG_MS
    }

    /** Whether another automatic try fits: under [MAX_TRIES] and inside [TRANSIENT_CAP_MS]. */
    fun canRetryTransient(tries: Int, runStartMs: Long, nowMs: Long): Boolean = tries < MAX_TRIES && nowMs - runStartMs < TRANSIENT_CAP_MS

    fun pastHardCap(runStartMs: Long, atMs: Long): Boolean = atMs - runStartMs > HARD_CAP_MS

    private const val SHORT_MS = 30_000L
    private const val MEDIUM_MS = 2 * 60_000L
    private const val LONG_MS = 5 * 60_000L
}

/** What a social post's text holds, by rules. */
object PostText {

    private val INSTAGRAM_LEAD = Regex("""^.*?\b(?:on\s+[^:]{3,40}|no\s+Instagram|on\s+Instagram)\s*:\s*[“"]""", RegexOption.DOT_MATCHES_ALL)
    private val NON_CAPTION = Regex("""(?i)^(?:log in|login|sign up|see (?:instagram )?photos and videos|instagram)\b""")

    /** The caption inside Instagram's preview text ("120 likes - ana on March 3: “Caption”"), or null when it's hidden. */
    fun instagramCaption(preview: String?): String? {
        val text = preview?.trim().orEmpty()
        if (text.isEmpty() || NON_CAPTION.containsMatchIn(text)) return null
        return INSTAGRAM_LEAD.replace(text, "").trim().trimEnd('"', '”', '.').trim().ifEmpty { null }
    }

    /** Web links worth following: not back to the platforms, which have no recipe page of their own. */
    fun recipeLinks(text: String): List<String> =
        TextLinks.find(text).filter { SourceClassifier.classify(it) == SourcePlatform.WEB }.filterNot(::isProfileLink)

    private fun isProfileLink(url: String): Boolean = LINK_HUBS.any { url.contains(it, ignoreCase = true) }

    private val LINK_HUBS = listOf("linktr.ee", "linkin.bio", "beacons.ai", "bit.ly/m/")
}

/** "You already have this" (IMP-10). */
object Duplicates {

    private const val SAME_INGREDIENTS = 0.7

    /** Links to one page, whatever the tracking or the ending slash. */
    fun sameLink(a: String?, b: String?): Boolean = a != null && b != null && linkKey(a) == linkKey(b)

    fun linkKey(url: String): String =
        url.trim().lowercase().substringBefore('#').substringBefore('?').removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')

    /** The same title and mostly the same food. */
    fun sameRecipe(titleA: String, linesA: List<String>, titleB: String, linesB: List<String>): Boolean {
        if (normalized(titleA) != normalized(titleB)) return false
        val a = linesA.flatMap(IngredientNames::searchWords).toSet()
        val b = linesB.flatMap(IngredientNames::searchWords).toSet()
        if (a.isEmpty() || b.isEmpty()) return false
        return a.intersect(b).size.toDouble() / minOf(a.size, b.size) >= SAME_INGREDIENTS
    }

    fun ingredientTexts(lines: List<DraftIngredient>): List<String> = lines.map { it.text }

    private fun normalized(title: String): String = title.lowercase().filter { it.isLetterOrDigit() }
}
