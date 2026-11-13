package app.forkbook.ui.share

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

/** Forkbook's light colors (ui/theme/Color.kt): a printed page is always light. For every PDF the app writes. */
internal object PdfColors {
    val TOMATO = Color.rgb(0xB9, 0x36, 0x22)
    val INK = Color.rgb(0x14, 0x20, 0x1B)
    val MUTED = Color.rgb(0x5E, 0x6B, 0x65)
    val PORCELAIN = Color.rgb(0xF3, 0xF6, 0xF4)
    val RULE = Color.rgb(0xD8, 0xDE, 0xDB)
}

// Drawing helpers for every PDF page the app writes: recipes and the shopping list.

private const val LINE_SPACING = 1.18f

/** Lays [value] out in [w] at ([x], [y]), drawing it when there's a [canvas]; returns its height. */
internal fun text(canvas: Canvas?, value: String, paint: TextPaint, x: Float, y: Float, w: Float, spacing: Float = LINE_SPACING): Float {
    val layout = layout(value, paint, w.toInt().coerceAtLeast(1), spacing)
    canvas?.let { place(it, layout, x, y) }
    return layout.height.toFloat()
}

internal fun place(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
    canvas.save()
    canvas.translate(x, y)
    layout.draw(canvas)
    canvas.restore()
}

internal fun layout(value: String, paint: TextPaint, width: Int, spacing: Float = LINE_SPACING): StaticLayout =
    StaticLayout.Builder.obtain(value, 0, value.length, paint, width.coerceAtLeast(1))
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(0f, spacing)
        .setIncludePad(false)
        .build()

internal fun paint(size: Float, color: Int, bold: Boolean = false, italic: Boolean = false, tracking: Float = 0f) =
    TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        letterSpacing = tracking
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        typeface = Typeface.create(Typeface.SANS_SERIF, style)
    }

internal fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.color = color
    style = Paint.Style.FILL
}

internal fun stroke(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.color = color
    style = Paint.Style.STROKE
    strokeWidth = 0.8f
}
