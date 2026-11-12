package app.forkbook.core.domain.cooking

import app.forkbook.core.domain.units.TemperatureConverter
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.IngredientParts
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

    // ---- Format 2: a line's parts (Phase 8.17)

    private fun withParts(text: String, parts: IngredientParts) = Ingredient("i", text).withParts(parts)

    @Test fun bothEndsOfARangeScale() {
        val l = CookingLines.line(withParts("3–4 cloves garlic", IngredientParts(3.0, 4.0, MeasureUnit.CLOVE, "garlic")), 2.0, UnitSystem.AS_WRITTEN)
        assertThat(l.amount!!.number.value).isEqualTo(6.0)
        assertThat(l.amount!!.numberMax!!.value).isEqualTo(8.0)
        assertThat(l.unitWord).isEqualTo("cloves")
    }

    @Test fun toTasteNeverScales() {
        val l = CookingLines.line(withParts("1 tsp salt, or to taste", IngredientParts(1.0, null, MeasureUnit.TEASPOON, "salt", toTaste = true)), 2.0, UnitSystem.AS_WRITTEN)
        assertThat(l.changed).isFalse()
        assertThat(l.writtenAmount).isEqualTo("1 tsp")
    }

    @Test fun aLineWhosePartsHaveNoAmountStaysAsWritten() {
        val l = CookingLines.line(withParts("A handful of parsley", IngredientParts(name = "parsley")), 2.0, UnitSystem.AS_WRITTEN)
        assertThat(l.changed).isFalse()
    }

    @Test fun anAmountChangedInThePartsShowsAtTheSameServings() {
        val l = CookingLines.line(withParts("2 eggs", IngredientParts(3.0, name = "egg")), 1.0, UnitSystem.AS_WRITTEN)
        assertThat(l.amount!!.number.value).isEqualTo(3.0)
        assertThat(l.original).isEqualTo("2 eggs")
    }

    @Test fun aCountedUnitThePartsChangedHasNoWordOfTheLine() {
        val l = CookingLines.line(withParts("1 head garlic", IngredientParts(12.0, null, MeasureUnit.CLOVE, "garlic")), 1.0, UnitSystem.AS_WRITTEN)
        assertThat(l.amount!!.unit).isEqualTo(MeasureUnit.CLOVE)
        assertThat(l.unitWord).isNull()
    }

    private fun parts(text: String, factor: Double = 1.0) = CookingLines.line(Ingredient("i", text), factor, UnitSystem.AS_WRITTEN, withParts = true).parts

    @Test fun thePageSeesPreparationAndNoteApart() {
        val p = parts("3–4 cloves garlic, smashed then peeled")!!
        assertThat(p.name).isEqualTo("garlic")
        assertThat(p.preparation).isEqualTo("smashed then peeled")
        val rice = parts("1 cup jasmine rice (I like Lundberg White Jasmine Rice)")!!
        assertThat(rice.name).isEqualTo("jasmine rice")
        assertThat(rice.note).isEqualTo("I like Lundberg White Jasmine Rice")
    }

    @Test fun alternativesAndFlags() {
        val yogurt = parts("1 cup plain yogurt (or Greek yogurt)")!!
        assertThat(yogurt.name).isEqualTo("plain yogurt")
        assertThat(yogurt.alternatives).containsExactly("Greek yogurt")
        assertThat(parts("2 tbsp chopped parsley (optional)")!!.optional).isTrue()
        assertThat(parts("Salt, to taste")!!.toTaste).isTrue()
    }

    @Test fun theSizeWordAndAScaledCountStayWithTheFood() {
        assertThat(parts("2 large eggs")!!.name).isEqualTo("large eggs")
        assertThat(parts("2 large eggs", factor = 0.5)!!.name).isEqualTo("large egg")
    }

    @Test fun aCutBeforeTheFoodIsntPartOfTheAmount() {
        val p = parts("2 tbsp chopped parsley (optional)")!!
        assertThat(p.writtenAmount).isEqualTo("2 tbsp")
        assertThat(p.name).isEqualTo("parsley")
        assertThat(p.preparation).isEqualTo("chopped")
        assertThat(parts("3–4 cloves garlic")!!.writtenAmount).isEqualTo("3–4 cloves")
        assertThat(parts("2 eggs")!!.writtenAmount).isEqualTo("2")
        assertThat(parts("Juice of 1 lemon")).isNull()
    }

    @Test fun aLineThePartsCantHoldIsShownAsWritten() {
        assertThat(parts("For the sauce:")).isNull()
        assertThat(parts("1 2 x cups of something and more and things")).isNull()
    }

    @Test fun thePartsALineCarriesWin() {
        val ing = withParts("2 lemons", IngredientParts(2.0, name = "lemon", preparation = "juiced", note = "Meyer if you can"))
        val p = CookingLines.line(ing, 1.0, UnitSystem.AS_WRITTEN, withParts = true).parts!!
        assertThat(p.name).isEqualTo("lemons")
        assertThat(p.preparation).isEqualTo("juiced")
        assertThat(p.note).isEqualTo("Meyer if you can")
    }

    @Test fun portuguese() {
        val p = parts("2 dentes de alho picados")!!
        assertThat(p.name).contains("alho")
        assertThat(p.preparation).isEqualTo("picados")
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
