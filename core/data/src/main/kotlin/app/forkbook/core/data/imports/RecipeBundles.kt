package app.forkbook.core.data.imports

import android.graphics.BitmapFactory
import app.forkbook.core.data.Clock
import app.forkbook.core.data.backup.BackupCrypto
import app.forkbook.core.data.backup.CoverArchive
import app.forkbook.core.data.backup.FileRecipe
import app.forkbook.core.data.backup.OpenedRecipeFile
import app.forkbook.core.data.backup.RecipeFileProblem
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ImportJobEntity
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.recipe.DraftRecipes
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.domain.RecipeRules
import app.forkbook.core.importer.DraftChecks
import app.forkbook.core.importer.ImageType
import app.forkbook.core.importer.JsonImage
import app.forkbook.core.importer.PdfPageContent
import app.forkbook.core.importer.PdfPictureChoice
import app.forkbook.core.importer.PdfPictures
import app.forkbook.core.importer.RecipeJson
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.PdfPictureRef
import app.forkbook.core.model.PictureFetch
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.ReviewNeed
import app.forkbook.core.model.SourcePlatform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One recipe from recipe JSON, waiting on its checklist. [picture]: its picture from the file, staged and checked;
 * [needs]: why it goes to review rather than straight into the Library, empty when it can go as it is; [pdfPage]: the
 * page of a PDF with its picture (Phase 8.11), taken from there once that PDF is picked.
 */
data class StagedDraft(val draft: RecipeDraft, val picture: File?, val needs: Set<ReviewNeed>, val pdfPage: Int? = null)

/** What picking the PDF with a checklist's pictures came to (Phase 8.11). */
sealed interface PdfPicked {
    /** [file] with the pictures found, [found] of them, and [toChoose] recipes whose picture is chosen in review. */
    data class Matched(val file: OpenedRecipeFile.Drafts, val found: Int, val toChoose: Int) : PdfPicked

    /** It needs a password. */
    data object Locked : PdfPicked

    /** Not a PDF, or one that can't be read. */
    data object Unreadable : PdfPicked
}

/**
 * What a checklist's "Add" did, for its snackbar and its Undo: the recipes added, the imports left for review, and the
 * Imports entry downloading their pictures, if any.
 */
data class AddedRecipes(val recipeIds: List<String>, val reviewIds: List<String>, val picturesId: String? = null) {
    val isEmpty: Boolean get() = recipeIds.isEmpty() && reviewIds.isEmpty()

    /** As one string, to hand to the page that shows the snackbar. IDs are UUIDs, so the separators can't be in them. */
    fun encode(): String = recipeIds.joinToString(",") + "|" + reviewIds.joinToString(",") + "|" + picturesId.orEmpty()

    companion object {
        fun decode(text: String?): AddedRecipes? {
            val parts = text?.split('|')?.takeIf { it.size == 2 || it.size == 3 } ?: return null
            fun ids(part: String) = part.split(',').filter { it.isNotBlank() }
            return AddedRecipes(ids(parts[0]), ids(parts[1]), parts.getOrNull(2)?.ifBlank { null }).takeUnless { it.isEmpty }
        }
    }
}

/**
 * Many recipes at once from recipe JSON (Phase 8.8): a `.json` or `.txt` file, a paste of several recipes, or a plain
 * zip of JSON files with their pictures beside them, named in each recipe's `image`. It shows the same checklist as a
 * Forkbook file. What can be added as it is goes straight into the Library; what needs a look ([ReviewNeed]) goes to
 * Imports for review. Nothing is sent anywhere, except picture links, downloaded after Add ([PictureDownloads]).
 *
 * A file is untrusted: sizes and counts are capped, a picture is known by its bytes and decoded and saved again before
 * it's kept, and no name in a zip is ever used as a path.
 */
