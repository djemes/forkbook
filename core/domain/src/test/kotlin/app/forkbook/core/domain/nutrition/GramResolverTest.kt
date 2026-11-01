package app.forkbook.core.domain.nutrition

import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.ServingSize
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Portions below are USDA SR Legacy's, per one unit, as the food database stores them. */
class GramResolverTest {
    private val onion = listOf(
        ServingSize("cup, chopped", 160.0), ServingSize("cup, sliced", 115.0), ServingSize("large", 150.0),
        ServingSize("medium (2-1/2\" dia)", 110.0), ServingSize("ring", 6.0), ServingSize("small", 70.0), ServingSize("tbsp chopped", 10.0),
    )
    private val egg = listOf(
        ServingSize("cup (4.86 large eggs)", 243.0),
        ServingSize("extra large", 56.0),
        ServingSize("jumbo", 63.0),
        ServingSize("large", 50.0),
        ServingSize("medium", 44.0),
        ServingSize("small", 38.0))
    private val flour = listOf(ServingSize("cup", 125.0))
    private val butter = listOf(ServingSize("cup", 227.0), ServingSize("pat (1\" sq, 1/3\" high)", 5.0), ServingSize("stick", 113.0), ServingSize("tbsp", 14.2))
    private val garlic = listOf(ServingSize("clove", 3.0), ServingSize("cup", 136.0), ServingSize("tsp", 2.8))
    private val lemonJuice = listOf(ServingSize("cup", 244.0), ServingSize("fl oz", 30.5), ServingSize("lemon yields", 48.0), ServingSize("wedge yields", 5.9))
    private val celery = listOf(
        ServingSize("NLEA serving", 110.0),
        ServingSize("cup chopped", 101.0),
        ServingSize("stalk, large (11\"-12\" long)", 64.0),
        ServingSize("stalk, medium (7-1/2\" - 8\" long)", 40.0),
        ServingSize("stalk, small (5\" long)", 17.0),
        ServingSize("tbsp", 7.5))
    private val chickenBreast = listOf(ServingSize("oz", 28.25), ServingSize("package", 926.0), ServingSize("piece", 272.0))

    private fun grams(line: String, portions: List<ServingSize>) = GramResolver.resolve(IngredientLineParser.parse(line), portions)

    @Test fun statedWeightWins() {
        assertThat(grams("2 cups (250 g) all-purpose flour", flour)).isEqualTo(GramResolver.Result(250.0, GramsSource.STATED))
        assertThat(grams("200 g flour", flour)).isEqualTo(GramResolver.Result(200.0, GramsSource.STATED))
        assertThat(grams("1 lb ground beef", emptyList())!!.grams).isWithin(0.01).of(453.59)
        assertThat(grams("2 x 400g cans tomatoes", emptyList())!!.grams).isEqualTo(800.0)
    }

    @Test fun volumeThroughThePortion() {
        val r = grams("2 cups flour", flour)!!
        assertThat(r.grams).isWithin(0.01).of(250.0)
        assertThat(r.source).isEqualTo(GramsSource.USDA_PORTION)
        // Spoons come from the cup when there's no spoon portion: 1 tbsp = 1/16 cup.
        assertThat(grams("1 tbsp flour", flour)!!.grams).isWithin(0.01).of(125.0 / 16)
    }

    @Test fun theSameUnitsPortionIsPreferred() {
        assertThat(grams("1 tbsp butter", butter)!!.grams).isWithin(0.01).of(14.2)
        assertThat(grams("1 tsp garlic", garlic)!!.grams).isWithin(0.01).of(2.8)
    }

    @Test fun preparationPicksThePortion() {
        assertThat(grams("1 cup chopped onion", onion)!!.grams).isWithin(0.01).of(160.0)
        assertThat(grams("1 cup onion, sliced", onion)!!.grams).isWithin(0.01).of(115.0)
    }

    @Test fun countsUseSizes() {
        assertThat(grams("1 large onion", onion)!!.grams).isEqualTo(150.0)
        assertThat(grams("2 small onions", onion)!!.grams).isEqualTo(140.0)
        assertThat(grams("1 onion", onion)!!.grams).isEqualTo(110.0)
    }

    @Test fun eggsDefaultToLarge() {
        assertThat(grams("2 eggs", egg)!!.grams).isEqualTo(100.0)
        assertThat(grams("3 medium eggs", egg)!!.grams).isEqualTo(132.0)
        assertThat(grams("1 extra-large egg", egg)!!.grams).isEqualTo(56.0)
    }

    @Test fun countUnits() {
        assertThat(grams("3 cloves garlic", garlic)!!.grams).isEqualTo(9.0)
        assertThat(grams("1 stick butter", butter)!!.grams).isEqualTo(113.0)
        assertThat(grams("2 stalks celery", celery)!!.grams).isEqualTo(80.0)
        assertThat(grams("1 large stalk celery", celery)).isNotNull()
    }

    @Test fun stickWithoutAStickPortionIsHalfACup() {
        assertThat(grams("1 stick margarine", listOf(ServingSize("cup", 227.0)))!!.grams).isWithin(0.01).of(113.5)
    }

    @Test fun juiceOfALemon() {
        assertThat(grams("juice of 1 lemon", lemonJuice)!!.grams).isEqualTo(48.0)
    }

    @Test fun countsSkipPackagesAndServings() {
        assertThat(grams("2 chicken breasts", chickenBreast)!!.grams).isEqualTo(544.0)
        assertThat(grams("1 celery", celery)!!.grams).isNotEqualTo(110.0)
    }

    @Test fun densityForLiquidsWithoutAVolumePortion() {
        val r = GramResolver.resolve(IngredientLineParser.parse("1 cup chicken broth"), emptyList(), "Soup, chicken broth")!!
        assertThat(r.source).isEqualTo(GramsSource.DENSITY)
        assertThat(r.grams).isWithin(0.1).of(236.6)
    }

    @Test fun unknownIsNull() {
        assertThat(grams("2 cans kidney beans", listOf(ServingSize("cup", 256.0)))).isNull()
        assertThat(grams("spaghetti", flour)).isNull()
        assertThat(grams("1 cup mystery powder", emptyList())).isNull()
    }

    @Test fun drainedCansUseTheDrainedWeight() {
        val chickpeas = listOf(ServingSize("can drained", 253.0))
        assertThat(grams("1 (15 oz) can chickpeas, drained and rinsed", chickpeas)).isEqualTo(GramResolver.Result(253.0, GramsSource.USDA_PORTION))
        assertThat(grams("2 (15 oz) cans chickpeas, drained", chickpeas)!!.grams).isEqualTo(506.0)
        // Not drained: the whole can.
        assertThat(grams("1 (15 oz) can chickpeas", chickpeas)!!.grams).isWithin(0.1).of(425.2)
    }

    @Test fun rangesUseTheMiddle() {
        assertThat(grams("2-3 cloves garlic", garlic)!!.grams).isEqualTo(7.5)
    }

    @Test fun containerVolumeThroughPortion() {
        val r = GramResolver.resolve(IngredientLineParser.parse("1 can (400 ml) coconut milk"), listOf(ServingSize("cup", 226.0)))!!
        assertThat(r.grams).isWithin(0.1).of(400 * 226.0 / 236.588)
    }
}
