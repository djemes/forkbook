package app.forkbook.core.domain

import java.time.LocalDate

/**
 * A recipe file's name (IMP-14; owner, 2026-11-03): the app, the date, then the recipe's title or how many there are,
 * as `Forkbook 2026-11-03 Lentil soup.forkbook-recipes`. The label comes from the app's words, so it's in the app's
 * language.
 */
object RecipeFileName {
    const val EXTENSION = ".forkbook-recipes"

    /** What a share sheet or a picker gets: the ending has no registered type. */
    const val MIME_TYPE = "application/octet-stream"

    /** Characters a file name can't hold on Android, Windows or macOS. */
    private val NOT_IN_NAMES = Regex("""[\/:*?"<>|\p{Cntrl}]""")
    private val SPACES = Regex("""\s+""")
    private const val MAX_LABEL = 60

    fun of(date: LocalDate, label: String): String {
        val clean = label(label)
        return if (clean.isEmpty()) "Forkbook $date$EXTENSION" else "Forkbook $date $clean$EXTENSION"
    }

    /** [text] without characters a name can't hold, cut at a word near [MAX_LABEL] characters. */
    internal fun label(text: String): String {
        val clean = text.replace(NOT_IN_NAMES, " ").replace(SPACES, " ").trim().trim('.').trim()
        if (clean.length <= MAX_LABEL) return clean
        val cut = clean.take(MAX_LABEL)
        val space = cut.lastIndexOf(' ')
        return (if (space >= MAX_LABEL / 2) cut.take(space) else cut).trimEnd(' ', '.', ',', '-')
    }

    /** Whether [name] ends like a recipe file (also "… (1).forkbook-recipes" from a download). */
    fun isRecipeFile(name: String?): Boolean = name?.endsWith(EXTENSION, ignoreCase = true) == true
}
