package app.forkbook.ui.recipefile

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A recipe file another app shared or opened, or one picked in Add (IMP-14): copied into the app's cache at once,
 * since the permission to read it ends with the activity that got it. The checklist reads the copy and deletes it when
 * it closes. Never in Android's backup (it's cache).
 */
@Singleton
class RecipeFileIntake @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val dir get() = File(context.cacheDir, DIR)

    /** The copy's name, for [file]; null when nothing could be read or it's past [MAX_BYTES]. */
    suspend fun keep(open: () -> InputStream?): String? = withContext(Dispatchers.IO) {
        sweep()
        val name = UUID.randomUUID().toString()
        val target = File(dir.apply { mkdirs() }, name)
        try {
            val input = open() ?: return@withContext null
            input.use { source ->
                target.outputStream().use { out ->
                    val chunk = ByteArray(CHUNK)
                    var total = 0L
                    while (true) {
                        val n = source.read(chunk)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) throw IOException("too large")
                        out.write(chunk, 0, n)
                    }
                }
            }
            name
        } catch (_: IOException) {
            target.delete()
            null
        } catch (_: SecurityException) { // The other app took its permission back.
            target.delete()
            null
        }
    }

    /** The copy named [name], or null for a name this class didn't make. */
    fun file(name: String): File? = name.takeIf { NAME.matches(it) }?.let { File(dir, it) }?.takeIf { it.isFile }

    fun deleteNow(name: String) {
        file(name)?.delete()
    }

    /** Copies left behind by a checklist that never closed. */
    private fun sweep() {
        val old = System.currentTimeMillis() - KEEP_MS
        dir.listFiles()?.filter { it.lastModified() < old }?.forEach { it.delete() }
    }

    private companion object {
        const val DIR = "incoming"
        const val CHUNK = 64 * 1024

        /** A recipe file with a hundred covers is a few tens of MB; anything far past that isn't one. */
        const val MAX_BYTES = 200L * 1024 * 1024
        const val KEEP_MS = 24 * 60 * 60 * 1000L
        val NAME = Regex("^[0-9a-f-]{36}$")
    }
}
