package app.forkbook.core.network

import app.forkbook.core.model.Food
import app.forkbook.core.model.FoodSource
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.ServingSize
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import javax.inject.Inject

/** Supplies the user's FoodData Central key; null means "use DEMO_KEY". */
fun interface UsdaKeyProvider {
    suspend fun apiKey(): String?
}

/**
 * USDA FoodData Central online (NUT-1), ported from Forkcast. The bundled database covers Foundation,
 * SR Legacy and FNDDS offline; this is for Branded foods and anything newer. The key goes in the
 * X-Api-Key header, never the URL.
 */
class UsdaClient @Inject constructor(
    private val http: HttpClient,
    private val keys: UsdaKeyProvider,
) {
    suspend fun search(query: String, pageSize: Int = 25, dataTypes: List<String> = ALL_TYPES): List<Food> {
        val response = call {
            http.post("$BASE/foods/search") {
                header(KEY_HEADER, key())
                contentType(ContentType.Application.Json)
                setBody(UsdaSearchRequest(query, dataTypes, pageSize))
            }
        }
        return parse<UsdaSearchResponse>(response).foods.mapNotNull { it.toFood() }
    }

    /** Full record with portions; better data than the search row (no duplicate nutrients). */
    suspend fun food(fdcId: String): Food? {
        val response = call { http.get("$BASE/food/$fdcId") { header(KEY_HEADER, key()) } }
        if (response.status.value == 404) return null
        return parse<FoodDetail>(response).toFood()
    }

    /** Checks [key] with the smallest request FDC offers (one food); throws [FoodApiError] when it fails. */
    suspend fun testKey(key: String) {
        call {
            http.get("$BASE/foods/list") {
                header(KEY_HEADER, key)
                parameter("pageSize", 1)
            }
        }
    }

    private suspend fun key() = keys.apiKey()?.takeIf { it.isNotBlank() } ?: DEMO_KEY

    private suspend fun call(block: suspend () -> HttpResponse): HttpResponse {
        val r = foodCall(block)
        statusError(r.status.value)?.let { throw it }
        return r
    }

    @Suppress("TooGenericExceptionCaught") // Any parse failure is a bad response, whatever the serializer threw.
    private suspend inline fun <reified T> parse(r: HttpResponse): T = try {
        r.body<T>()
    } catch (e: Exception) {
        throw FoodApiError.BadResponse(e)
    }

    private fun statusError(code: Int): FoodApiError? = when (code) {
        401, 403 -> FoodApiError.InvalidKey()
        429 -> FoodApiError.RateLimited()
        in 500..599 -> FoodApiError.Server(code)
        else -> null
    }

    companion object {
        const val BASE = "https://api.nal.usda.gov/fdc/v1"
        const val DEMO_KEY = "DEMO_KEY"
        private const val KEY_HEADER = "X-Api-Key"
        val ALL_TYPES = listOf("Foundation", "SR Legacy", "Survey (FNDDS)", "Branded")

        /** FDC's data type names → the ones the bundled database uses, for ranking. */
        fun dataType(fdc: String?): String? = when (fdc) {
            "Foundation" -> "FOUNDATION"
            "SR Legacy" -> "SR_LEGACY"
            "Survey (FNDDS)" -> "FNDDS"
            "Branded" -> "BRANDED"
            else -> null
        }
    }
}

@Serializable
private data class UsdaSearchRequest(
    val query: String,
    val dataType: List<String>,
    val pageSize: Int,
)

@Serializable
private data class UsdaSearchResponse(val foods: List<UsdaSearchFood> = emptyList())

@Serializable
private data class UsdaSearchFood(
    val fdcId: Long,
    val description: String,
    val dataType: String? = null,
    val brandOwner: String? = null,
    val brandName: String? = null,
    val servingSize: Double? = null,
    val servingSizeUnit: String? = null,
    val householdServingFullText: String? = null,
    val foodNutrients: List<SearchNutrient> = emptyList(),
    val foodMeasures: List<SearchMeasure> = emptyList(),
) {
    fun toFood(): Food? {
        val nutrients = UsdaNutrientMap.map(foodNutrients.map { Triple(it.nutrientId, it.unitName, it.value) })
        if (nutrients.isEmpty()) return null
        val measures = foodMeasures.mapNotNull { m ->
            val grams = m.gramWeight ?: return@mapNotNull null
            m.disseminationText?.let { Portions.perOne(null, it, grams) }
        }
        val servings = brandedServing(servingSize, servingSizeUnit, householdServingFullText) + measures
        return usdaFood(fdcId, description, brandName ?: brandOwner, servings, nutrients, dataType)
    }
}

