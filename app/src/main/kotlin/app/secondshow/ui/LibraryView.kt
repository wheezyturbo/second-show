package app.secondshow.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.secondshow.model.Film
import app.secondshow.model.Folder
import app.secondshow.model.Order
import app.secondshow.model.Place
import app.secondshow.model.bytes
import app.secondshow.model.clock
import app.secondshow.model.quality
import app.secondshow.model.span

/** Draws the still for a film. The app passes a real one; the design bench passes a painted one. */
typealias Still = @Composable (Film, Modifier) -> Unit

data class CarryOn(val film: Film, val place: Place)

data class LibraryState(
    val loading: Boolean = false,
    val allowed: Boolean = true,
    val partly: Boolean = false,
    val carryOn: List<CarryOn> = emptyList(),
    val justAdded: List<Film> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val places: Map<String, Place> = emptyMap(),
)

interface LibraryDoor {
    fun allow()
    fun open(folder: Folder)
    fun play(film: Film, among: List<Film>)
    fun menu(film: Film)
    fun folderMenu(folder: Folder)
    fun search()
    fun link()
    fun settings()
    fun addFolder()
}

@Composable
fun LibraryView(state: LibraryState, door: LibraryDoor, pad: PaddingValues, still: Still) {
    val house = LocalHouse.current
    val print = LocalPrint.current
    LazyVerticalGrid(
        GridCells.Adaptive(330.dp),
        Modifier.fillMaxSize().background(house.hall),
        contentPadding = PaddingValues(top = pad.calculateTopPadding() + 10.dp, bottom = pad.calculateBottomPadding() + 32.dp),
    ) {
        wide("top") {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Words("Second Show", print.marquee, Modifier.weight(1f).semantics { heading() }, lines = 1)
                IconKey(Icons.Search, "Search", onClick = door::search)
                IconKey(Icons.Link, "Open a link", onClick = door::link)
                IconKey(Icons.Tune, "Settings", onClick = door::settings)
            }
        }
        if (!state.allowed) {
            wide("ask") { AskForVideos(door::allow, door::addFolder) }
            return@LazyVerticalGrid
        }
        if (state.partly) {
            wide("partly") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Words("You've shared only some videos.", print.small, Modifier.weight(1f), color = house.dim)
                    Key("Share all", main = false, onClick = door::allow)
                }
            }
        }
        if (state.carryOn.isNotEmpty()) {
            wide("carry-title") { Section("Carry on", Modifier.semantics { heading() }) }
            wide("carry") {
                BoxWithConstraints {
                    val ticket = if (state.carryOn.size == 1 && maxWidth < 480.dp) maxWidth - 40.dp else minOf(maxWidth - 64.dp, 340.dp)
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(state.carryOn, key = { it.film.key }) { c ->
                            CarryOnTicket(c.film, c.place, Modifier.width(ticket), { door.menu(c.film) }, { door.play(c.film, emptyList()) }) { m -> still(c.film, m) }
                        }
                    }
                }
            }
        }
        if (state.justAdded.isNotEmpty()) {
            wide("new-title") { Section("Just added", Modifier.semantics { heading() }) }
            wide("new") {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.justAdded, key = { it.key }) { f -> SmallFilm(f, state.places[f.key], { door.menu(f) }, { door.play(f, state.justAdded) }, still) }
                }
            }
        }
        if (state.folders.isNotEmpty()) {
            wide("folder-title") { Section("Folders", Modifier.semantics { heading() }) }
            items(state.folders, key = { it.id }) { FolderRow(it, { door.folderMenu(it) }) { door.open(it) } }
            wide("add") {
                Line("Add a folder", detail = "For hidden folders, and ones Android doesn't list as videos", icon = Icons.Folder, onClick = door::addFolder)
            }
        } else if (!state.loading) {
            wide("empty") {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 32.dp)) {
                    Words("No videos here yet", print.heading)
                    Spacer(Modifier.height(6.dp))
                    Words("Videos on this phone and its memory card show up here by themselves. If yours are in a hidden folder, add it.", print.body, color = house.dim)
                    Spacer(Modifier.height(18.dp))
                    Key("Add a folder", icon = Icons.Folder, onClick = door::addFolder)
                }
            }
        }
    }
}

