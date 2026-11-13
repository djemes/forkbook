package app.forkbook.ui.shopping.export

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.ui.common.ToggleRow
import app.forkbook.ui.common.findActivity
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.share.FormatCard

/**
 * The shopping list's ⋮ › Export… (Phase 8.17, §8), laid out like the recipe Share sheet: PDF (preselected) or Text,
 * and "Leave out items in the cart" (on) when something is in it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingExportSheet(anyInCart: Boolean, onExport: (ExportOptions) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        ShoppingExportSheetContent(anyInCart, onExport)
    }
}

@Composable
fun ShoppingExportSheetContent(anyInCart: Boolean, onExport: (ExportOptions) -> Unit) {
    var format by rememberSaveable { mutableStateOf(ExportFormat.PDF) }
    var leaveOut by rememberSaveable { mutableStateOf(true) }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        Text(stringResource(R.string.shopping_export_sheet_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.selectableGroup().padding(top = 8.dp)) {
            FormatCard(ExportFormat.PDF, R.drawable.ic_picture_as_pdf, R.string.shopping_export_pdf, R.string.shopping_export_pdf_detail, format) { format = it }
            FormatCard(ExportFormat.TEXT, R.drawable.ic_checklist, R.string.shopping_export_text, R.string.shopping_export_text_detail, format) { format = it }
        }
        if (anyInCart) ToggleRow(stringResource(R.string.shopping_export_leave_out_cart), null, leaveOut) { leaveOut = it }
        HelpLink(HelpEntry.SHOPPING_EXPORT)
        Button(
            onClick = { onExport(ExportOptions(format, leaveOutCart = leaveOut)) },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 56.dp),
        ) { Text(stringResource(R.string.shopping_export_button)) }
    }
}

/**
 * What follows Export: Forkcast's report steps for the PDF (making it, then the preview with Save, Share and Print), and
 * Android's share sheet for the text. Notices show in the preview while it's open, else on [snackbar].
 */
@Composable
fun ShoppingExportOutput(viewModel: ShoppingExportViewModel, snackbar: SnackbarHostState) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val previewSnackbar = remember { SnackbarHostState() }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.PDF.mimeType)) { viewModel.saveTo(it) }
    val shareTitle = stringResource(R.string.shopping_export_share_title)
    val printJob = stringResource(R.string.shopping_export_print_job)
    LaunchedEffect(state.notice) {
        val n = state.notice ?: return@LaunchedEffect
        viewModel.noticeShown()
        (if (state.step is ExportStep.Ready) previewSnackbar else snackbar).showSnackbar(resources.getString(n))
    }
    LaunchedEffect(state.text) {
        val text = state.text ?: return@LaunchedEffect
        viewModel.textHandedOver()
        ExportOutput.shareText(context, text.text, text.subject, shareTitle)
    }
    when (val step = state.step) {
        ExportStep.Working -> ExportWorkingDialog(onCancel = viewModel::cancel)
        is ExportStep.Ready -> ExportPreview(
            ready = step,
            snackbar = previewSnackbar,
            onSave = { save.launch(step.name) },
            onShare = { ExportOutput.share(context, step.file, ExportFormat.PDF, shareTitle) },
            onPrint = { context.findActivity()?.let { ExportOutput.print(it, step.file, printJob, step.paper) } },
            onClose = viewModel::close,
        )
        null -> Unit
    }
}

/** Forkcast's `ReportWorkingDialog`, with no progress to show: a list is made in a moment. */
@Composable
private fun ExportWorkingDialog(onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.shopping_export_working)) },
        text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}
