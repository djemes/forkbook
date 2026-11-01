package app.forkbook.ui.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Locale

class MultiplierLabelTest {
    private val en = Locale.US

    @Test fun tidyFractionsReadTheWayACookSaysThem() {
        assertThat(multiplierLabel(2.0, en)).isEqualTo("2×")
        assertThat(multiplierLabel(1.5, en)).isEqualTo("1½×")
        assertThat(multiplierLabel(0.5, en)).isEqualTo("½×")
        assertThat(multiplierLabel(1.0 / 3, en)).isEqualTo("⅓×")
        assertThat(multiplierLabel(4.0 / 6, en)).isEqualTo("⅔×")
        assertThat(multiplierLabel(0.75, en)).isEqualTo("¾×")
    }

    @Test fun anythingElseIsLeftOut() {
        assertThat(multiplierLabel(1.0 / 6, en)).isNull()
        assertThat(multiplierLabel(1.17, en)).isNull()
        assertThat(multiplierLabel(0.0, en)).isNull()
    }
}
