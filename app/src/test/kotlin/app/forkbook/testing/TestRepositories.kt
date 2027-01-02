package app.forkbook.testing

import android.content.Context
import androidx.datastore.core.DataStoreFactory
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
import app.forkbook.core.data.shopping.ShoppingRepository
import app.forkbook.core.data.taste.RecipeTraitsRepository
import app.forkbook.core.data.taste.TasteRepository
import app.forkbook.core.network.HttpClientFactory
import app.forkbook.core.network.OffClient
import app.forkbook.core.network.UsdaClient
import java.io.File
import java.util.UUID

/** Repositories over a test database and the real bundled food database. Online searches are never made. */
class TestRepositories(context: Context, db: ForkbookDatabase, now: () -> Long = { 1_000L }) {
    val settings = SettingsRepository(DataStoreFactory.create(AppSettingsSerializer) { File(context.cacheDir, "settings-${UUID.randomUUID()}.json") })
    private val http = HttpClientFactory.create("Forkbook/test")
    val foods = FoodRepository(foodDb(context), db, UsdaClient(http) { null }, OffClient(http), settings, now)
    val nutrition = NutritionRepository(foods)
    val recipes = RecipeRepository(db, CoverImageStore(context), now, nutrition)
    val shopping = ShoppingRepository(db, recipes, now)
    val taste = TasteRepository(db, settings, now)
    private val groups = RecipeGroupsRepository(db)
    val library = LibraryRepository(db, groups)
    val traits = RecipeTraitsRepository(db, groups)
    val planUpkeep = PlanUpkeep(db, recipes, nutrition, now)
    val cooking = CookingRecord(db, now, planUpkeep)
    val plan = PlanRepository(db, planUpkeep, cooking, taste, now)
    val suggester = PlanSuggester(db, library, traits, taste, plan, settings, now)
    val planSetup = PlanSetupRepository(db, planUpkeep, now)
    val planShopping = PlanShoppingRepository(db, recipes, shopping, now)

    companion object {
        private var shared: FoodDatabase? = null

        @Synchronized
        fun foodDb(context: Context): FoodDatabase = shared?.takeIf { it.isOpen } ?: FoodDbFiles.open(context).also { shared = it }
    }
}
