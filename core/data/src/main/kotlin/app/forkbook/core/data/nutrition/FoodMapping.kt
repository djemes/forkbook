package app.forkbook.core.data.nutrition

import app.forkbook.core.data.db.FoodCacheEntity
import app.forkbook.core.data.fooddb.FoodDbFood
import app.forkbook.core.data.fooddb.FoodDbPortion
import app.forkbook.core.model.Food
import app.forkbook.core.model.FoodSource
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.Nutrients
import app.forkbook.core.model.ServingSize
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Food ↔ `food_cache` rows and bundled rows. Nutrients are stored by `NutrientKey` name, like Forkcast's snapshots. */
internal object FoodMapping {
    private val json = Json { ignoreUnknownKeys = true }
    private val nutrientsSerializer = MapSerializer(String.serializer(), Double.serializer())
    private val portionsSerializer = ListSerializer(ServingSize.serializer())

    fun bundled(row: FoodDbFood, portions: List<FoodDbPortion>) = Food(
        source = FoodSource.USDA_BUNDLED,
        sourceId = row.fdcId.toString(),
        name = row.name,
        nutrientsPer100g = row.toNutrients(),
        // The database keeps USDA's "10 × rings = 60 g"; one unit is what the resolver weighs with.
        portions = portions.map { ServingSize(it.label, it.grams / it.amount.coerceAtLeast(MIN_AMOUNT)) },
        dataType = row.dataType,
    )

    fun toEntity(food: Food, now: Long) = FoodCacheEntity(
        id = food.id,
        source = food.source.name,
        sourceId = food.sourceId,
        name = food.name,
        brand = food.brand,
        nutrientsPer100gJson = json.encodeToString(nutrientsSerializer, food.nutrientsPer100g.mapKeys { it.key.name }),
        portionsJson = json.encodeToString(portionsSerializer, food.portions),
        fetchedAt = now,
    )

    /** A snapshot; unknown nutrient names (from a newer app's backup) are skipped. */
    fun fromEntity(e: FoodCacheEntity): Food? {
        val source = FoodSource.entries.firstOrNull { it.name == e.source } ?: return null
        val nutrients: Nutrients = runCatching { json.decodeFromString(nutrientsSerializer, e.nutrientsPer100gJson) }.getOrDefault(emptyMap())
            .mapNotNull { (k, v) -> NutrientKey.entries.firstOrNull { it.name == k }?.let { it to v } }
            .toMap()
        val portions = runCatching { json.decodeFromString(portionsSerializer, e.portionsJson) }.getOrDefault(emptyList())
        return Food(source, e.sourceId, e.name, e.brand, nutrients, portions)
    }

    private const val MIN_AMOUNT = 0.001
}
