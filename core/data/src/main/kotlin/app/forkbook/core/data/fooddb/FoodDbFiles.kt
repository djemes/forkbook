package app.forkbook.core.data.fooddb

import android.content.Context
import androidx.room.Room
import java.io.File

/**
 * Where the bundled food database lives on the phone: `noBackupFiles/fooddb/fooddb-<release>.db`, copied
 * from the APK by Room on first open. A new [FoodDatabase.RELEASE] means a new file name, so an app update
 * gets the new data without any migration or destructive fallback (CLAUDE.md rule 8); older copies are
 * deleted. It's never in Android backup: the APK always has it.
 */
object FoodDbFiles {
    private const val DIR = "fooddb"

    fun file(context: Context, release: String = FoodDatabase.RELEASE) = File(File(context.noBackupFilesDir, DIR), "fooddb-$release.db")

    fun open(context: Context): FoodDatabase {
        val file = file(context)
        file.parentFile?.mkdirs()
        deleteOthers(file)
        return Room.databaseBuilder(context, FoodDatabase::class.java, file.absolutePath)
            .createFromAsset(FoodDatabase.ASSET_PATH)
            .build()
    }

    /** Older releases and their journal files. */
    internal fun deleteOthers(current: File) {
        current.parentFile?.listFiles()?.filter { !it.name.startsWith(current.name) }?.forEach { it.delete() }
    }
}
