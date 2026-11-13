package app.forkbook.core.domain.shopping

import app.forkbook.core.domain.ingredient.BuyRules
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.ShoppingItem
import app.forkbook.core.model.ShoppingNameRule
import app.forkbook.core.model.ShoppingView
import app.forkbook.core.model.UnitSystem
import java.text.Collator
import java.util.Locale

/**
 * One row of the shopping list (Phase 8.17): everything bought under one name, from every recipe and typed item. Shown
 * as its name and total only; [items] are the contributions, oldest first.
 */
data class ShoppingRow(
    /** The name's key, or the key and an item's id when the name is kept apart. Stable for the list's keys. */
    val key: String,
    /** What remembers this row's aisle and merges: the name's key, after the user's merges. */
    val nameKey: String,
    /** As the first contribution under [nameKey] names it, lowercase. */
    val name: String,
    val amount: RowAmount,
    val aisle: Aisle,
    val items: List<ShoppingItem>,
    /** The ingredients bought as this, when they aren't it: "lemon juice", "lemon zest". */
    val uses: List<String> = emptyList(),
    /** Some amount was worked out, not stated. */
    val estimate: Boolean = false,
    /** The name keys of its contributions: more than one when the user merged names. */
    val memberKeys: Set<String> = setOf(nameKey),
    val staple: Boolean = false,
) {
    val checked: Boolean get() = items.all { it.checked }
    val ids: List<String> get() = items.map { it.id }
    val position: Long get() = items.minOf { it.position }

    /** Split has something to separate: names the user merged, or the same name from more than one place. */
    val canSplit: Boolean get() = memberKeys.size > 1 || items.size > 1
}

/** A recipe with items on the list, for its chip. [key] is its id, or its title once the recipe was deleted. */
data class ListRecipe(val key: String, val title: String)

/** A part of the list: an aisle (By aisle), everything (A to Z, no heading), "Probably have", or "In cart". */
data class ShoppingSection(val key: String, val aisle: Aisle?, val rows: List<ShoppingRow>)

/** The list as it's shown: [sections] to buy, the staples set to Collapse in [probablyHave], ticked rows [inCart]. */
data class ShoppingListModel(
    val sections: List<ShoppingSection> = emptyList(),
    val probablyHave: List<ShoppingRow> = emptyList(),
    val inCart: List<ShoppingRow> = emptyList(),
    val recipes: List<ListRecipe> = emptyList(),
) {
    val rows: List<ShoppingRow> get() = sections.flatMap { it.rows } + probablyHave + inCart
    val isEmpty: Boolean get() = rows.isEmpty()
}

/**
 * Merges the list's contributions into rows when it's shown (Phase 8.17, SHOP-2), like timers: nothing merged is stored,
 * so nothing goes stale. The same name merges across recipes, conservatively: "garlic" with "garlic", never "red onion"
 * with "onion", never "garlic" with "alho". The user's Merge and Split ([ShoppingNameRule]) go on top. Pure, no Android.
 */
object ShoppingRows {

    data class Options(
        val view: ShoppingView = ShoppingView.BY_AISLE,
        val system: UnitSystem = UnitSystem.AS_WRITTEN,
        val rules: List<ShoppingNameRule> = emptyList(),
        /** Where the user moved foods, by name key. */
        val remembered: Map<String, Aisle> = emptyMap(),
        /** Pantry staples set to Collapse; empty otherwise. */
        val collapsed: List<String> = emptyList(),
    )

    fun list(items: List<ShoppingItem>, options: Options = Options()): ShoppingListModel {
        val rows = rows(items, options)
        val (inCart, toBuy) = rows.partition { it.checked }
        val (staples, rest) = toBuy.partition { it.staple }
        val sections = when (options.view.shown) {
            ShoppingView.A_TO_Z -> listOf(ShoppingSection("all", null, alphabetical(rest))).filter { it.rows.isNotEmpty() }
            else -> rest.groupBy { it.aisle }.toSortedMap().map { (aisle, group) -> ShoppingSection("aisle:${aisle.name}", aisle, group) }
        }
        return ShoppingListModel(sections, alphabetical(staples), alphabetical(inCart), recipes(items))
    }

