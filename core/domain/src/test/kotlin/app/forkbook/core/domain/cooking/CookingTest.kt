package app.forkbook.core.domain.cooking

import app.forkbook.core.domain.units.TemperatureConverter
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.UnitSystem
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CookingLinesTest {

    private fun line(text: String, factor: Double = 1.0, system: UnitSystem = UnitSystem.AS_WRITTEN, grams: Double? = null) =
        CookingLines.line(Ingredient("i", text, grams = grams), factor, system)

    @Test fun asWrittenAtTheSameServingsKeepsTheLine() {
        val l = line("2 cups all-purpose flour, sifted")
        assertThat(l.changed).isFalse()
        assertThat(l.writtenAmount).isEqualTo("2 cups")
        assertThat(l.rest).isEqualTo("all-purpose flour, sifted")
        assertThat(l.original).isEqualTo("2 cups all-purpose flour, sifted")
    }

    @Test fun aLineWithNoAmountStaysAsItIs() {
        val l = line("salt, to taste", factor = 2.0, system = UnitSystem.METRIC)
        assertThat(l.changed).isFalse()
        assertThat(l.writtenAmount).isNull()
        assertThat(l.rest).isEqualTo("salt, to taste")
    }

    @Test fun scalingMultipliesTheAmount() {
        val l = line("2 cups flour", factor = 1.5)
        assertThat(l.amount!!.number.value).isEqualTo(3.0)
        assertThat(l.amount!!.unit).isEqualTo(MeasureUnit.CUP)
        assertThat(l.rest).isEqualTo("flour")
    }

    @Test fun metricUsesTheLinesOwnWeight() {
        val l = line("2 cups flour", system = UnitSystem.METRIC, grams = 250.0)
        assertThat(l.amount!!.unit).isEqualTo(MeasureUnit.GRAM)
        assertThat(l.amount!!.number.value).isEqualTo(250.0)
        assertThat(l.amount!!.approximate).isTrue()
    }

    @Test fun aStatedWeightComesOutOfTheLineWhenConverted() {
        val l = line("2 cups (250 g) flour, sifted", system = UnitSystem.METRIC)
        assertThat(l.amount!!.number.value).isEqualTo(250.0)
        assertThat(l.rest).isEqualTo("flour, sifted")
    }

    @Test fun liquidsStayVolumes() {
        val l = line("1 cup whole milk", system = UnitSystem.METRIC, grams = 244.0)
        assertThat(l.amount!!.unit).isEqualTo(MeasureUnit.MILLILITER)
    }

    @Test fun unitsAlreadyInTheSystemStayAsWritten() {
        assertThat(line("1500 g potatoes", system = UnitSystem.METRIC).changed).isFalse()
        assertThat(line("2 tbsp oil", system = UnitSystem.METRIC).changed).isFalse()
        assertThat(line("2 cups milk", system = UnitSystem.US).changed).isFalse()
        assertThat(line("3 eggs", system = UnitSystem.US).changed).isFalse()
    }

    @Test fun scalingThemAppliesAnyway() {
        assertThat(line("500 g potatoes", factor = 2.0, system = UnitSystem.METRIC).amount!!.unit).isEqualTo(MeasureUnit.KILOGRAM)
    }

    @Test fun countsAgreeWithTheNewAmount() {
        assertThat(line("1 onion, diced", factor = 2.0).rest).isEqualTo("onions, diced")
        assertThat(line("2 onions", factor = 0.5).rest).isEqualTo("onion")
        assertThat(line("1 clove garlic", factor = 3.0).unitWord).isEqualTo("cloves")
        assertThat(line("2 cloves garlic", factor = 0.5).unitWord).isEqualTo("clove")
    }

    @Test fun aFractionOfACountedItemGivesItsWeight() {
        val l = line("2 eggs", factor = 0.75, grams = 100.0)
        assertThat(l.amount!!.number.isFraction).isTrue()
        assertThat(l.amount!!.gramsHint).isWithin(0.01).of(75.0)
    }

    @Test fun aSizeWordStaysWithTheFood() {
        assertThat(line("2 large eggs", factor = 2.0).rest).isEqualTo("large eggs")
    }
}