@Serializable
private data class SearchNutrient(val nutrientId: Int, val unitName: String? = null, val value: Double? = null)

@Serializable
private data class SearchMeasure(val disseminationText: String? = null, val gramWeight: Double? = null)

@Serializable
private data class FoodDetail(
    val fdcId: Long,
    val description: String,
    val dataType: String? = null,
    val brandOwner: String? = null,
    val brandName: String? = null,
    val servingSize: Double? = null,
    val servingSizeUnit: String? = null,
    val householdServingFullText: String? = null,
    val foodNutrients: List<DetailNutrient> = emptyList(),
    val foodPortions: List<Portion> = emptyList(),
) {
    fun toFood(): Food? {
        val nutrients = UsdaNutrientMap.map(foodNutrients.mapNotNull { n -> n.nutrient?.let { Triple(it.id, it.unitName, n.amount) } })
        if (nutrients.isEmpty()) return null
        val portions = foodPortions
            .sortedBy { it.sequenceNumber ?: Int.MAX_VALUE }
            .mapNotNull { it.toServing() }
        val servings = brandedServing(servingSize, servingSizeUnit, householdServingFullText) + portions
        return usdaFood(fdcId, description, brandName ?: brandOwner, servings, nutrients, dataType)
    }
}

@Serializable
private data class DetailNutrient(val nutrient: NutrientRef? = null, val amount: Double? = null)

@Serializable
private data class NutrientRef(val id: Int, val unitName: String? = null)

@Serializable
private data class Portion(
    val amount: Double? = null,
    val modifier: String? = null,
    val portionDescription: String? = null,
    val gramWeight: Double? = null,
    val measureUnit: MeasureUnitRef? = null,
    val sequenceNumber: Int? = null,
) {
    /**
     * FNDDS: `portionDescription` is the label ("1 cup, cooked"); its `modifier` is a numeric code.
     * SR Legacy and Foundation: amount + modifier ("cup, chopped") or the measure unit's name.
     */
    fun toServing(): ServingSize? {
        val grams = gramWeight?.takeIf { it > 0 } ?: return null
        portionDescription?.trim()?.takeIf { it.isNotEmpty() }?.let { return Portions.perOne(null, it, grams) }
        val unit = measureUnit?.name?.takeIf { it.isNotBlank() && it != "undetermined" }
        val mod = modifier?.trim()?.takeIf { it.isNotEmpty() && !it.all(Char::isDigit) }
        val label = listOfNotNull(unit, mod).joinToString(", ").ifEmpty { return null }
        return Portions.perOne(amount, label, grams)
    }
}

@Serializable
private data class MeasureUnitRef(val name: String? = null)

/** Branded foods state their serving in g (GRM) or ml (MLT); ml is treated as g (water density), as in Forkcast. */
private fun brandedServing(size: Double?, unit: String?, household: String?): List<ServingSize> {
    if (size == null || size <= 0) return emptyList()
    val u = unit?.uppercase()
    if (u != null && u !in setOf("G", "GRM", "ML", "MLT")) return emptyList()
    val label = household?.takeIf { it.isNotBlank() }?.let { Portions.split(it).second } ?: "serving"
    return listOf(ServingSize(label, size))
}

private fun usdaFood(
    fdcId: Long,
    description: String,
    brand: String?,
    servings: List<ServingSize>,
    nutrients: Map<NutrientKey, Double>,
    dataType: String?,
) = Food(
    source = FoodSource.USDA,
    sourceId = fdcId.toString(),
    name = description.trim(),
    brand = brand?.trim()?.takeIf { it.isNotEmpty() },
    nutrientsPer100g = nutrients,
    portions = servings.distinctBy { it.label.lowercase() },
    dataType = UsdaClient.dataType(dataType),
)
