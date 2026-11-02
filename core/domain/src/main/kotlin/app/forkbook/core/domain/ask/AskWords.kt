package app.forkbook.core.domain.ask

import java.text.Normalizer
import java.util.Locale

/**
 * The words the Ask bar understands, in English and Portuguese (DSC-1, planning/ARCHITECTURE.md §7). Everything is
 * folded (lowercase, no accents), as the full-text index folds recipes, so "japonês" and "japones" are one word.
 */
internal object AskWords {
    private val ACCENTS = Regex("\\p{Mn}+")

    fun fold(text: String): String = ACCENTS.replace(Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD), "")

    /**
     * A word cut back so its prefix search finds singular and plural: "tomatoes" → "tomato", "eggs" → "egg",
     * "berries" → "berr", "legumes" → "legum". Short words stay as they are.
     */
    @Suppress("MagicNumber") // Letter counts, read with the rules beside them.
    fun stem(word: String): String = when {
        word.length > 4 && word.endsWith("ies") -> word.dropLast(3)
        word.length > 4 && word.endsWith("es") -> word.dropLast(2)
        word.length > 3 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
        else -> word
    }

    /** A cuisine's own words and, for a broad one like "Asian", the cuisines it covers. */
    class Cuisine(val words: List<String>, val members: List<String> = emptyList())

    val CUISINES: Map<String, Cuisine> = mapOf(
        "japanese" to Cuisine(listOf("japanese", "japones", "japonesa")),
        "chinese" to Cuisine(listOf("chinese", "chines", "chinesa")),
        "thai" to Cuisine(listOf("thai", "tailandes", "tailandesa")),
        "korean" to Cuisine(listOf("korean", "coreano", "coreana")),
        "vietnamese" to Cuisine(listOf("vietnamese", "vietnamita")),
        "indian" to Cuisine(listOf("indian", "indiano", "indiana")),
        "indonesian" to Cuisine(listOf("indonesian", "indonesio", "indonesia")),
        "filipino" to Cuisine(listOf("filipino", "filipina")),
        "italian" to Cuisine(listOf("italian", "italiano", "italiana")),
        "mexican" to Cuisine(listOf("mexican", "mexicano", "mexicana", "tex mex")),
        "french" to Cuisine(listOf("french", "frances", "francesa")),
        "spanish" to Cuisine(listOf("spanish", "espanhol", "espanhola")),
        "portuguese" to Cuisine(listOf("portuguese", "portugues", "portuguesa")),
        "greek" to Cuisine(listOf("greek", "grego", "grega")),
        "turkish" to Cuisine(listOf("turkish", "turco", "turca")),
        "lebanese" to Cuisine(listOf("lebanese", "libanes", "libanesa")),
        "moroccan" to Cuisine(listOf("moroccan", "marroquino", "marroquina")),
        "middle_eastern" to Cuisine(listOf("middle eastern", "arabe", "oriente medio")),
        "brazilian" to Cuisine(listOf("brazilian", "brasileiro", "brasileira", "mineiro", "mineira", "baiano", "baiana", "nordestino", "nordestina")),
        "american" to Cuisine(listOf("american", "americano", "americana")),
        "peruvian" to Cuisine(listOf("peruvian", "peruano", "peruana")),
        "argentinian" to Cuisine(listOf("argentinian", "argentine", "argentino", "argentina")),
        "caribbean" to Cuisine(listOf("caribbean", "caribenho", "caribenha")),
        "german" to Cuisine(listOf("german", "alemao", "alema")),
        "british" to Cuisine(listOf("british", "britanico", "britanica")),
        "ethiopian" to Cuisine(listOf("ethiopian", "etiope")),
        "asian" to Cuisine(
            listOf("asian", "asiatico", "asiatica", "oriental"),
            listOf("japanese", "chinese", "thai", "korean", "vietnamese", "indian", "indonesian", "filipino"),
        ),
        "mediterranean" to Cuisine(
            listOf("mediterranean", "mediterraneo", "mediterranea"),
            listOf("greek", "italian", "spanish", "turkish", "lebanese", "moroccan", "middle_eastern"),
        ),
        "latin_american" to Cuisine(
            listOf("latin american", "latino americano", "latino americana", "latinoamericano", "latinoamericana"),
            listOf("mexican", "peruvian", "argentinian", "brazilian", "caribbean"),
        ),
        "european" to Cuisine(
            listOf("european", "europeu", "europeia"),
            listOf("italian", "french", "spanish", "portuguese", "greek", "german", "british"),
        ),
        "african" to Cuisine(listOf("african", "africano", "africana"), listOf("ethiopian", "moroccan")),
    )

    /** Meals: they rank recipes that mention them first, and never hide the others. */
    val MEALS: Map<String, List<String>> = mapOf(
        "breakfast" to listOf("breakfast", "brunch", "cafe da manha", "desjejum"),
        "lunch" to listOf("lunch", "almoco"),
        "dinner" to listOf("dinner", "supper", "jantar", "janta"),
        "dessert" to listOf("dessert", "sobremesa"),
        "snack" to listOf("snack", "lanche", "petisco", "aperitivo"),
        "side" to listOf("side dish", "acompanhamento"),
    )

    /** Every cuisine and meal phrase, folded, to what it names. */
    val PHRASES: Map<String, Pair<Kind, String>> = buildMap {
        CUISINES.forEach { (id, c) -> c.words.forEach { put(it, Kind.CUISINE to id) } }
        MEALS.forEach { (id, words) -> words.forEach { put(it, Kind.MEAL to id) } }
    }

    /** The longest phrase, in words. */
    val LONGEST: Int = PHRASES.keys.maxOf { it.split(' ').size }

    enum class Kind { CUISINE, MEAL }

    /** The words to look for in recipes for a cuisine: its own and its members'. */
    fun cuisineWords(id: String): List<String> {
        val c = CUISINES.getValue(id)
        return (c.words + c.members.flatMap { CUISINES.getValue(it).words }).distinct()
    }

    /** Words that carry no meaning for a search, in a request like "I have chicken and something for dinner". */
    val STOP: Set<String> = setOf(
        // English
        "i", "im", "me", "my", "we", "our", "you", "your", "a", "an", "the", "and", "or", "with", "for", "to", "of", "in",
        "on", "at", "by", "from", "into", "some", "something", "anything", "any", "have", "has", "had", "got", "get",
        "want", "wanna", "would", "like", "need", "make", "cook", "cooking", "eat", "give", "show", "find", "recipe",
        "recipes", "dish", "dishes", "meal", "meals", "food", "idea", "ideas", "please", "can", "could", "what", "that",
        "this", "is", "it", "be", "using", "use", "per", "serving", "servings", "portion", "portions", "person", "people",
        "today", "tonight", "now", "good", "nice", "easy", "so", "very", "really", "just", "only", "also", "maybe", "kind",
        "sort", "leftover", "leftovers", "about", "around", "kcal", "calories", "calorie", "cal", "cals", "kj", "grams",
        "gram", "g", "min", "mins", "minutes", "minute", "hour", "hours", "less", "more", "than", "max", "up",
        // Portuguese
        "eu", "meu", "minha", "nos", "o", "os", "as", "um", "uma", "uns", "umas", "e", "ou", "com", "para", "pra", "de",
        "da", "do", "das", "dos", "em", "no", "na", "nas", "por", "que", "algo", "alguma", "algum", "coisa", "tenho",
        "tem", "temos", "quero", "queria", "gostaria", "preciso", "fazer", "cozinhar", "comer", "receita", "receitas",
        "prato", "pratos", "refeicao", "refeicoes", "comida", "ideia", "ideias", "favor", "pode", "voce", "hoje", "agora",
        "noite", "porcao", "porcoes", "pessoa", "pessoas", "facil", "sobra", "sobras", "so", "bem", "muito", "bom", "boa",
        "calorias", "caloria", "gramas", "minutos", "hora", "horas", "menos", "mais", "ate",
    )
}
