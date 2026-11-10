package app.forkbook.core.importer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VideoLinksTest {

    @Test fun youtubeInEveryShape() {
        val id = "dQw4w9WgXcQ"
        listOf(
            "https://www.youtube.com/watch?v=$id",
            "http://youtube.com/watch?feature=share&v=$id",
            "https://m.youtube.com/watch?v=$id",
            "https://youtu.be/$id?si=abc",
            "https://www.youtube.com/shorts/$id",
            "https://www.youtube.com/embed/$id?rel=0",
            "https://www.youtube-nocookie.com/embed/$id",
            "https://www.youtube.com/live/$id",
            "youtu.be/$id",
        ).forEach { url ->
            val link = VideoLinks.parse(url)
            assertThat(link).isEqualTo(VideoLink.YouTube(id))
            assertThat(link!!.url).isEqualTo("https://www.youtube.com/watch?v=$id")
            assertThat(link.playsInApp).isTrue()
        }
    }

    @Test fun youtubeKeepsItsStart() {
        assertThat(VideoLinks.parse("https://youtu.be/dQw4w9WgXcQ?t=90")).isEqualTo(VideoLink.YouTube("dQw4w9WgXcQ", 90))
        assertThat(VideoLinks.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=1m30s")!!.url)
            .isEqualTo("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=90s")
        assertThat(VideoLinks.seconds("1h2m3s")).isEqualTo(3723)
        assertThat(VideoLinks.seconds("0")).isNull()
        assertThat(VideoLinks.seconds("soon")).isNull()
    }

    @Test fun youtubeThumbnailNeedsNoKey() {
        assertThat((VideoLinks.parse("https://youtu.be/dQw4w9WgXcQ") as VideoLink.YouTube).thumbnailUrl)
            .isEqualTo("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg")
    }

    @Test fun aYoutubePageThatIsNoVideoOpensInYoutube() {
        val link = VideoLinks.parse("https://www.youtube.com/@somekitchen")
        assertThat(link).isInstanceOf(VideoLink.Page::class.java)
        assertThat(link!!.host).isEqualTo(VideoHost.YOUTUBE)
        assertThat(link.playsInApp).isFalse()
    }

    @Test fun vimeoPublicUnlistedAndPlayerLinks() {
        assertThat(VideoLinks.parse("https://vimeo.com/76979871")).isEqualTo(VideoLink.Vimeo("76979871"))
        assertThat(VideoLinks.parse("https://vimeo.com/76979871/8272103f6e")).isEqualTo(VideoLink.Vimeo("76979871", "8272103f6e"))
        assertThat(VideoLinks.parse("https://player.vimeo.com/video/76979871?h=8272103f6e&badge=0")).isEqualTo(VideoLink.Vimeo("76979871", "8272103f6e"))
        assertThat(VideoLinks.parse("https://vimeo.com/channels/staffpicks/76979871")).isEqualTo(VideoLink.Vimeo("76979871"))
        assertThat(VideoLinks.parse("https://vimeo.com/76979871#t=45s")).isEqualTo(VideoLink.Vimeo("76979871", startSeconds = 45))
        assertThat(VideoLinks.parse("https://vimeo.com/showcase/1234567")).isInstanceOf(VideoLink.Page::class.java)
    }

    @Test fun vimeoPlaysWithDoNotTrack() {
        val embed = VideoLink.Vimeo("76979871", "8272103f6e").embedUrl(30)
        assertThat(embed).startsWith("https://player.vimeo.com/video/76979871?")
        assertThat(embed).contains("dnt=1")
        assertThat(embed).contains("h=8272103f6e")
        assertThat(embed).endsWith("#t=30s")
    }

    @Test fun videoFilesStreamOnlyOverHttps() {
        assertThat(VideoLinks.parse("https://cdn.example.com/videos/pie.mp4?sig=1")).isEqualTo(VideoLink.File("https://cdn.example.com/videos/pie.mp4?sig=1"))
        assertThat(VideoLinks.parse("https://example.com/a.WEBM")).isInstanceOf(VideoLink.File::class.java)
        val plain = VideoLinks.parse("http://example.com/pie.mp4")
        assertThat(plain).isInstanceOf(VideoLink.Page::class.java)
        assertThat(plain!!.playsInApp).isFalse()
        // A stream playlist isn't a file the player reads.
        assertThat(VideoLinks.parse("https://example.com/live.m3u8")).isInstanceOf(VideoLink.Page::class.java)
    }

    @Test fun otherSourcesOpenOutside() {
        val reel = VideoLinks.parse("https://www.instagram.com/reel/Cabc123/") as VideoLink.Page
        assertThat(reel.host).isEqualTo(VideoHost.INSTAGRAM)
        assertThat(reel.url).isEqualTo("https://www.instagram.com/reel/Cabc123/")
        assertThat(VideoLinks.parse("https://www.tiktok.com/@cook/video/123")!!.host).isEqualTo(VideoHost.TIKTOK)
        assertThat(VideoLinks.parse("https://vm.tiktok.com/ZM123/")!!.host).isEqualTo(VideoHost.TIKTOK)
        assertThat(VideoLinks.parse("https://fb.watch/abc/")!!.host).isEqualTo(VideoHost.FACEBOOK)
        val site = VideoLinks.parse("https://www.example-kitchen.com/videos/pie") as VideoLink.Page
        assertThat(site.host).isEqualTo(VideoHost.WEB)
        assertThat(site.site).isEqualTo("example-kitchen.com")
    }

    @Test fun whatIsNotALink() {
        listOf("", "   ", "pie", "ftp://example.com/a.mp4", "javascript:alert(1)", "https://", "https://localhost/x", "two words.com")
            .forEach { assertThat(VideoLinks.parse(it)).isNull() }
    }

    @Test fun theFieldsCheck() {
        assertThat(VideoLinks.check("  ")).isEqualTo(VideoCheck.Empty)
        assertThat(VideoLinks.check("not a link")).isEqualTo(VideoCheck.Invalid)
        assertThat(VideoLinks.check("https://youtu.be/dQw4w9WgXcQ")).isEqualTo(VideoCheck.Ok(VideoLink.YouTube("dQw4w9WgXcQ")))
        assertThat(VideoLinks.normalize("https://youtu.be/dQw4w9WgXcQ")).isEqualTo("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertThat(VideoLinks.normalize("nope nope")).isNull()
    }
}
