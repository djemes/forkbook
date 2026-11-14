// Sample recipes, the same as a user's own: not text of the app's, and debug builds only.
@file:Suppress("ForkbookHardcodedText")

package app.forkbook.debug

import app.forkbook.R
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import app.forkbook.di.DebugAction
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject

/**
 * Settings › Advanced › Load demo data (debug builds only): a few everyday recipes, through the same path as saving one,
 * so their nutrition is calculated. Fixed ids, so loading twice replaces them instead of doubling the Library.
 */
class DemoDataAction @Inject constructor(private val recipes: RecipeRepository) : DebugAction {
    override val label = R.string.debug_demo_data
    override val summary = R.string.debug_demo_data_summary

    override suspend fun run(): Int {
        DEMO.forEach { recipes.save(it.toRecipe()) }
        return R.string.debug_demo_data_done
    }

    private class Demo(
        val title: String,
        val servings: Double,
        val cookMin: Int,
        val ingredients: List<String>,
        val steps: List<String>,
        val favorite: Boolean = false,
        val videoUrl: String? = null,
    ) {
        fun toRecipe(): Recipe {
            val id = "demo-" + title.lowercase().replace(' ', '-')
            return Recipe(
                id = id,
                title = title,
                servings = servings,
                cookMin = cookMin,
                totalMin = cookMin,
                isFavorite = favorite,
                ingredients = ingredients.mapIndexed { i, line -> Ingredient("$id-i$i", line) },
                steps = steps.mapIndexed { i, text -> Step("$id-s$i", text) },
                videoUrl = videoUrl,
            )
        }
    }

    private companion object {
        /**
         * A public-domain video file (the U.S. Department of Agriculture's "Zucchini Chips", on Wikimedia Commons), so the README's
         * cooking-video picture shows a cook at work in Forkbook's own player, with no one's channel. Commons serves this
         * 360p MPEG-4 copy over HTTPS; the emulators' VP9 decoder fails on its WebM copies. Commons answers 429 after
         * many loads in a row.
         */
        const val ZUCCHINI_CHIPS_VIDEO = "https://upload.wikimedia.org/wikipedia/commons/transcoded/c/ce/" +
            "Zucchini_Chips_Ages_6-18_English_Rd3_%2852198008611%29.webm/Zucchini_Chips_Ages_6-18_English_Rd3_%2852198008611%29.webm.360p.mpeg4.mov"

        // The first one saved is the oldest, so it sits below the others in the Library's "Recently added" picture.
        val DEMO = listOf(
            Demo(
                "Zucchini chips",
                4.0,
                35,
                listOf(
                    "2 zucchini, cut into rounds",
                    "½ tsp salt",
                    "2 eggs, beaten",
                    "½ cup breadcrumbs",
                    "¼ cup grated parmesan",
                    "2 tsp Italian seasoning",
                    "1 tbsp olive oil",
                ),
                listOf(
                    "Toss the zucchini with the salt and leave for 10 minutes, then pat dry.",
                    "Dip each round in the eggs, then in the breadcrumbs mixed with the parmesan and seasoning.",
                    "Bake on an oiled tray for 20 minutes, turning once.",
                ),
                videoUrl = ZUCCHINI_CHIPS_VIDEO,
            ),
            Demo(
                "Lentil soup",
                4.0,
                35,
                listOf("1 onion, chopped", "2 carrots, diced", "2 tbsp olive oil", "1 cup brown lentils", "6 cups vegetable broth", "1 tsp salt"),
                listOf("Soften the onion and carrots in the oil for 8 minutes.", "Add the lentils, broth and salt, and simmer for 25 minutes."),
                favorite = true,
            ),
            Demo(
                "Lemon roast chicken",
                4.0,
                75,
                listOf("1.5 kg whole chicken", "2 lemons, halved", "4 cloves garlic", "2 tbsp butter", "1 tsp salt"),
                listOf(
                    "Heat the oven to 200°C.",
                    "Rub the chicken with the butter and salt, and fill it with the lemons and garlic.",
                    "Roast for 75 minutes, then rest for 10 minutes.",
                ),
            ),
            Demo(
                "Tomato pasta",
                2.0,
                20,
                listOf("200 g spaghetti", "400 g canned tomatoes", "2 cloves garlic, sliced", "2 tbsp olive oil", "30 g parmesan, grated"),
                listOf(
                    "Boil the spaghetti for 10 minutes.",
                    "Fry the garlic in the oil for 1 minute, add the tomatoes and simmer for 10 minutes.",
                    "Toss with the pasta and the parmesan.",
                ),
                favorite = true,
            ),
            Demo(
                "Banana pancakes",
                2.0,
                15,
                listOf("2 ripe bananas", "2 eggs", "1 cup flour", "1 cup milk", "1 tbsp butter"),
                listOf("Mash the bananas and whisk in the eggs, flour and milk.", "Fry in the butter for 2 minutes on each side."),
            ),
            Demo(
                "Black bean tacos",
                4.0,
                15,
                listOf("400 g canned black beans", "1 tsp ground cumin", "8 corn tortillas", "1 avocado, sliced", "1 lime"),
                listOf("Warm the beans with the cumin for 5 minutes.", "Fill the tortillas with the beans and avocado, and squeeze the lime over."),
            ),
            Demo(
                "Overnight oats",
                1.0,
                5,
                listOf("50 g rolled oats", "150 ml milk", "1 tbsp honey", "100 g blueberries"),
                listOf("Stir the oats, milk and honey together.", "Leave in the fridge overnight and top with the blueberries."),
            ),
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DemoDataModule {
    @Binds
    @IntoSet
    abstract fun demoData(action: DemoDataAction): DebugAction
}
