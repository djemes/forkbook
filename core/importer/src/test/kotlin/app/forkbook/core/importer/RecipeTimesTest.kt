package app.forkbook.core.importer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RecipeTimesTest {

    @Test fun readsACookbooksTimeLines() {
        assertThat(RecipeTimes.read("Prep 15 min · Cook 50 min")).isEqualTo(StatedTimes(prepMin = 15, cookMin = 50))
        assertThat(RecipeTimes.read("Prep 15 min · Bake 1 hr")).isEqualTo(StatedTimes(prepMin = 15, cookMin = 60))
        assertThat(RecipeTimes.read("Ready in 30 min")).isEqualTo(StatedTimes(totalMin = 30))
        assertThat(RecipeTimes.read("Cook time: 1 hr 10 min")).isEqualTo(StatedTimes(cookMin = 70))
        assertThat(RecipeTimes.read("Total time: 1 hour and 15 minutes")).isEqualTo(StatedTimes(totalMin = 75))
        assertThat(RecipeTimes.read("Preparo 1 h\nForno 25 min")).isEqualTo(StatedTimes(prepMin = 60, cookMin = 25))
    }

    @Test fun aStepIsntATime() {
        assertThat(RecipeTimes.read("Cook 5 minutes, stirring now and then.")).isEqualTo(StatedTimes())
        assertThat(RecipeTimes.read("Bake for 40 minutes, until golden")).isEqualTo(StatedTimes())
        assertThat(RecipeTimes.read("Serves 4")).isEqualTo(StatedTimes())
    }

    @Test fun theFirstOfEachCounts() {
        assertThat(RecipeTimes.read("Prep 10 min\nPrep 20 min")).isEqualTo(StatedTimes(prepMin = 10))
    }
}
