package app.forkbook.core.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory

/**
 * Room's driver accepts a database file only when the open helper's name equals the path asked for, or what follows
 * its last "/". On Windows the path has backslashes, so neither held and every test here failed on a PC. The helper
 * answers with the whole path instead, which equals the path asked for on every system.
 */
internal class FullPathNames(private val context: Context) : SupportSQLiteOpenHelper.Factory {
    private val framework = FrameworkSQLiteOpenHelperFactory()

    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val helper = framework.create(configuration)
        val path = configuration.name?.let { context.getDatabasePath(it).absolutePath }
        return object : SupportSQLiteOpenHelper by helper {
            override val databaseName: String? get() = path ?: helper.databaseName
        }
    }
}
