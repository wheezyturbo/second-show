package app.secondshow.play

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import app.secondshow.data.Edge
import app.secondshow.data.Frame

/**
 * The screen itself: the surface the film is drawn on, and the subtitles over it. The video chip and mpv each
 * have a surface of their own, because a surface can't change hands while the other one still holds it.
 * Zooming moves the surface, so a zoomed film costs no more than a plain one.
 */
@OptIn(UnstableApi::class)
@SuppressLint("ViewConstructor")
class FilmScreen(context: Context) : FrameLayout(context) {
    private val chip = SurfaceView(context)
    private var canvas: SurfaceView? = null
    var surface: SurfaceView = chip
        private set
    /** Subtitles that come with a place or a picture of their own. */
    private val placed = SubtitleView(context)
    private val words = WordsView(context)
    private var ratio = 0f
    private var pictures = false

    var frame = Frame.Fit
        set(v) { field = v; requestLayout() }

    /** A shape someone chose over the film's own, or 0. */
    var aspect = 0f
        set(v) { field = v; requestLayout() }
    var zoom = 1f
        private set
    private var panX = 0f
    private var panY = 0f
    var look = SubLook()
        set(v) { field = v; words.look = v; dress(); show(firstCues, secondCues) }

    init {
        setBackgroundColor(Color.BLACK)
        clipChildren = true
        val all = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        addView(chip, all)
        addView(placed, all)
        addView(words, all)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        dress()
    }

    fun use(mpv: Boolean) {
        val c = if (mpv) canvas ?: SurfaceView(context).also { canvas = it; addView(it, 1, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) } else null
        surface = c ?: chip
        chip.visibility = if (mpv) View.GONE else View.VISIBLE
        canvas?.visibility = if (mpv) View.VISIBLE else View.GONE
        requestLayout()
    }

    fun size(width: Int, height: Int) {
        val r = if (width > 0 && height > 0) width.toFloat() / height else 0f
        if (r != ratio) { ratio = r; requestLayout() }
    }

    private var firstCues: List<Cue> = emptyList()
    private var secondCues: List<Cue> = emptyList()

    fun show(first: List<Cue>, second: List<Cue>) {
        firstCues = first
        secondCues = second
        fun own(c: Cue) = c.bitmap != null || !look.plain && c.line != Cue.DIMEN_UNSET
        val (a, plain) = first.partition(::own)
        val (b, plain2) = second.partition { it.bitmap != null }
        // Styled and picture subtitles sit at the foot. The second set moves up to the top, out of the way of the first.
        val top = b.filter { it.lineType == Cue.LINE_TYPE_FRACTION && it.line != Cue.DIMEN_UNSET }.minOfOrNull { it.line } ?: 0f
        val moved = b.map { c -> if (top > 0.3f && c.line != Cue.DIMEN_UNSET) c.buildUpon().setLine(c.line - top + 0.04f, Cue.LINE_TYPE_FRACTION).build() else c }
        placed.setCues(a + moved)
        fun text(list: List<Cue>): CharSequence? = list.mapNotNull { it.text }.takeIf { it.isNotEmpty() }?.let { l -> if (l.size == 1) l[0] else l.reduce { x, y -> android.text.TextUtils.concat(x, "\n", y) } }
        words.show(text(plain), text(plain2))
        val now = (a + b).any { it.bitmap != null }
        if (now != pictures) { pictures = now; requestLayout() }
    }

    /** Lifts written subtitles over the controls while they show. Placed ones stay where the film put them. */
    fun raise(on: Boolean) {
        val d = resources.displayMetrics.density
        words.foot = if (on) d * 104 else 0f
        words.head = if (on) d * 62 else 0f
    }

    fun pinch(by: Float, dx: Float, dy: Float) {
        zoom = (zoom * by).coerceIn(0.5f, 6f)
        if (kotlin.math.abs(zoom - 1f) < 0.04f && kotlin.math.abs(by - 1f) < 0.02f) zoom = 1f
        panX += dx
        panY += dy
        place()
    }

    fun zoomTo(v: Float) { zoom = v.coerceIn(0.5f, 6f); if (zoom <= 1f) { panX = 0f; panY = 0f }; place() }

    fun unzoom(to: Float = 1f) { zoom = to; panX = 0f; panY = 0f; place() }

    private fun place() {
        val mx = ((surface.width * zoom - width) / 2f).coerceAtLeast(0f)
        val my = ((surface.height * zoom - height) / 2f).coerceAtLeast(0f)
        panX = panX.coerceIn(-mx, mx)
        panY = panY.coerceIn(-my, my)
        for (v in listOf(surface, placed)) {
            val on = v !== placed || pictures
            v.scaleX = if (on) zoom else 1f
            v.scaleY = if (on) zoom else 1f
            v.translationX = if (on) panX else 0f
            v.translationY = if (on) panY else 0f
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        if (w == 0 || h == 0) return
        var fw = w
        var fh = h
        val shape = if (aspect > 0f) aspect else ratio
        if (shape > 0f && frame != Frame.Stretch) {
            val wider = shape > w.toFloat() / h
            if (wider == (frame == Frame.Fit)) fh = Math.round(w / shape) else fw = Math.round(h * shape)
        }
        val x = (w - fw) / 2
        val y = (h - fh) / 2
        fun put(v: View, l: Int, t: Int, r: Int, b: Int) { v.measure(exactly(r - l), exactly(b - t)); v.layout(l, t, r, b) }
        put(surface, x, y, x + fw, y + fh)
        // Picture subtitles belong on the film. Written ones belong on the part of it that can be seen.
        val top = maxOf(0, y)
        val left = maxOf(0, x)
        val right = minOf(w, x + fw)
        // On a tall phone, words under the picture are easier to read than words over it.
        val foot = if (h > w) minOf(h, y + fh + (h * 0.11f).toInt()) else h
        if (pictures) put(placed, x, y, x + fw, y + fh) else put(placed, left, top, right, foot)
        put(words, left, top, right, foot)
        dress()
        place()
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))

    private fun exactly(v: Int) = MeasureSpec.makeMeasureSpec(v.coerceAtLeast(1), MeasureSpec.EXACTLY)

    private fun dress() {
        val box = look.edge == Edge.Box
        placed.setStyle(
            CaptionStyleCompat(
                look.colour, if (box) look.boxColour else Color.TRANSPARENT, Color.TRANSPARENT,
                when (look.edge) { Edge.Outline -> CaptionStyleCompat.EDGE_TYPE_OUTLINE; Edge.Shadow -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW; else -> CaptionStyleCompat.EDGE_TYPE_NONE }, look.edgeColour,
                Typeface.create(look.font ?: Typeface.SANS_SERIF, if (look.bold) Typeface.BOLD else Typeface.NORMAL),
            ),
        )
        val short = minOf(width, height).takeIf { it > 0 } ?: return
        placed.setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, (short * 0.052f).coerceAtLeast(13 * resources.displayMetrics.density) * look.size)
        placed.setBottomPaddingFraction(if (height > width) 0.02f else look.lift)
    }

    /** Draws the subtitles that are on over a saved frame. */
    fun paintWords(on: Canvas) {
        val sx = on.width.toFloat() / surface.width.coerceAtLeast(1)
        val sy = on.height.toFloat() / surface.height.coerceAtLeast(1)
        for (v in listOf<View>(placed, words)) {
            on.save()
            on.scale(sx, sy)
            on.translate((v.left - surface.left).toFloat(), (v.top - surface.top).toFloat())
            v.draw(on)
            on.restore()
        }
    }
}