private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) = item(key, { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun AskForVideos(allow: () -> Unit, add: () -> Unit) {
    val print = LocalPrint.current
    Column(Modifier.padding(horizontal = 20.dp, vertical = 40.dp).widthIn(max = 460.dp)) {
        Words("Your videos, listed here", print.marquee)
        Spacer(Modifier.height(10.dp))
        Words("Second Show needs your OK to list the videos on this phone. It reads videos only, never your other files.", print.body, color = LocalHouse.current.dim)
        Spacer(Modifier.height(22.dp))
        Key("Allow videos", onClick = allow)
        Spacer(Modifier.height(10.dp))
        Key("Pick one folder instead", main = false, onClick = add)
    }
}

@Composable
private fun FolderRow(folder: Folder, onMenu: () -> Unit, onOpen: () -> Unit) {
    val print = LocalPrint.current
    Row(
        Modifier.fillMaxWidth().press(label = "Open", onHold = onMenu, onClick = onOpen).padding(horizontal = 20.dp, vertical = 9.dp)
            .semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FolderStub(folder)
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Words(folder.name, print.title, lines = 1)
            val length = folder.films.sumOf { it.durationMs }
            Words(listOfNotNull(span(length).takeIf { length > 0 }, bytes(folder.size)).joinToString("  ·  "), print.small, color = LocalHouse.current.dim, lines = 1)
        }
    }
}

@Composable
private fun SmallFilm(film: Film, place: Place?, onMenu: () -> Unit, onPlay: () -> Unit, still: Still) {
    Column(Modifier.width(168.dp).press(label = "Play", onHold = onMenu, onClick = onPlay)) {
        Picture(film, place, Modifier.fillMaxWidth(), still)
        Spacer(Modifier.height(7.dp))
        Words(film.name.title, LocalPrint.current.small, lines = 2)
        film.name.episodeLabel?.let { Words(it, LocalPrint.current.small, color = LocalHouse.current.dim, lines = 1) }
    }
}

/** A still with its length, and a line along the foot for how far someone got. */
@Composable
fun Picture(film: Film, place: Place?, modifier: Modifier, still: Still) {
    val house = LocalHouse.current
    Box(modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(7.dp)).background(house.seat)) {
        still(film, Modifier.fillMaxSize())
        if (film.durationMs > 0) {
            Words(
                clock(film.durationMs), LocalPrint.current.clock, color = Color.White, lines = 1,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color(0xB3080D0A), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        if (place != null) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x99000000)))
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(if (place.finished) 1f else place.fraction).height(3.dp).background(paperFor(film.folderId)))
        }
    }
}

@Composable
fun FilmRow(film: Film, place: Place?, showFolder: Boolean, sameShow: Boolean = false, onMenu: () -> Unit, onPlay: () -> Unit, still: Still) {
    val house = LocalHouse.current
    val print = LocalPrint.current
    Row(
        Modifier.fillMaxWidth().press(label = "Play", onHold = onMenu, onClick = onPlay).padding(start = 20.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Picture(film, place, Modifier.width(134.dp), still)
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            val ink = if (place?.finished == true) house.dim else house.ink
            film.name.episodeLabel?.let { Words(it, if (sameShow) print.heading else print.heading.copy(fontSize = print.heading.fontSize * 0.8f, lineHeight = print.heading.lineHeight * 0.8f), color = ink, lines = 1) }
            if (!sameShow || !film.name.isEpisode) Words(film.name.title, print.title, lines = if (film.name.isEpisode) 1 else 2, color = ink)
            val facts = listOfNotNull(
                quality(film.width, film.height), "HDR".takeIf { film.hdr },
                when { place?.finished == true -> "Watched"; place != null -> "${span(place.leftMs)} left"; else -> bytes(film.size).takeIf { film.size > 0 } },
                film.folderName.takeIf { showFolder },
            )
            Words(facts.joinToString("  ·  "), print.small, color = house.dim, lines = 1)
        }
        IconKey(Icons.More, "More for ${film.name.title}", tint = house.dim, onClick = onMenu)
    }
}

