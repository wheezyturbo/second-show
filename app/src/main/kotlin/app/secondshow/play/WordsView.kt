package app.secondshow.play

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.view.View
import app.secondshow.data.Edge
import app.secondshow.data.Lean

/** How plain subtitles look. The same for both engines, and for the second subtitle too. */
data class SubLook(
    val size: Float = 1f, val lift: Float = 0.06f, val bold: Boolean = false, val italic: Boolean = false, val font: Typeface? = null,
    val colour: Int = Color.WHITE, val edge: Edge = Edge.Outline, val edgeColour: Int = Color.BLACK, val edgeWidth: Float = 1f,
    val boxColour: Int = 0xB3000000.toInt(), val lean: Lean = Lean.Middle, val secondUnder: Boolean = false, val plain: Boolean = false,
)

/** Draws plain subtitles: the first at the foot, the second at the top or right above the first. */
@SuppressLint("ViewConstructor")
class WordsView(context: Context) : View(context) {
    private class Block(val fill: StaticLayout, val line: StaticLayout)

    private var first: CharSequence? = null
    private var second: CharSequence? = null
    private var firstBlock: Block? = null
    private var secondBlock: Block? = null
    private val d = resources.displayMetrics.density
    private val box = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    var look = SubLook()
        set(v) { if (v != field) { field = v; build() } }

    /** Room the controls need, at the foot and at the top. */
    var foot = 0f
        set(v) { if (v != field) { field = v; invalidate() } }
    var head = 0f
        set(v) { if (v != field) { field = v; invalidate() } }

    fun show(a: CharSequence?, b: CharSequence?) {
        if (same(a, first) && same(b, second)) return
        first = a
        second = b
        build()
    }

    val empty: Boolean get() = first == null && second == null

    private fun same(a: CharSequence?, b: CharSequence?) = a === b || a != null && b != null && a !is Spanned && b !is Spanned && a.toString() == b.toString()

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = build()

    private fun textSize(): Float {
        val root = (parent as? View) ?: this
        // The same size to the eye whichever way the phone is held.
        return (minOf(root.width, root.height) * 0.052f).coerceAtLeast(13 * d) * look.size
    }

    private fun build() {
        firstBlock = first?.let { block(it, 1f) }
        secondBlock = second?.let { block(it, 0.86f) }
        invalidate()
    }

    private fun block(text: CharSequence, scale: Float): Block? {
        val room = (width * 0.92f).toInt()
        if (room <= 0 || text.isBlank()) return null
        val size = textSize() * scale
        val face = Typeface.create(look.font ?: Typeface.SANS_SERIF, (if (look.bold) Typeface.BOLD else 0) or (if (look.italic) Typeface.ITALIC else 0))
        fun paint() = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = face }
        val lean = when (look.lean) { Lean.Left -> Layout.Alignment.ALIGN_NORMAL; Lean.Middle -> Layout.Alignment.ALIGN_CENTER; Lean.Right -> Layout.Alignment.ALIGN_OPPOSITE }
        fun lay(t: CharSequence, p: TextPaint) = StaticLayout.Builder.obtain(t, 0, t.length, p, room).setAlignment(lean).setIncludePad(false).setLineSpacing(0f, 1.04f)
            .setBreakStrategy(if (look.lean == Lean.Middle) Layout.BREAK_STRATEGY_BALANCED else Layout.BREAK_STRATEGY_SIMPLE).build()
        val fill = paint().apply {
            color = look.colour
            if (look.edge == Edge.Shadow) setShadowLayer(size * 0.10f * look.edgeWidth.coerceAtLeast(0.2f), size * 0.05f, size * 0.06f, look.edgeColour)
        }
        val bare = SpannableStringBuilder(text).apply { getSpans(0, length, ForegroundColorSpan::class.java).forEach(::removeSpan) }
        val line = paint().apply { style = Paint.Style.STROKE; strokeWidth = size * 0.115f * look.edgeWidth; strokeJoin = Paint.Join.ROUND; color = look.edgeColour }
        return Block(lay(if (look.plain) bare.toString() else text, fill), lay(bare, line))
    }

    override fun onDraw(c: Canvas) {
        val a = firstBlock
        val b = secondBlock
        val x = (width - (width * 0.92f).toInt()) / 2f
        val margin = if (height > ((parent as? View)?.width ?: 0)) 0.02f else look.lift
        var y = height - maxOf(height * margin, foot) - (a?.fill?.height ?: 0)
        if (a != null) draw(c, a, x, y)
        if (b != null) {
            y = if (look.secondUnder && a != null) y - b.fill.height - textSize() * 0.3f
            else if (look.secondUnder) height - maxOf(height * margin, foot) - b.fill.height
            else maxOf(height * 0.045f, head)
            draw(c, b, x, y)
        }
    }

    private fun draw(c: Canvas, b: Block, x: Float, y: Float) {
        c.save()
        c.translate(x, y)
        if (look.edge == Edge.Box) {
            box.color = look.boxColour
            val pad = b.fill.paint.textSize * 0.22f
            for (i in 0 until b.fill.lineCount) {
                if (b.fill.getLineWidth(i) <= 0f) continue
                rect.set(b.fill.getLineLeft(i) - pad, b.fill.getLineTop(i).toFloat(), b.fill.getLineRight(i) + pad, b.fill.getLineBottom(i).toFloat())
                c.drawRect(rect, box)
            }
        }
        if (look.edge == Edge.Outline && look.edgeWidth > 0f) b.line.draw(c)
        b.fill.draw(c)
        c.restore()
    }
}
