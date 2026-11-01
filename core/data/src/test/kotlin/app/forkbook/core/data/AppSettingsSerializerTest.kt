package app.forkbook.core.data

import androidx.datastore.core.CorruptionException
import app.forkbook.core.data.settings.AppSettings
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.Appearance
import app.forkbook.core.data.settings.FoodDatabaseSettings
import app.forkbook.core.data.settings.ThemeMode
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

    @Test fun brokenFileIsReportedAsCorrupt() {
        assertThrows(CorruptionException::class.java) { read("{not json") }
    }
}
