package app.forkbook.core.domain.taste

import app.forkbook.core.domain.PhraseBook
import app.forkbook.core.model.FoodGroup
import app.forkbook.core.model.TasteRule

/**
 * A food of the user's taste, ready to look for: a kind of food with everything known to be one ("fish" finds salmon),
 * or words found as they are, with their plural and, for common foods, their name in the other language.
 */
class FoodTerm private constructor(private val groups: Set<FoodGroup>, private val phrases: List<Set<List<String>>>, private val own: Set<FoodGroup>) {

    /** In the ingredient's name. */
    fun isIn(line: FoodLine): Boolean = line.groups.any { it in groups } || phrased(line)

    /** Anywhere in the line: for "Never use", which would rather leave out too much. */
    fun isAnywhereIn(line: FoodLine): Boolean = line.allGroups.any { it in groups } || phrased(line)

    private fun phrased(line: FoodLine): Boolean = phrases.any { forms -> line.parts.any { part -> forms.any { isIn(part, it) } } }

    private fun isIn(part: ReadPart, form: List<String>): Boolean {
        if (own.isNotEmpty() && part.without.containsAll(own)) return false
        return (0..part.words.size - form.size).any { at ->
            part.words.subList(at, at + form.size) == form && !hiddenIn(part, at, form.size)
        }
    }

    /** "butter" in "peanut butter": the words are there, but what they make is another food. */
    private fun hiddenIn(part: ReadPart, at: Int, size: Int): Boolean {
        val longer = part.found.firstOrNull { it.start <= at && it.start + it.length >= at + size && it.length > size } ?: return false
        return own.isNotEmpty() && longer.groups.none { it in own }
    }

    companion object {
        fun of(rule: TasteRule): FoodTerm = rule.foodGroup?.let { of(it) } ?: typed(rule.value)

        fun of(group: FoodGroup) = FoodTerm(setOf(group), emptyList(), setOf(group))

        /** What the user typed. The name of a whole kind of food stands for the kind: "fish", "nozes". */
        fun typed(text: String): FoodTerm {
            val words = PhraseBook.words(text)
            val key = words.joinToString(" ")
            val kinds = TasteWords.KINDS.firstOrNull { (names, _) -> names.any { key in forms(it) } }?.second
            if (kinds != null) return FoodTerm(kinds, emptyList(), kinds)
            val same = TasteWords.SAME.firstOrNull { names -> names.any { key in forms(it) } } ?: listOf(key)
            val own = HashSet<FoodGroup>()
            FoodWords.BOOK.scan(words) { _, says, _ -> says.forEach { own += it.groups } }
            return FoodTerm(emptySet(), same.filter { it.isNotEmpty() }.map { name -> forms(name).mapTo(HashSet()) { it.split(' ') } }, own)
        }

        /** The one kind [text] names, so typing "peanuts" is the same as its quick pick. */
        fun groupNamed(text: String): FoodGroup? {
            val key = PhraseBook.words(text).joinToString(" ")
            return TasteWords.KINDS.firstOrNull { (names, kinds) -> kinds.size == 1 && names.any { key in forms(it) } }?.second?.single()
        }

        /** A name, its plurals, and, typed in the plural, its singular. */
        private fun forms(name: String): Set<String> {
            val words = name.split(' ')
            val last = words.last()
            val stems = listOfNotNull(last, last.dropLast(1).takeIf { last.length > SHORT && last.endsWith("s") && !last.endsWith("ss") })
            return stems.flatMapTo(HashSet()) { stem -> PhraseBook.plurals(stem).map { (words.dropLast(1) + it).joinToString(" ") } }
        }

        private const val SHORT = 3
    }
}

