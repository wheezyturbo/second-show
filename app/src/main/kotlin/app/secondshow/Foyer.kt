package app.secondshow

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.secondshow.data.Arrange
import app.secondshow.data.Playlist
import app.secondshow.data.Playlists
import app.secondshow.data.Shelves
import app.secondshow.library.Files
import app.secondshow.library.Library
import app.secondshow.library.Stills
import app.secondshow.library.Subtitles
import app.secondshow.model.Film
import app.secondshow.model.Folder
import app.secondshow.model.NaturalOrder
import app.secondshow.model.Order
import app.secondshow.model.Place
import app.secondshow.model.branch
import app.secondshow.model.span
import app.secondshow.model.sortedFor
import app.secondshow.net.Net
import app.secondshow.net.NetFile
import app.secondshow.net.Spot
import app.secondshow.play.PlayerActivity
import app.secondshow.ui.Act
import app.secondshow.ui.CarryOn
import app.secondshow.ui.Chips
import app.secondshow.ui.Choices
import app.secondshow.ui.Entry
import app.secondshow.ui.FilmPage
import app.secondshow.ui.Hint
import app.secondshow.ui.IconKey
import app.secondshow.ui.Icons
import app.secondshow.ui.Key
import app.secondshow.ui.LibraryDoor
import app.secondshow.ui.LibraryState
import app.secondshow.ui.LibraryView
import app.secondshow.ui.Line
import app.secondshow.ui.LocalHouse
import app.secondshow.ui.LocalPrint
import app.secondshow.ui.PageDoor
import app.secondshow.ui.PageState
import app.secondshow.ui.RowLook
import app.secondshow.ui.SearchView
import app.secondshow.ui.Section
import app.secondshow.ui.Sheet
import app.secondshow.ui.Shortcut
import app.secondshow.ui.Slide
import app.secondshow.ui.Still
import app.secondshow.ui.Switch
import app.secondshow.ui.Words
import app.secondshow.ui.paperFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The sheets that can come up over a page. */
private sealed interface Over {
    data class OfFilm(val film: Film) : Over
    data class OfFolder(val folder: Folder) : Over
    data class Sort(val folder: String) : Over
    data class Details(val film: Film) : Over
    data class ToList(val films: List<Film>) : Over
    data class ToFolder(val films: List<Film>, val copy: Boolean) : Over
    data class Rename(val film: Film) : Over
    data class OfSpot(val spot: Spot) : Over
    data class OfList(val list: Playlist) : Over
    data class Name(val list: Playlist) : Over
    data object Arrange : Over
    data object NewList : Over
    data object Link : Over
}

@Composable
fun rowLook(app: App): RowLook {
    val p = app.prefs
    val shelves by p.shelves.live.collectAsState()
    val columns by p.columns.live.collectAsState()
    val facts by p.rowFacts.live.collectAsState()
    val pictures by p.pictures.live.collectAsState()
    val marksNew by p.marksNew.live.collectAsState()
    return RowLook(shelves == Shelves.Grid, columns, facts, pictures, marksNew)
}

