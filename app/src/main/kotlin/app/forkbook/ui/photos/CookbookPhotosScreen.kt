package app.forkbook.ui.photos

import android.net.Uri
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.ui.common.keyboardAware
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.imports.count
import app.forkbook.ui.settings.MAX_FORM_WIDTH
import coil3.compose.AsyncImage
import java.io.File
import java.util.UUID

// Forkcast's ui/photo/PhotoMealScreen.kt (planning/FORKCAST_SYNC.md): the same camera, bar and details step, for
// cookbook pages. Photos are read on the phone, so there's no AI gate before the camera (owner, 2026-11-02).

@Composable
fun CookbookPhotosRoute(onBack: () -> Unit, onQueued: () -> Unit, viewModel: CookbookPhotosViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { if (it == CookbookPhotosEffect.Queued) onQueued() }
    }
    CookbookPhotosScreen(state, viewModel::onEvent, onBack)
}

@Composable
fun CookbookPhotosScreen(state: CookbookPhotosUiState, onEvent: (CookbookPhotosEvent) -> Unit, onBack: () -> Unit) {
    val pickOne = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onEvent(CookbookPhotosEvent.AddPhotos(listOf(uri)))
    }
    val pickMany = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(CookbookPhotosUiState.MAX_PHOTOS)) { uris ->
        if (uris.isNotEmpty()) onEvent(CookbookPhotosEvent.AddPhotos(uris))
    }
    val openGallery = {
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        if (CookbookPhotosUiState.MAX_PHOTOS - state.photos.size >= 2) pickMany.launch(request) else pickOne.launch(request)
    }
    when (state.step) {
        PhotoStep.CAPTURE -> CaptureStep(state, onEvent, onBack, openGallery)
        PhotoStep.DETAILS -> {
            BackHandler { onEvent(CookbookPhotosEvent.BackToCamera) }
            DetailsStep(state, onEvent, onBack = { onEvent(CookbookPhotosEvent.BackToCamera) })
        }
    }
}

@Composable
private fun CaptureStep(state: CookbookPhotosUiState, onEvent: (CookbookPhotosEvent) -> Unit, onBack: () -> Unit, openGallery: () -> Unit) {
    val context = LocalContext.current
    // Stored at a 3,072 px long edge for text recognition (Cookbooks.PHOTO_EDGE), so capture near 12 MP rather than
    // the full sensor (up to 200 MP on recent phones): a quicker shutter and smaller files.
    val capture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(ResolutionStrategy(Size(CAPTURE_WIDTH, CAPTURE_HEIGHT), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                    .build(),
            )
            .build()
    }
    val (granted, request) = rememberCameraPermission()
    var busy by remember { mutableStateOf(false) }

    fun shoot() {
        if (busy || !state.canAddPhoto) return
        busy = true
        val dir = File(context.cacheDir, CAPTURE_DIR).apply { mkdirs() }
        val file = File(dir, "${UUID.randomUUID()}.jpg")
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    busy = false
                    onEvent(CookbookPhotosEvent.AddPhotos(listOf(Uri.fromFile(file))))
                }

                override fun onError(exception: ImageCaptureException) {
                    busy = false
                }
            },
        )
    }

    val gallery: @Composable () -> Unit = {
        // Tonal, not outlined: an outline nearly vanishes on the dark camera bar.
        FilledTonalIconButton(onClick = openGallery, enabled = state.canAddPhoto, modifier = Modifier.size(56.dp)) {
            Icon(painterResource(R.drawable.ic_photo_library), stringResource(R.string.photo_gallery))
        }
    }
    val shutter: @Composable () -> Unit = {
        FilledIconButton(
            onClick = ::shoot,
            enabled = granted && state.canAddPhoto && !busy,
            modifier = Modifier.size(SHUTTER),
            shape = CircleShape,
        ) { Icon(painterResource(R.drawable.ic_photo_camera), stringResource(R.string.photo_shutter), Modifier.size(32.dp)) }
    }
    val next: @Composable () -> Unit = {
        Button(onClick = { onEvent(CookbookPhotosEvent.Next) }, enabled = state.photos.isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.photo_next), maxLines = 1)
        }
    }
    // Forkcast's layout (its owner, 2026-10-25): a bar holding only the three buttons, and the thumbnails with their
    // count floating on a scrim over the preview's corner.
    val strip: @Composable (Modifier) -> Unit = { modifier ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = modifier
                .padding(8.dp)
                .background(SCRIM, RoundedCornerShape(16.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Thumbnails(state.photos, onRemove = { onEvent(CookbookPhotosEvent.RemovePhoto(it)) }, size = THUMB, max = THUMBS_OVER_PREVIEW)
            Text(
                stringResource(R.string.photo_count, count(state.photos.size), count(CookbookPhotosUiState.MAX_PHOTOS)),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
        }
    }
    val barColor = MaterialTheme.colorScheme.surfaceContainerLow

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        if (maxWidth > maxHeight) {
            // Landscape: the preview beside a slim bar on the right: Next at the top, the shutter centered, Gallery at
            // the bottom.
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    CameraPreview(granted, capture, request)
                    CameraTop(onBack, Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Start)))
                    strip(Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Start)))
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxHeight()
                        .background(barColor, RoundedCornerShape(topStart = BAR_RADIUS, bottomStart = BAR_RADIUS))
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical))
                        .padding(horizontal = BAR_SIDE, vertical = BAR_ENDS),
                ) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { next() }
                    shutter()
                    Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) { gallery() }
                }
            }
        } else {
            // Portrait: the same bar along the bottom, Gallery · shutter · Next in three equal zones, so the shutter
            // stays centered and full size at any font scale.
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    CameraPreview(granted, capture, request)
                    CameraTop(onBack, Modifier.statusBarsPadding())
                    strip(Modifier.align(Alignment.BottomStart))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(barColor, RoundedCornerShape(topStart = BAR_RADIUS, topEnd = BAR_RADIUS))
                        .navigationBarsPadding()
                        .padding(horizontal = BAR_ENDS, vertical = BAR_SIDE),
                ) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { gallery() }
                    shutter()
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { next() }
                }
            }
        }
    }
}

