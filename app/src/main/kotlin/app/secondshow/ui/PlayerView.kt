package app.secondshow.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.secondshow.model.Chapter
import app.secondshow.model.clock

/** What the glass in front of the film shows. Times come as functions, so a tick redraws only the clock. */
data class GlassState(
    val title: String = "",
    val under: String = "",
    val playing: Boolean = false,
    val waiting: Boolean = false,
    val shown: Boolean = true,
    val locked: Boolean = false,
    val durationMs: Long = 0,
    val chapters: List<Chapter> = emptyList(),
    val loop: Pair<Long, Long?>? = null,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val speed: Float = 1f,
    val paperId: String = "",
    val wallClock: String = "",
    val battery: Int = -1,
    val live: Boolean = false,
    val canPip: Boolean = true,
    val sideInset: Boolean = false,
)

/** What a finger is doing right now, drawn large. */
sealed interface Feel {
    data class Scrub(val toMs: Long, val fromMs: Long) : Feel
    data class Skip(val seconds: Int) : Feel
    data class Light(val level: Float) : Feel
    data class Loud(val level: Float) : Feel
    data class Fast(val speed: Float) : Feel
    data class Zoom(val percent: Int) : Feel
    data class Note(val text: String) : Feel
}

interface GlassDoor {
    fun back()
    fun playPause()
    fun next()
    fun previous()
    fun scrubStart()
    fun scrubTo(ms: Long)
    fun scrubEnd()
    fun subtitles()
    fun sound()
    fun speed()
    fun more()
    fun lock(on: Boolean)
    fun fit()
    fun rotate()
    fun pip()
}

private val Light = Color(0xFFF3F7F1)
private val Soft = Color(0xFFC3CEC5)
private fun TextStyle.lit() = copy(shadow = Shadow(Color(0xB3000000), Offset(0f, 1f), 6f))

@Composable
fun Glass(state: GlassState, position: () -> Long, buffered: () -> Long, feel: Feel?, pad: PaddingValues, door: GlassDoor) {
    val print = LocalPrint.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        val edge = if (wide) 20.dp else 8.dp
        AnimatedVisibility(state.shown && !state.locked, enter = fadeIn(tween(140)), exit = fadeOut(tween(220))) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(110.dp).background(Brush.verticalGradient(listOf(Color(0xB3060A08), Color.Transparent))))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(150.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC060A08)))))

                Row(
                    Modifier.fillMaxWidth().padding(pad.only(top = true)).padding(start = edge, end = edge, top = if (wide) 6.dp else 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconKey(Icons.Back, "Back", tint = Light, onClick = door::back)
                    Column(Modifier.weight(1f).padding(start = 4.dp, end = 12.dp)) {
                        Words(state.title, print.title.lit(), color = Light, lines = 1)
                        if (state.under.isNotEmpty()) Words(state.under, print.small.lit(), color = Soft, lines = 1)
                    }
                    if (wide) {
                        if (state.wallClock.isNotEmpty()) Words(state.wallClock, print.clock.lit(), color = Soft, lines = 1)
                        if (state.battery >= 0) Words("${state.battery}%", print.clock.lit(), Modifier.padding(start = 12.dp, end = 8.dp), color = if (state.battery <= 15) LocalHouse.current.alarm else Soft, lines = 1)
                    }
                    IconKey(Icons.Subtitles, "Subtitles", tint = Light, onClick = door::subtitles)
                    IconKey(Icons.Sound, "Sound and audio track", tint = Light, onClick = door::sound)
                    IconKey(Icons.More, "More", tint = Light, onClick = door::more)
                }

                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(if (wide) 44.dp else 26.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconKey(Icons.Previous, "Previous", Modifier.size(60.dp), Light, 32.dp, state.hasPrevious, door::previous)
                    Box(
                        Modifier.size(84.dp).press(corner = 42.dp, onClick = door::playPause).semantics { contentDescription = if (state.playing) "Pause" else "Play" },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.waiting) Reel(Modifier.size(84.dp), paperFor(state.paperId))
                        Glyph(if (state.playing) Icons.Pause else Icons.Play, Light, size = 52.dp)
                    }
                    IconKey(Icons.Next, "Next", Modifier.size(60.dp), Light, 32.dp, state.hasNext, door::next)
                }

                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(pad.only(top = false)).padding(horizontal = edge).padding(bottom = if (wide) 2.dp else 10.dp)) {
                    if (!state.live) {
                        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Clock({ clock(position()) }, print.clock.lit(), Light)
                            state.chapterAt(position)?.let {
                                Words("  ·  $it", print.small.lit(), Modifier.weight(1f), color = Soft, lines = 1)
                            } ?: Spacer(Modifier.weight(1f))
                            Clock({ "−" + clock((state.durationMs - position()).coerceAtLeast(0)) }, print.clock.lit(), Soft)
                        }
                        Timeline(state, position, buffered, Modifier.padding(horizontal = 12.dp), door)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconKey(Icons.Lock, "Lock the screen", tint = Light, onClick = { door.lock(true) })
                        Row(
                            Modifier.height(48.dp).press(label = "Speed", onClick = door::speed).padding(horizontal = 10.dp).semantics { contentDescription = "Speed ${speedName(state.speed)}" },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Glyph(Icons.Speed, Light)
                            if (state.speed != 1f) Words(speedName(state.speed), print.clock.lit(), Modifier.padding(start = 6.dp), color = Light, lines = 1)
                        }
                        Spacer(Modifier.weight(1f))
                        if (state.canPip) IconKey(Icons.Pip, "Small window", tint = Light, onClick = door::pip)
                        IconKey(Icons.Rotate, "Turn", tint = Light, onClick = door::rotate)
                        IconKey(Icons.Fit, "Fit or fill", tint = Light, onClick = door::fit)
                    }
                }
            }
        }
        AnimatedVisibility(state.locked && state.shown, Modifier.align(Alignment.BottomCenter).padding(pad.only(top = false)).padding(bottom = 26.dp), fadeIn(), fadeOut()) {
            Row(
                Modifier.press(label = "Unlock", corner = 24.dp) { door.lock(false) }.background(Color(0xCC101814), RoundedCornerShape(24.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(Icons.Lock, Light, size = 20.dp)
                Words("Unlock", print.title, Modifier.padding(start = 10.dp), color = Light)
            }
        }
        if (state.waiting && !state.shown) Reel(Modifier.align(Alignment.Center).size(64.dp), Light)
        FeelLayer(feel, pad)
    }
}

