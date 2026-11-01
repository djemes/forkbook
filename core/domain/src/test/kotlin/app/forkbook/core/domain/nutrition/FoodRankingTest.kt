package app.forkbook.core.domain.nutrition

import app.forkbook.core.domain.nutrition.FoodRanking.Candidate
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Candidate lists are what the bundled database's name search returns for each query. */
class FoodRankingTest {
    private fun sr(name: String, energy: Boolean = true) = Candidate(name, name, "SR_LEGACY", energy)
    private fun top(query: String, vararg candidates: Candidate) = FoodRanking.rank(query, candidates.toList()).first().candidate.name

    @Test fun rawBeatsProducts() {
        assertThat(
            top(
                "onion",
                sr("Onion rings, breaded, par fried, frozen, prepared, heated in oven"),
                sr("Onions, raw"),
                sr("Onions, cooked, boiled, drained, without salt"),
                sr("Soup, onion, dry, mix")),
        ).isEqualTo("Onions, raw")
    }

    @Test fun cookedWhenAsked() {
        assertThat(top(
            "cooked rice",
            sr("Rice, white, long-grain, regular, raw, enriched"),
            sr("Rice, white, long-grain, regular, enriched, cooked"),
        )).isEqualTo("Rice, white, long-grain, regular, enriched, cooked")
    }

    @Test fun headNounUpFront() {
        assertThat(top(
            "chicken thigh",
            sr("Soup, chicken noodle, canned"),
            sr("Chicken, broilers or fryers, dark meat, thigh, meat only, raw"),
        )).isEqualTo("Chicken, broilers or fryers, dark meat, thigh, meat only, raw")
    }

    @Test fun allWordsMatter() {
        assertThat(top("brown sugar", sr("Sugars, granulated"), sr("Sugars, brown"))).isEqualTo("Sugars, brown")
    }

    @Test fun foodsWithoutEnergyGoLast() {
        assertThat(top(
            "black bean",
            sr("Beans, black, mature seeds, raw (0% moisture)", energy = false),
            sr("Beans, black, mature seeds, raw"),
        )).isEqualTo("Beans, black, mature seeds, raw")
    }

    @Test fun brandsAndBabyFoodLose() {
        assertThat(top("carrot", sr("Babyfood, carrots, strained"), sr("Carrots, raw"), sr("CAMPBELL'S, carrot soup"))).isEqualTo("Carrots, raw")
    }

    @Test fun srLegacyBeatsSurveyOnATie() {
        val fndds = Candidate("f", "Onions, raw", "FNDDS", true)
        assertThat(FoodRanking.rank("onion", listOf(fndds, sr("Onions, raw"))).first().candidate.dataType).isEqualTo("SR_LEGACY")
    }

    @Test fun confidenceIsHighForAClearMatch() {
        val ranked = FoodRanking.rank("onion", listOf(sr("Onions, raw"), sr("Onion rings, breaded, par fried, frozen, prepared, heated in oven")))
        assertThat(ranked.first().confidence).isAtLeast(0.7)
        assertThat(ranked.last().confidence).isLessThan(0.3)
    }

    @Test fun emptyQueryRanksNothing() {
        assertThat(FoodRanking.rank("", listOf(sr("Onions, raw")))).isEmpty()
    }
}
