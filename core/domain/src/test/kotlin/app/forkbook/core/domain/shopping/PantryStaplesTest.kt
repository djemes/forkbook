package app.forkbook.core.domain.shopping

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class PantryStaplesTest {

    private val staples = listOf("salt", "pepper", "water", "oil", "sugar", "flour", "sal", "pimenta-do-reino", "farinha de trigo", "açúcar")

    @Test fun theSameFoodOfAnyKindMatches() {
        listOf("salt", "kosher salt", "black pepper", "freshly ground black pepper", "cold water", "vegetable oil", "granulated sugar", "all-purpose flour")
            .forEach { assertWithMessage(it).that(PantryStaples.matches(staples, it)).isTrue() }
        listOf("sal grosso", "pimenta-do-reino moída", "farinha de trigo", "açúcar refinado", "Sugar")
            .forEach { assertWithMessage(it).that(PantryStaples.matches(staples, it)).isTrue() }
    }

    @Test fun anotherFoodEndingInTheWordDoesnt() {
        listOf("bell pepper", "olive oil", "brown sugar", "almond flour", "coconut water", "sesame oil", "pepperoni", "salted butter")
            .forEach { assertWithMessage(it).that(PantryStaples.matches(staples, it)).isFalse() }
        assertThat(PantryStaples.matches(emptyList(), "salt")).isFalse()
    }
}