private fun GlassState.chapterAt(position: () -> Long): String? {
    if (chapters.size < 2) return null
    val p = position()
    return chapters.lastOrNull { it.startMs <= p }?.title?.takeIf { it.isNotBlank() }
}

@Composable
private fun Clock(text: () -> String, style: TextStyle, color: Color) = Words(text(), style, color = color, lines = 1)

@Composable
private fun PaddingValues.only(top: Boolean): PaddingValues {
    val dir = androidx.compose.ui.platform.LocalLayoutDirection.current
    return PaddingValues(
        start = calculateLeftPadding(dir), end = calculateRightPadding(dir),
        top = if (top) calculateTopPadding() else 0.dp, bottom = if (top) 0.dp else calculateBottomPadding(),
    )
}

fun speedName(speed: Float): String {
    val t = Math.round(speed * 100)
    return when {
        t % 100 == 0 -> "${t / 100}×"
        t % 10 == 0 -> "${t / 100}.${t / 10 % 10}×"
        else -> "${t / 100}.${(t % 100).toString().padStart(2, '0')}×"
    }
}

/** The line of the film. Chapters are gaps in it, a loop is a bright stretch, and dragging moves the film itself. */
@Composable
private fun Timeline(state: GlassState, position: () -> Long, buffered: () -> Long, modifier: Modifier, door: GlassDoor) {
    val paper = paperFor(state.paperId)
    var held by remember { mutableStateOf(false) }
    val thick by animateFloatAsState(if (held) 8f else 4f)
    val total = state.durationMs.coerceAtLeast(1)
    val length by rememberUpdatedState(total)
    Canvas(
        modifier.fillMaxWidth().height(34.dp)
            .semantics {
                contentDescription = "Place in the film"
                stateDescription = clock(position())
                progressBarRangeInfo = ProgressBarRangeInfo(position().toFloat() / total, 0f..1f)
                setProgress { door.scrubStart(); door.scrubTo((it * total).toLong()); door.scrubEnd(); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    held = true
                    door.scrubStart()
                    fun at(x: Float) = ((x / size.width).coerceIn(0f, 1f) * length).toLong()
                    door.scrubTo(at(down.position.x))
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.position != change.previousPosition) door.scrubTo(at(change.position.x))
                            change.consume()
                        }
                    } finally {
                        held = false
                        door.scrubEnd()
                    }
                }
            },
    ) {
        val h = thick.dp.toPx()
        val y = size.height / 2 - h / 2
        val gap = 1.5.dp.toPx()
        val now = position().toFloat() / total * size.width
        val ready = buffered().toFloat() / total * size.width
        val cuts = listOf(0f) + state.chapters.map { it.startMs.toFloat() / total * size.width }.filter { it > gap * 2 && it < size.width - gap * 2 } + size.width
        fun stretch(from: Float, to: Float, color: Color) {
            for (i in 0 until cuts.size - 1) {
                val a = maxOf(from, cuts[i] + if (i == 0) 0f else gap)
                val b = minOf(to, cuts[i + 1] - if (i == cuts.size - 2) 0f else gap)
                if (b > a) drawRoundRect(color, Offset(a, y), Size(b - a, h), CornerRadius(h / 2))
            }
        }
        stretch(0f, size.width, Color(0x59F3F7F1))
        if (ready > now) stretch(now, ready, Color(0x59F3F7F1))
        stretch(0f, now, paper)
        state.loop?.let { (a, b) ->
            val from = a.toFloat() / total * size.width
            val to = (b ?: position()).toFloat() / total * size.width
            drawRoundRect(Light, Offset(from, y - 5.dp.toPx()), Size((to - from).coerceAtLeast(2.dp.toPx()), 2.dp.toPx()), CornerRadius(1.dp.toPx()))
        }
        val knob = if (held) 26.dp.toPx() else 18.dp.toPx()
        val w = 5.dp.toPx()
        drawRoundRect(Color(0x80000000), Offset((now - w / 2 - 1.5.dp.toPx()), size.height / 2 - knob / 2 - 1.5.dp.toPx()), Size(w + 3.dp.toPx(), knob + 3.dp.toPx()), CornerRadius(w))
        drawRoundRect(Light, Offset(now - w / 2, size.height / 2 - knob / 2), Size(w, knob), CornerRadius(w / 2))
    }
}

