package org.odclcslkrpb5k.drawing

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.util.Log
import android.view.View
import androidx.core.graphics.createBitmap
import org.odclcslkrpb5k.drawing.core.FloodFill
import org.odclcslkrpb5k.drawing.core.Op
import org.odclcslkrpb5k.drawing.core.Page
import org.odclcslkrpb5k.drawing.core.Pixels
import org.odclcslkrpb5k.drawing.core.StampData

/**
 * What she drew and stamped, in the order she did it, in one page-sized bitmap: a stroke drawn
 * after a stamp goes over it, and an eraser stroke rubs out strokes and stamps alike. Transparent
 * where nothing is drawn, so a coloring page's fills and a photo show through. The bucket on a page
 * with no coloring page floods this bitmap too, so a flood is one more mark: later strokes go over
 * it and the eraser takes it. A new mark is drawn into the bitmap once; the whole page is redrawn
 * only when the marks are replaced (load, undo). Each frame only copies the bitmap.
 */
class FinishedStrokesView(context: Context) : View(context) {
    private val marks = Marks()
    private val art = StampArt(context)
    private val page = createBitmap(Page.WIDTH.toInt(), Page.HEIGHT.toInt())
    private val pageCanvas = Canvas(page)
    private val scaled = Paint(Paint.FILTER_BITMAP_FLAG)

    /** The page's pixels while a flood is worked out; made at the first flood, then reused. */
    private val pixels by lazy { IntArray(WIDTH * HEIGHT) }

    /** Page-to-view transform, set by the drawing surface from its size. */
    val pageToView = Matrix()

    init {
        page.eraseColor(Color.TRANSPARENT)
    }

    /**
     * Draws one more stroke on top of the page, and its mirror image if it has one (an eraser cuts
     * instead).
     */
    fun add(op: Op.AddStroke) {
        for (data in op.drawn) marks.stroke(pageCanvas, data)
        invalidate()
    }

    /** Draws one more stamp on top of the page. */
    fun addStamp(stamp: StampData) {
        art.draw(pageCanvas, stamp)
        invalidate()
    }

    /**
     * Floods the page as it is now from the flood's point; false, with nothing drawn, when that
     * would change nothing (the area already is the color).
     */
    fun flood(op: Op.FloodFill): Boolean {
        val changed = pour(op)
        if (changed) invalidate()
        return changed
    }

    private fun pour(op: Op.FloodFill): Boolean {
        page.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
        val changed = FloodFill.fill(Pixels(pixels, WIDTH, HEIGHT), op.x, op.y, op.color) > 0
        if (changed) page.setPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
        return changed
    }

    /**
     * Replaces the page with these operations' strokes and stamps, in order; with
     * [withoutNewestStamp], a stamp that is the newest operation is left out (it is still selected,
     * and the stamps view draws it on top until it is let go).
     */
    fun show(ops: List<Op>, withoutNewestStamp: Boolean = false) {
        page.eraseColor(Color.TRANSPARENT)
        val drawn =
            if (withoutNewestStamp && ops.lastOrNull() is Op.AddStamp) ops.dropLast(1) else ops
        for (op in drawn) {
            when (op) {
                is Op.AddStroke -> for (data in op.drawn) marks.stroke(pageCanvas, data)
                is Op.AddStamp -> art.draw(pageCanvas, op.stamp)
                // Only floods that changed the page are kept, so one done again always changes it.
                is Op.FloodFill -> if (!pour(op)) Log.w(TAG, "a saved flood changed nothing")
                is Op.Fill -> Unit
            }
        }
        invalidate()
    }

    /** Draws the page, in page units, onto [canvas] (a thumbnail's). */
    fun drawPage(canvas: Canvas) {
        canvas.drawBitmap(page, 0f, 0f, scaled)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawBitmap(page, pageToView, scaled)
    }

    private companion object {
        const val TAG = "FinishedStrokesView"
        val WIDTH = Page.WIDTH.toInt()
        val HEIGHT = Page.HEIGHT.toInt()
    }
}
