package app.forkbook.core.data.di

import android.content.Context
import app.forkbook.core.data.ai.AiRunner
import app.forkbook.core.data.ai.AiTasks
import app.forkbook.core.data.imports.AndroidCookbookReader
import app.forkbook.core.data.imports.AndroidPdfBooks
import app.forkbook.core.data.imports.CookbookReader
import app.forkbook.core.data.imports.LineCheck
import app.forkbook.core.data.imports.ImportPipeline
import app.forkbook.core.data.imports.ImportScheduler
import app.forkbook.core.data.imports.InlinePictures
import app.forkbook.core.data.image.CoverImageStore
import kotlinx.coroutines.CancellationException
import app.forkbook.core.data.imports.OnlineCheck
import app.forkbook.core.data.imports.PdfBooks
import app.forkbook.core.data.imports.PictureDownloadsAllowed
import app.forkbook.core.data.settings.SettingsRepository
import kotlinx.coroutines.flow.first
import app.forkbook.core.data.imports.WorkManagerImportScheduler
import app.forkbook.core.data.net.ConnectivityNetworkWaiter
import app.forkbook.core.data.nutrition.NutritionRepository
import app.forkbook.core.data.secrets.SecretName
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.network.HttpClientFactory
import app.forkbook.core.network.PageClient
import app.forkbook.core.network.SocialClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ImportModule {

    @Provides
    @Singleton
    fun pageClient(@ApplicationContext context: Context): PageClient =
        PageClient(HttpClientFactory.create(PAGE_USER_AGENT, network = ConnectivityNetworkWaiter(context), maxRedirects = MAX_REDIRECTS))

    @Provides
    @Singleton
    fun socialClient(client: HttpClient, secrets: SecretStore): SocialClient =
        SocialClient(client) { secrets.get(SecretName.YOUTUBE_API_KEY) }

    @Provides
    fun importPipeline(pages: PageClient, social: SocialClient) = ImportPipeline(pages, social)

    @Provides
    fun importScheduler(scheduler: WorkManagerImportScheduler): ImportScheduler = scheduler

    @Provides
    fun aiTasks(runner: AiRunner): AiTasks = runner

    @Provides
    fun cookbookReader(reader: AndroidCookbookReader): CookbookReader = reader

    @Provides
    fun pdfBooks(books: AndroidPdfBooks): PdfBooks = books

    @Provides
    fun lineCheck(nutrition: NutritionRepository): LineCheck = LineCheck(nutrition::needsHint)

    /** Settings › Imports' "Download recipe pictures" (Phase 8.10). */
    @Provides
    fun pictureDownloadsAllowed(settings: SettingsRepository): PictureDownloadsAllowed =
        PictureDownloadsAllowed { settings.settings.first().imports.downloadPictures }

    /** A pasted recipe's own picture (Phase 8.8): decoded and saved again; one Android can't read is none. */
    @Provides
    fun inlinePictures(covers: CoverImageStore): InlinePictures = InlinePictures { bytes ->
        try {
            covers.importBytes(bytes)
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
            // ImageDecoder throws several kinds for a picture it can't read.
            null
        }
    }

    @Provides
    fun onlineCheck(@ApplicationContext context: Context): OnlineCheck = OnlineCheck { ConnectivityNetworkWaiter(context).isOnline() }

    /** Recipe sites turn away anything that doesn't read as a phone's browser. The last word says who's asking. */
    private const val PAGE_USER_AGENT = "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0 Mobile Safari/537.36 Forkbook/1"
    private const val MAX_REDIRECTS = 5
}
