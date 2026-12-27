package app.secondshow.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun Words(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = LocalHouse.current.ink,
    lines: Int = Int.MAX_VALUE,
    align: TextAlign = TextAlign.Start,
) = BasicText(text, modifier, style.copy(color = color, textAlign = align), overflow = TextOverflow.Ellipsis, maxLines = lines)

/** Press feedback for the whole app: the thing gives a little under the finger. A ring shows keyboard focus. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.press(
    label: String? = null,
    enabled: Boolean = true,
    role: Role = Role.Button,
    corner: Dp = 12.dp,
    onHold: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val touches = remember { MutableInteractionSource() }
    val down by touches.collectIsPressedAsState()
    val focused by touches.collectIsFocusedAsState()
    val give by animateFloatAsState(if (down) 0.965f else 1f)
    this
        .graphicsLayer { scaleX = give; scaleY = give; alpha = if (enabled) 1f else 0.35f }
        .then(if (focused) Modifier.border(2.dp, LocalHouse.current.lamp, RoundedCornerShape(corner)) else Modifier)
        .combinedClickable(touches, null, enabled = enabled, onClickLabel = label, role = role, onLongClick = onHold, onClick = onClick)
}

@Composable
fun Glyph(icon: ImageVector, tint: Color, modifier: Modifier = Modifier, size: Dp = 24.dp) =
    Image(rememberVectorPainter(icon), null, modifier.size(size), colorFilter = ColorFilter.tint(tint))

@Composable
fun IconKey(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = LocalHouse.current.ink,
    size: Dp = 24.dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier.size(48.dp).press(enabled = enabled, corner = 24.dp, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Glyph(icon, tint, size = size) }
}

@Composable
fun Key(text: String, modifier: Modifier = Modifier, main: Boolean = true, icon: ImageVector? = null, onClick: () -> Unit) {
    val house = LocalHouse.current
    Row(
        modifier.press(corner = 10.dp, onClick = onClick)
            .then(if (main) Modifier.background(house.lamp, RoundedCornerShape(10.dp)) else Modifier.border(1.dp, house.rail, RoundedCornerShape(10.dp)))
            .heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (main) house.onLamp else house.ink
        if (icon != null) {
            Glyph(icon, c, size = 20.dp)
            Spacer(Modifier.width(8.dp))
        }
        Words(text, LocalPrint.current.title, color = c, lines = 2)
    }
}

/** A row that answers one question. */
@Composable
fun Line(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    icon: ImageVector? = null,
    chosen: Boolean? = null,
    alarm: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val house = LocalHouse.current
    Row(
        modifier.fillMaxWidth().press(enabled = enabled, role = if (chosen != null) Role.RadioButton else Role.Button, onClick = onClick)
            .semantics { if (chosen != null) stateDescription = if (chosen) "Chosen" else "Not chosen" }
            .heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Glyph(icon, if (alarm) house.alarm else house.dim, size = 22.dp)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Words(title, LocalPrint.current.title, color = if (alarm) house.alarm else if (chosen == true) house.lamp else house.ink, lines = 2)
            if (detail != null) Words(detail, LocalPrint.current.small, color = house.dim, lines = 3)
        }
        if (chosen == true) Glyph(Icons.Check, house.lamp, Modifier.padding(start = 12.dp), 20.dp)
    }
}

@Composable
fun Switch(title: String, on: Boolean, modifier: Modifier = Modifier, detail: String? = null, onChange: (Boolean) -> Unit) {
    val house = LocalHouse.current
    val slide by animateFloatAsState(if (on) 1f else 0f)
    Row(
        modifier.fillMaxWidth().press(role = Role.Switch) { onChange(!on) }
            .semantics { stateDescription = if (on) "On" else "Off" }
            .heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Words(title, LocalPrint.current.title)
            if (detail != null) Words(detail, LocalPrint.current.small, color = house.dim)
        }
        Canvas(Modifier.size(44.dp, 26.dp)) {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(house.rail, cornerRadius = r)
            drawRoundRect(house.lamp.copy(alpha = slide), cornerRadius = r)
            val knob = size.height / 2 - 4.dp.toPx()
            val from = size.height / 2
            drawCircle(if (on) house.onLamp else house.dim, knob, Offset(from + (size.width - size.height) * slide, size.height / 2))
        }
    }
}

