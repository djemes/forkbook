package app.forkbook.core.network.ai

import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.TierLabel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Test
import java.time.Instant

/** Ported from Forkcast's AiChainTest, with a stand-in task in place of a meal estimate. */
class AiChainTest {

    private val now = Instant.parse("2026-10-18T19:30:00Z")

    private fun profile(id: String, order: Int, cooldown: Long? = null, enabled: Boolean = true) =
        AiProfile(id, id, ProviderId.GEMINI, "model-$id", null, TierLabel.FREE, order, enabled, needsAttention = false, cooldownUntil = cooldown)

    private fun ok(model: String) = AiResult(ListTask.Answer("Toast"), emptyList(), "{}", 10, 5, 100, model)

    private class Scripted(private val answers: ArrayDeque<Result<AiResult<ListTask.Answer>>>) : AiProvider {
        var calls = 0
        override val providerId = ProviderId.GEMINI
        override suspend fun listModels() = Result.success(emptyList<ModelInfo>())
        override suspend fun testConnection() = Result.success(ConnectionReport("m", 1))

        @Suppress("UNCHECKED_CAST")
        override suspend fun <O> run(request: AiRequest<O>): Result<AiResult<O>> {
            calls++
            return answers.removeFirst() as Result<AiResult<O>>
        }
    }

    private fun scripted(first: Result<AiResult<ListTask.Answer>>, second: Result<AiResult<ListTask.Answer>>? = null) =
        Scripted(ArrayDeque(listOfNotNull(first, second)))

    private fun req(p: AiProfile) = ListTask.request("toast", p.model)

    @Test fun firstProfileRateLimitedFallsThroughToNext() = runTest {
        val scripts = mapOf("a" to scripted(Result.failure(AiError.RateLimited(null))), "b" to scripted(Result.success(ok("model-b"))))
        val out = AiChain.run(listOf(profile("b", 1), profile("a", 0)), now, { scripts.getValue(it.id) }, ::req)
        out as AiChain.Outcome.Success
        assertThat(out.profile.id).isEqualTo("b")
        assertThat(out.attempts.first().cooldownUntil).isEqualTo(now.toEpochMilli() + QuotaWindows.SHORT_COOLDOWN_MS)
        assertThat(out.attempts.last().usage).isEqualTo(AiChain.Usage("model-b", 10, 5))
    }

    @Test fun profilesInCooldownOrDisabledAreSkipped() = runTest {
        val scripts = mapOf("c" to scripted(Result.success(ok("model-c"))))
        val profiles = listOf(profile("a", 0, cooldown = now.toEpochMilli() + 1_000), profile("b", 1, enabled = false), profile("c", 2))
        val out = AiChain.run(profiles, now, { scripts.getValue(it.id) }, ::req) as AiChain.Outcome.Success
        assertThat(out.profile.id).isEqualTo("c")
        assertThat(out.attempts).hasSize(1)
    }

    @Test fun dailyQuotaOnGeminiWaitsUntilMidnightPacific() = runTest {
        val a = scripted(Result.failure(AiError.QuotaExhausted(null)))
        val out = AiChain.run(listOf(profile("a", 0)), now, { a }, ::req) as AiChain.Outcome.Failure
        assertThat(out.retryable).isTrue()
        assertThat(out.retryAtMs).isEqualTo(Instant.parse("2026-10-19T07:00:00Z").toEpochMilli())
    }

    @Test fun everyProfileInCooldownReportsEarliestReset() = runTest {
        val profiles = listOf(profile("a", 0, cooldown = now.toEpochMilli() + 5_000), profile("b", 1, cooldown = now.toEpochMilli() + 2_000))
        val out = AiChain.run(profiles, now, { error("not called") }, ::req) as AiChain.Outcome.Failure
        assertThat(out.retryAtMs).isEqualTo(now.toEpochMilli() + 2_000)
    }

    @Test fun invalidKeyMarksProfileAndMovesOn() = runTest {
        val scripts = mapOf("a" to scripted(Result.failure(AiError.InvalidKey())), "b" to scripted(Result.success(ok("model-b"))))
        val out = AiChain.run(listOf(profile("a", 0), profile("b", 1)), now, { scripts.getValue(it.id) }, ::req) as AiChain.Outcome.Success
        assertThat(out.attempts.first().needsAttention).isTrue()
    }

    @Test fun refusalStopsTheChain() = runTest {
        val b = scripted(Result.success(ok("b")))
        val scripts = mapOf("a" to scripted(Result.failure(AiError.ContentRefused())), "b" to b)
        val out = AiChain.run(listOf(profile("a", 0), profile("b", 1)), now, { scripts.getValue(it.id) }, ::req) as AiChain.Outcome.Failure
        assertThat(out.finalError).isInstanceOf(AiError.ContentRefused::class.java)
        assertThat(out.retryable).isFalse()
        assertThat(b.calls).isEqualTo(0)
    }

