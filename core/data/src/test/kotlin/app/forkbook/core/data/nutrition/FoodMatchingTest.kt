package app.forkbook.core.data.nutrition

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.TestDb
import app.forkbook.core.domain.ingredient.IngredientLineParser
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Offline matching against the real bundled database (NUT-3): ingredient lines as recipes write them, and
 * the USDA food each must match. Mostly through synonyms; the rest tests the name search and ranking.
 */
@RunWith(AndroidJUnit4::class)
class FoodMatchingTest {
    private val t = TestDb()

    @After fun close() = t.close()

    /** Line → the start of the USDA name it must match. */
    private val expected = mapOf(
        // Through synonyms
        "2 cups all-purpose flour" to "Wheat flour, white, all-purpose, enriched, bleached",
        "1 cup sugar" to "Sugars, granulated",
        "3/4 cup packed brown sugar" to "Sugars, brown",
        "1 tsp salt" to "Salt, table",
        "1/2 tsp freshly ground black pepper" to "Spices, pepper, black",
        "2 tbsp extra-virgin olive oil" to "Oil, olive",
        "3 cloves garlic, minced" to "Garlic, raw",
        "1 large onion, diced" to "Onions, raw",
        "2 large eggs" to "Egg, whole, raw, fresh",
        "1 cup whole milk" to "Milk, whole, 3.25%",
        "1/2 cup unsalted butter, melted" to "Butter, without salt",
        "1 lb boneless skinless chicken breasts" to "Chicken, broiler or fryers, breast, skinless, boneless, meat only, raw",
        "1 lb ground beef" to "Beef, ground, 80% lean",
        "1 (14.5 oz) can diced tomatoes" to "Tomatoes, red, ripe, canned",
        "2 tbsp soy sauce" to "Soy sauce made from soy and wheat",
        "1 tbsp fresh lemon juice" to "Lemon juice, raw",
        "1 cup grated Parmesan cheese" to "Cheese, parmesan, grated",
        "4 green onions, sliced" to "Onions, spring or scallions",
        "1 cup heavy cream" to "Cream, fluid, heavy whipping",
        "1 tsp vanilla extract" to "Vanilla extract",
        "1 tsp baking soda" to "Leavening agents, baking soda",
        "2 tsp baking powder" to "Leavening agents, baking powder",
        "1 cup long-grain white rice" to "Rice, white, long-grain, regular, raw",
        "8 oz spaghetti" to "Pasta, dry, enriched",
        "2 carrots, peeled and diced" to "Carrots, raw",
        "2 stalks celery" to "Celery, raw",
        "1 red bell pepper" to "Peppers, sweet, red, raw",
        "1 jalapeño, minced" to "Peppers, jalapeno, raw",
        "1/4 cup chopped fresh cilantro" to "Coriander (cilantro) leaves, raw",
        "1 tbsp grated fresh ginger" to "Ginger root, raw",
        "1 (15 oz) can black beans, drained" to "Beans, black turtle, mature seeds, canned",
        "1 can (400 ml) coconut milk" to "Nuts, coconut milk, canned",
        "2 cups chicken broth" to "Soup, stock, chicken",
        "1 tbsp honey" to "Honey",
        "1 tsp ground cumin" to "Spices, cumin seed",
        "1 tsp smoked paprika" to "Spices, paprika",
        "1 avocado" to "Avocados, raw",
        "2 ripe bananas" to "Bananas, raw",
        "6 slices bacon" to "Pork, cured, bacon, unprepared",
        "1 cup plain Greek yogurt" to "Yogurt, Greek, whole milk, plain",
        "1 cup shredded cheddar cheese" to "Cheese, cheddar (Includes",
        "8 oz cream cheese, softened" to "Cheese, cream",
        "2 cups shredded mozzarella" to "Cheese, mozzarella, whole milk",
        "1 cup rolled oats" to "Cereals, oats, regular and quick",
        "1 cup old-fashioned oats" to "Cereals, oats, regular and quick",
        "1/2 cup chopped walnuts" to "Nuts, walnuts, english",
        "2 tbsp tomato paste" to "Tomato products, canned, paste",
        "1 lb salmon fillets" to "Fish, salmon, Atlantic, farmed, raw",
        "1 lb shrimp, peeled and deveined" to "Crustaceans, shrimp, raw",
        "1 tbsp Dijon mustard" to "Mustard, prepared, yellow",
        "1/2 cup mayonnaise" to "Salad dressing, mayonnaise, regular",
        "2 cups baby spinach" to "Spinach, raw",
        "1 medium zucchini" to "Squash, summer, zucchini",
        "8 oz mushrooms, sliced" to "Mushrooms, white, raw",
        "1 cup frozen peas" to "Peas, green, frozen",
        "1 tbsp cornstarch" to "Cornstarch",
        "2 tbsp maple syrup" to "Syrups, maple",
        "1 cup buttermilk" to "Milk, buttermilk, fluid, cultured, lowfat",
        "1/2 cup sour cream" to "Cream, sour, cultured",
        "1 cup panko breadcrumbs" to "Bread, crumbs, dry, grated, plain",
        // Through the name search
        "1 cup chopped pineapple" to "Pineapple, raw",
        "2 cups broccoli florets" to "Broccoli, raw",
        "1 cup blueberries" to "Blueberries, raw",
        "1 lb asparagus" to "Asparagus, raw",
        "1 cup cooked quinoa" to "Quinoa, cooked",
        "2 cups cooked rice" to "Rice, white",
        "1 medium sweet potato" to "Sweet potato, raw",
        "1 cup mango, diced" to "Mangos, raw",
        "1 cup chopped kale" to "Kale, raw",
        "1 cucumber" to "Cucumber, with peel, raw",
        "1 cup cherry tomatoes" to "Tomatoes, red, ripe, raw",
        "1/2 cup dried cranberries" to "Cranberries, dried, sweetened",
        "1 cup almond milk" to "Almond milk",
        "1/4 cup tahini" to "Seeds, sesame butter, tahini",
        "1 lb pork tenderloin" to "Pork, fresh, loin, tenderloin",
        "2 cups chopped cauliflower" to "Cauliflower, raw",
        "1 cup raspberries" to "Raspberries, raw",
        "1 eggplant" to "Eggplant, raw",
        "1/2 cup pecans" to "Nuts, pecans",
        "1 cup cottage cheese" to "Cheese, cottage",
        "1 lb ground turkey" to "Turkey, Ground, raw",
        "1 tbsp sesame seeds" to "Seeds, sesame seeds",
        "2 tbsp peanut butter" to "Peanut butter, smooth",
        "1 cup canned pumpkin" to "Pumpkin, canned",
        "1 lb lean ground beef" to "Beef, ground",
        "1 pear" to "Pears, raw",
        "1 cup green grapes" to "Grapes",
        "1 peach" to "Peaches, yellow, raw",
        "2 tbsp capers" to "Capers, canned",
        "1 leek" to "Leeks",
        "1 cup sauerkraut" to "Sauerkraut",
    )

