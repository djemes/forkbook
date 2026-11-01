package app.forkbook.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GroupedRowsTest {
    private data class Line(val text: String, val group: String?)

    private fun rows(items: List<Line>) = GroupedRows.toRows(items, { it.group }, { it.text }, { "h$it" })
    private fun items(rows: List<EditorRow<Line>>) = GroupedRows.fromRows(rows) { line, label -> line.copy(group = label) }

    @Test fun headersAppearWhereTheGroupChanges() {
        val lines = listOf(Line("salt", null), Line("flour", "Dough"), Line("water", "Dough"), Line("tomato", "Sauce"))
        val result = rows(lines)

        assertThat(result.map { if (it is EditorRow.Header) "# ${it.label}" else (it as EditorRow.Item).value.text })
            .containsExactly("salt", "# Dough", "flour", "water", "# Sauce", "tomato").inOrder()
        assertThat(items(result)).isEqualTo(lines)
    }

    @Test fun movingAnItemUnderAnotherHeaderChangesItsGroup() {
        val result = rows(listOf(Line("flour", "Dough"), Line("tomato", "Sauce"))).toMutableList()
        val flour = result.removeAt(1)
        result.add(flour)

        assertThat(items(result)).containsExactly(Line("tomato", "Sauce"), Line("flour", "Sauce")).inOrder()
    }

    @Test fun aBlankHeaderEndsTheGroup() {
        val lines = listOf(Line("flour", "Dough"), Line("salt", null))
        val result = rows(lines)

        assertThat(result.filterIsInstance<EditorRow.Header>().map { it.label }).containsExactly("Dough", "").inOrder()
        assertThat(items(result)).isEqualTo(lines)
        assertThat(items(listOf(EditorRow.Header("h", "  "), EditorRow.Item("x", Line("x", "old"))))).containsExactly(Line("x", null))
    }

    @Test fun headerKeysAreUnique() {
        val result = rows(listOf(Line("a", "A"), Line("b", "B"), Line("c", "C")))
        assertThat(result.map { it.key }).containsNoDuplicates()
    }
}
