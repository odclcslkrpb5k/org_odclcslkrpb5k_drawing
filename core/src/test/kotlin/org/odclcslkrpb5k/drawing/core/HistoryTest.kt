package org.odclcslkrpb5k.drawing.core

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlin.math.abs

class HistoryTest :
    StringSpec({
        "undo after an operation gives back the page before it" {
            checkAll(arbHistory(), arbStroke()) { page, stroke ->
                check(page.apply(Op.AddStroke(stroke)).undo().done == page.done)
            }
        }

        "redo after undo restores the page" {
            checkAll(arbHistory()) { page -> check(page.undo().redo().done == page.done) }
        }

        "undoing everything leaves an empty page, and undo on it changes nothing" {
            checkAll(arbHistory()) { page ->
                var h = page
                repeat(page.done.size) { h = h.undo() }
                check(h.strokes.isEmpty() && !h.canUndo && h.undo() == h)
            }
        }

        "a new operation clears what could be redone" {
            checkAll(arbHistory(), arbStroke()) { page, stroke ->
                check(!page.undo().apply(Op.AddStroke(stroke)).canRedo)
            }
        }

        "moving the stamp just placed replaces it, so one undo takes it away" {
            checkAll(arbHistory(), arbStamp(), arbStamp()) { page, placed, moved ->
                val after = page.apply(Op.AddStamp(placed)).moveStamp(placed, moved)
                after.stamps.last() shouldBe moved
                after.undo().done shouldBe page.done
            }
        }

        "a move never overwrites an operation that is not the stamp being moved" {
            checkAll(arbHistory(), arbStamp(), arbStamp(), arbStroke()) {
                page,
                placed,
                moved,
                stroke ->
                val strokeSince = page.apply(Op.AddStamp(placed)).apply(Op.AddStroke(stroke))
                strokeSince.moveStamp(placed, moved) shouldBe strokeSince
                val undoneSince = page.apply(Op.AddStamp(placed)).undo()
                undoneSince.moveStamp(placed, moved) shouldBe undoneSince
            }
        }

        "a fill shows whole until an eraser stroke, and filling it again mends it" {
            checkAll(arbHistory(), arbStroke(OLDER_BRUSHES), Arb.int(1, 50), Arb.int()) {
                page,
                s,
                r,
                c ->
                val filled =
                    History(page.done.filterNot { it is Op.FloodFill }, template = "star")
                        .apply(Op.Fill(r, Argb(c)))
                filled.showsFill(r, Argb(c)) shouldBe true
                filled.showsFill(r, Argb(c xor 1)) shouldBe false
                // A stroke that is not an eraser leaves the fill whole.
                filled.apply(Op.AddStroke(s)).showsFill(r, Argb(c)) shouldBe true
                val eraser = s.copy(brush = s.brush.copy(kind = BrushKind.ERASER))
                val erased = filled.apply(Op.AddStroke(eraser))
                erased.showsFill(r, Argb(c)) shouldBe false
                erased.apply(Op.Fill(r, Argb(c))).showsFill(r, Argb(c)) shouldBe true
            }
        }

        "undo, redo and every change keep the coloring page" {
            checkAll(arbHistory(), arbOp(floods = false)) { page, op ->
                page.undo().template shouldBe page.template
                page.undo().redo().template shouldBe page.template
                page.apply(op).template shouldBe page.template
                page.saved().template shouldBe page.template
            }
        }

        "a region filled again shows its newest color, and undo brings back the one before" {
            val first = Op.Fill(3, Argb(1))
            val second = Op.Fill(3, Argb(2))
            val page = History(template = "star").apply(first).apply(second)
            page.fills shouldBe mapOf(3 to Argb(2))
            page.undo().fills shouldBe mapOf(3 to Argb(1))
        }

        "a page names only coloring pages that are names" {
            shouldThrow<IllegalArgumentException> { History(template = "Star") }
        }

        "a fill cannot be on a page with no coloring page, done or undone" {
            val fill = Op.Fill(1, Argb(0))
            shouldThrow<IllegalArgumentException> { History(listOf(fill)) }
            shouldThrow<IllegalArgumentException> { History(undone = listOf(fill)) }
            shouldThrow<IllegalArgumentException> { History().apply(fill) }
        }

        "a mirrored stroke draws the stroke and its reflection across the page's middle" {
            checkAll(arbStroke()) { stroke ->
                stroke.mirrored().isSaveable() shouldBe stroke.isSaveable()
                Op.AddStroke(stroke).drawn shouldBe listOf(stroke)
                Op.AddStroke(stroke, mirrored = true).drawn shouldBe
                    listOf(stroke, stroke.mirrored())
                for ((a, b) in stroke.points.zip(stroke.mirrored().points)) {
                    // Within float rounding of the page's width; replay always reflects the
                    // saved stroke, never a reflection's reflection.
                    abs(a.x + b.x - Page.WIDTH) shouldBeLessThanOrEqual 0.01f
                    b.y shouldBe a.y
                }
            }
        }

        "one undo takes a mirrored stroke's both halves" {
            checkAll(arbHistory(), arbStroke()) { page, stroke ->
                val drawn = page.apply(Op.AddStroke(stroke, mirrored = true))
                drawn.undo().done shouldBe page.done
            }
        }

        "a flood fill cannot be on a coloring page, done or undone, nor off the page" {
            val flood = Op.FloodFill(0, 0, Argb(0))
            shouldThrow<IllegalArgumentException> { History(listOf(flood), template = "star") }
            shouldThrow<IllegalArgumentException> {
                History(undone = listOf(flood), template = "a")
            }
            shouldThrow<IllegalArgumentException> { History(template = "star").apply(flood) }
            shouldThrow<IllegalArgumentException> { Op.FloodFill(-1, 0, Argb(0)) }
            shouldThrow<IllegalArgumentException> { Op.FloodFill(0, Page.HEIGHT.toInt(), Argb(0)) }
            History().apply(Op.FloodFill(1919, 1199, Argb(0))).done.size shouldBe 1
        }

        "the strokes are the done operations, in order" {
            checkAll(arbHistory()) { page ->
                check(page.strokes == page.done.mapNotNull { (it as? Op.AddStroke)?.stroke })
                check(page.stamps == page.done.mapNotNull { (it as? Op.AddStamp)?.stamp })
            }
        }
    })