    @Test fun badResponseRetriesOnceOnSameProfile() = runTest {
        val a = scripted(Result.failure(AiError.BadResponse("x")), Result.success(ok("model-a")))
        assertThat(AiChain.run(listOf(profile("a", 0)), now, { a }, ::req)).isInstanceOf(AiChain.Outcome.Success::class.java)
        assertThat(a.calls).isEqualTo(2)
    }

    @Test fun offlineStopsAndStaysRetryable() = runTest {
        val b = scripted(Result.success(ok("b")))
        val scripts = mapOf("a" to scripted(Result.failure(AiError.Network())), "b" to b)
        val out = AiChain.run(listOf(profile("a", 0), profile("b", 1)), now, { scripts.getValue(it.id) }, ::req) as AiChain.Outcome.Failure
        assertThat(out.retryable).isTrue()
        assertThat(b.calls).isEqualTo(0)
    }

    @Test fun onlyPerMinuteLimitGetsShortCooldown() = runTest {
        val a = scripted(Result.failure(AiError.RateLimited(20_000, quota = "GenerateRequestsPerMinutePerProjectPerModel-FreeTier")))
        val out = AiChain.run(listOf(profile("a", 0)), now, { a }, ::req) as AiChain.Outcome.Failure
        assertThat(out.retryAtMs).isEqualTo(now.toEpochMilli() + 20_000)
    }

    @Test fun retryNowIgnoresPauseAndOnlyAsksChosenProfile() = runTest {
        val scripts = mapOf("a" to scripted(Result.success(ok("a"))), "b" to scripted(Result.success(ok("b"))))
        val paused = profile("a", 0).copy(cooldownUntil = now.toEpochMilli() + 60_000)
        val retried = AiChain.run(listOf(paused, profile("b", 1)), now, { scripts.getValue(it.id) }, ::req, ignoreCooldown = true)
        assertThat((retried as AiChain.Outcome.Success).profile.id).isEqualTo("a")
        val only = AiChain.run(listOf(paused, profile("b", 1)), now, { scripts.getValue(it.id) }, ::req, only = "b")
        assertThat((only as AiChain.Outcome.Success).profile.id).isEqualTo("b")
    }

    // ---- Privacy (CLAUDE.md rule 4): nothing but the task's text reaches a service.

    @Test fun requestTypeCarriesOnlyTheTasksText() {
        val fields = AiRequest::class.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet()
        // onSent and parse are callbacks, never serialized: the next test checks the bodies.
        assertThat(fields).containsExactly("taskId", "system", "userText", "schema", "model", "parse", "onSent", "maxOutputTokens")
    }

    @Test fun serializedRequestsHoldNoBodyOrHealthData() {
        val r = ListTask.request("2 eggs", "m")
        val http = AiHttpClientFactory.create("t")
        val bodies = listOf(
            ClaudeProvider(http, { "k" }, "m").requestBody(r),
            GeminiProvider(http, { "k" }, "m", "low").requestBody(r),
            OpenAiCompatProvider(http, { "k" }, "m", "https://x.test").requestBody(r),
            OpenAiCompatProvider(http, { "k" }, "m", "https://x.test").requestBody(r, strict = false),
        )
        val forbidden = setOf("weight", "weight_kg", "goal", "age", "sex", "gender", "height", "birth_date", "bmi", "body_fat", "health")
        for (body in bodies) assertThat(allKeys(body).intersect(forbidden)).isEmpty()
        // The only text besides the instructions is what the task built from its input.
        val text = allStrings(bodies[1])
        assertThat(text).contains("Recipe text:\n2 eggs")
    }

    private fun allKeys(e: JsonElement): Set<String> = when (e) {
        is JsonObject -> e.keys + e.values.flatMap { allKeys(it) }
        is JsonArray -> e.flatMap { allKeys(it) }.toSet()
        is JsonPrimitive -> emptySet()
    }

    private fun allStrings(e: JsonElement): List<String> = when (e) {
        is JsonObject -> e.values.flatMap { allStrings(it) }
        is JsonArray -> e.flatMap { allStrings(it) }
        is JsonPrimitive -> if (e.isString) listOf(e.content) else emptyList()
    }

    // ---- Schema variants.

    @Test fun claudeSchemaHasNoBoundsAndClosedObjects() {
        val s = AiSchemas.claude(ListTask.schema).toString()
        assertThat(s).doesNotContain("minimum")
        assertThat(s).doesNotContain("maximum")
        assertThat(s).contains("\"additionalProperties\":false")
        assertThat(ListTask.schema.toString()).contains("\"minimum\":0")
    }

    @Test fun openAiStrictSchemaRequiresEveryProperty() {
        val s = AiSchemas.openAiStrict(ListTask.schema).toString()
        assertThat(s).contains("\"required\":[\"title\",\"lines\",\"confidence\"]")
        assertThat(s).contains("\"confidence\":{\"type\":[\"number\",\"null\"]}")
    }
}
