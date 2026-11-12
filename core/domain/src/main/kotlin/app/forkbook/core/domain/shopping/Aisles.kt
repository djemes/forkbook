package app.forkbook.core.domain.shopping

import app.forkbook.core.domain.ask.AskWords
import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.MeasureUnit

/**
 * Which aisle a shopping item is likely in, by word rules in English and Portuguese: no AI, no network (CLAUDE.md
 * rule 3, rule 11). The first rule that matches wins, so specific phrases come before the words inside them:
 * "coconut milk" is Pantry before "milk" is Dairy, "garlic powder" is Spices before "garlic" is Produce. The user can
 * move an item, and that choice is remembered by [key] and wins over these rules.
 */
object Aisles {

    /** The food's name in a line ("500 g chicken thighs, skinless" → "chicken thighs"), or the line itself. */
    fun foodName(text: String): String = IngredientLineParser.parse(text).name.trim().ifEmpty { text.trim() }

    /** What a remembered aisle is filed under: the food's name, lowercase, without accents, singular-ish. */
    fun key(text: String): String {
        val folded = AskWords.fold(foodName(text)).replace(SPACES, " ").trim()
        return folded.split(' ').joinToString(" ") { singular(it) }
    }

    fun guess(text: String): Aisle {
        val parsed = IngredientLineParser.parse(text)
        return guess(parsed.name.trim().ifEmpty { text.trim() }, parsed.unit, parsed.preparation)
    }

    /**
     * The aisle of a food by its [name], with what the line says besides: a can of anything but a drink is with the
     * canned goods, and how it's prepared can name the product ("coco ralado").
     */
    fun guess(name: String, unit: MeasureUnit?, preparation: String? = null): Aisle {
        val byName = byWords(name).takeIf { it != Aisle.OTHER } ?: preparation?.let { byWords("$name $it") } ?: Aisle.OTHER
        return if (unit == MeasureUnit.CAN && byName != Aisle.DRINKS && byName != Aisle.HOUSEHOLD) Aisle.PANTRY else byName
    }

    private fun byWords(text: String): Aisle {
        val name = " " + AskWords.fold(text).replace(NOT_LETTERS, " ") + " "
        return RULES.firstOrNull { (_, words) -> words.any { it.containsMatchIn(name) } }?.first ?: Aisle.OTHER
    }

    private val SPACES = Regex("\\s+")
    private val NOT_LETTERS = Regex("[^\\p{L}\\p{N}]+")

    @Suppress("MagicNumber") // Letter counts.
    private fun singular(word: String): String = when {
        word.length > 4 && word.endsWith("ies") -> word.dropLast(3) + "y"
        word.length > 4 && (word.endsWith("oes") || word.endsWith("ches") || word.endsWith("shes")) -> word.dropLast(2)
        word.length > 3 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
        else -> word
    }

    /** A phrase at the start of a word, singular or plural ("onion" finds "onions"; "pea" doesn't find "peanut"). */
    private fun phrases(vararg words: String): List<Regex> =
        words.map { word ->
            val clean = AskWords.fold(word).replace(NOT_LETTERS, " ").trim()
            Regex("(?<![\\p{L}])" + Regex.escape(clean) + "(?:s|es)?(?![\\p{L}])")
        }

