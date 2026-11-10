package app.forkbook.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.data.settings.ImportSettings
import app.forkbook.ui.common.ToggleRow
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink

@Composable
fun ImportSettingsRoute(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    settings?.let { s -> ImportSettingsScreen(s.imports, { change -> viewModel.setImports(change) }, onBack) }
}

/**
 * Settings › Imports (SET-12, Phase 8.10), laid out as Settings › Cooking; Show video previews under a Videos heading
 * (Phase 8.15). Finding a video is per recipe, in its editor (owner, 2026-11-10).
 */
@Composable
fun ImportSettingsScreen(settings: ImportSettings, onChange: ((ImportSettings) -> ImportSettings) -> Unit, onBack: () -> Unit) {
    SettingsScaffold(title = stringResource(R.string.settings_imports), onBack = onBack) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            ToggleRow(stringResource(R.string.settings_download_pictures), stringResource(R.string.settings_download_pictures_summary), settings.downloadPictures) { on ->
                onChange { it.copy(downloadPictures = on) }
            }
            HelpLink(HelpEntry.IMPORT_PICTURES)
        }
        HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            stringResource(R.string.settings_videos),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
        )
        Column(Modifier.padding(horizontal = 16.dp)) {
            ToggleRow(stringResource(R.string.settings_video_previews), stringResource(R.string.settings_video_previews_summary), settings.videoPreviews) { on ->
                onChange { it.copy(videoPreviews = on) }
            }
            HelpLink(HelpEntry.RECIPE_VIDEO)
        }
    }
}
