package app.forkbook.core.network.ai

import app.forkbook.core.model.ProviderId
import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** A stand-in task: the providers don't care what a task asks, only that its answer parses. */
internal object ListTask : AiTask<String, ListTask.Answer> {
    @Serializable
    data class Answer(val title: String = "", val lines: List<String> = emptyList())

    override val id = "test_list"
    override val version = "test-list-v1"
    override val system = "Return the recipe's title and ingredient lines."
    override val schema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonArray("required") {
            add(kotlinx.serialization.json.JsonPrimitive("title"))
            add(kotlinx.serialization.json.JsonPrimitive("lines"))
        }
        putJsonObject("properties") {
            putJsonObject("title") { put("type", "string") }
            putJsonObject("lines") {
                put("type", "array")
                putJsonObject("items") { put("type", "string") }
            }
            putJsonObject("confidence") {
                put("type", "number")
                put("minimum", 0)
                put("maximum", 1)
            }
        }
    }

    override fun userText(input: String) = "Recipe text:\n$input"

    override fun parse(json: String): AiParsed<Answer> {
        val a = AiJson.decode(Answer.serializer(), json)
        if (a.title.isBlank()) throw AiError.BadResponse(json, "no title")
        return AiParsed(a)
    }
}

/**
 * Per-service fixtures, ported from Forkcast's EstimatorsTest: valid, malformed JSON, missing fields, refusal,
 * 401, 429, 500. The error fixtures are Forkcast's live captures; the answers are a stand-in task's.
 */
class ProvidersTest {

    private fun fixture(name: String) = javaClass.getResource("/fixtures/ai/$name")!!.readText()

    private val requests = mutableListOf<HttpRequestData>()
    private val now = Instant.parse("2026-10-18T19:30:00Z")

    private fun http(status: HttpStatusCode, body: String, headers: Map<String, String> = emptyMap()) = AiHttpClientFactory.create(
        "Forkbook/test",
        MockEngine { req ->
            requests += req
            respond(body, status, headersOf(*(headers + (HttpHeaders.ContentType to "application/json")).map { it.key to listOf(it.value) }.toTypedArray()))
        },
    )

    private fun request(model: String) = ListTask.request("2 eggs\n1 cup flour", model)

    private fun claude(status: HttpStatusCode, file: String, headers: Map<String, String> = emptyMap()) =
        ClaudeProvider(http(status, fixture(file), headers), { "sk-test" }, "claude-haiku-5-5")

    private fun gemini(status: HttpStatusCode, file: String, key: String = "g-test") =
        GeminiProvider(http(status, fixture(file)), { key }, "gemini-3.5-flash-lite", "minimal", clock = Clock.fixed(now, ZoneOffset.UTC))

    private fun openAi(status: HttpStatusCode, file: String) = OpenAiCompatProvider(http(status, fixture(file)), { "o-test" }, "gpt-test", "https://example.test/v1/")

    private fun providerFor(provider: ProviderId, status: HttpStatusCode, case: String): AiProvider = when (provider) {
        ProviderId.CLAUDE -> claude(status, "claude_$case.json")
        ProviderId.GEMINI -> gemini(status, "gemini_$case.json")
        ProviderId.OPENAI_COMPAT -> openAi(status, "openai_$case.json")
    }

    @Test fun allProvidersParseTheSameAnswer() = runTest {
        val results = ProviderId.entries.map { p -> providerFor(p, HttpStatusCode.OK, "valid").run(request("m")).getOrThrow() }
        assertThat(results.map { it.value }.distinct()).hasSize(1)
        assertThat(results.first().value.lines).containsExactly("2 eggs", "1 cup flour", "1 cup milk").inOrder()
        assertThat(results.all { it.inputTokens != null && it.outputTokens != null }).isTrue()
    }

