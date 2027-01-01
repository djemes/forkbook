package app.forkbook.core.data.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.room.withTransaction
import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.BackupDao
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ImportJobEntity
import app.forkbook.core.data.db.RecipeEntity
import app.forkbook.core.data.db.TagEntity
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.imports.decodeDraft
import app.forkbook.core.data.imports.draftFromJson
import app.forkbook.core.data.imports.draftToJson
import app.forkbook.core.data.imports.encode
import app.forkbook.core.data.recipe.toFts
import app.forkbook.core.data.recipe.toModel
import app.forkbook.core.data.settings.AppLanguageStore
import app.forkbook.core.data.settings.AppSettings
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.domain.Pins
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.Rating
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.TasteSignalKind
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The app's version name, provided by the app module. */
const val APP_VERSION = "appVersion"

enum class ImportMode { MERGE, REPLACE }

enum class RejectReason { UNREADABLE, NOT_FORKBOOK, NEWER_VERSION, OLD_VERSION }

/** What the file holds, for the restore preview. */
data class BackupCounts(
    val recipes: Int,
    val shoppingItems: Int,
    val aiServices: Int,
    /** Recipes waiting for review in Imports (schema 2). */
    val reviews: Int = 0,
    /** Meals on the plan (schema 5). */
    val plannedMeals: Int = 0,
)

data class BackupPreview(
    val exportedAt: Instant?,
    val appVersion: String,
    val counts: BackupCounts,
    /** Servers the file's own AI services point at ([ImportedAiServers]); they arrive turned off. */
    val aiServers: List<String> = emptyList(),
    /** Recipes in the file from before recipe format 2, which aren't restored (Phase 8.17). */
    val olderRecipes: Int = 0,
)

sealed interface ParsedBackup {
    data class Ok(val export: ForkbookExport, val preview: BackupPreview) : ParsedBackup

    data class Rejected(val reason: RejectReason) : ParsedBackup
}

/** Counted in recipes, shopping list items and AI services: what people recognize as theirs. */
data class ImportSummary(
    val mode: ImportMode,
    /** New to this phone. */
    val added: Int,
    /** Replaced an older copy. */
    val updated: Int,
    /** Skipped because this phone's copy is the same or newer (Merge only). */
    val unchanged: Int,
    /** A Replace changed the app's language: before Android 13 the screen showing has to be recreated. */
    val languageChanged: Boolean = false,
)

/** The backup's data, checked and restored (Forkcast SPEC §4.11). */
interface BackupRepository {
    suspend fun export(): ForkbookExport

    suspend fun exportJson(): String = BackupJson.encodeToString(ForkbookExport.serializer(), export())

    fun parse(text: String): ParsedBackup

    suspend fun import(export: ForkbookExport, mode: ImportMode): ImportSummary

    /** The covers recipes and imports use now (`covers/<name>.jpg`): after a restore, the staged ones among them are kept. */
    suspend fun coversInUse(): List<String>

    /** The newest safety copy taken before a Replace, or null if there is none. */
    suspend fun readSafetyBackup(): String?
}

/**
 * Forkcast's backup import, for recipes. Merge moves a recipe with its lines, steps and tags, and the newest edit wins
 * (owner, 2026-11-02); the shopping list, remembered matches and aisles, and AI services merge row by row the same way.
 * Settings stay as they are on a Merge. Replace writes a safety copy to app storage first, then wipes and restores, and
 * sets the file's language. The search index is rebuilt for every recipe written.
 *
 * Both add the file's recipes waiting for review that this phone doesn't have, and leave this phone's imports as they
 * are: one still being read here is in no file, so wiping it would lose work no Undo brings back (Phase 8.12). Keep
 * answers on the heading hint join this phone's.
 */