/** What the words of a typed food stand for, folded, in English and Portuguese. */
internal object TasteWords {
    /** Names of whole kinds of food. */
    val KINDS: List<Pair<List<String>, Set<FoodGroup>>> = listOf(
        listOf("milk", "dairy", "lactose", "leite", "laticinio", "lacteo") to setOf(FoodGroup.MILK),
        listOf("egg", "ovo") to setOf(FoodGroup.EGGS),
        listOf("fish", "peixe") to setOf(FoodGroup.FISH),
        listOf("shellfish", "crustacean", "marisco", "crustaceo") to setOf(FoodGroup.SHELLFISH),
        listOf("seafood", "frutos do mar") to setOf(FoodGroup.FISH, FoodGroup.SHELLFISH),
        listOf("tree nut", "castanha", "nozes", "oleaginosa") to setOf(FoodGroup.TREE_NUTS),
        listOf("nut") to setOf(FoodGroup.TREE_NUTS, FoodGroup.PEANUTS),
        listOf("peanut", "amendoim") to setOf(FoodGroup.PEANUTS),
        listOf("wheat", "trigo") to setOf(FoodGroup.WHEAT),
        listOf("soy", "soya", "soja") to setOf(FoodGroup.SOY),
        listOf("sesame", "gergelim") to setOf(FoodGroup.SESAME),
        listOf("poultry", "ave") to setOf(FoodGroup.POULTRY),
        listOf("beef", "carne bovina") to setOf(FoodGroup.BEEF),
        listOf("pork", "porco", "carne de porco") to setOf(FoodGroup.PORK),
        listOf("lamb", "cordeiro") to setOf(FoodGroup.LAMB),
        listOf("meat", "carne") to setOf(FoodGroup.POULTRY, FoodGroup.BEEF, FoodGroup.PORK, FoodGroup.LAMB, FoodGroup.OTHER_MEAT),
        listOf("red meat", "carne vermelha") to setOf(FoodGroup.BEEF, FoodGroup.PORK, FoodGroup.LAMB, FoodGroup.OTHER_MEAT),
        listOf("bean", "feijao", "legume seco", "leguminosa") to setOf(FoodGroup.BEANS),
        listOf("gelatin", "gelatina") to setOf(FoodGroup.GELATIN),
        listOf("honey", "mel") to setOf(FoodGroup.HONEY),
    )

    /** One food, as recipes in either language call it. */
    val SAME: List<List<String>> = listOf(
        listOf("cilantro", "coriander", "coriander leaf", "coentro"),
        listOf("mushroom", "cogumelo", "champignon", "shiitake", "shimeji", "portobello", "cremini"),
        listOf("olive", "azeitona"),
        listOf("onion", "cebola"),
        listOf("garlic", "alho"),
        listOf("eggplant", "aubergine", "berinjela"),
        listOf("okra", "quiabo"),
        listOf("zucchini", "courgette", "abobrinha"),
        listOf("beet", "beetroot", "beterraba"),
        listOf("liver", "figado"),
        listOf("raisin", "sultana", "uva passa", "passas"),
        listOf("coconut", "coco"),
        listOf("pineapple", "abacaxi"),
        listOf("celery", "salsao", "aipo"),
        listOf("cucumber", "pepino"),
        listOf("tomato", "tomate"),
        listOf("bell pepper", "pimentao"),
        listOf("chicken", "frango", "galinha"),
        listOf("turkey", "peru"),
        listOf("duck", "pato"),
        listOf("bacon", "toucinho"),
        listOf("ham", "presunto"),
        listOf("sausage", "linguica", "salsicha"),
        listOf("salmon", "salmao"),
        listOf("tuna", "atum"),
        listOf("cod", "bacalhau"),
        listOf("sardine", "sardinha"),
        listOf("anchovy", "anchova", "aliche"),
        listOf("shrimp", "prawn", "camarao"),
        listOf("squid", "calamari", "lula"),
        listOf("octopus", "polvo"),
        listOf("mussel", "mexilhao"),
        listOf("cheese", "queijo"),
        listOf("blue cheese", "gorgonzola", "roquefort"),
        listOf("yogurt", "yoghurt", "iogurte"),
        listOf("broccoli", "brocolis"),
        listOf("cauliflower", "couve flor"),
        listOf("cabbage", "repolho"),
        listOf("spinach", "espinafre"),
        listOf("kale", "collard green", "couve"),
        listOf("pumpkin", "squash", "abobora"),
        listOf("sweet potato", "batata doce"),
        listOf("potato", "batata"),
        listOf("corn", "milho"),
        listOf("pea", "ervilha"),
        listOf("lentil", "lentilha"),
        listOf("chickpea", "garbanzo", "grao de bico"),
        listOf("avocado", "abacate"),
        listOf("ginger", "gengibre"),
        listOf("cinnamon", "canela"),
        listOf("rice", "arroz"),
        listOf("mustard", "mostarda"),
        listOf("mayonnaise", "mayo", "maionese"),
        listOf("chocolate"),
        listOf("coffee", "cafe"),
        listOf("arugula", "rocket", "rucula"),
        listOf("asparagus", "aspargo"),
        listOf("walnut", "noz"),
        listOf("almond", "amendoa"),
        listOf("cashew", "castanha de caju"),
    )
}
