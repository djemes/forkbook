package app.forkbook.ui.pdfpicture

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.importer.PageBox
import app.forkbook.core.importer.PagePicture
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.help.LocalHelp
import app.forkbook.ui.help.showError
import app.forkbook.ui.settings.MAX_FORM_WIDTH
import coil3.compose.AsyncImage

data class PdfPictureActions(
    val onBack: () -> Unit = {},
    val onUse: (Int, PagePicture) -> Unit = { _, _ -> },
    val onCrop: (Int) -> Unit = {},
    val onEarlier: () -> Unit = {},
    val onLater: () -> Unit = {},
    val onMoveCrop: (PageBox) -> Unit = {},
    val onCloseCrop: () -> Unit = {},
    val onUseCrop: () -> Unit = {},
)

/** Review's From the PDF (Phase 8.11): [onChosen] gets the stored cover's path. */
@Composable
fun PdfPictureRoute(source: String, page: Int, onBack: () -> Unit, onChosen: (String) -> Unit) {
    val viewModel = hiltViewModel<PdfPictureViewModel, PdfPictureViewModel.Factory>(key = "$source/$page") { it.create(source, page) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val openHelp = LocalHelp.current
    val chosen by rememberUpdatedState(onChosen)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is PdfPictureEvent.Chosen -> chosen(event.coverPath)
                PdfPictureEvent.Failed -> snackbar.showError(resources.getString(R.string.pdf_picture_failed), resources.getString(R.string.help_link)) {
                    openHelp(HelpEntry.IMPORT_PDF_PICTURES)
                }
            }
        }
    }
    BackHandler(enabled = state.crop != null, onBack = viewModel::closeCrop)
    PdfPictureScreen(
        state,
        PdfPictureActions(
            onBack = onBack,
            onUse = viewModel::use,
            onCrop = viewModel::openCrop,
            onEarlier = viewModel::earlier,
            onLater = viewModel::later,
            onMoveCrop = viewModel::moveCrop,
            onCloseCrop = viewModel::closeCrop,
            onUseCrop = viewModel::useCrop,
        ),
        snackbar,
    )
}

/**
 * Laid out like the checklist and Forkcast's form pages: back arrow, the list, and one full-width button at the bottom
 * when there's something to confirm (a crop). Each page has its heading, its pictures as tiles to tap, and Crop from
 * the page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfPictureScreen(state: PdfPictureState, actions: PdfPictureActions, snackbar: SnackbarHostState = remember { SnackbarHostState() }) {
    val crop = state.crop
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (crop != null) stringResource(R.string.pdf_crop_title, crop.number) else stringResource(R.string.pdf_picture_title)) },
                navigationIcon = {
                    IconButton(onClick = if (crop != null) actions.onCloseCrop else actions.onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (crop != null) {
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), contentAlignment = Alignment.Center) {
                    Button(
                        onClick = actions.onUseCrop,
                        enabled = !state.working,
                        modifier = Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxWidth().heightIn(min = 56.dp),
                    ) { Text(stringResource(R.string.pdf_crop_use)) }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            when {
                !state.loaded -> CircularProgressIndicator(Modifier.padding(32.dp))
                state.gone -> Gone()
                crop != null -> CropView(crop, actions.onMoveCrop)
                else -> Pages(state, actions)
            }
            if (state.working) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
    }
}

@Composable
private fun Gone() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxWidth().padding(16.dp)) {
        Text(stringResource(R.string.pdf_picture_gone), style = MaterialTheme.typography.bodyLarge)
        HelpLink(HelpEntry.IMPORT_PDF_PICTURES)
    }
}

@Composable
private fun Pages(state: PdfPictureState, actions: PdfPictureActions) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxSize(),
    ) {
        item(key = "intro") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.pdf_picture_intro), style = MaterialTheme.typography.bodyLarge)
                HelpLink(HelpEntry.IMPORT_PDF_PICTURES)
            }
        }
        if (state.canGoEarlier) {
            item(key = "earlier") {
                TextButton(onClick = actions.onEarlier, enabled = !state.working, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.pdf_picture_earlier)) }
            }
        }
        items(state.pages, key = { it.number }) { page -> PageSection(page, enabled = !state.working, actions) }
        if (state.canGoLater) {
            item(key = "later") {
                TextButton(onClick = actions.onLater, enabled = !state.working, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.pdf_picture_later)) }
            }
        }
    }
}

/** A page's heading, then the page itself and its pictures as tiles of one height: tap a picture to use it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageSection(page: PickerPage, enabled: Boolean, actions: PdfPictureActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.pdf_picture_page, page.number), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        if (!page.ready) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
            return@Column
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            page.image?.let { image ->
                // The page itself, to see which recipe it is; tapping it crops from it.
                AsyncImage(
                    model = image,
                    contentDescription = stringResource(R.string.pdf_picture_page, page.number),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .height(TILE)
                        .aspectRatio(PAGE_RATIO)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = enabled, onClickLabel = stringResource(R.string.pdf_picture_crop)) { actions.onCrop(page.number) },
                )
            }
            page.pictures.forEachIndexed { i, tile ->
                val p = tile.picture
                AsyncImage(
                    model = tile.thumb,
                    contentDescription = stringResource(R.string.pdf_picture_item, i + 1, page.number),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .height(TILE)
                        .aspectRatio((p.pixelWidth.toFloat() / p.pixelHeight).coerceIn(MIN_RATIO, MAX_RATIO))
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = enabled, onClickLabel = stringResource(R.string.pdf_picture_use)) { actions.onUse(page.number, p) },
                )
            }
        }
        if (page.pictures.isEmpty()) {
            Text(stringResource(R.string.pdf_picture_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = { actions.onCrop(page.number) }, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.pdf_picture_crop)) }
    }
}

/**
 * The page drawn large with a frame over it: drag a corner to size it, or inside it to move it. Outside the frame is
 * dimmed, as in the system's own photo crop.
 */
