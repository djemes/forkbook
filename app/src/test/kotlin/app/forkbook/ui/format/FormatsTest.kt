package app.forkbook.ui.format

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class FormatsTest {
    private val ptBr = Locale.forLanguageTag("pt-BR")

    @Test fun durationsUseTheLocalesUnits() {
        assertThat(Formats.duration(35, Locale.US)).isEqualTo("35 min")
        assertThat(Formats.duration(0, Locale.US)).isEqualTo("0 min")
        assertThat(Formats.duration(75, Locale.US)).contains("1 hr")
        assertThat(Formats.duration(75, Locale.US)).contains("15 min")
        assertThat(Formats.duration(120, Locale.US)).doesNotContain("min")
    }

    @Test fun numbersUseTheLocalesSeparators() {
        assertThat(Formats.number(2.0, Locale.US)).isEqualTo("2")
        assertThat(Formats.number(1.5, Locale.US)).isEqualTo("1.5")
        assertThat(Formats.number(1.5, ptBr)).isEqualTo("1,5")
        assertThat(Formats.number(1.0 / 3.0, Locale.US)).isEqualTo("0.33")
    }

    @Test fun typedNumbersAcceptTheLocaleFormAndTheDotForm() {
        assertThat(Formats.parseNumber("1,5", ptBr)).isEqualTo(1.5)
        assertThat(Formats.parseNumber("1.5", ptBr)).isEqualTo(1.5)
        assertThat(Formats.parseNumber(" 4 ", Locale.US)).isEqualTo(4.0)
        assertThat(Formats.parseNumber("1.5 cups", Locale.US)).isNull()
        assertThat(Formats.parseNumber("", Locale.US)).isNull()
        assertThat(Formats.parseNumber("1,000", Locale.US)).isNull()
    }

    @Test fun pluralCountRoundsFractionsUp() {
        assertThat(Formats.pluralCount(1.0)).isEqualTo(1)
        assertThat(Formats.pluralCount(1.5)).isEqualTo(2)
    }
}
