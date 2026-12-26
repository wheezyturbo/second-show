package app.secondshow.play

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import kotlin.math.abs

/** What fingers on the film can mean. Fractions are of the screen, so every phone feels the same. */
interface Hands {
    fun tap(x: Float, upTime: Long)
    /** False when a hold means nothing right now, and the finger may still turn into a drag. */
    fun holdStart(): Boolean
    fun holdMove(across: Float)
    fun holdEnd()
    fun sideStart(): Boolean
    fun side(fraction: Float)
    fun sideEnd()
    fun upStart(leftHalf: Boolean): Boolean
    fun up(leftHalf: Boolean, fraction: Float)
    fun upEnd(leftHalf: Boolean)
    fun pinch(zoom: Float, pan: Offset)
    fun pinchEnd()
}

private enum class Doing { Nothing, Holding, Side, UpDown, Pinching, Ignoring }

/** One gesture at a time, decided once. A swipe that starts as volume can't turn into a jump half way. */
suspend fun PointerInputScope.watchHands(hands: () -> Hands) = awaitEachGesture {
    val down = awaitFirstDown()
    val h = hands()
    val slop = viewConfiguration.touchSlop * 1.4f
    val rim = 28 * density
    val nearRim = down.position.y < rim || down.position.y > size.height - rim
    val left = down.position.x < size.width / 2
    var doing = Doing.Nothing
    var from = down.position
    val holdAt = down.uptimeMillis + viewConfiguration.longPressTimeoutMillis
    var now = down.uptimeMillis
    var mayHold = true
    while (true) {
        val event = if (doing == Doing.Nothing && mayHold) withTimeoutOrNull((holdAt - now).coerceAtLeast(1)) { awaitPointerEvent() } else awaitPointerEvent()
        if (event == null) {
            mayHold = false
            if (h.holdStart()) doing = Doing.Holding
            continue
        }
        val pressed = event.changes.count { it.pressed }
        now = event.changes.maxOf { it.uptimeMillis }
        if (pressed >= 2 && (doing == Doing.Nothing || doing == Doing.Pinching)) {
            doing = Doing.Pinching
            h.pinch(event.calculateZoom(), event.calculatePan())
            event.changes.forEach { it.consume() }
            continue
        }
        if (pressed == 0) {
            when (doing) {
                Doing.Nothing -> if (event.changes.none { it.isConsumed }) h.tap(down.position.x / size.width, now)
                Doing.Holding -> h.holdEnd()
                Doing.Side -> h.sideEnd()
                Doing.UpDown -> h.upEnd(left)
                Doing.Pinching -> h.pinchEnd()
                Doing.Ignoring -> Unit
            }
            event.changes.forEach { it.consume() }
            break
        }
        val finger = event.changes.firstOrNull { it.id == down.id } ?: continue
        val move = finger.position - from
        when (doing) {
            Doing.Nothing -> if (maxOf(abs(move.x), abs(move.y)) > slop) {
                doing = when {
                    nearRim -> Doing.Ignoring
                    abs(move.x) > abs(move.y) -> if (h.sideStart()) Doing.Side else Doing.Ignoring
                    else -> if (h.upStart(left)) Doing.UpDown else Doing.Ignoring
                }
                from = finger.position
            }
            Doing.Holding -> h.holdMove(move.x / size.width)
            Doing.Side -> h.side(move.x / size.width)
            Doing.UpDown -> h.up(left, -move.y / size.height)
            else -> Unit
        }
        if (doing != Doing.Nothing) finger.consume()
    }
}
