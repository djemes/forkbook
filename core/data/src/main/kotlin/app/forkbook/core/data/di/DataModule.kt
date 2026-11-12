package app.forkbook.core.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.room.Room
import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.AiDao
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ForkbookMigrations
import app.forkbook.core.data.db.LegacyCopy
import app.forkbook.core.data.fooddb.FoodDatabase
import app.forkbook.core.data.fooddb.FoodDbFiles
import app.forkbook.core.data.net.ConnectivityNetworkWaiter
import app.forkbook.core.data.secrets.SecretName
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.data.settings.AppSettings
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.network.HttpClientFactory
import app.forkbook.core.network.UsdaKeyProvider
import app.forkbook.core.network.ai.AiDefaults
import app.forkbook.core.network.ai.AiHttpClientFactory
import app.forkbook.core.network.ai.AiProviderFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import kotlinx.coroutines.Dispatchers
import java.io.File
import javax.inject.Qualifier
import javax.inject.Singleton

/** The HTTP client for AI services: longer timeouts, no retry on 429 (AiHttpClientFactory). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AiHttp

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): ForkbookDatabase =
        Room.databaseBuilder(context, ForkbookDatabase::class.java, ForkbookDatabase.FILE_NAME)
            // A file from before recipe format 2 is copied aside before its recipes are cleared (Phase 8.17).
            .openHelperFactory(LegacyCopy(context))
            .addMigrations(*ForkbookMigrations.ALL)
            .build()

    @Provides
    @Singleton
    fun settingsStore(@ApplicationContext context: Context): DataStore<AppSettings> = DataStoreFactory.create(
        serializer = AppSettingsSerializer,
        // An unreadable file falls back to defaults instead of crashing the app.
        corruptionHandler = ReplaceFileCorruptionHandler { AppSettings() },
        produceFile = { File(context.filesDir, "datastore/settings.json") },
    )

    @Provides
    fun clock(): Clock = Clock(System::currentTimeMillis)

    /** The bundled USDA database, a separate read-only file (CLAUDE.md rule 8). */
    @Provides
    @Singleton
    fun foodDatabase(@ApplicationContext context: Context): FoodDatabase = FoodDbFiles.open(context)

    @Provides
    @Singleton
    fun secretStore(@ApplicationContext context: Context): SecretStore =
        SecretStore(SecretStore.secretsFile(context), { SecretStore.androidAead(context) }, Dispatchers.IO)

    @Provides
    @Singleton
    fun httpClient(@ApplicationContext context: Context): HttpClient =
        HttpClientFactory.create(USER_AGENT, network = ConnectivityNetworkWaiter(context))

    @Provides
    fun aiDao(db: ForkbookDatabase): AiDao = db.aiDao()

    @Provides
    @Singleton
    fun aiDefaults(): AiDefaults = AiDefaults.load()

    @Provides
    @Singleton
    @AiHttp
    fun aiHttpClient(@ApplicationContext context: Context): HttpClient =
        AiHttpClientFactory.create(USER_AGENT, network = ConnectivityNetworkWaiter(context))

    /** Each request reads its service's key from the encrypted store when it's made. */
    @Provides
    @Singleton
    fun aiProviders(@AiHttp http: HttpClient, defaults: AiDefaults, secrets: SecretStore): AiProviderFactory =
        AiProviderFactory(http, defaults) { id -> secrets.aiKey(id) }

    @Provides
    fun usdaKey(secrets: SecretStore): UsdaKeyProvider = UsdaKeyProvider { secrets.get(SecretName.USDA_API_KEY) }
}

/** Open Food Facts asks apps to name themselves, and GitHub's API wants a name. No version or device details: nothing identifies the user. */
internal const val USER_AGENT = "Forkbook/1 (Android recipe app)"

