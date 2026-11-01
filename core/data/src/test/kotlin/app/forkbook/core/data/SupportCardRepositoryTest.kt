package app.forkbook.core.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.data.settings.SupportCardRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration

/** The Ko-fi card (SET-10): hidden across restarts and minor updates, back after three months or a major update. */
@RunWith(AndroidJUnit4::class)
class SupportCardRepositoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val hiddenAt = 1_790_000_000_000L
    private fun repository(daysLater: Long = 0) = SupportCardRepository(DevicePrefs(context)) { hiddenAt + Duration.ofDays(daysLater).toMillis() }

    @Test fun hiddenSurvivesARestartAndMinorUpdatesButNotAMajorOne() = runTest {
        val repo = repository()
        assertThat(repo.shown("1.8.6").first()).isTrue()
        repo.hide("1.8.6")
        assertThat(repo.shown("1.8.6").first()).isFalse()

        // A new process on a later 1.x reads what was saved.
        val again = repository(daysLater = 30)
        assertThat(again.shown("1.9.0").first()).isFalse()
        assertThat(again.isShown("1.9.0")).isFalse()
        assertThat(again.shown("2.0.0").first()).isTrue()
    }

    @Test fun backAfterThreeMonths() {
        repository().hide("1.8.7")
        assertThat(repository(daysLater = 89).isShown("1.8.7")).isFalse()
        assertThat(repository(daysLater = 90).isShown("1.8.7")).isTrue()
    }

    @Test fun undoShowsItAgain() = runTest {
        val repo = repository()
        repo.hide("1.8.6")
        repo.show()
        assertThat(repo.shown("1.8.6").first()).isTrue()
    }
}
