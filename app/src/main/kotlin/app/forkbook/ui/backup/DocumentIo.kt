package app.forkbook.ui.backup

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Reads and writes files the user picked with the system file picker (Storage Access Framework), as Forkcast's. */
interface DocumentIo {
    suspend fun writeStream(uri: Uri, block: suspend (OutputStream) -> Unit)

    suspend fun <T> readStream(uri: Uri, block: suspend (InputStream) -> T): T

    /** The file's name as its app shows it (a picker may have changed what was suggested). */
    suspend fun displayName(uri: Uri): String?
}

class ContentResolverDocumentIo @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : DocumentIo {

    override suspend fun writeStream(uri: Uri, block: suspend (OutputStream) -> Unit) = withContext(Dispatchers.IO) {
        // "wt" truncates, so re-using an existing file never leaves old bytes at the end.
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No output stream")
        out.use { block(it) }
    }

    override suspend fun <T> readStream(uri: Uri, block: suspend (InputStream) -> T): T = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("No input stream")
        input.use { block(it) }
    }

    override suspend fun displayName(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }
}

/**
 * "Back up and share", as Forkcast: the encrypted backup is written to the app's cache (`cache/share/`, never in
 * Android's backup) and handed to the share sheet through a FileProvider uri. Only the latest one is kept there.
 */
@Singleton
class BackupShares @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val dir get() = File(context.cacheDir, DIR)

    /** The file's content uri for the share sheet; tests swap it, since Robolectric can't map FileProvider roots on Windows. */
    internal var uriFor: (File) -> Uri = { FileProvider.getUriForFile(context, context.packageName + AUTHORITY_SUFFIX, it) }

    suspend fun write(name: String, block: suspend (OutputStream) -> Unit): Uri = withContext(Dispatchers.IO) {
        dir.deleteRecursively()
        if (!dir.mkdirs()) throw IOException("share folder")
        val file = File(dir, name)
        try {
            file.outputStream().use { block(it) }
        } catch (e: IOException) {
            file.delete()
            throw e
        }
        uriFor(file)
    }

    companion object {
        const val DIR = "share"

        /** Matches the provider in the manifest. */
        const val AUTHORITY_SUFFIX = ".files"
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DocumentIoModule {
    @Binds
    abstract fun bindDocumentIo(impl: ContentResolverDocumentIo): DocumentIo
}