@Composable
fun Foyer(app: App, activity: MainActivity) {
    val shelf by app.library.shelf.collectAsState()
    val places by app.history.places.collectAsState()
    val spots by app.spots.all.collectAsState()
    val lists by app.playlists.all.collectAsState()
    // The pages someone went through, so Back goes back one.
    var trail by rememberSaveable { mutableStateOf(listOf("home")) }
    val page = trail.last()
    fun go(to: String) { trail = trail + to }
    fun leave() { if (trail.size > 1) trail = trail.dropLast(1) }
    var query by rememberSaveable { mutableStateOf("") }
    var over by remember { mutableStateOf<Over?>(null) }
    var last by remember { mutableStateOf<Over?>(null) }
    if (over != null) last = over
    var chosen by remember(page) { mutableStateOf<Set<String>?>(null) }
    var access by remember { mutableStateOf(app.library.access()) }
    val pad = WindowInsets.safeDrawing.asPaddingValues()
    val still: Still = remember { { film, m -> StillPicture(app.stills, film, m) } }
    val look = rowLook(app)
    val scope = rememberCoroutineScope()
    val seen by app.probe.seen.collectAsState()
    val rates = remember(seen) { seen.mapValues { it.value.rate to it.value.subtitles } }

    LaunchedEffect(shelf) { access = app.library.access() }
    LaunchedEffect(activity.wanted.value) { activity.wanted.value?.let { trail = if (it == "mpv") listOf("home", "settings", it) else listOf("home", it); activity.wanted.value = null } }

    var news by remember { mutableStateOf<String?>(null) }
    val told by app.files.news.collectAsState()
    LaunchedEffect(told) { told?.let { news = it; app.files.news.value = null } }
    LaunchedEffect(news) { if (news != null) { delay(3500); news = null } }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val before = access
        access = app.library.access()
        app.library.refresh()
        // Android stops showing the question after two refusals. The only door left is its own settings page.
        if (access == Library.Access.None && before == Library.Access.None && !activity.shouldShowRequestPermissionRationale(permissions().first())) {
            runCatching { activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null))) }
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { if (it != null) app.library.addPicked(it) }
    var work by remember { mutableStateOf<Files.Work?>(null) }
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r -> val w = work; work = null; if (r.resultCode == Activity.RESULT_OK && w != null) app.files.go(w) }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val pickList = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) scope.launch { takeList(app, u.toString()) { news = it } } }
    var saving by remember { mutableStateOf<Playlist?>(null) }
    val saveList = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { u -> val p = saving; if (u != null && p != null) runCatching { activity.contentResolver.openOutputStream(u)!!.use { it.write(Playlists.m3u(p).toByteArray()) } } }

    fun doing(w: Files.Work) {
        over = null
        chosen = null
        val question = runCatching { app.files.question(w) }.getOrNull()
        if (question == null) app.files.go(w) else { work = w; runCatching { allow.launch(IntentSenderRequest.Builder(question).build()) } }
    }

    fun share(films: List<Film>) {
        val uris = ArrayList(films.filter { it.uri.startsWith("content://") }.map { Uri.parse(it.uri) })
        if (uris.isEmpty()) { news = "Only films on this phone can be shared"; return }
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        runCatching { activity.startActivity(Intent.createChooser(send.setType("video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) }
    }

    fun order(folder: String) = app.prefs.order(folder).value to app.prefs.back(folder).value

    fun play(film: Film, among: List<Film>, fromStart: Boolean = false) {
        app.playback.open(film, among.ifEmpty { shelf.folders.firstOrNull { it.id == film.folderId }?.let { f -> order(f.id).let { (o, b) -> f.films.sortedFor(o, b) } } ?: listOf(film) }, fromStart)
        PlayerActivity.start(activity)
    }

    val door = remember(shelf) {
        object : LibraryDoor {
            override fun allow() = ask.launch(permissions())
            override fun open(folder: Folder) = go(if (folder.id.startsWith("branch:")) folder.id else "folder:" + folder.id)
            override fun play(film: Film, among: List<Film>) = play(film, if (film.folderId.isEmpty()) listOf(film) else emptyList())
            override fun menu(film: Film) { over = Over.OfFilm(film) }
            override fun folderMenu(folder: Folder) { over = Over.OfFolder(folder) }
            override fun search() = go("search")
            override fun link() { over = Over.Link }
            override fun settings() = go("settings")
            override fun addFolder() { runCatching { pickFolder.launch(null) } }
            override fun arrange() { over = Over.Arrange }
            override fun spot(id: String) = go("net:$id:/")
            override fun spotMenu(id: String) { app.spots.find(id)?.let { over = Over.OfSpot(it) } }
            override fun addSpot() = go("spot:")
            override fun playlist(id: String) = go("list:$id")
            override fun playlistMenu(id: String) { app.playlists.find(id)?.let { over = Over.OfList(it) } }
            override fun addPlaylist() { over = Over.NewList }
            override fun history() = go("history")
        }
    }

    BackHandler(trail.size > 1 || over != null || chosen != null) { if (over != null) over = null else if (chosen != null) chosen = null else leave() }

    /** A page of films with everything that can be done to them. */
    @Composable
    fun Films(state: PageState, films: List<Film>, sortId: String, listId: String? = null, onOpen: (Folder) -> Unit = {}, onMore: (() -> Unit)? = null) {
        val picked = films.filter { it.key in chosen.orEmpty() }
        val one = remember(films) { films.size > 1 && films.all { it.name.isEpisode } && films.distinctBy { it.name.showKey }.size == 1 }
        FilmPage(
            state.copy(films = films, places = places, look = look.copy(oneShow = one), rates = rates, chosen = chosen, lastSeen = films.filter { places[it.key]?.finished == false }.maxByOrNull { places[it.key]!!.seenAt }?.key),
            object : PageDoor {
                override fun back() = leave()
                override fun sort() { over = Over.Sort(sortId) }
                override fun open(folder: Folder) = onOpen(folder)
                override fun play(film: Film) = play(film, films)
                override fun menu(film: Film) { over = Over.OfFilm(film) }
                override fun seen(film: Film) { if ("rate" in look.facts || "subtitles" in look.facts) app.probe.want(film) }
                override fun choose(keys: Set<String>?) { chosen = keys }
                override val more = onMore
                override val acts: List<Act> get() = buildList {
                    if (listId != null) { if (picked.size == 1) { add(Act.Up); add(Act.Down) }; add(Act.Off) }
                    if (listId == null && films.any { it.uri.startsWith("content://") }) add(Act.Share)
                    add(Act.List)
                    if (listId == null) {
                        if (app.files.canMove(films)) add(Act.Move)
                        if (app.files.canCopy(films)) add(Act.Copy)
                        if (picked.size == 1 && app.files.canChange(picked)) add(Act.Rename)
                        if (app.files.canChange(films)) add(Act.Delete)
                    }
                }
                override fun act(what: Act) {
                    when (what) {
                        Act.Share -> { share(picked); chosen = null }
                        Act.List -> over = Over.ToList(picked)
                        Act.Move -> over = Over.ToFolder(picked, false)
                        Act.Copy -> over = Over.ToFolder(picked, true)
                        Act.Rename -> picked.firstOrNull()?.let { over = Over.Rename(it) }
                        Act.Delete -> doing(Files.Work.Delete(picked))
                        Act.Off -> { app.playlists.change(listId!!) { p -> p.copy(films = p.films.filter { f -> picked.none { it.uri == f.uri } }) }; chosen = null }
                        Act.Up, Act.Down -> app.playlists.change(listId!!) { p ->
                            val i = p.films.indexOfFirst { it.key == picked[0].key }
                            val to = i + if (what == Act.Up) -1 else 1
                            if (i < 0 || to !in p.films.indices) p else p.copy(films = p.films.toMutableList().apply { add(to, removeAt(i)) })
                        }
                    }
                }
            },
            pad, still,
        )
    }

    Box(Modifier.fillMaxSize().background(LocalHouse.current.hall)) {
        val folder = if (page.startsWith("folder:")) shelf.folders.firstOrNull { "folder:" + it.id == page } else null
        when {
            folder != null -> {
                val o by app.prefs.order(folder.id).live.collectAsState()
                val b by app.prefs.back(folder.id).live.collectAsState()
                val films = remember(folder, o, b) { folder.films.sortedFor(o, b) }
                val next = remember(films, places) { nextUp(films, places) }
                Films(PageState(folder.name, stub = folder, next = next), films, folder.id, onMore = { over = Over.OfFolder(folder) })
            }
            page.startsWith("branch:") -> {
                val path = page.removePrefix("branch:")
                val o by app.prefs.order(page).live.collectAsState()
                val b by app.prefs.back(page).live.collectAsState()
                val here = remember(shelf, path) { branch(shelf.films, path) }
                val films = remember(here, o, b) { here.films.sortedFor(o, b) }
                Films(PageState(here.path.substringAfterLast('/').ifEmpty { "This phone" }, under = here.path.takeIf { '/' in it }, branches = here.branches), films, page, onOpen = { go(it.id) })
            }
            page.startsWith("list:") -> {
                val list = lists.firstOrNull { "list:" + it.id == page }
                if (list == null) LaunchedEffect(page) { leave() } else {
                    // A film that moved on this phone is found again by what it is.
                    val films = remember(list, shelf) { list.films.map { f -> shelf.film(f.key)?.takeIf { !f.uri.startsWith("http") } ?: f } }
                    Films(PageState(list.name, under = listOfNotNull(if (films.size == 1) "1 film" else "${films.size} films", films.sumOf { it.durationMs }.takeIf { it > 0 }?.let(::span)).joinToString("  ·  "), next = nextUp(films, places), showFolder = true, canSort = false, empty = "Hold a film in any folder to put it here."), films, page, list.id, onMore = { over = Over.OfList(list) })
                }
            }
            page == "history" -> {
                val films = remember(places, shelf) { places.values.sortedByDescending { it.seenAt }.mapNotNull { shelf.film(it.key) ?: app.history.visitor(it.key) }.take(300) }
                Films(PageState("Watched lately", showFolder = true, canSort = false), films, page)
            }
            page.startsWith("net:") -> {
                val (id, path) = page.removePrefix("net:").split(':', limit = 2)
                val spot = spots.firstOrNull { it.id == id }
                if (spot == null) LaunchedEffect(page) { leave() } else {
                    var again by remember { mutableStateOf(0) }
                    val got by produceState<Result<List<NetFile>>?>(null, page, again, spot) { value = withContext(Dispatchers.IO) { runCatching { app.net.list(spot, path) } } }
                    val o by app.prefs.order("net:$id").live.collectAsState()
                    val b by app.prefs.back("net:$id").live.collectAsState()
                    val all = got?.getOrNull().orEmpty()
                    val films = remember(all, o, b) { all.filter { !it.dir && Library.isFilm(it.name, "") }.map { app.net.film(spot, path, it) }.sortedFor(o, b) }
                    val dirs = remember(all) { all.filter { it.dir }.map { Folder("net:$id:${it.path}", it.name, emptyList()) } }
                    val trouble = got?.exceptionOrNull()
                    if (trouble != null) NetTrouble(spot, trouble, pad, { leave() }, { go("spot:$id") }) { again++ }
                    else Films(PageState(path.trimEnd('/').substringAfterLast('/').ifEmpty { spot.title }, under = spot.title.takeIf { path != "/" }, branches = dirs, loading = got == null, next = nextUp(films, places), empty = "No videos in this folder."), films, "net:$id", onOpen = { go(it.id) })
                }
            }
            page.startsWith("spot:") -> SpotPage(app, spots.firstOrNull { "spot:" + it.id == page }, pad, { leave() }) { leave(); if (page == "spot:") go("net:${it.id}:/") }
            page == "search" -> {
                val found = remember(query, shelf) { find(query, shelf.films) }
                SearchView(query, found, places, pad, { query = it }, { leave() }, { over = Over.OfFilm(it) }, { play(it, emptyList()) }, still, look.copy(grid = false))
            }
            page == "settings" || page.startsWith("settings:") || page == "mpv" || page == "keys" ->
                SettingsPages(app, activity, page, pad, { leave() }, ::go) { if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS) }
            else -> {
                if (page != "home") LaunchedEffect(page, shelf) { if (!shelf.loading) leave() }
                val arrange by app.prefs.arrange.live.collectAsState()
                val turned by app.prefs.arrangeBack.live.collectAsState()
                val tree by app.prefs.tree.live.collectAsState()
                val state = remember(shelf, places, access, spots, lists, arrange, turned, tree) {
                    home(app, arranged(shelf.folders, arrange, turned), places, access, shelf.loading).copy(
                        folders = if (tree) branch(shelf.films, "").let { b -> if (b.path.isEmpty()) b.branches else listOf(Folder("branch:" + b.path, b.path, shelf.films)) } else arranged(shelf.folders, arrange, turned),
                        spots = spots.map { Shortcut(it.id, it.title, it.under) },
                        playlists = lists.map { Shortcut(it.id, it.name, listOfNotNull(if (it.films.size == 1) "1 film" else "${it.films.size} films", it.films.sumOf { f -> f.durationMs }.takeIf { d -> d > 0 }?.let(::span)).joinToString("  ·  ")) },
                        seen = places.keys.count { shelf.film(it) != null || app.history.visitor(it) != null }, tree = tree,
                    )
                }
                LibraryView(state, door, pad, still)
            }
        }

        val going by app.files.going.collectAsState()
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = pad.calculateBottomPadding() + 16.dp, start = 20.dp, end = 20.dp).widthIn(max = 480.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            going?.let { g ->
                Column(Modifier.fillMaxWidth().background(LocalHouse.current.seat, RoundedCornerShape(12.dp)).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Words(g.title, LocalPrint.current.small, Modifier.weight(1f), lines = 1)
                        IconKey(Icons.Close, "Stop copying") { app.files.stopCopy() }
                    }
                    Box(Modifier.fillMaxWidth().height(4.dp).padding(end = 8.dp).background(LocalHouse.current.rail)) { Box(Modifier.fillMaxWidth(g.done.coerceIn(0f, 1f)).height(4.dp).background(LocalHouse.current.lamp)) }
                }
            }
            news?.let { Words(it, LocalPrint.current.title, Modifier.padding(top = 8.dp).background(LocalHouse.current.lamp, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 12.dp), color = LocalHouse.current.onLamp) }
        }

        Sheet(over != null, { over = null }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(bottom = 14.dp)) {
                when (val o = last) {
                    is Over.OfFilm -> {
                        val f = o.film
                        val place = places[f.key]
                        val far = Net.isNet(f.uri) || f.uri.startsWith("http")
                        Section(listOfNotNull(f.name.title, f.name.episodeLabel).joinToString("  "))
                        Line("Play from the start", icon = Icons.Restart) { over = null; play(f, emptyList(), true) }
                        if (place != null) Line(if (place.finished) "Mark as not watched" else "Forget my place", icon = Icons.Close) { over = null; app.history.forget(f.key) }
                        if (place?.finished != true && (f.durationMs > 60_000 || far)) Line("Mark as watched", icon = Icons.Check) { over = null; app.history.save(f, 0, f.durationMs, true) }
                        Line("Add to a playlist", icon = Icons.Plus) { over = Over.ToList(listOf(f)) }
                        Line("Details", icon = Icons.Info) { over = Over.Details(f) }
                        if (f.uri.startsWith("content://")) Line("Share", icon = Icons.Share) { over = null; share(listOf(f)) }
                        if (app.files.canChange(listOf(f))) Line("Rename", icon = Icons.Pencil) { over = Over.Rename(f) }
                        if (app.files.canMove(listOf(f))) Line("Move to another folder", icon = Icons.Move) { over = Over.ToFolder(listOf(f), false) }
                        if (app.files.canCopy(listOf(f))) Line(if (Net.isNet(f.uri)) "Copy to this phone" else "Copy to another folder", icon = Icons.Copy) { over = Over.ToFolder(listOf(f), true) }
                        if (app.files.canChange(listOf(f))) Line("Delete", detail = if (f.uri.startsWith("content://media/")) "Android asks you once more" else "The file is gone for good", icon = Icons.Bin, alarm = true) { doing(Files.Work.Delete(listOf(f))) }
                    }
                    is Over.OfFolder -> {
                        Section(o.folder.name)
                        Line("Play all in any order", icon = Icons.Shuffle) { over = null; app.prefs.shuffle.value = true; val all = o.folder.films.shuffled(); play(all.first(), all) }
                        Line("Sort and show", icon = Icons.Sort) { over = Over.Sort(o.folder.id) }
                        Line("Make a playlist of it", icon = Icons.Reels) { over = null; val (a, b) = order(o.folder.id); app.playlists.make(o.folder.name, o.folder.films.sortedFor(a, b)); news = "Playlist made: ${o.folder.name}" }
                        if (o.folder.picked) Line("Take this folder off", detail = "The files stay where they are", icon = Icons.Close) { over = null; app.library.removePicked(o.folder) }
                        else Line("Hide this folder", detail = "Bring it back in Settings", icon = Icons.Close) {
                            over = null
                            app.prefs.hiddenFolders.value = app.prefs.hiddenFolders.value + o.folder.id
                            app.library.refresh()
                        }
                    }
                    is Over.Sort -> {
                        val order by app.prefs.order(o.folder).live.collectAsState()
                        val b by app.prefs.back(o.folder).live.collectAsState()
                        Section("Sort")
                        Order.entries.forEach { Line(it.label, chosen = it == order) { app.prefs.order(o.folder).value = it } }
                        Switch("The other way round", b) { app.prefs.back(o.folder).value = it }
                        ShowChoices(app)
                    }
                    Over.Arrange -> {
                        val arrange by app.prefs.arrange.live.collectAsState()
                        val b by app.prefs.arrangeBack.live.collectAsState()
                        val tree by app.prefs.tree.live.collectAsState()
                        Section("Folders")
                        Choices(listOf(false to "Every folder", true to "Folders in folders"), tree, Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) { app.prefs.tree.value = it }
                        if (!tree) {
                            listOf(Arrange.Name to "Name", Arrange.Recent to "Newest film first", Arrange.Size to "Biggest first", Arrange.Length to "Longest first", Arrange.Count to "Most films first").forEach { (v, l) -> Line(l, chosen = v == arrange) { app.prefs.arrange.value = v } }
                            Switch("The other way round", b) { app.prefs.arrangeBack.value = it }
                        }
                        ShowChoices(app)
                    }
                    is Over.Details -> Details(app, o.film) { news = it }
                    is Over.ToList -> {
                        var name by remember(o) { mutableStateOf("") }
                        fun put(id: String, title: String) { app.playlists.add(id, o.films); over = null; chosen = null; news = "Added to $title" }
                        Section(if (o.films.size == 1) "Add to a playlist" else "Add ${o.films.size} films to a playlist")
                        lists.forEach { l -> Line(l.name, detail = if (l.films.size == 1) "1 film" else "${l.films.size} films", icon = Icons.Reels) { put(l.id, l.name) } }
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                            fun make() { val p = app.playlists.make(name.trim()); put(p.id, p.name) }
                            Entry(name, "A new one", Modifier.weight(1f).background(LocalHouse.current.hall), ImeAction.Done, { make() }) { name = it }
                            Spacer(Modifier.width(8.dp))
                            Key("Make", main = lists.isEmpty()) { make() }
                        }
                    }
                    is Over.ToFolder -> {
                        var name by remember(o) { mutableStateOf("") }
                        fun to(path: String) { if (o.copy) { over = null; chosen = null; app.files.copy(o.films, path) } else doing(Files.Work.Move(o.films, path)) }
                        Section((if (o.copy) "Copy" else "Move") + (if (o.films.size == 1) "" else " ${o.films.size} films") + " to")
                        Hint("Android only lets videos live inside Movies, DCIM and Pictures.")
                        val paths = remember(shelf) { shelf.films.map { it.path }.filter { p -> listOf("Movies", "DCIM", "Pictures").any { p == it || p.startsWith("$it/") } }.distinct().sortedWith(NaturalOrder) }
                        (paths + "Movies").distinct().filter { p -> o.films.any { it.path != p } }.forEach { p -> Line(p.substringAfterLast('/'), detail = p.takeIf { '/' in it }, icon = Icons.Dir) { to(p) } }
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                            Entry(name, "A new folder in Movies", Modifier.weight(1f).background(LocalHouse.current.hall), ImeAction.Done) { name = it }
                            Spacer(Modifier.width(8.dp))
                            Key("Use it", main = false) { val n = name.trim().replace(Regex("[\\\\/:*?\"<>|]"), " ").trim(); if (n.isNotEmpty()) to("Movies/$n") }
                        }
                    }
                    is Over.Rename -> {
                        var name by remember(o) { mutableStateOf(o.film.fileName.substringBeforeLast('.')) }
                        fun set() { val n = name.trim().replace(Regex("[\\\\/:*?\"<>|]"), " ").trim(); if (n.isNotEmpty()) doing(Files.Work.Rename(o.film, n)) }
                        Section("Rename")
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Entry(name, "Name", Modifier.weight(1f).background(LocalHouse.current.hall), ImeAction.Done, { set() }) { name = it } }
                        Key("Rename it", Modifier.padding(horizontal = 20.dp).fillMaxWidth()) { set() }
                        Hint("Subtitle files beside it that share its name change with it, and your place in it stays.")
                    }
                    is Over.OfSpot -> {
                        Section(o.spot.title)
                        Line("Change it", icon = Icons.Pencil) { over = null; go("spot:${o.spot.id}") }
                        Line("Take it off", detail = "Nothing over there changes", icon = Icons.Bin, alarm = true) { over = null; app.spots.remove(o.spot.id) }
                    }
                    is Over.OfList -> {
                        Section(o.list.name)
                        Line("Rename", icon = Icons.Pencil) { over = Over.Name(o.list) }
                        if (o.list.source.isNotEmpty()) Line("Load it again", detail = o.list.source, icon = Icons.Restart) { over = null; scope.launch { takeList(app, o.list.source, o.list) { news = it } } }
                        Line("Save it as an M3U file", icon = Icons.Share) { over = null; saving = o.list; runCatching { saveList.launch(o.list.name + ".m3u8") } }
                        Line("Delete this playlist", detail = "The films stay", icon = Icons.Bin, alarm = true) { over = null; app.playlists.remove(o.list.id) }
                    }
                    is Over.Name -> {
                        var name by remember(o) { mutableStateOf(o.list.name) }
                        fun set() { if (name.isNotBlank()) { app.playlists.change(o.list.id) { it.copy(name = name.trim()) }; over = null } }
                        Section("Rename")
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Entry(name, "Name", Modifier.weight(1f).background(LocalHouse.current.hall), ImeAction.Done, { set() }) { name = it } }
                        Key("Rename it", Modifier.padding(horizontal = 20.dp).fillMaxWidth()) { set() }
                    }
                    Over.NewList -> {
                        var name by remember { mutableStateOf("") }
                        var link by remember { mutableStateOf("") }
                        fun make() { val p = app.playlists.make(name.trim()); over = null; name = ""; go("list:${p.id}") }
                        Section("Make a playlist")
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                            Entry(name, "Its name", Modifier.weight(1f).background(LocalHouse.current.hall), ImeAction.Done, { make() }) { name = it }
                            Spacer(Modifier.width(8.dp))
                            Key("Make") { make() }
                        }
                        Section("Or open an M3U")
                        Line("From a file", icon = Icons.Folder) { over = null; runCatching { pickList.launch(arrayOf("audio/x-mpegurl", "application/vnd.apple.mpegurl", "audio/mpegurl", "*/*")) } }
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                            fun get() { val l = link.trim(); if (l.isNotEmpty()) { over = null; link = ""; scope.launch { takeList(app, if ("://" in l) l else "https://$l") { news = it } } } }
                            Entry(link, "From a link", Modifier.weight(1f).background(LocalHouse.current.hall), ImeAction.Go, { get() }, keys = androidx.compose.ui.text.input.KeyboardType.Uri) { link = it }
                            Spacer(Modifier.width(8.dp))
                            Key("Open", main = false) { get() }
                        }
                    }
                    Over.Link -> {
                        var link by remember { mutableStateOf("") }
                        fun start() {
                            val l = link.trim()
                            if (l.isEmpty()) return
                            val full = if ("://" in l) l else "https://$l"
                            over = null
                            val name = Uri.decode(Uri.parse(full).lastPathSegment ?: full).ifBlank { full }
                            play(Film(full, full, name), listOf(Film(full, full, name)))
                        }
                        Section("Open a link")
                        Words("A direct link to a video, or an HLS or DASH stream. With mpv, RTSP, RTMP and others too.", LocalPrint.current.small, Modifier.padding(horizontal = 20.dp), color = LocalHouse.current.dim)
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) { Entry(link, "https://", Modifier.weight(1f).background(LocalHouse.current.hall), ImeAction.Go, { start() }, keys = androidx.compose.ui.text.input.KeyboardType.Uri) { link = it } }
                        Key("Play it", Modifier.padding(horizontal = 20.dp).fillMaxWidth(), icon = Icons.Play) { start() }
                    }
                    null -> Unit
                }
            }
        }
    }
}

