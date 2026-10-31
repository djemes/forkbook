package app.forkbook.core.network

import app.forkbook.core.model.Food
import app.forkbook.core.model.FoodSource
import app.forkbook.core.model.ServingSize
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import javax.inject.Inject

/**
 * Open Food Facts (NUT-1), ported from Forkcast: read-only, no key, descriptive User-Agent set on the client.
 * Product lookup uses API v2; text search uses search-a-licious (verified by Forkcast 2026-10-18).
 * Queried only, never bundled: its data is ODbL (planning/TECHNICAL_DECISIONS.md, research findings).
 */
class OffClient @Inject constructor(private val http: HttpClient) {

    /** A product by its printed code (EAN-13, UPC-A, EAN-8). */
    suspend fun product(code: String): Food? {
        val r = call { http.get("$PRODUCT_BASE/$code") { parameter("fields", FIELDS) } }
        if (r.status.value == 404) return null
        val body = parse<OffProductResponse>(r)
        return if (body.status == 1) body.product?.toFood(code) else null
    }

    suspend fun search(query: String, pageSize: Int = 20): List<Food> {
        val r = call {
            http.get(SEARCH_URL) {
                parameter("q", query)
                parameter("page_size", pageSize)
                parameter("fields", FIELDS)
            }
        }
        return parse<OffSearchResponse>(r).hits.mapNotNull { it.toFood(it.code) }
    }

    private suspend fun call(block: suspend () -> HttpResponse): HttpResponse {
        val r = foodCall(block)
        when (r.status.value) {
            429 -> throw FoodApiError.RateLimited()
            in 500..599 -> throw FoodApiError.Server(r.status.value)
        }
        return r
    }

    @Suppress("TooGenericExceptionCaught") // Any parse failure is a bad response, whatever the serializer threw.
    private suspend inline fun <reified T> parse(r: HttpResponse): T = try {
        r.body<T>()
    } catch (e: Exception) {
        throw FoodApiError.BadResponse(e)
    }

    companion object {
        const val PRODUCT_BASE = "https://world.openfoodfacts.org/api/v2/product"
        const val SEARCH_URL = "https://search.openfoodfacts.org/search"
        private const val FIELDS = "code,product_name,product_name_en,brands,serving_size,serving_quantity,nutriments"
    }
}

@Serializable
private data class OffProductResponse(val status: Int = 0, val product: OffProduct? = null)

@Serializable
private data class OffSearchResponse(val hits: List<OffProduct> = emptyList())

@Serializable
private data class OffProduct(
    val code: String? = null,
    @SerialName("product_name") val productName: String? = null,
    @SerialName("product_name_en") val productNameEn: String? = null,
    /** A comma-separated string from the product API, a list from search. */
    val brands: JsonElement? = null,
    @SerialName("serving_size") val servingSize: String? = null,
    @SerialName("serving_quantity") val servingQuantity: JsonElement? = null,
    val nutriments: JsonObject? = null,
) {
    fun toFood(codeFallback: String?): Food? {
        val name = (productName ?: productNameEn)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val code = code ?: codeFallback ?: return null
        val nutrients = OffNutrientMap.map(numbers())
        if (nutrients.isEmpty()) return null
        val servingGrams = (servingQuantity as? JsonPrimitive)?.let(::number)
        val servings = if (servingGrams != null && servingGrams > 0) listOf(ServingSize("serving", servingGrams)) else emptyList()
        return Food(FoodSource.OFF, code, name, firstBrand(), nutrients, servings, dataType = null)
    }

    private fun numbers(): Map<String, Double> =
        nutriments.orEmpty().mapNotNull { (k, v) -> (v as? JsonPrimitive)?.let(::number)?.let { k to it } }.toMap()

    private fun number(p: JsonPrimitive): Double? = p.doubleOrNull ?: p.content.toDoubleOrNull()

    private fun firstBrand(): String? = when (brands) {
        is JsonArray -> brands.firstOrNull()?.let { (it as? JsonPrimitive)?.content }
        is JsonPrimitive -> brands.content.split(',').firstOrNull()
        else -> null
    }?.trim()?.takeIf { it.isNotEmpty() }
}