    @Test fun malformedJsonIsBadResponse() = runTest {
        for (p in ProviderId.entries) {
            assertThat(providerFor(p, HttpStatusCode.OK, "malformed").run(request("m")).exceptionOrNull()).isInstanceOf(AiError.BadResponse::class.java)
        }
    }

    @Test fun unusableAnswersNeverCrash() = runTest {
        for (p in ProviderId.entries) {
            assertThat(providerFor(p, HttpStatusCode.OK, "missing_fields").run(request("m")).exceptionOrNull()).isInstanceOf(AiError.BadResponse::class.java)
        }
    }

    @Test fun refusalsAreContentRefused() = runTest {
        for (p in ProviderId.entries) {
            assertThat(providerFor(p, HttpStatusCode.OK, "refusal").run(request("m")).exceptionOrNull()).isInstanceOf(AiError.ContentRefused::class.java)
        }
    }

    @Test fun badKeysAreInvalidKey() = runTest {
        assertThat(claude(HttpStatusCode.Unauthorized, "claude_401.json").run(request("m")).exceptionOrNull()).isInstanceOf(AiError.InvalidKey::class.java)
        assertThat(gemini(HttpStatusCode.BadRequest, "gemini_401.json").run(request("m")).exceptionOrNull()).isInstanceOf(AiError.InvalidKey::class.java)
        assertThat(openAi(HttpStatusCode.Unauthorized, "openai_401.json").run(request("m")).exceptionOrNull()).isInstanceOf(AiError.InvalidKey::class.java)
    }

    @Test fun claudeKeyWithoutWorkspaceIsAKeyProblem() = runTest {
        val e = claude(HttpStatusCode.BadRequest, "claude_400_workspace.json").testConnection().exceptionOrNull()
        assertThat((e as AiError.InvalidKey).needsWorkspace).isTrue()
    }

    @Test fun missingKeyFailsWithoutARequest() = runTest {
        val e = ClaudeProvider(http(HttpStatusCode.OK, "{}"), { null }, "m").run(request("m")).exceptionOrNull()
        assertThat((e as AiError.InvalidKey).missing).isTrue()
        assertThat(requests).isEmpty()
    }

    @Test fun rateLimitsCarryRetryHints() = runTest {
        val c = claude(HttpStatusCode.TooManyRequests, "claude_429.json", mapOf("retry-after" to "20")).run(request("m")).exceptionOrNull()
        assertThat((c as AiError.RateLimited).retryAfterMs).isEqualTo(20_000)
        // 429 is not retried by the client; the chain moves on instead.
        assertThat(requests).hasSize(1)

        val minute = gemini(HttpStatusCode.TooManyRequests, "gemini_429_minute.json").run(request("m")).exceptionOrNull()
        assertThat((minute as AiError.RateLimited).retryAfterMs).isEqualTo(12_000)

        val daily = gemini(HttpStatusCode.TooManyRequests, "gemini_429_daily.json").run(request("m")).exceptionOrNull()
        // 2026-10-18 12:30 Pacific → resets 2026-10-19 00:00 Pacific (07:00Z, PDT).
        assertThat((daily as AiError.QuotaExhausted).resetsAtMs).isEqualTo(Instant.parse("2026-10-19T07:00:00Z").toEpochMilli())

        // A per-minute quota among those hit is a short wait, not until midnight.
        val mixed = gemini(HttpStatusCode.TooManyRequests, "gemini_429_mixed.json").run(request("m")).exceptionOrNull()
        assertThat((mixed as AiError.RateLimited).retryAfterMs).isEqualTo(41_000)
        val capacity = gemini(HttpStatusCode.TooManyRequests, "gemini_429_capacity.json").run(request("m")).exceptionOrNull()
        assertThat((capacity as AiError.RateLimited).retryAfterMs).isNull()

        assertThat(openAi(HttpStatusCode.TooManyRequests, "openai_429.json").run(request("m")).exceptionOrNull()).isInstanceOf(AiError.RateLimited::class.java)
    }

