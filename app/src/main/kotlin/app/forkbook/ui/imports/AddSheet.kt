package app.forkbook.ui.imports

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.forkbook.R

data class AddActions(
    val onLink: () -> Unit = {},
    /** The system file picker for a PDF (IMP-8): no permission needed. */
    val onPdf: () -> Unit = {},
    /** Cookbook page photos (IMP-8): the camera, with or without AI, since the pages are read on the phone. */
    val onPhoto: () -> Unit = {},
    val onWrite: () -> Unit = {},
    val onPasteText: () -> Unit = {},
    /** A recipe file someone sent (IMP-14), through the system file picker. */
    val onOpenFile: () -> Unit = {},
    /** How to use the AI template with any AI chat, and the button that copies it (IMP-14). */
    val onAiChat: () -> Unit = {},
    val onImports: () -> Unit = {},
)

/**
 * The Add button's sheet, in the Log sheet's style (planning/DESIGN.md §6): the title, primary actions as large tiles,
 * then smaller rows. PDF opens the system file picker and Photo the camera, with or without AI
 * (planning/TECHNICAL_DECISIONS.md, 5.3 and 5.4).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(importCount: Int, actions: AddActions, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        AddSheetContent(importCount, actions)
    }
}

@Composable
fun AddSheetContent(importCount: Int, actions: AddActions) {
    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
        Text(
            stringResource(R.string.add_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() },
        )
        // Tiles in a row; two rows of two at large font sizes, so the labels never squeeze (Forkcast's Log sheet).
        val tiles = listOf(
            Triple(R.drawable.ic_link, R.string.add_link, actions.onLink),
            Triple(R.drawable.ic_picture_as_pdf, R.string.add_pdf, actions.onPdf),
            Triple(R.drawable.ic_photo_camera, R.string.add_photo, actions.onPhoto),
            Triple(R.drawable.ic_edit, R.string.add_write, actions.onWrite),
        )
        val perRow = if (LocalDensity.current.fontScale > LARGE_FONT_SCALE) 2 else tiles.size
        tiles.chunked(perRow).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                row.forEach { (icon, label, action) -> Tile(icon, label, action, Modifier.weight(1f)) }
            }
        }
        AddRow(R.drawable.ic_content_paste, stringResource(R.string.add_paste_text), actions.onPasteText)
        AddRow(R.drawable.ic_file_open, stringResource(R.string.add_open_file), actions.onOpenFile)
        AddRow(R.drawable.ic_auto_awesome, stringResource(R.string.add_ai_chat), actions.onAiChat)
        val imports = if (importCount > 0) pluralStringResource(R.plurals.add_imports_count, importCount, importCount) else stringResource(R.string.imports_title)
        AddRow(R.drawable.ic_inbox, imports, actions.onImports)
    }
}

@Composable
private fun Tile(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedCard(onClick = onClick, modifier = modifier.heightIn(min = 96.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 8.dp)) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(label), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun AddRow(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(painterResource(icon), contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.heightIn(min = 56.dp).clickable(onClick = onClick),
    )
}

private const val LARGE_FONT_SCALE = 1.3f
