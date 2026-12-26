package app.secondshow.play

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import app.secondshow.data.Frame

data class SubLook(val size: Float = 1f, val lift: Float = 0.06f, val box: Boolean = false, val bold: Boolean = false)

/**
 * The screen itself: one surface that the video chip draws on, and the subtitles over it.
 * Zooming moves the surface, so a zoomed film costs no more than a plain one.
 */
@OptIn(UnstableApi::class)
@SuppressLint("ViewConstructor")
class FilmScreen(context: Context) : FrameLayout(context) {
    val surface = SurfaceView(context)
    private val words = SubtitleView(context)
    private var ratio = 0f
    private var cues: List<Cue> = emptyList()
    private var raised = false

    var frame = Frame.Fit
        set(v) { field = v; requestLayout() }
    var zoom = 1f
        private set
    private var panX = 0f
    private var panY = 0f
    var look = SubLook()
        set(v) { field = v; dress() }

    init {
        setBackgroundColor(Color.BLACK)
        clipChildren = true
        addView(surface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(words, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        dress()
    }

    fun size(width: Int, height: Int) {
        val r = if (width > 0 && height > 0) width.toFloat() / height else 0f
        if (r != ratio) { ratio = r; requestLayout() }
    }

    fun show(group: CueGroup) {
        val pictures = group.cues.any { it.bitmap != null }
        val before = cues.any { it.bitmap != null }
        cues = group.cues
        words.setCues(cues)
        if (pictures != before) requestLayout()
        lift()
    }

    /** Lifts written subtitles over the controls while they show. Placed ones stay where the film put them. */
    fun raise(on: Boolean) { raised = on; lift() }

    private fun lift() {
        val up = if (raised && cues.none { it.bitmap != null || it.line != Cue.DIMEN_UNSET }) -resources.displayMetrics.density * 84 else 0f
        if (words.translationY != up) words.animate().translationY(up).setDuration(140).start()
    }

    fun pinch(by: Float, dx: Float, dy: Float) {
        zoom = (zoom * by).coerceIn(1f, 6f)
        if (zoom < 1.04f && by < 1f) zoom = 1f
        panX += dx
        panY += dy
        place()
    }

    fun unzoom() { zoom = 1f; panX = 0f; panY = 0f; place() }

    private fun place() {
        val mx = ((surface.width * zoom - width) / 2f).coerceAtLeast(0f)
        val my = ((surface.height * zoom - height) / 2f).coerceAtLeast(0f)
        panX = panX.coerceIn(-mx, mx)
        panY = panY.coerceIn(-my, my)
        surface.scaleX = zoom
        surface.scaleY = zoom
        surface.translationX = panX
        surface.translationY = panY
        if (cues.any { it.bitmap != null }) {
            words.scaleX = zoom; words.scaleY = zoom; words.translationX = panX
        } else {
            words.scaleX = 1f; words.scaleY = 1f; words.translationX = 0f
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        if (w == 0 || h == 0) return
        var fw = w
        var fh = h
        if (ratio > 0f && frame != Frame.Stretch) {
            val wider = ratio > w.toFloat() / h
            if (wider == (frame == Frame.Fit)) fh = Math.round(w / ratio) else fw = Math.round(h * ratio)
        }
        surface.measure(exactly(fw), exactly(fh))
        val x = (w - fw) / 2
        val y = (h - fh) / 2
        surface.layout(x, y, x + fw, y + fh)
        // Picture subtitles belong on the film. Written ones belong on the part of it that can be seen.
        val onFilm = cues.any { it.bitmap != null }
        val top = if (onFilm) y else maxOf(0, y)
        val left = if (onFilm) x else maxOf(0, x)
        // On a tall phone, words under the picture are easier to read than words over it.
        val foot = if (onFilm) y + fh else if (h > w) minOf(h, y + fh + (h * 0.11f).toInt()) else h
        val right = if (onFilm) x + fw else minOf(w, x + fw)
        words.measure(exactly(right - left), exactly(foot - top))
        words.layout(left, top, right, foot)
        dress()
        place()
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))

    private fun exactly(v: Int) = MeasureSpec.makeMeasureSpec(v.coerceAtLeast(1), MeasureSpec.EXACTLY)

    private fun dress() {
        words.setStyle(
            CaptionStyleCompat(
                Color.WHITE, if (look.box) 0xB3000000.toInt() else Color.TRANSPARENT, Color.TRANSPARENT,
                if (look.box) CaptionStyleCompat.EDGE_TYPE_NONE else CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK,
                Typeface.create(Typeface.SANS_SERIF, if (look.bold) Typeface.BOLD else Typeface.NORMAL),
            ),
        )
        // The same size to the eye whichever way the phone is held.
        val short = minOf(width, height).takeIf { it > 0 } ?: return
        words.setFixedTextSize(TypedValue.COMPLEX_UNIT_PX, (short * 0.052f).coerceAtLeast(13 * resources.displayMetrics.density) * look.size)
        words.setBottomPaddingFraction(if (height > width) 0.02f else look.lift)
    }
}
