package app.forkbook.core.domain.ask

import app.forkbook.core.model.MealTargetWords
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AskParserTest {

    private fun words(text: String) = AskParser.parse(text).terms.filterNot { it.soft }.map { it.words.single() }
    private fun kinds(text: String) = AskParser.parse(text).parts.map { it.kind }

    @Test fun theRoadmapsExampleNeedsNoAi() {
        val r = AskParser.parse("650 kcal, chicken, Asian")
        assertThat(r.targets.kcalMax).isEqualTo(650.0)
        assertThat(r.terms.first().words).containsExactly("chicken")
        val asian = r.terms[1].words
        assertThat(asian).containsAtLeast("asian", "asiatica", "thai", "japanese", "japones", "korean")
        assertThat(kinds("650 kcal, chicken, Asian")).containsExactly(AskPartKind.KCAL_MAX, AskPartKind.CUISINE).inOrder()
    }

    @Test fun caloriesInManyForms() {
        assertThat(AskParser.parse("under 500 calories").targets.kcalMax).isEqualTo(500.0)
        assertThat(AskParser.parse("≤ 450 kcal").targets.kcalMax).isEqualTo(450.0)
        assertThat(AskParser.parse("a 600-calorie dinner").targets.kcalMax).isEqualTo(600.0)
        assertThat(AskParser.parse("1,200 kcal").targets.kcalMax).isEqualTo(1200.0)
        assertThat(AskParser.parse("até 1.200 calorias").targets.kcalMax).isEqualTo(1200.0)
        assertThat(AskParser.parse("2500 kJ").targets.kcalMax).isWithin(0.5).of(597.5)
        assertThat(AskParser.parse("700 kcal per serving").parts.single().range).isEqualTo(0..19)
    }

    @Test fun implausibleNumbersAreNotTargets() {
        assertThat(AskParser.parse("9 kcal").targets.kcalMax).isNull()
        assertThat(AskParser.parse("90000 kcal").targets.kcalMax).isNull()
    }

    @Test fun proteinCarbsAndFat() {
        val r = AskParser.parse("at least 40 g protein, under 30g carbs, 15 g of fat")
        assertThat(r.targets.proteinMinG).isEqualTo(40.0)
        assertThat(r.targets.carbsMaxG).isEqualTo(30.0)
        assertThat(r.targets.fatMaxG).isEqualTo(15.0)
        assertThat(r.terms).isEmpty()
        assertThat(AskParser.parse("pelo menos 35 g de proteína").targets.proteinMinG).isEqualTo(35.0)
    }

    @Test fun wordsWithoutNumbersUseTheDefaults() {
        val r = AskParser.parse("high protein low carb quick lunch")
        assertThat(r.targets.proteinMinG).isEqualTo(MealTargetWords.HIGH_PROTEIN_G)
        assertThat(r.targets.carbsMaxG).isEqualTo(MealTargetWords.LOW_CARB_G)
        assertThat(r.maxMinutes).isEqualTo(MealTargetWords.QUICK_MINUTES)
        assertThat(r.matchTerms).isEmpty()
        assertThat(r.terms.single().soft).isTrue()
        assertThat(AskParser.parse("algo leve e rápido").targets.kcalMax).isEqualTo(MealTargetWords.LIGHT_KCAL)
        assertThat(AskParser.parse("rico em proteína").targets.proteinMinG).isEqualTo(MealTargetWords.HIGH_PROTEIN_G)
    }

    @Test fun wordsWithoutNumbersUseTheUsersMealTargets() {
        val mine = MealTargetWords(lightKcal = 420.0, highProteinG = 40.0, lowCarbG = 20.0, lowFatG = 10.0, quickMinutes = 20)
        val r = AskParser.parse("light high protein low carb low fat quick", mine)
        assertThat(r.targets.kcalMax).isEqualTo(420.0)
        assertThat(r.targets.proteinMinG).isEqualTo(40.0)
        assertThat(r.targets.carbsMaxG).isEqualTo(20.0)
        assertThat(r.targets.fatMaxG).isEqualTo(10.0)
        assertThat(r.maxMinutes).isEqualTo(20)
        // A number typed in the request still wins.
        assertThat(AskParser.parse("light, under 600 kcal", mine).targets.kcalMax).isEqualTo(600.0)
    }

    @Test fun aNumberWinsOverItsDefaultAndOnlyOneChipShows() {
        val r = AskParser.parse("high protein, 45 g protein")
        assertThat(r.targets.proteinMinG).isEqualTo(45.0)
        assertThat(r.parts).hasSize(1)
        assertThat(r.terms).isEmpty()
    }

    @Test fun time() {
        assertThat(AskParser.parse("in 20 minutes").maxMinutes).isEqualTo(20)
        assertThat(AskParser.parse("under 1 hour").maxMinutes).isEqualTo(60)
        assertThat(AskParser.parse("30-minute pasta").maxMinutes).isEqualTo(30)
        assertThat(words("30-minute pasta")).containsExactly("pasta")
        assertThat(AskParser.parse("em 15 minutos").maxMinutes).isEqualTo(15)
    }

    @Test fun breakfastIsNotFast() {
        val r = AskParser.parse("breakfast")
        assertThat(r.maxMinutes).isNull()
        assertThat(r.parts.single().kind).isEqualTo(AskPartKind.MEAL)
    }

    @Test fun sentencesKeepOnlyTheirFoods() {
        assertThat(words("I have chicken and vegetables")).containsExactly("chicken", "vegetabl").inOrder()
        assertThat(words("eu tenho frango e batatas")).containsExactly("frango", "batata").inOrder()
        assertThat(words("something comforting")).containsExactly("comforting")
        assertThat(words("homemade beef ramen")).containsExactly("homemade", "beef", "ramen").inOrder()
    }

    @Test fun pluralsFindSingulars() {
        assertThat(words("tomatoes eggs berries")).containsExactly("tomato", "egg", "berr").inOrder()
        assertThat(words("glass")).containsExactly("glass")
    }

    @Test fun cuisinesAndMealsInEitherLanguageAndAccents() {
        assertThat(kinds("comida japonesa")).containsExactly(AskPartKind.CUISINE)
        assertThat(kinds("Japonês")).containsExactly(AskPartKind.CUISINE)
        assertThat(kinds("middle eastern")).containsExactly(AskPartKind.CUISINE)
        assertThat(kinds("café da manhã")).containsExactly(AskPartKind.MEAL)
        assertThat(AskParser.parse("café da manhã").parts.single().words).isEqualTo("café da manhã")
        assertThat(kinds("jantar")).containsExactly(AskPartKind.MEAL)
    }

    @Test fun withoutLeavesRecipesOut() {
        val r = AskParser.parse("chicken without nuts, dairy-free")
        assertThat(r.without.map { it.words.single() }).containsExactly("nut", "dairy")
        assertThat(words("chicken without nuts, dairy-free")).containsExactly("chicken")
        assertThat(AskParser.parse("bolo sem glúten").without.single().words).containsExactly("gluten")
    }

    @Test fun similarTo() {
        val r = AskParser.parse("similar to my lasagna, under 600 kcal")
        assertThat(r.similarTo).isEqualTo("lasagna")
        assertThat(r.targets.kcalMax).isEqualTo(600.0)
        assertThat(r.terms).isEmpty()
        assertThat(AskParser.parse("parecido com o strogonoff").similarTo).isEqualTo("strogonoff")
    }

    @Test fun plainSearchesStayPlain() {
        val r = AskParser.parse("lasagna")
        assertThat(r.parts).isEmpty()
        assertThat(r.terms.single().words).containsExactly("lasagna")
        assertThat(AskParser.parse("   ").isEmpty).isTrue()
        assertThat(AskParser.parse("the a").isEmpty).isTrue()
    }

    @Test fun ftsSyntaxCannotGetThrough() {
        val r = AskParser.parse("\"rice\" OR -beans* NEAR(x)")
        assertThat(r.terms.flatMap { it.words }.all { w -> w.all { it.isLetterOrDigit() } }).isTrue()
    }

    @Test fun removingAPartTidiesTheText() {
        val text = "650 kcal, chicken, Asian"
        val r = AskParser.parse(text)
        assertThat(AskParser.remove(text, r.parts[0])).isEqualTo("chicken, Asian")
        assertThat(AskParser.remove(text, r.parts[1])).isEqualTo("650 kcal, chicken")
        val middle = "chicken, quick, Thai"
        assertThat(AskParser.remove(middle, AskParser.parse(middle).parts.first { it.kind == AskPartKind.TIME_MAX })).isEqualTo("chicken, Thai")
    }

    @Test fun numbersReadBothWays() {
        assertThat(AskParser.number("1,5")).isEqualTo(1.5)
        assertThat(AskParser.number("1.5")).isEqualTo(1.5)
        assertThat(AskParser.number("1.200")).isEqualTo(1200.0)
    }
}
