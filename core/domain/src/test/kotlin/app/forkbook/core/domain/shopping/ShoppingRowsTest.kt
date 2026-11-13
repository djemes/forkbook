package app.forkbook.core.domain.shopping

import app.forkbook.core.domain.shopping.ShoppingParts.withParts
import app.forkbook.core.domain.units.KitchenNumber
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.ShoppingItem
import app.forkbook.core.model.ShoppingNameRule
import app.forkbook.core.model.ShoppingView
import app.forkbook.core.model.UnitSystem
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ShoppingRowsTest {

    private var position = 0L

    /** A recipe line as the list stores it: what to buy read from the line, at [scale]. */
    private fun line(text: String, recipe: String = "soup", scale: Double = 1.0, checked: Boolean = false): ShoppingItem {
        val title = recipe.replaceFirstChar { it.uppercase() }
        val item = ShoppingItem(id = "i${++position}", text = text, scale = scale, recipeId = recipe, recipeTitle = title, checked = checked, position = position)
        return item.withParts(ShoppingParts.of(Ingredient(item.id, text)))
    }

    private fun typed(text: String) = ShoppingItem(id = "t${++position}", text = text, position = position)

    private fun number(n: KitchenNumber): String {
        val fraction = when (n.numerator to n.denominator) {
            1 to 2 -> "½"
            1 to 3 -> "⅓"
            2 to 3 -> "⅔"
            1 to 4 -> "¼"
            3 to 4 -> "¾"
            1 to 8 -> "⅛"
            0 to 1 -> ""
            else -> "${n.numerator}/${n.denominator}"
        }
        return if (n.whole == 0 && fraction.isNotEmpty()) fraction else "${if (n.isFraction) n.whole else n.value.toLong().takeIf { n.value % 1.0 == 0.0 } ?: n.value}$fraction"
    }

    private fun piece(p: AmountPiece): String {
        val n = number(p.number) + (p.numberMax?.let { "–" + number(it) } ?: "")
        val unit = p.unit?.let { " " + it.name.lowercase() } ?: ""
        return n + unit + (p.need?.let { " (need ${number(it)})" } ?: "")
    }

    private fun text(row: ShoppingRow): String =
        row.name + " · " + row.amount.pieces.joinToString(" + ") { piece(it) } + (row.amount.hint?.let { " (about ${piece(it)})" } ?: "")

    private fun rows(vararg items: ShoppingItem, system: UnitSystem = UnitSystem.AS_WRITTEN, rules: List<ShoppingNameRule> = emptyList()) =
        ShoppingRows.rows(items.toList(), ShoppingRows.Options(system = system, rules = rules))

    @Test fun garlicFromFourRecipesIsOneRowInCloves() {
        val rows = rows(
            line("4 cloves garlic, smashed", "a"),
            line("3 garlic cloves, minced", "b"),
            line("2 cloves garlic", "c"),
            line("1 tbsp minced garlic", "d"),
        )
        assertThat(rows.map { text(it) }).containsExactly("garlic · 12 clove (about 2 head)")
        assertThat(rows.single().items).hasSize(4)
    }

    @Test fun aRangeAddsUpAtBothEnds() {
        assertThat(rows(line("3–4 cloves garlic", "a"), line("2 cloves garlic", "b")).map { text(it) }).containsExactly("garlic · 5–6 clove (about 1 head)")
    }

    @Test fun spoonsAndCupsMakeAFriendlyTotal() {
        val rows = rows(line("1 tsp olive oil", "a"), line("2 tbsp olive oil", "b"), line("½ cup olive oil", "c"))
        assertThat(text(rows.single())).isEqualTo("olive oil · ½ cup + 2 tablespoon")
        assertThat(text(rows(line("9 tbsp olive oil")).single())).isEqualTo("olive oil · ½ cup + 1 tablespoon")
        assertThat(text(rows(line("1 tbsp olive oil", "a"), line("1½ tsp olive oil", "b")).single())).isEqualTo("olive oil · 1 tablespoon + 1½ teaspoon")
    }

    @Test fun metricVolumesStayMetric() {
        assertThat(text(rows(line("200 ml milk", "a"), line("1 cup milk", "b"), system = UnitSystem.METRIC).single())).isEqualTo("milk · 435 milliliter")
        assertThat(text(rows(line("1 cup milk", "a"), line("200 ml milk", "b"), system = UnitSystem.US).single())).isEqualTo("milk · 1¾ cup + 2 tablespoon")
    }

    @Test fun gramsAndKilogramsAddUp() {
        assertThat(text(rows(line("500 g flour", "a"), line("1 kg flour", "b")).single())).isEqualTo("flour · 1.5 kilogram")
        assertThat(text(rows(line("500 g ground beef", "a"), line("1 lb ground beef", "b"), system = UnitSystem.US).single()))
            .isEqualTo("ground beef · 2⅛ pound")
    }

    @Test fun aWeightAndAVolumeWithNoTableStaySideBySide() {
        assertThat(text(rows(line("200 g flour", "a"), line("1 cup flour", "b")).single())).isEqualTo("flour · 200 gram + 1 cup")
    }

    @Test fun theSameFoodInAnotherLanguageStaysApart() {
        assertThat(rows(line("2 cloves garlic", "a"), line("2 dentes de alho", "b")).map { it.name }).containsExactly("garlic", "alho").inOrder()
    }

    @Test fun countsRoundUpAndSayWhatsNeeded() {
        assertThat(text(rows(line("½ red onion, diced")).single())).isEqualTo("red onion · 1 (need ½)")
        assertThat(text(rows(line("1½ lemons")).single())).isEqualTo("lemon · 2 (need 1½)")
        assertThat(text(rows(line("3 tbsp honey")).single())).isEqualTo("honey · 3 tablespoon")
        assertThat(text(rows(line("2 onions", scale = 0.75)).single())).isEqualTo("onion · 2 (need 1½)")
    }

    @Test fun juiceAndZestComeFromTheSameLemons() {
        val row = rows(line("3 tbsp lemon juice", "a"), line("zest of 1 lemon", "b")).single()
        assertThat(text(row)).isEqualTo("lemon · 2 (need 1½)")
        assertThat(row.uses).containsExactly("lemon juice", "lemon zest").inOrder()
        assertThat(row.estimate).isTrue()
        assertThat(row.aisle).isEqualTo(Aisle.PRODUCE)
        // A whole lemon is one more.
        assertThat(text(rows(line("3 tbsp lemon juice", "a"), line("1 lemon, sliced", "b")).single())).isEqualTo("lemon · 3 (need 2½)")
    }

    @Test fun aTypedItemJoinsTheRecipesRowAndGetsAnAisle() {
        val rows = rows(line("2 cloves garlic"), typed("Garlic"), typed("paper towels"))
        assertThat(rows.map { it.name }).containsExactly("garlic", "paper towels").inOrder()
        assertThat(rows[0].items).hasSize(2)
        assertThat(text(rows[0])).isEqualTo("garlic · 2 clove")
        assertThat(rows[1].aisle).isEqualTo(Aisle.HOUSEHOLD)
        assertThat(rows[1].amount.pieces).isEmpty()
    }

    @Test fun mergeIsRememberedAndSplitUndoesIt() {
        val items = arrayOf(line("2 scallions", "a"), line("3 green onions", "b"))
        assertThat(rows(*items)).hasSize(2)
        val rules = ShoppingRows.merge(rows(*items).reversed())
        val merged = rows(*items, rules = rules).single()
        assertThat(merged.name).isEqualTo("green onion")
        assertThat(text(merged)).isEqualTo("green onion · 5")
        assertThat(merged.canSplit).isTrue()

        val (keep, drop) = ShoppingRows.split(merged, rules)
        assertThat(keep).isEmpty()
        assertThat(rows(*items, rules = rules.filterNot { it.key in drop })).hasSize(2)
    }

    @Test fun splitKeepsOneNamesRecipesApartUntilMerged() {
        val items = arrayOf(line("2 cloves garlic", "a"), line("3 cloves garlic", "b"))
        val (keep, _) = ShoppingRows.split(rows(*items).single(), emptyList())
        val apart = rows(*items, rules = keep)
        assertThat(apart.map { text(it) }).containsExactly("garlic · 2 clove", "garlic · 3 clove").inOrder()
        assertThat(apart.map { it.key }.distinct()).hasSize(2)
        val again = ShoppingRows.merge(apart)
        assertThat(rows(*items, rules = again).map { text(it) }).containsExactly("garlic · 5 clove (about 1 head)")
    }

    @Test fun aMergeLoopStops() {
        val rules = listOf(ShoppingNameRule("a", mergeInto = "b"), ShoppingNameRule("b", mergeInto = "a")).associateBy { it.key }
        assertThat(ShoppingRows.resolve("a", rules)).isEqualTo("a")
    }

    @Test fun theListGoesByAisleWithTickedRowsInTheCartAndStaplesApart() {
        val items = listOf(
            line("2 onions"), line("1 cup rice"), line("400 ml coconut milk"), line("1 tsp salt"),
            line("1 baguette", checked = true), typed("Milk"),
        )
        val list = ShoppingRows.list(items, ShoppingRows.Options(collapsed = listOf("salt")))
        assertThat(list.sections.map { it.aisle }).containsExactly(Aisle.PRODUCE, Aisle.DAIRY_EGGS, Aisle.PANTRY).inOrder()
        assertThat(list.sections.last().rows.map { it.name }).containsExactly("rice", "coconut milk").inOrder()
        assertThat(list.probablyHave.map { it.name }).containsExactly("salt")
        assertThat(list.inCart.map { it.name }).containsExactly("baguette")
        assertThat(list.recipes.map { it.title }).containsExactly("Soup")
    }

    @Test fun aToZSortsByName() {
        val list = ShoppingRows.list(listOf(line("2 onions"), typed("Bread"), line("1 carrot")), ShoppingRows.Options(view = ShoppingView.A_TO_Z))
        assertThat(list.sections.single().aisle).isNull()
        assertThat(list.sections.single().rows.map { it.name }).containsExactly("Bread", "carrot", "onion").inOrder()
        // Views from before 8.17 show By aisle.
        assertThat(ShoppingRows.list(listOf(line("2 onions")), ShoppingRows.Options(view = ShoppingView.BY_RECIPE)).sections.single().aisle).isEqualTo(Aisle.PRODUCE)
    }

    @Test fun aMovedFoodGoesWhereTheUserPutItEveryTime() {
        val list = ShoppingRows.list(listOf(line("400 ml coconut milk"), typed("Coconut milk")), ShoppingRows.Options(remembered = mapOf("coconut milk" to Aisle.DRINKS)))
        assertThat(list.sections.single().aisle).isEqualTo(Aisle.DRINKS)
        assertThat(list.sections.single().rows.single().items).hasSize(2)
    }

    @Test fun anItemTypedBeforeFormatTwoIsReadFromItsText() {
        val row = rows(ShoppingItem("old", "2 lemons", position = 1)).single()
        assertThat(text(row)).isEqualTo("lemons · 2")
    }

    @Test fun butterInUsUnitsSaysSticks() {
        assertThat(text(rows(line("6 tbsp butter"), system = UnitSystem.US).single())).isEqualTo("butter · ¼ cup + 2 tablespoon (about 1 stick)")
        assertThat(text(rows(line("6 tbsp butter"), system = UnitSystem.METRIC).single())).isEqualTo("butter · 6 tablespoon")
        assertThat(text(rows(line("300 g butter"), system = UnitSystem.US).single())).isEqualTo("butter · 10½ ounce (about 3 stick)")
    }

    /** Owner, 2026-11-13: extra virgin olive oil is bought as olive oil; one row, named by the plain one when it's there. */
    @Test fun extraVirginOliveOilJoinsOliveOil() {
        val rows = rows(line("2 Tbsp EVOO", "a"), line("1 tbsp olive oil", "b"), line("2 colheres de sopa de azeite extra virgem", "c"), system = UnitSystem.US)
        assertThat(rows.map { it.nameKey }).containsExactly("olive oil", "azeite")
        assertThat(rows.first().name).isEqualTo("olive oil")
        assertThat(rows.first().amount.pieces.single().number.value).isEqualTo(3.0)
        // Alone, it keeps its own words.
        assertThat(rows(line("2 Tbsp EVOO", "a")).single().name).isEqualTo("extra virgin olive oil")
    }

    /** Owner, 2026-11-13: a typed item shows as typed, plural and all; a recipe line shows the canonical name. */
    @Test fun typedItemsKeepTheirWords() {
        assertThat(rows(typed("Paper towels")).single().name).isEqualTo("Paper towels")
        val lemons = rows(typed("2 lemons"), line("Juice of 1 lemon", "a"))
        assertThat(lemons.single().name).isEqualTo("lemons")
        assertThat(rows(line("Juice of 1 lemon", "a"), typed("2 lemons")).single().name).isEqualTo("lemon")
    }
}
