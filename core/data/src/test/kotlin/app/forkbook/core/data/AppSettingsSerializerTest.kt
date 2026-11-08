package app.forkbook.core.data

import androidx.datastore.core.CorruptionException
import app.forkbook.core.data.settings.AppSettings
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.Appearance
import app.forkbook.core.data.settings.FoodDatabaseSettings
import app.forkbook.core.data.settings.LibraryView
import app.forkbook.core.data.settings.ThemeMode
import app.forkbook.core.model.LibraryGrouping
import app.forkbook.core.model.LibraryLayout
import app.forkbook.core.model.LibrarySort
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream

class AppSettingsSerializerTest {

    private fun read(json: String) = runBlocking { AppSettingsSerializer.readFrom(json.byteInputStream()) }

    @Test fun roundTrips() {
        val settings = AppSettings(Appearance(ThemeMode.DARK, dynamicColor = true))
        val out = ByteArrayOutputStream()
        runBlocking { AppSettingsSerializer.writeTo(settings, out) }
        assertThat(read(out.toString())).isEqualTo(settings)
    }

    @Test fun missingKeysTakeDefaultsAndUnknownKeysAreIgnored() {
        assertThat(read("{}")).isEqualTo(AppSettings())
        assertThat(read("""{"appearance":{"theme":"LIGHT","future":1},"ai":{}}""").appearance.theme).isEqualTo(ThemeMode.LIGHT)
    }

    @Test fun unknownEnumValueFallsBackToTheDefault() {
        assertThat(read("""{"appearance":{"theme":"SEPIA"}}""").appearance.theme).isEqualTo(ThemeMode.SYSTEM)
    }

    @Test fun foodDatabaseSwitchesDefaultOnAndReadFromOldFiles() {
        assertThat(read("""{"appearance":{"theme":"LIGHT"}}""").foodDatabases).isEqualTo(FoodDatabaseSettings())
        assertThat(read("""{"foodDatabases":{"openFoodFacts":false}}""").foodDatabases.openFoodFacts).isFalse()
        assertThat(FoodDatabaseSettings().openFoodFacts && FoodDatabaseSettings().usdaOnline).isTrue()
    }

    /** 8.14: the Library's view is written to disk and read back; files from before it read as list, recently added, not grouped. */
    @Test fun libraryViewIsKeptAndOldFilesReadDefaults() {
        val settings = AppSettings(library = LibraryView(LibraryLayout.GRID, LibrarySort.RECENTLY_COOKED, LibraryGrouping.CUISINE))
        val out = ByteArrayOutputStream()
        runBlocking { AppSettingsSerializer.writeTo(settings, out) }
        assertThat(read(out.toString()).library).isEqualTo(settings.library)
        assertThat(read("""{"shoppingView":"BY_AISLE"}""").library).isEqualTo(LibraryView())
        assertThat(read("""{"library":{"layout":"CAROUSEL","sort":"TITLE"}}""").library).isEqualTo(LibraryView(sort = LibrarySort.TITLE))
    }

    @Test fun brokenFileIsReportedAsCorrupt() {
        assertThrows(CorruptionException::class.java) { read("{not json") }
    }
}
