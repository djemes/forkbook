package app.forkbook.core.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.model.AiRecipient
import app.forkbook.core.model.ProviderId
import app.forkbook.core.network.ai.AiError
import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** Running a task: only when allowed and set up, through the order, and never twice for the same words. */
@RunWith(AndroidJUnit4::class)
class AiRunnerTest {

    private var status = HttpStatusCode.OK
    private var body = geminiAnswer("""{"title":"Pancakes"}""")
    private val kit = AiTestKit { respond(body, status, headersOf(HttpHeaders.ContentType, "application/json")) }
    private val gemini = AiRecipient.of(ProviderId.GEMINI, null)

    @After fun tearDown() = kit.close()

    @Test fun nothingIsSentWithoutAService() = runTest {
        assertThat(kit.runner.run(TitleTask, "two eggs")).isEqualTo(AiRun.NotSetUp)
        assertThat(kit.sent).isEmpty()
    }

    @Test fun nothingIsSentWhenAiIsOff() = runTest {
        kit.consent.allowAi(gemini)
        kit.add("Gemini", "AQ.key")
        kit.settings.updateAi { it.copy(enabled = false) }
        assertThat(kit.runner.run(TitleTask, "two eggs")).isEqualTo(AiRun.Off)
        assertThat(kit.sent).isEmpty()
    }

    /** The consent test the roadmap asks for: no request without recorded consent. */
    @Test fun nothingIsSentWithoutConsent() = runTest {
        kit.consent.revokeAi(gemini)
        kit.add("Gemini", "AQ.key")
        val run = kit.runner.run(TitleTask, "two eggs")
        assertThat(run).isInstanceOf(AiRun.NeedsConsent::class.java)
        assertThat(kit.sent).isEmpty()

        kit.consent.allowAi(gemini)
        assertThat((kit.runner.run(TitleTask, "two eggs") as AiRun.Answered).value).isEqualTo("Pancakes")
        assertThat(kit.sent).hasSize(1)
    }

    @Test fun onlyAllowedServicesAreAsked() = runTest {
        kit.consent.revokeAi(gemini)
        kit.consent.allowAi(AiRecipient.of(ProviderId.CLAUDE, null))
        kit.add("Gemini", "AQ.key")
        kit.add("Claude", "sk-ant-key", ProviderId.CLAUDE, "claude-haiku-5-5")
        kit.runner.run(TitleTask, "two eggs")
        // The mock answers in Gemini's shape, which Claude's reader rejects and asks once more: only Anthropic was asked.
        assertThat(kit.sent.map { it.first }.toSet()).containsExactly("api.anthropic.com")
    }

    @Test fun theSameRequestIsAnsweredFromTheCache() = runTest {
        kit.consent.allowAi(gemini)
        kit.add("Gemini", "AQ.key")
        val first = kit.runner.run(TitleTask, "two eggs") as AiRun.Answered
        assertThat(first.fromCache).isFalse()
        val second = kit.runner.run(TitleTask, "two eggs") as AiRun.Answered
        assertThat(second.fromCache).isTrue()
        assertThat(second.value).isEqualTo("Pancakes")
        assertThat(kit.sent).hasSize(1)
        // Different words are a new request.
        kit.runner.run(TitleTask, "three eggs")
        assertThat(kit.sent).hasSize(2)
        // Only the answer is kept: no key, nothing about the request.
        val kept = kit.db.aiDao().cached(AiRunner.cacheKey(TitleTask, TitleTask.userText("two eggs")))!!
        assertThat(kept.json).isEqualTo("""{"title":"Pancakes"}""")
    }

    @Test fun aLimitPausesTheServiceAndIsRecorded() = runTest {
        kit.consent.allowAi(gemini)
        val id = kit.add("Gemini", "AQ.key")
        status = HttpStatusCode.TooManyRequests
        body = """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"slow down"}}"""
        val run = kit.runner.run(TitleTask, "two eggs") as AiRun.Failed
        assertThat(run.outcome.finalError).isInstanceOf(AiError.RateLimited::class.java)
        assertThat(kit.repo.profile(id)!!.cooldownUntil).isEqualTo(kit.now + 60_000)
        assertThat(run.outcome.retryAtMs).isEqualTo(kit.now + 60_000)

        // While paused, nothing is sent; Retry now asks anyway.
        assertThat(kit.runner.run(TitleTask, "two eggs")).isInstanceOf(AiRun.Failed::class.java)
        assertThat(kit.sent).hasSize(1)
        status = HttpStatusCode.OK
        body = geminiAnswer("""{"title":"Pancakes"}""")
        assertThat(kit.runner.run(TitleTask, "two eggs", ignoreCooldown = true)).isInstanceOf(AiRun.Answered::class.java)
        assertThat(kit.repo.profiles.first().single().usedToday).isEqualTo(2)
    }

    @Test fun aRejectedKeyMarksTheService() = runTest {
        kit.consent.allowAi(gemini)
        val id = kit.add("Gemini", "AQ.key")
        status = HttpStatusCode.Unauthorized
        body = """{"error":{"code":401,"status":"UNAUTHENTICATED","message":"bad key"}}"""
        kit.runner.run(TitleTask, "two eggs")
        assertThat(kit.repo.profile(id)!!.needsAttention).isTrue()
    }
}
