package app.forkbook.core.data.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import app.forkbook.core.domain.ImageSizing
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cover images in app storage (LIB-6). Paths stored in recipes are relative to `filesDir`, e.g.
 * `covers/<uuid>.jpg`, so backups and restores don't depend on where the app lives.
 *
 * Every picture is decoded and re-encoded: ImageDecoder applies the EXIF orientation, the result is scaled to
 * [ImageSizing.MAX_COVER_EDGE], and the new JPEG carries no EXIF at all (no location, no camera data).
 */
@Singleton
class CoverImageStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val dir get() = File(context.filesDir, DIR).apply { mkdirs() }

    fun file(path: String): File = File(context.filesDir, path)

    /** Copies the picture at [uri] into app storage and returns its stored path. Throws if it can't be read. */
    suspend fun import(uri: Uri): String = store(ImageDecoder.createSource(context.contentResolver, uri))

    /** A picture from a page (IMP-3), treated like any other: scaled, re-encoded, no metadata kept. */
    suspend fun importBytes(bytes: ByteArray): String = store(ImageDecoder.createSource(ByteBuffer.wrap(bytes)))

    private suspend fun store(source: ImageDecoder.Source): String = withContext(Dispatchers.IO) {
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val (w, h) = ImageSizing.fit(info.size.width, info.size.height)
            decoder.setTargetSize(w, h)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        try {
            writeJpeg(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    /** A second file with the same picture, for a duplicated recipe. Null when the original is gone. */
    suspend fun copy(path: String): String? = withContext(Dispatchers.IO) {
        val original = file(path).takeIf { it.isFile } ?: return@withContext null
        val name = newName()
        original.copyTo(File(dir, name))
        "$DIR/$name"
    }

    suspend fun delete(path: String) {
        withContext(Dispatchers.IO) { file(path).takeIf { it.parentFile?.name == DIR }?.delete() }
    }

    private fun writeJpeg(bitmap: Bitmap): String {
        val name = newName()
        val tmp = File(dir, "$name.tmp")
        tmp.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)) { "JPEG encoding failed" } }
        check(tmp.renameTo(File(dir, name))) { "Couldn't store the cover image" }
        return "$DIR/$name"
    }

    private fun newName() = "${UUID.randomUUID()}.jpg"

    companion object {
        const val DIR = "covers"
        private const val JPEG_QUALITY = 85
        private val PATH = Regex("^$DIR/[A-Za-z0-9-]{1,64}[.]jpg$")

        /** A path this store writes, `covers/<uuid>.jpg`: what a restored recipe may point at, and nothing else. */
        fun isValidPath(path: String): Boolean = PATH.matches(path)
    }
}