    private val RULES: List<Pair<Aisle, List<Regex>>> = listOf(
        // Not food (Phase 8.17). First, so "água sanitária" isn't a drink and "baking paper" isn't baking powder's aisle.
        Aisle.HOUSEHOLD to phrases(
            "paper towel", "kitchen roll", "kitchen paper", "toilet paper", "napkin", "aluminum foil", "aluminium foil", "tin foil",
            "foil", "parchment paper", "baking paper", "wax paper", "plastic wrap", "cling film", "cling wrap", "trash bag",
            "garbage bag", "bin bag", "freezer bag", "zip-top bag", "sandwich bag", "dish soap", "dishwashing liquid",
            "dishwasher tablet", "detergent", "bleach", "hand soap", "soap", "toothpick", "wooden skewer", "bamboo skewer", "metal skewer", "cupcake liner",
            "muffin liner", "baking cup", "cheesecloth", "kitchen twine", "butcher twine", "candle", "matches", "light bulb",
            "battery", "batteries", "shampoo", "toothpaste",
            "papel toalha", "papel-toalha", "papel aluminio", "papel-aluminio", "papel manteiga", "papel-manteiga",
            "papel higienico", "filme plastico", "papel filme", "guardanapo", "saco de lixo", "sacos de lixo", "detergente", "sabao",
            "sabonete", "agua sanitaria", "palito de dente", "espeto de bambu", "forminha", "barbante", "vela", "fosforo", "pilha",
            "amaciante", "esponja de aco", "pasta de dente",
        ),
        Aisle.FROZEN to phrases("frozen", "ice cream", "congelado", "congelada", "sorvete"),
        Aisle.PANTRY to phrases(
            "coconut milk", "coconut cream", "peanut butter", "almond butter", "stock", "broth", "bouillon", "stock cube",
            "canned", "tinned", "tomato paste", "tomato puree", "passata", "crushed tomato", "diced tomato", "chopped tomato",
            "egg noodle", "breadcrumb", "bread crumb", "panko", "condensed milk", "evaporated milk", "curry paste",
            "caldo", "enlatado", "extrato de tomate", "molho de tomate", "tomate pelado", "farinha de rosca", "leite condensado",
            "leite de coco", "pasta de amendoim", "lata", "conserva", "raisin", "uva passa", "desiccated coconut",
            "coconut", "coco ralado", "vegetable oil", "vegetable shortening", "oleo vegetal",
        ),
        Aisle.SPICES to phrases(
            "salt", "black pepper", "white pepper", "peppercorn", "cayenne", "garlic powder", "onion powder", "chili powder",
            "chilli powder", "chili flakes", "chilli flakes", "red pepper flakes", "paprika", "cumin", "turmeric", "cinnamon",
            "nutmeg", "oregano", "bay leaf", "bay leaves", "curry powder", "garam masala", "cardamom", "ground cloves",
            "whole cloves", "allspice", "vanilla", "spice", "seasoning", "za'atar", "sumac", "dried thyme", "dried basil",
            "dried parsley", "dried rosemary", "dried herbs", "mixed herbs", "italian seasoning",
            "sal", "pimenta-do-reino", "pimenta do reino", "cominho", "curcuma", "acafrao", "canela", "noz-moscada",
            "noz moscada", "louro", "paprica", "colorau", "tempero", "baunilha", "cravo", "ervas secas",
        ),
        Aisle.MEAT_FISH to phrases(
            "chicken", "beef", "pork", "lamb", "turkey", "bacon", "ham", "sausage", "chorizo", "mince", "minced meat",
            "steak", "veal", "duck", "fish", "salmon", "tuna", "cod", "haddock", "tilapia", "shrimp", "prawn", "mussel",
            "clam", "squid", "scallop", "crab", "lobster", "meat",
            "frango", "galinha", "carne", "porco", "lombo", "boi", "patinho", "alcatra", "picanha", "costela", "musculo",
            "linguica", "presunto", "peru", "pato", "peixe", "salmao", "atum", "bacalhau", "tilapia", "camarao", "lula",
            "mexilhao", "sobrecoxa", "coxa", "peito de frango", "file",
        ),
        Aisle.DAIRY_EGGS to phrases(
            "milk", "cream", "sour cream", "creme fraiche", "butter", "buttermilk", "ghee", "cheese", "parmesan",
            "mozzarella", "feta", "ricotta", "cheddar", "halloumi", "mascarpone", "yogurt", "yoghurt", "egg", "tofu",
            "leite", "creme de leite", "nata", "manteiga", "queijo", "parmesao", "mucarela", "mussarela", "requeijao",
            "iogurte", "coalhada", "ovo",
        ),
        Aisle.BAKERY to phrases(
            "bread", "baguette", "sourdough", "bun", "roll", "tortilla", "pita", "naan", "flatbread", "croissant", "bagel",
            "pao", "paes", "baguete", "tortilha", "broa",
        ),
        Aisle.PRODUCE to phrases(
            "onion", "garlic", "shallot", "leek", "scallion", "spring onion", "carrot", "celery", "potato", "sweet potato",
            "tomato", "lettuce", "spinach", "kale", "cabbage", "broccoli", "cauliflower", "zucchini", "courgette",
            "cucumber", "bell pepper", "pepper", "chili", "chilli", "chile", "jalapeno", "ginger", "lemon", "lime",
            "orange", "apple", "pear", "banana", "grape", "berries", "strawberry", "strawberries", "blueberry",
            "blueberries", "raspberry", "raspberries", "avocado", "mushroom", "parsley", "coriander", "cilantro", "basil",
            "mint", "dill", "chives", "rosemary", "thyme", "sage", "squash", "pumpkin", "eggplant", "aubergine", "beet",
            "beetroot", "radish", "corn", "green bean", "asparagus", "arugula", "rocket", "salad", "fruit", "vegetable",
            "herb", "mango", "pineapple", "melon", "watermelon", "peach",
            "cebola", "alho", "cebolinha", "alho-poro", "alho poro", "cenoura", "aipo", "salsao", "batata", "batata-doce",
            "tomate", "alface", "espinafre", "couve", "repolho", "brocolis", "couve-flor", "abobrinha", "pepino", "pimentao",
            "pimenta", "gengibre", "limao", "laranja", "maca", "pera", "banana", "uva", "morango", "mirtilo", "abacate",
            "cogumelo", "champignon", "salsinha", "salsa", "coentro", "manjericao", "hortela", "alecrim", "tomilho",
            "abobora", "berinjela", "beterraba", "rabanete", "milho", "vagem", "aspargo", "rucula", "fruta", "verdura",
            "legume", "manga", "abacaxi", "melao", "melancia", "pessego", "mandioca", "aipim", "inhame", "chuchu", "quiabo",
        ),
        Aisle.DRINKS to phrases(
            "water", "sparkling water", "juice", "wine", "beer", "soda", "coffee", "tea", "kombucha",
            "agua", "suco", "vinho", "cerveja", "refrigerante", "cafe", "cha",
        ),
        Aisle.PANTRY to phrases(
            "flour", "sugar", "rice", "pasta", "spaghetti", "penne", "macaroni", "noodle", "lasagna", "oats", "oat",
            "oil", "olive oil", "vinegar", "soy sauce", "fish sauce", "sauce", "honey", "maple syrup", "syrup", "bean",
            "lentil", "chickpea", "nut", "almond", "walnut", "cashew", "peanut", "pecan", "hazelnut", "seed", "cereal",
            "baking powder", "baking soda", "bicarbonate", "yeast", "cocoa", "chocolate", "jam", "mustard", "ketchup",
            "mayonnaise", "mayo", "quinoa", "couscous", "cornstarch", "cornflour", "starch", "raisin", "olive", "cracker",
            "farinha", "acucar", "arroz", "macarrao", "massa", "espaguete", "talharim", "aveia", "oleo", "azeite",
            "vinagre", "shoyu", "molho", "mel", "feijao", "lentilha", "grao-de-bico", "grao de bico", "castanha", "amendoim",
            "nozes", "amendoa", "semente", "fermento", "bicarbonato", "cacau", "chocolate", "geleia", "mostarda", "maionese",
            "amido", "maisena", "azeitona", "polvilho", "fuba", "tapioca",
        ),
    )
}
