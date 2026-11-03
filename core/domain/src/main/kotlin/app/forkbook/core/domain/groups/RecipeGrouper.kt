package app.forkbook.core.domain.groups

import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.GroupCorrection
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeGroups
import app.forkbook.core.model.TypeGroup

/** What the rules read from a recipe. Ingredients are their names ("chicken thighs"), not whole lines. */
data class GroupSignals(
    val title: String,
    val cuisine: String? = null,
    val description: String? = null,
    val tags: List<String> = emptyList(),
    val ingredients: List<String> = emptyList(),
    val steps: List<String> = emptyList(),
) {
    companion object {
        fun of(recipe: Recipe) = GroupSignals(
            title = recipe.title,
            cuisine = recipe.cuisine,
            description = recipe.description,
            tags = recipe.tags.map { it.name },
            ingredients = recipe.ingredients.map { it.name },
            steps = recipe.steps.map { it.text },
        )
    }
}

/**
 * Places a recipe in one cuisine and one type (LIB-12, planning/ROADMAP.md Phase 8.5) by word rules in English and
 * Portuguese: no AI, no network (CLAUDE.md rule 3, rule 11). Nothing is stored but the user's correction, so recipes
 * fall into place as they're added, and better word lists in an update place every recipe again.
 *
 * Each phrase found adds its weight ([GroupWords]) times how much its place counts: the cuisine field and tags most,
 * then the title, the description, and the steps least. Ingredients count through their own list. A group wins when
 * it reaches [ENOUGH] and leads the next by [LEAD]; otherwise the recipe is Other, since a wrong guess is worse than none.
 */
object RecipeGrouper {
    private const val ENOUGH = 3.0
    private const val LEAD = 1.5

    private const val CUISINE_FIELD = 1.5
    private const val TAGS = 1.5
    private const val TITLE = 1.5
    private const val DESCRIPTION = 0.5
    private const val STEPS = 0.15

    /** In a title, a weaker word than the title's strongest counts this much: "Chicken noodle soup" is a soup. */
    private const val NOT_THE_HEAD = 0.5

    /** A side, salad, sauce or snack after "with", "com"… is what comes with the dish: "Steak with salad". */
    private const val ACCOMPANIMENT = 0.3
    private val ACCOMPANIMENTS = setOf(TypeGroup.SIDES, TypeGroup.SALADS, TypeGroup.SAUCES, TypeGroup.SNACKS)
    private const val CONNECTOR_REACH = 3

    /** Ingredients alone can't make a recipe a main ("chicken") or anything else outright. */
    private const val MAINS_FROM_INGREDIENTS = 2.0
    private const val TYPE_FROM_INGREDIENTS = 4.0
    private const val CUISINE_FROM_INGREDIENTS = 5.0

    /** Steps only ever tip a recipe too: kneading doesn't make a pizza bread. */
    private const val FROM_STEPS = 2.0

    /** The groups to show: the user's correction where there is one, the rules' guess otherwise. */
    fun groups(signals: GroupSignals, correction: GroupCorrection = GroupCorrection()): RecipeGroups {
        val guess = if (correction.cuisine != null && correction.type != null) null else detect(signals)
        return RecipeGroups(
            cuisine = correction.cuisine ?: guess?.cuisine ?: CuisineGroup.OTHER,
            type = correction.type ?: guess?.type ?: TypeGroup.OTHER,
        )
    }

    /** What the rules say, with no correction. */
    fun detect(signals: GroupSignals): RecipeGroups {
        val s = scores(signals)
        return RecipeGroups(pick(s.cuisine, CuisineGroup.OTHER), pick(s.type, TypeGroup.OTHER))
    }

    /** Each group's score, for tests and for checking a word list. */
    class Scores(val cuisine: MutableMap<CuisineGroup, Double> = HashMap(), val type: MutableMap<TypeGroup, Double> = HashMap())