    @Test fun commonIngredientsMatchTheRightFood() = runBlocking {
        val misses = expected.mapNotNull { (line, name) ->
            val got = t.nutrition.match(IngredientLineParser.parse(line))
            if (got?.food?.name?.startsWith(name) == true) null else "$line → ${got?.food?.name} (${got?.via}, ${got?.confidence?.let { "%.2f".format(it) }}); wanted $name"
        }
        assertThat(misses.joinToString("\n")).isEmpty()
    }

    @Test fun nonsenseDoesntMatch() = runBlocking {
        listOf("xyzzy powder", "my secret sauce mix", "love").forEach { assertThat(t.foods.match(it)).isNull() }
    }

    @Test fun memoryWinsOverSynonyms() = runBlocking {
        val sweet = t.foods.searchLocal("sweet onion").first { it.name.startsWith("Onions, sweet") }
        t.foods.remember("onions", t.foods.snapshot(sweet))
        val m = t.foods.match("onion")!!
        assertThat(m.via).isEqualTo(FoodRepository.Via.MEMORY)
        assertThat(m.food.name).startsWith("Onions, sweet")
    }

    @Test fun pickerSearchRanksTheRawFoodFirst() = runBlocking {
        assertThat(t.foods.searchLocal("onion").first().name).isEqualTo("Onions, raw")
        assertThat(t.foods.searchLocal("chicken thigh").first().name).contains("thigh")
    }
}
