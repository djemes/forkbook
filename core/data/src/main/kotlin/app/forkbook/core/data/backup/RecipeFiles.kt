package app.forkbook.core.data.backup

import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.RecipeTagEntity
import app.forkbook.core.data.db.TagEntity
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.imports.DuplicateFinder
import app.forkbook.core.data.imports.RecipeBundles
import app.forkbook.core.data.imports.StagedDraft
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.recipe.newRecipeId
import app.forkbook.core.data.recipe.toEntity
import app.forkbook.core.data.recipe.toModel
import app.forkbook.core.domain.RecipeRules
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.ReviewNeed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/** Readable facts about a `.forkbook-recipes` file, first in its zip, like a backup's [BackupManifest]. */
@Serializable
data class RecipeFileManifest(
    val format: String = FORMAT,
    val formatVersion: Int = FORMAT_VERSION,
    val appVersion: String,
    /** The JSON's [ForkbookExport.schemaVersion]. */
    val schemaVersion: Int,
    /** ISO-8601 instant. */
    val createdAt: String,
    val recipes: Int = 0,
    val covers: Int = 0,
) {
    companion object {
        const val FORMAT = "forkbook-recipes"

        /**
         * v1 is the first (Phase 8.4); v2 is recipe format 2 (Phase 8.17). Each version reads its own and the one
         * before it (rule 15), except v1, whose recipes are the betas' (the clean break, owner 2026-11-10).
         */
        const val FORMAT_VERSION = 2
    }
}

/**
 * Why a file can't be opened as recipes. Each has its own words and Help entry. [OLDER_TEMPLATE]: recipe JSON an older
 * AI template asked for (Phase 8.17). [OLDER_VERSION]: a recipe file from before recipe format 2.
 */
enum class RecipeFileProblem { UNREADABLE, IS_BACKUP, NEWER_VERSION, EMPTY, OLDER_TEMPLATE, OLDER_VERSION }

/**
 * One recipe in an opened file, for its checklist. [duplicateOf] is the recipe already in this Library (IMP-10).
 * [needs]: why a recipe from recipe JSON goes to review when added (Phase 8.8), with [noAmount] lines that have no
 * amount; a Forkbook file's recipes need none.
 */
data class FileRecipe(
    val id: String,
    val title: String,
    val cover: File?,
    val duplicateOf: String?,
    val needs: Set<ReviewNeed> = emptySet(),
    val noAmount: Int = 0,
    /** Lines the rules couldn't split with confidence (Phase 8.17). */
    val unclear: Int = 0,
)

sealed interface OpenedRecipeFile {
    /** The checklist's rows. */
    val recipes: List<FileRecipe>

    /** [export] holds only what [RecipeFiles.add] takes from it: recipes and the rows and foods they use. */
    data class Ok(override val recipes: List<FileRecipe>, val export: ForkbookExport) : OpenedRecipeFile

    /**
     * Recipe JSON, or a zip of it with pictures (Phase 8.8): [RecipeBundles.add] takes it from here, by row. [pdf]: the
     * PDF picked for its pictures (Phase 8.11), kept for review when a recipe's picture is still to be chosen.
     */
    data class Drafts(override val recipes: List<FileRecipe>, val drafts: Map<String, StagedDraft>, val pdf: File? = null) : OpenedRecipeFile {
        /** Recipes still waiting on a picture from a PDF's page (Phase 8.11). */
        val waitingOnPdf: Int get() = drafts.values.count { it.pdfPage != null && it.picture == null }
    }

    data class Rejected(val problem: RecipeFileProblem) : OpenedRecipeFile {
        override val recipes: List<FileRecipe> get() = emptyList()
    }
}

/**
 * Recipe files (IMP-14, planning/ARCHITECTURE.md §10): one or more recipes to give someone, as a `.forkbook-recipes`
 * file. It's a backup's zip without encryption and with only recipes: `manifest.json` ([RecipeFileManifest]),
 * `forkbook.json` (a [ForkbookExport], [ForkbookExport.RECIPE_FILE_SCHEMA], with recipes, their lines, steps and tags, and the food snapshots they
 * use) and `images/` for covers. Never in it: favorites, ratings, cooking history, saved servings, the shopping list,
 * settings, AI services or keys, and notes only when the user asks.
 *
 * A file from someone else is untrusted: the backup reader's limits and checks apply, nothing but recipes is taken from
 * it, every picture is decoded and saved again, and every recipe gets new IDs, so nothing here is overwritten.
 */
