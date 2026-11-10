package app.forkbook.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.importer.VideoCheck
import app.forkbook.core.importer.VideoHost
import app.forkbook.core.importer.VideoLinks
import app.forkbook.ui.video.VIDEO_RATIO
import app.forkbook.ui.video.VideoUi
import app.forkbook.ui.video.sourceName
import coil3.compose.AsyncImage

/**
 * "Video link" (Phase 8.15), on the editor and on review: where the link plays, or why it isn't one, and a preview of
 * the video's picture once it's a YouTube or Vimeo link and previews are on. ✕ removes it; typing another changes it.
 * A link half typed isn't called wrong until the field is left or Save is tapped.
 */
@Composable
@Suppress("LongParameterList") // The field, its preview, and Find video.
internal fun VideoField(
    text: String,
    video: VideoUi?,
    showErrors: Boolean,
    onChange: (String) -> Unit,
    finding: Boolean = false,
    onFind: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val check = VideoLinks.check(text)
    val invalid = check == VideoCheck.Invalid && (showErrors || !focused)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = onChange,
            label = { Text(stringResource(R.string.editor_video)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_videocam), contentDescription = null) },
            trailingIcon = if (text.isNotEmpty()) {
                {
                    IconButton(onClick = { onChange("") }) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.editor_video_remove))
                    }
                }
            } else {
                null
            },
            supportingText = { Text(videoLine(check, invalid)) },
            isError = invalid,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        )
        // Only for a recipe with a source page: that page read again, for this recipe alone (owner, 2026-11-10).
        onFind?.let { find ->
            TextButton(onClick = find, enabled = !finding, modifier = Modifier.heightIn(min = 48.dp)) {
                if (finding) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Icon(painterResource(R.drawable.ic_search), contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Text(stringResource(if (finding) R.string.editor_video_finding else R.string.editor_video_find), modifier = Modifier.padding(start = 8.dp))
            }
        }
        val thumbnail = video?.takeIf { it.previews && check is VideoCheck.Ok && check.link.url == it.link.url }?.preview?.thumbnail
        if (thumbnail != null) {
            AsyncImage(
                model = thumbnail,
                contentDescription = stringResource(R.string.editor_video_preview),
                contentScale = ContentScale.Crop,
                modifier = Modifier.widthIn(max = PREVIEW_WIDTH).fillMaxWidth().aspectRatio(VIDEO_RATIO).clip(RoundedCornerShape(12.dp)),
            )
        }
    }
}

@Composable
private fun videoLine(check: VideoCheck, invalid: Boolean): String = when {
    invalid -> stringResource(R.string.editor_video_invalid)
    check !is VideoCheck.Ok -> stringResource(R.string.editor_video_hint)
    check.link.playsInApp -> stringResource(R.string.editor_video_plays, sourceName(check.link))
    check.link.host == VideoHost.WEB -> stringResource(R.string.editor_video_opens_browser)
    else -> stringResource(R.string.editor_video_opens, sourceName(check.link))
}

private val PREVIEW_WIDTH = 240.dp
