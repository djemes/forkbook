package app.forkbook.di

import app.forkbook.BuildConfig
import app.forkbook.GuideLinks
import app.forkbook.core.data.backup.APP_VERSION
import app.forkbook.core.data.di.GITHUB_REPO
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Named

/** What only the app module knows, for the data layer: its version, written into every backup, and where releases are. */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Named(APP_VERSION)
    fun appVersion(): String = BuildConfig.VERSION_NAME

    /** Where the Release workflow publishes, and where "Check for updates" looks. */
    @Provides
    @Named(GITHUB_REPO)
    fun gitHubRepo(): String = GuideLinks.GITHUB_REPO
}
