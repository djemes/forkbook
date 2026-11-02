package app.forkbook.core.data.nutrition

import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.MatchMemoryEntity
import app.forkbook.core.data.fooddb.FoodDatabase
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.domain.ingredient.IngredientNames
import app.forkbook.core.model.Food
import app.forkbook.core.model.FoodSource
import app.forkbook.core.network.FoodApiError
import app.forkbook.core.network.OffClient
import app.forkbook.core.network.UsdaClient
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Finds foods for ingredient names (NUT-3): match memory → curated synonyms → name search in the bundled
 * database, all offline. Online USDA and Open Food Facts are searched only when the user opens the match
 * picker and asks. No AI here; the AI fallback comes in Phase 5.
 */
@Singleton
class FoodRepository @Inject constructor(
    private val foodDb: FoodDatabase,
    db: ForkbookDatabase,
    private val usda: UsdaClient,
    private val off: OffClient,
    private val settings: SettingsRepository,
    private val clock: Clock,
) {
    private val bundled = BundledFoods(foodDb.foodDao())
    private val dao = db.nutritionDao()

    enum class Via { MEMORY, SYNONYM, SEARCH, AI_HINT }

    data class Match(val food: Food, val confidence: Double, val via: Via)

    /** The best offline food for [name], or null when nothing is a confident match. */
    suspend fun match(name: String): Match? {
        val key = IngredientNames.normalize(name)
        if (key.isBlank()) return null
        return remembered(key) ?: synonym(name) ?: bundled.ranked(name, 1).firstOrNull()
            ?.takeIf { it.second >= AUTO_MATCH_CONFIDENCE }
            ?.let { Match(it.first, it.second, Via.SEARCH) }
    }

    private suspend fun remembered(key: String): Match? = dao.remembered(key)?.let { id -> food(id) }?.let { Match(it, 1.0, Via.MEMORY) }

    private suspend fun synonym(name: String): Match? = IngredientNames.lookupKeys(name).firstNotNullOfOrNull { k ->
        bundled.synonym(k)
    }?.let { Match(it, SYNONYM_CONFIDENCE, Via.SYNONYM) }

    /**
     * The food for an AI's database-style name ("wheat flour, white, all-purpose", NUT-3): a confident match as for any
     * name, else the best-ranked food whose name holds every word the AI gave. The AI names; the numbers stay USDA's.
     */
    suspend fun matchAiName(name: String): Match? {
        match(name)?.let { return it }
        val words = IngredientNames.searchWords(name).toSet()
        if (words.isEmpty()) return null
        return bundled.ranked(name, AI_HINT_CANDIDATES)
            .firstOrNull { (food, _) -> IngredientNames.searchWords(food.name).toSet().containsAll(words) }
            ?.let { Match(it.first, AI_HINT_CONFIDENCE, Via.AI_HINT) }
    }

    /** Bundled foods for the match picker, best first. */
    suspend fun searchLocal(query: String, limit: Int = PICKER_RESULTS): List<Food> = bundled.ranked(query, limit).map { it.first }

    /** What the online sources returned, and which failed and why. */
    data class OnlineResults(val foods: List<Food>, val errors: Map<FoodSource, FoodApiError>)

    /** USDA Branded and Open Food Facts, each when switched on in Settings › Food databases. */
    suspend fun searchOnline(query: String): OnlineResults = coroutineScope {
        val s = settings.settings.first().foodDatabases
        val usdaJob = if (s.usdaOnline) async { runCatching { usda.search(query, pageSize = PICKER_RESULTS) } } else null
        val offJob = if (s.openFoodFacts) async { runCatching { off.search(query, pageSize = PICKER_RESULTS) } } else null
        val results = listOfNotNull(usdaJob?.let { FoodSource.USDA to it.await() }, offJob?.let { FoodSource.OFF to it.await() })
        val errors = results.mapNotNull { (source, r) -> (r.exceptionOrNull() as? FoodApiError)?.let { source to it } }.toMap()
        results.firstNotNullOfOrNull { (_, r) -> r.exceptionOrNull()?.takeIf { it !is FoodApiError } }?.let { throw it }
        OnlineResults(results.flatMap { it.second.getOrDefault(emptyList()) }, errors)
    }

    /** A food by `food_cache` id: the snapshot when there is one, else the bundled database. */
    suspend fun food(id: String): Food? = dao.food(id)?.let(FoodMapping::fromEntity) ?: bundled.byId(id)

    suspend fun foods(ids: Collection<String>): Map<String, Food> {
        if (ids.isEmpty()) return emptyMap()
        val cached = dao.foods(ids.toList()).mapNotNull(FoodMapping::fromEntity).associateBy { it.id }
        val missing = ids.filter { it !in cached }
        return cached + missing.mapNotNull { id -> bundled.byId(id)?.let { id to it } }
    }

    /**
     * Stores [food] as a snapshot so saved recipes keep their numbers. Online foods get their full record
     * first, for the portions the search row lacks.
     */
    suspend fun snapshot(food: Food): Food {
        val full = if (food.source == FoodSource.USDA) runCatching { usda.food(food.sourceId) }.getOrNull() ?: food else food
        dao.insertFood(FoodMapping.toEntity(full, clock.now()))
        return dao.food(full.id)?.let(FoodMapping::fromEntity) ?: full
    }

    /** The user chose [food] for [name]: use it next time too (NUT-3). */
    suspend fun remember(name: String, food: Food) {
        val key = IngredientNames.normalize(name)
        if (key.isBlank()) return
        dao.remember(MatchMemoryEntity(key, food.id, clock.now()))
    }

    companion object {
        /** Below this, an automatic match is worse than asking the user. Tuned on the common-ingredient test. */
        const val AUTO_MATCH_CONFIDENCE = 0.45
        private const val SYNONYM_CONFIDENCE = 0.95
        private const val AI_HINT_CONFIDENCE = 0.6
        private const val AI_HINT_CANDIDATES = 10
        private const val PICKER_RESULTS = 25
    }
}
