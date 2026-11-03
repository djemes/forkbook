package app.forkbook.core.domain.groups

import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.CuisineGroup.AMERICAN
import app.forkbook.core.model.CuisineGroup.ASIAN
import app.forkbook.core.model.CuisineGroup.BRAZILIAN
import app.forkbook.core.model.CuisineGroup.FRENCH
import app.forkbook.core.model.CuisineGroup.INDIAN
import app.forkbook.core.model.CuisineGroup.ITALIAN
import app.forkbook.core.model.CuisineGroup.MEDITERRANEAN
import app.forkbook.core.model.CuisineGroup.MEXICAN
import app.forkbook.core.model.CuisineGroup.MIDDLE_EASTERN
import app.forkbook.core.model.CuisineGroup.PORTUGUESE
import app.forkbook.core.model.CuisineGroup.SPANISH
import app.forkbook.core.model.GroupCorrection
import app.forkbook.core.model.RecipeGroups
import app.forkbook.core.model.TypeGroup
import app.forkbook.core.model.TypeGroup.BREAD
import app.forkbook.core.model.TypeGroup.BREAKFAST
import app.forkbook.core.model.TypeGroup.DESSERTS
import app.forkbook.core.model.TypeGroup.DRINKS
import app.forkbook.core.model.TypeGroup.MAINS
import app.forkbook.core.model.TypeGroup.SALADS
import app.forkbook.core.model.TypeGroup.SAUCES
import app.forkbook.core.model.TypeGroup.SIDES
import app.forkbook.core.model.TypeGroup.SNACKS
import app.forkbook.core.model.TypeGroup.SOUPS
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class RecipeGrouperTest {

    private fun detect(title: String, vararg ingredients: String, steps: List<String> = emptyList(), cuisine: String? = null, tags: List<String> = emptyList()) =
        RecipeGrouper.detect(GroupSignals(title, cuisine = cuisine, tags = tags, ingredients = ingredients.toList(), steps = steps))

    private fun assertGroups(cuisine: CuisineGroup?, type: TypeGroup?, title: String, vararg ingredients: String, steps: List<String> = emptyList()) {
        val found = detect(title, *ingredients, steps = steps)
        val why = "$title → $found, ${RecipeGrouper.scores(GroupSignals(title, ingredients = ingredients.toList(), steps = steps)).let { it.cuisine to it.type }}"
        if (cuisine != null) assertWithMessage(why).that(found.cuisine).isEqualTo(cuisine)
        if (type != null) assertWithMessage(why).that(found.type).isEqualTo(type)
    }

    @Test fun dishNamesInEnglish() {
        assertGroups(ITALIAN, MAINS, "Classic lasagna", "lasagna noodles", "ground beef", "ricotta", "mozzarella", "parmesan")
        assertGroups(ITALIAN, MAINS, "Mushroom risotto", "arborio rice", "mushrooms", "parmesan", "white wine", "chicken stock")
        assertGroups(ITALIAN, MAINS, "Spaghetti carbonara", "spaghetti", "guanciale", "eggs", "pecorino")
        assertGroups(ITALIAN, DESSERTS, "Tiramisu", "ladyfingers", "mascarpone", "espresso", "cocoa powder")
        assertGroups(MEXICAN, SNACKS, "Guacamole", "avocados", "lime", "cilantro", "onion")
        assertGroups(MEXICAN, MAINS, "Chicken enchiladas", "chicken", "corn tortillas", "enchilada sauce", "cheese")
        assertGroups(ASIAN, MAINS, "Pad thai", "rice noodles", "fish sauce", "tamarind", "peanuts", "shrimp")
        assertGroups(ASIAN, MAINS, "Chicken teriyaki", "chicken thighs", "soy sauce", "mirin", "sugar")
        assertGroups(ASIAN, SOUPS, "Miso soup", "dashi", "miso", "tofu", "scallions")
        assertGroups(ASIAN, MAINS, "Beef and broccoli stir fry", "beef", "broccoli", "soy sauce", "oyster sauce")
        assertGroups(INDIAN, MAINS, "Chicken tikka masala", "chicken", "yogurt", "garam masala", "tomato", "cream")
        assertGroups(INDIAN, MAINS, "Red lentil dal", "red lentils", "turmeric", "cumin seeds", "ghee")
        assertGroups(MIDDLE_EASTERN, SNACKS, "Hummus", "chickpeas", "tahini", "lemon", "garlic")
        assertGroups(MEDITERRANEAN, SALADS, "Greek salad", "tomatoes", "cucumber", "feta", "kalamata olives")
        assertGroups(MEDITERRANEAN, MAINS, "Moussaka", "eggplant", "lamb", "bechamel")
        assertGroups(SPANISH, MAINS, "Seafood paella", "bomba rice", "saffron", "shrimp", "mussels")
        assertGroups(SPANISH, SOUPS, "Gazpacho", "tomatoes", "cucumber", "bell pepper", "sherry vinegar")
        assertGroups(FRENCH, MAINS, "Coq au vin", "chicken", "red wine", "bacon", "mushrooms")
        assertGroups(FRENCH, DESSERTS, "Crème brûlée", "cream", "egg yolks", "sugar", "vanilla")
        assertGroups(FRENCH, BREAD, "Croissants", "flour", "butter", "yeast")
        assertGroups(AMERICAN, MAINS, "Mac and cheese", "macaroni", "cheddar", "milk")
        assertGroups(AMERICAN, SOUPS, "New England clam chowder", "clams", "potatoes", "bacon", "cream")
        assertGroups(AMERICAN, DESSERTS, "Pecan pie", "pecans", "corn syrup", "pie crust")
        assertGroups(AMERICAN, BREAD, "Buttermilk biscuits", "flour", "buttermilk", "butter", "baking powder")
    }

    @Test fun dishNamesInPortuguese() {
        assertGroups(BRAZILIAN, MAINS, "Feijoada", "feijão preto", "carne seca", "paio", "linguiça calabresa")
        assertGroups(BRAZILIAN, SNACKS, "Pão de queijo", "polvilho azedo", "queijo minas", "ovos", "leite")
        assertGroups(BRAZILIAN, DESSERTS, "Brigadeiro", "leite condensado", "chocolate em pó", "manteiga")
        assertGroups(BRAZILIAN, DESSERTS, "Pudim de leite condensado", "leite condensado", "leite", "ovos", "açúcar")
        assertGroups(BRAZILIAN, DESSERTS, "Bolo de cenoura", "cenoura", "ovos", "açúcar", "farinha de trigo")
        assertGroups(BRAZILIAN, SNACKS, "Coxinha de frango", "peito de frango", "farinha de trigo", "caldo de galinha")
        assertGroups(BRAZILIAN, MAINS, "Moqueca de peixe", "peixe", "leite de coco", "azeite de dendê", "pimentão")
        assertGroups(BRAZILIAN, MAINS, "Strogonoff de frango", "peito de frango", "creme de leite", "champignon", "ketchup")
        assertGroups(BRAZILIAN, MAINS, "Escondidinho de carne seca", "carne seca", "mandioca", "requeijão")
        assertGroups(BRAZILIAN, SIDES, "Farofa de bacon", "farinha de mandioca", "bacon", "cebola")
        assertGroups(BRAZILIAN, DRINKS, "Caipirinha de limão", "limão", "açúcar", "cachaça", "gelo")
        assertGroups(ITALIAN, MAINS, "Lasanha à bolonhesa", "massa de lasanha", "carne moída", "molho de tomate", "mussarela")
        assertGroups(ASIAN, MAINS, "Frango xadrez", "peito de frango", "pimentão", "shoyu", "amendoim")
        assertGroups(PORTUGUESE, MAINS, "Bacalhau à Brás", "bacalhau", "batata palha", "ovos", "azeitonas")
        assertGroups(PORTUGUESE, DESSERTS, "Pastéis de nata", "massa folhada", "gemas", "açúcar", "leite")
        assertGroups(MIDDLE_EASTERN, SNACKS, "Esfiha de carne", "carne moída", "farinha de trigo", "fermento biológico")
        assertGroups(BRAZILIAN, MAINS, "Panqueca de carne", "carne moída", "farinha de trigo", "leite", "ovos")
    }

    @Test fun typeWords() {
        assertGroups(null, SOUPS, "Chicken noodle soup", "chicken", "egg noodles", "chicken stock", "carrots")
        assertGroups(null, SOUPS, "Sopa de legumes", "batata", "cenoura", "abobrinha", "caldo de legumes")
        assertGroups(null, SALADS, "Salada de batata", "batatas", "maionese", "cebolinha")
        assertGroups(null, MAINS, "Arroz com frango", "arroz", "sobrecoxa", "açafrão da terra")
        assertGroups(null, MAINS, "Frango com salsa", "frango", "salsa", "alho")
        assertGroups(null, MAINS, "Grilled salmon with salad", "salmon fillets", "lettuce", "lemon")
        assertGroups(null, MAINS, "Steak with chimichurri", "steak", "parsley", "red wine vinegar")
        assertGroups(null, MAINS, "Torta de frango", "frango desfiado", "farinha de trigo", "requeijão")
        assertGroups(null, SAUCES, "Molho de tomate caseiro", "tomates", "alho", "azeite", "manjericão")
        assertGroups(ITALIAN, SAUCES, "Basil pesto", "basil", "pine nuts", "parmesan", "olive oil")
        assertGroups(null, SAUCES, "Caesar dressing", "mayonnaise", "anchovies", "parmesan", "lemon")
        assertGroups(null, SIDES, "Garlic mashed potatoes", "potatoes", "butter", "garlic", "milk")
        assertGroups(null, SIDES, "Roasted vegetables", "carrots", "zucchini", "olive oil")
        assertGroups(null, BREAKFAST, "Overnight oats", "rolled oats", "milk", "honey", "blueberries")
        assertGroups(null, BREAKFAST, "Banana pancakes", "bananas", "eggs", "flour", "milk")
        assertGroups(null, BREAKFAST, "French toast", "bread", "eggs", "milk", "cinnamon")
        assertGroups(null, DRINKS, "Strawberry smoothie", "strawberries", "banana", "yogurt", "milk")
        assertGroups(null, DRINKS, "Suco verde", "couve", "maçã", "gengibre", "água")
        assertGroups(null, DRINKS, "Lemonade", "lemons", "sugar", "water", "ice")
        assertGroups(null, DESSERTS, "Chocolate chip cookies", "flour", "butter", "brown sugar", "chocolate chips")
        assertGroups(null, DESSERTS, "Fudgy brownies", "dark chocolate", "butter", "sugar", "eggs", "flour")
        assertGroups(null, BREAD, "Sourdough bread", "bread flour", "sourdough starter", "water", "salt")
        assertGroups(null, BREAD, "Banana bread", "bananas", "flour", "sugar", "eggs")
        val sove = listOf("Sove a massa por 10 minutos.", "Deixe crescer até dobrar de volume.")
        assertGroups(null, BREAD, "Pão caseiro", "farinha de trigo", "fermento biológico seco", "leite", steps = sove)
        val knead = listOf("Knead the dough for 10 minutes.", "Let rise for an hour.")
        assertGroups(ITALIAN, MAINS, "Margherita pizza", "flour", "yeast", "mozzarella", "basil", "tomatoes", steps = knead)
    }

    @Test fun theDemoRecipes() {
        assertGroups(CuisineGroup.OTHER, SOUPS, "Lentil soup", "1 onion, chopped", "2 carrots, diced", "2 tbsp olive oil", "1 cup brown lentils", "6 cups vegetable broth")
        assertGroups(CuisineGroup.OTHER, MAINS, "Lemon roast chicken", "1.5 kg whole chicken", "2 lemons, halved", "4 cloves garlic", "2 tbsp butter")
        assertGroups(ITALIAN, MAINS, "Tomato pasta", "200 g spaghetti", "400 g canned tomatoes", "2 cloves garlic, sliced", "30 g parmesan, grated")
        assertGroups(MEXICAN, MAINS, "Black bean tacos", "400 g canned black beans", "1 tsp ground cumin", "8 corn tortillas", "1 avocado, sliced", "1 lime")
    }

    @Test fun ingredientsAloneCanPlaceACuisine() {
        assertThat(detect("Weeknight noodles", "soy sauce", "ginger", "sesame oil", "garlic", "noodles")).isEqualTo(RecipeGroups(ASIAN, MAINS))
        assertThat(detect("Sunday dinner", "corn tortillas", "jalapeño", "cumin", "cilantro").cuisine).isEqualTo(MEXICAN)
    }

    @Test fun tooLittleIsOther() {
        assertThat(detect("Grandma's special", "potatoes", "onion", "salt")).isEqualTo(RecipeGroups())
        assertThat(detect("Something with soy sauce", "soy sauce", "rice").cuisine).isEqualTo(CuisineGroup.OTHER)
        assertThat(detect("Untitled", "chicken", "garlic").type).isEqualTo(TypeGroup.OTHER)
    }

    @Test fun wordsThatAreAboutSomethingElse() {
        assertThat(detect("French toast").cuisine).isNotEqualTo(FRENCH)
        assertThat(detect("Batata doce assada", "batata doce", "azeite").type).isNotEqualTo(DESSERTS)
        assertThat(detect("Sweet potato fries", "sweet potatoes", "oil").type).isEqualTo(SIDES)
        assertThat(detect("Pão francês").cuisine).isNotEqualTo(FRENCH)
        assertThat(detect("Greek yogurt parfait", "greek yogurt", "granola", "berries").cuisine).isNotEqualTo(MEDITERRANEAN)
    }

    @Test fun theCuisineFieldAndTagsCount() {
        assertThat(detect("Weeknight bowl", cuisine = "Japanese").cuisine).isEqualTo(ASIAN)
        assertThat(detect("Molho branco", cuisine = "Italiana")).isEqualTo(RecipeGroups(ITALIAN, SAUCES))
        assertThat(detect("Mom's favorite", tags = listOf("Dessert")).type).isEqualTo(DESSERTS)
        assertThat(detect("Sunday special", tags = listOf("Main Course", "Brazilian"))).isEqualTo(RecipeGroups(BRAZILIAN, MAINS))
        assertThat(detect("Receita da vó", tags = listOf("Sobremesa"), cuisine = "Brasileira")).isEqualTo(RecipeGroups(BRAZILIAN, DESSERTS))
    }

    @Test fun aCorrectionWins() {
        val lasagna = GroupSignals("Lasagna", ingredients = listOf("lasagna noodles", "ricotta"))
        assertThat(RecipeGrouper.groups(lasagna)).isEqualTo(RecipeGroups(ITALIAN, MAINS))
        assertThat(RecipeGrouper.groups(lasagna, GroupCorrection(cuisine = BRAZILIAN))).isEqualTo(RecipeGroups(BRAZILIAN, MAINS))
        assertThat(RecipeGrouper.groups(lasagna, GroupCorrection(type = SIDES))).isEqualTo(RecipeGroups(ITALIAN, SIDES))
        assertThat(RecipeGrouper.groups(lasagna, GroupCorrection(CuisineGroup.OTHER, TypeGroup.OTHER))).isEqualTo(RecipeGroups())
    }

    @Test fun storedIdsReadBack() {
        CuisineGroup.entries.forEach { assertThat(CuisineGroup.fromId(it.id)).isEqualTo(it) }
        TypeGroup.entries.forEach { assertThat(TypeGroup.fromId(it.id)).isEqualTo(it) }
        // A newer app's group, in a backup or a recipe file, reads as Automatic.
        assertThat(CuisineGroup.fromId("nordic")).isNull()
        assertThat(TypeGroup.fromId(null)).isNull()
    }

    @Test fun pluralsAndAccents() {
        assertThat(GroupDictionary.plurals("taco")).containsAtLeast("tacos", "tacoes")
        assertThat(GroupDictionary.plurals("pao")).contains("paes")
        assertThat(GroupDictionary.plurals("pastel")).contains("pasteis")
        assertThat(GroupDictionary.plurals("pudim")).contains("pudins")
        assertThat(GroupDictionary.plurals("berry")).contains("berries")
        assertThat(GroupDictionary.words("Pão-de-Queijo!")).containsExactly("pao", "de", "queijo").inOrder()
        assertThat(detect("Pudins de leite").type).isEqualTo(DESSERTS)
    }

    @Test fun aThousandRecipesAreQuick() {
        val recipes = (0 until 1000).map { i ->
            GroupSignals(
                title = "Recipe $i with chicken and rice",
                description = "A family favourite for busy nights, ready in half an hour.",
                ingredients = List(12) { j -> "ingredient $j chicken thighs soy sauce" },
                steps = List(6) { "Heat the oil in a large pan, add the onion and cook for 5 minutes until soft and golden, stirring now and then." },
            )
        }
        RecipeGrouper.detect(recipes.first()) // Builds the word lists.
        val start = System.nanoTime()
        recipes.forEach { RecipeGrouper.detect(it) }
        val ms = (System.nanoTime() - start) / 1_000_000
        assertWithMessage("$ms ms").that(ms).isLessThan(1500)
    }
}
