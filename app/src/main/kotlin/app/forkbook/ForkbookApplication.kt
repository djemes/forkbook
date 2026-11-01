package app.forkbook

import android.app.Application
import android.content.Context
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.data.nutrition.NutritionUpkeep
import app.forkbook.core.data.secrets.SecretStore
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

    @Inject lateinit var secrets: Lazy<SecretStore>

    @Inject lateinit var nutritionUpkeep: Lazy<NutritionUpkeep>

    /** Lives as long as the process. Lazy injection keeps the database work off the main thread. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // The app's own language on Android 10–12 (AppLanguage).
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLanguage.wrap(newBase))

    override fun onCreate() {
        super.onCreate()
        Channel.createAll(this)
        appScope.launch { secrets.get().refresh() }
        appScope.launch { nutritionUpkeep.get().calculateMissing() }
        appScope.launch { imports.get().recover() }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()
}
