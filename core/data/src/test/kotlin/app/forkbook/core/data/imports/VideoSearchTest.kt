package app.forkbook.core.data.imports

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.TestDb
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeSource
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.Step
import app.forkbook.core.model.VideoFindState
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
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** "Find videos for my recipes" (Phase 8.15), over made-up pages. */
@RunWith(AndroidJUnit4::class)
class VideoSearchTest {
    private val t = TestDb()
    private var online = true
    private val asked = mutableListOf<String>()
    private val html = headersOf(HttpHeaders.ContentType, ContentType.Text.Html.toString())
    private val pages = PageClient(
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
    )
    private val search = VideoSearch(t.db, t.repository, pages, {}, { online }) { t.now }

    @After fun tearDown() = t.close()

    private suspend fun save(id: String, url: String?, platform: SourcePlatform? = SourcePlatform.WEB, video: String? = null) = t.repository.save(
        Recipe(
            id = id,
            title = id,
            origin = Origin.IMPORTED_WEB,
            source = RecipeSource(platform = platform, url = url),
            videoUrl = video,
            ingredients = listOf(Ingredient("$id-i", "1 egg")),
            steps = listOf(Step("$id-s", "Cook.")),
        ),
    )

    @Test fun findsEachRecipesOwnVideo() = runTest {
        save("a", "https://example.com/with-video")
        save("b", "https://example.com/plain")
        save("c", "https://example.com/gone")
        save("d", "https://example.com/with-video-too", video = "https://vimeo.com/76979871")
        save("e", null)
        save("f", "https://youtu.be/bbbbbbbbbbb", SourcePlatform.YOUTUBE)

        val plan = search.plan()
        assertThat(plan.pages.map { it.id }).containsExactly("a", "b", "c")
        assertThat(plan.total).isEqualTo(4)
        val id = search.start(plan)!!
        // The post is the video, with no request.
        assertThat(t.repository.get("f")!!.videoUrl).isEqualTo("https://www.youtube.com/watch?v=bbbbbbbbbbb")
        assertThat(asked).isEmpty()

        assertThat(search.runDue()).isNull()
        assertThat(t.repository.get("a")!!.videoUrl).isEqualTo("https://www.youtube.com/watch?v=aaaaaaaaaaa")
        assertThat(t.repository.get("b")!!.videoUrl).isNull()
        assertThat(t.repository.get("c")!!.videoUrl).isNull()
        // One the user set stays.
        assertThat(t.repository.get("d")!!.videoUrl).isEqualTo("https://vimeo.com/76979871")
        val job = t.db.importDao().job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.SAVED)
        assertThat(job.kind).isEqualTo(ImportKind.VIDEOS)
        assertThat(decodeVideos(job.input).map { it.state })
            .containsExactly(VideoFindState.FOUND, VideoFindState.NONE, VideoFindState.FAILED).inOrder()
    }

    @Test fun waitsForAConnection() = runTest {
        save("a", "https://example.com/with-video")
        online = false
        val id = search.start(search.plan())!!
        assertThat(t.db.importDao().job(id)!!.status).isEqualTo(ImportStatus.WAITING_NETWORK)
        assertThat(search.runDue()).isNotNull()
        assertThat(asked).isEmpty()
        online = true
        assertThat(search.runDue()).isNull()
        assertThat(t.repository.get("a")!!.videoUrl).isEqualTo("https://www.youtube.com/watch?v=aaaaaaaaaaa")
    }

    @Test fun nothingToLookAt() = runTest {
        save("a", "https://example.com/x", video = "https://vimeo.com/76979871")
        assertThat(search.plan().total).isEqualTo(0)
        assertThat(search.start(search.plan())).isNull()
    }
}
