package app.forkbook.ui.editor

import app.forkbook.core.domain.EditorRow
import app.forkbook.core.domain.ingredient.PastedIngredients
import java.util.Locale

// The editor's ingredient Details and Paste ingredients (Phase 8.17b), on the form.

/** Keys of the ingredient rows whose Details have a number that isn't one. */
fun EditorForm.partsErrors(): Set<String> = ingredients.filterIsInstance<EditorRow.Item<IngredientDraft>>()
    .filter { it.value.parts?.errors()?.isNotEmpty() == true }
    .mapTo(HashSet()) { it.key }

/** The Details of an ingredient row: the user's, or the line's own as a form. Null for a key that isn't one. */
fun EditorForm.partsOf(key: String, locale: Locale): PartsForm? {
    val draft = (ingredients.firstOrNull { it.key == key } as? EditorRow.Item)?.value ?: return null
    return draft.parts ?: PartsForm.of(draft.lineParts, locale)
}

/** Details changed ([parts]), or put back to the line's own (null). */
fun EditorForm.setParts(key: String, parts: PartsForm?) = copy(
    ingredients = ingredients.map { row -> if (row.key == key && row is EditorRow.Item) row.copy(value = row.value.copy(parts = parts)) else row },
)

/**
 * "Paste ingredients": the ticked lines after the list, headings as groups. Empty lines go first, so a new recipe's
 * blank line doesn't stay above them.
 */
fun EditorForm.addPasted(lines: List<PastedIngredients.Line>, newId: () -> String): EditorForm {
    val kept = ingredients.filterNot { it is EditorRow.Item && it.value.text.isBlank() && it.value.parts == null }
    val added = lines.map { line ->
        val id = newId()
        if (line.heading) {
            EditorRow.Header(EditorForm.INGREDIENT_HEADER_PREFIX + id, line.text)
        } else {
            EditorRow.Item(EditorForm.INGREDIENT_PREFIX + id, IngredientDraft(id, line.text))
        }
    }
    return copy(ingredients = kept + added)
}