    @Test fun serverErrorsAreServerAfterOneQuickRetry() = runTest {
        assertThat(claude(HttpStatusCode.InternalServerError, "claude_500.json").run(request("m")).exceptionOrNull()).isInstanceOf(AiError.Server::class.java)
        assertThat(gemini(HttpStatusCode.ServiceUnavailable, "gemini_500.json").run(request("m")).exceptionOrNull()).isInstanceOf(AiError.Server::class.java)
        assertThat(openAi(HttpStatusCode.InternalServerError, "openai_500.json").run(request("m")).exceptionOrNull()).isInstanceOf(AiError.Server::class.java)
        assertThat(requests.size).isEqualTo(6)
    }

    @Test fun fencedJsonFromLocalServersParses() = runTest {
        assertThat(openAi(HttpStatusCode.OK, "openai_fenced_valid.json").run(request("gpt-test")).getOrThrow().value.title).isEqualTo("Pancakes")
    }

    @Test fun claudeRequestShape() = runTest {
        claude(HttpStatusCode.OK, "claude_valid.json").run(request("claude-haiku-5-5"))
        val req = requests.single()
        assertThat(req.url.toString()).isEqualTo("https://api.anthropic.com/v1/messages")
        assertThat(req.headers["x-api-key"]).isEqualTo("sk-test")
        assertThat(req.headers["anthropic-version"]).isEqualTo("2023-06-01")
        val body = (req.body as TextContent).text
        assertThat(body).contains("\"output_config\":{\"effort\":\"low\",\"format\":{\"type\":\"json_schema\"")
        // Claude's schema: no numeric bounds, closed objects.
        assertThat(body).doesNotContain("\"minimum\"")
        assertThat(body).contains("\"additionalProperties\":false")
        assertThat(body).doesNotContain("tool_choice")
        assertThat(body).doesNotContain("budget_tokens")
        assertThat(body).doesNotContain("temperature")
    }

    @Test fun geminiRequestShape() = runTest {
        gemini(HttpStatusCode.OK, "gemini_valid.json").run(request("gemini-3.5-flash-lite"))
        val req = requests.single()
        assertThat(req.url.toString()).isEqualTo("https://generativelanguage.googleapis.com/v1beta/interactions")
        assertThat(req.headers["x-goog-api-key"]).isEqualTo("g-test")
        assertThat(req.url.toString()).doesNotContain("g-test")
        val body = (req.body as TextContent).text
        assertThat(body).contains("\"store\":false")
        assertThat(body).contains("\"thinking_level\":\"minimal\"")
        assertThat(body).contains("\"mime_type\":\"application/json\"")
    }

    @Test fun openAiStrictSchemaNamesTheTaskAndRequiresEverything() = runTest {
        openAi(HttpStatusCode.OK, "openai_valid.json").run(request("gpt-test"))
        val body = (requests.single().body as TextContent).text
        assertThat(body).contains("\"name\":\"test_list\"")
        assertThat(body).contains("\"required\":[\"title\",\"lines\",\"confidence\"]")
        assertThat(body).contains("\"type\":[\"number\",\"null\"]")
    }

    @Test fun geminiAcceptsClassicAndAqKeys() = runTest {
        val keys = listOf("AIza" + "SyD-classic-key-0123456789abcdefghij", "AQ.Ab8RN6Kq-new-format-key_0123456789")
        for (key in keys) {
            requests.clear()
            assertThat(gemini(HttpStatusCode.OK, "gemini_valid.json", key).testConnection().isSuccess).isTrue()
            assertThat(gemini(HttpStatusCode.OK, "gemini_valid.json", key).run(request("m")).isSuccess).isTrue()
            assertThat(gemini(HttpStatusCode.OK, "gemini_models.json", key).listModels().isSuccess).isTrue()
            for (req in requests) {
                assertThat(req.headers["x-goog-api-key"]).isEqualTo(key)
                assertThat(req.headers[HttpHeaders.Authorization]).isNull()
                assertThat(req.url.toString()).doesNotContain(key)
            }
        }
    }