/** Reads an M3U from a file or a link into a playlist of its own. */
private suspend fun takeList(app: App, from: String, into: Playlist? = null, say: (String) -> Unit) {
    val films = withContext(Dispatchers.IO) {
        runCatching {
            val text = if (from.startsWith("http")) java.net.URL(from).openConnection().apply { connectTimeout = 12_000; readTimeout = 20_000 }.getInputStream().use { String(it.readBytes()) }
            else app.contentResolver.openInputStream(Uri.parse(from))!!.use { Subtitles.decode(it.readBytes()) }
            Playlists.parse(text, from)
        }.getOrDefault(emptyList())
    }
    if (films.isEmpty()) { say("No films in that list"); return }
    if (into != null) app.playlists.change(into.id) { it.copy(films = films) }
    else app.playlists.make((if (from.startsWith("http")) from.substringBefore('?').substringAfterLast('/') else Subtitles.nameOf(app, Uri.parse(from))).substringBeforeLast('.'), films, from.takeIf { it.startsWith("http") }.orEmpty())
    say("${films.size} films in the list")
}

/** How films look in lists. The same for every folder. */
@Composable
fun ShowChoices(app: App) {
    val prefs = app.prefs
    val shelves by prefs.shelves.live.collectAsState()
    Section("Show films as")
    Choices(listOf(Shelves.List to "A list", Shelves.Grid to "A grid"), shelves, Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) { prefs.shelves.value = it }
    if (shelves == Shelves.Grid) {
        val columns by prefs.columns.live.collectAsState()
        Slide("Side by side", columns.toFloat(), 1f..6f, 1f, "$columns") { prefs.columns.value = Math.round(it) }
    }
    val pictures by prefs.pictures.live.collectAsState()
    Switch("Pictures", pictures) { prefs.pictures.value = it }
    val facts by prefs.rowFacts.live.collectAsState()
    Chips(
        listOf("quality" to "Quality", "size" to "Size", "length" to "Length", "rate" to "Frames a second", "subtitles" to "Subtitles", "date" to "Date", "folder" to "Folder", "path" to "Full path"),
        { it in facts }, Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    ) { prefs.rowFacts.value = if (it in facts) facts - it else facts + it }
    val new by prefs.marksNew.live.collectAsState()
    Switch("Mark films from this week you haven't opened", new) { prefs.marksNew.value = it }
}

