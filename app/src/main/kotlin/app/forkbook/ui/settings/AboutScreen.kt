package app.forkbook.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.BuildConfig
import app.forkbook.Distribution
import app.forkbook.GuideLinks
import app.forkbook.R

@Composable
fun AboutRoute(onBack: () -> Unit, onOpenUpdates: () -> Unit, onOpenTerms: () -> Unit, onOpenPrivacy: () -> Unit, onOpenLicenses: () -> Unit) {
    AboutScreen(
        versionName = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE,
        onOpenUpdates = onOpenUpdates.takeIf { Distribution.current.hasUpdater },
        donationUrl = GuideLinks.DONATION.takeIf { Distribution.current.hasDonationLink },
        onBack = onBack,
        onOpenTerms = onOpenTerms,
        onOpenPrivacy = onOpenPrivacy,
        onOpenLicenses = onOpenLicenses,
    )
}

/**
 * Settings › About, in Forkcast's order: version and Check for updates (github build), Source and releases, Report a
 * problem, Support Forkbook (github build; always there, even with the Settings card hidden), the legal texts and
 * licenses, the privacy summary and attributions. [donationUrl] is null in a build without the donation link.
 */
@Composable
fun AboutScreen(
    versionName: String,
    versionCode: Int,
    donationUrl: String? = null,
    onBack: () -> Unit,
    onOpenUpdates: (() -> Unit)? = null,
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
            if (onOpenUpdates != null) {
                OutlinedButton(onClick = onOpenUpdates, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.update_check))
                }
            }

            val uri = LocalUriHandler.current
            AboutHeading(R.string.about_github_title)
            Text(stringResource(R.string.about_github_body), style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = { uri.openUri(GuideLinks.GITHUB_URL) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.about_github_open))
            }

            AboutHeading(R.string.about_report_title)
            Text(stringResource(R.string.about_report_body), style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = { uri.openUri(GuideLinks.GITHUB_ISSUES) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.about_report_open))
            }

            // Voluntary tips: here and the Settings card, never a reminder or pop-up anywhere else (SET-10).
            if (donationUrl != null) {
                AboutHeading(R.string.about_support_title)
                Text(stringResource(R.string.about_support_body), style = MaterialTheme.typography.bodyLarge)
                OutlinedButton(onClick = { uri.openUri(donationUrl) }, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) {
                    Image(painterResource(R.drawable.kofi_cup), contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.support_kofi))
                }
            }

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
