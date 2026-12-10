package org.odclcslkrpb5k.drawing

import android.content.Context
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import org.odclcslkrpb5k.drawing.adapters.PageStore
import org.odclcslkrpb5k.drawing.adapters.PageTrash
import org.odclcslkrpb5k.drawing.core.Outcome
import org.odclcslkrpb5k.drawing.core.PageId

/**
 * Throwing a drawing away from home. A long press on a page offers it: the page dims and a trash
 * can appears on it, which acts only when held with one finger for two seconds while a ring fills
 * ([childHold]). A tap on a page, or [OFFER_MS] of waiting, takes the offer back; one page is
 * offered at a time. A page thrown away goes to the parent's trash, where it can be put back, and
 * then [thrown] runs (home shows its pages again).
 */
class ThrowAway(
    private val context: Context,
    private val grid: View,
    private val store: PageStore,
    private val thrown: () -> Unit,
) {
    /** Takes back the current offer: the page undimmed, its can hidden. */
    private var offered: (() -> Unit)? = null
    private val expire = Runnable { withdraw() }

    /** The page's tile in a frame with its trash can, hidden until a long press offers the page. */
    fun offerable(id: PageId, tile: ImageView): View {
        val can =
            HoldButton(context).apply {
                rule = context.childHold()
                icon = context.getDrawable(R.drawable.ic_trash)
                contentDescription = "throw away"
                visibility = View.GONE
                onHeld = { trash(id) }
            }
        tile.setOnLongClickListener {
            offer(tile, can)
            true
        }
        return FrameLayout(context).apply {
            addView(tile)
            addView(can, FrameLayout.LayoutParams(context.dp(CAN), context.dp(CAN), Gravity.CENTER))
        }
    }

    /**
     * Whether a page is offered now (a tap on a page then takes the offer back, opening nothing).
     */
    val offering: Boolean
        get() = offered != null

    /** Takes back any offer. */
    fun withdraw() {
        grid.removeCallbacks(expire)
        offered?.invoke()
        offered = null
    }

    private fun offer(tile: ImageView, can: HoldButton) {
        withdraw()
        tile.imageAlpha = DIMMED
        can.visibility = View.VISIBLE
        offered = {
            tile.imageAlpha = OPAQUE
            can.visibility = View.GONE
        }
        grid.postDelayed(expire, OFFER_MS)
    }

    /**
     * Moves the page to the trash on the disk thread. A page with a save still pending is left
     * alone: the save would bring it back half-made.
     */
    private fun trash(id: PageId) {
        withdraw()
        if (PageSaves.busy(id)) {
            Log.w(TAG, "page busy, not thrown away")
            return
        }
        PageDisk.run({ PageTrash(context.filesDir, store).trash(id) }, failed = null) { done ->
            when (done) {
                is Outcome.Ok -> Unit
                is Outcome.Err -> Log.w(TAG, "not thrown away: ${done.error}")
                null -> Log.w(TAG, "not thrown away: the disk thread failed")
            }
            thrown()
        }
    }

    private companion object {
        const val TAG = "ThrowAway"
        const val CAN = 128
        const val DIMMED = 90
        const val OPAQUE = 255
        const val OFFER_MS = 8_000L
    }
}