private fun arranged(folders: List<Folder>, by: Arrange, back: Boolean): List<Folder> = when (by) {
    Arrange.Name -> folders
    Arrange.Recent -> folders.sortedByDescending { f -> f.films.maxOfOrNull { it.addedAt } ?: 0 }
    Arrange.Size -> folders.sortedByDescending { it.size }
    Arrange.Length -> folders.sortedByDescending { f -> f.films.sumOf { it.durationMs } }
    Arrange.Count -> folders.sortedByDescending { it.films.size }
}.let { if (back) it.asReversed() else it }

private fun home(app: App, folders: List<Folder>, places: Map<String, Place>, access: Library.Access, loading: Boolean): LibraryState {
    val films = folders.flatMap { it.films }.associateBy { it.key }
    val carry = places.values.filter { !it.finished && it.positionMs > 5_000 }.sortedByDescending { it.seenAt }
        .mapNotNull { p -> (films[p.key] ?: app.history.visitor(p.key))?.let { CarryOn(it, p) } }
        // One ticket a show: the episode someone is actually on.
        .distinctBy { if (it.film.name.isEpisode) it.film.name.showKey + it.film.folderId else it.film.key }.take(12)
    val lately = System.currentTimeMillis() - 14L * 24 * 3600 * 1000
    val fresh = films.values.filter { it.addedAt > lately && places[it.key] == null && it.durationMs != 0L }.sortedByDescending { it.addedAt }.take(16)
    val allowed = access != Library.Access.None || folders.isNotEmpty()
    return LibraryState(loading, allowed, access == Library.Access.Some, carry, if (fresh.size >= 3 && folders.size > 1) fresh else emptyList(), folders, places)
}

