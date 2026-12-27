package app.secondshow.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.secondshow.model.Film
import app.secondshow.model.Folder
import app.secondshow.model.Place
import app.secondshow.model.bytes
import app.secondshow.model.clock
import app.secondshow.model.quality
import app.secondshow.model.span

/** What a film shows of itself in a list. */
data class RowLook(
    val grid: Boolean = false, val columns: Int = 2, val facts: Set<String> = setOf("quality", "size", "folder", "length"),
    val pictures: Boolean = true, val marksNew: Boolean = true, val oneShow: Boolean = false,
)

/** What is on a page of films, wherever they come from. */
data class PageState(
    val title: String,
    val stub: Folder? = null,
    val under: String? = null,
    val branches: List<Folder> = emptyList(),
    val films: List<Film> = emptyList(),
    val places: Map<String, Place> = emptyMap(),
    val next: Film? = null,
    val look: RowLook = RowLook(),
    val rates: Map<String, Pair<Float, Int>> = emptyMap(),
    val chosen: Set<String>? = null,
    val loading: Boolean = false,
    val empty: String = "Nothing here",
    val showFolder: Boolean = false,
    val canSort: Boolean = true,
    val lastSeen: String? = null,
)

interface PageDoor {
    fun back()
    fun sort()
    fun open(folder: Folder)
    fun play(film: Film)
    fun menu(film: Film)
    /** Called when a row comes into view, so what Android doesn't know can be looked up. */
    fun seen(film: Film)
    fun choose(keys: Set<String>?)
    fun act(what: Act)
    val acts: List<Act>
    /** An extra key at the top right, for pages that have one. */
    val more: (() -> Unit)?
}

enum class Act(val label: String, val icon: () -> androidx.compose.ui.graphics.vector.ImageVector) {
    Share("Share", { Icons.Share }), List("Add to a playlist", { Icons.Plus }), Move("Move", { Icons.Move }), Copy("Copy", { Icons.Copy }), Rename("Rename", { Icons.Pencil }),
    Off("Take off this list", { Icons.Minus }), Up("Move up", { Icons.Up }), Down("Move down", { Icons.Down }), Delete("Delete", { Icons.Bin }),
}

/** A page of films: a folder, a playlist, a folder on another computer, or everything watched lately. */
@Composable
fun FilmPage(state: PageState, door: PageDoor, pad: PaddingValues, still: Still) {
    val house = LocalHouse.current
    val print = LocalPrint.current
    val grid = rememberLazyGridState()
    val look = state.look
    val head = 2 + (if (state.next != null) 1 else 0) + state.branches.size
    // Opening a long list lands where someone left off.
    LaunchedEffect(state.title, state.films.isEmpty()) {
        val i = state.films.indexOfFirst { it.key == state.lastSeen }
        if (i > 6 && grid.firstVisibleItemIndex == 0) grid.scrollToItem(head + i - 1)
    }
    Column(Modifier.fillMaxSize().background(house.hall).padding(top = pad.calculateTopPadding() + 10.dp)) {
        if (state.chosen != null) Choosing(state, door) else Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconKey(Icons.Back, "Back", onClick = door::back)
            Spacer(Modifier.weight(1f))
            if (state.films.isNotEmpty()) IconKey(Icons.Check, "Choose several", onClick = { door.choose(emptySet()) })
            if (state.canSort) IconKey(Icons.Sort, "Sort and show", onClick = door::sort)
            door.more?.let { IconKey(Icons.More, "More for ${state.title}", onClick = it) }
        }
        LazyVerticalGrid(
            if (look.grid) GridCells.Fixed(look.columns) else GridCells.Adaptive(330.dp), Modifier.fillMaxSize(), grid,
            contentPadding = PaddingValues(start = if (look.grid) 14.dp else 0.dp, end = if (look.grid) 14.dp else 0.dp, bottom = pad.calculateBottomPadding() + 32.dp),
        ) {
            wide("name") {
                Row(Modifier.padding(start = if (look.grid) 6.dp else 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    state.stub?.let { FolderStub(it); Spacer(Modifier.width(14.dp)) }
                    Column {
                        Words(state.title, print.marquee, Modifier.semantics { heading() }, lines = 2)
                        state.under?.let { Words(it, print.small, color = house.dim, lines = 2) }
                    }
                }
            }
            if (state.next != null) wide("next") {
                val place = state.places[state.next.key]
                Key(
                    (if (place != null) "Carry on" else "Play") + " " + (state.next.name.episodeLabel ?: state.next.name.title),
                    Modifier.padding(horizontal = if (look.grid) 6.dp else 20.dp, vertical = 8.dp).fillMaxWidth(), icon = Icons.Play,
                ) { door.play(state.next) }
            }
            items(state.branches, key = { "b" + it.id }, span = { androidx.compose.foundation.lazy.grid.GridItemSpan(if (look.grid) maxLineSpan else 1) }) { b -> BranchRow(b) { door.open(b) } }
            itemsIndexed(state.films, key = { i, f -> f.key + f.uri + (if (state.canSort) "" else "$i") }) { _, f ->
                LaunchedEffect(f.key) { door.seen(f) }
                val picking = state.chosen
                val on = picking?.contains(f.key)
                fun tap() { if (picking == null) door.play(f) else door.choose(if (on == true) picking - f.key else picking + f.key) }
                fun hold() { if (picking == null) door.choose(setOf(f.key)) else tap() }
                val rate = state.rates[f.key]
                if (look.grid) FilmCard(f, state.places[f.key], look, rate, on, { door.menu(f) }, ::hold, ::tap, still)
                else FilmRow(f, state.places[f.key], state.showFolder, look, rate, on, { door.menu(f) }, ::hold, ::tap, still)
            }
            if (state.films.isEmpty() && state.branches.isEmpty()) wide("none") {
                Words(if (state.loading) "One moment…" else state.empty, print.body, Modifier.padding(20.dp), color = house.dim)
            }
        }
    }
}