@Singleton
@Suppress("LongParameterList") // What adding a recipe takes: its pictures, its save, its review, its duplicate check.
class RecipeBundles @Inject constructor(
    db: ForkbookDatabase,
    private val archive: CoverArchive,
    private val recipes: RecipeRepository,
    private val covers: CoverImageStore,
    private val downloads: PictureDownloads,
    private val duplicates: DuplicateFinder,
    private val discards: ImportDiscards,
    private val pdfs: PdfBooks,
    private val books: CookbookFiles,
    private val clock: Clock,
) {
    private val dao = db.importDao()

    /**
     * [file] read for its checklist, when it's recipe JSON or a zip of it; null for anything else (a Forkbook file, a
     * backup, a file that's neither), which [app.forkbook.core.data.backup.RecipeFiles] reads and names.
     */
    suspend fun open(file: File): OpenedRecipeFile? = withContext(Dispatchers.IO) {
        val head = file.inputStream().use { input -> ByteArray(HEAD).let { it.copyOf(input.read(it).coerceAtLeast(0)) } }
        when {
            BackupCrypto.isEncrypted(head) -> null
            isZip(head) -> openZip(file)
            file.length() > RecipeJson.MAX_FILE_CHARS -> null
            else -> {
                val items = RecipeJson.items(text(file.readBytes()), RecipeJson.MAX_FILE_CHARS)
                if (items.isEmpty()) null else staged(items.map { it to null })
            }
        }
    }

    /** Pasted or shared text with several recipes in it, read the same way as a file. Empty: there were none. */
    suspend fun openText(text: String): OpenedRecipeFile? = withContext(Dispatchers.IO) {
        val items = RecipeJson.items(text)
        if (items.isEmpty()) null else staged(items.map { it to null })
    }

    /** A zip with recipe JSON in it; a Forkbook file or a backup is left to their reader. */
    private suspend fun openZip(file: File): OpenedRecipeFile? = try {
        ZipFile(file).use { zip ->
            val entries = zip.entries().asSequence().take(MAX_ENTRIES + 1).toList()
            val names = entries.map { it.name }
            when {
                FORKBOOK_NAMES.any { it in names } -> null
                entries.size > MAX_ENTRIES -> OpenedRecipeFile.Rejected(RecipeFileProblem.UNREADABLE)
                else -> readZip(zip, entries.filter { !it.isDirectory && !it.name.startsWith(MAC_FOLDER) })
            }
        }
    } catch (_: IOException) {
        // A broken zip, or one with a name Android won't open ("../").
        OpenedRecipeFile.Rejected(RecipeFileProblem.UNREADABLE)
    }

    private suspend fun readZip(zip: ZipFile, entries: List<ZipEntry>): OpenedRecipeFile {
        val jsons = entries.filter { it.name.endsWith(JSON, ignoreCase = true) }.sortedBy { it.name }
        var total = 0L
        val items = jsons.flatMap { entry ->
            val bytes = zip.getInputStream(entry).use { readAtMost(it, RecipeJson.MAX_FILE_CHARS) } ?: throw IOException("too large")
            total += bytes.size
            if (total > MAX_ZIP_JSON) throw IOException("too large")
            val folder = entry.name.substringBeforeLast('/', "")
            RecipeJson.items(text(bytes), RecipeJson.MAX_FILE_CHARS).map { it to folder }
        }.take(MAX_RECIPES)
        if (items.isEmpty()) return OpenedRecipeFile.Rejected(RecipeFileProblem.EMPTY)
        val pictures = entries.filter { e -> PICTURE_ENDINGS.any { e.name.endsWith(it, ignoreCase = true) } }
        return staged(items) { name, folder -> find(pictures, name, folder)?.let { entry -> zip.getInputStream(entry).use { readAtMost(it, JsonImage.MAX_BYTES) } } }
    }

    /**
     * The checklist's rows: each recipe's picture staged and checked, and what sends it to review. [named] reads a
     * picture a recipe names, from its zip; outside one, a name finds nothing.
     */
    private suspend fun staged(
        items: List<Pair<RecipeJson.Item, String?>>,
        named: (String, String?) -> ByteArray? = { _, _ -> null },
    ): OpenedRecipeFile.Drafts {
        archive.discardStaged(CoverArchive.RECIPE_FILE_STAGING)
        val stage = archive.stage(CoverArchive.RECIPE_FILE_STAGING).apply { mkdirs() }
        val rows = mutableListOf<FileRecipe>()
        val drafts = mutableMapOf<String, StagedDraft>()
        items.forEachIndexed { i, (item, folder) ->
            val id = UUID.randomUUID().toString()
            val bytes = when (val image = item.image) {
                is JsonImage.Inline -> image.bytes
                is JsonImage.Named -> named(image.name, folder)
                else -> null
            }
            val picture = bytes?.let { stagePicture(stage, id, it) }
            val failed = item.image == JsonImage.Broken || item.image is JsonImage.Named || item.image is JsonImage.Inline
            // A file's picture that can't be had falls back to its link, downloaded after Add (Phase 8.10).
            val pictureFailed = failed && picture == null && item.draft.imageUrl == null
            val draft = item.draft.copy(platform = SourcePlatform.TEXT, pictureFailed = pictureFailed)
            val check = DraftChecks.check(draft)
            val duplicate = duplicates.find(draft)
            val needs = check.needs + listOfNotNull(ReviewNeed.DUPLICATE.takeIf { duplicate != null }, ReviewNeed.PICTURE.takeIf { pictureFailed })
            rows += FileRecipe(id, draft.title?.trim()?.ifEmpty { null } ?: "#${i + 1}", picture, duplicate, needs, check.noAmount)
            drafts[id] = StagedDraft(draft, picture, needs, item.pdfPage)
        }
        return OpenedRecipeFile.Drafts(rows, drafts)
    }

    /** How many of the checklist's recipes still wait on a picture from a PDF's page (Phase 8.11). */
    fun waitingOnPdf(file: OpenedRecipeFile.Drafts): Int = file.drafts.values.count { it.pdfPage != null && it.picture == null }

    /**
     * The PDF the recipes' `image_pdf_page` points into, picked on the checklist (Phase 8.11): each recipe still without
     * a picture takes the one on its page that stands out, with the page numbers moved when the recipes' titles show
     * they were the book's printed ones. When no picture stands out, it goes to review, where one is chosen from that
     * PDF: [OpenedRecipeFile.Drafts.pdf] keeps it until Add.
     */
    suspend fun withPdf(file: OpenedRecipeFile.Drafts, pdf: File): PdfPicked = withContext(Dispatchers.IO) {
        when (val opened = pdfs.open(pdf)) {
            PdfOpened.Locked -> PdfPicked.Locked
            PdfOpened.Unreadable -> PdfPicked.Unreadable
            is PdfOpened.Ok -> opened.book.use { book ->
                if (book.pageCount == 0) PdfPicked.Unreadable else match(file, pdf, book)
            }
        }
    }

    private fun match(file: OpenedRecipeFile.Drafts, pdf: File, book: PdfBook): PdfPicked.Matched {
        val waiting = file.recipes.mapNotNull { row ->
            file.drafts[row.id]?.takeIf { it.picture == null }?.let { staged -> staged.pdfPage?.let { Triple(row, staged, it) } }
        }
        val count = book.pageCount
        val offset = PdfPictures.offset(waiting.map { (_, staged, page) -> staged.draft.title to page }, count, book::text)
        val stage = archive.stage(CoverArchive.RECIPE_FILE_STAGING).apply { mkdirs() }
        fun content(n: Int) = if (n in 1..count) PdfPageContent(n, book.pictures(n), "") else null
        var found = 0
        val rows = file.recipes.associateBy { it.id }.toMutableMap()
        val drafts = file.drafts.toMutableMap()
        for ((row, staged, given) in waiting) {
            val page = given + offset
            val here = content(page)
            val choice = here?.let { PdfPictures.choose(it, content(page - 1), content(page + 1)) }
            val picture = (choice as? PdfPictureChoice.Found)?.let { book.picture(page, it.picture) }?.let { stagePicture(stage, row.id, it) }
            val updated = if (picture != null) {
                found++
                staged.copy(draft = staged.draft.copy(pictureFailed = false, pdfPicture = null), picture = picture, needs = staged.needs - PICTURE_NEEDS)
            } else {
                // The source is named at Add, when the PDF is kept for review.
                val ref = PdfPictureRef(source = "", page = page.coerceIn(1, count))
                staged.copy(draft = staged.draft.copy(pictureFailed = false, pdfPicture = ref), needs = staged.needs - ReviewNeed.PICTURE + ReviewNeed.CHOOSE_PICTURE)
            }
            drafts[row.id] = updated
            rows[row.id] = row.copy(cover = updated.picture, needs = updated.needs)
        }
        val matched = OpenedRecipeFile.Drafts(file.recipes.map { rows.getValue(it.id) }, drafts, pdf)
        return PdfPicked.Matched(matched, found, waiting.size - found)
    }

    /** A picture kept for the checklist, if it's a JPEG, PNG or WebP that Android can read. */
    private fun stagePicture(stage: File, id: String, bytes: ByteArray): File? {
        if (bytes.size > JsonImage.MAX_BYTES || ImageType.of(bytes) == null) return null
        val file = File(stage, "$id$PICTURE")
        file.writeBytes(bytes)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) return file
        file.delete()
        return null
    }

    /**
     * "Add N recipes": the picked recipes, in the file's order. Each one with nothing to look at is saved, with its
     * picture saved again from the file; the rest wait in Imports for review. Pictures with only a link are downloaded
     * afterwards, in the background, by one Imports entry ([PictureDownloads]).
     */
    suspend fun add(file: OpenedRecipeFile.Drafts, picked: Set<String>): AddedRecipes {
        val chosen = file.recipes.filter { it.id in picked }.mapNotNull { row -> file.drafts[row.id]?.let { row.id to it } }
        val now = clock.now()
        val added = mutableListOf<String>()
        val review = mutableListOf<String>()
        val links = mutableListOf<PictureFetch>()
        // The PDF's pictures to choose from in review, kept once for every recipe that needs it.
        var source: String? = null
        suspend fun kept(): String? = source ?: file.pdf?.let { books.keepPictureSource(it) }?.also { source = it }
        chosen.forEachIndexed { i, (id, staged) ->
            val stored = staged.picture?.let { savedCover(it) }
            val lost = staged.picture != null && stored == null
            val pdf = staged.draft.pdfPicture?.takeIf { stored == null }?.let { ref -> kept()?.let { ref.copy(source = it) } }
            // A PDF that couldn't be kept leaves review saying the picture couldn't be had.
            val noPdf = staged.draft.pdfPicture != null && stored == null && pdf == null
            val draft = staged.draft.copy(coverPath = stored, pictureFailed = staged.draft.pictureFailed || lost || noPdf, pdfPicture = pdf)
            val recipe = DraftRecipes.toRecipe(draft) { it }.takeIf { staged.needs.isEmpty() && !lost && RecipeRules.problems(it).isEmpty() }
            val saved = recipe?.let { recipes.save(it) }
            val link = draft.imageUrl.takeIf { stored == null }
            val title = draft.title?.trim()?.ifEmpty { null } ?: file.recipes.first { it.id == id }.title
            if (saved != null) {
                added += saved.id
                link?.let { links += PictureFetch(it, title, recipeId = saved.id) }
            } else {
                val job = ImportJobEntity(
                    id = id,
                    createdAt = now + i,
                    kind = ImportKind.TEXT,
                    input = draft.title.orEmpty(),
                    platform = SourcePlatform.TEXT,
                    status = ImportStatus.READY_FOR_REVIEW,
                    draftJson = encode(draft),
                    runStartedAt = now,
                )
                dao.upsert(job)
                review += job.id
                link?.let { links += PictureFetch(it, title, importId = job.id) }
            }
        }
        return AddedRecipes(added, review, downloads.queue(links))
    }

    /**
     * Undo on the snackbar: the recipes go from the Library and the imports from Imports, with their pictures, and the
     * downloads stop.
     */
    suspend fun undo(added: AddedRecipes) {
        (added.reviewIds + listOfNotNull(added.picturesId)).forEach { id ->
            discards.discard(id)
            discards.forget(id)
        }
        added.recipeIds.forEach { id -> recipes.delete(id)?.let { recipes.forget(it) } }
    }

    private suspend fun savedCover(file: File): String? = try {
        covers.importBytes(withContext(Dispatchers.IO) { file.readBytes() })
    } catch (e: CancellationException) {
        throw e
    } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
        // ImageDecoder throws several kinds for a picture it can't read; the recipe goes to review without it.
        null
    }

    private companion object {
        const val HEAD = 16
        const val JSON = ".json"
        const val PICTURE = ".img"
        const val MAC_FOLDER = "__MACOSX/"
        val PICTURE_NEEDS = setOf(ReviewNeed.PICTURE, ReviewNeed.CHOOSE_PICTURE)
        val FORKBOOK_NAMES = setOf("manifest.json", "forkbook.json")
        val PICTURE_ENDINGS = listOf(".jpg", ".jpeg", ".png", ".webp")
        const val MAX_ENTRIES = 5_000
        const val MAX_RECIPES = 500
        const val MAX_ZIP_JSON = 64L * 1024 * 1024

        /** The byte-order mark some editors put first; written by code point so it shows in the source. */
        val BOM = Char(0xFEFF).toString()

        fun isZip(head: ByteArray): Boolean = head.size >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() && head[2] == 3.toByte() && head[3] == 4.toByte()

        fun text(bytes: ByteArray): String = bytes.decodeToString().removePrefix(BOM)

        /** A picture a recipe names: the same path, then beside its JSON, then the only file with that name anywhere. */
        fun find(pictures: List<ZipEntry>, name: String, folder: String?): ZipEntry? {
            val wanted = name.trim().removePrefix("./").replace('\\', '/')
            pictures.firstOrNull { it.name == wanted }?.let { return it }
            if (!folder.isNullOrEmpty()) pictures.firstOrNull { it.name == "$folder/$wanted" }?.let { return it }
            val base = wanted.substringAfterLast('/')
            return pictures.filter { it.name.substringAfterLast('/').equals(base, ignoreCase = true) }.singleOrNull()
        }

        /** Stops as soon as [max] is passed, so a crafted entry can't fill the phone's memory. */
        fun readAtMost(input: InputStream, max: Int): ByteArray? {
            val out = ByteArrayOutputStream()
            val chunk = ByteArray(CHUNK)
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                out.write(chunk, 0, n)
                if (out.size() > max) return null
            }
            return out.toByteArray()
        }

        const val CHUNK = 64 * 1024
    }
}