@Singleton
class RecipeFiles @Inject constructor(
    private val db: ForkbookDatabase,
    private val backups: BackupRepository,
    private val recipes: RecipeRepository,
    private val archive: CoverArchive,
    private val covers: CoverImageStore,
    private val duplicates: DuplicateFinder,
    @param:Named(APP_VERSION) private val appVersion: String,
    private val clock: Clock,
) {
    private val backupDao = db.backupDao()
    private val nutritionDao = db.nutritionDao()

    /** Writes the recipes [ids] (in that order) to [out] and closes it; returns how many went in. */
    suspend fun write(ids: List<String>, includeNotes: Boolean, out: OutputStream): Int = withContext(Dispatchers.IO) {
        val chosen = ids.distinct().mapNotNull { recipes.get(it) }.map { RecipeRules.forSharing(it, includeNotes) }
        val foodIds = chosen.flatMap { r -> r.ingredients.mapNotNull { it.foodId } }.distinct()
        val tags = chosen.flatMap { it.tags }.distinctBy { it.id }
        val now = Instant.ofEpochMilli(clock.now()).truncatedTo(ChronoUnit.SECONDS).toString()
        val export = ForkbookExport(
            schemaVersion = ForkbookExport.RECIPE_FILE_SCHEMA,
            appVersion = appVersion,
            exportedAt = now,
            // The sender's time zone stays with them.
            timeZone = "UTC",
            recipes = chosen.map { it.toEntity() },
            ingredients = chosen.flatMap { r -> r.ingredients.mapIndexed { i, line -> line.toEntity(r.id, i) } },
            steps = chosen.flatMap { r -> r.steps.mapIndexed { i, step -> step.toEntity(r.id, i) } },
            tags = tags.map { TagEntity(it.id, it.name, it.kind) },
            recipeTags = chosen.flatMap { r -> r.tags.map { RecipeTagEntity(r.id, it.id) } },
            foods = foodIds.chunked(SQL_CHUNK).flatMap { nutritionDao.foods(it) },
        )
        val coverPaths = chosen.mapNotNull { it.coverImagePath }.distinct()
        val manifest = RecipeFileManifest(
            appVersion = appVersion,
            schemaVersion = ForkbookExport.RECIPE_FILE_SCHEMA,
            createdAt = now,
            recipes = chosen.size,
            covers = coverPaths.size,
        )
        archive.write(
            out,
            BackupJson.encodeToString(ForkbookExport.serializer(), export),
            BackupJson.encodeToString(RecipeFileManifest.serializer(), manifest),
            secrets = null,
            coverPaths = coverPaths,
        )
        chosen.size
    }

    /** Reads [input] for its checklist. Its pictures wait in a folder of their own until [add] or [close]. */
    suspend fun open(input: InputStream): OpenedRecipeFile = withContext(Dispatchers.IO) {
        val buffered = BufferedInputStream(input)
        val head = ByteArray(BackupCrypto.MAGIC.size)
        buffered.mark(head.size)
        val n = buffered.read(head)
        buffered.reset()
        when {
            n == head.size && BackupCrypto.isEncrypted(head) -> rejected(RecipeFileProblem.IS_BACKUP)
            !archive.isZip(buffered) -> rejected(RecipeFileProblem.UNREADABLE)
            else -> try {
                read(archive.read(buffered, CoverArchive.RECIPE_FILE_STAGING))
            } catch (_: IOException) {
                rejected(RecipeFileProblem.UNREADABLE)
            }
        }
    }

    private suspend fun read(contents: ArchiveContents): OpenedRecipeFile {
        val manifest = contents.manifest?.let { text ->
            runCatching { BackupJson.decodeFromString(RecipeFileManifest.serializer(), text) }.getOrNull()
        }
        val problem = when {
            manifest?.format == BackupManifest.FORMAT -> RecipeFileProblem.IS_BACKUP
            manifest?.format != RecipeFileManifest.FORMAT -> RecipeFileProblem.UNREADABLE
            manifest.formatVersion > RecipeFileManifest.FORMAT_VERSION -> RecipeFileProblem.NEWER_VERSION
            manifest.formatVersion < RecipeFileManifest.FORMAT_VERSION -> RecipeFileProblem.OLDER_VERSION
            else -> null
        }
        if (problem != null) return rejected(problem)
        val parsed = when (val result = backups.parse(contents.json)) {
            is ParsedBackup.Ok -> result.export
            is ParsedBackup.Rejected ->
                return rejected(if (result.reason == RejectReason.NEWER_VERSION) RecipeFileProblem.NEWER_VERSION else RecipeFileProblem.UNREADABLE)
        }
        // Only recipes and what they use: whatever else a file holds is never read further.
        val export = ForkbookExport(
            appVersion = parsed.appVersion,
            exportedAt = parsed.exportedAt,
            timeZone = parsed.timeZone,
            // A recipe this app couldn't save itself (no title, no servings, a negative time) isn't taken either.
            recipes = parsed.recipes.filter { RecipeRules.problems(it.toModel(emptyList(), emptyList(), emptyList())).isEmpty() },
            ingredients = parsed.ingredients,
            steps = parsed.steps,
            tags = parsed.tags,
            recipeTags = parsed.recipeTags,
            foods = parsed.foods,
        )
        if (export.recipes.isEmpty()) return rejected(RecipeFileProblem.EMPTY)
        val stage = archive.stage(CoverArchive.RECIPE_FILE_STAGING)
        val lines = export.ingredients.groupBy { it.recipeId }
        val listed = export.recipes.map { r ->
            val draft = RecipeDraft(
                title = r.title,
                sourceUrl = r.sourceUrl,
                ingredients = lines[r.id].orEmpty().sortedBy { it.position }.map { DraftIngredient(it.originalText) },
            )
            FileRecipe(
                id = r.id,
                title = r.title.trim(),
                cover = r.coverImagePath?.let { File(stage, it.substringAfterLast('/')) }?.takeIf { it.isFile },
                duplicateOf = duplicates.find(draft),
            )
        }
        return OpenedRecipeFile.Ok(listed, export)
    }

    /**
     * Adds the recipes [picked] (their IDs in the file) to the Library, each with new IDs, and returns their new IDs. Food
     * snapshots already on this phone stay as they are (rule 12); the file's others join them. Covers are decoded and
     * saved again, with no metadata; one that can't be read is left out.
     */
    suspend fun add(file: OpenedRecipeFile.Ok, picked: Set<String>): List<String> {
        val export = file.export
        val chosen = export.recipes.filter { it.id in picked }
        if (chosen.isEmpty()) return emptyList()
        val lines = export.ingredients.groupBy { it.recipeId }
        val steps = export.steps.groupBy { it.recipeId }
        val tagsById = export.tags.associateBy { it.id }
        val tags = export.recipeTags.groupBy({ it.recipeId }, { tagsById[it.tagId] })
        val now = clock.now()
        val covers = file.recipes.associate { it.id to it.cover }
        val received: List<Recipe> = chosen.map { entity ->
            val model = entity.toModel(lines[entity.id].orEmpty(), steps[entity.id].orEmpty(), tags[entity.id].orEmpty().filterNotNull())
            RecipeRules.received(model, ::newRecipeId, now).copy(coverImagePath = covers[entity.id]?.let { savedCover(it) })
        }
        val used = received.flatMap { r -> r.ingredients.mapNotNull { it.foodId } }.toSet()
        // A snapshot is never replaced, so nothing already here changes (rule 12).
        backupDao.insertFoods(export.foods.filter { it.id in used })
        recipes.addAll(received)
        return received.map { it.id }
    }

    /** The checklist is done with: its pictures go. */
    suspend fun close() = archive.discardStaged(CoverArchive.RECIPE_FILE_STAGING)

    /** [close] where there's no coroutine, as a ViewModel ending: a few small files. */
    fun closeNow() {
        archive.stage(CoverArchive.RECIPE_FILE_STAGING).deleteRecursively()
    }

    private suspend fun savedCover(file: File): String? {
        if (file.length() > MAX_COVER_BYTES) return null
        return try {
            covers.importBytes(withContext(Dispatchers.IO) { file.readBytes() })
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            // ImageDecoder throws several kinds for a picture it can't read; the recipe comes without it.
            null
        }
    }

    private suspend fun rejected(problem: RecipeFileProblem): OpenedRecipeFile.Rejected {
        close()
        return OpenedRecipeFile.Rejected(problem)
    }

    private companion object {
        const val SQL_CHUNK = 500

        /** A cover Forkbook saved is a few hundred KB; past this a picture isn't read into memory. */
        const val MAX_COVER_BYTES = 20L * 1024 * 1024
    }
}
