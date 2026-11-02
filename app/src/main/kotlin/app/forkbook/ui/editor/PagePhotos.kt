package app.forkbook.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.forkbook.R
import coil3.compose.AsyncImage
import java.io.File

// Forkcast's PhotoHeader and PhotoViewer (ui/photo/ReviewScreen.kt, planning/FORKCAST_SYNC.md), for page photos.

/**
 * The page photos at the top of the review (IMP-8): the first full width at a fixed 4:3, as Forkcast shows a meal
 * photo, and the rest as equal tiles below. Tap any one to see it whole.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PagePhotos(files: List<File>, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        AsyncImage(
            model = files.first(),
            contentDescription = stringResource(R.string.review_photo, 1),
            contentScale = ContentScale.Crop,
            // A page is read from the top: its title and first lines stay in the crop (Forkcast centers a meal).
            alignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(FIRST_RATIO)
                .clip(RoundedCornerShape(20.dp))
                .clickable(onClickLabel = stringResource(R.string.review_photo_open)) { open = 0 },
        )
        if (files.size > 1) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                files.drop(1).forEachIndexed { i, file ->
                    AsyncImage(
                        model = file,
                        contentDescription = stringResource(R.string.review_photo, i + 2),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClickLabel = stringResource(R.string.review_photo_open)) { open = i + 1 },
                    )
                }
            }
        }
    }
    open?.let { i -> files.getOrNull(i)?.let { PhotoViewer(it, i + 1, onClose = { open = null }) } }
}

/**
 * A photo shown whole on black, edge to edge, with a close button. Pinch to zoom, since a page's small print is what
 * gets checked (Forkcast's viewer only fits the photo).
 */
@Composable
private fun PhotoViewer(file: File, number: Int, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        val zoom = rememberTransformableState { change, pan, _ ->
            scale = (scale * change).coerceIn(1f, MAX_ZOOM)
            offset = if (scale == 1f) Offset.Zero else offset + pan
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AsyncImage(
                model = file,
                contentDescription = stringResource(R.string.review_photo, number),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .transformable(zoom)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
            IconButton(
                onClick = onClose,
                colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = SCRIM_ALPHA), contentColor = Color.White),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(8.dp),
            ) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.review_photo_close)) }
        }
    }
}

private const val FIRST_RATIO = 4f / 3f
private const val MAX_ZOOM = 5f
private const val SCRIM_ALPHA = 0.55f