    fun scores(signals: GroupSignals): Scores {
        val total = Scores()
        signals.cuisine?.let { add(total, named(it), CUISINE_FIELD) }
        signals.tags.forEach { add(total, named(it), TAGS) }
        add(total, title(signals.title), TITLE)
        signals.description?.let { add(total, named(it), DESCRIPTION) }
        val steps = Scores()
        signals.steps.forEach { step ->
            add(steps, named(step), STEPS)
            add(steps, read(GroupWords.STEPS, step), 1.0)
        }
        steps.cuisine.replaceAll { _, v -> minOf(v, FROM_STEPS) }
        steps.type.replaceAll { _, v -> minOf(v, FROM_STEPS) }
        add(total, steps, 1.0)
        add(total, ingredients(signals.ingredients), 1.0)
        return total
    }

    private fun <G> pick(scores: Map<G, Double>, other: G): G {
        val ranked = scores.entries.sortedByDescending { it.value }
        val best = ranked.firstOrNull() ?: return other
        val second = ranked.getOrNull(1)?.value ?: 0.0
        return if (best.value >= ENOUGH && best.value >= second * LEAD) best.key else other
    }

    private fun add(into: Scores, from: Scores, factor: Double) {
        from.cuisine.forEach { (g, v) -> into.cuisine.merge(g, v * factor, Double::plus) }
        from.type.forEach { (g, v) -> into.type.merge(g, v * factor, Double::plus) }
    }

    private fun named(text: String): Scores = read(GroupWords.NAMED, text)

    private fun read(dictionary: GroupDictionary, text: String): Scores {
        val out = Scores()
        dictionary.scan(GroupDictionary.words(text)) { _, hits, _ -> hits.forEach { out.add(it, it.weight) } }
        return out
    }

    /**
     * A title's phrases, with its head word counting most: in each kind, a group whose strongest phrase is weaker than
     * the title's strongest counts half. After "with", "com"…, sides, salads, sauces and snacks count less.
     */
    private fun title(text: String): Scores {
        val tokens = GroupDictionary.words(text)
        val found = mutableListOf<Pair<Hit, Double>>()
        GroupWords.NAMED.scan(tokens) { _, hits, start ->
            val afterConnector = (maxOf(0, start - CONNECTOR_REACH) until start).any { tokens[it] in GroupWords.CONNECTORS }
            hits.forEach { hit ->
                val weight = if (afterConnector && hit.type in ACCOMPANIMENTS) hit.weight * ACCOMPANIMENT else hit.weight
                found += hit to weight
            }
        }
        val out = Scores()
        val cuisineBest = found.filter { it.first.cuisine != null }.groupBy { it.first.cuisine }.mapValues { (_, l) -> l.maxOf { it.second } }
        val typeBest = found.filter { it.first.type != null }.groupBy { it.first.type }.mapValues { (_, l) -> l.maxOf { it.second } }
        val topCuisine = cuisineBest.values.maxOrNull() ?: 0.0
        val topType = typeBest.values.maxOrNull() ?: 0.0
        found.forEach { (hit, weight) ->
            hit.cuisine?.let { g -> out.cuisine.merge(g, weight * if (cuisineBest.getValue(g) < topCuisine) NOT_THE_HEAD else 1.0, Double::plus) }
            hit.type?.let { g -> out.type.merge(g, weight * if (typeBest.getValue(g) < topType) NOT_THE_HEAD else 1.0, Double::plus) }
        }
        return out
    }

    /** Each signature ingredient once, whichever line it's in, with a cap so ingredients only ever tip a recipe. */
    private fun ingredients(names: List<String>): Scores {
        val seen = HashSet<String>()
        val out = Scores()
        names.forEach { name ->
            GroupWords.INGREDIENTS.scan(GroupDictionary.words(name)) { phrase, hits, _ ->
                if (seen.add(phrase)) hits.forEach { out.add(it, it.weight) }
            }
        }
        out.cuisine.replaceAll { _, v -> minOf(v, CUISINE_FROM_INGREDIENTS) }
        out.type.replaceAll { g, v -> minOf(v, if (g == TypeGroup.MAINS) MAINS_FROM_INGREDIENTS else TYPE_FROM_INGREDIENTS) }
        return out
    }

    private fun Scores.add(hit: Hit, weight: Double) {
        hit.cuisine?.let { cuisine.merge(it, weight, Double::plus) }
        hit.type?.let { type.merge(it, weight, Double::plus) }
    }
}
