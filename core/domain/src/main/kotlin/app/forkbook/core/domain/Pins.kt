package app.forkbook.core.domain

import app.forkbook.core.model.RecipeSummary

/**
 * "Pin to top" (LIB-13): which recipes head the Library, and in what order. A pin is ordering, not a collection: that's
 * the star (favorites). Pinned recipes are ordered by [RecipeSummary.pinOrder], smallest first.
 */
object Pins {

    /** The Library split in two: the pinned recipes, top first, and the rest in the order they came. */
    data class Split(val pinned: List<RecipeSummary>, val others: List<RecipeSummary>)

    /**
     * The Library's two parts. While the Ask bar holds something ([searching]), pins are ignored and everything stays in
     * best-match order. Filters have already narrowed [recipes], so a pinned recipe they hide stays hidden.
     */
    fun split(recipes: List<RecipeSummary>, searching: Boolean): Split {
        if (searching) return Split(emptyList(), recipes)
        val (pinned, others) = recipes.partition { it.isPinned }
        return Split(pinned.sortedWith(compareBy<RecipeSummary> { it.pinOrder }.thenBy { it.id }), others)
    }

    /** Orders for [ids], newly pinned, above every pinned recipe ([currentMin] is the top one's order), in this order. */
    fun atTop(currentMin: Long?, ids: List<String>): List<Pair<String, Long>> {
        val top = currentMin ?: 0L
        return ids.distinct().let { list -> list.mapIndexed { i, id -> id to top - list.size + i } }
    }

    /** Orders for [ids] pinned below every pinned recipe ([currentMax] is the bottom one's order): a Merge's new pins. */
    fun atBottom(currentMax: Long?, ids: List<String>): List<Pair<String, Long>> {
        val next = (currentMax ?: -1L) + 1
        return ids.distinct().mapIndexed { i, id -> id to next + i }
    }

    /** Orders for every pinned recipe after Reorder: [ids] top first. */
    fun inOrder(ids: List<String>): List<Pair<String, Long>> = ids.distinct().mapIndexed { i, id -> id to i.toLong() }

    /**
     * Every pinned recipe ([all], top first) after the ones on screen were put in [shown]'s order. Pinned recipes the
     * filters hide keep their places; ids no longer pinned are dropped.
     */
    fun spliced(all: List<String>, shown: List<String>): List<String> {
        val pinned = all.toSet()
        val order = shown.filter { it in pinned }.distinct().iterator()
        val moved = shown.toSet()
        return all.map { id -> if (id in moved && order.hasNext()) order.next() else id }
    }

    /** [ids] with the one at [from] moved to [to], for a drag or TalkBack's Move up / Move down. Out of range: unchanged. */
    fun moved(ids: List<String>, from: Int, to: Int): List<String> {
        if (from !in ids.indices || to !in ids.indices || from == to) return ids
        return ids.toMutableList().apply { add(to, removeAt(from)) }
    }
}
