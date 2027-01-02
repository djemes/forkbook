package app.forkbook.core.domain.taste

import app.forkbook.core.domain.PhraseBook
import app.forkbook.core.model.Equipment

/** What a recipe's title and steps say it's cooked with, in English and Portuguese. */
internal object EquipmentWords {
    private val BOOK: PhraseBook<Equipment> by lazy {
        PhraseBook(
            listOf(
                listOf("oven", "preheat", "baking sheet", "bake", "broil", "broiler", "forno", "asse", "preaqueca", "pre aqueca") to listOf(Equipment.OVEN),
                listOf("air fryer", "air fry", "airfryer", "fritadeira", "fritadeira eletrica", "preheat the air fryer", "air fryer basket") to listOf(Equipment.AIR_FRYER),
                listOf("slow cooker", "crock pot", "crockpot", "panela eletrica", "slow cook") to listOf(Equipment.SLOW_COOKER),
                listOf("instant pot", "pressure cooker", "pressure cook", "panela de pressao", "pegar pressao", "pressure release", "natural release")
                    to listOf(Equipment.PRESSURE_COOKER),
                listOf("microwave", "microondas", "micro ondas") to listOf(Equipment.MICROWAVE),
                listOf("grill", "barbecue", "churrasqueira", "preheat the grill", "preheat grill", "na brasa") to listOf(Equipment.GRILL),
                listOf("blender", "food processor", "immersion blender", "liquidificador", "processador", "mixer de mao") to listOf(Equipment.BLENDER),
                // Named after one without being one.
                listOf("dutch oven", "grill pan", "oven mitt", "barbecue sauce", "molho barbecue") to emptyList(),
            ),
        )
    }
    private val CHOICE = setOf("or", "ou")

    /** Each kind a step asks for. One of several in a step that offers a choice ("in the oven or an air fryer") isn't needed. */
    fun needed(title: String, steps: List<String>): Set<Equipment> {
        val choices = HashSet<Equipment>()
        val asked = (steps + title).flatMapTo(HashSet()) { text ->
            val words = PhraseBook.words(text)
            val found = LinkedHashSet<Equipment>()
            BOOK.scan(words) { _, says, _ -> found += says }
            if (found.size > 1 && words.any { it in CHOICE }) choices += found
            found
        }
        return asked - choices
    }
}
