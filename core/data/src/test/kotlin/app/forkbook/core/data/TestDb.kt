package app.forkbook.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.recipe.LibraryRepository
import app.forkbook.core.data.recipe.RecipeRepository

/** An in-memory database and a repository over it, with a clock the test moves by hand. */
class TestDb {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db: ForkbookDatabase = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).build()
    var now = 1_000L
    val covers = CoverImageStore(context)
    val repository = RecipeRepository(db, covers) { now }
    val library = LibraryRepository(db)

    fun close() = db.close()
}
