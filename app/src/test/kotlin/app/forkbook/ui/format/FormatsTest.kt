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

    @Test fun timerLengths() {
        assertThat(Formats.duration(25 * 60_000L, Locale.US)).isEqualTo("25 min")
        assertThat(Formats.duration(45_000L, Locale.US)).isEqualTo("45 sec")
        assertThat(Formats.duration(90 * 60_000L, Locale.US)).contains("1 hr")
        assertThat(Formats.duration(90 * 60_000L, Locale.US)).contains("30 min")
    }

    @Test fun countdownsRoundUpSoTheyEndAtZero() {
        assertThat(Formats.countdown(754_000L, Locale.US)).isEqualTo("12:34")
        assertThat(Formats.countdown(1L, Locale.US)).isEqualTo("0:01")
        assertThat(Formats.countdown(0L, Locale.US)).isEqualTo("0:00")
        assertThat(Formats.countdown(3_900_000L, Locale.US)).isEqualTo("1:05:00")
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
        // What a field starts with can be read back, however large.
        listOf(Locale.US, ptBr).forEach { locale ->
            assertThat(Formats.parseNumber(Formats.editable(2_092.5, locale), locale)).isEqualTo(2_092.5)
        }
    }

    @Test fun pluralCountRoundsFractionsUp() {
        assertThat(Formats.pluralCount(1.0)).isEqualTo(1)
        assertThat(Formats.pluralCount(1.5)).isEqualTo(2)
    }
}
