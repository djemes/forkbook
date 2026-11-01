package app.forkbook.core.importer

import app.forkbook.core.domain.ingredient.IngredientNames
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.SourcePlatform

/**
 * When a failed fetch tries again, Forkcast's `EstimatePolicy`: each run schedules its own next try with a time the
 * screen can show, never WorkManager's hidden backoff. Time spent offline doesn't count.
 */
object ImportPolicy {
    const val MAX_TRIES = 3

    fun backoffMs(tries: Int): Long = when (tries) {
        1 -> SHORT_MS
        2 -> MEDIUM_MS
        else -> LONG_MS
    }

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
