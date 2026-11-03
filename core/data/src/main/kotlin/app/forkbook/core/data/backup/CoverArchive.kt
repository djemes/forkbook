package app.forkbook.core.data.backup

import android.content.Context
import app.forkbook.core.data.image.CoverImageStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** What a backup zip held: the export JSON, its manifest, how many covers were staged, and the saved keys ([BackupSecrets]). */
data class ArchiveContents(val json: String, val manifest: String?, val covers: Int, val secrets: String? = null)

/**
 * The zip inside a backup, Forkcast's `PhotoArchive` for recipe covers: `manifest.json`, `forkbook.json`, `secrets.json`
 * (the saved keys) and `images/<name>.jpg` for each `covers/<name>.jpg` a recipe uses. Covers from a file being restored
 * are staged first and only moved into place once the restore is confirmed.
 */
@Singleton
class CoverArchive @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val covers get() = File(context.filesDir, CoverImageStore.DIR)
    private val staging get() = stage(STAGING)

    /** A folder where a file's pictures wait: a backup's, or a recipe file's ([RECIPE_FILE_STAGING]). */
    fun stage(name: String): File = File(context.cacheDir, name)

    /** Limits for a file being read; tests lower them. */
    internal var maxJsonBytes = MAX_JSON_BYTES
    internal var maxImageBytes = MAX_IMAGE_BYTES

    /** [coverPaths]: the covers recipes use (`covers/<name>.jpg`); missing files are skipped. */
    suspend fun write(out: OutputStream, json: String, manifest: String?, secrets: String?, coverPaths: Collection<String>) =
        withContext(Dispatchers.IO) {
            ZipOutputStream(out.buffered()).use { zip ->
                if (manifest != null) zip.text(MANIFEST_NAME, manifest)
                zip.text(JSON_NAME, json)
                if (secrets != null) zip.text(SECRETS_NAME, secrets)
                coverPaths.filter(CoverImageStore::isValidPath).distinct().forEach { path ->
                    val f = File(context.filesDir, path).takeIf { it.isFile } ?: return@forEach
                    zip.putNextEntry(ZipEntry(IMAGES_PREFIX + f.name))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }

    /** True for a zip file (starts with "PK\u0003\u0004"). The stream must support mark/reset. */
    fun isZip(input: BufferedInputStream): Boolean {
        input.mark(4)
        val head = ByteArray(4)
        val n = input.read(head)
        input.reset()
        return n == 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() && head[2] == 3.toByte() && head[3] == 4.toByte()
    }

    /**
     * Stages the covers and returns the JSON and manifest. Rejects path tricks ("../"), oversized parts and archives
     * with no export. Unknown entries are skipped, never written.
     */
    suspend fun read(input: InputStream, stageName: String = STAGING): ArchiveContents = withContext(Dispatchers.IO) {
        discardStaged(stageName)
        val reading = Reading(stage(stageName).apply { mkdirs() })
        try {
            ZipInputStream(input).use { zip ->
                var entries = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++entries > MAX_ENTRIES) throw IOException("too many entries")
                    if (!entry.isDirectory) zip.take(entry.name, reading)
                    zip.closeEntry()
                }
            }
        } catch (e: IOException) {
            reading.stage.deleteRecursively()
            throw e
        }
        ArchiveContents(reading.json ?: throw IOException("no $JSON_NAME in archive"), reading.manifest, reading.covers, reading.secrets)
    }

    /** What has been read so far, and the picture bytes staged against [maxImageBytes]. */
    private class Reading(val stage: File) {
        var json: String? = null
        var manifest: String? = null
        var secrets: String? = null
        var covers = 0
        var imageBytes = 0L
    }

    private fun ZipInputStream.take(name: String, reading: Reading) {
        when {
            name == JSON_NAME -> reading.json = readText(maxJsonBytes)
            name == MANIFEST_NAME -> reading.manifest = readText(MAX_SMALL_BYTES)
            name == SECRETS_NAME -> reading.secrets = readText(MAX_SMALL_BYTES)
            name.startsWith(IMAGES_PREFIX) -> stageImage(name.removePrefix(IMAGES_PREFIX), reading)
        }
    }

    /** Only the "<uuid>.jpg" names Forkbook writes; anything else is skipped, never written. */
    private fun ZipInputStream.stageImage(name: String, reading: Reading) {
        if (!CoverImageStore.isValidPath(CoverImageStore.DIR + "/" + name)) return
        val target = File(reading.stage, name)
        if (!target.canonicalPath.startsWith(reading.stage.canonicalPath + File.separator)) throw IOException("bad path")
        // Stops as soon as the limit is passed, so a crafted file can't fill the phone.
        target.outputStream().use { out -> reading.imageBytes += copyAtMost(out, maxImageBytes - reading.imageBytes) }
        reading.covers++
    }

    /**
     * After a confirmed restore: the staged covers that recipes now use ([inUse], `covers/<name>.jpg`) join the app's
     * covers. A file already there is kept: cover names are random, so the same name is the same picture.
     */
    suspend fun commitStaged(inUse: Collection<String>) = withContext(Dispatchers.IO) {
        val stage = staging
        if (!stage.exists()) return@withContext
        val wanted = inUse.map { it.substringAfterLast('/') }.toSet()
        stage.listFiles().orEmpty().filter { it.isFile && it.name in wanted }.forEach { f ->
            val target = File(covers, f.name)
            if (!target.exists()) {
                covers.mkdirs()
                f.copyTo(target)
            }
        }
        stage.deleteRecursively()
    }

    suspend fun discardStaged(stageName: String = STAGING) {
        withContext(Dispatchers.IO) { stage(stageName).deleteRecursively() }
    }

    private fun ZipOutputStream.text(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.encodeToByteArray())
        closeEntry()
    }

    companion object {
        const val JSON_NAME = "forkbook.json"
        const val MANIFEST_NAME = "manifest.json"
        const val SECRETS_NAME = "secrets.json"
        const val IMAGES_PREFIX = "images/"
        private const val STAGING = "restore-covers"

        /** A recipe file's pictures, apart from a backup's so the two never meet. */
        const val RECIPE_FILE_STAGING = "recipe-file-covers"

        /** Thousands of recipes are a few MB; anything this big isn't a Forkbook backup. */
        const val MAX_JSON_BYTES = 64 * 1024 * 1024
        private const val MAX_SMALL_BYTES = 64 * 1024
        private const val MAX_IMAGE_BYTES = 2L * 1024 * 1024 * 1024
        private const val MAX_ENTRIES = 200_000
    }
}

/** Copies at most [max] bytes; more than that throws. */
private fun InputStream.copyAtMost(out: OutputStream, max: Long): Long {
    val chunk = ByteArray(64 * 1024)
    var copied = 0L
    while (true) {
        val n = read(chunk)
        if (n < 0) return copied
        copied += n
        if (copied > max) throw IOException("archive too large")
        out.write(chunk, 0, n)
    }
}

/** Reads the rest of this stream as UTF-8, refusing more than [max] bytes. */
internal fun InputStream.readText(max: Int): String {
    val out = ByteArrayOutputStream()
    val chunk = ByteArray(64 * 1024)
    while (true) {
        val n = read(chunk)
        if (n < 0) break
        out.write(chunk, 0, n)
        if (out.size() > max) throw IOException("part too large")
    }
    return out.toString(Charsets.UTF_8.name())
}
