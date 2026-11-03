package app.forkbook.ui.recipefile

import app.forkbook.core.data.backup.BackupCrypto
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.importer.RecipeJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/** What an opened file turned out to be. */
sealed interface OpenedFile {
    /** A Forkbook recipe file, or something its checklist will say isn't one: kept under [name]. */
    data class RecipeFile(val name: String) : OpenedFile

    /** Recipe JSON, such as an AI chat's answer to the AI template saved as a file: it's in Imports now. */
    data class Imported(val jobId: String) : OpenedFile

    /** Nothing could be read. */
    data object Unreadable : OpenedFile
}

/**
 * "Open a file" (IMP-14), from Add, Imports, "Open with" and the share sheet: one way in for any file with recipes.
 * A recipe file goes to its checklist; a text file with recipe JSON goes through Imports like pasted text.
 */
@Singleton
class IncomingFiles @Inject constructor(
    private val intake: RecipeFileIntake,
    private val imports: ImportIntake,
) {
    suspend fun open(read: () -> InputStream?): OpenedFile {
        val name = intake.keep(read) ?: return OpenedFile.Unreadable
        val file = intake.file(name) ?: return OpenedFile.Unreadable
        val text = withContext(Dispatchers.IO) { textOf(file) }
        if (text != null && RecipeJson.holdsRecipe(text)) {
            intake.deleteNow(name)
            return OpenedFile.Imported(imports.add(text))
        }
        return OpenedFile.RecipeFile(name)
    }

    private fun textOf(file: File): String? = if (file.length() > MAX_TEXT_BYTES) null else textOf(file.readBytes())

    internal companion object {
        /** A cookbook's worth of recipe JSON is well under this. */
        private const val MAX_TEXT_BYTES = 4L * 1024 * 1024

        /** The byte-order mark some editors put first; written by code point so it shows in the source. */
        private val BOM = Char(0xFEFF).toString()

        /** [bytes] as text, unless they're a zip (a recipe file or a backup) or an encrypted backup. */
        fun textOf(bytes: ByteArray): String? {
            val zip = bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
            if (zip || BackupCrypto.isEncrypted(bytes)) return null
            return bytes.decodeToString().removePrefix(BOM)
        }
    }
}
