package app.forkbook.ui.recipefile

import app.forkbook.core.data.backup.BackupCrypto
import app.forkbook.core.importer.RecipeJson
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Open a file (IMP-14): recipe JSON is read as text; a recipe file or a backup never is. */
class IncomingFilesTest {

    private val json = """{"@type": "Recipe", "name": "Toast", "recipeIngredient": ["1 slice bread"]}"""

    @Test fun anAiChatsJsonFileIsText() {
        val text = IncomingFiles.textOf(json.encodeToByteArray())
        assertThat(text).isEqualTo(json)
        assertThat(RecipeJson.holdsRecipe(text!!)).isTrue()
    }

    @Test fun aByteOrderMarkIsDropped() {
        val withMark = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + json.encodeToByteArray()
        assertThat(IncomingFiles.textOf(withMark)).isEqualTo(json)
    }

    @Test fun recipeFilesAndBackupsAreNotText() {
        assertThat(IncomingFiles.textOf(byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4))).isNull()
        assertThat(IncomingFiles.textOf(BackupCrypto.MAGIC + ByteArray(16))).isNull()
    }
}
