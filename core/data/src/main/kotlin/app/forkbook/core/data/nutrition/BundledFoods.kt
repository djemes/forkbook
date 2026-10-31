package app.forkbook.core.data.nutrition

import app.forkbook.core.data.fooddb.FoodDbDao
import app.forkbook.core.domain.ingredient.IngredientNames
import app.forkbook.core.domain.nutrition.FoodRanking
import app.forkbook.core.model.Food
import app.forkbook.core.model.FoodSource

/** Reads the bundled USDA database as [Food]s: by id, through synonyms, and by ranked name search. */
internal class BundledFoods(private val dao: FoodDbDao) {

    suspend fun food(fdcId: Long): Food? = dao.foods(listOf(fdcId)).firstOrNull()?.let { FoodMapping.bundled(it, dao.portions(fdcId)) }

    /** A `USDA_BUNDLED:<fdcId>` id, or null for other sources. */
    suspend fun byId(id: String): Food? {
        val prefix = FoodSource.USDA_BUNDLED.name + ":"
        if (!id.startsWith(prefix)) return null
        return id.removePrefix(prefix).toLongOrNull()?.let { food(it) }
    }

    suspend fun synonym(key: String): Food? = dao.synonym(key)?.let { food(it) }

    /** Name search, every word first, any word if that finds nothing; ranked by [FoodRanking], with confidence. */
    suspend fun ranked(query: String, limit: Int): List<Pair<Food, Double>> {
        val words = IngredientNames.searchWords(query).map { w -> w.filter { it.isLetterOrDigit() } }.filter { it.length > 1 }
        if (words.isEmpty()) return emptyList()
        val rows = dao.search(words.joinToString(" "), CANDIDATES).ifEmpty { dao.search(words.joinToString(" OR "), CANDIDATES) }
        val ranked = FoodRanking.rank(query, rows.map { FoodRanking.Candidate(it.fdcId.toString(), it.name, it.dataType, it.energyKcal != null) })
        val byId = rows.associateBy { it.fdcId.toString() }
        return ranked.take(limit).map { r ->
            val row = byId.getValue(r.candidate.id)
            FoodMapping.bundled(row, dao.portions(row.fdcId)) to r.confidence
        }
    }

    private companion object {
        const val CANDIDATES = 120
    }
}
