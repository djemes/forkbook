package app.forkbook.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.units.ServingScale
import app.forkbook.ui.format.Formats
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

private val INSET = 24.dp
private val THUMB = 12.dp

/**
 * How many servings (Phase 4.6), on the recipe page and in cooking mode: Forkcast's portion slider
 * (`ui/common/PortionSlider.kt`) with whole servings for stops ([ServingScale]). The recipe's own number sits in the
 * middle, fewer to the left and more to the right, with a tick at every stop and the first, the recipe's and the last
 * number as labels (tap one to jump there). The value rides in a balloon under the thumb. Double-tap goes back to the
 * recipe's number; a haptic tick marks each stop. The fill runs from the recipe's number to the thumb in the brand
 * color either way: more or less isn't good or bad. Custom… (beside the headline) takes any number. TalkBack hears
 * "Servings, 6 servings" and can step with the usual adjust gestures.
 */
@Composable
fun ServingsSlider(servings: Double, written: Double, onChange: (Double) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val locale = LocalConfiguration.current.locales[0]
    val scale = remember(written) { ServingScale(written) }
    val current by rememberUpdatedState(servings)
    val change by rememberUpdatedState(onChange)
    val pick = { s: Double ->
        if (abs(s - current) > 1e-6) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            change(s)
        }
    }
    var custom by rememberSaveable { mutableStateOf(false) }
    val amount = servingsText(servings, locale)
    val multiplier = multiplierLabel(servings / written, locale)
    val headline = if (abs(servings - written) < 1e-6 || multiplier == null) amount else stringResource(R.string.servings_headline_scaled, amount, multiplier)
    val sliderName = stringResource(R.string.servings_slider_label)
    val resetName = stringResource(R.string.servings_reset)
    val customName = stringResource(R.string.servings_custom_label)
    val snap = scale.indexOf(servings)
    val position = scale.positionOf(servings).toFloat()
    val brand = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.outlineVariant
    val tick = MaterialTheme.colorScheme.onSurfaceVariant
    val onBrand = MaterialTheme.colorScheme.surface

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // Headline on the left, Custom… on the right, as in Forkcast: the headline wraps and both keep the first
        // line's baseline, so the button stays on the top row at 200 % font. TalkBack reads the slider instead.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                headline,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .weight(1f)
                    .alignByBaseline()
                    .semantics { hideFromAccessibility() },
            )
            TextButton(
                onClick = { custom = true },
                modifier = Modifier
                    .alignByBaseline()
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = customName },
            ) { Text(stringResource(R.string.servings_custom)) }
        }
        // The first, the recipe's and the last number, enough to show what each way does: tap one to jump there.
        val labelled = listOf(0, scale.one, scale.snaps.lastIndex).distinct()
        AtFractions(
            fractions = labelled.map { scale.position(it).toFloat() },
            inset = INSET,
            modifier = Modifier.fillMaxWidth(),
        ) {
            labelled.forEach { i ->
                val s = scale.snaps[i]
                val jump = stringResource(R.string.servings_jump, servingsText(s, locale))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(onClickLabel = jump) { pick(s) }
                        .semantics { contentDescription = jump },
                ) { Text(Formats.number(s, locale), style = MaterialTheme.typography.labelLarge, color = tick) }
            }
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .pointerInput(scale) {
                    val inset = INSET.toPx()
                    fun at(x: Float) = scale.snaps[scale.nearestIndex(((x - inset) / (size.width - 2 * inset)).toDouble())]
                    detectTapGestures(onDoubleTap = { pick(written) }, onTap = { o -> pick(at(o.x)) })
                }
                .pointerInput(scale) {
                    val inset = INSET.toPx()
                    detectHorizontalDragGestures { c, _ ->
                        c.consume()
                        pick(scale.snaps[scale.nearestIndex(((c.position.x - inset) / (size.width - 2 * inset)).toDouble())])
                    }
                }
                .semantics {
                    contentDescription = sliderName
                    stateDescription = amount
                    val at = snap ?: scale.nearestIndex(position.toDouble())
                    progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..scale.snaps.lastIndex.toFloat(), (scale.snaps.size - 2).coerceAtLeast(0))
                    setProgress { v ->
                        val target = v.roundToInt().coerceIn(scale.snaps.indices)
                        pick(if (target == at && snap == null) scale.step(current, v > at) else scale.snaps[target])
                        true
                    }
                    customActions = listOf(CustomAccessibilityAction(resetName) { pick(written); true })
                },
        ) {
            val inset = INSET.toPx()
            val w = size.width - 2 * inset
            val y = size.height / 2
            fun x(fraction: Double) = inset + w * fraction.toFloat()
            val middle = x(scale.position(scale.one))
            drawLine(track, Offset(inset, y), Offset(inset + w, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            drawLine(brand, Offset(middle, y), Offset(x(position.toDouble()), y), strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
            scale.snaps.indices.forEach { i ->
                val tx = x(scale.position(i))
                val filled = (tx - middle) * (x(position.toDouble()) - tx) >= 0
                drawLine(if (filled) onBrand else tick, Offset(tx, y - 5.dp.toPx()), Offset(tx, y + 5.dp.toPx()), strokeWidth = 2.dp.toPx())
            }
            val thumbX = x(position.toDouble())
            drawCircle(brand, THUMB.toPx(), Offset(thumbX, y))
            drawCircle(onBrand, THUMB.toPx() - 3.dp.toPx(), Offset(thumbX, y))
            drawCircle(brand, THUMB.toPx() - 6.dp.toPx(), Offset(thumbX, y))
        }
        ValueBalloon(Formats.number(servings, locale), position, Modifier.semantics { hideFromAccessibility() })
    }
    if (custom) {
        CustomServingsDialog(servings, locale, onDismiss = { custom = false }) { s ->
            custom = false
            pick(s)
        }
    }
}

/** "6 servings", "1 serving", "2,5 porções", with a narrow no-break space so the number and word never split. */
@Composable
fun servingsText(servings: Double, locale: Locale): String =
    pluralStringResource(R.plurals.recipe_servings, Formats.pluralCount(servings), Formats.number(servings, locale)).replace(' ', ' ')

/** The value under the thumb: a rounded rectangle in the surface color with an outline, its pointer up to the thumb. */
@Composable
private fun ValueBalloon(text: String, position: Float, modifier: Modifier = Modifier) {
    val surface = MaterialTheme.colorScheme.surface
    val outline = MaterialTheme.colorScheme.outline
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            Canvas(Modifier.size(width = 16.dp, height = 8.dp)) {
                val tip = Path().apply {
                    moveTo(0f, size.height)
                    lineTo(size.width / 2, 0f)
                    lineTo(size.width, size.height)
                    close()
                }
                drawPath(tip, surface)
                val edge = Path().apply {
                    moveTo(0f, size.height)
                    lineTo(size.width / 2, 0f)
                    lineTo(size.width, size.height)
                }
                drawPath(edge, outline, style = Stroke(1.dp.toPx()))
            }
            Box(
                Modifier
                    .widthIn(min = 56.dp)
                    .background(surface, RoundedCornerShape(10.dp))
                    .border(BorderStroke(1.dp, outline), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) { Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold) }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val tip = measurables[0].measure(loose)
        val box = measurables[1].measure(loose)
        val inset = INSET.roundToPx()
        val width = constraints.maxWidth
        val thumbX = inset + ((width - 2 * inset) * position).roundToInt()
        val overlap = 1.dp.roundToPx()
        layout(width, tip.height + box.height - overlap) {
            box.place((thumbX - box.width / 2).coerceIn(0, (width - box.width).coerceAtLeast(0)), tip.height - overlap)
            // Drawn after the box so the pointer covers the box's top edge where they meet.
            tip.place(thumbX - tip.width / 2, 0)
        }
    }
}

