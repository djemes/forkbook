package app.forkbook.ui.shopping.export

import android.content.res.Resources
import app.forkbook.R
import app.forkbook.core.domain.shopping.ShoppingListModel
import app.forkbook.core.domain.shopping.ShoppingRow
import app.forkbook.ui.shopping.ShoppingWords
import app.forkbook.ui.shopping.aisleName
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The shopping list's two exports (Phase 8.17, §8): a printable PDF, or text for a messaging app. */
enum class ExportFormat(val extension: String, val mimeType: String) {
    PDF("pdf", "application/pdf"),
    TEXT("txt", "text/plain"),
}

/** PDF first and preselected, as the recipe Share sheet; what's in the cart is left out unless asked. */
data class ExportOptions(val format: ExportFormat = ExportFormat.PDF, val leaveOutCart: Boolean = true)

/** A row as the export writes it: the name and total, what it's for ("for juice and zest"), and whether it's ticked. */
data class ExportRow(val text: String, val uses: String?, val checked: Boolean = false)

/** An aisle (or "Probably have", "In cart") and its rows; A to Z has one section with no heading. */
data class ExportSection(val heading: String?, val rows: List<ExportRow>)

/** Everything the export holds, already in words in the app's language. No notes and no recipe lines: what to buy. */
data class ShoppingExportContent(
    val title: String,
    val date: String,
    /** "From: Shawarma, Tzatziki and Dal", or null when everything was typed. */
    val recipes: String?,
    val sections: List<ExportSection>,
) {
    val count: Int get() = sections.sumOf { it.rows.size }
}

/**
 * The shopping list in words for its export, read from the same [ShoppingListModel] and [ShoppingWords] the screen
 * uses, so a row reads the same on paper. Sections follow the screen's view (By aisle or A to Z), then "Probably have",
 * then "In cart" when it isn't left out.
 */
object ShoppingExport {

    fun content(list: ShoppingListModel, options: ExportOptions, res: Resources, date: LocalDate): ShoppingExportContent {
        val words = ShoppingWords(res)
        val locale = res.configuration.locales[0]
        fun rows(rows: List<ShoppingRow>) = rows.map { ExportRow(words.row(it), words.uses(it), it.checked) }
        val sections = buildList {
            list.sections.forEach { s -> add(ExportSection(s.aisle?.let { res.getString(aisleName(it)) }, rows(s.rows))) }
            if (list.probablyHave.isNotEmpty()) add(ExportSection(res.getString(R.string.shopping_export_probably_have), rows(list.probablyHave)))
            if (!options.leaveOutCart && list.inCart.isNotEmpty()) add(ExportSection(res.getString(R.string.shopping_export_in_cart), rows(list.inCart)))
        }.filter { it.rows.isNotEmpty() }
        val titles = list.recipes.map { it.title }
        return ShoppingExportContent(
            title = res.getString(R.string.shopping_export_title),
            date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date),
            recipes = titles.takeIf { it.isNotEmpty() }?.let { res.getString(R.string.shopping_export_from, words.join(it)) },
            sections = sections,
        )
    }

    /**
     * For messaging apps: the title and date, then one line per item under each aisle as a plain heading,
     * "☐ Garlic · 15 cloves (about 2 heads)". Ticked items, when they're in, start with "☑".
     */
    fun text(content: ShoppingExportContent, res: Resources): String = buildString {
        append(res.getString(R.string.shopping_export_text_title, content.title, content.date)).append('\n')
        content.recipes?.let { append(it).append('\n') }
        content.sections.forEach { section ->
            append('\n')
            section.heading?.let { append(it).append('\n') }
            section.rows.forEach { row ->
                append(res.getString(if (row.checked) R.string.shopping_export_text_checked else R.string.shopping_export_text_row, row.text)).append('\n')
            }
        }
    }

    /** "Forkbook 2026-11-12 Shopping list.pdf", as a recipe file is named. */
    fun fileName(date: LocalDate, format: ExportFormat, res: Resources): String =
        "Forkbook $date ${res.getString(R.string.shopping_export_title)}.${format.extension}"
}
