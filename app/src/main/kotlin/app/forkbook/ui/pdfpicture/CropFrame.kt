package app.forkbook.ui.pdfpicture

import app.forkbook.core.importer.PageBox
import kotlin.math.hypot

/** What a drag on the crop frame moves: one corner, or the whole frame. */
enum class CropHandle { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, MOVE }

/** The crop frame's rules, in fractions of the page: what a touch grabs and where a drag leaves the frame. */
object CropFrame {
    /** The smallest frame, a share of the page's width and height. */
    const val MIN_SIZE = 0.05f

    /**
     * What a touch at ([x], [y]) grabs, in fractions of the page, with [reachX] and [reachY] how far from a corner
     * still grabs it: the nearest corner within reach, else the frame when it's inside, else nothing.
     */
    fun handleAt(box: PageBox, x: Float, y: Float, reachX: Float, reachY: Float): CropHandle? {
        val corners = listOf(
            CropHandle.TOP_LEFT to (box.left to box.top),
            CropHandle.TOP_RIGHT to (box.right to box.top),
            CropHandle.BOTTOM_LEFT to (box.left to box.bottom),
            CropHandle.BOTTOM_RIGHT to (box.right to box.bottom),
        )
        val (nearest, distance) = corners
            .map { (handle, corner) -> handle to hypot((x - corner.first) / reachX, (y - corner.second) / reachY) }
            .minBy { it.second }
        return when {
            distance <= 1f -> nearest
            x in box.left..box.right && y in box.top..box.bottom -> CropHandle.MOVE
            else -> null
        }
    }

    /** [box] after [handle] moves by [dx], [dy]: kept on the page and never smaller than [MIN_SIZE]. */
    fun drag(box: PageBox, handle: CropHandle, dx: Float, dy: Float): PageBox = when (handle) {
        CropHandle.MOVE -> {
            val moveX = dx.coerceIn(-box.left, 1f - box.right)
            val moveY = dy.coerceIn(-box.top, 1f - box.bottom)
            PageBox(box.left + moveX, box.top + moveY, box.right + moveX, box.bottom + moveY)
        }
        CropHandle.TOP_LEFT -> box.copy(left = (box.left + dx).coerceIn(0f, box.right - MIN_SIZE), top = (box.top + dy).coerceIn(0f, box.bottom - MIN_SIZE))
        CropHandle.TOP_RIGHT -> box.copy(right = (box.right + dx).coerceIn(box.left + MIN_SIZE, 1f), top = (box.top + dy).coerceIn(0f, box.bottom - MIN_SIZE))
        CropHandle.BOTTOM_LEFT -> box.copy(left = (box.left + dx).coerceIn(0f, box.right - MIN_SIZE), bottom = (box.bottom + dy).coerceIn(box.top + MIN_SIZE, 1f))
        CropHandle.BOTTOM_RIGHT -> box.copy(right = (box.right + dx).coerceIn(box.left + MIN_SIZE, 1f), bottom = (box.bottom + dy).coerceIn(box.top + MIN_SIZE, 1f))
    }
}
