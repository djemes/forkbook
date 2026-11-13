package app.forkbook.core.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.domain.shopping.ShoppingRows
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** The shopping list over a real database (SHOP-1, SHOP-2). */
@RunWith(AndroidJUnit4::class)
class ShoppingRepositoryTest {
    private val t = TestDb()

    @After fun close() = t.close()

    private suspend fun soup(): Recipe = t.repository.save(
        Recipe(
            id = "soup",
            title = "Onion soup",
            servings = 4.0,
            preferredServings = 6.0,
            ingredients = listOf("4 onions", "1 l stock", "Salt, to taste", "Optional: croutons").mapIndexed { i, text -> Ingredient("soup-$i", text) },
            steps = listOf(Step("soup-s", "Cook.")),
        ),
    )

    private suspend fun items() = t.shopping.items.first()

    @Test fun addsThePickedLinesAsWrittenWithTheirScale() = runTest {
        val soup = soup()
        val added = t.shopping.addFromRecipe(soup, setOf("soup-0", "soup-1"), servings = 2.0)
        assertThat(added).isEqualTo(2)
        val items = items()
        assertThat(items.map { it.text }).containsExactly("4 onions", "1 l stock").inOrder()
        assertThat(items.map { it.scale }.distinct()).containsExactly(0.5)
        assertThat(items.map { it.recipeTitle }.distinct()).containsExactly("Onion soup")
    }

    @Test fun fromTheLibraryEachRecipeGoesAtItsSavedServingsWithoutWhatMostKitchensHave() = runTest {
        soup()
        assertThat(t.shopping.addRecipes(listOf("soup", "missing"))).isEqualTo(1)
        val items = items()
        assertThat(items.map { it.text }).containsExactly("4 onions", "1 l stock").inOrder()
        assertThat(items.first().scale).isEqualTo(1.5)
    }

    @Test fun typedItemsEditsChecksAndUndo() = runTest {
        t.shopping.addText("  Milk ")
        t.shopping.addText("   ")
        val milk = items().single()
        assertThat(milk.text).isEqualTo("Milk")
        assertThat(milk.fromRecipe).isFalse()

        t.shopping.setChecked(listOf(milk.id), true)
        assertThat(items().single().checked).isTrue()

        val cleared = t.shopping.clearChecked()
        assertThat(items()).isEmpty()
        t.shopping.restore(cleared)
        assertThat(items().single().checked).isTrue()

        t.shopping.addText("Bread")
        val all = t.shopping.clearAll()
        assertThat(all.map { it.text }).containsExactly("Milk", "Bread")
        assertThat(items()).isEmpty()
        t.shopping.restore(all)
        assertThat(items().map { it.text }).containsExactly("Milk", "Bread").inOrder()
        t.shopping.delete(items().filter { it.text == "Bread" }.map { it.id })

        val soup = soup()
        t.shopping.addFromRecipe(soup, setOf("soup-0"), servings = 8.0)
        val onions = items().last()
        t.shopping.edit(onions.id, "8 red onions")
        val edited = items().last()
        assertThat(edited.text).isEqualTo("8 red onions")
        assertThat(edited.scale).isEqualTo(1.0)
        assertThat(edited.name).isEqualTo("red onion")
        assertThat(edited.recipeTitle).isEqualTo("Onion soup")
    }

    @Test fun whatToBuyIsStoredFromTheLineAndRowsMerge() = runTest {
        val soup = soup()
        t.shopping.addFromRecipe(soup, setOf("soup-0"), servings = 4.0)
        t.shopping.addText("2 onions")
        val onions = items().first()
        assertThat(onions.name).isEqualTo("onion")
        assertThat(onions.quantity).isEqualTo(4.0)
        assertThat(onions.aisle).isEqualTo(Aisle.PRODUCE)
        val row = ShoppingRows.rows(items()).single()
        assertThat(row.items).hasSize(2)
        assertThat(t.shopping.isOnList("soup")).isTrue()
        assertThat(t.shopping.isOnList("stew")).isFalse()

        val gone = t.shopping.removeRecipe(ShoppingRows.recipeKey(onions))
        assertThat(gone.map { it.id }).containsExactly(onions.id)
        assertThat(items().map { it.text }).containsExactly("2 onions")
    }

    @Test fun mergeAndSplitAreRemembered() = runTest {
        t.shopping.addText("2 scallions")
        t.shopping.addText("3 green onions")
        val rows = ShoppingRows.rows(items())
        t.shopping.merge(rows.reversed())
        val merged = ShoppingRows.rows(items(), ShoppingRows.Options(rules = t.shopping.rules.first())).single()
        // Typed items show as typed (owner, 2026-11-13).
        assertThat(merged.name).isEqualTo("green onions")
        t.shopping.split(merged)
        assertThat(t.shopping.rules.first()).isEmpty()

        t.shopping.addText("1 scallion")
        val (scallions) = ShoppingRows.rows(items())
        t.shopping.split(scallions)
        assertThat(ShoppingRows.rows(items(), ShoppingRows.Options(rules = t.shopping.rules.first()))).hasSize(3)
    }

    @Test fun movingAFoodRemembersItsAisleForNextTime() = runTest {
        t.shopping.addText("400 ml coconut milk")
        t.shopping.moveToAisle(ShoppingRows.rows(items()).map { it.nameKey }, Aisle.DRINKS)
        t.shopping.addText("Coconut milk")
        val remembered = t.shopping.rememberedAisles.first()
        assertThat(ShoppingRows.rows(items(), ShoppingRows.Options(remembered = remembered)).map { it.aisle }).containsExactly(Aisle.DRINKS)
    }

    @Test fun deleteReturnsTheItemsForUndo() = runTest {
        t.shopping.addText("Milk")
        t.shopping.addText("Bread")
        val ids = items().map { it.id }
        val gone = t.shopping.delete(ids)
        assertThat(items()).isEmpty()
        t.shopping.restore(gone)
        assertThat(items().map { it.text }).containsExactly("Milk", "Bread").inOrder()
    }
}