class StepPartsTest {

    @Test fun durationsAreSplitOut() {
        val parts = StepParts.split("Bake for 25 minutes.", UnitSystem.AS_WRITTEN)
        assertThat(parts).hasSize(3)
        assertThat(parts[0]).isEqualTo(StepPart.Words("Bake for "))
        assertThat((parts[1] as StepPart.Duration).text).isEqualTo("25 minutes")
        assertThat(parts[2]).isEqualTo(StepPart.Words("."))
    }

    @Test fun temperaturesConvertOnlyWhenAsked() {
        assertThat(StepParts.split("Heat to 350°F", UnitSystem.AS_WRITTEN)).containsExactly(StepPart.Words("Heat to 350°F"))
        assertThat(StepParts.split("Heat to 350°F", UnitSystem.US)).containsExactly(StepPart.Words("Heat to 350°F"))
        val parts = StepParts.split("Heat to 350°F", UnitSystem.METRIC)
        assertThat(parts).containsExactly(StepPart.Words("Heat to "), StepPart.Temperature(180.0, TemperatureConverter.Scale.CELSIUS)).inOrder()
    }

    @Test fun bothInOneStep() {
        val parts = StepParts.split("Bake at 180 °C for 25–30 min", UnitSystem.US)
        assertThat(parts.filterIsInstance<StepPart.Temperature>().single().value).isEqualTo(350.0)
        assertThat(parts.filterIsInstance<StepPart.Duration>().single().span.highMs).isEqualTo(30 * 60_000L)
    }

    @Test fun aStepThatGivesBothScalesIsLeftAlone() {
        assertThat(StepParts.split("Heat to 350°F (180°C)", UnitSystem.METRIC).filterIsInstance<StepPart.Temperature>()).isEmpty()
    }
}

class StepIngredientsTest {

    private val lines = listOf(
        "2 cups all-purpose flour", "1 tsp baking powder", "2 tbsp soy sauce", "3 large eggs", "1 tbsp olive oil", "1 tsp sesame oil",
        "Salt, to taste", "1 onion, diced", "2 cloves garlic",
    )

    private fun names(step: String) = StepIngredients.matching(step, lines).map { lines[it] }

    @Test fun theLastWordOfTheFoodIsEnough() {
        assertThat(names("Sift the flour into a bowl.")).containsExactly("2 cups all-purpose flour")
    }

    @Test fun pluralsAndCaseDontMatter() {
        assertThat(names("Crack the Egg.")).containsExactly("3 large eggs")
        assertThat(names("Chop the onions.")).containsExactly("1 onion, diced")
    }

    @Test fun inListOrder() {
        assertThat(names("Whisk the eggs into the flour.")).containsExactly("2 cups all-purpose flour", "3 large eggs").inOrder()
    }

    @Test fun aGeneralWordAloneMatchesNothing() {
        assertThat(names("Pour the sauce over the top.")).isEmpty()
        assertThat(names("Add the powder.")).isEmpty()
        assertThat(names("Stir in the soy sauce.")).containsExactly("2 tbsp soy sauce")
        assertThat(names("Add baking powder.")).containsExactly("1 tsp baking powder")
    }

    @Test fun theFullestNameWinsAmongLookalikes() {
        assertThat(names("Heat the olive oil.")).containsExactly("1 tbsp olive oil")
        assertThat(names("Heat the oil.")).containsExactly("1 tbsp olive oil", "1 tsp sesame oil").inOrder()
    }

    @Test fun nothingMentionedNothingShown() {
        assertThat(names("Preheat the oven.")).isEmpty()
    }

    @Test fun accentsDontMatter() {
        assertThat(StepIngredients.matching("Rale o limao", listOf("1 limão"))).containsExactly(0)
    }
}
