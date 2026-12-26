package app.secondshow.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.secondshow.model.Film
import app.secondshow.model.Folder
import app.secondshow.model.Place
import app.secondshow.model.span

/** A ticket with a bite out of both edges where it tears, [tear] of the way across. */
class TicketShape(private val tear: Float, private val corner: Dp = 9.dp, private val bite: Dp = 7.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val card = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(corner.toPx()))) }
        val x = size.width * tear
        val r = bite.toPx()
        val bites = Path().apply {
            addOval(Rect(Offset(x, 0f), r))
            addOval(Rect(Offset(x, size.height), r))
        }
        Outline.Generic(Path().apply { op(card, bites, PathOperation.Difference) })
    }
}

/**
 * A film someone is part way through. The tear moves right as they watch, so what is left of the
 * paper is what is left of the film.
 */
@Composable
fun CarryOnTicket(film: Film, place: Place, modifier: Modifier = Modifier, onMenu: () -> Unit, onPlay: () -> Unit, still: @Composable (Modifier) -> Unit) {
    val print = LocalPrint.current
    val paper = paperFor(film.folderId.ifEmpty { film.name.showKey })
    val tear = 0.34f + 0.40f * place.fraction
    BoxWithConstraints(
        modifier.height(158.dp).press(label = "Carry on", onHold = onMenu, onClick = onPlay).clip(TicketShape(tear)).background(paper)
            .semantics(mergeDescendants = true) { contentDescription = "${film.name.title}, ${span(place.leftMs)} left" },
    ) {
        val picture = maxWidth * tear
        Box(Modifier.width(picture).fillMaxHeight()) {
            still(Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xD9080D0A))))
            Column(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 12.dp, bottom = 12.dp)) {
                film.name.episodeLabel?.let { Words(it, print.heading, color = paper, lines = 1) }
                Words(film.name.title, print.title, color = Color.White, lines = 2)
            }
        }
        Perforation(Modifier.offset(x = picture).fillMaxHeight(), PaperInk.copy(alpha = 0.45f))
        Column(
            Modifier.align(Alignment.CenterEnd).width(maxWidth - picture).fillMaxHeight().padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            val (big, unit) = left(place.leftMs)
            Words(big, print.marquee.copy(fontSize = 58.sp, lineHeight = 54.sp, letterSpacing = 0.em), color = PaperInk, lines = 1, align = TextAlign.Center)
            Words(unit, print.small, color = PaperInk.copy(alpha = 0.75f), lines = 1, align = TextAlign.Center)
            Spacer(Modifier.weight(1f))
        }
    }
}

private fun left(ms: Long): Pair<String, String> {
    val min = (ms + 59_999) / 60_000
    return if (min < 60) "$min" to "min left" else "${min / 60}:${(min % 60).toString().padStart(2, '0')}" to "hours left"
}

@Composable
private fun Perforation(modifier: Modifier, color: Color) = Canvas(modifier.width(1.dp)) {
    val gap = 6.dp.toPx()
    var y = 13.dp.toPx()
    while (y < size.height - 12.dp.toPx()) {
        drawCircle(color, 1.1.dp.toPx(), Offset(0f, y))
        y += gap
    }
}

/** The stub that stands for a folder: its own paper, and how many films are in it. */
@Composable
fun FolderStub(folder: Folder, modifier: Modifier = Modifier) {
    val count = folder.films.size
    Row(modifier.size(70.dp, 50.dp).clip(TicketShape(0.80f, 7.dp, 4.5.dp)).background(paperFor(folder.id)), verticalAlignment = Alignment.CenterVertically) {
        Words(
            "$count", LocalPrint.current.heading.copy(fontSize = if (count > 999) 24.sp else 31.sp, lineHeight = 34.sp),
            Modifier.width(56.dp), color = PaperInk, lines = 1, align = TextAlign.Center,
        )
        Canvas(Modifier.fillMaxHeight().width(1.dp)) {
            var y = 8.dp.toPx()
            while (y < size.height - 7.dp.toPx()) {
                drawCircle(PaperInk.copy(alpha = 0.5f), 0.9.dp.toPx(), Offset(0f, y))
                y += 5.dp.toPx()
            }
        }
    }
}