@Composable
fun FolderView(
    folder: Folder,
    films: List<Film>,
    places: Map<String, Place>,
    next: Film?,
    pad: PaddingValues,
    onBack: () -> Unit,
    onSort: () -> Unit,
    onMenu: (Film) -> Unit,
    onPlay: (Film) -> Unit,
    still: Still,
) {
    val print = LocalPrint.current
    // A folder that holds one show needn't print its name on every row.
    val oneShow = remember(films) { films.size > 1 && films.all { it.name.isEpisode } && films.distinctBy { it.name.showKey }.size == 1 }
    LazyVerticalGrid(
        GridCells.Adaptive(330.dp),
        Modifier.fillMaxSize().background(LocalHouse.current.hall),
        contentPadding = PaddingValues(top = pad.calculateTopPadding() + 10.dp, bottom = pad.calculateBottomPadding() + 32.dp),
    ) {
        wide("top") {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconKey(Icons.Back, "Back", onClick = onBack)
                Spacer(Modifier.weight(1f))
                IconKey(Icons.Sort, "Sort", onClick = onSort)
            }
        }
        wide("name") {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                FolderStub(folder)
                Words(folder.name, print.marquee, Modifier.padding(start = 14.dp).semantics { heading() }, lines = 2)
            }
        }
        if (next != null) {
            wide("next") {
                val place = places[next.key]
                Key(
                    (if (place != null) "Carry on" else "Play") + " " + (next.name.episodeLabel ?: next.name.title),
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), icon = Icons.Play,
                ) { onPlay(next) }
            }
        }
        items(films, key = { it.key + it.uri }) { FilmRow(it, places[it.key], false, oneShow, { onMenu(it) }, { onPlay(it) }, still) }
    }
}

@Composable
fun SearchView(
    query: String,
    found: List<Film>,
    places: Map<String, Place>,
    pad: PaddingValues,
    onQuery: (String) -> Unit,
    onBack: () -> Unit,
    onMenu: (Film) -> Unit,
    onPlay: (Film) -> Unit,
    still: Still,
) {
    val house = LocalHouse.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(Modifier.fillMaxSize().background(house.hall).padding(top = pad.calculateTopPadding() + 10.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            IconKey(Icons.Back, "Back", onClick = onBack)
            Entry(query, "Film, show or folder", Modifier.weight(1f).focusRequester(focus), onChange = onQuery)
        }
        LazyVerticalGrid(GridCells.Adaptive(330.dp), contentPadding = PaddingValues(top = 12.dp, bottom = pad.calculateBottomPadding() + 32.dp)) {
            items(found, key = { it.key + it.uri }) { FilmRow(it, places[it.key], true, false, { onMenu(it) }, { onPlay(it) }, still) }
            if (query.isNotBlank() && found.isEmpty()) {
                wide("none") { Words("Nothing called “$query”", LocalPrint.current.body, Modifier.padding(20.dp), color = house.dim) }
            }
        }
    }
}

@Composable
fun Entry(value: String, hint: String, modifier: Modifier = Modifier, ime: ImeAction = ImeAction.Search, onDone: () -> Unit = {}, onChange: (String) -> Unit) {
    val house = LocalHouse.current
    val print = LocalPrint.current
    BasicTextField(
        value, onChange, modifier.fillMaxWidth().semantics { contentDescription = hint },
        textStyle = print.body.copy(color = house.ink), singleLine = true, cursorBrush = SolidColor(house.lamp),
        keyboardOptions = KeyboardOptions(imeAction = ime, autoCorrectEnabled = false),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onAny = { onDone() }),
        decorationBox = { inner ->
            Box(Modifier.background(house.seat, RoundedCornerShape(10.dp)).heightIn(min = 48.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Words(hint, print.body, color = house.dim, lines = 1)
                inner()
            }
        },
    )
}

/** A panel that comes up from the foot of a phone, or in from the side of a wide screen. */
@Composable
fun Sheet(open: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val house = LocalHouse.current
    BoxWithConstraints(modifier.fillMaxSize()) {
        val side = maxWidth > maxHeight
        AnimatedVisibility(open, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
            Box(
                Modifier.fillMaxSize().background(Color(if (side) 0x40000000 else 0x99000000))
                    .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close", onClick = onClose),
            )
        }
        AnimatedVisibility(
            open, Modifier.align(if (side) Alignment.CenterEnd else Alignment.BottomCenter),
            enter = if (side) androidx.compose.animation.slideInHorizontally { it } else androidx.compose.animation.slideInVertically { it },
            exit = if (side) androidx.compose.animation.slideOutHorizontally { it } else androidx.compose.animation.slideOutVertically { it },
        ) {
            val shape = if (side) RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp) else RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
            Box(
                (if (side) Modifier.width(380.dp).fillMaxSize() else Modifier.fillMaxWidth().widthIn(max = 640.dp).heightIn(max = this@BoxWithConstraints.maxHeight * 0.82f))
                    .clip(shape).background(house.seat)
                    .pointerInput(Unit) { detectTapGestures { } },
            ) { content() }
        }
    }
}

@Composable
fun OrderList(order: Order, onChoose: (Order) -> Unit) = Column(Modifier.padding(vertical = 8.dp)) {
    Section("Sort this folder")
    Order.entries.forEach { Line(it.label, chosen = it == order) { onChoose(it) } }
}
