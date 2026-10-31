package app.forkbook.core.domain

/**
 * The editor shows ingredients (or steps) as one reorderable list where group headings are rows of their own.
 * Storage keeps a label on each item instead. These two functions convert between the two shapes.
 */
sealed interface EditorRow<out T> {
    val key: String

    data class Header(override val key: String, val label: String) : EditorRow<Nothing>
    data class Item<T>(override val key: String, val value: T) : EditorRow<T>
}

object GroupedRows {

    /** Items with their labels → rows, with a header wherever the label changes. */
    fun <T> toRows(items: List<T>, labelOf: (T) -> String?, keyOf: (T) -> String, headerKey: (Int) -> String): List<EditorRow<T>> {
        val rows = mutableListOf<EditorRow<T>>()
        var current: String? = null
        items.forEach { item ->
            val label = labelOf(item)
            if (label != null && label != current) rows += EditorRow.Header(headerKey(rows.size), label)
            if (label == null && current != null) rows += EditorRow.Header(headerKey(rows.size), "")
            current = label
            rows += EditorRow.Item(keyOf(item), item)
        }
        return rows
    }

    /**
     * Rows → items, each taking the label of the nearest header above it. A blank header ends a group,
     * so the items after it have no label.
     */
    fun <T, R> fromRows(rows: List<EditorRow<T>>, withLabel: (T, String?) -> R): List<R> {
        var current: String? = null
        return rows.mapNotNull { row ->
            when (row) {
                is EditorRow.Header -> {
                    current = row.label.trim().ifEmpty { null }
                    null
                }
                is EditorRow.Item -> withLabel(row.value, current)
            }
        }
    }
}
