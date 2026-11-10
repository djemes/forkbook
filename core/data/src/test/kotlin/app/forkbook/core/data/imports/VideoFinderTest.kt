package app.forkbook.core.data.imports

import app.forkbook.core.network.HttpClientFactory
import app.forkbook.core.network.PageClient
import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** "Find video" in the editor (owner, 2026-11-10), over made-up pages. */
class VideoFinderTest {
    private var online = true
    private val asked = mutableListOf<String>()
    private val html = headersOf(HttpHeaders.ContentType, ContentType.Text.Html.toString())
    private val finder = VideoFinder(
        PageClient(
            HttpClientFactory.create(
                "Test",
                MockEngine { request ->
                    val url = request.url.toString()
                    asked += url
                    when {
                        url.contains("with-video") -> respond(
                            """<html><body><article><iframe src="https://www.youtube.com/embed/aaaaaaaaaaa"></iframe></article></body></html>""",
                            headers = html,
                        )
                        url.contains("gone") -> respond("", HttpStatusCode.NotFound)
                        else -> respond("<html><body><article><p>No video.</p></article></body></html>", headers = html)
                    }
                },
            ),
        ),
    ) { online }

    @Test fun findsThePagesOwnVideo() = runTest {
        assertThat(finder.find("https://example.com/with-video")).isEqualTo(FoundVideo.Found("https://www.youtube.com/watch?v=aaaaaaaaaaa"))
        assertThat(finder.find("https://example.com/plain")).isEqualTo(FoundVideo.None)
        assertThat(finder.find("https://example.com/gone")).isEqualTo(FoundVideo.PageUnavailable)
    }

    @Test fun aPostIsItsOwnVideoWithNoRequest() = runTest {
        assertThat(finder.find("https://youtu.be/bbbbbbbbbbb")).isEqualTo(FoundVideo.Found("https://www.youtube.com/watch?v=bbbbbbbbbbb"))
        assertThat(asked).isEmpty()
    }

    @Test fun offlineNothingIsAsked() = runTest {
        online = false
        assertThat(finder.find("https://example.com/with-video")).isEqualTo(FoundVideo.Offline)
        assertThat(asked).isEmpty()
    }
}