/** Children centered at fractions of the track (between the insets), each kept inside the row. */
@Composable
private fun AtFractions(fractions: List<Float>, inset: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val width = constraints.maxWidth
        val start = inset.roundToPx()
        layout(width, placeables.maxOfOrNull { it.height } ?: 0) {
            placeables.forEachIndexed { i, p ->
                val center = start + ((width - 2 * start) * fractions[i]).roundToInt()
                p.place((center - p.width / 2).coerceIn(0, (width - p.width).coerceAtLeast(0)), 0)
            }
        }
    }
}

@Composable
private fun CustomServingsDialog(servings: Double, locale: Locale, onDismiss: () -> Unit, onPick: (Double) -> Unit) {
    var text by rememberSaveable { mutableStateOf(Formats.editable(servings, locale)) }
    val value = Formats.parseNumber(text, locale)?.takeIf { it in ServingScale.MIN..ServingScale.MAX }
    val label = stringResource(R.string.servings_slider_label)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.servings_custom_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { t -> text = t.filter { it.isDigit() || it == '.' || it == ',' }.take(MAX_TYPED) },
                label = { Text(label) },
                supportingText = {
                    Text(
                        if (value == null && text.isNotBlank()) {
                            stringResource(R.string.servings_custom_range, Formats.number(ServingScale.MIN, locale), Formats.number(ServingScale.MAX, locale))
                        } else {
                            stringResource(R.string.servings_custom_hint)
                        },
                    )
                },
                singleLine = true,
                isError = value == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.semantics { contentDescription = label },
            )
        },
        confirmButton = {
            TextButton(onClick = { value?.let { onPick(ServingScale.custom(it)) } }, enabled = value != null) { Text(stringResource(R.string.servings_custom_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val MAX_TYPED = 6
private const val FRACTION_TOLERANCE = 0.01
private val VULGAR = listOf(1 to 2, 1 to 3, 2 to 3, 1 to 4, 3 to 4)
private val VULGAR_SIGN = mapOf((1 to 2) to "½", (1 to 3) to "⅓", (2 to 3) to "⅔", (1 to 4) to "¼", (3 to 4) to "¾")

/**
 * How much of the recipe [factor] is, as a cook would say it: "2×", "1½×", "⅓×". Null when it isn't a whole number,
 * a half, a third or a quarter, so the headline doesn't show "0.17×".
 */
fun multiplierLabel(factor: Double, locale: Locale): String? {
    if (!factor.isFinite() || factor <= 0) return null
    val whole = floor(factor + FRACTION_TOLERANCE)
    val rest = factor - whole
    val wholeText = if (whole > 0) Formats.number(whole, locale) else ""
    if (abs(rest) < FRACTION_TOLERANCE) return "$wholeText×"
    val fraction = VULGAR.firstOrNull { (n, d) -> abs(rest - n.toDouble() / d) < FRACTION_TOLERANCE } ?: return null
    return wholeText + VULGAR_SIGN.getValue(fraction) + "×"
}
