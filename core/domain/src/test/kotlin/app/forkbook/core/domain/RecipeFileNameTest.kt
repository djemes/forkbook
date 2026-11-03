package app.forkbook.core.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class RecipeFileNameTest {
    private val day = LocalDate.of(2026, 11, 3)

    @Test fun appDateThenTheLabel() {
        assertThat(RecipeFileName.of(day, "Lentil soup")).isEqualTo("Forkbook 2026-11-03 Lentil soup.forkbook-recipes")
        assertThat(RecipeFileName.of(day, "3 receitas")).isEqualTo("Forkbook 2026-11-03 3 receitas.forkbook-recipes")
    }

    @Test fun charactersANameCantHoldAreDropped() {
        assertThat(RecipeFileName.of(day, "Mac & cheese: \"the best\" 1/2 batch?")).isEqualTo("Forkbook 2026-11-03 Mac & cheese the best 1 2 batch.forkbook-recipes")
        assertThat(RecipeFileName.of(day, "Pão de queijo\n")).isEqualTo("Forkbook 2026-11-03 Pão de queijo.forkbook-recipes")
        assertThat(RecipeFileName.of(day, "...")).isEqualTo("Forkbook 2026-11-03.forkbook-recipes")
    }

    @Test fun aLongTitleIsCutAtAWord() {
        val long = "Slow-roasted shoulder of lamb with anchovy, rosemary and a great deal of garlic, served with beans"
        val label = RecipeFileName.label(long)
        assertThat(label).isEqualTo("Slow-roasted shoulder of lamb with anchovy, rosemary and a")
        assertThat(label.length).isAtMost(60)
        assertThat(RecipeFileName.label("x".repeat(80))).hasLength(60)
    }

    @Test fun recognizesTheEnding() {
        assertThat(RecipeFileName.isRecipeFile("Forkbook 2026-11-03 Soup (1).forkbook-recipes")).isTrue()
        assertThat(RecipeFileName.isRecipeFile("2026-11-03_0300_forkbook-backup.forkbook")).isFalse()
        assertThat(RecipeFileName.isRecipeFile(null)).isFalse()
    }
}
