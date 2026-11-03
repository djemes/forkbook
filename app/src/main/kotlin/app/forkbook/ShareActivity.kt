package app.forkbook

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.notify.OpenExtra
import app.forkbook.core.domain.RecipeFileName
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.ui.imports.PDF_TYPE
import app.forkbook.ui.imports.displayName
import app.forkbook.ui.legal.Agreement
import app.forkbook.ui.recipefile.RecipeFileIntake
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Forkbook in the share sheet (IMP-1): links and text, PDFs and page photos (IMP-8). Saves what was shared to Imports at once, says so, and goes straight back to the
 * app the user was in. Nothing is sent anywhere until the terms are accepted: before that, it opens the app instead.
 * A recipe file (IMP-14), shared or opened with Forkbook, is kept and its checklist opens in the app.
 */
@AndroidEntryPoint
class ShareActivity : ComponentActivity() {

    @Inject lateinit var imports: ImportIntake

    @Inject lateinit var consent: ConsentRepository

    @Inject lateinit var recipeFiles: RecipeFileIntake

    // The app's own language on Android 10–12 (AppLanguage).
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLanguage.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        take(intent)
    }

    // A second share arriving before the first has finished comes here, not to onCreate.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    private fun take(shared: Intent?) {
        val text = shared?.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        // A PDF (IMP-8): its bytes are copied before this activity ends, since the permission to read them ends with it.
        val pdf = shared?.takeIf { it.type == PDF_TYPE }?.let { IntentCompat.getParcelableExtra(it, Intent.EXTRA_STREAM, Uri::class.java) }
        // Page photos, one or several: copied now for the same reason.
        val photos = shared?.takeIf { it.type?.startsWith(IMAGE_TYPE_PREFIX) == true }?.let(::sharedImages).orEmpty()
        val file = shared?.let(::recipeFile)
        lifecycleScope.launch {
            val needsAgreement = Agreement.needsAcceptance(consent.agreement.first()?.version)
            when {
                // Kept before anything else: the permission to read it ends with this activity.
                file != null -> openRecipeFile(file)
                needsAgreement -> startActivity(Intent(this@ShareActivity, MainActivity::class.java))
                pdf != null -> {
                    imports.addPdf(contentResolver.displayName(pdf)) { contentResolver.openInputStream(pdf) }
                    Toast.makeText(this@ShareActivity, R.string.share_saved, Toast.LENGTH_SHORT).show()
                }
                photos.isNotEmpty() -> {
                    imports.addPhotos(null, photos.map { uri -> { contentResolver.openInputStream(uri) } }, strict = false)
                    Toast.makeText(this@ShareActivity, R.string.share_saved, Toast.LENGTH_SHORT).show()
                }
                text.isEmpty() -> Toast.makeText(this@ShareActivity, R.string.share_nothing, Toast.LENGTH_SHORT).show()
                else -> {
                    imports.add(text)
                    Toast.makeText(this@ShareActivity, R.string.share_saved, Toast.LENGTH_SHORT).show()
                }
            }
            finish()
        }
    }

    /** A file opened with Forkbook, or shared as one with no type of its own: perhaps a recipe file. */
    private fun recipeFile(shared: Intent): Uri? = when {
        shared.action == Intent.ACTION_VIEW -> shared.data
        shared.action == Intent.ACTION_SEND && shared.type == RecipeFileName.MIME_TYPE -> IntentCompat.getParcelableExtra(shared, Intent.EXTRA_STREAM, Uri::class.java)
        else -> null
    }

    /** Its checklist says whether it's one, and what's in it. */
    private suspend fun openRecipeFile(uri: Uri) {
        val name = recipeFiles.keep { contentResolver.openInputStream(uri) }
        if (name == null) {
            Toast.makeText(this, R.string.recipe_file_unreadable, Toast.LENGTH_LONG).show()
            return
        }
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(OpenExtra.NAME, OpenExtra.recipeFile(name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
    }

    private fun sharedImages(shared: Intent): List<Uri> = when (shared.action) {
        Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(shared, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> listOfNotNull(IntentCompat.getParcelableExtra(shared, Intent.EXTRA_STREAM, Uri::class.java))
    }

    private companion object {
        const val IMAGE_TYPE_PREFIX = "image/"
    }
}