@Composable
private fun Choosing(state: PageState, door: PageDoor) {
    val chosen = state.chosen.orEmpty()
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconKey(Icons.Close, "Stop choosing", onClick = { door.choose(null) })
        Words("${chosen.size}", LocalPrint.current.heading, Modifier.padding(start = 2.dp, end = 6.dp))
        val all = chosen.size == state.films.size
        Words(if (all) "None" else "All", LocalPrint.current.title, Modifier.press(corner = 8.dp) { door.choose(if (all) emptySet() else state.films.map { it.key }.toSet()) }.padding(horizontal = 10.dp, vertical = 12.dp), color = LocalHouse.current.lamp)
        Row(Modifier.weight(1f).then(Modifier), horizontalArrangement = Arrangement.End) {
            // Each keeps its own identity, so a screen reader notices when one joins or leaves the row.
            door.acts.forEach { a -> key(a) { IconKey(a.icon(), a.label, tint = if (a == Act.Delete) LocalHouse.current.alarm else LocalHouse.current.ink, size = 22.dp, enabled = chosen.isNotEmpty(), modifier = Modifier.width(42.dp)) { door.act(a) } } }
        }
    }
}

/** A folder inside another, on this phone or on another computer. */
@Composable
fun BranchRow(folder: Folder, onOpen: () -> Unit) {
    val house = LocalHouse.current
    Row(Modifier.fillMaxWidth().press(label = "Open", onClick = onOpen).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(Icons.Dir, paperFor(folder.id).let { if (house.dark) it else house.lamp }, size = 26.dp)
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Words(folder.name, LocalPrint.current.title, lines = 1)
            if (folder.films.isNotEmpty()) Words("${folder.films.size} " + (if (folder.films.size == 1) "film" else "films") + "  ·  " + bytes(folder.size), LocalPrint.current.small, color = house.dim, lines = 1)
        }
        Glyph(Icons.On, house.dim, size = 18.dp)
    }
}

private fun facts(film: Film, place: Place?, look: RowLook, rate: Pair<Float, Int>?, showFolder: Boolean): String = listOfNotNull(
    quality(film.width, film.height).takeIf { "quality" in look.facts }, "HDR".takeIf { film.hdr && "quality" in look.facts },
    rate?.first?.takeIf { it > 0 && "rate" in look.facts }?.let { "${Math.round(it)} fps" },
    when { place?.finished == true -> "Watched"; place != null -> "${span(place.leftMs)} left"; else -> bytes(film.size).takeIf { film.size > 0 && "size" in look.facts } },
    rate?.second?.takeIf { it > 0 && "subtitles" in look.facts }?.let { if (it == 1) "1 subtitle" else "$it subtitles" },
    film.addedAt.takeIf { it > 0 && "date" in look.facts }?.let { java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(it) },
    (if ("path" in look.facts) film.path else film.folderName).takeIf { it.isNotEmpty() && (showFolder && "folder" in look.facts || "path" in look.facts) },
).joinToString("  ·  ")

