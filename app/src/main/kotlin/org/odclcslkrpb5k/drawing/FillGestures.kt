package org.odclcslkrpb5k.drawing

import android.graphics.Matrix
import android.view.MotionEvent
import org.odclcslkrpb5k.drawing.core.Page
import org.odclcslkrpb5k.drawing.core.Regions

/**
 * The fill tool. While [on], each gesture is one fill at the first finger down; the rest of the
 * gesture is taken and ignored, so a fill never also draws. On a coloring page ([regions]) it fills
 * the region under the finger, or the nearest within [NEAR] page pixels when it lands on a line (a
 * child aims at the shape, not between the lines). On any other page it floods from the page pixel
 * under the finger ([flood]); a finger off the page does nothing.
 */
class FillGestures(
    private val viewToPage: Matrix,
    private val fill: (region: Int) -> Unit,
    private val flood: (x: Int, y: Int) -> Unit,
) {
    /** The coloring page's regions; null on a page without one, which floods instead. */
    var regions: Regions? = null

    var on: Boolean = false

    /** True when the event belongs to the fill tool. */
    fun handle(event: MotionEvent): Boolean {
        if (!on) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val at = floatArrayOf(event.x, event.y)
            viewToPage.mapPoints(at)
            val page = regions
            if (page != null) {
                val region = page.near(at[0].toInt(), at[1].toInt(), NEAR)
                if (region != Regions.LINE) fill(region)
            } else if (at[0] in 0f..<Page.WIDTH && at[1] in 0f..<Page.HEIGHT) {
                flood(at[0].toInt(), at[1].toInt())
            }
        }
        return true
    }

    private companion object {
        const val NEAR = 24
    }
}