@Suppress("TooManyFunctions") // Export, checking, two kinds of restore and their helpers belong together.
@Singleton
class RoomBackupRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: ForkbookDatabase,
    private val settings: DataStore<AppSettings>,
    private val clock: Clock,
    @param:Named(APP_VERSION) private val appVersion: String,
    private val devicePrefs: DevicePrefs,
    private val language: AppLanguageStore,
) : BackupRepository {
    private val dao: BackupDao = db.backupDao()
    private val recipeDao = db.recipeDao()

    /** Where times are read, for the export's time zone and the safety copy's name; tests set it. */
    internal var zone: ZoneId = ZoneId.systemDefault()

    private val safetyDir get() = File(context.filesDir, SAFETY_DIR)

    override suspend fun export(): ForkbookExport = db.withTransaction {
        ForkbookExport(
            appVersion = appVersion,
            exportedAt = Instant.ofEpochMilli(clock.now()).truncatedTo(ChronoUnit.SECONDS).toString(),
            timeZone = zone.id,
            recipes = dao.recipes(),
            ingredients = dao.ingredients(),
            steps = dao.steps(),
            tags = dao.tags(),
            recipeTags = dao.recipeTags(),
            foods = dao.foods(),
            matchMemory = dao.matchMemory(),
            shoppingItems = dao.shoppingItems(),
            aisleMemory = dao.aisleMemory(),
            shoppingNameRules = dao.shoppingNameRules(),
            aiProfiles = dao.aiProfiles(),
            usageRecords = dao.usageRecords(),
            tasteSignals = dao.tasteSignals(),
            tasteRules = dao.tasteRules(),
            mealSlots = dao.mealSlots(),
            fixedMeals = dao.fixedMeals(),
            planCooks = dao.planCooks(),
            planEntries = dao.planEntries(),
            imports = dao.reviewImports().mapNotNull { it.toReviewImport() },
        )
    }.copy(
        settings = settings.data.first(),
        appLanguage = LanguageChoice(language.current()),
        keptHeadings = devicePrefs.state.value.keptHeadings.sorted(),
    )

    override fun parse(text: String): ParsedBackup {
        val root = try {
            BackupJson.parseToJsonElement(text).jsonObject
        } catch (_: IllegalArgumentException) { // includes SerializationException
            return ParsedBackup.Rejected(RejectReason.UNREADABLE)
        }
        if (root.string("app") != ForkbookExport.APP) return ParsedBackup.Rejected(RejectReason.NOT_FORKBOOK)
        val version = root["schemaVersion"]?.jsonPrimitive?.intOrNull
            ?: return ParsedBackup.Rejected(RejectReason.UNREADABLE)
        if (version > ForkbookExport.SCHEMA_VERSION) return ParsedBackup.Rejected(RejectReason.NEWER_VERSION)
        if (version < ForkbookExport.OLDEST_IMPORTED) return ParsedBackup.Rejected(RejectReason.OLD_VERSION)
        val export = try {
            BackupJson.decodeFromJsonElement(ForkbookExport.serializer(), root)
        } catch (_: IllegalArgumentException) {
            return ParsedBackup.Rejected(RejectReason.UNREADABLE)
        } catch (_: DateTimeException) {
            return ParsedBackup.Rejected(RejectReason.UNREADABLE)
        }
        if (!consistent(export)) return ParsedBackup.Rejected(RejectReason.UNREADABLE)
        val older = if (version < ForkbookExport.RECIPES_FROM) export.recipes.size + export.imports.size else 0
        val current = if (version < ForkbookExport.RECIPES_FROM) withoutOlderRecipes(export) else export
        // A cover is a file name in the covers folder; anything else never enters the database.
        val safe = current.copy(
            recipes = current.recipes.map { r -> r.copy(coverImagePath = r.coverImagePath?.takeIf(CoverImageStore::isValidPath)) },
            // A draft this version can't read stays behind; a picture is a file name in the covers folder, as above.
            imports = current.imports.distinctBy { it.id }.mapNotNull { row ->
                val draft = draftFromJson(row.draft) ?: return@mapNotNull null
                row.copy(draft = draftToJson(draft.copy(coverPath = draft.coverPath?.takeIf(CoverImageStore::isValidPath))))
            },
        )
        return ParsedBackup.Ok(safe, preview(safe).copy(olderRecipes = older))
    }

    /**
     * A file from before recipe format 2, without its recipes (the clean break, owner 2026-11-10): their lines, steps,
     * tags, the foods only they use, their lines on the shopping list, and the recipes waiting for review all stay out.
     * Typed shopping items, remembered matches and aisles, AI services and settings restore as before.
     */
    private fun withoutOlderRecipes(export: ForkbookExport): ForkbookExport {
        val remembered = export.matchMemory.map { it.foodId }.toSet()
        return export.copy(
            recipes = emptyList(),
            ingredients = emptyList(),
            steps = emptyList(),
            tags = emptyList(),
            recipeTags = emptyList(),
            foods = export.foods.filter { it.id in remembered },
            shoppingItems = export.shoppingItems.filter { it.recipeId == null && it.recipeTitle == null },
            imports = emptyList(),
            keptHeadings = export.keptHeadings?.let { emptyList() },
        )
    }

    override suspend fun import(export: ForkbookExport, mode: ImportMode): ImportSummary = when (mode) {
        ImportMode.REPLACE -> replace(export)
        ImportMode.MERGE -> merge(export)
    }

    override suspend fun coversInUse(): List<String> =
        (dao.coverPaths() + dao.importDrafts().mapNotNull { decodeDraft(it)?.coverPath }).filter(CoverImageStore::isValidPath).distinct()

    override suspend fun readSafetyBackup(): String? = withContext(Dispatchers.IO) {
        safetyDir.listFiles { f -> f.name.endsWith(".json") }?.maxByOrNull { it.name }?.readText()
    }

    private suspend fun replace(export: ForkbookExport): ImportSummary {
        writeSafetyBackup()
        db.withTransaction {
            val aiProfiles = ImportedAiServers.guard(export.aiProfiles, dao.aiProfiles())
            dao.clearAll()
            dao.upsertTags(export.tags)
            dao.upsertRecipes(export.recipes)
            dao.upsertIngredients(export.ingredients)
            dao.upsertSteps(export.steps)
            dao.upsertRecipeTags(export.recipeTags)
            dao.insertFoods(export.foods)
            dao.upsertMatchMemory(export.matchMemory)
            dao.upsertShoppingItems(export.shoppingItems)
            dao.upsertAisleMemory(export.aisleMemory)
            dao.upsertShoppingNameRules(export.shoppingNameRules)
            dao.upsertAiProfiles(aiProfiles)
            dao.upsertUsageRecords(export.usageRecords)
            dao.upsertTasteSignals(export.tasteSignals)
            dao.upsertTasteRules(export.tasteRules)
            dao.upsertMealSlots(export.mealSlots)
            dao.upsertFixedMeals(export.fixedMeals)
            dao.upsertPlanCooks(export.planCooks)
            dao.upsertPlanEntries(export.planEntries)
            dao.insertImports(export.imports.map { it.toEntity() })
            reindex(export.recipes.map { it.id })
        }
        export.settings?.let { imported -> settings.updateData { imported } }
        keepHeadings(export)
        val languageChanged = export.appLanguage?.let { choice ->
            (choice.tag != language.current()).also { changed -> if (changed) language.set(choice.tag) }
        } ?: false
        val restored = export.recipes.size + export.shoppingItems.size + export.aiProfiles.count { it.deletedAt == null } + export.imports.size
        return ImportSummary(ImportMode.REPLACE, added = restored, updated = 0, unchanged = 0, languageChanged = languageChanged)
    }

    /** Settings are kept as they are on a merge; they have no edit times to compare. */
    private suspend fun merge(export: ForkbookExport): ImportSummary {
        val tally = Tally()
        db.withTransaction {
            mergeRecipes(export, tally)
            dao.insertFoods(export.foods)
            dao.upsertMatchMemory(newer(dao.matchMemory(), export.matchMemory, { it.key }, { it.updatedAt }, null))
            dao.upsertShoppingItems(newer(dao.shoppingItems(), export.shoppingItems, { it.id }, { it.updatedAt }, tally))
            dao.upsertAisleMemory(newer(dao.aisleMemory(), export.aisleMemory, { it.key }, { it.updatedAt }, null))
            dao.upsertShoppingNameRules(newer(dao.shoppingNameRules(), export.shoppingNameRules, { it.key }, { it.updatedAt }, null))
            val localProfiles = dao.aiProfiles()
            val profiles = newer(localProfiles, export.aiProfiles, { it.id }, { it.updatedAt }, null)
            // Counted among the services people see; deleted ones (kept for Undo) travel too, uncounted.
            newer(localProfiles, export.aiProfiles.filter { it.deletedAt == null }, { it.id }, { it.updatedAt }, tally)
            dao.upsertAiProfiles(ImportedAiServers.guard(profiles, localProfiles))
            dao.upsertUsageRecords(newer(dao.usageRecords(), export.usageRecords, { it.id }, { it.updatedAt }, null))
            mergeTaste(export)
            PlanMerge.merge(dao, export)
            dao.insertImports(export.imports.map { it.toEntity() }).forEach { rowId -> if (rowId == -1L) tally.unchanged++ else tally.added++ }
        }
        keepHeadings(export)
        return ImportSummary(ImportMode.MERGE, tally.added, tally.updated, tally.unchanged)
    }

    /**
     * Cooked and rated recipes join this phone's. A rating isn't an edit, so it goes by when it was given, whichever copy
     * of the recipe is newer; one taken back later stays taken back.
     */
    private suspend fun mergeTaste(export: ForkbookExport) {
        val signals = newer(dao.tasteSignals(), export.tasteSignals, { it.id }, { it.at }, null)
        dao.upsertTasteSignals(signals)
        // A rule is the same one on both phones when it's about the same thing: the later word on it wins.
        dao.upsertTasteRules(newer(dao.tasteRules(), export.tasteRules, { it.id }, { it.updatedAt }, null))
        signals.filter { it.kind == TasteSignalKind.RATED }.forEach { s ->
            s.recipeId?.let { id -> dao.setRating(id, Rating.entries.firstOrNull { it.name == s.value }) }
        }
    }

    /** The file's Keep answers join this phone's: each names a recipe's line, so one for a recipe not here does nothing. */
    private fun keepHeadings(export: ForkbookExport) {
        val kept = export.keptHeadings?.filter { it.length <= MAX_KEPT_KEY }.orEmpty()
        if (kept.isNotEmpty()) devicePrefs.update { it.copy(keptHeadings = it.keptHeadings + kept) }
    }

    /**
     * A recipe moves with its lines, steps and tags: when the file's copy is newer, this phone's lines, steps and tag
     * links are replaced by the file's. Tags join this phone's tags of the same name and kind.
     */
    private suspend fun mergeRecipes(export: ForkbookExport, tally: Tally) {
        val local = dao.recipes()
        val incoming = pinsAfterThisPhone(local, newer(local, export.recipes, { it.id }, { it.updatedAt }, tally))
        if (incoming.isEmpty()) return
        val ids = incoming.map(RecipeEntity::id)
        val idSet = ids.toSet()
        dao.deleteIngredientsOf(ids)
        dao.deleteStepsOf(ids)
        dao.deleteRecipeTagsOf(ids)
        dao.upsertRecipes(incoming)
        dao.upsertIngredients(export.ingredients.filter { it.recipeId in idSet })
        dao.upsertSteps(export.steps.filter { it.recipeId in idSet })
        val tagIds = localTagIds(export.tags)
        dao.upsertRecipeTags(
            export.recipeTags.filter { it.recipeId in idSet }
                .mapNotNull { link -> tagIds[link.tagId]?.let { link.copy(tagId = it) } }
                .distinct(),
        )
        dao.deleteUnusedTags()
        reindex(ids)
    }

    /**
     * Pins on Merge (LIB-13): a pin isn't an edit, so a recipe this phone has keeps its own pin, and the file's newly
     * added pinned recipes go below this phone's pinned ones, in the file's order.
     */
    private fun pinsAfterThisPhone(local: List<RecipeEntity>, incoming: List<RecipeEntity>): List<RecipeEntity> {
        val here = local.associateBy { it.id }
        val added = incoming.filter { it.id !in here && it.pinOrder != null }.sortedBy { it.pinOrder }.map { it.id }
        val below = Pins.atBottom(local.mapNotNull { it.pinOrder }.maxOrNull(), added).toMap()
        // A rating isn't an edit either: mergeTaste settles it by when it was given.
        return incoming.map { r -> here[r.id]?.let { r.copy(pinOrder = it.pinOrder, rating = it.rating) } ?: r.copy(pinOrder = below[r.id]) }
    }

    /** The file's tag id → this phone's tag of the same name (any case) and kind, added when there's none. */
    private suspend fun localTagIds(tags: List<TagEntity>): Map<String, String> {
        val local = dao.tags().associateBy { it.kind to it.name.trim().lowercase() }.toMutableMap()
        val added = mutableListOf<TagEntity>()
        val map = tags.associate { tag ->
            val key = tag.kind to tag.name.trim().lowercase()
            val match = local[key] ?: tag.copy(name = tag.name.trim()).also {
                local[key] = it
                added += it
            }
            tag.id to match.id
        }
        dao.upsertTags(added)
        return map
    }

    /** Rewrites the search rows of [ids] from what's stored now, as RecipeRepository does on every save. */
    private suspend fun reindex(ids: List<String>) {
        ids.chunked(SQL_CHUNK).forEach { chunk ->
            dao.deleteFts(chunk)
            dao.insertFts(
                chunk.mapNotNull { id ->
                    recipeDao.recipe(id)?.toModel(recipeDao.ingredients(id), recipeDao.steps(id), recipeDao.tags(id))?.toFts()
                },
            )
        }
    }

    /** Rows of [incoming] new here or edited later than this phone's copy. [tally] counts them when given. */
    private fun <T> newer(local: List<T>, incoming: List<T>, key: (T) -> String, updatedAt: (T) -> Long, tally: Tally?): List<T> {
        val existing = local.associateBy(key)
        return incoming.filter { row ->
            val mine = existing[key(row)]
            when {
                mine == null -> true.also { tally?.added++ }
                updatedAt(row) > updatedAt(mine) -> true.also { tally?.updated++ }
                else -> false.also { tally?.unchanged++ }
            }
        }
    }

    private suspend fun writeSafetyBackup() = withContext(Dispatchers.IO) {
        val dir = safetyDir.apply { mkdirs() }
        val stamp = FILE_STAMP.format(Instant.ofEpochMilli(clock.now()).atZone(zone))
        File(dir, "forkbook-before-replace-$stamp.json").writeText(exportJson())
        dir.listFiles { f -> f.name.endsWith(".json") }
            ?.sortedByDescending { it.name }
            ?.drop(KEEP_SAFETY_BACKUPS)
            ?.forEach { it.delete() }
    }

    private class Tally(var added: Int = 0, var updated: Int = 0, var unchanged: Int = 0)

    companion object {
        /** App-private, and left out of Android backup (it duplicates the database). */
        const val SAFETY_DIR = "safety-backups"
        private const val KEEP_SAFETY_BACKUPS = 3
        private const val SQL_CHUNK = 500
        private const val MAX_KEPT_KEY = 200
        private val FILE_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    }
}

