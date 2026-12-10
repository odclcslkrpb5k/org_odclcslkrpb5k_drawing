package org.odclcslkrpb5k.drawing.core

/**
 * The bucket on a page with no coloring page: fills the area around a point that looks like the
 * point, the way a paint program's bucket does. It sees only her own marks (strokes, stamps,
 * earlier fills); a photo under them is no edge. Pure, over ARGB pixels as Android's
 * `Bitmap.getPixels` gives them (not premultiplied), so the same page always fills the same way: a
 * fill is saved as its point and color and done again on every replay (open, undo, redo).
 *
 * The area is the 4-connected pixels whose premultiplied channels are each within [TOLERANCE] of
 * the point's (every see-through pixel looks alike, whatever its stored color); they take the
 * color. A rim up to [GROW] pixels around the area then gets the color under what is there, so the
 * soft edge of a line holding the fill shows no pale halo between the fill and the line.
 * 4-connected, so a line touching only at a pixel's corner still holds the fill.
 */
object FloodFill {
    /**
     * How far, per premultiplied channel (0..255), a pixel may be from the point's and be filled.
     */
    const val TOLERANCE: Int = 40

    /** How far around the area, in pixels in any direction, the color goes under the edge. */
    const val GROW: Int = 2

    /**
     * Fills [page] in place from ([x], [y]) with [color]. Returns how many pixels changed: 0 when
     * the point is off the page or the area already is that color.
     */
    fun fill(page: Pixels, x: Int, y: Int, color: Argb): Int {
        if (x !in 0 until page.width || y !in 0 until page.height) return 0
        val inside = area(page, x, y)
        val near = grown(inside, page.width, page.height)
        val pixels = page.argb
        var changed = 0
        for (i in pixels.indices) {
            val next =
                when {
                    inside[i] -> color.value
                    near[i] -> under(pixels[i], color.value)
                    else -> pixels[i]
                }
            if (next != pixels[i]) {
                pixels[i] = next
                changed++
            }
        }
        return changed
    }

    /** Whether two pixels look alike: premultiplied, each channel within [TOLERANCE]. */
    internal fun alike(a: Int, b: Int): Boolean {
        val pa = premultiplied(a)
        val pb = premultiplied(b)
        for (shift in CHANNEL_SHIFTS) {
            val d = ((pa ushr shift) and BYTE) - ((pb ushr shift) and BYTE)
            if (d > TOLERANCE || d < -TOLERANCE) return false
        }
        return true
    }

    /** The 4-connected pixels alike to the one at ([x], [y]) on [page]. */
    internal fun area(page: Pixels, x: Int, y: Int): BooleanArray = Spans(page, x, y).fill()

    /** Every pixel within [GROW] of an [inside] one, in any direction (a square around each). */
    private fun grown(inside: BooleanArray, width: Int, height: Int): BooleanArray {
        val across = BooleanArray(inside.size)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                if (!inside[row + x]) continue
                for (dx in maxOf(0, x - GROW)..minOf(width - 1, x + GROW)) across[row + dx] = true
            }
        }
        val near = BooleanArray(inside.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (!across[y * width + x]) continue
                for (dy in maxOf(0, y - GROW)..minOf(height - 1, y + GROW)) {
                    near[dy * width + x] = true
                }
            }
        }
        return near
    }

    /** [color] drawn under [pixel]: what the pixel leaves see-through shows the color. */
    internal fun under(pixel: Int, color: Int): Int {
        val dst = premultiplied(pixel)
        val src = premultiplied(color)
        val dstAlpha = dst ushr ALPHA_SHIFT
        var out = 0
        for (shift in CHANNEL_SHIFTS) {
            val d = (dst ushr shift) and BYTE
            val s = (src ushr shift) and BYTE
            out = out or ((d + (s * (BYTE - dstAlpha) + HALF) / BYTE) shl shift)
        }
        return unpremultiplied(out)
    }

    private fun premultiplied(c: Int): Int {
        val a = c ushr ALPHA_SHIFT
        var out = a shl ALPHA_SHIFT
        for (shift in COLOR_SHIFTS) out =
            out or ((((c ushr shift) and BYTE) * a + HALF) / BYTE shl shift)
        return out
    }

    private fun unpremultiplied(c: Int): Int {
        val a = c ushr ALPHA_SHIFT
        if (a == 0) return 0
        var out = a shl ALPHA_SHIFT
        for (shift in COLOR_SHIFTS) {
            out = out or (minOf(BYTE, (((c ushr shift) and BYTE) * BYTE + a / 2) / a) shl shift)
        }
        return out
    }

    private const val BYTE = 0xFF
    private const val HALF = 0x7F
    private const val ALPHA_SHIFT = 24
    private val COLOR_SHIFTS = intArrayOf(16, 8, 0)
    private val CHANNEL_SHIFTS = intArrayOf(ALPHA_SHIFT, 16, 8, 0)
}

/** A page's pixels, row by row, as ARGB, not premultiplied (as `Bitmap.getPixels` gives them). */
class Pixels(val argb: IntArray, val width: Int, val height: Int) {
    init {
        require(width >= 0 && height >= 0 && argb.size == width * height) { "pixels" }
    }
}

/**
 * Finds an area a row span at a time: each span is grown left and right as far as it goes, and each
 * run of open pixels in the rows above and below it is kept to start another span from.
 */
private class Spans(private val page: Pixels, x: Int, y: Int) {
    private val width = page.width
    private val seed = page.argb[y * width + x]
    private val inside = BooleanArray(page.argb.size)
    private var stack = IntArray(INITIAL_STACK)
    private var top = 0

    init {
        push(y * width + x)
    }

    fun fill(): BooleanArray {
        while (top > 0) span(stack[--top])
        return inside
    }

    private fun open(i: Int) = !inside[i] && FloodFill.alike(page.argb[i], seed)

    private fun span(start: Int) {
        if (!open(start)) return
        val row = start / width * width
        var left = start
        while (left > row && open(left - 1)) left--
        var right = start
        while (right < row + width - 1 && open(right + 1)) right++
        for (i in left..right) inside[i] = true
        runs(left - width, right - width)
        runs(left + width, right + width)
    }

    /** Keeps the start of each run of open pixels in [from]..[to], one row; none off the page. */
    private fun runs(from: Int, to: Int) {
        if (from < 0 || to >= inside.size) return
        var inRun = false
        for (p in from..to) {
            val o = open(p)
            if (o && !inRun) push(p)
            inRun = o
        }
    }

    private fun push(p: Int) {
        if (top == stack.size) stack = stack.copyOf(stack.size * 2)
        stack[top++] = p
    }

    private companion object {
        const val INITIAL_STACK = 1024
    }
}
