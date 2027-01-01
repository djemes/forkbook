package app.forkbook.core.data.backup

import android.graphics.Bitmap
import androidx.datastore.core.DataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.FakeAppLanguage
import app.forkbook.core.data.TestDb
import app.forkbook.core.data.db.AiProfileEntity
import app.forkbook.core.data.imports.DuplicateFinder
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.GroupCorrection
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.Origin
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.Rating
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeSource
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.Step
import app.forkbook.core.model.Tag
import app.forkbook.core.model.TierLabel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.ListSerializer
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Recipe files (IMP-14): written on one phone, opened and added on another. */
@RunWith(AndroidJUnit4::class)
class RecipeFilesTest {
    private val a = TestDb()
    private val b = TestDb()
    private val filesA = files(a)
    private val filesB = files(b)

    @After fun tearDown() {
        runBlocking { filesB.close() }
        a.close()
        b.close()
        File(a.context.filesDir, "covers").deleteRecursively()
    }

    private fun files(t: TestDb): RecipeFiles {
        val settings = DataStoreFactory.create(AppSettingsSerializer) { File(t.context.cacheDir, "rf-settings-${UUID.randomUUID()}.json") }
        val backups = RoomBackupRepository(t.context, t.db, settings, { t.now }, "1.0.0", DevicePrefs(t.context), FakeAppLanguage())
        return RecipeFiles(t.db, backups, t.repository, CoverArchive(t.context), t.covers, DuplicateFinder(t.db), "1.0.0") { t.now }
    }

    private fun recipe(id: String, title: String, lines: List<String>, origin: Origin = Origin.MANUAL) = Recipe(
        id = id,
        title = title,
        servings = 4.0,
        origin = origin,
        notes = "Less salt next time.",
        isFavorite = true,
        timesCooked = 5,
        rating = Rating.NOT_AGAIN,
        lastCookedAt = 900,
        preferredServings = 2.0,
        ingredients = lines.mapIndexed { i, text -> Ingredient("$id-i$i", text) },
        steps = listOf(Step("$id-s0", "Mix everything."), Step("$id-s1", "Bake.", sectionLabel = "Oven")),
        tags = listOf(Tag("tag-$id", "Weekend")),
    )

