package app.forkbook.core.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import app.forkbook.core.data.imports.CookbookWorker
import app.forkbook.core.data.imports.WorkManagerImportScheduler
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Asking again replaces a worker that's only waiting: behind it, a retry would wait as long as Doze holds that one. */
@RunWith(AndroidJUnit4::class)
class ImportSchedulerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setUp() = WorkManagerTestInitHelper.initializeTestWorkManager(context)

    private fun waiting() = WorkManager.getInstance(context).getWorkInfosForUniqueWork("imports").get()
        .filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }

    @Test fun oneWorkerWaitsNoMatterHowOftenItsAsked() = runTest {
        val scheduler = WorkManagerImportScheduler(context)
        scheduler.schedule(300_000L)
        scheduler.schedule(0L)
        scheduler.schedule(0L)
        assertThat(waiting()).hasSize(1)
    }

    @Test fun theBookReaderHandsOverOnlyWhenItReadABook() {
        assertThat(CookbookWorker.next(hadBooks = false, more = false)).isEqualTo(CookbookWorker.Next.NOTHING)
        assertThat(CookbookWorker.next(hadBooks = true, more = false)).isEqualTo(CookbookWorker.Next.IMPORTS)
        assertThat(CookbookWorker.next(hadBooks = true, more = true)).isEqualTo(CookbookWorker.Next.BOOKS)
    }

    @Test fun theQueuesWorkerAloneLeavesTheBookReaderAlone() = runTest {
        WorkManagerImportScheduler(context).scheduleImports(0L)
        assertThat(WorkManager.getInstance(context).getWorkInfosForUniqueWork("cookbooks").get()).isEmpty()
        assertThat(waiting()).hasSize(1)
    }

    @Test fun theNewerAskIsTheOneThatStands() = runTest {
        val scheduler = WorkManagerImportScheduler(context)
        scheduler.schedule(300_000L)
        scheduler.schedule(0L)
        assertThat(waiting().single().initialDelayMillis).isEqualTo(0L)
    }
}
