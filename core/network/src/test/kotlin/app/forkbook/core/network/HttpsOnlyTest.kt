package app.forkbook.core.network

import com.google.common.truth.Truth.assertThat
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** Only the user's own OpenAI-compatible server may be reached over plain http (CLAUDE.md rule 5). */
class HttpsOnlyTest {

    private val calls = AtomicInteger()
    private val engine = MockEngine { _ -> calls.incrementAndGet(); respond("ok") }
    private val client = HttpClient(engine) { install(httpsOnly()) }

    @Test fun plainHttpIsRefusedBeforeAnythingIsSent() = runTest {
        assertThrows(InsecureRequestException::class.java) { kotlinx.coroutines.runBlocking { client.get("http://example.org") } }
        assertThat(calls.get()).isEqualTo(0)
    }

    @Test fun httpsGoesThrough() = runTest {
        assertThat(client.get("https://example.org").bodyAsText()).isEqualTo("ok")
    }

    @Test fun oneRequestMayOptOut() = runTest {
        assertThat(client.get("http://192.168.1.2:11434") { allowCleartext() }.bodyAsText()).isEqualTo("ok")
    }

    @Test fun loopbackHostsAreRecognized() {
        assertThat(isLoopback("127.0.0.1")).isTrue()
        assertThat(isLoopback("localhost")).isTrue()
        assertThat(isLoopback("example.org")).isFalse()
    }
}
