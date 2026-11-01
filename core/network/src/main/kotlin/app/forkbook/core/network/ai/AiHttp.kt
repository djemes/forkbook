package app.forkbook.core.network.ai

import app.forkbook.core.network.NetworkJson
import app.forkbook.core.network.NetworkWaiter
import app.forkbook.core.network.httpsOnly
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.onUpload
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlin.time.TimeSource

/**
 * HTTP client for AI services, as in Forkcast: read timeout 60 s. A 429 is never retried here: the chain moves to
 * the next service instead, so a limited key isn't hammered. One quick retry on a 5xx, two on a dropped
 * connection, each after waiting (up to 10 s) for the phone to be online again. No logging of any kind. HTTPS
 * only, except the user's own OpenAI-compatible server ([app.forkbook.core.network.allowCleartext]).
 */
object AiHttpClientFactory {
    fun create(
        userAgent: String,
        engine: HttpClientEngine = OkHttp.create(),
        network: NetworkWaiter = NetworkWaiter.None,
    ): HttpClient = HttpClient(engine) {
        expectSuccess = false
        install(httpsOnly())
        install(HttpTimeout) {
            connectTimeoutMillis = CONNECT_MS
            requestTimeoutMillis = READ_MS
            socketTimeoutMillis = READ_MS
        }
        install(HttpRequestRetry) {
            maxRetries = 2
            // Only one retry for a 5xx (retryCount is 1 on the first failure): the chain is the better answer to a struggling service.
            retryIf { _, response -> response.status.value >= SERVER_ERROR && retryCount < 2 }
            retryOnExceptionIf { _, cause -> cause is java.io.IOException && cause !is SocketTimeoutException && cause !is HttpRequestTimeoutException }
            // A 503's Retry-After can be long; the chain and the job's own next try handle waiting.
            constantDelay(millis = RETRY_DELAY_MS, respectRetryAfterHeader = false)
            delay { millis ->
                kotlinx.coroutines.delay(millis)
                network.awaitOnline(NetworkWaiter.WAIT_MS)
            }
        }
        defaultRequest { headers.append(HttpHeaders.UserAgent, userAgent) }
    }

    private const val CONNECT_MS = 10_000L
    private const val READ_MS = 60_000L
    private const val RETRY_DELAY_MS = 1_500L
    private const val SERVER_ERROR = 500
}

/**
 * Options for a task request (not a model list or Test): its own timeout, longer than the client's 60 s because a
 * free tier can be slow at busy times, and a callback once the body is sent.
 */
internal fun HttpRequestBuilder.requestOptions(timeoutMs: Long?, onSent: (() -> Unit)?) {
    if (timeoutMs != null) {
        timeout {
            requestTimeoutMillis = timeoutMs
            socketTimeoutMillis = timeoutMs
        }
    }
    if (onSent != null) {
        var told = false
        onUpload { sent, total ->
            if (!told && total != null && sent >= total) {
                told = true
                onSent()
            }
        }
    }
}

/** Response body plus wall-clock latency of a successful exchange (any HTTP status). */
internal class Timed(val response: HttpResponse, val body: String, val latencyMs: Long)

/** Runs [block], mapping transport failures to [AiError]. HTTP status mapping is per provider. */
internal suspend fun timedCall(block: suspend () -> HttpResponse): Timed {
    val mark = TimeSource.Monotonic.markNow()
    val response = try {
        block()
    } catch (_: HttpRequestTimeoutException) {
        throw AiError.Timeout()
    } catch (_: SocketTimeoutException) {
        throw AiError.Timeout()
    } catch (_: ConnectTimeoutException) {
        throw AiError.Network()
    } catch (_: java.io.IOException) {
        throw AiError.Network()
    }
    val body = try {
        response.bodyAsText()
    } catch (_: java.io.IOException) {
        throw AiError.Network()
    }
    return Timed(response, body, mark.elapsedNow().inWholeMilliseconds)
}

/** Retry-After header in seconds → ms. */
internal fun HttpResponse.retryAfterMs(): Long? = headers["retry-after"]?.trim()?.toDoubleOrNull()?.let { (it * MS_PER_SECOND).toLong() }

internal const val MS_PER_SECOND = 1000

/** Wraps any unexpected failure so callers only ever see [AiError]. */
@Suppress("TooGenericExceptionCaught") // The point: nothing but AiError leaves a provider.
internal inline fun <T> aiResult(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: AiError) {
    Result.failure(e)
} catch (e: kotlin.coroutines.cancellation.CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(AiError.BadResponse(null, e.message))
}

/** Reading a model's JSON answer, shared by every task. */
object AiJson {
    /** Decodes [raw] (fences removed), or throws [AiError.BadResponse]; never anything else. */
    fun <T> decode(serializer: KSerializer<T>, raw: String): T = try {
        NetworkJson.decodeFromString(serializer, stripFences(raw))
    } catch (_: SerializationException) {
        throw AiError.BadResponse(raw, "not valid JSON")
    } catch (_: IllegalArgumentException) {
        throw AiError.BadResponse(raw, "not valid JSON")
    }

    /** Some OpenAI-compatible servers wrap JSON in ``` fences even in JSON mode. */
    fun stripFences(raw: String): String {
        val t = raw.trim()
        if (!t.startsWith("```")) return t
        return t.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    }
}