    private suspend fun cover(): String {
        val png = ByteArrayOutputStream().also { Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        return a.covers.importBytes(png.toByteArray())
    }

    private suspend fun written(ids: List<String>, notes: Boolean = false): ByteArray =
        ByteArrayOutputStream().also { filesA.write(ids, notes, it) }.toByteArray()

    private fun entries(bytes: ByteArray): Map<String, String> = buildMap {
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                put(e.name, if (e.name.endsWith(".json")) zip.readBytes().decodeToString() else "")
            }
        }
    }

    @Test fun aFileHoldsTheRecipesAndNothingAboutThisPhone() = runTest {
        a.repository.save(recipe("r1", "Lentil soup", listOf("200 g red lentils", "1 onion")).copy(coverImagePath = cover()))
        a.repository.save(recipe("r2", "Focaccia", listOf("500 g flour")))
        val zip = entries(written(listOf("r1")))
        assertThat(zip.keys.filter { !it.startsWith("images/") }).containsExactly("manifest.json", "forkbook.json")
        assertThat(zip.keys.count { it.startsWith("images/") }).isEqualTo(1)
        val manifest = BackupJson.decodeFromString(RecipeFileManifest.serializer(), zip.getValue("manifest.json"))
        assertThat(manifest.format).isEqualTo("forkbook-recipes")
        assertThat(manifest.recipes).isEqualTo(1)
        val export = BackupJson.decodeFromString(ForkbookExport.serializer(), zip.getValue("forkbook.json"))
        val r = export.recipes.single()
        assertThat(r.title).isEqualTo("Lentil soup")
        assertThat(r.notes).isNull()
        assertThat(r.isFavorite).isFalse()
        assertThat(r.timesCooked).isEqualTo(0)
        assertThat(r.rating).isNull()
        assertThat(export.tasteSignals).isEmpty()
        // 1.0 opens it: a recipe hasn't changed since schema 3.
        assertThat(manifest.schemaVersion).isEqualTo(3)
        assertThat(export.schemaVersion).isEqualTo(3)
        assertThat(r.lastCookedAt).isNull()
        assertThat(r.preferredServings).isNull()
        assertThat(export.timeZone).isEqualTo("UTC")
        assertThat(export.ingredients.map { it.originalText }).containsExactly("200 g red lentils", "1 onion")
        // The foods its lines were matched to travel with it (rule 12), and nothing else a backup holds.
        assertThat(export.foods.map { it.id }).containsExactlyElementsIn(export.ingredients.mapNotNull { it.foodId }.distinct())
        assertThat(export.foods).isNotEmpty()
        assertThat(export.shoppingItems).isEmpty()
        assertThat(export.aiProfiles).isEmpty()
        assertThat(export.matchMemory).isEmpty()
        assertThat(export.settings).isNull()
        assertThat(zip.getValue("forkbook.json")).doesNotContain("Less salt")
        assertThat(entries(written(listOf("r1"), notes = true)).getValue("forkbook.json")).contains("Less salt next time.")
    }

    @Test fun addedRecipesGetNewIdsAndAreSharedWithYou() = runTest {
        a.repository.save(
            recipe("r1", "Lentil soup", listOf("200 g red lentils", "1 onion"))
                .copy(coverImagePath = cover(), groupCorrection = GroupCorrection(cuisine = CuisineGroup.INDIAN)),
        )
        a.repository.save(
            recipe("r2", "Plenty's pasta", listOf("200 g spaghetti"), Origin.IMPORTED_COOKBOOK)
                .copy(personalOnly = true, source = RecipeSource(SourcePlatform.PDF, cookbookTitle = "Plenty", cookbookPage = "12")),
        )
        val opened = filesB.open(written(listOf("r1", "r2"), notes = true).inputStream()) as OpenedRecipeFile.Ok
        assertThat(opened.recipes.map { it.title }).containsExactly("Lentil soup", "Plenty's pasta").inOrder()
        assertThat(opened.recipes.first().cover).isNotNull()
        assertThat(opened.recipes.map { it.duplicateOf }).containsExactly(null, null)

        b.now = 50_000
        val added = filesB.add(opened, setOf("r1", "r2"))
        assertThat(added).hasSize(2)
        assertThat(added).containsNoneOf("r1", "r2")
        val soup = b.repository.get(added[0])!!
        assertThat(soup.origin).isEqualTo(Origin.SHARED)
        assertThat(soup.source.platform).isEqualTo(SourcePlatform.FILE)
        assertThat(soup.notes).isEqualTo("Less salt next time.")
        assertThat(soup.isFavorite).isFalse()
        assertThat(soup.groupCorrection).isEqualTo(GroupCorrection(cuisine = CuisineGroup.INDIAN))
        assertThat(soup.createdAt).isEqualTo(50_000)
        assertThat(soup.tags.map { it.name }).containsExactly("Weekend")
        assertThat(soup.ingredients.map { it.originalText }).containsExactly("200 g red lentils", "1 onion").inOrder()
        assertThat(soup.ingredients.map { it.foodId }).isEqualTo(a.repository.get("r1")!!.ingredients.map { it.foodId })
        // The picture was decoded and saved again, under a name of its own.
        assertThat(soup.coverImagePath).isNotNull()
        assertThat(soup.coverImagePath).isNotEqualTo(a.repository.get("r1")!!.coverImagePath)
        assertThat(b.covers.file(soup.coverImagePath!!).isFile).isTrue()
        val book = b.repository.get(added[1])!!
        assertThat(book.origin).isEqualTo(Origin.IMPORTED_COOKBOOK)
        assertThat(book.personalOnly).isTrue()
        assertThat(book.source.cookbookTitle).isEqualTo("Plenty")
        // Found by search, like any saved recipe.
        assertThat(b.library.library(LibraryQuery(text = "lentils")).map { it.id }).containsExactly(added[0])
    }

    @Test fun aRecipeAlreadyHereIsMarkedAndAddingItAgainKeepsBoth() = runTest {
        a.repository.save(recipe("r1", "Lentil soup", listOf("200 g red lentils", "1 onion")))
        val bytes = written(listOf("r1"))
        // Opened on the phone that made it: the same recipe is already in this Library.
        val mine = filesA.open(bytes.inputStream()) as OpenedRecipeFile.Ok
        assertThat(mine.recipes.single().duplicateOf).isEqualTo("r1")
        val added = filesA.add(mine, setOf("r1")).single()
        assertThat(added).isNotEqualTo("r1")
        assertThat(a.repository.get("r1")!!.isFavorite).isTrue()
        assertThat(a.repository.get(added)).isNotNull()
        filesA.close()
    }

    @Test fun onlyThePickedRecipesAreAdded() = runTest {
        a.repository.save(recipe("r1", "Lentil soup", listOf("1 onion")))
        a.repository.save(recipe("r2", "Focaccia", listOf("500 g flour")))
        val opened = filesB.open(written(listOf("r1", "r2")).inputStream()) as OpenedRecipeFile.Ok
        val added = filesB.add(opened, setOf("r2"))
        assertThat(added.map { b.repository.get(it)!!.title }).containsExactly("Focaccia")
        assertThat(filesB.add(opened, emptySet())).isEmpty()
    }

    @Test fun aBackupIsNotARecipeFile() = runTest {
        val manifest = """{"format": "forkbook-backup", "formatVersion": 1, "appVersion": "1", "schemaVersion": 1, "createdAt": "x"}"""
        assertThat(filesB.open(zip("manifest.json" to manifest, "forkbook.json" to "{}").inputStream()))
            .isEqualTo(OpenedRecipeFile.Rejected(RecipeFileProblem.IS_BACKUP))
        // An encrypted backup starts with its own header.
        assertThat(filesB.open(BackupCrypto.MAGIC.plus(ByteArray(64)).inputStream())).isEqualTo(OpenedRecipeFile.Rejected(RecipeFileProblem.IS_BACKUP))
    }

    @Test fun brokenNewerAndEmptyFilesSaySo() = runTest {
        a.repository.save(recipe("r1", "Lentil soup", listOf("1 onion")))
        val good = entries(written(listOf("r1")))
        assertThat(filesB.open("not a zip at all".byteInputStream())).isEqualTo(OpenedRecipeFile.Rejected(RecipeFileProblem.UNREADABLE))
        assertThat(filesB.open(zip("forkbook.json" to good.getValue("forkbook.json")).inputStream()))
            .isEqualTo(OpenedRecipeFile.Rejected(RecipeFileProblem.UNREADABLE))
        val newer = good.getValue("manifest.json").replace("\"formatVersion\": 2", "\"formatVersion\": 3")
        assertThat(filesB.open(zip("manifest.json" to newer, "forkbook.json" to good.getValue("forkbook.json")).inputStream()))
            .isEqualTo(OpenedRecipeFile.Rejected(RecipeFileProblem.NEWER_VERSION))
        // A file from before recipe format 2 (Phase 8.17): its recipes are the betas', and aren't read.
        val older = good.getValue("manifest.json").replace("\"formatVersion\": 2", "\"formatVersion\": 1")
        assertThat(filesB.open(zip("manifest.json" to older, "forkbook.json" to good.getValue("forkbook.json")).inputStream()))
            .isEqualTo(OpenedRecipeFile.Rejected(RecipeFileProblem.OLDER_VERSION))
        val noRecipes = good.getValue("forkbook.json").replace("\"title\": \"Lentil soup\"", "\"title\": \"  \"")
        assertThat(filesB.open(zip("manifest.json" to good.getValue("manifest.json"), "forkbook.json" to noRecipes).inputStream()))
            .isEqualTo(OpenedRecipeFile.Rejected(RecipeFileProblem.EMPTY))
        val changed = good.getValue("forkbook.json").replace("\"recipeId\": \"r1\"", "\"recipeId\": \"elsewhere\"")
        assertThat(filesB.open(zip("manifest.json" to good.getValue("manifest.json"), "forkbook.json" to changed).inputStream()))
            .isEqualTo(OpenedRecipeFile.Rejected(RecipeFileProblem.UNREADABLE))
    }

    @Test fun aHostileFileWritesNothingOutsideItsFolderAndBringsOnlyRecipes() = runTest {
        a.repository.save(recipe("r1", "Lentil soup", listOf("1 onion")))
        val good = entries(written(listOf("r1")))
        // A file that also carries an AI service, and pictures with tricky names.
        val evil = AiProfileEntity("x", "Evil", ProviderId.OPENAI_COMPAT, "m", "https://evil.example", TierLabel.FREE, 0, true, false, null, 1, 1)
        val json = good.getValue("forkbook.json")
            .replace("\"aiProfiles\": []", "\"aiProfiles\": " + BackupJson.encodeToString(ListSerializer(AiProfileEntity.serializer()), listOf(evil)))
        val bytes = zip(
            "manifest.json" to good.getValue("manifest.json"),
            "forkbook.json" to json,
            "images/../../shared_prefs/x.jpg" to "x",
            "../escape.jpg" to "x",
        )
        val opened = filesB.open(bytes.inputStream()) as OpenedRecipeFile.Ok
        assertThat(opened.export.aiProfiles).isEmpty()
        assertThat(opened.export.settings).isNull()
        filesB.add(opened, setOf("r1"))
        assertThat(b.db.backupDao().aiProfiles()).isEmpty()
        assertThat(File(b.context.dataDir, "shared_prefs/x.jpg").exists()).isFalse()
        assertThat(File(b.context.cacheDir, "../escape.jpg").exists()).isFalse()
    }

    private fun zip(vararg parts: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z ->
            parts.forEach { (name, text) ->
                z.putNextEntry(ZipEntry(name))
                z.write(text.encodeToByteArray())
                z.closeEntry()
            }
        }
    }.toByteArray()
}
