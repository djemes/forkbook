package app.forkbook.ui.recipe

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.Origin
import app.forkbook.core.model.SourcePlatform
import coil3.compose.AsyncImage
import java.io.File

/** The text of a recipe's origin badge (LIB-3). */
@Composable
fun originLabel(origin: Origin, platform: SourcePlatform?, parentTitle: String? = null): String =
    originText(LocalResources.current, origin, platform, parentTitle)

/** [originLabel] outside a screen, for a recipe's PDF (IMP-15). */
fun originText(res: Resources, origin: Origin, platform: SourcePlatform?, parentTitle: String? = null): String = when (origin) {
    Origin.MANUAL -> res.getString(R.string.origin_mine)
    Origin.IMPORTED_WEB -> res.getString(R.string.origin_web)
    Origin.IMPORTED_SOCIAL -> socialText(res, platform)
    Origin.IMPORTED_COOKBOOK -> res.getString(R.string.origin_cookbook)
    Origin.AI_GENERATED -> res.getString(R.string.origin_ai)
    Origin.AI_ADAPTED -> parentTitle?.let { res.getString(R.string.origin_ai_adapted_from, it) } ?: res.getString(R.string.origin_ai_adapted)
    Origin.SHARED -> res.getString(R.string.origin_shared)
    Origin.AI_CONVERTED -> res.getString(R.string.origin_ai_converted)
}

private fun socialText(res: Resources, platform: SourcePlatform?): String = when (platform) {
    SourcePlatform.INSTAGRAM -> res.getString(R.string.origin_social_named, res.getString(R.string.platform_instagram))
    SourcePlatform.TIKTOK -> res.getString(R.string.origin_social_named, res.getString(R.string.platform_tiktok))
    SourcePlatform.YOUTUBE -> res.getString(R.string.origin_social_named, res.getString(R.string.platform_youtube))
    else -> res.getString(R.string.origin_social)
}

/** A small, consistent badge: where this recipe came from (UX principle 2). The system sets it; it's never edited. */
@Composable
fun OriginBadge(origin: Origin, platform: SourcePlatform?, modifier: Modifier = Modifier, parentTitle: String? = null) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier,
    ) {
        Text(
            text = originLabel(origin, platform, parentTitle),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/**
 * The origin on the Library's rows and cards (8.7): Forkcast's source badge (`EntryViews.kt`, `SourceBadge`), small
 * grey text in a thin outline on the screen's own background, so a list of them stays quiet. The recipe page keeps
 * [OriginBadge].
 */
@Composable
fun OriginTag(origin: Origin, platform: SourcePlatform?, modifier: Modifier = Modifier) {
    Text(
        text = originLabel(origin, platform, null),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** Cookbook imports are personal (LIB-7): shown quietly, never as a warning. */
@Composable
fun PersonalMarker(modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = modifier) {
        Icon(
            painterResource(R.drawable.ic_lock),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
        Text(
            stringResource(R.string.recipe_personal_only),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * A recipe's cover, decoded at the size it's shown (NFR-3), or a quiet placeholder with the book icon.
 * [path] is relative to the app's files folder.
 */
@Composable
fun CoverImage(path: String?, modifier: Modifier = Modifier, corner: Dp = 12.dp, iconSize: Dp = 32.dp) {
    val shape = RoundedCornerShape(corner)
    if (path == null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            Icon(
                painterResource(R.drawable.ic_recipe),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(iconSize),
            )
        }
    } else {
        val context = LocalContext.current
        AsyncImage(
            model = File(context.filesDir, path),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
    }
}

/** "The Weeknight Kitchen, page 12", or "pages 6–7" for a recipe that runs onto the next page. */
@Composable
fun cookbookSource(title: String, page: String?): String = cookbookSourceText(LocalResources.current, title, page)

/** [cookbookSource] outside a screen, for a recipe's PDF (IMP-15). */
fun cookbookSourceText(res: Resources, title: String, page: String?): String = when {
    page == null -> title
    page.contains('–') -> res.getString(R.string.recipe_source_cookbook_pages, title, page)
    else -> res.getString(R.string.recipe_source_cookbook_page, title, page)
}
