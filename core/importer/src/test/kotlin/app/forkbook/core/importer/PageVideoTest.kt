package app.forkbook.core.importer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Made-up recipe pages, shaped like the recipe plugins' (Phase 8.15). */
class PageVideoTest {

    private val recipe = """"@type":"Recipe","name":"Lemon tart","recipeIngredient":["200 g flour","2 lemons"],"recipeInstructions":["Bake."]"""

    private fun page(head: String = "", body: String = "") =
        "<html><head><title>Lemon tart</title>$head</head><body><main><article><h1>Lemon tart</h1>$body</article></main></body></html>"

    private fun ld(json: String) = """<script type="application/ld+json">$json</script>"""

    private fun video(html: String) = RecipePage.read(html, "https://example.com/lemon-tart")

    @Test fun jsonLdVideoObject() {
        val html = page(
            ld(
                """{"@context":"https://schema.org",$recipe,"video":{"@type":"VideoObject","name":"Lemon tart",
                "contentUrl":"https://www.youtube.com/watch?v=aaaaaaaaaaa","embedUrl":"https://www.youtube.com/embed/aaaaaaaaaaa"}}""",
            ),
        )
        val read = video(html)
        assertThat(read.video).isEqualTo("https://www.youtube.com/watch?v=aaaaaaaaaaa")
        assertThat(read.draft!!.videoUrl).isEqualTo("https://www.youtube.com/watch?v=aaaaaaaaaaa")
    }

    @Test fun jsonLdVideoByIdInTheGraph() {
        val html = page(
            ld(
                """{"@context":"https://schema.org","@graph":[{"@type":"WebPage","@id":"https://example.com/lemon-tart"},
                {$recipe,"video":{"@id":"https://example.com/lemon-tart#video"}},
                {"@type":"VideoObject","@id":"https://example.com/lemon-tart#video","embedUrl":"https://player.vimeo.com/video/76979871?h=8272103f6e"}]}""",
            ),
        )
        assertThat(video(html).video).isEqualTo("https://vimeo.com/76979871/8272103f6e")
    }

    @Test fun jsonLdVideoFile() {
        val html = page(ld("""{$recipe,"video":[{"@type":"VideoObject","contentUrl":"https://videos.example.com/lemon-tart.mp4"}]}"""))
        assertThat(video(html).video).isEqualTo("https://videos.example.com/lemon-tart.mp4")
    }

    @Test fun aVideoObjectOutsideTheRecipeIsntItsVideo() {
        val html = page(
            ld("""{"@context":"https://schema.org","@graph":[{$recipe},{"@type":"VideoObject","contentUrl":"https://ads.example.net/clip.mp4"}]}"""),
        )
        assertThat(video(html).video).isNull()
    }

    @Test fun embeddedYoutubePlayer() {
        val html = page(
            ld("{$recipe}"),
            """<p>Watch me make it.</p><iframe width="560" height="315" src="https://www.youtube.com/embed/bbbbbbbbbbb?feature=oembed" allowfullscreen></iframe>""",
        )
        assertThat(video(html).video).isEqualTo("https://www.youtube.com/watch?v=bbbbbbbbbbb")
    }

    @Test fun lazyPlayersToo() {
        val lazy = page(body = """<iframe data-src="//www.youtube-nocookie.com/embed/ccccccccccc" class="lazyload"></iframe>""")
        assertThat(video(lazy).video).isEqualTo("https://www.youtube.com/watch?v=ccccccccccc")
        val lite = page(body = """<lite-youtube videoid="ddddddddddd"></lite-youtube>""")
        assertThat(video(lite).video).isEqualTo("https://www.youtube.com/watch?v=ddddddddddd")
    }

    @Test fun onlyAnAdVideo() {
        val html = page(
            ld("{$recipe}"),
            """<div class="adthrive-video-player"><iframe src="https://www.youtube.com/embed/eeeeeeeeeee"></iframe></div>
               <div id="ad-slot-3"><iframe src="https://player.vimeo.com/video/123456789"></iframe></div>
               <iframe src="https://www.youtube.com/embed/fffffffffff?autoplay=1&mute=1"></iframe>
               <iframe src="https://cdn.jwplayer.example/players/abc.html"></iframe>""",
        )
        assertThat(video(html).video).isNull()
    }

    @Test fun aSidebarVideoIsSomeoneElses() {
        val html = "<html><body><main><article><h1>Lemon tart</h1></article></main>" +
            """<aside class="sidebar"><iframe src="https://www.youtube.com/embed/ggggggggggg"></iframe></aside></body></html>"""
        assertThat(video(html).video).isNull()
    }

    @Test fun theRecipeCardsVideoWinsOverOthers() {
        val html = page(
            ld("{$recipe}"),
            """<iframe src="https://www.youtube.com/embed/hhhhhhhhhhh"></iframe>
               <div class="wprm-recipe-container"><div class="wprm-recipe-video"><iframe src="https://www.youtube.com/embed/iiiiiiiiiii"></iframe></div></div>""",
        )
        assertThat(video(html).video).isEqualTo("https://www.youtube.com/watch?v=iiiiiiiiiii")
    }

    @Test fun severalVideosAndNoneInTheCardIsNoVideo() {
        val html = page(
            body = """<iframe src="https://www.youtube.com/embed/jjjjjjjjjjj"></iframe><iframe src="https://www.youtube.com/embed/kkkkkkkkkkk"></iframe>""",
        )
        assertThat(video(html).video).isNull()
        val same = page(body = """<iframe src="https://www.youtube.com/embed/jjjjjjjjjjj"></iframe><iframe src="https://youtu.be/jjjjjjjjjjj"></iframe>""")
        assertThat(video(same).video).isEqualTo("https://www.youtube.com/watch?v=jjjjjjjjjjj")
    }

    @Test fun aPageWithoutVideo() {
        val html = page(ld("{$recipe}"), """<p>No video today.</p><img src="https://example.com/tart.jpg">""")
        val read = video(html)
        assertThat(read.video).isNull()
        assertThat(read.draft!!.videoUrl).isNull()
    }

    @Test fun pastedSchemaJsonKeepsItsVideo() {
        val json = """{"@context":"https://schema.org",$recipe,"video":"https://youtu.be/lllllllllll"}"""
        assertThat(RecipeJson.read(json).single().videoUrl).isEqualTo("https://www.youtube.com/watch?v=lllllllllll")
    }

    @Test fun forkbookJsonVideo() {
        val json = """{"format":"forkbook-recipes","version":2,"recipes":[{"name":"Tart","ingredients":["2 lemons"],"steps":["Bake."],
            "video":"https://vimeo.com/76979871"},{"name":"Pie","ingredients":["1 apple"],"steps":["Bake."],"video":"watch it on my channel"}]}"""
        val drafts = RecipeJson.read(json)
        assertThat(drafts[0].videoUrl).isEqualTo("https://vimeo.com/76979871")
        assertThat(drafts[1].videoUrl).isNull()
    }
}
