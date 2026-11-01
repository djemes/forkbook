package app.forkbook.ui.help

import androidx.lifecycle.SavedStateHandle
import app.forkbook.core.network.FoodApiError
import app.forkbook.ui.nutrition.OnlineProblem
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Every error the app can show links to a help entry (HELP-2). */
class HelpLinksTest {

    private val foodErrors = listOf(
        FoodApiError.Offline(), FoodApiError.RateLimited(), FoodApiError.InvalidKey(), FoodApiError.Server(500), FoodApiError.BadResponse(null),
    )

    @Test fun theListAboveCoversEveryErrorClass() {
        // A new subclass fails here until it's in the list, and so until it has an entry below.
        assertThat(foodErrors.map { it::class.java }.toSet()).containsExactlyElementsIn(subclasses(FoodApiError::class.java))
    }

    @Test fun foodErrorsLinkToSearchOrTheUsdaKey() {
        for (e in foodErrors) {
            val expected = if (e is FoodApiError.InvalidKey) HelpEntry.FOOD_USDA_KEY else HelpEntry.FOOD_SEARCH_FAILED
            assertThat(HelpLinks.food(e)).isEqualTo(expected)
        }
    }

    @Test fun thePickersProblemsLinkWhereTheErrorsDo() {
        for (e in foodErrors) assertThat(HelpLinks.online(OnlineProblem.of(e))).isEqualTo(HelpLinks.food(e))
    }

    @Test fun idsAreStableAndEveryTopicHasEntries() {
        HelpEntry.entries.forEach { assertThat(HelpEntry.byId(it.name)).isEqualTo(it) }
        assertThat(HelpEntry.byId("NOT_AN_ENTRY")).isNull()
        assertThat(HelpEntry.byId(null)).isNull()
        assertThat(HelpEntry.entries.map { it.topic }.toSet()).containsExactlyElementsIn(HelpTopic.entries)
        assertThat(HelpEntry.entries.filter { it.topic == HelpTopic.GLOSSARY })
            .containsExactly(HelpEntry.TERM_KCAL, HelpEntry.TERM_MACROS, HelpEntry.TERM_SERVING, HelpEntry.TERM_DV)
    }

    @Test fun aLinkOpensItsEntryOnceAndExpanded() {
        val saved = SavedStateHandle(mapOf("entry" to HelpEntry.FOOD_USDA_KEY.name))
        val vm = HelpViewModel(saved)
        assertThat(vm.state.value.focus).isEqualTo(HelpEntry.FOOD_USDA_KEY)
        assertThat(vm.state.value.expanded).containsExactly(HelpEntry.FOOD_USDA_KEY)
        vm.onEvent(HelpEvent.FocusShown)
        vm.onEvent(HelpEvent.Toggle(HelpEntry.FOOD_USDA_KEY))
        vm.onEvent(HelpEvent.Toggle(HelpEntry.TERM_KCAL))
        assertThat(vm.state.value.expanded).containsExactly(HelpEntry.TERM_KCAL)
        // Recreated (rotation): the place is kept, no second jump.
        assertThat(HelpViewModel(saved).state.value.focus).isNull()
    }

    @Test fun searchMatchesEveryWordIgnoringCaseAndAccents() {
        val texts = listOf(
            HelpText(HelpEntry.NUTRITION_ACCURACY, "A nutrição é precisa?", "É uma boa estimativa."),
            HelpText(HelpEntry.FOOD_SEARCH_FAILED, "The online food search didn't work", "Try again later."),
        )
        assertThat(HelpSearch.filter(texts, "  ")).isEqualTo(texts)
        assertThat(HelpSearch.filter(texts, "nutricao").map { it.entry }).containsExactly(HelpEntry.NUTRITION_ACCURACY)
        assertThat(HelpSearch.filter(texts, "ESTIMATIVA").map { it.entry }).containsExactly(HelpEntry.NUTRITION_ACCURACY)
        assertThat(HelpSearch.filter(texts, "later  search").map { it.entry }).containsExactly(HelpEntry.FOOD_SEARCH_FAILED)
        assertThat(HelpSearch.filter(texts, "later estimativa")).isEmpty()
    }

    private fun subclasses(base: Class<*>): Set<Class<*>> =
        base.declaredClasses.filter { base.isAssignableFrom(it) && it != base }.toSet()
}