    @Test fun geminiKeyErrorsCarryStatusAndGoogleReason() = runTest {
        val array = gemini(HttpStatusCode.Unauthorized, "gemini_401_interactions_array.json").testConnection().exceptionOrNull() as AiError
        assertThat(array.reply!!.summary).isEqualTo("HTTP 401 · ACCESS_TOKEN_TYPE_UNSUPPORTED")
        val disabled = gemini(HttpStatusCode.Forbidden, "gemini_403_service_disabled.json").testConnection().exceptionOrNull() as AiError
        assertThat(disabled).isInstanceOf(AiError.InvalidKey::class.java)
        assertThat(disabled.reply!!.summary).isEqualTo("HTTP 403 · SERVICE_DISABLED")
        val plain = gemini(HttpStatusCode.BadRequest, "gemini_401.json").testConnection().exceptionOrNull() as AiError
        assertThat(plain.reply!!.summary).isEqualTo("HTTP 400 · INVALID_ARGUMENT")
    }

    @Test fun providerMessagesNeverEchoTheKey() = runTest {
        // Made up; split so secret scanners don't take it for a real key.
        val key = "AQ." + "Ab8RN6Kq-echoed-secret-key"
        val body = """{"error":{"code":400,"message":"API key not valid: $key","status":"INVALID_ARGUMENT"}}"""
        val e = GeminiProvider(http(HttpStatusCode.BadRequest, body), { key }, "m", "low").testConnection().exceptionOrNull() as AiError
        assertThat(e.reply!!.message).doesNotContain(key)
        assertThat(e.message).doesNotContain(key)
    }

    @Test fun geminiCountsThinkingAsOutput() = runTest {
        assertThat(gemini(HttpStatusCode.OK, "gemini_valid.json").run(request("m")).getOrThrow().outputTokens).isEqualTo(610 + 420)
    }

    @Test fun openAiBaseUrlVariantsAndOptionalKey() = runTest {
        val noKey = OpenAiCompatProvider(http(HttpStatusCode.OK, fixture("openai_valid.json")), { null }, "llama", "http://ollama.lan:11434")
        noKey.run(request("llama")).getOrThrow()
        assertThat(requests.single().url.toString()).isEqualTo("http://ollama.lan:11434/v1/chat/completions")
        assertThat(requests.single().headers["Authorization"]).isNull()
    }

    @Test fun modelLists() = runTest {
        assertThat(claude(HttpStatusCode.OK, "claude_models.json").listModels().getOrThrow().map { it.id }).containsExactly("claude-sonnet-5-5", "claude-haiku-5-5")
        assertThat(gemini(HttpStatusCode.OK, "gemini_models.json").listModels().getOrThrow().map { it.id }).containsExactly("gemini-3.8-flash", "gemini-3.5-flash-lite")
    }

    @Test fun defaultsFileLoadsWithFlashLiteFirst() {
        val d = AiDefaults.load()
        assertThat(d.provider(ProviderId.GEMINI).recommendedModel).isEqualTo("gemini-3.5-flash-lite")
        assertThat(d.provider(ProviderId.GEMINI).backupModel).isEqualTo("gemini-3.8-flash")
        assertThat(d.defaultChain.first().model).isEqualTo("gemini-3.5-flash-lite")
        // Every recommended or backup model has a name and a price.
        val named = d.providers.values.flatMap { listOfNotNull(it.recommendedModel, it.backupModel) }
        for (m in named) assertThat(d.price(m, java.time.LocalDate.of(2026, 11, 1))).isNotNull()
        assertThat(d.price("gemini-3.8-flash", java.time.LocalDate.of(2027, 1, 2))).isEqualTo(Price(1.50, 7.50))
    }
}
