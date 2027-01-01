package app.forkbook

import android.app.Application
import android.content.Context
import android.os.StrictMode
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.forkbook.core.data.backup.folder.FolderBackupScheduler
import app.forkbook.core.data.imports.ImportDiscards
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.data.notify.ReminderScheduler
import app.forkbook.core.data.nutrition.NutritionUpkeep
import app.forkbook.core.data.plan.PlanUpkeep
import app.forkbook.core.data.secrets.MissingKeysRepository
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.data.update.UpdateCheckScheduler
import app.forkbook.ui.shopping.export.ExportCache
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class ForkbookApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var imports: Lazy<ImportRepository>

    @Inject lateinit var discards: Lazy<ImportDiscards>

    @Inject lateinit var secrets: Lazy<SecretStore>

    @Inject lateinit var nutritionUpkeep: Lazy<NutritionUpkeep>

    @Inject lateinit var planUpkeep: Lazy<PlanUpkeep>

    @Inject lateinit var folderBackup: Lazy<FolderBackupScheduler>

    @Inject lateinit var missingKeys: Lazy<MissingKeysRepository>

    @Inject lateinit var updateCheck: Lazy<UpdateCheckScheduler>

    @Inject lateinit var reminders: Lazy<ReminderScheduler>

    /** Lives as long as the process. Lazy injection keeps the database work off the main thread. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // The app's own language on Android 10–12 (AppLanguage).
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLanguage.wrap(newBase))

    override fun onCreate() {
        // First, as in Forkcast: a crash anywhere after this leaves a local report for the Library's card.
        CrashReports.install(this)
        super.onCreate()
        if (BuildConfig.DEBUG) {
            // Flags disk and network work on the main thread during development, as in Forkcast. Log only.
            StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
            StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().detectLeakedClosableObjects().penaltyLog().build())
        }
        Channel.createAll(this)
        appScope.launch { secrets.get().refresh() }
        appScope.launch {
            // As in Forkcast: the automatic backup follows its settings, and saved keys are noted for a restored phone.
            folderBackup.get().start(appScope)
            missingKeys.get().start(appScope)
            reminders.get().start(appScope)
            // The daily update check exists only where the updater does.
            if (Distribution.current.hasUpdater) updateCheck.get().start(appScope) else UpdateCheckScheduler.stop(this@ForkbookApplication)
        }
        appScope.launch {
            nutritionUpkeep.get().calculateMissing()
            nutritionUpkeep.get().fillCarbsAndFat()
            planUpkeep.get().settle()
        }
        // As in Forkcast: a shopping list's PDF left over from a preview the app closed under.
        appScope.launch(Dispatchers.IO) { ExportCache.clear(this@ForkbookApplication) }
        appScope.launch {
            discards.get().forgetDiscarded()
            imports.get().recover()
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()
}