@Composable
private fun CropView(crop: CropPage, onMove: (PageBox) -> Unit) {
    val box by rememberUpdatedState(crop.box)
    val move by rememberUpdatedState(onMove)
    val reach = with(LocalDensity.current) { HANDLE_REACH.toPx() }
    val area = stringResource(R.string.pdf_crop_area)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            stringResource(R.string.pdf_crop_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxWidth().padding(bottom = 12.dp),
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(bottom = 16.dp), contentAlignment = Alignment.Center) {
            val ratio = crop.width.toFloat() / crop.height
            val fitsWidth = maxWidth / maxHeight < ratio
            val fit = if (fitsWidth) Modifier.fillMaxWidth().aspectRatio(ratio) else Modifier.fillMaxSize().aspectRatio(ratio, matchHeightConstraintsFirst = true)
            Box(fit) {
                AsyncImage(model = crop.image, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .semantics { contentDescription = area }
                        .pointerInput(Unit) {
                            var handle: CropHandle? = null
                            detectDragGestures(
                                onDragStart = { at ->
                                    handle = CropFrame.handleAt(box, at.x / size.width, at.y / size.height, reach / size.width, reach / size.height)
                                },
                                onDragEnd = { handle = null },
                                onDragCancel = { handle = null },
                            ) { change, drag ->
                                val grabbed = handle ?: return@detectDragGestures
                                change.consume()
                                move(CropFrame.drag(box, grabbed, drag.x / size.width, drag.y / size.height))
                            }
                        },
                ) {
                    val l = box.left * size.width
                    val t = box.top * size.height
                    val r = box.right * size.width
                    val b = box.bottom * size.height
                    val dim = Color.Black.copy(alpha = DIM_ALPHA)
                    drawRect(dim, Offset.Zero, Size(size.width, t))
                    drawRect(dim, Offset(0f, b), Size(size.width, size.height - b))
                    drawRect(dim, Offset(0f, t), Size(l, b - t))
                    drawRect(dim, Offset(r, t), Size(size.width - r, b - t))
                    drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(FRAME_WIDTH.toPx()))
                    for (corner in listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b))) {
                        drawCircle(Color.White, HANDLE_RADIUS.toPx(), corner)
                    }
                }
            }
        }
    }
}

private val TILE = 120.dp

/** A page is about A4 upright; its drawing fits inside. */
private const val PAGE_RATIO = 0.71f
private const val MIN_RATIO = 0.5f
private const val MAX_RATIO = 2f
private const val DIM_ALPHA = 0.5f
private val FRAME_WIDTH = 2.dp
private val HANDLE_RADIUS = 8.dp

/** How far from a corner a touch still grabs it: half a 48 dp target. */
private val HANDLE_REACH = 24.dp