@Composable
fun FilmRow(film: Film, place: Place?, showFolder: Boolean, look: RowLook, rate: Pair<Float, Int>? = null, chosen: Boolean? = null, onMenu: () -> Unit, onHold: () -> Unit, onPlay: () -> Unit, still: Still) {
    val house = LocalHouse.current
    val print = LocalPrint.current
    val sameShow = look.oneShow
    Row(
        Modifier.fillMaxWidth().press(label = if (chosen == null) "Play" else "Choose", onHold = onHold, onClick = onPlay)
            .semantics { if (chosen != null) stateDescription = if (chosen) "Chosen" else "Not chosen" }
            .then(if (chosen == true) Modifier.background(house.lamp.copy(alpha = 0.14f)) else Modifier).padding(start = 20.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (look.pictures) Picture(film, place, Modifier.width(134.dp), still, "length" in look.facts, look.marksNew && place == null, chosen)
        Column(Modifier.padding(start = if (look.pictures) 14.dp else 0.dp).weight(1f)) {
            val ink = if (place?.finished == true) house.dim else house.ink
            film.name.episodeLabel?.let { Words(it, if (sameShow) print.heading else print.heading.copy(fontSize = print.heading.fontSize * 0.8f, lineHeight = print.heading.lineHeight * 0.8f), color = ink, lines = 1) }
            if (!sameShow || !film.name.isEpisode) Words(film.name.title, print.title, lines = if (film.name.isEpisode) 1 else 2, color = ink)
            val text = facts(film, place, look, rate, showFolder).let { if (!look.pictures && film.durationMs > 0) clock(film.durationMs) + (if (it.isEmpty()) "" else "  ·  $it") else it }
            if (text.isNotEmpty()) Words(text, print.small, color = house.dim, lines = if ("path" in look.facts) 2 else 1)
        }
        if (chosen == null) IconKey(Icons.More, "More for ${film.name.title}", tint = house.dim, onClick = onMenu)
        else if (!look.pictures) Mark(chosen, Modifier.padding(14.dp))
    }
}

@Composable
private fun FilmCard(film: Film, place: Place?, look: RowLook, rate: Pair<Float, Int>?, chosen: Boolean?, onMenu: () -> Unit, onHold: () -> Unit, onPlay: () -> Unit, still: Still) {
    val house = LocalHouse.current
    val print = LocalPrint.current
    Column(Modifier.press(label = if (chosen == null) "Play" else "Choose", onHold = onHold, onClick = onPlay).semantics { if (chosen != null) stateDescription = if (chosen) "Chosen" else "Not chosen" }.padding(6.dp)) {
        if (look.pictures) Picture(film, place, Modifier.fillMaxWidth(), still, "length" in look.facts, look.marksNew && place == null, chosen)
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                val ink = if (place?.finished == true) house.dim else house.ink
                Words(listOfNotNull(film.name.episodeLabel, film.name.title.takeIf { !look.oneShow || !film.name.isEpisode }).joinToString("  "), if (look.columns > 2) print.small else print.title.copy(fontSize = print.body.fontSize), color = ink, lines = 2)
                val text = facts(film, place, look, rate, false)
                if (text.isNotEmpty() && look.columns < 4) Words(text, print.small, color = house.dim, lines = 1)
            }
            if (chosen == null && look.columns < 4) Box(Modifier.size(32.dp).press(corner = 16.dp, onClick = onMenu), contentAlignment = Alignment.Center) { Glyph(Icons.More, house.dim, size = 18.dp) }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
fun Mark(on: Boolean, modifier: Modifier = Modifier) {
    val house = LocalHouse.current
    Box(modifier.size(24.dp).background(if (on) house.lamp else Color(0x99080D0A), CircleShape), contentAlignment = Alignment.Center) { if (on) Glyph(Icons.Check, house.onLamp, size = 16.dp) }
}
