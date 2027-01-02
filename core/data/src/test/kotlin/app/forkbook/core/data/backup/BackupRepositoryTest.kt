package app.forkbook.core.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.FakeAppLanguage
import app.forkbook.core.data.TestDb
import app.forkbook.core.data.db.AiProfileEntity
import app.forkbook.core.data.db.AisleMemoryEntity
import app.forkbook.core.data.db.ImportJobEntity
import app.forkbook.core.data.db.MatchMemoryEntity
import app.forkbook.core.data.db.ShoppingNameRuleEntity
import app.forkbook.core.data.db.UsageRecordEntity
import app.forkbook.core.data.imports.decodeDraft
import app.forkbook.core.data.imports.encode
import app.forkbook.core.data.plan.PlanData
import app.forkbook.core.data.settings.AppSettings
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.LibraryView
import app.forkbook.core.data.settings.PantrySettings
import app.forkbook.core.data.settings.PlanningSettings
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.CookState
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.DietFocus
import app.forkbook.core.model.DietRule
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.Equipment
import app.forkbook.core.model.FixedMeal
import app.forkbook.core.model.GroupCorrection
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.LibraryGrouping
import app.forkbook.core.model.LibraryLayout
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.LibrarySort
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealSlot
import app.forkbook.core.model.MealStorage
import app.forkbook.core.model.Origin
import app.forkbook.core.model.PantryMode
import app.forkbook.core.model.PdfPictureRef
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.Rating
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.RecipeSource
import app.forkbook.core.model.ShoppingView
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.Step
import app.forkbook.core.model.Tag
import app.forkbook.core.model.TagKind
import app.forkbook.core.model.TasteKind
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteSignalKind
import app.forkbook.core.model.TasteState
import app.forkbook.core.model.TasteSubject
import app.forkbook.core.model.TierLabel
import app.forkbook.core.model.TypeGroup
import app.forkbook.core.model.UnitSystem
import app.forkbook.core.model.WeekDays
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
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BackupRepositoryTest {

    /** The phone that's backed up, and the one the backup is restored on. */
    private val a = TestDb()
    private val b = TestDb()
    private val settingsA = settingsStore()
    private val settingsB = settingsStore()
    private val languageA = FakeAppLanguage()
    private val languageB = FakeAppLanguage()

    /** Both phones' DevicePrefs share one file here (one test context); each keeps its own state in memory. */
    private val prefsA = DevicePrefs(a.context)
    private val prefsB = DevicePrefs(b.context)
    private val repoA = RoomBackupRepository(a.context, a.db, settingsA, { a.now }, "1.0.0", prefsA, languageA).also { it.zone = ZoneOffset.UTC }
    private val repoB = RoomBackupRepository(b.context, b.db, settingsB, { b.now }, "1.0.0", prefsB, languageB).also { it.zone = ZoneOffset.UTC }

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
        a.cooking.run {
            markCooked("r1", null)
            setRating("r1", Rating.LOVED)
        }
        a.shopping.addText("Olive oil")
        a.planSetup.saveSlot(MealSlot(MealKind.LUNCH, WeekDays.WORKDAYS, 30))
        a.planSetup.saveFixed(FixedMeal("work", "Work lunch", MealKind.LUNCH, WeekDays.WORKDAYS, 700.0))
        a.plan.addRecipe("r1", DAY, MealKind.DINNER)
        a.taste.set(TasteRule(TasteKind.NEVER, TasteSubject.FOOD, "peanuts"))
        a.db.nutritionDao().remember(MatchMemoryEntity("red lentil", "USDA_BUNDLED:172420", 1_000))
        a.db.backupDao().upsertAisleMemory(listOf(AisleMemoryEntity("olive oil", Aisle.PANTRY, 1_000)))
        a.db.backupDao().upsertShoppingNameRules(listOf(ShoppingNameRuleEntity("scallion", "green onion", false, 1_000)))
        a.db.backupDao().upsertAiProfiles(listOf(profile("p1", baseUrl = null, provider = ProviderId.GEMINI)))
        a.db.backupDao().upsertUsageRecords(
            listOf(UsageRecordEntity("2026-11-01|p1|m", "2026-11-01", "p1", ProviderId.GEMINI, "m", 3, 2, 0, 1, 100, 50, 1_000, 1_000)),
        )
        settingsA.updateData {
            it.copy(
                units = UnitSystem.US,
                shoppingView = ShoppingView.A_TO_Z,
                pantry = PantrySettings(PantryMode.COLLAPSE, listOf("salt")),
                planning = PlanningSettings(setUp = true, budgetKcal = 2_000.0, proteinG = 120.0, dietRule = DietRule.VEGETARIAN, missingEquipment = setOf(Equipment.GRILL)),
            )
        }
    }

    private fun profile(id: String, baseUrl: String?, provider: ProviderId = ProviderId.OPENAI_COMPAT, updatedAt: Long = 1_000) =
        AiProfileEntity(id, "Service $id", provider, "m", baseUrl, TierLabel.FREE, 0, true, false, null, 1_000, updatedAt)

    private fun ok(text: String) = repoB.parse(text) as ParsedBackup.Ok

    private fun job(id: String, status: ImportStatus, draft: RecipeDraft?, kind: ImportKind = ImportKind.URL) =
        ImportJobEntity(id, createdAt = 2_000, kind = kind, input = "https://example.com/$id", status = status, draftJson = draft?.let(::encode))

    private fun draft(title: String, cover: String? = null, pdf: PdfPictureRef? = null) = RecipeDraft(
        title = title,
        servings = 2.0,
        ingredients = listOf(DraftIngredient("2 eggs")),
        steps = listOf(DraftStep("Whisk.")),
        coverPath = cover,
        pdfPicture = pdf,
    )

    /** The rows as sets: tables are read without an order. */
    private fun ForkbookExport.rows() = listOf(
        recipes, ingredients, steps, tags, recipeTags, foods, matchMemory, shoppingItems, aisleMemory, shoppingNameRules, aiProfiles, usageRecords,
        tasteSignals, mealSlots, fixedMeals, planCooks, planEntries, tasteRules,
    ).map { it.toSet() }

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

    /** Pins (LIB-13) travel in backups; Merge keeps this phone's pins and puts the file's new pinned recipes below them. */
    @Test fun pinsTravelAndMergeKeepsThisPhonesFirst() = runTest {
        seedA()
        a.repository.pin(listOf("r1"))
        a.repository.pin(listOf("r2"))
        val file = ok(repoA.exportJson()).export
        repoB.import(file, ImportMode.REPLACE)
        assertThat(b.repository.get("r2")!!.pinOrder!!).isLessThan(b.repository.get("r1")!!.pinOrder!!)
        // A file from before pins existed reads as nothing pinned.
        val json = BackupJson.parseToJsonElement(repoA.exportJson()).jsonObject
        val older = JsonObject(json + ("recipes" to JsonArray(json.getValue("recipes").jsonArray.map { JsonObject(it.jsonObject - "pinOrder") }))).toString()
        repoB.import(ok(older).export, ImportMode.REPLACE)
        assertThat(b.repository.get("r1")!!.pinOrder).isNull()

        val c = TestDb()
        val repoC = RoomBackupRepository(c.context, c.db, settingsStore(), { c.now }, "1.0.0", DevicePrefs(c.context), FakeAppLanguage())
        c.now = 500
        c.repository.save(recipe("r1", "Old focaccia", listOf("flour")))
        c.repository.save(recipe("only-c", "Pancakes", listOf("2 eggs")))
        c.repository.pin(listOf("only-c"))
        repoC.import(file, ImportMode.MERGE)
        val pinned = c.library.library(LibraryQuery()).filter { it.isPinned }.sortedBy { it.pinOrder }.map { it.id }
        // r1 came from the file but this phone had it unpinned: a pin isn't an edit, so it stays unpinned.
        assertThat(pinned).containsExactly("only-c", "r2").inOrder()
        c.close()
    }

    /** 1.0's backup (schema 3) restores in full: its recipes come in unrated. */
    @Test fun aVersionThreeBackupRestoresInFull() = runTest {
        seedA()
        val json = BackupJson.parseToJsonElement(repoA.exportJson()).jsonObject
        val recipes = JsonArray(json.getValue("recipes").jsonArray.map { JsonObject(it.jsonObject - "rating") })
        val v3 = JsonObject(json - "tasteSignals" - "tasteRules" + ("recipes" to recipes) + ("schemaVersion" to JsonPrimitive(3))).toString()
        val parsed = ok(v3)
        assertThat(parsed.preview.olderRecipes).isEqualTo(0)
        repoB.import(parsed.export, ImportMode.REPLACE)
        assertThat(b.repository.get("r1")!!.timesCooked).isEqualTo(1)
        assertThat(b.repository.get("r1")!!.rating).isNull()
        assertThat(b.repository.get("r2")!!.ingredients).isEqualTo(a.repository.get("r2")!!.ingredients)
        assertThat(b.db.backupDao().tasteSignals()).isEmpty()
    }

    /** 1.1.0-beta.1's backup (schema 4) restores in full, with an empty plan. */
    @Test fun aVersionFourBackupRestoresInFull() = runTest {
        seedA()
        val json = BackupJson.parseToJsonElement(repoA.exportJson()).jsonObject
        val items = JsonArray(json.getValue("shoppingItems").jsonArray.map { JsonObject(it.jsonObject - "cookId") })
        val settings = JsonObject(json.getValue("settings").jsonObject - "planning")
        val plan = setOf("mealSlots", "fixedMeals", "planCooks", "planEntries", "tasteRules")
        val v4 = JsonObject(json - plan + mapOf("shoppingItems" to items, "settings" to settings, "schemaVersion" to JsonPrimitive(4))).toString()
        repoB.import(ok(v4).export, ImportMode.REPLACE)
        assertThat(b.repository.get("r1")!!.rating).isEqualTo(Rating.LOVED)
        assertThat(b.shopping.items.first()).hasSize(1)
        assertThat(b.plan.read(DAY)).isEqualTo(PlanData())
        assertThat(settingsB.data.first().planning).isEqualTo(PlanningSettings())
    }

    /** 1.1.0-beta.3's backup (schema 5) restores in full, with nothing known about taste and no diet style. */
    @Test fun aVersionFiveBackupRestoresInFull() = runTest {
        seedA()
        val json = BackupJson.parseToJsonElement(repoA.exportJson()).jsonObject
        val settings = json.getValue("settings").jsonObject
        val added = setOf("dietRule", "dietFocus", "missingEquipment", "weekdayMinutes", "weekendMinutes", "cookTwice")
        val planning = JsonObject(settings.getValue("planning").jsonObject - added)
        val v5 = JsonObject(json - "tasteRules" + mapOf("settings" to JsonObject(settings + ("planning" to planning)), "schemaVersion" to JsonPrimitive(5))).toString()
        repoB.import(ok(v5).export, ImportMode.REPLACE)
        assertThat(b.plan.read(DAY)).isEqualTo(a.plan.read(DAY))
        assertThat(b.taste.rules.first()).isEmpty()
        assertThat(settingsB.data.first().planning).isEqualTo(settingsA.data.first().planning.copy(dietRule = null, missingEquipment = emptySet()))
    }

    /** What's known about taste (PLAN-16): on Merge the later word on a food wins. */
    @Test fun tastesTravelAndTheLatestWins() = runTest {
        seedA()
        b.now = 500
        b.taste.set(TasteRule(TasteKind.LIKE, TasteSubject.FOOD, "#PEANUTS"))
        b.taste.set(TasteRule(TasteKind.LIKE, TasteSubject.CUISINE, "ITALIAN"))
        repeat(2) { repoB.import(ok(repoA.exportJson()).export, ImportMode.MERGE) }
        assertThat(b.taste.rules.first().map { it.value to it.kind }).containsExactly("#PEANUTS" to TasteKind.NEVER, "ITALIAN" to TasteKind.LIKE)
    }

    /** The plan (PLAN-3): Merge fills the meals this phone has nothing for and never touches one it has. */
    @Test fun mergeKeepsThisPhonesMeals() = runTest {
        seedA()
        a.plan.addRecipe("r2", DAY.plusDays(1), MealKind.DINNER, servings = 2.0)
        val batch = a.plan.read(DAY).cooks.last()
        a.plan.addLeftover(batch.id, DAY.plusDays(2), MealKind.DINNER)
        b.repository.save(recipe("only-b", "Pancakes", listOf("2 eggs")))
        b.plan.addRecipe("only-b", DAY, MealKind.DINNER)
        val file = ok(repoA.exportJson()).export
        repeat(2) { repoB.import(file, ImportMode.MERGE) }
        val merged = b.plan.read(DAY)
        assertThat(merged.meals.map { it.title }).containsExactly("Pancakes", "Lentil soup", "Lentil soup").inOrder()
        // r1's cook was for the meal this phone already had.
        assertThat(merged.cooks.map { it.title }).containsExactly("Pancakes", "Lentil soup")
        assertThat(merged.fixed.map { it.name }).containsExactly("Work lunch")
        assertThat(merged.slots.first { it.kind == MealKind.LUNCH }.plannedDays).isEqualTo(WeekDays.WORKDAYS)
    }

    @Test fun aPlanWithADayOrCookThatIsntOneIsRefused() = runTest {
        seedA()
        val export = repoA.export()
        fun refused(changed: ForkbookExport) =
            assertThat(repoB.parse(BackupJson.encodeToString(ForkbookExport.serializer(), changed))).isEqualTo(ParsedBackup.Rejected(RejectReason.UNREADABLE))
        refused(export.copy(planCooks = emptyList()))
        refused(export.copy(planEntries = export.planEntries.map { it.copy(date = "soon") }))
        assertThat(ok(repoA.exportJson()).preview.counts.plannedMeals).isEqualTo(1)
    }

    /** Ratings (LIB-9): on Merge the one given last wins, whichever copy of the recipe is newer, and so does taking one back. */
    @Test fun theLatestRatingWinsOnMerge() = runTest {
        seedA()
        val recordA = a.cooking
        val recordB = b.cooking
        repoB.import(ok(repoA.exportJson()).export, ImportMode.REPLACE)
        assertThat(b.repository.get("r1")!!.rating).isEqualTo(Rating.LOVED)

        // This phone rated r1 later; the file's copy of the recipe was edited after that.
        b.now = 2_000
        recordB.setRating("r1", Rating.NOT_AGAIN)
        a.now = 3_000
        a.repository.save(a.repository.get("r1")!!.copy(title = "Better focaccia"))
        repoB.import(ok(repoA.exportJson()).export, ImportMode.MERGE)
        assertThat(b.repository.get("r1")!!.title).isEqualTo("Better focaccia")
        assertThat(b.repository.get("r1")!!.rating).isEqualTo(Rating.NOT_AGAIN)

        // The file's rating is the later one now, on a recipe that isn't newer; then it's taken back.
        a.now = 4_000
        recordA.setRating("r1", Rating.LIKED)
        repoB.import(ok(repoA.exportJson()).export, ImportMode.MERGE)
        assertThat(b.repository.get("r1")!!.rating).isEqualTo(Rating.LIKED)
        a.now = 5_000
        recordA.setRating("r1", null)
        repoB.import(ok(repoA.exportJson()).export, ImportMode.MERGE)
        assertThat(b.repository.get("r1")!!.rating).isNull()
        // One cooking and one rating, however often the file came in.
        assertThat(b.db.backupDao().tasteSignals().map { it.kind }).containsExactly(TasteSignalKind.COOKED, TasteSignalKind.RATED)
    }

    /** A recipe's video link (Phase 8.15) travels in backups; a file from before videos reads as none. */
    @Test fun videoLinksTravel() = runTest {
        seedA()
        a.repository.save(a.repository.get("r1")!!.copy(videoUrl = "https://www.youtube.com/watch?v=aaaaaaaaaaa"))
        val json = BackupJson.parseToJsonElement(repoA.exportJson()).jsonObject
        repoB.import(ok(json.toString()).export, ImportMode.REPLACE)
        assertThat(b.repository.get("r1")!!.videoUrl).isEqualTo("https://www.youtube.com/watch?v=aaaaaaaaaaa")
        assertThat(b.repository.get("r2")!!.videoUrl).isNull()
        val older = JsonObject(json + ("recipes" to JsonArray(json.getValue("recipes").jsonArray.map { JsonObject(it.jsonObject - "videoUrl") }))).toString()
        repoB.import(ok(older).export, ImportMode.REPLACE)
        assertThat(b.repository.get("r1")!!.videoUrl).isNull()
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

    /** 8.14: the Library's list or grid, sort and Group by travel in the settings; Replace and first run's Restore bring them back. */
    @Test fun libraryViewTravelsInTheSettings() = runTest {
        seedA()
        val view = LibraryView(LibraryLayout.GRID, LibrarySort.TITLE, LibraryGrouping.TYPE)
        settingsA.updateData { it.copy(library = view) }
        val file = ok(repoA.exportJson()).export
        repoB.import(file, ImportMode.MERGE)
        assertThat(settingsB.data.first().library).isEqualTo(LibraryView())
        repoB.import(file, ImportMode.REPLACE)
        assertThat(settingsB.data.first().library).isEqualTo(view)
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
        assertThat(preview.counts).isEqualTo(BackupCounts(recipes = 2, shoppingItems = 1, aiServices = 1, plannedMeals = 1))
        assertThat(preview.appVersion).isEqualTo("1.0.0")
        assertThat(preview.exportedAt).isNotNull()
    }

    @Test fun refusesOtherAppsNewerVersionsAndDamagedFiles() = runTest {
        seedA()
        val good = repoA.exportJson()
        assertThat(repoB.parse("""{"app":"Forkcast","schemaVersion":9}""")).isEqualTo(ParsedBackup.Rejected(RejectReason.NOT_FORKBOOK))
        assertThat(repoB.parse(good.replace(SCHEMA, "\"schemaVersion\": ${ForkbookExport.SCHEMA_VERSION + 1}"))).isEqualTo(ParsedBackup.Rejected(RejectReason.NEWER_VERSION))
        assertThat(repoB.parse(good.replace(SCHEMA, "\"schemaVersion\": 0"))).isEqualTo(ParsedBackup.Rejected(RejectReason.OLD_VERSION))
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

    @Test fun recipesWaitingForReviewTravelWithTheirPictures() = runTest {
        val dao = a.db.importDao()
        dao.upsert(job("review", ImportStatus.READY_FOR_REVIEW, draft("Omelette", cover = "covers/bbbb-2222.jpg")))
        dao.upsert(job("queued", ImportStatus.QUEUED, null))
        dao.upsert(job("saved", ImportStatus.SAVED, draft("Saved one")))
        dao.upsert(job("pictures", ImportStatus.READY_FOR_REVIEW, draft("Not a recipe"), kind = ImportKind.PICTURES))

        val parsed = ok(repoA.exportJson())
        assertThat(parsed.export.imports.map { it.id }).containsExactly("review")
        assertThat(parsed.preview.counts.reviews).isEqualTo(1)

        val summary = repoB.import(parsed.export, ImportMode.MERGE)
        assertThat(summary.added).isEqualTo(1)
        val restored = b.db.importDao().job("review")!!
        assertThat(restored.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(restored.kind).isEqualTo(ImportKind.URL)
        assertThat(decodeDraft(restored.draftJson)!!.title).isEqualTo("Omelette")
        // Its picture is kept from the zip once the restore is done.
        assertThat(repoB.coversInUse()).contains("covers/bbbb-2222.jpg")

        // Already here: merged again, it's left as it is, whatever happened to it on this phone.
        b.db.importDao().upsert(restored.copy(status = ImportStatus.DISCARDED))
        val again = repoB.import(parsed.export, ImportMode.MERGE)
        assertThat(again.added).isEqualTo(0)
        assertThat(again.unchanged).isEqualTo(1)
        assertThat(b.db.importDao().job("review")!!.status).isEqualTo(ImportStatus.DISCARDED)
    }

    @Test fun replaceKeepsThisPhonesImportsAndAddsTheFiles() = runTest {
        b.db.importDao().upsert(job("mine", ImportStatus.QUEUED, null))
        a.db.importDao().upsert(job("theirs", ImportStatus.READY_FOR_REVIEW, draft("Pancakes")))
        repoB.import(ok(repoA.exportJson()).export, ImportMode.REPLACE)
        assertThat(b.db.importDao().job("mine")).isNotNull()
        assertThat(b.db.importDao().job("theirs")!!.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
    }

    @Test fun aReviewWhosePictureWasToComeFromAPdfSaysItCouldntBeHad() = runTest {
        a.db.importDao().upsert(job("pdf", ImportStatus.READY_FOR_REVIEW, draft("Tart", pdf = PdfPictureRef("1234abcd", 12)), kind = ImportKind.TEXT))
        repoB.import(ok(repoA.exportJson()).export, ImportMode.MERGE)
        val restored = decodeDraft(b.db.importDao().job("pdf")!!.draftJson)!!
        assertThat(restored.pdfPicture).isNull()
        assertThat(restored.pictureFailed).isTrue()
    }

    @Test fun aReviewsPictureOutsideTheCoversFolderAndAnUnreadableDraftStayBehind() = runTest {
        a.db.importDao().upsert(job("r", ImportStatus.READY_FOR_REVIEW, draft("Soup", cover = "covers/cccc-3333.jpg")))
        a.db.importDao().upsert(job("bad", ImportStatus.READY_FOR_REVIEW, draft("Stew")))
        val tricked = repoA.exportJson()
            .replace("covers/cccc-3333.jpg", "../shared_prefs/device.xml")
            .replace("\"title\": \"Stew\"", "\"title\": {\"no\": 1}")
        val export = ok(tricked).export
        assertThat(export.imports.map { it.id }).containsExactly("r")
        repoB.import(export, ImportMode.MERGE)
        assertThat(decodeDraft(b.db.importDao().job("r")!!.draftJson)!!.coverPath).isNull()
    }

    @Test fun replaceSetsTheFilesLanguageAndMergeKeepsThisPhones() = runTest {
        languageA.tag = "pt-BR"
        val file = ok(repoA.exportJson()).export
        assertThat(file.appLanguage).isEqualTo(LanguageChoice("pt-BR"))

        assertThat(repoB.import(file, ImportMode.MERGE).languageChanged).isFalse()
        assertThat(languageB.tag).isNull()
        assertThat(repoB.import(file, ImportMode.REPLACE).languageChanged).isTrue()
        assertThat(languageB.tag).isEqualTo("pt-BR")
        assertThat(repoB.import(file, ImportMode.REPLACE).languageChanged).isFalse()

        // "Follow the device" travels too; a file that doesn't say leaves the language alone.
        languageA.tag = null
        repoB.import(ok(repoA.exportJson()).export, ImportMode.REPLACE)
        assertThat(languageB.tag).isNull()
        languageB.tag = "en"
        repoB.import(file.copy(appLanguage = null), ImportMode.REPLACE)
        assertThat(languageB.tag).isEqualTo("en")
    }

    @Test fun keepAnswersJoinThisPhones() = runTest {
        prefsA.update { it.copy(keptHeadings = setOf("r1/i0", "r1/i2")) }
        prefsB.update { it.copy(keptHeadings = setOf("mine/i1")) }
        val file = ok(repoA.exportJson()).export
        assertThat(file.keptHeadings).containsExactly("r1/i0", "r1/i2").inOrder()
        repoB.import(file, ImportMode.MERGE)
        assertThat(prefsB.state.value.keptHeadings).containsExactly("r1/i0", "r1/i2", "mine/i1")
    }

    /**
     * Rule 15 with the clean break (Phase 8.17, owner 2026-11-10): a backup from beta.3 and before (schema 1) still
     * restores everything but its recipes, which are in the older format, and changes none of schema 2's parts.
     */
    @Test fun aVersionOneBackupRestoresAllButItsRecipes() = runTest {
        seedA()
        val json = BackupJson.parseToJsonElement(repoA.exportJson()).jsonObject
        val v1 = JsonObject(json - "imports" - "appLanguage" - "keptHeadings" + ("schemaVersion" to JsonPrimitive(1))).toString()
        languageB.tag = "en"
        prefsB.update { it.copy(keptHeadings = setOf("mine/i1")) }
        val parsed = ok(v1)
        assertThat(parsed.preview.olderRecipes).isEqualTo(2)
        assertThat(parsed.preview.counts.recipes).isEqualTo(0)
        val summary = repoB.import(parsed.export, ImportMode.REPLACE)
        // The typed shopping item and the AI service.
        assertThat(summary.added).isEqualTo(1 + 1)
        assertThat(languageB.tag).isEqualTo("en")
        assertThat(prefsB.state.value.keptHeadings).containsExactly("mine/i1")
        assertThat(b.repository.get("r1")).isNull()
        assertThat(b.db.backupDao().matchMemory().map { it.key }).containsExactly("red lentil")
    }

    /** A beta's backup (schema 2): recipes, their shopping lines and the recipes waiting for review stay out; the rest comes in. */
    @Test fun aVersionTwoBackupRestoresAllButItsRecipes() = runTest {
        seedA()
        a.shopping.addFromRecipe(a.repository.get("r2")!!, a.repository.get("r2")!!.ingredients.map { it.id }.toSet(), 4.0)
        a.db.importDao().upsert(job("review", ImportStatus.READY_FOR_REVIEW, draft("Omelette")))
        val json = BackupJson.parseToJsonElement(repoA.exportJson()).jsonObject
        val v2 = JsonObject(json + ("schemaVersion" to JsonPrimitive(2))).toString()
        val parsed = ok(v2)
        assertThat(parsed.preview.olderRecipes).isEqualTo(2 + 1)
        val export = parsed.export
        assertThat(export.recipes + export.ingredients + export.steps + export.tags + export.recipeTags + export.imports).isEmpty()
        assertThat(export.shoppingItems.map { it.text }).containsExactly("Olive oil")
        // Only the foods a remembered match points to; the recipes' own snapshots stay out.
        assertThat(export.matchMemory.map { it.foodId }).containsAtLeastElementsIn(export.foods.map { it.id })
        assertThat(export.aisleMemory).isNotEmpty()
        assertThat(export.aiProfiles).hasSize(1)
        assertThat(export.settings!!.units).isEqualTo(UnitSystem.US)
        repoB.import(export, ImportMode.MERGE)
        assertThat(b.db.backupDao().recipes()).isEmpty()
        assertThat(b.db.backupDao().shoppingItems().map { it.text }).containsExactly("Olive oil")
    }

    /** Schema 3 keeps a line's parts, a recipe's yield in parts and a step's timer (Phase 8.17). */
    @Test fun formatTwoPartsTravel() = runTest {
        a.repository.save(
            recipe("r9", "Cookies", listOf("3 tbsp lemon juice (bottled is fine)")).copy(
                yieldText = "24 cookies",
                yieldAmount = 24.0,
                yieldLabel = "cookies",
                unitSystem = UnitSystem.US,
                steps = listOf(Step("r9-s0", "Bake until golden.", timerSeconds = 720)),
            ),
        )
        val parsed = ok(repoA.exportJson())
        assertThat(parsed.preview.olderRecipes).isEqualTo(0)
        repoB.import(parsed.export, ImportMode.REPLACE)
        val back = b.repository.get("r9")!!
        assertThat(back.yieldAmount).isEqualTo(24.0)
        assertThat(back.unitSystem).isEqualTo(UnitSystem.US)
        assertThat(back.steps.single().timerSeconds).isEqualTo(720)
        val line = back.ingredients.single()
        assertThat(line.canonicalName).isEqualTo("lemon juice")
        assertThat(line.note).isEqualTo("bottled is fine")
        assertThat(line.buy).isEqualTo(app.forkbook.core.model.BuyItem("lemon", 1.5, estimate = true))
        assertThat(line.aisle).isEqualTo(Aisle.PRODUCE)
        assertThat(back.ingredients).isEqualTo(a.repository.get("r9")!!.ingredients)
    }

    @Test fun schemaFileMatchesExport() = runTest {
        seedA()
        a.db.importDao().upsert(job("review", ImportStatus.READY_FOR_REVIEW, draft("Omelette")))
        val export = BackupJson.parseToJsonElement(repoA.exportJson()).jsonObject
        val schema = BackupJson.parseToJsonElement(exportSchema("forkbook-export-v6.json").readText()).jsonObject
        val defs = schema.getValue("\$defs").jsonObject

        assertThat(schema.getValue("properties").jsonObject.keys).containsExactlyElementsIn(export.keys)
        val tables = mapOf(
            "recipes" to "recipe", "ingredients" to "ingredient", "steps" to "step", "tags" to "tag", "recipeTags" to "recipeTag",
            "foods" to "food", "matchMemory" to "matchMemory", "shoppingItems" to "shoppingItem", "aisleMemory" to "aisleMemory",
            "aiProfiles" to "aiProfile", "usageRecords" to "usageRecord", "imports" to "reviewImport", "tasteSignals" to "tasteSignal",
            "mealSlots" to "mealSlot", "fixedMeals" to "fixedMeal", "planCooks" to "planCook", "planEntries" to "planEntry", "tasteRules" to "tasteRule",
        )
        tables.forEach { (table, def) ->
            val row = export.getValue(table).jsonArray.first().jsonObject
            assertWithMessage(def).that(defs.getValue(def).jsonObject.getValue("properties").jsonObject.keys).containsExactlyElementsIn(row.keys)
        }
        val settingsDef = defs.getValue("settings").jsonObject.getValue("properties").jsonObject
        assertThat(settingsDef.keys).containsExactlyElementsIn(export.getValue("settings").jsonObject.keys)
        val languageDef = defs.getValue("languageChoice").jsonObject.getValue("properties").jsonObject
        assertThat(languageDef.keys).containsExactlyElementsIn(export.getValue("appLanguage").jsonObject.keys)
        assertThat(schema.getValue("properties").jsonObject.getValue("schemaVersion").jsonObject.getValue("enum").jsonArray.single().jsonPrimitive.content)
            .isEqualTo(ForkbookExport.SCHEMA_VERSION.toString())

        fun enumOf(vararg path: String): List<String> {
            var node: JsonObject = defs
            path.forEach { node = node.getValue(it).jsonObject }
            return node.getValue("enum").jsonArray.map { it.jsonPrimitive.content }
        }
        assertThat(enumOf("recipe", "properties", "origin")).containsExactlyElementsIn(Origin.entries.map { it.name })
        assertThat(enumOf("tag", "properties", "kind")).containsExactlyElementsIn(TagKind.entries.map { it.name })
        assertThat(enumOf("tasteSignal", "properties", "kind")).containsExactlyElementsIn(TasteSignalKind.entries.map { it.name })
        assertThat(enumOf("tasteRule", "properties", "kind")).containsExactlyElementsIn(TasteKind.entries.map { it.name })
        assertThat(enumOf("tasteRule", "properties", "subject")).containsExactlyElementsIn(TasteSubject.entries.map { it.name })
        assertThat(enumOf("tasteRule", "properties", "state")).containsExactlyElementsIn(TasteState.entries.map { it.name })
        val planningDef = settingsDef.getValue("planning").jsonObject.getValue("properties").jsonObject
        assertThat(planningDef.keys).containsExactlyElementsIn(export.getValue("settings").jsonObject.getValue("planning").jsonObject.keys)
        assertThat(enumOf("settings", "properties", "planning", "properties", "dietRule") - "null").containsExactlyElementsIn(DietRule.entries.map { it.name })
        assertThat(enumOf("settings", "properties", "planning", "properties", "dietFocus") - "null").containsExactlyElementsIn(DietFocus.entries.map { it.name })
        assertThat(enumOf("settings", "properties", "planning", "properties", "missingEquipment", "items")).containsExactlyElementsIn(Equipment.entries.map { it.name })
        assertThat(enumOf("planEntry", "properties", "meal")).containsExactlyElementsIn(MealKind.entries.map { it.name })
        assertThat(enumOf("planEntry", "properties", "kind")).containsExactlyElementsIn(PlanEntryKind.entries.map { it.name })
        assertThat(enumOf("planEntry", "properties", "state")).containsExactlyElementsIn(PlanEntryState.entries.map { it.name })
        assertThat(enumOf("planEntry", "properties", "storage") - "null").containsExactlyElementsIn(MealStorage.entries.map { it.name })
        assertThat(enumOf("planCook", "properties", "state")).containsExactlyElementsIn(CookState.entries.map { it.name })
        assertThat(enumOf("recipe", "properties", "rating") - "null").containsExactlyElementsIn(Rating.entries.map { it.name })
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

    private companion object {
        /** A Monday. Tests run in 1970, so it's ahead. */
        val DAY: LocalDate = LocalDate.parse("1970-01-05")
        const val SCHEMA = "\"schemaVersion\": ${ForkbookExport.SCHEMA_VERSION}"
    }
}