/** Export JSON: every field written (including nulls), unknown fields ignored on read. */
val BackupJson = Json {
    encodeDefaults = true
    explicitNulls = true
    ignoreUnknownKeys = true
    prettyPrint = true
}

/**
 * A recipe waiting for review, as a backup holds it. Links to a cookbook's entry or another import stay behind, and a
 * PDF kept for choosing its picture never travels, so the draft says its picture couldn't be had.
 */
private fun ImportJobEntity.toReviewImport(): ReviewImport? {
    val draft = decodeDraft(draftJson) ?: return null
    val travelling = if (draft.pdfPicture != null) draft.copy(pdfPicture = null, pictureFailed = draft.coverPath == null) else draft
    return ReviewImport(
        id = id,
        createdAt = createdAt,
        kind = kind.name,
        input = input,
        platform = platform?.name,
        bookTitle = bookTitle,
        aiStep = aiStep?.name,
        aiInput = aiInput,
        draft = draftToJson(travelling),
    )
}

/** Back in the Imports queue, waiting for review. [RoomBackupRepository.parse] has already checked that the draft reads. */
private fun ReviewImport.toEntity(): ImportJobEntity = ImportJobEntity(
    id = id,
    createdAt = createdAt,
    kind = ImportKind.entries.firstOrNull { it.name == kind } ?: ImportKind.TEXT,
    input = input,
    platform = SourcePlatform.entries.firstOrNull { it.name == platform },
    status = ImportStatus.READY_FOR_REVIEW,
    draftJson = encode(draftFromJson(draft) ?: RecipeDraft()),
    aiStep = AiStep.entries.firstOrNull { it.name == aiStep },
    aiInput = aiInput,
    bookTitle = bookTitle,
)

private fun JsonObject.string(name: String): String? = runCatching { get(name)?.jsonPrimitive?.content }.getOrNull()

/** Every line, step and tag link belongs to a recipe in the file, and every link to a tag in it; else the file was changed. */
private fun consistent(export: ForkbookExport): Boolean {
    val recipes = export.recipes.map { it.id }.toSet()
    val tags = export.tags.map { it.id }.toSet()
    return export.ingredients.all { it.recipeId in recipes } &&
        export.steps.all { it.recipeId in recipes } &&
        export.recipeTags.all { it.recipeId in recipes && it.tagId in tags } &&
        PlanMerge.consistent(export)
}

internal fun preview(export: ForkbookExport): BackupPreview = BackupPreview(
    exportedAt = runCatching { Instant.parse(export.exportedAt) }.getOrNull(),
    appVersion = export.appVersion,
    counts = BackupCounts(
        recipes = export.recipes.size,
        shoppingItems = export.shoppingItems.size,
        aiServices = export.aiProfiles.count { it.deletedAt == null },
        reviews = export.imports.size,
        plannedMeals = export.planEntries.size,
    ),
    aiServers = ImportedAiServers.names(export.aiProfiles),
)