/** One of a few, side by side. */
@Composable
fun <T> Choices(options: List<Pair<T, String>>, chosen: T, modifier: Modifier = Modifier, onChoose: (T) -> Unit) {
    val house = LocalHouse.current
    Row(modifier.fillMaxWidth().background(house.rail.copy(alpha = 0.55f), RoundedCornerShape(10.dp)).padding(3.dp)) {
        options.forEach { (value, label) ->
            val on = value == chosen
            Box(
                Modifier.weight(1f).press(role = Role.RadioButton, corner = 8.dp) { onChoose(value) }
                    .semantics { stateDescription = if (on) "Chosen" else "Not chosen" }
                    .clip(RoundedCornerShape(8.dp)).background(if (on) house.lamp else Color.Transparent)
                    .defaultMinSize(minHeight = 42.dp).padding(horizontal = 6.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) { Words(label, LocalPrint.current.small, color = if (on) house.onLamp else house.ink, lines = 2, align = TextAlign.Center) }
        }
    }
}

/** A plain slider. Dragging anywhere on the row moves it, and it snaps to [step]. */
@Composable
fun Slide(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    shown: String,
    modifier: Modifier = Modifier,
    rest: Float? = null,
    onChange: (Float) -> Unit,
) {
    val house = LocalHouse.current
    val change by rememberUpdatedState(onChange)
    val now by rememberUpdatedState(value)
    fun snap(v: Float) = (Math.round((v - range.start) / step) * step + range.start).coerceIn(range)
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Words(title, LocalPrint.current.title, Modifier.weight(1f))
            Words(shown, LocalPrint.current.clock, color = if (rest != null && value != rest) house.lamp else house.dim)
        }
        Canvas(
            Modifier.fillMaxWidth().height(40.dp)
                .semantics {
                    contentDescription = title
                    stateDescription = shown
                    progressBarRangeInfo = ProgressBarRangeInfo(value, range)
                    setProgress { change(snap(it)); true }
                }
                .pointerInput(range, step) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        fun at(x: Float) = snap(range.start + (x / size.width).coerceIn(0f, 1f) * (range.endInclusive - range.start))
                        change(at(down.position.x))
                        down.consume()
                        horizontalDrag(down.id) {
                            val v = at(it.position.x)
                            if (v != now) change(v)
                            it.consume()
                        }
                    }
                },
        ) {
            val y = size.height / 2
            val h = 4.dp.toPx()
            fun x(v: Float) = (v - range.start) / (range.endInclusive - range.start) * size.width
            drawRoundRect(house.rail, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h))
            val from = x(rest ?: range.start)
            val to = x(value)
            drawRoundRect(house.lamp, Offset(minOf(from, to), y - h / 2), Size(kotlin.math.abs(to - from), h), CornerRadius(h))
            drawRoundRect(
                house.lamp, Offset((to - 3.dp.toPx()).coerceIn(0f, size.width - 6.dp.toPx()), y - 11.dp.toPx()),
                Size(6.dp.toPx(), 22.dp.toPx()), CornerRadius(3.dp.toPx()),
            )
        }
    }
}

