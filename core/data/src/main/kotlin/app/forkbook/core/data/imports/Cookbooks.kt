package app.forkbook.core.data.imports

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import app.forkbook.core.domain.ImageSizing
import app.forkbook.core.importer.BookPage
import app.forkbook.core.importer.CookbookSegmenter
import app.forkbook.core.importer.FoundRecipe
import app.forkbook.core.importer.RecipeJson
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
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

/** Reads a cookbook on the phone: [AndroidCookbookReader] in the app, a stand-in in tests. */
fun interface CookbookReader {
    /** Up to [max] pages from page [from], counted from 0. */
    suspend fun read(file: File, from: Int, max: Int): BookRead

    /** A page photo's words, by on-device text recognition; empty when it has none. */
    suspend fun readPhoto(file: File): String = ""
}

/**
 * A cookbook's files beside the queue, in app storage: the PDF until its pages are read (a shared file's permission
 * doesn't last), page photos until the recipes from them are saved or discarded (the review shows them), the pages'
 * text, and each found recipe's text. A whole book's text is too big for a database row.
 */
@Singleton
@Suppress("TooManyFunctions") // One function per file a cookbook keeps, for a PDF and for photos.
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

    /** The page photo at [index], counted from 0. */
    fun photo(id: String, index: Int) = File(dir(id), "$PHOTO_PREFIX$index$PHOTO_SUFFIX")

    /** A cookbook's page photos in the order they were taken; none for a PDF. */
    suspend fun photos(id: String): List<File> = withContext(Dispatchers.IO) {
        File(root, id).listFiles().orEmpty()
            .filter { it.name.startsWith(PHOTO_PREFIX) && it.name.endsWith(PHOTO_SUFFIX) }
            .mapNotNull { f -> f.name.removePrefix(PHOTO_PREFIX).removeSuffix(PHOTO_SUFFIX).toIntOrNull()?.let { it to f } }
            .sortedBy { it.first }
            .map { it.second }
    }

    /**
     * A page photo, decoded and stored again (IMP-8): upright (ImageDecoder applies the EXIF orientation), its long edge
     * at most [Cookbooks.PHOTO_EDGE], and as a new JPEG with no EXIF at all, so no location or camera data is kept.
     * False when it isn't a picture Android can read, or is bigger than [Cookbooks.MAX_PHOTO_BYTES].
     */
    suspend fun savePhoto(id: String, index: Int, input: InputStream): Boolean = withContext(Dispatchers.IO) {
        val bytes = input.use { readLimited(it, Cookbooks.MAX_PHOTO_BYTES) } ?: return@withContext false
        val bitmap = try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                val (w, h) = ImageSizing.fit(info.size.width, info.size.height, Cookbooks.PHOTO_EDGE)
                decoder.setTargetSize(w, h)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (_: IOException) {
            return@withContext false
        } catch (_: IllegalArgumentException) {
            return@withContext false
        }
        try {
            val file = photo(id, index)
            val tmp = File(file.parentFile, file.name + ".tmp")
            val written = tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, PHOTO_QUALITY, it) }
            written && tmp.renameTo(file)
        } finally {
            bitmap.recycle()
        }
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

    /**
     * Every folder kept here: one per cookbook import, named by its job, and one per PDF kept for choosing pictures
     * (Phase 8.11), named by its [app.forkbook.core.model.PdfPictureRef.source].
     */
    suspend fun ids(): List<String> = withContext(Dispatchers.IO) { root.listFiles().orEmpty().filter { it.isDirectory }.map { it.name } }

    /**
     * A PDF a recipe file's pictures come from, moved here from where the checklist kept it, under a new name for
     * [app.forkbook.core.model.PdfPictureRef]. Null when it couldn't be kept.
     */
    suspend fun keepPictureSource(pdf: File): String? = withContext(Dispatchers.IO) {
        val id = java.util.UUID.randomUUID().toString()
        val target = pdf(id)
        try {
            if (!pdf.renameTo(target)) pdf.copyTo(target, overwrite = true)
            id
        } catch (_: IOException) {
            File(root, id).deleteRecursively()
            null
        }
    }

    /** The PDF kept as [id] by [keepPictureSource], if it's still here. */
    fun pictureSource(id: String): File? = id.takeIf { SOURCE_ID.matches(it) }?.let { File(File(root, it), PDF) }?.takeIf { it.isFile }

    /** Nothing of the cookbook stays. */
    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        try {
            File(root, id).deleteRecursively()
        } catch (_: IOException) {
            false
        }
    }

    private fun readLimited(input: InputStream, max: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(BUFFER)
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            out.write(chunk, 0, n)
            if (out.size() > max) return null
        }
        return out.toByteArray()
    }

    private companion object {
        const val PHOTO_PREFIX = "photo-"
        const val PHOTO_SUFFIX = ".jpg"
        const val PHOTO_QUALITY = 90
        const val PDF = "book.pdf"
        const val PAGES = "pages.txt"
        const val RECIPES = "recipes.json"
        const val PAGE_BREAK = "\u000C"
        const val BUFFER = 64 * 1024
        val TEXTS = ListSerializer(String.serializer())
        val SOURCE_ID = Regex("^[0-9a-f-]{36}$")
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

    /** A page photo's long edge as stored: small print stays readable for text recognition, in a bitmap of about 28 MB. */
    const val PHOTO_EDGE = 3072

    /** Phone photos are a few MB; past this one isn't read into memory at all (Forkcast's `PhotoStore`). */
    const val MAX_PHOTO_BYTES = 40 * 1024 * 1024

    fun split(pages: List<BookPage>): List<FoundRecipe> = CookbookSegmenter.split(pages)

    fun split(text: String): List<FoundRecipe> = CookbookSegmenter.split(text)

    /** The name of a picked file without its ending, for the cookbook's title. */
    fun titleFromFileName(name: String?): String? = name?.substringBeforeLast('.')?.replace('_', ' ')?.trim()?.ifBlank { null }

    /** What's known about a recipe from a cookbook before it's read: the book, the page, the title found. */
    fun base(book: String?, recipe: FoundRecipe?, platform: SourcePlatform, text: String) = RecipeDraft(
        title = recipe?.title ?: TextRecipe.firstLine(text),
        cookbookTitle = book,
        // A photo's number is the order it was taken in, not the book's page.
        cookbookPage = recipe?.takeIf { platform != SourcePlatform.PHOTO }?.let { pages(it) },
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
        // One recipe of several pasted as JSON (IMP-14): already structured, with its own origin.
        RecipeJson.read(text).firstOrNull()?.let { json ->
            return ImportOutcome.Ready(json.copy(title = json.title ?: base.title, cookbookTitle = base.cookbookTitle, platform = base.platform))
        }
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