/** The camera image, or why it's missing and a button to allow it. */
@Composable
private fun BoxScope.CameraPreview(granted: Boolean, capture: ImageCapture, request: () -> Unit) {
    if (granted) {
        CameraViewfinder(capture, Modifier.fillMaxSize())
    } else {
        Column(Modifier.align(Alignment.Center).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.photo_camera_needed), color = Color.White, style = MaterialTheme.typography.bodyLarge)
            Button(onClick = request, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.photo_allow_camera)) }
            HelpLink(HelpEntry.CAMERA, color = Color.White)
        }
    }
}

/** Back on the left and the framing tip centered on the same row, always shown but quiet. */
@Composable
private fun CameraTop(onBack: () -> Unit, modifier: Modifier) {
    Box(modifier = modifier.fillMaxWidth().padding(8.dp)) {
        IconButton(
            onClick = onBack,
            colors = IconButtonDefaults.iconButtonColors(containerColor = SCRIM, contentColor = Color.White),
            modifier = Modifier.align(Alignment.CenterStart),
        ) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back)) }
        Text(
            stringResource(R.string.photo_framing_hint),
            color = Color.White.copy(alpha = TIP_ALPHA),
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.Center)
                // Clear of the back button on both sides, so it stays centered on the screen.
                .padding(horizontal = 56.dp)
                .widthIn(max = 320.dp)
                .background(TIP_SCRIM, RoundedCornerShape(PILL))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

/**
 * Photo thumbnails, all the same size and square-cropped. The remove control is a small badge on the corner (24 dp to
 * see, 48 dp to touch) so it never covers the photo. Over the preview only the last few show, so they never cover it.
 */
@Composable
private fun Thumbnails(photos: List<Uri>, onRemove: (Int) -> Unit, size: Dp, max: Int = Int.MAX_VALUE) {
    if (photos.isEmpty()) return
    val shown = photos.withIndex().toList().takeLast(max)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        shown.forEach { (i, uri) ->
            // Room above and right of the image for the badge's touch area.
            Box(Modifier.size(size + 20.dp)) {
                AsyncImage(
                    model = uri,
                    contentDescription = stringResource(R.string.review_photo, i + 1),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .size(size)
                        .clip(RoundedCornerShape(12.dp)),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { onRemove(i) },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(24.dp).background(MaterialTheme.colorScheme.inverseSurface, CircleShape),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_close),
                            stringResource(R.string.photo_remove, i + 1),
                            tint = MaterialTheme.colorScheme.inverseOnSurface,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Forkcast's details step: the photos, the cookbook's name (optional), and Read pages. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DetailsStep(state: CookbookPhotosUiState, onEvent: (CookbookPhotosEvent) -> Unit, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.photos_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).keyboardAware(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .widthIn(max = MAX_FORM_WIDTH)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                Thumbnails(state.photos, onRemove = { onEvent(CookbookPhotosEvent.RemovePhoto(it)) }, size = 88.dp)
                Text(stringResource(R.string.photos_intro), style = MaterialTheme.typography.bodyLarge)
                // Held here so fast typing never waits for the view model.
                var title by rememberSaveable { mutableStateOf(state.bookTitle) }
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        onEvent(CookbookPhotosEvent.SetBookTitle(it))
                    },
                    label = { Text(stringResource(R.string.book_name_label)) },
                    supportingText = { Text(stringResource(R.string.photos_book_supporting)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.recentBooks.isNotEmpty()) {
                    Text(stringResource(R.string.photos_your_books), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.recentBooks.forEach { book ->
                            val picked = book == title.trim()
                            FilterChip(
                                selected = picked,
                                onClick = {
                                    title = if (picked) "" else book
                                    onEvent(CookbookPhotosEvent.SetBookTitle(title))
                                },
                                label = { Text(book) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
                if (state.photoUnreadable) {
                    Text(
                        stringResource(R.string.photo_unreadable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    HelpLink(HelpEntry.IMPORT_PHOTOS)
                }
                Button(
                    onClick = { onEvent(CookbookPhotosEvent.Read) },
                    enabled = state.canRead,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) { Text(stringResource(R.string.photos_read)) }
            }
        }
    }
}

/** Lighter than [SCRIM]: the tip is there to glance at, not to read first. */
private val TIP_SCRIM = Color.Black.copy(alpha = 0.35f)
private const val TIP_ALPHA = 0.9f
private const val PILL = 50

/** Translucent black behind text and buttons over the camera image. */
private val SCRIM = Color.Black.copy(alpha = 0.55f)

/** Thumbnails over the preview: small, and only the last few, so they cover little of it. */
private val THUMB = 56.dp
private const val THUMBS_OVER_PREVIEW = 3

private val SHUTTER = 72.dp

/** The button bar, the same in both orientations: corner radius, padding across it and at its ends. */
private val BAR_RADIUS = 28.dp
private val BAR_SIDE = 12.dp
private val BAR_ENDS = 16.dp

private const val CAPTURE_WIDTH = 4032
private const val CAPTURE_HEIGHT = 3024
