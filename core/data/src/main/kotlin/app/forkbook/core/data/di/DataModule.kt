package app.forkbook.core.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.room.Room
import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.ForkbookMigrations
import app.forkbook.core.data.settings.AppSettings
import app.forkbook.core.data.settings.AppSettingsSerializer
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): ForkbookDatabase =
        Room.databaseBuilder(context, ForkbookDatabase::class.java, ForkbookDatabase.FILE_NAME)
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
}
