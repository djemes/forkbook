package app.forkbook.ui.shopping

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** What a row is bought for, without the row's own name: "for juice and zest" under Lemons. */
class UseWordTest {

    @Test fun theRowsNameComesOutWhateverItsNumber() {
        assertThat(useWord("lemon juice", "lemon")).isEqualTo("juice")
        // A row named by a typed item keeps its plural (beta 11); "lemon" still comes out.
        assertThat(useWord("lemon zest", "lemons")).isEqualTo("zest")
        assertThat(useWord("suco de limão", "limões")).isEqualTo("suco")
        assertThat(useWord("raspas de limão", "limão")).isEqualTo("raspas")
    }

    @Test fun nothingLeftKeepsTheWholeName() {
        assertThat(useWord("lemon", "lemons")).isEqualTo("lemon")
    }
}
