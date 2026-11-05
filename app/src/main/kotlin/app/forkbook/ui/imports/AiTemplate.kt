package app.forkbook.ui.imports

import android.content.res.Resources
import app.forkbook.R
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.TypeGroup
import app.forkbook.ui.library.cuisineName
import app.forkbook.ui.library.typeName

/**
 * The AI template (IMP-14, Phase 8.10): what Copy the AI template puts on the clipboard for any AI chat. Its words and
 * its example are raw resources in each language (`res/raw/ai_template.txt`, `ai_template_example.json`), since a
 * block this long with JSON in it reads better there than in a string. Field names are Forkbook's own, the same in
 * every language. The cuisine and course lists are the Library's groups in the app's language, so what the chat
 * writes lands in a group.
 */
object AiTemplate {
    fun text(resources: Resources): String {
        val words = resources.read(R.raw.ai_template)
        val example = resources.read(R.raw.ai_template_example).trim()
        return words
            .replace(CUISINES, quoted(CuisineGroup.entries.filter { it != CuisineGroup.OTHER }.map { resources.getString(cuisineName(it)) }))
            .replace(COURSES, quoted(TypeGroup.entries.filter { it != TypeGroup.OTHER }.map { resources.getString(typeName(it)) }))
            .replace(EXAMPLE, example)
    }

    /** "Brazilian", "Portuguese", …: JSON's own quotes, read the same in every language. */
    private fun quoted(names: List<String>) = names.joinToString(", ") { "\"$it\"" }

    private fun Resources.read(id: Int): String = openRawResource(id).use { it.readBytes().decodeToString() }

    private const val CUISINES = "{cuisines}"
    private const val COURSES = "{courses}"
    private const val EXAMPLE = "{example}"
}
