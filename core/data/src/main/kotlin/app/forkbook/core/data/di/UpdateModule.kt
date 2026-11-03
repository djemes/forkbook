package app.forkbook.core.data.di

import android.content.Context
import app.forkbook.core.data.update.GitHubUpdateRepository
import app.forkbook.core.data.update.ReleasesMock
import app.forkbook.core.data.update.UpdateRepository
import app.forkbook.core.network.update.GitHubReleases
import app.forkbook.core.network.update.UpdateHttpClientFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
import javax.inject.Singleton

/** The repository releases are published in, `owner/name`; the app module provides it. */
const val GITHUB_REPO = "githubRepo"

/** The updater (SET-7), as Forkcast's `UpdateModule`. */
@Module
@InstallIn(SingletonComponent::class)
object UpdateModule {

    /** Its own client: no redirects followed (the token stays on api.github.com), long reads. */
    @Provides
    @Singleton
    fun gitHubReleases(@ApplicationContext context: Context, @Named(GITHUB_REPO) repo: String): GitHubReleases = GitHubReleases(
        UpdateHttpClientFactory.create(USER_AGENT),
        repo,
        // A local stand-in only in a debuggable build set up for it (ReleasesMock).
        api = ReleasesMock.baseUrl(context) ?: GitHubReleases.API,
    )

    @Provides
    fun updateRepository(repository: GitHubUpdateRepository): UpdateRepository = repository
}
