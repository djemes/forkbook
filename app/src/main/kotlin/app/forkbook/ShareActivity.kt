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
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.ui.imports.PDF_TYPE
import app.forkbook.ui.imports.displayName
import app.forkbook.ui.legal.Agreement
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Forkbook in the share sheet (IMP-1): links and text, PDFs and page photos (IMP-8). Saves what was shared to Imports at once, says so, and goes straight back to the
 * app the user was in. Nothing is sent anywhere until the terms are accepted: before that, it opens the app instead.
 */
@AndroidEntryPoint
class ShareActivity : ComponentActivity() {

    @Inject lateinit var imports: ImportIntake

    @Inject lateinit var consent: ConsentRepository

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
        lifecycleScope.launch {
            val needsAgreement = Agreement.needsAcceptance(consent.agreement.first()?.version)
            when {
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

    private fun sharedImages(shared: Intent): List<Uri> = when (shared.action) {
        Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(shared, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> listOfNotNull(IntentCompat.getParcelableExtra(shared, Intent.EXTRA_STREAM, Uri::class.java))
    }

    private companion object {
        const val IMAGE_TYPE_PREFIX = "image/"
    }
}
