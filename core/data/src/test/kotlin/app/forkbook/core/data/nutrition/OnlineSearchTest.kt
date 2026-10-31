package app.forkbook.core.data.nutrition

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.TestDb
import app.forkbook.core.model.FoodSource
import app.forkbook.core.network.FoodApiError
import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** The match picker's online search obeys Settings › Food databases and reports each source's failure. */
@RunWith(AndroidJUnit4::class)
class OnlineSearchTest {
    private val hosts: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

    private val usdaBody = """
        {"foods":[{"fdcId":1,"description":"Greek yogurt, brand","dataType":"Branded",
        "foodNutrients":[{"nutrientId":1008,"unitName":"KCAL","value":59.0}]}]}
    """.trimIndent()

    private fun engine(offStatus: HttpStatusCode = HttpStatusCode.ServiceUnavailable) = MockEngine { req ->
        hosts += req.url.host
        if (req.url.host == "api.nal.usda.gov") {
            respond(usdaBody, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        } else {
            respond("", offStatus)
        }
    }

    @Test fun bothSourcesWhenOn(): Unit = runBlocking {
        val t = TestDb(engine())
        val r = t.foods.searchOnline("greek yogurt")
        assertThat(r.foods.map { it.source }).containsExactly(FoodSource.USDA)
        assertThat(r.errors[FoodSource.OFF]).isInstanceOf(FoodApiError.Server::class.java)
        assertThat(hosts).containsAtLeast("api.nal.usda.gov", "search.openfoodfacts.org")
        t.close()
    }

    @Test fun switchedOffSourcesAreNotAsked(): Unit = runBlocking {
        val t = TestDb(engine())
        t.settings.update { it.copy(foodDatabases = it.foodDatabases.copy(openFoodFacts = false, usdaOnline = false)) }
        val r = t.foods.searchOnline("greek yogurt")
        assertThat(r.foods).isEmpty()
        assertThat(hosts).isEmpty()
        t.close()
    }
}
