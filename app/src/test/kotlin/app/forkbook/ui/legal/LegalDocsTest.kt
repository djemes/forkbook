package app.forkbook.ui.legal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * TERMS.md and PRIVACY.md at the repository root are the app's legal texts, printed (LEGAL-1). After changing
 * strings_legal.xml, delete those files and run this test to write them again.
 */
@RunWith(AndroidJUnit4::class)
class LegalDocsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** Each section's heading and its lines, bullets marked by a leading "• ". */
    private fun sections(document: LegalDocument): List<Pair<String, List<String>>> = document.sections.map { section ->
        context.getString(section.heading) to section.body.flatMap { context.getString(it).split('\n') }
    }

    private fun markdown(document: LegalDocument): String = buildString {
        append("# Forkbook — ").append(context.getString(document.title)).append("\n\n")
        append(context.getString(document.effective)).append("\n")
        sections(document).forEach { (heading, lines) ->
            append("\n## ").append(heading).append("\n\n")
            var wasBullet = false
            lines.forEachIndexed { i, line ->
                val bullet = line.startsWith(BULLET)
                // A paragraph after a list needs a blank line in Markdown.
                if (i > 0 && !(bullet && wasBullet)) append("\n")
                append(if (bullet) "- " + line.removePrefix(BULLET) else line).append("\n")
                wasBullet = bullet
            }
        }
    }

    private fun check(expected: String, name: String) {
        // Unit tests run in the module folder.
        val file = File("../$name")
        if (!file.exists()) file.writeText(expected)
        assertWithMessage("$name is out of date: delete it and run LegalDocsTest").that(file.readText().replace("\r\n", "\n")).isEqualTo(expected)
    }

    @Test fun termsMatchTheApp() = check(markdown(LegalTexts.terms), "TERMS.md")

    @Test fun privacyPolicyMatchesTheApp() = check(markdown(LegalTexts.privacy), "PRIVACY.md")

    /** The effective-date line names the version that start-up asks for. */
    @Test fun termsNameTheirVersion() {
        assertThat(context.getString(LegalTexts.terms.effective)).contains("Agreement version ${Agreement.VERSION}.")
    }

    private companion object {
        const val BULLET = "• "
    }
}
