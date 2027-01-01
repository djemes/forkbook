package app.forkbook.core.data

import android.content.Context
import androidx.datastore.core.DataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.fooddb.FoodDatabase
import app.forkbook.core.data.fooddb.FoodDbFiles
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.nutrition.FoodRepository
import app.forkbook.core.data.nutrition.NutritionRepository
import app.forkbook.core.data.plan.PlanRepository
import app.forkbook.core.data.plan.PlanSetupRepository
import app.forkbook.core.data.plan.PlanShoppingRepository
import app.forkbook.core.data.plan.PlanSuggester
import app.forkbook.core.data.plan.PlanUpkeep
import app.forkbook.core.data.recipe.CookingRecord
import app.forkbook.core.data.recipe.LibraryRepository
import app.forkbook.core.data.recipe.RecipeGroupsRepository
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.taste.RecipeTraitsRepository
import app.forkbook.core.data.taste.TasteRepository
import app.forkbook.core.network.HttpClientFactory
import app.forkbook.core.network.OffClient
import app.forkbook.core.network.UsdaClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import java.io.File
import java.util.UUID

/**
 * An in-memory user database, the real bundled food database (copied from the APK's assets, as on a phone),
 * and repositories over them, with a clock the test moves by hand. The network answers 503 unless a test
 * passes its own [online] engine, so nothing ever leaves the machine.
 */
class TestDb(online: MockEngine? = null) {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db: ForkbookDatabase = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).build()
    val foodDb: FoodDatabase = shared(context)
    var now = 1_000L
    val covers = CoverImageStore(context)
    private val http = HttpClientFactory.create("Forkbook/test", online ?: MockEngine { respond("", HttpStatusCode.ServiceUnavailable) })
    val settings = SettingsRepository(
        DataStoreFactory.create(AppSettingsSerializer) { File(context.cacheDir, "settings-${UUID.randomUUID()}.json") },
    )
    val foods = FoodRepository(foodDb, db, UsdaClient(http) { "test-key" }, OffClient(http), settings) { now }
    val nutrition = NutritionRepository(foods)
    val repository = RecipeRepository(db, covers, { now }, nutrition)
    val library = LibraryRepository(db, RecipeGroupsRepository(db))
    val shopping = app.forkbook.core.data.shopping.ShoppingRepository(db, repository) { now }
    val taste = TasteRepository(db, settings) { now }
    val traits = RecipeTraitsRepository(db, RecipeGroupsRepository(db))
    val planUpkeep = PlanUpkeep(db, repository, nutrition) { now }
    val cooking = CookingRecord(db, { now }, planUpkeep)
    val plan = PlanRepository(db, planUpkeep, cooking, taste) { now }
    val suggester = PlanSuggester(db, library, traits, taste, plan, settings) { now }
    val planSetup = PlanSetupRepository(db, planUpkeep) { now }
    val planShopping = PlanShoppingRepository(db, repository, shopping) { now }
    val books = app.forkbook.core.data.imports.CookbookFiles(context)

    fun close() = db.close()

    companion object {
        private var foodDbInstance: FoodDatabase? = null

        /** Copying 5 MB per test is slow; one open copy serves every test in the run (it's read-only). */
        @Synchronized
        fun shared(context: Context): FoodDatabase = foodDbInstance?.takeIf { it.isOpen } ?: FoodDbFiles.open(context).also { foodDbInstance = it }
    }
}

/** Settings › Language in memory, for backups (Phase 8.12). */
class FakeAppLanguage(var tag: String? = null) : app.forkbook.core.data.settings.AppLanguageStore {
    override fun current(): String? = tag

    override fun set(tag: String?) {
        this.tag = tag
    }
}