/** One of several, wrapping onto as many lines as it needs. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(options: List<Pair<T, String>>, chosen: (T) -> Boolean, modifier: Modifier = Modifier, onHold: ((T) -> Unit)? = null, onChoose: (T) -> Unit) {
    val house = LocalHouse.current
    androidx.compose.foundation.layout.FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            val on = chosen(value)
            Box(
                Modifier.press(role = Role.RadioButton, corner = 10.dp, onHold = onHold?.let { h -> { h(value) } }) { onChoose(value) }
                    .semantics { stateDescription = if (on) "Chosen" else "Not chosen" }
                    .background(if (on) house.lamp else house.rail.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                    .defaultMinSize(minWidth = 48.dp, minHeight = 42.dp).padding(horizontal = 14.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) { Words(label, LocalPrint.current.small, color = if (on) house.onLamp else house.ink, lines = 1) }
        }
    }
}

private val inks = listOf(0xFFFFFFFF, 0xFFFFE680, 0xFFFFC46B, 0xFF9BE8A8, 0xFF8FD3FF, 0xFFFFA9B8, 0xFFBDBDBD, 0xFF000000).map { it.toInt() }

/** Eight useful colours, and three slides for any other. */
@Composable
fun Colours(title: String, value: Int, onChange: (Int) -> Unit) {
    val house = LocalHouse.current
    var mixing by remember { androidx.compose.runtime.mutableStateOf(false) }
    val solid = value or 0xFF000000.toInt()
    Words(title, LocalPrint.current.title, Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        inks.forEach { c ->
            Box(Modifier.weight(1f).height(48.dp).press(role = Role.RadioButton, corner = 24.dp) { onChange(c and 0xFFFFFF or (value and 0xFF000000.toInt()).let { if (it == 0) 0xFF000000.toInt() else it }) }.semantics { stateDescription = if (c == solid) "Chosen" else "Not chosen"; contentDescription = "Colour #%06X".format(c and 0xFFFFFF) }, contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(28.dp)) {
                    drawCircle(Color(c))
                    drawCircle(house.rail, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                    if (c == solid) drawCircle(house.lamp, size.width / 2 + 3.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                }
            }
        }
        IconKey(Icons.Tune, "Mix a colour", tint = if (mixing || solid !in inks) house.lamp else house.dim) { mixing = !mixing }
    }
    if (mixing) for ((name, shift) in listOf("Red" to 16, "Green" to 8, "Blue" to 0)) {
        val part = value ushr shift and 255
        Slide(name, part.toFloat(), 0f..255f, 1f, "$part") { onChange(value and (255 shl shift).inv() or (Math.round(it) shl shift)) }
    }
}

private val paints = listOf(-1 to "The house's green", 8 to "Red", 32 to "Orange", 48 to "Yellow", 175 to "Teal", 212 to "Blue", 262 to "Violet", 330 to "Pink")

/** The colour the house is painted in: eight to tap, and the whole wheel to slide along. */
@Composable
fun PaintChoice(hue: Int, off: Boolean, onChange: (Int) -> Unit) {
    val house = LocalHouse.current
    val own = if (house.dark) SecondShowHouse else MatineeHouse
    Words("Colour", LocalPrint.current.title, Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        paints.forEach { (h, name) ->
            val on = !off && h == hue
            Box(Modifier.weight(1f).height(48.dp).press(role = Role.RadioButton, corner = 24.dp) { onChange(h) }.semantics { stateDescription = if (on) "Chosen" else "Not chosen"; contentDescription = name }, contentAlignment = Alignment.Center) {
                val paint = if (h < 0) own else painted(own, h)
                Canvas(Modifier.size(28.dp)) {
                    drawCircle(paint.lamp)
                    drawArc(paint.rail, 90f, 180f, true)
                    if (on) drawCircle(house.ink, size.width / 2 + 3.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                }
            }
        }
    }
    Slide("Any colour", (if (hue < 0 || off) 150 else hue).toFloat(), 0f..359f, 1f, if (off) "The phone's" else if (hue < 0) "The house's own" else "") { onChange(Math.round(it)) }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) = Words(text, LocalPrint.current.small, modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = LocalHouse.current.dim)

@Composable
fun Section(text: String, modifier: Modifier = Modifier) =
    Words(text, LocalPrint.current.heading, modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 6.dp))

@Composable
fun Dot(color: Color, modifier: Modifier = Modifier) = Box(modifier.size(3.dp).background(color, CircleShape))
