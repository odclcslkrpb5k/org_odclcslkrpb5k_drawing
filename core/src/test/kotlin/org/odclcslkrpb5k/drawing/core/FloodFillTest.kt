package org.odclcslkrpb5k.drawing.core

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll

/** A small page of marks: width, height and ARGB pixels from a few colors, some see-through. */
internal data class Marks(val width: Int, val height: Int, val pixels: IntArray)

private val INKS =
    listOf(
        0x00000000,
        0x00FFFFFF, // see-through, another stored color: alike to the first
        0x14000000, // nearly see-through: alike to clear
        0xFF000000.toInt(),
        0xFFE53935.toInt(),
        0xFFE03A3A.toInt(), // within the tolerance of the red
        0x66FDD835, // highlighter
        0x80000000.toInt(), // a soft line edge
    )

internal fun arbMarks(): Arb<Marks> = arbitrary {
    val width = Arb.int(1..20).bind()
    val height = Arb.int(1..20).bind()
    val ink = Arb.element(INKS)
    Marks(width, height, IntArray(width * height) { ink.bind() })
}

/**
 * The reference for the filled area: union-find over 4-neighbours alike to each other, written
 * independently of the span fill, then the seed's component restricted to pixels alike to the seed.
 * (Alike is not transitive, so the reference grows from the seed by the same rule the fill uses:
 * neighbours alike to the seed.)
 */
private fun referenceArea(m: Marks, x: Int, y: Int): BooleanArray {
    val seed = m.pixels[y * m.width + x]
    val open = BooleanArray(m.pixels.size) { FloodFill.alike(m.pixels[it], seed) }
    val parent = IntArray(m.pixels.size) { it }
    fun find(p: Int): Int {
        var r = p
        while (parent[r] != r) r = parent[r]
        return r
    }
    for (py in 0 until m.height) for (px in 0 until m.width) {
        val p = py * m.width + px
        if (!open[p]) continue
        if (px + 1 < m.width && open[p + 1]) parent[find(p + 1)] = find(p)
        if (py + 1 < m.height && open[p + m.width]) parent[find(p + m.width)] = find(p)
    }
    val root = find(y * m.width + x)
    return BooleanArray(m.pixels.size) { open[it] && find(it) == root }
}

private fun near(area: BooleanArray, m: Marks, i: Int): Boolean {
    val x = i % m.width
    val y = i / m.width
    for (dy in -FloodFill.GROW..FloodFill.GROW) for (dx in -FloodFill.GROW..FloodFill.GROW) {
        val nx = x + dx
        val ny = y + dy
        if (nx in 0 until m.width && ny in 0 until m.height && area[ny * m.width + nx]) return true
    }
    return false
}

class FloodFillTest :
    StringSpec({
        val color = Argb(0xFF1E88E5.toInt())

        "the area is the seed's alike, 4-connected pixels, and each takes the color" {
            checkAll(arbMarks(), Arb.int(0..399), Arb.int(0..399)) { m, sx, sy ->
                val x = sx % m.width
                val y = sy % m.height
                val area = referenceArea(m, x, y)
                FloodFill.area(Pixels(m.pixels, m.width, m.height), x, y).toList() shouldBe
                    area.toList()
                val after = m.pixels.copyOf()
                FloodFill.fill(Pixels(after, m.width, m.height), x, y, color)
                for (i in after.indices) {
                    val expected =
                        when {
                            area[i] -> color.value
                            near(area, m, i) -> FloodFill.under(m.pixels[i], color.value)
                            else -> m.pixels[i]
                        }
                    after[i] shouldBe expected
                }
            }
        }

        "the count is exactly the pixels changed" {
            checkAll(arbMarks(), Arb.int(0..399), Arb.int(0..399)) { m, sx, sy ->
                val after = m.pixels.copyOf()
                val n =
                    FloodFill.fill(
                        Pixels(after, m.width, m.height),
                        sx % m.width,
                        sy % m.height,
                        color,
                    )
                n shouldBe after.indices.count { after[it] != m.pixels[it] }
            }
        }

        "a point off the page changes nothing" {
            checkAll(arbMarks(), Arb.int(-5..30), Arb.int(-5..30)) { m, x, y ->
                if (x !in 0 until m.width || y !in 0 until m.height) {
                    val after = m.pixels.copyOf()
                    FloodFill.fill(Pixels(after, m.width, m.height), x, y, color) shouldBe 0
                    after.toList() shouldBe m.pixels.toList()
                }
            }
        }

        "a closed line thicker than the rim holds the fill" {
            // Clear page, a solid frame 3 pixels thick around the middle, filled inside.
            val w = 16
            val h = 12
            val line = 0xFF000000.toInt()
            val pixels =
                IntArray(w * h) { i ->
                    val x = i % w
                    val y = i / w
                    val inFrame = x in 2..13 && y in 2..9
                    val inHole = x in 5..10 && y in 5..6
                    if (inFrame && !inHole) line else 0
                }
            val before = pixels.copyOf()
            FloodFill.fill(Pixels(pixels, w, h), 7, 5, color) shouldBe 12
            for (i in pixels.indices) {
                val x = i % w
                val y = i / w
                pixels[i] shouldBe (if (x in 5..10 && y in 5..6) color.value else before[i])
            }
        }

        "filling a page that already is the color changes nothing" {
            checkAll(Arb.int(1..20), Arb.int(1..20)) { w, h ->
                val pixels = IntArray(w * h) { color.value }
                FloodFill.fill(Pixels(pixels, w, h), 0, 0, color) shouldBe 0
            }
        }

        "see-through pixels look alike whatever their stored color; a channel past the tolerance does not" {
            FloodFill.alike(0x00000000, 0x00FFFFFF) shouldBe true
            FloodFill.alike(0x00000000, 0x14000000) shouldBe true
            FloodFill.alike(0x00000000, 0x80000000.toInt()) shouldBe false
            FloodFill.alike(0xFFE53935.toInt(), 0xFFE03A3A.toInt()) shouldBe true
            for (shift in listOf(24, 16, 8, 0)) {
                val base = 0xFF808080.toInt()
                val far = base xor (0x40 shl shift)
                FloodFill.alike(base, far) shouldBe false
            }
        }

        "a see-through pixel under the color becomes the color; an opaque one keeps its own" {
            FloodFill.under(0, color.value) shouldBe color.value
            FloodFill.under(0x00FFFFFF, color.value) shouldBe color.value
            FloodFill.under(0xFF000000.toInt(), color.value) shouldBe 0xFF000000.toInt()
        }
    })