/** Waiting: the leader countdown sweep at the head of a reel. */
@Composable
private fun Reel(modifier: Modifier, color: Color) {
    val turn = androidx.compose.animation.core.rememberInfiniteTransition()
    val at by turn.animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(tween(1100, easing = androidx.compose.animation.core.LinearEasing)))
    Canvas(modifier) {
        val inset = 3.dp.toPx()
        drawArc(color, at - 90f, 80f, false, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}

@Composable
private fun FeelLayer(feel: Feel?, pad: PaddingValues) {
    val print = LocalPrint.current
    val huge = print.marquee.copy(fontSize = 76.sp, lineHeight = 78.sp, letterSpacing = 0.em).lit()
    Box(Modifier.fillMaxSize().padding(pad)) {
        when (feel) {
            is Feel.Scrub -> Column(Modifier.align(Alignment.TopCenter).padding(top = 54.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Words(clock(feel.toMs), huge, color = Light, lines = 1)
                val by = feel.toMs - feel.fromMs
                Words((if (by < 0) "−" else "+") + clock(kotlin.math.abs(by)), print.title.lit(), color = Soft, lines = 1)
            }
            is Feel.Skip -> Words(
                (if (feel.seconds < 0) "−" else "+") + kotlin.math.abs(feel.seconds) + " s", huge,
                Modifier.align(if (feel.seconds < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 56.dp), color = Light, lines = 1,
            )
            is Feel.Light -> Meter(Modifier.align(Alignment.CenterEnd), if (feel.level < 0) Icons.Moon else Icons.Sun, "Brightness", feel.level, -0.5f..1f, 0f)
            is Feel.Loud -> Meter(Modifier.align(Alignment.CenterStart), Icons.Sound, "Volume", feel.level, 0f..2f, 1f)
            is Feel.Fast -> Row(Modifier.align(Alignment.TopCenter).padding(top = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Words(speedName(feel.speed), huge.copy(fontSize = 54.sp, lineHeight = 56.sp), color = Light, lines = 1)
                Words("slide to change", print.small.lit(), Modifier.padding(start = 14.dp), color = Soft)
            }
            is Feel.Zoom -> Words("${feel.percent}%", huge, Modifier.align(Alignment.TopCenter).padding(top = 54.dp), color = Light, lines = 1)
            is Feel.Note -> Words(
                feel.text, print.title, Modifier.align(Alignment.TopCenter).padding(top = 66.dp, start = 24.dp, end = 24.dp).widthIn(max = 440.dp)
                    .background(Color(0xD9101814), RoundedCornerShape(10.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
                color = Light, align = TextAlign.Center,
            )
            null -> Unit
        }
    }
}

/** Drawn on the side away from the finger, so the hand never covers it. */
@Composable
private fun Meter(modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, level: Float, range: ClosedFloatingPointRange<Float>, mark: Float) {
    val print = LocalPrint.current
    Column(modifier.padding(horizontal = 40.dp).width(72.dp).semantics { contentDescription = name; stateDescription = "${Math.round(level * 100)}%" }, horizontalAlignment = Alignment.CenterHorizontally) {
        Words("${Math.round(level * 100)}", print.marquee.copy(fontSize = 44.sp).lit(), color = Light, lines = 1)
        Canvas(Modifier.padding(vertical = 8.dp).width(20.dp).height(132.dp)) {
            fun y(v: Float) = size.height * (1f - (v - range.start) / (range.endInclusive - range.start))
            val w = 6.dp.toPx()
            val x = size.width / 2 - w / 2
            drawRoundRect(Color(0x80101814), Offset(x - 1.dp.toPx(), -1.dp.toPx()), Size(w + 2.dp.toPx(), size.height + 2.dp.toPx()), CornerRadius(w))
            drawRoundRect(Color(0x59F3F7F1), Offset(x, 0f), Size(w, size.height), CornerRadius(w / 2))
            drawRoundRect(Light, Offset(x, y(level)), Size(w, size.height - y(level)), CornerRadius(w / 2))
            if (mark > range.start && mark < range.endInclusive) drawRect(Light, Offset(x - 5.dp.toPx(), y(mark) - 0.75.dp.toPx()), Size(w + 10.dp.toPx(), 1.5.dp.toPx()))
        }
        Glyph(icon, Light)
    }
}
