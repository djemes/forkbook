package app.forkbook.core.network

import app.forkbook.core.model.FoodSource
import app.forkbook.core.model.NutrientKey
import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertThrows
import org.junit.Test

/** Parsers run against real responses Forkcast saved from the live APIs on 2026-10-18. */
class FoodClientsTest {

    private fun fixture(name: String) = javaClass.getResource("/fixtures/$name")!!.readText()

    private val requests = mutableListOf<HttpRequestData>()

    private fun client(handler: (HttpRequestData) -> Pair<HttpStatusCode, String>) = HttpClientFactory.create(
        "Forkbook/test",
        MockEngine { req ->
            requests += req
            val (status, body) = handler(req)
            if (status.value >= 400) respondError(status, body) else respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        },
    )

    @Test fun usdaSearchParsesSrLegacyWithPortions() = runTest {
        val usda = UsdaClient(client { HttpStatusCode.OK to fixture("usda_search_sr.json") }) { "my-key" }
        val rice = usda.search("rice").first()
        assertThat(rice.source).isEqualTo(FoodSource.USDA)
        assertThat(rice.id).isEqualTo("USDA:${rice.sourceId}")
        assertThat(rice.name).startsWith("Rice, white, long-grain")
        assertThat(rice.dataType).isEqualTo("SR_LEGACY")
        assertThat(rice.nutrientsPer100g[NutrientKey.ENERGY_KCAL]).isWithin(1.0).of(130.0)
        // Key travels in a header, never in the URL.
        assertThat(requests.single().headers["X-Api-Key"]).isEqualTo("my-key")
        assertThat(requests.single().url.toString()).doesNotContain("my-key")
        assertThat(requests.single().headers[HttpHeaders.UserAgent]).startsWith("Forkbook/")
    }

    @Test fun portionLabelsLoseTheirAmount() = runTest {
        val usda = UsdaClient(client { HttpStatusCode.OK to fixture("usda_food_sr.json") }) { "k" }
        val labels = usda.food("168878")!!.portions.map { it.label }
        assertThat(labels).isNotEmpty()
        assertThat(labels.none { it.first().isDigit() }).isTrue()
    }

    @Test fun usdaFallsBackToDemoKey() = runTest {
        val usda = UsdaClient(client { HttpStatusCode.OK to fixture("usda_search_sr.json") }) { null }
        usda.search("rice")
        assertThat(requests.single().headers["X-Api-Key"]).isEqualTo("DEMO_KEY")
    }

    @Test fun usdaFoundationEnergyComesFromAtwater() = runTest {
        val usda = UsdaClient(client { HttpStatusCode.OK to fixture("usda_search_foundation.json") }) { "k" }
        val chicken = usda.search("chicken").first()
        assertThat(chicken.nutrientsPer100g[NutrientKey.ENERGY_KCAL]).isGreaterThan(80.0)
        assertThat(chicken.nutrientsPer100g[NutrientKey.ENERGY_KCAL]).isLessThan(150.0)
    }

    @Test fun usdaBrandedHasServingAndFirstNutrientWins() = runTest {
        val usda = UsdaClient(client { HttpStatusCode.OK to fixture("usda_search_branded.json") }) { "k" }
        val cheerios = usda.search("cheerios").first()
        assertThat(cheerios.brand).isEqualTo("Cheerios")
        assertThat(cheerios.dataType).isEqualTo("BRANDED")
        assertThat(cheerios.portions.first().grams).isEqualTo(20.0)
        // The search row repeats energy with a per-serving derivation (117); the per-100 g value wins.
        assertThat(cheerios.nutrientsPer100g[NutrientKey.ENERGY_KCAL]).isEqualTo(359.0)
    }

    @Test fun usdaDetailHasPortionsPerOneUnit() = runTest {
        val usda = UsdaClient(client { HttpStatusCode.OK to fixture("usda_food_sr.json") }) { "k" }
        val rice = usda.food("168878")!!
        assertThat(rice.portions.map { it.grams }).contains(158.0)
        assertThat(rice.portions.first().label).startsWith("cup")
    }

    @Test fun fnddsPortionsSkipQuantityNotSpecified() = runTest {
        val usda = UsdaClient(client { HttpStatusCode.OK to fixture("usda_food_fndds.json") }) { "k" }
        val rice = usda.food("2708408")!!
        assertThat(rice.portions.map { it.label }).containsExactly("cup, cooked")
        assertThat(rice.portions.single().grams).isEqualTo(158.0)
    }

    @Test fun usdaErrorsAreTyped() {
        assertThrows(FoodApiError.InvalidKey::class.java) {
            runBlocking { UsdaClient(client { HttpStatusCode.Forbidden to "{}" }) { "bad" }.search("x") }
        }
        assertThrows(FoodApiError.BadResponse::class.java) {
            runBlocking { UsdaClient(client { HttpStatusCode.OK to "<html>" }) { "k" }.search("x") }
        }
    }

    /** USDA answers an exhausted key with Retry-After of hours; waiting it out would stall the match picker. */
    @Test fun usdaRateLimitFailsFastDespiteLongRetryAfter() {
        val engine = MockEngine { req ->
            requests += req
            respond("""{"error":{"code":"OVER_RATE_LIMIT"}}""", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "14900"))
        }
        val usda = UsdaClient(HttpClientFactory.create("Forkbook/test", engine)) { null }
        val started = System.nanoTime()
        assertThrows(FoodApiError.RateLimited::class.java) {
            runBlocking { withTimeout(30_000) { usda.search("broccoli") } }
        }
        assertThat((System.nanoTime() - started) / 1_000_000).isLessThan(30_000L)
        assertThat(requests).hasSize(3)
    }

    @Test fun offProductMapsUnitsAndBrand() = runTest {
        val off = OffClient(client { HttpStatusCode.OK to fixture("off_product.json") })
        val nutella = off.product("3017624010701")!!
        assertThat(nutella.source).isEqualTo(FoodSource.OFF)
        assertThat(nutella.brand).isEqualTo("Ferrero")
        assertThat(nutella.nutrientsPer100g[NutrientKey.ENERGY_KCAL]).isWithin(5.0).of(539.0)
        // OFF stores sodium in grams; we store mg.
        assertThat(nutella.nutrientsPer100g[NutrientKey.SODIUM_MG]!!).isGreaterThan(10.0)
        assertThat(requests.single().url.encodedPath).endsWith("/api/v2/product/3017624010701")
    }

    @Test fun offNotFoundIsNull() = runTest {
        val off = OffClient(client { HttpStatusCode.OK to fixture("off_not_found.json") })
        assertThat(off.product("0000000000000")).isNull()
    }

    @Test fun offSearchParsesHits() = runTest {
        val off = OffClient(client { HttpStatusCode.OK to fixture("off_search.json") })
        val hits = off.search("greek yogurt")
        assertThat(hits).isNotEmpty()
        assertThat(hits.first().brand).isEqualTo("Chobani")
        assertThat(hits.first().nutrientsPer100g).containsKey(NutrientKey.PROTEIN_G)
    }

    @Test fun offlineIsTyped() {
        val http = HttpClientFactory.create("t", MockEngine { throw java.net.UnknownHostException("no network") })
        assertThrows(FoodApiError.Offline::class.java) { runBlocking { OffClient(http).search("x") } }
    }

    @Test fun plainHttpIsRefused() {
        val http = HttpClientFactory.create("t", MockEngine { respond("{}") })
        assertThrows(InsecureRequestException::class.java) {
            runBlocking { http.get("http://api.nal.usda.gov/fdc/v1/foods/list") }
        }
    }
}
