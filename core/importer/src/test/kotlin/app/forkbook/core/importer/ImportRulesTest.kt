package app.forkbook.core.importer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PostTextTest {

    @Test fun readsTheCaptionOutOfInstagramsPreview() {
        val preview = "1,204 likes, 33 comments - ana.cooks on March 3, 2026: \"Lemon pasta\n200 g spaghetti\"."
        assertThat(PostText.instagramCaption(preview)).isEqualTo("Lemon pasta\n200 g spaghetti")
    }

    @Test fun aPreviewWithNoCaptionIsNull() {
        assertThat(PostText.instagramCaption("Log in to see photos and videos from friends.")).isNull()
        assertThat(PostText.instagramCaption("See Instagram photos and videos from Ana")).isNull()
        assertThat(PostText.instagramCaption("")).isNull()
        assertThat(PostText.instagramCaption(null)).isNull()
    }

    @Test fun followsRecipeLinksButNotSocialOrLinkPages() {
        val text = "Full recipe https://ana.example/lemon-pasta, more at https://linktr.ee/ana and https://www.instagram.com/ana"
        assertThat(PostText.recipeLinks(text)).containsExactly("https://ana.example/lemon-pasta")
    }
}

class DuplicatesTest {

    @Test fun theSameLinkWhateverTheTracking() {
        assertThat(Duplicates.sameLink("https://www.a.com/soup/?utm=1#top", "http://a.com/soup")).isTrue()
        assertThat(Duplicates.sameLink("https://a.com/soup", "https://a.com/stew")).isFalse()
        assertThat(Duplicates.sameLink(null, "https://a.com/soup")).isFalse()
    }

    @Test fun theSameTitleAndMostlyTheSameFood() {
        val a = listOf("1 cup flour", "2 eggs", "1 cup milk")
        val b = listOf("2 cups flour", "3 large eggs", "200 ml milk", "1 tsp salt")
        assertThat(Duplicates.sameRecipe("Pancakes!", a, "pancakes", b)).isTrue()
        assertThat(Duplicates.sameRecipe("Pancakes", a, "Waffles", b)).isFalse()
        assertThat(Duplicates.sameRecipe("Pancakes", a, "Pancakes", listOf("1 kg beef", "2 onions"))).isFalse()
        assertThat(Duplicates.sameRecipe("Pancakes", emptyList(), "Pancakes", b)).isFalse()
    }
}

class ImportPolicyTest {
    @Test fun eachTryWaitsLonger() {
        assertThat(ImportPolicy.backoffMs(1)).isLessThan(ImportPolicy.backoffMs(2))
        assertThat(ImportPolicy.backoffMs(2)).isLessThan(ImportPolicy.backoffMs(3))
    }
}
