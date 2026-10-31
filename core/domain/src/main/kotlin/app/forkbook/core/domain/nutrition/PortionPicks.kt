package app.forkbook.core.domain.nutrition

import app.forkbook.core.domain.ingredient.IngredientNames
import app.forkbook.core.domain.ingredient.UnitWords
import app.forkbook.core.model.ServingSize

/** Choosing among a food's USDA portions by size word, by name and by kind. */
internal object PortionPicks {
    /** A portion that weighs one item: not a volume, weight, container or "serving". */
    fun isCountPortion(s: ServingSize): Boolean {
        val first = labelWords(s.label).firstOrNull() ?: return false
        val unit = UnitWords.leadingUnit(s.label)?.first
        val isMeasure = unit != null && (unit.isMass || unit.isVolume)
        val isServing = s.label.startsWith("serving", ignoreCase = true) || s.label.startsWith("NLEA", ignoreCase = true)
        return !isMeasure && first !in GramResolver.CONTAINER_WORDS && !isServing
    }


    fun pickBySize(portions: List<ServingSize>, size: String?): ServingSize? {
        if (size == null) return null
        val wanted = size.lowercase().replace("-", " ")
        val word = Regex("""\b${Regex.escape(wanted)}\b""")
        fun label(s: ServingSize) = s.label.lowercase().replace("-", " ")
        return portions.firstOrNull { label(it).startsWith(wanted) }
            ?: portions.firstOrNull { word.containsMatchIn(label(it)) && !(wanted == "large" && "extra large" in label(it)) }
    }


    fun byName(portions: List<ServingSize>, name: String): ServingSize? {
        val words = IngredientNames.searchWords(name).toSet()
        return portions.firstOrNull { s -> labelWords(s.label).map(IngredientNames::singular).any { it in words } }
    }


    fun labelWords(label: String) = label.lowercase().split(Regex("""[^a-z]+""")).filter { it.isNotBlank() }
}