/** The film to carry on with, or the one after the last one finished. */
private fun nextUp(films: List<Film>, places: Map<String, Place>): Film? {
    val lastSeen = films.withIndex().filter { places[it.value.key] != null }.maxByOrNull { places[it.value.key]!!.seenAt } ?: return films.firstOrNull()?.takeIf { it.name.isEpisode }
    val p = places[lastSeen.value.key]!!
    return if (!p.finished) lastSeen.value else films.getOrNull(lastSeen.index + 1)
}

private fun find(query: String, films: List<Film>): List<Film> {
    val words = query.lowercase().split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    return films.filter { f ->
        val text = (f.fileName + " " + f.name.title + " " + f.folderName + " " + f.name.episodeLabel.orEmpty()).lowercase()
        words.all { it in text }
    }.sortedFor(Order.Name).take(200)
}

@Composable
private fun StillPicture(stills: Stills, film: Film, modifier: Modifier) {
    val picture by produceState(stills.ready(film), film.key) { if (value == null) value = stills.load(film) }
    picture?.let { Image(it.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop) } ?: Box(modifier.background(paperFor(film.folderId.ifEmpty { film.key }).copy(alpha = 0.22f)))
}

@Composable
private fun Details(app: App, f: Film, say: (String) -> Unit) {
    val report by produceState<List<Pair<String, List<Pair<String, String>>>>?>(null, f.key) { value = app.probe.report(f) }
    val context = androidx.compose.ui.platform.LocalContext.current
    if (report == null) { Section("File"); Hint("One moment…") }
    report?.forEach { (head, rows) ->
        Section(head)
        rows.forEach { (k, v) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp)) {
                Words(k, LocalPrint.current.small, Modifier.weight(0.3f), color = LocalHouse.current.dim)
                Words(v, LocalPrint.current.small, Modifier.weight(0.7f))
            }
        }
    }
    report?.let { r ->
        val text = r.joinToString("\n\n") { (h, rows) -> h + "\n" + rows.joinToString("\n") { "${it.first}: ${it.second}" } }
        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Key("Copy", Modifier.weight(1f), main = false, icon = Icons.Copy) { context.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText(f.fileName, text)); say("Copied") }
            Spacer(Modifier.width(10.dp))
            Key("Share", Modifier.weight(1f), main = false, icon = Icons.Share) { runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) } }
        }
    }
}
