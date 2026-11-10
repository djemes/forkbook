package app.forkbook.core.network

import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class PageClientTest {

    private fun client(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        HttpClientFactory.create("Test", MockEngine(handler), maxRedirects = 2)

    private val html = headersOf(HttpHeaders.ContentType, ContentType.Text.Html.toString())

    @Test fun readsAPage() = runTest {
        val pages = PageClient(client { respond("<html>ok</html>", headers = html) })
        val page = (pages.page("https://a.com/soup") as Fetched.Ok).value
        assertThat(page.html).isEqualTo("<html>ok</html>")
        assertThat(page.url).isEqualTo("https://a.com/soup")
    }

    @Test fun anHttpLinkIsAskedForOverHttps() = runTest {
        var asked = ""
        val pages = PageClient(
            client {
                asked = it.url.toString()
                respond("ok", headers = html)
            },
        )
        pages.page("http://a.com/soup")
        assertThat(asked).startsWith("https://a.com/soup")
    }

    @Test fun aLongPageIsReadUpToTheLimit() = runTest {
        val pages = PageClient(client { respond("x".repeat(4 * 1024 * 1024), headers = html) })
        val page = (pages.page("https://a.com") as Fetched.Ok).value
        assertThat(page.html.length).isEqualTo(3 * 1024 * 1024)
    }

    @Test fun whatASiteSaysDecidesWhatHappensNext() = runTest {
        assertThat(PageClient(client { respond("", HttpStatusCode.Forbidden) }).page("https://a.com")).isEqualTo(Fetched.Refused)
        assertThat(PageClient(client { respond("", HttpStatusCode.NotFound) }).page("https://a.com")).isEqualTo(Fetched.Refused)
        assertThat(PageClient(client { respond("", HttpStatusCode.ServiceUnavailable) }).page("https://a.com")).isEqualTo(Fetched.Unreachable)
        assertThat(PageClient(client { throw IOException("gone") }).page("https://a.com")).isEqualTo(Fetched.Unreachable)
    }

    @Test fun aFileIsntAPage() = runTest {
        val pdf = headersOf(HttpHeaders.ContentType, ContentType.Application.Pdf.toString())
        assertThat(PageClient(client { respond("%PDF", headers = pdf) }).page("https://a.com/x.pdf")).isEqualTo(Fetched.NotAPage)
    }

    @Test fun aPictureThatIsntOneIsNull() = runTest {
        assertThat(PageClient(client { respond("<html>", headers = html) }).image("https://a.com/a.jpg")).isNull()
        val jpeg = headersOf(HttpHeaders.ContentType, ContentType.Image.JPEG.toString())
        assertThat(PageClient(client { respond(ByteArray(4), headers = jpeg) }).image("https://a.com/a.jpg")).hasLength(4)
    }
}

class SocialClientTest {

    private fun client(key: String? = null, handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        SocialClient(HttpClientFactory.create("Test", MockEngine(handler))) { key }

    @Test fun readsOembed() = runTest {
        var asked = ""
        val social = client {
            asked = it.url.toString()
            respond("""{"title":"Lemon pasta","author_name":"Ana","thumbnail_url":"https://x/a.jpg","extra":1}""")
        }
        val post = (social.tiktok("https://www.tiktok.com/@ana/video/1") as Fetched.Ok).value
        assertThat(post).isEqualTo(PostInfo("Lemon pasta", "Ana", "https://x/a.jpg"))
        assertThat(asked).startsWith("https://www.tiktok.com/oembed")
    }

    @Test fun videoInfoSaysWhetherItPlaysHere() = runTest {
        var asked = ""
        val ok = client {
            asked = it.url.toString()
            respond("""{"title":"Lemon tart","thumbnail_url":"https://i.vimeocdn.com/video/1-d_640"}""")
        }.videoInfo("https://vimeo.com/76979871", vimeo = true)
        assertThat(ok).isEqualTo(Fetched.Ok(VideoInfo("Lemon tart", "https://i.vimeocdn.com/video/1-d_640", embeddable = true)))
        assertThat(asked).startsWith("https://vimeo.com/api/oembed.json")
        // Vimeo: kept to the uploader's own sites.
        val kept = client { respond("""{"title":"Tart","domain_status_code":403}""") }.videoInfo("https://vimeo.com/1", vimeo = true)
        assertThat((kept as Fetched.Ok).value.embeddable).isFalse()
        // YouTube: embedding turned off answers 401.
        val off = client {
            asked = it.url.toString()
            respond("Unauthorized", HttpStatusCode.Unauthorized)
        }.videoInfo("https://www.youtube.com/watch?v=aaaaaaaaaaa", vimeo = false)
        assertThat(off).isEqualTo(Fetched.Ok(VideoInfo(null, null, embeddable = false)))
        assertThat(asked).startsWith("https://www.youtube.com/oembed")
        assertThat(client { throw IOException("offline") }.videoInfo("https://vimeo.com/1", vimeo = true)).isEqualTo(Fetched.Unreachable)
    }

    @Test fun aPrivateOrGonePostIsRefused() = runTest {
        assertThat(client { respond("", HttpStatusCode.NotFound) }.youtube("https://youtu.be/a")).isEqualTo(Fetched.Refused)
    }

    @Test fun noKeyMeansNoRequest() = runTest {
        var calls = 0
        val social = client {
            calls++
            respond("{}")
        }
        assertThat(social.youtubeDescription("abc")).isNull()
        assertThat(calls).isEqualTo(0)
    }

    @Test fun aKeyReadsTheDescription() = runTest {
        val social = client("key") { respond("""{"items":[{"snippet":{"description":"Recipe at https://a.com"}}]}""") }
        assertThat(social.youtubeDescription("abc")).isEqualTo("Recipe at https://a.com")
    }
}

class YoutubeLinksTest {
    @Test fun everyShapeOfLink() {
        assertThat(YoutubeLinks.videoId("https://www.youtube.com/watch?v=abc123&t=4")).isEqualTo("abc123")
        assertThat(YoutubeLinks.videoId("https://youtu.be/abc123?si=x")).isEqualTo("abc123")
        assertThat(YoutubeLinks.videoId("https://www.youtube.com/shorts/abc123")).isEqualTo("abc123")
        assertThat(YoutubeLinks.videoId("https://m.youtube.com/watch?v=abc123")).isEqualTo("abc123")
        assertThat(YoutubeLinks.videoId("https://example.com/watch?v=abc123")).isNull()
    }
}
