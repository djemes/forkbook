package app.forkbook.core.data.db

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps a copy of the user database as a beta left it, before the migration to v14 clears its recipes (Phase 8.17,
 * owner 2026-11-10): `files/legacy/forkbook-v13.db`. Nothing reads the copy. It's there in case, and a release after
 * 1.0 deletes it.
 *
 * It's taken when the file is opened, before Room looks at its version: a migration runs inside a transaction, where
 * the file on disk can't be copied whole. If the copy can't be written, opening fails and nothing is cleared.
 *
 * When the file had recipes, a small marker beside the copy ([CLEARED]) tells the Library to say once that they were
 * removed ([ClearedRecipesNotice]).
 */
class LegacyCopy(private val context: Context) : SupportSQLiteOpenHelper.Factory {
    private val framework = FrameworkSQLiteOpenHelperFactory()

    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val rooms = configuration.callback
        val callback = object : SupportSQLiteOpenHelper.Callback(rooms.version) {
            override fun onConfigure(db: SupportSQLiteDatabase) {
                keep(db, File(context.filesDir, DIR))
                rooms.onConfigure(db)
            }

            override fun onCreate(db: SupportSQLiteDatabase) = rooms.onCreate(db)

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = rooms.onUpgrade(db, oldVersion, newVersion)

            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = rooms.onDowngrade(db, oldVersion, newVersion)

            override fun onOpen(db: SupportSQLiteDatabase) = rooms.onOpen(db)

            override fun onCorruption(db: SupportSQLiteDatabase) = rooms.onCorruption(db)
        }
        return framework.create(
            SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
                .name(configuration.name)
                .callback(callback)
                .noBackupDirectory(configuration.useNoBackupDirectory)
                .allowDataLossOnRecovery(configuration.allowDataLossOnRecovery)
                .build(),
        )
    }

    companion object {
        /** Under `filesDir`. Left out of Android's cloud backup, like the safety copies before a Replace. */
        const val DIR = "legacy"

        /** The first version in recipe format 2: a file older than this holds recipes the migration clears. */
        const val FIRST_FORMAT_2 = 14

        fun fileName(version: Int) = "forkbook-v$version.db"

        /** Beside the copy while the Library's card about the removed recipes is due; holds how many there were. */
        const val CLEARED = "recipes-cleared"

        /**
         * Copies [db]'s file to [dir] when it's from before format 2. A new database (version 0) and a memory one have
         * nothing to keep. The write-ahead log is folded into the file first, so the one file holds everything.
         */
        fun keep(db: SupportSQLiteDatabase, dir: File) {
            val version = db.version
            val source = db.path?.let(::File)?.takeIf { it.isFile } ?: return
            if (version !in 1 until FIRST_FORMAT_2) return
            db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
            ensure(dir.isDirectory || dir.mkdirs()) { "Can't create ${dir.name}" }
            val target = File(dir, fileName(version))
            val partial = File(dir, target.name + ".part")
            source.copyTo(partial, overwrite = true)
            ensure(partial.length() == source.length()) { "The copy of ${source.name} is incomplete" }
            // The file is still at its old version, so it replaces a copy an interrupted start left.
            ensure(!target.exists() || target.delete()) { "Can't replace ${target.name}" }
            ensure(partial.renameTo(target)) { "Can't finish ${target.name}" }
            val recipes = recipeCount(db)
            if (recipes > 0) File(dir, CLEARED).writeText(recipes.toString())
        }

        /** How many recipes the old file holds, before the migration clears them; 0 when it can't tell. */
        private fun recipeCount(db: SupportSQLiteDatabase): Int = try {
            db.query("SELECT COUNT(*) FROM `recipe`").use { if (it.moveToFirst()) it.getInt(0) else 0 }
        } catch (_: SQLiteException) {
            0
        }

        private inline fun ensure(ok: Boolean, what: () -> String) {
            if (!ok) throw IOException(what())
        }
    }
}

/**
 * The Library's card after the clean break (Phase 8.17, §9): "Recipes from older versions were removed", shown once,
 * while [LegacyCopy]'s marker is there. Copy the template or Not now removes the marker, so it never comes back.
 */
interface ClearedRecipesNotice {
    /** Whether the card is due. */
    val pending: Flow<Boolean>

    suspend fun dismiss()
}

@Singleton
class FileClearedRecipesNotice @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: ForkbookDatabase,
) : ClearedRecipesNotice {
    private val marker get() = File(File(context.filesDir, LegacyCopy.DIR), LegacyCopy.CLEARED)
    private val state = MutableStateFlow<Boolean?>(null)

    /** The database is opened first, so a migration that runs now has left its marker. */
    override val pending: Flow<Boolean> = state
        .onStart {
            if (state.value == null) {
                val due = withContext(Dispatchers.IO) {
                    db.openHelper.writableDatabase
                    marker.isFile
                }
                state.compareAndSet(null, due)
            }
        }
        .filterNotNull()

    override suspend fun dismiss() {
        state.value = false
        withContext(Dispatchers.IO) { marker.delete() }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class LegacyModule {
    @Binds
    abstract fun clearedRecipes(impl: FileClearedRecipesNotice): ClearedRecipesNotice
}