    /** Every row, in the order its first item was added. */
    fun rows(items: List<ShoppingItem>, options: Options = Options()): List<ShoppingRow> {
        val rules = options.rules.associateBy { it.key }
        val read = items.sortedBy { it.position }.map { it to ShoppingParts.of(it) }
        val byName = read.groupBy { (_, parts) -> resolve(ShoppingTables.sameBuy(Aisles.key(parts.name)), rules) }
        return byName.flatMap { (nameKey, group) ->
            if (rules[nameKey]?.apart == true && group.size > 1) {
                group.map { row(nameKey, "$nameKey#${it.first.id}", listOf(it), options) }
            } else {
                listOf(row(nameKey, nameKey, group, options))
            }
        }.sortedBy { it.position }
    }

    private fun row(nameKey: String, key: String, group: List<Pair<ShoppingItem, BuyParts>>, options: Options): ShoppingRow {
        val keys = group.map { (_, parts) -> Aisles.key(parts.name) }
        val first = group.firstOrNull { (_, parts) -> Aisles.key(parts.name) == nameKey } ?: group.first()
        val parts = group.map { it.second }
        val measures = group.mapNotNull { (item, p) ->
            p.quantity?.let { q -> Measure(q * item.scale, p.quantityMax?.let { it * item.scale }, p.unit, p.forName?.let { BuyRules.use(it) }) }
        }
        val name = first.second.name
        return ShoppingRow(
            key = key,
            nameKey = nameKey,
            name = shownName(first.first, name),
            amount = ShoppingAmounts.total(nameKey, measures, options.system),
            aisle = options.remembered[nameKey] ?: parts.firstNotNullOfOrNull { it.aisle } ?: Aisles.guess(name, first.second.unit),
            items = group.map { it.first },
            uses = parts.mapNotNull { it.forName }.distinct(),
            estimate = parts.any { it.estimate },
            memberKeys = keys.toSet(),
            staple = PantryStaples.matches(options.collapsed, name),
        )
    }

    /**
     * The row's name as shown: a typed item keeps the words it was typed with ("Paper towels", owner 2026-11-13), as long
     * as they're the same food; a recipe's line shows the canonical name ("garlic").
     */
    private fun shownName(item: ShoppingItem, name: String): String {
        if (item.fromRecipe) return name
        val typed = Aisles.foodName(item.text)
        return typed.takeIf { Aisles.key(it) == Aisles.key(name) } ?: name
    }

    /** A name after the user's merges, followed to the end; a loop stops where it started. */
    fun resolve(key: String, rules: Map<String, ShoppingNameRule>): String {
        var at = key
        val seen = HashSet<String>()
        while (seen.add(at)) at = rules[at]?.mergeInto ?: return at
        return key
    }

    /** "Merge": the first row's name takes the others in, now and next time. Returns the rules to store. */
    fun merge(rows: List<ShoppingRow>): List<ShoppingNameRule> {
        val into = rows.firstOrNull()?.nameKey ?: return emptyList()
        return rows.drop(1).flatMap { row ->
            if (row.nameKey == into) listOf(ShoppingNameRule(into)) else listOf(ShoppingNameRule(row.nameKey, mergeInto = into))
        }.plus(ShoppingNameRule(into)).distinctBy { it.key }
    }

    /**
     * "Split": names the user merged into [row] go back to their own rows; a row of one name keeps its recipes apart.
     * Returns the rules to store and the keys whose rules go.
     */
    fun split(row: ShoppingRow, rules: List<ShoppingNameRule>): Pair<List<ShoppingNameRule>, List<String>> {
        val byKey = rules.associateBy { it.key }
        val merged = rules.filter { it.mergeInto != null && resolve(it.key, byKey) == row.nameKey }.map { it.key }
        return if (merged.isNotEmpty()) emptyList<ShoppingNameRule>() to merged else listOf(ShoppingNameRule(row.nameKey, apart = true)) to emptyList()
    }

    private fun alphabetical(rows: List<ShoppingRow>): List<ShoppingRow> {
        val collator = Collator.getInstance(Locale.ROOT).apply { strength = Collator.PRIMARY }
        return rows.sortedWith(compareBy(collator) { row: ShoppingRow -> row.name }.thenBy { it.position })
    }

    private fun recipes(items: List<ShoppingItem>): List<ListRecipe> = items.sortedBy { it.position }
        .mapNotNull { item -> item.recipeTitle?.let { ListRecipe(recipeKey(item), it) } }
        .distinctBy { it.key }

    /** Which recipe chip an item is under: its recipe, or its title once the recipe was deleted. Null for typed items. */
    fun recipeKey(item: ShoppingItem): String = item.recipeId?.let { "r:$it" } ?: "t:${item.recipeTitle}"
}
