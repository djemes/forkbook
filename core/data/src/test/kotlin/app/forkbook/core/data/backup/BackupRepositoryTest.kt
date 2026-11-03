package app.forkbook.core.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.TestDb
import app.forkbook.core.data.db.AiProfileEntity
import app.forkbook.core.data.db.AisleMemoryEntity
import app.forkbook.core.data.db.MatchMemoryEntity
import app.forkbook.core.data.db.UsageRecordEntity
import app.forkbook.core.data.settings.AppSettings
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.GroupCorrection
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.Origin
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeSource
import app.forkbook.core.model.ShoppingView
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.Step
import app.forkbook.core.model.Tag
import app.forkbook.core.model.TagKind
import app.forkbook.core.model.TierLabel
import app.forkbook.core.model.TypeGroup
import app.forkbook.core.model.UnitSystem
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.ZoneOffset
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BackupRepositoryTest {

    /** The phone that's backed up, and the one the backup is restored on. */
    private val a = TestDb()
    private val b = TestDb()
    private val settingsA = settingsStore()
    private val settingsB = settingsStore()
    private val repoA = RoomBackupRepository(a.context, a.db, settingsA, { a.now }, "1.0.0").also { it.zone = ZoneOffset.UTC }
    private val repoB = RoomBackupRepository(b.context, b.db, settingsB, { b.now }, "1.0.0").also { it.zone = ZoneOffset.UTC }

    @After fun tearDown() {
        a.close()
        b.close()
        a.context.filesDir.resolve(RoomBackupRepository.SAFETY_DIR).deleteRecursively()
    }

    private fun settingsStore(): DataStore<AppSettings> =
        DataStoreFactory.create(AppSettingsSerializer) { File(a.context.cacheDir, "backup-settings-${UUID.randomUUID()}.json") }

    private fun recipe(id: String, title: String, lines: List<String>, tags: List<String> = emptyList(), cover: String? = null) = Recipe(
        id = id,
        title = title,
        coverImagePath = cover,
        servings = 4.0,
        origin = Origin.IMPORTED_WEB,
        ingredients = lines.mapIndexed { i, text -> Ingredient("$id-i$i-${text.hashCode()}", text) },
        steps = listOf(Step("$id-s0", "Mix everything."), Step("$id-s1", "Bake.", sectionLabel = "Oven")),
        tags = tags.map { Tag("tag-$it-$id", it) },
    )

    /** One of everything a backup holds. */
    private suspend fun seedA() {
        a.now = 1_000
        a.repository.save(
            recipe("r1", "Focaccia", listOf("500 g flour", "350 ml water", "salt"), tags = listOf("Bread", "Weekend"), cover = "covers/aaaa-1111.jpg")
                .copy(isFavorite = true, cuisine = "Italian", notes = "Dimple well.", source = RecipeSource(platform = SourcePlatform.WEB, url = "https://example.com/f")),
        )
        a.repository.save(
            recipe("r2", "Lentil soup", listOf("200 g red lentils", "1 onion"), tags = listOf("Dinner"))
                .copy(groupCorrection = GroupCorrection(cuisine = CuisineGroup.MIDDLE_EASTERN)),
        )
        a.shopping.addText("Olive oil")
        a.db.nutritionDao().remember(MatchMemoryEntity("red lentil", "USDA_BUNDLED:172420", 1_000))
        a.db.backupDao().upsertAisleMemory(listOf(AisleMemoryEntity("olive oil", Aisle.PANTRY, 1_000)))
        a.db.backupDao().upsertAiProfiles(listOf(profile("p1", baseUrl = null, provider = ProviderId.GEMINI)))
        a.db.backupDao().upsertUsageRecords(
            listOf(UsageRecordEntity("2026-11-01|p1|m", "2026-11-01", "p1", ProviderId.GEMINI, "m", 3, 2, 0, 1, 100, 50, 1_000, 1_000)),
        )
        settingsA.updateData { it.copy(units = UnitSystem.US, shoppingView = ShoppingView.BY_AISLE) }
    }

    private fun profile(id: String, baseUrl: String?, provider: ProviderId = ProviderId.OPENAI_COMPAT, updatedAt: Long = 1_000) =
        AiProfileEntity(id, "Service $id", provider, "m", baseUrl, TierLabel.FREE, 0, true, false, null, 1_000, updatedAt)

    private fun ok(text: String) = repoB.parse(text) as ParsedBackup.Ok

    /** The rows as sets: tables are read without an order. */
    private fun ForkbookExport.rows() = listOf(recipes, ingredients, steps, tags, recipeTags, foods, matchMemory, shoppingItems, aisleMemory, aiProfiles, usageRecords)
        .map { it.toSet() }

    @Test fun backUpThenReplaceReproducesEverything() = runTest {
        seedA()
        val export = repoA.export()
        assertThat(export.foods).isNotEmpty()
        val summary = repoB.import(ok(repoA.exportJson()).export, ImportMode.REPLACE)

        assertThat(summary.added).isEqualTo(2 + 1 + 1)
        assertThat(repoB.export().rows()).isEqualTo(export.rows())
        assertThat(settingsB.data.first()).isEqualTo(settingsA.data.first())
        // The search index is rebuilt: a restored recipe is found by an ingredient's word.
        assertThat(b.library.library(LibraryQuery(text = "lentils")).map { it.id }).containsExactly("r2")
        assertThat(b.repository.get("r1")!!.tags.map { it.name }).containsExactly("Bread", "Weekend")
        assertThat(repoB.coversInUse()).containsExactly("covers/aaaa-1111.jpg")
    }

    /** A backup from before groups (beta.1) has no correction; a newer app's group this one doesn't know reads as Automatic. */
    @Test fun groupCorrectionsTravelAndOlderOrNewerOnesReadAsAutomatic() = runTest {
        seedA()
        repoB.import(ok(repoA.exportJson()).export, ImportMode.REPLACE)
        assertThat(b.repository.get("r2")!!.groupCorrection).isEqualTo(GroupCorrection(cuisine = CuisineGroup.MIDDLE_EASTERN))

        val json = BackupJson.parseToJsonElement(repoA.exportJson()).jsonObject
        fun withRecipes(change: (JsonObject) -> JsonObject) = JsonObject(
            json + ("recipes" to JsonArray(json.getValue("recipes").jsonArray.map { change(it.jsonObject) })),
        ).toString()
        val older = withRecipes { JsonObject(it - "groupCuisine" - "groupType") }
        repoB.import(ok(older).export, ImportMode.REPLACE)
        assertThat(b.repository.get("r2")!!.groupCorrection.isAutomatic).isTrue()

        val newer = withRecipes { JsonObject(it + ("groupCuisine" to JsonPrimitive("nordic"))) }
        repoB.import(ok(newer).export, ImportMode.REPLACE)
        assertThat(b.repository.get("r2")!!.groupCorrection.isAutomatic).isTrue()
    }

    @Test fun replaceSavesASafetyCopyFirstAndKeepsTheLastThree() = runTest {
        b.now = 500
        b.repository.save(recipe("mine", "My own stew", listOf("1 carrot")))
        seedA()
        val export = ok(repoA.exportJson()).export
        repoB.import(export, ImportMode.REPLACE)
        assertThat(b.repository.get("mine")).isNull()
        val safety = ok(repoB.readSafetyBackup()!!).export
        assertThat(safety.recipes.map { it.title }).containsExactly("My own stew")

        repeat(3) { i ->
            b.now = 10_000L + i * 1_000
            repoB.import(export, ImportMode.REPLACE)
        }
        assertThat(b.context.filesDir.resolve(RoomBackupRepository.SAFETY_DIR).list()!!.toList()).hasSize(3)
    }

    @Test fun mergeTakesTheNewerRecipeWithItsLinesAndKeepsAnOlderOne() = runTest {
        // This phone edited Focaccia before the backup was made, and has a recipe of its own.
        b.now = 500
        b.repository.save(recipe("r1", "Old focaccia", listOf("400 g flour", "yeast")))
        b.repository.save(recipe("only-b", "Pancakes", listOf("2 eggs")))
        seedA()

        val summary = repoB.import(ok(repoA.exportJson()).export, ImportMode.MERGE)
        val r1 = b.repository.get("r1")!!
        assertThat(r1.title).isEqualTo("Focaccia")
        assertThat(r1.ingredients.map { it.originalText }).containsExactly("500 g flour", "350 ml water", "salt").inOrder()
        assertThat(b.repository.get("only-b")).isNotNull()
        // r1 updated; r2 and the shopping item added; the Gemini service added.
        assertThat(summary).isEqualTo(ImportSummary(ImportMode.MERGE, added = 3, updated = 1, unchanged = 0))
        assertThat(b.library.library(LibraryQuery(text = "yeast"))).isEmpty()

        // Now this phone's copy is the newer one: merging the same file again changes nothing.
        b.now = 9_000
        b.repository.save(b.repository.get("r1")!!.copy(title = "My focaccia"))
        val again = repoB.import(ok(repoA.exportJson()).export, ImportMode.MERGE)
        assertThat(b.repository.get("r1")!!.title).isEqualTo("My focaccia")
        assertThat(again.added).isEqualTo(0)
        assertThat(again.updated).isEqualTo(0)
    }

    @Test fun mergeKeepsThisPhonesSettings() = runTest {
        seedA()
        settingsB.updateData { it.copy(units = UnitSystem.METRIC) }
        repoB.import(ok(repoA.exportJson()).export, ImportMode.MERGE)
        assertThat(settingsB.data.first().units).isEqualTo(UnitSystem.METRIC)
    }

    @Test fun mergedTagsJoinThisPhonesTagOfTheSameName() = runTest {
        b.repository.save(recipe("only-b", "Chili", listOf("1 onion"), tags = listOf("dinner")))
        seedA()
        repoB.import(ok(repoA.exportJson()).export, ImportMode.MERGE)
        val dinner = b.db.backupDao().tags().filter { it.kind == TagKind.TAG && it.name.equals("dinner", ignoreCase = true) }
        assertThat(dinner).hasSize(1)
        assertThat(b.repository.get("r2")!!.tags.single().id).isEqualTo(dinner.single().id)
        assertThat(b.repository.get("only-b")!!.tags.single().id).isEqualTo(dinner.single().id)
    }

    @Test fun customAiServersAreNamedAndArriveTurnedOff() = runTest {
        a.db.backupDao().upsertAiProfiles(listOf(profile("p9", baseUrl = "http://192.168.1.20:11434/v1")))
        val parsed = ok(repoA.exportJson())
        assertThat(parsed.preview.aiServers).containsExactly("192.168.1.20:11434")
        assertThat(parsed.preview.counts.aiServices).isEqualTo(1)
        repoB.import(parsed.export, ImportMode.MERGE)
        assertThat(b.db.backupDao().aiProfiles().single().enabled).isFalse()
    }

    @Test fun previewCountsWhatsInTheFile() = runTest {
        seedA()
        val preview = ok(repoA.exportJson()).preview
        assertThat(preview.counts).isEqualTo(BackupCounts(recipes = 2, shoppingItems = 1, aiServices = 1))
        assertThat(preview.appVersion).isEqualTo("1.0.0")
        assertThat(preview.exportedAt).isNotNull()
    }

    @Test fun refusesOtherAppsNewerVersionsAndDamagedFiles() = runTest {
        seedA()
        val good = repoA.exportJson()
        assertThat(repoB.parse("""{"app":"Forkcast","schemaVersion":9}""")).isEqualTo(ParsedBackup.Rejected(RejectReason.NOT_FORKBOOK))
        assertThat(repoB.parse(good.replace("\"schemaVersion\": 1", "\"schemaVersion\": 2"))).isEqualTo(ParsedBackup.Rejected(RejectReason.NEWER_VERSION))
        assertThat(repoB.parse(good.replace("\"schemaVersion\": 1", "\"schemaVersion\": 0"))).isEqualTo(ParsedBackup.Rejected(RejectReason.OLD_VERSION))
        assertThat(repoB.parse("not json at all")).isEqualTo(ParsedBackup.Rejected(RejectReason.UNREADABLE))
        assertThat(repoB.parse(good.replace("\"servings\": 4.0", "\"servings\": \"many\""))).isEqualTo(ParsedBackup.Rejected(RejectReason.UNREADABLE))
        // A line pointing at a recipe that isn't in the file.
        assertThat(repoB.parse(good.replace("\"recipeId\": \"r2\"", "\"recipeId\": \"elsewhere\""))).isEqualTo(ParsedBackup.Rejected(RejectReason.UNREADABLE))
    }

    @Test fun aCoverPathOutsideTheCoversFolderNeverEntersTheDatabase() = runTest {
        seedA()
        val tricked = repoA.exportJson().replace("covers/aaaa-1111.jpg", "../shared_prefs/device.xml")
        val export = ok(tricked).export
        assertThat(export.recipes.first { it.id == "r1" }.coverImagePath).isNull()
    }

    @Test fun schemaFileMatchesExport() = runTest {
        seedA()
        val export = BackupJson.parseToJsonElement(repoA.exportJson()).jsonObject
        val schema = BackupJson.parseToJsonElement(exportSchema("forkbook-export-v1.json").readText()).jsonObject
        val defs = schema.getValue("\$defs").jsonObject

        assertThat(schema.getValue("properties").jsonObject.keys).containsExactlyElementsIn(export.keys)
        val tables = mapOf(
            "recipes" to "recipe", "ingredients" to "ingredient", "steps" to "step", "tags" to "tag", "recipeTags" to "recipeTag",
            "foods" to "food", "matchMemory" to "matchMemory", "shoppingItems" to "shoppingItem", "aisleMemory" to "aisleMemory",
            "aiProfiles" to "aiProfile", "usageRecords" to "usageRecord",
        )
        tables.forEach { (table, def) ->
            val row = export.getValue(table).jsonArray.first().jsonObject
            assertWithMessage(def).that(defs.getValue(def).jsonObject.getValue("properties").jsonObject.keys).containsExactlyElementsIn(row.keys)
        }
        val settingsDef = defs.getValue("settings").jsonObject.getValue("properties").jsonObject
        assertThat(settingsDef.keys).containsExactlyElementsIn(export.getValue("settings").jsonObject.keys)

        fun enumOf(vararg path: String): List<String> {
            var node: JsonObject = defs
            path.forEach { node = node.getValue(it).jsonObject }
            return node.getValue("enum").jsonArray.map { it.jsonPrimitive.content }
        }
        assertThat(enumOf("recipe", "properties", "origin")).containsExactlyElementsIn(Origin.entries.map { it.name })
        assertThat(enumOf("tag", "properties", "kind")).containsExactlyElementsIn(TagKind.entries.map { it.name })
        assertThat(enumOf("aisleMemory", "properties", "aisle")).containsExactlyElementsIn(Aisle.entries.map { it.name })
        assertThat(enumOf("aiProfile", "properties", "provider")).containsExactlyElementsIn(ProviderId.entries.map { it.name })
        fun examplesOf(vararg path: String): List<String> {
            var node: JsonObject = defs
            path.forEach { node = node.getValue(it).jsonObject }
            return node.getValue("examples").jsonArray.map { it.jsonPrimitive.content }
        }
        assertThat(examplesOf("recipe", "properties", "groupCuisine")).containsExactlyElementsIn(CuisineGroup.entries.map { it.id })
        assertThat(examplesOf("recipe", "properties", "groupType")).containsExactlyElementsIn(TypeGroup.entries.map { it.id })
    }

    /** The JSON Schema files next to Room's schemas; tests run from the module or the project folder. */
    private fun exportSchema(name: String): File =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .flatMap { sequenceOf(File(it, "schemas/export/$name"), File(it, "core/data/schemas/export/$name")) }
            .first { it.exists() }
}
