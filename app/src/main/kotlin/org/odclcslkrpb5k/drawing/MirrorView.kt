package org.odclcslkrpb5k.drawing

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.withMatrix
import org.odclcslkrpb5k.drawing.core.Argb
import org.odclcslkrpb5k.drawing.core.Page

/**
 * The mirror tool's marks on screen, never saved or in a picture: a faint dashed line down the
 * page's middle while it is [on], and the mirrored half of each stroke while her finger draws it.
 * Ink draws a stroke under the finger only, so the other half is drawn here, a simple line of the
 * brush's color and width; it gives way to the finished stroke when Ink hands that back ([done]).
 * Strokes are kept oldest first: one may be handed back after the next has begun.
 */
class MirrorView(context: Context) : View(context) {
    /** View-to-page transform, set by the drawing surface: where a finger is on the page. */
    var viewToPage = Matrix()

    /** Page-to-view transform, shared with the other page layers. */
    var pageToView = Matrix()

    var on: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private class Live(val pointerId: Int, val paint: Paint, val path: Path = Path())

    private val live = ArrayDeque<Live>()
    private val point = FloatArray(2)
    private val guide =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = GUIDE_WIDTH
            color = GUIDE_COLOR
            pathEffect = DashPathEffect(floatArrayOf(GUIDE_DASH, GUIDE_DASH), 0f)
        }

    /** A stroke begins under the first finger of [event]: its mirror image begins too. */
    fun start(event: MotionEvent, color: Argb, width: Float) {
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = width
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                this.color = color.value
            }
        val stroke = Live(event.getPointerId(0), paint)
        mirrored(event.x, event.y)
        stroke.path.moveTo(point[0], point[1])
        // A dot: a finger put down and lifted still draws one, as Ink does.
        stroke.path.lineTo(point[0] + DOT, point[1])
        live.addLast(stroke)
        invalidate()
    }

    /** The finger of the stroke being drawn moved: its mirror image follows, every sample. */
    fun move(event: MotionEvent) {
        val stroke = live.lastOrNull() ?: return
        val i = event.findPointerIndex(stroke.pointerId)
        if (i < 0) return
        for (h in 0 until event.historySize) {
            mirrored(event.getHistoricalX(i, h), event.getHistoricalY(i, h))
            stroke.path.lineTo(point[0], point[1])
        }
        mirrored(event.getX(i), event.getY(i))
        stroke.path.lineTo(point[0], point[1])
        invalidate()
    }

    /** The oldest stroke is now on the page, mirror image and all. */
    fun done() {
        live.removeFirstOrNull()
        invalidate()
    }

    /** The stroke being drawn was cancelled. */
    fun cancel() {
        live.removeLastOrNull()
        invalidate()
    }

    /** A view point's mirror image across the page's middle, in page units, into [point]. */
    private fun mirrored(x: Float, y: Float) {
        point[0] = x
        point[1] = y
        viewToPage.mapPoints(point)
        point[0] = Page.WIDTH - point[0]
    }

    override fun onDraw(canvas: Canvas) {
        canvas.withMatrix(pageToView) {
            if (on) drawLine(Page.WIDTH / 2, 0f, Page.WIDTH / 2, Page.HEIGHT, guide)
            for (stroke in live) drawPath(stroke.path, stroke.paint)
        }
    }

    private companion object {
        const val GUIDE_WIDTH = 4f
        const val GUIDE_DASH = 24f
        const val GUIDE_COLOR = 0x667A4BE0
        const val DOT = 0.01f
    }
}
