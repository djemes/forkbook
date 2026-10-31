package app.forkbook.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.BuildConfig
import app.forkbook.R

@Composable
fun AboutRoute(onBack: () -> Unit, onOpenTerms: () -> Unit, onOpenPrivacy: () -> Unit, onOpenLicenses: () -> Unit) {
    AboutScreen(
        versionName = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE,
        onBack = onBack,
        onOpenTerms = onOpenTerms,
        onOpenPrivacy = onOpenPrivacy,
        onOpenLicenses = onOpenLicenses,
    )
}

/**
 * Settings › About, in Forkcast's order: version, the legal texts and licenses, the privacy summary and attributions.
 * Check for updates and Support Forkbook join in Phase 8. Source and releases and Report a problem aren't shown while
 * the repository is private, because they'd open a page only the owner can see (planning/DESIGN.md §11).
 */
@Composable
fun AboutScreen(
    versionName: String,
    versionCode: Int,
    onBack: () -> Unit,
    onOpenTerms: () -> Unit = {},
    onOpenPrivacy: () -> Unit = {},
    onOpenLicenses: () -> Unit = {},
) {
    SettingsScaffold(title = stringResource(R.string.settings_about), onBack = onBack) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.about_version, versionName, versionCode),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            AboutHeading(R.string.about_legal_title)
            TextButton(onClick = onOpenTerms, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.about_terms)) }
            TextButton(onClick = onOpenPrivacy, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.about_privacy_policy)) }
            TextButton(onClick = onOpenLicenses, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.settings_licenses)) }
            AboutSection(R.string.about_privacy_title, stringResource(R.string.about_privacy_body))
            AboutSection(R.string.about_medical_title, stringResource(R.string.about_medical_body))

            // Data attributions and the non-affiliation note (LEGAL-3).
            AboutHeading(R.string.about_attributions_title)
            listOf(R.string.about_attribution_off, R.string.about_attribution_usda).forEach {
                Text(stringResource(it), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 8.dp))
            }
            Text(
                stringResource(R.string.about_not_affiliated),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun AboutHeading(@StringRes title: Int) {
    Text(
        text = stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier
            .padding(top = 24.dp, bottom = 4.dp)
            .semantics { heading() },
    )
}

@Composable
private fun AboutSection(@StringRes title: Int, body: String) {
    AboutHeading(title)
    Text(text = body, style = MaterialTheme.typography.bodyLarge)
}
