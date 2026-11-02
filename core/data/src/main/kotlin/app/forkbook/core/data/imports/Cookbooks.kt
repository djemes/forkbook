package app.forkbook.core.data.imports

import android.content.Context
import app.forkbook.core.importer.BookPage
import app.forkbook.core.importer.CookbookSegmenter
import app.forkbook.core.importer.FoundRecipe
import app.forkbook.core.importer.TextRecipe
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.CookbookLimits
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.SourcePlatform
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/** What reading some of a PDF's pages came to (IMP-8). */
sealed interface BookRead {
    /** [texts] for the pages asked for, of [pageCount] in all. */
    data class Pages(val pageCount: Int, val texts: List<String>) : BookRead

    data object Locked : BookRead

    data object Unreadable : BookRead

    data object TooLarge : BookRead
}

/** Reads a PDF's pages on the phone: [AndroidCookbookReader] in the app, a stand-in in tests. */
fun interface CookbookReader {
    /** Up to [max] pages from page [from], counted from 0. */
    suspend fun read(file: File, from: Int, max: Int): BookRead
}

/**
 * A cookbook's files beside the queue, in app storage: the PDF until its pages are read (a shared file's permission
 * doesn't last), the pages' text, and each found recipe's text. A whole book's text is too big for a database row.
 */
@Singleton
class CookbookFiles @Inject constructor(@ApplicationContext context: Context) {
    private val root = File(context.filesDir, "cookbooks")

    private fun dir(id: String) = File(root, id).apply { mkdirs() }

    fun pdf(id: String) = File(dir(id), PDF)

    /** Copies [input] into app storage. False when it's bigger than [CookbookLimits.MAX_BYTES], and then nothing is kept. */
    suspend fun savePdf(id: String, input: InputStream): Boolean = withContext(Dispatchers.IO) {
        val file = pdf(id)
        var size = 0L
        val fits = input.use { from ->
            file.outputStream().use { to ->
                val buffer = ByteArray(BUFFER)
                while (true) {
                    val n = from.read(buffer)
                    if (n < 0) break
                    size += n
                    if (size > CookbookLimits.MAX_BYTES) return@use false
                    to.write(buffer, 0, n)
                }
                true
            }
        }
        if (!fits) file.delete()
        fits
    }

    /** Pages are kept as they're read, so a long book picks up where it stopped. */
    suspend fun appendPages(id: String, texts: List<String>, first: Boolean) = withContext(Dispatchers.IO) {
        val file = File(dir(id), PAGES)
        val body = texts.joinToString(PAGE_BREAK) { it.replace(PAGE_BREAK, " ") }
        if (first) file.writeText(body) else file.appendText(PAGE_BREAK + body)
    }

    suspend fun pages(id: String): List<BookPage> = withContext(Dispatchers.IO) {
        val file = File(dir(id), PAGES)
        if (!file.exists()) return@withContext emptyList()
        file.readText().split(PAGE_BREAK).mapIndexed { i, text -> BookPage(i + 1, text) }
    }

    suspend fun saveRecipes(id: String, texts: List<String>) = withContext(Dispatchers.IO) {
        File(dir(id), RECIPES).writeText(Json.encodeToString(TEXTS, texts))
    }

    suspend fun recipes(id: String): List<String> = withContext(Dispatchers.IO) {
        val file = File(dir(id), RECIPES)
        if (!file.exists()) return@withContext emptyList()
        try {
            Json.decodeFromString(TEXTS, file.readText())
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
    }

    suspend fun deletePdf(id: String) = withContext(Dispatchers.IO) { File(File(root, id), PDF).delete() }

    /** Nothing of the cookbook stays. */
    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        try {
            File(root, id).deleteRecursively()
        } catch (_: IOException) {
            false
        }
    }

    private companion object {
        const val PDF = "book.pdf"
        const val PAGES = "pages.txt"
        const val RECIPES = "recipes.json"
        const val PAGE_BREAK = "\u000C"
        const val BUFFER = 64 * 1024
        val TEXTS = ListSerializer(String.serializer())
    }
}

/** What a cookbook's text comes to, by rules (planning/ARCHITECTURE.md §5). */
object Cookbooks {
    /** As much as a pasted text an AI reads: a book with no recipe found isn't sent whole. */
    const val MAX_AI_CHARS = 12_000

    /** Pages read in one go: short runs keep the progress on the card moving, and a long book resumable. */
    const val PAGES_PER_RUN = 10

    /** Two or more recipes make a checklist; fewer are read as one recipe. */
    const val CHECKLIST_FROM = 2

    fun split(pages: List<BookPage>): List<FoundRecipe> = CookbookSegmenter.split(pages)

    fun split(text: String): List<FoundRecipe> = CookbookSegmenter.split(text)

    /** The name of a picked file without its ending, for the cookbook's title. */
    fun titleFromFileName(name: String?): String? = name?.substringBeforeLast('.')?.replace('_', ' ')?.trim()?.ifBlank { null }

    /** What's known about a recipe from a cookbook before it's read: the book, the page, the title found. */
    fun base(book: String?, recipe: FoundRecipe?, platform: SourcePlatform, text: String) = RecipeDraft(
        title = recipe?.title ?: TextRecipe.firstLine(text),
        cookbookTitle = book,
        cookbookPage = recipe?.let { pages(it) },
        platform = platform,
        notes = text.trim().takeIf { it.length <= MAX_AI_CHARS },
    )

    fun pages(recipe: FoundRecipe): String? = recipe.firstPage?.let { first ->
        if (recipe.lastPage != null && recipe.lastPage != first) "$first–${recipe.lastPage}" else "$first"
    }

    /**
     * One recipe's text: the rules' reading when they can (no AI, CLAUDE.md rule 3), else an AI's when one is set up.
     * Without one, [ImportPipeline.fallback] sends [base], words and all, to review.
     */
    fun read(text: String, base: RecipeDraft): ImportOutcome {
        val found = TextRecipe.read(text, base.title)
        return when {
            found != null -> ImportOutcome.Ready(
                base.copy(
                    title = found.title ?: base.title,
                    servings = found.servings,
                    prepMin = found.prepMin,
                    cookMin = found.cookMin,
                    totalMin = found.totalMin,
                    ingredients = found.ingredients,
                    steps = found.steps,
                    notes = null,
                ),
            )
            text.length <= MAX_AI_CHARS -> ImportOutcome.NeedsAi(AiStep.PARSE_TEXT, text, base)
            else -> ImportOutcome.Failed(ImportProblem.NO_RECIPE)
        }
    }
}
