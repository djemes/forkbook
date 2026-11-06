package app.forkbook.di

import android.content.Context
import app.forkbook.AppLanguage
import app.forkbook.BuildConfig
import app.forkbook.GuideLinks
import app.forkbook.core.data.backup.APP_VERSION
import app.forkbook.core.data.di.GITHUB_REPO
import app.forkbook.core.data.settings.AppLanguageStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Named

/**
 * What only the app module knows, for the data layer: its version, written into every backup, where releases are, and
 * the app's language, which backups carry (Phase 8.12).
 */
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

    /** Settings › Language for backups; a language Forkbook doesn't ship (from a newer version's file) is left alone. */
    @Provides
    fun appLanguage(@ApplicationContext context: Context): AppLanguageStore = object : AppLanguageStore {
        override fun current(): String? = AppLanguage.current(context)

        override fun set(tag: String?) {
            if (tag == null || tag in AppLanguage.available(context)) AppLanguage.set(context, tag)
        }
    }
}
