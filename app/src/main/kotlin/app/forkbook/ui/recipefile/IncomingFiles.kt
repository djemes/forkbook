package app.forkbook.ui.recipefile

import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.importer.RecipeJson
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/** What an opened file or a paste turned out to be. */
sealed interface OpenedFile {
    /** A file, or a paste of several recipes, for the checklist to read: kept under [name]. */
    data class RecipeFile(val name: String) : OpenedFile

    /** Text that went to Imports, as one recipe or words to read. */
    data class Imported(val jobId: String) : OpenedFile

    /** Nothing could be read. */
    data object Unreadable : OpenedFile
}

/**
 * "Open a file" (IMP-14), from Add, Imports, "Open with" and the share sheet: one way in for any file with recipes.
 * Every file goes to the checklist, which tells a Forkbook file, recipe JSON and a zip of it apart (Phase 8.8). Pasted or
 * shared text with several recipes in it goes there too; anything else goes through Imports.
 */
@Singleton
class IncomingFiles @Inject constructor(
    private val intake: RecipeFileIntake,
    private val imports: ImportIntake,
) {
    suspend fun open(read: () -> InputStream?): OpenedFile = intake.keep(read)?.let { OpenedFile.RecipeFile(it) } ?: OpenedFile.Unreadable

    /** Paste text and a shared text: several recipes in JSON make the checklist (the one confirmation, owner 2026-11-05). */
    suspend fun openText(text: String): OpenedFile {
        // An older template's answer goes there too: the checklist's page says why it isn't read (Phase 8.17).
        if (RecipeJson.count(text) >= CHECKLIST_FROM || RecipeJson.refusal(text) != null) {
            intake.keep { text.byteInputStream() }?.let { return OpenedFile.RecipeFile(it) }
        }
        return OpenedFile.Imported(imports.add(text))
    }

    private companion object {
        const val CHECKLIST_FROM = 2
    }
}
