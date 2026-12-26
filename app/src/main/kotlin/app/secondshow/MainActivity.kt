package app.secondshow

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.secondshow.library.Library
import app.secondshow.library.Stills
import app.secondshow.model.Film
import app.secondshow.model.Folder
import app.secondshow.model.bytes
import app.secondshow.model.span
import app.secondshow.model.sortedFor
import app.secondshow.play.PlayerActivity
import app.secondshow.ui.CarryOn
import app.secondshow.ui.Entry
import app.secondshow.ui.FolderView
import app.secondshow.ui.Icons
import app.secondshow.ui.Key
import app.secondshow.ui.LibraryDoor
import app.secondshow.ui.LibraryState
import app.secondshow.ui.LibraryView
import app.secondshow.ui.Line
import app.secondshow.ui.LocalHouse
import app.secondshow.ui.LocalPrint
import app.secondshow.ui.OrderList
import app.secondshow.ui.SearchView
import app.secondshow.ui.Section
import app.secondshow.ui.Sheet
import app.secondshow.ui.Still
import app.secondshow.ui.Words

class MainActivity : ComponentActivity() {
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        val app = application as App
        enableEdgeToEdge()
        setContent {
            val dark = app.prefs.dark()
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            House(dark) { Foyer(app, this) }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as App).library.refresh()
    }
}

private sealed interface Over {
    data class OfFilm(val film: Film) : Over
    data class OfFolder(val folder: Folder) : Over
    data class Sort(val folder: String) : Over
    data class Details(val film: Film) : Over
    data object Link : Over
}

fun permissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

@Composable
private fun Foyer(app: App, activity: MainActivity) {
    val shelf by app.library.shelf.collectAsState()
    val places by app.history.places.collectAsState()
    var page by rememberSaveable { mutableStateOf("home") }
    var query by rememberSaveable { mutableStateOf("") }
    var over by remember { mutableStateOf<Over?>(null) }
    var last by remember { mutableStateOf<Over?>(null) }
    if (over != null) last = over
    var access by remember { mutableStateOf(app.library.access()) }
    val pad = WindowInsets.safeDrawing.asPaddingValues()
    val still: Still = remember { { film, m -> StillPicture(app.stills, film, m) } }

    LaunchedEffect(shelf) { access = app.library.access() }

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
    val delete = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { if (it.resultCode == Activity.RESULT_OK) app.library.refresh() }
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun play(film: Film, among: List<Film>, fromStart: Boolean = false) {
        app.playback.open(film, among.ifEmpty { shelf.folders.firstOrNull { it.id == film.folderId }?.let { it.films.sortedFor(app.prefs.order(it.id).value) } ?: listOf(film) }, fromStart)
        PlayerActivity.start(activity)
    }

    val door = remember(shelf) {
        object : LibraryDoor {
            override fun allow() = ask.launch(permissions())
            override fun open(folder: Folder) { page = "folder:" + folder.id }
            override fun play(film: Film, among: List<Film>) = play(film, if (film.folderId.isEmpty()) listOf(film) else emptyList())
            override fun menu(film: Film) { over = Over.OfFilm(film) }
            override fun folderMenu(folder: Folder) { over = Over.OfFolder(folder) }
            override fun search() { page = "search" }
            override fun link() { over = Over.Link }
            override fun settings() { page = "settings" }
            override fun addFolder() { runCatching { pickFolder.launch(null) } }
        }
    }

    BackHandler(page != "home" || over != null) { if (over != null) over = null else page = "home" }

    Box(Modifier.fillMaxSize().background(LocalHouse.current.hall)) {
        val folder = if (page.startsWith("folder:")) shelf.folders.firstOrNull { "folder:" + it.id == page } else null
        when {
            folder != null -> {
                val order by app.prefs.order(folder.id).live.collectAsState()
                val films = remember(folder, order) { folder.films.sortedFor(order) }
                val next = remember(films, places) { nextUp(films, places) }
                FolderView(folder, films, places, next, pad, { page = "home" }, { over = Over.Sort(folder.id) }, { over = Over.OfFilm(it) }, { play(it, films) }, still)
            }
            page == "search" -> {
                val found = remember(query, shelf) { find(query, shelf.films) }
                SearchView(query, found, places, pad, { query = it }, { page = "home" }, { over = Over.OfFilm(it) }, { play(it, emptyList()) }, still)
            }
            page == "settings" -> SettingsPage(app, pad, { page = "home" }) { if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS) }
            else -> {
                val state = remember(shelf, places, access) { home(app, shelf.folders, places, access, shelf.loading) }
                LibraryView(state, door, pad, still)
            }
        }
        Sheet(over != null, { over = null }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(bottom = 14.dp)) {
                when (val o = last) {
                    is Over.OfFilm -> {
                        val f = o.film
                        val place = places[f.key]
                        Section(listOfNotNull(f.name.title, f.name.episodeLabel).joinToString("  "))
                        Line("Play from the start", icon = Icons.Restart) { over = null; play(f, emptyList(), true) }
                        if (place != null) Line(if (place.finished) "Mark as not watched" else "Forget my place", icon = Icons.Close) { over = null; app.history.forget(f.key) }
                        if (place?.finished != true && f.durationMs > 60_000) Line("Mark as watched", icon = Icons.Check) { over = null; app.history.save(f, 0, f.durationMs, true) }
                        Line("Details", icon = Icons.Info) { over = Over.Details(f) }
                        if (!f.uri.startsWith("http")) {
                            Line("Share", icon = Icons.Share) {
                                over = null
                                val send = Intent(Intent.ACTION_SEND).setType("video/*").putExtra(Intent.EXTRA_STREAM, Uri.parse(f.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                runCatching { activity.startActivity(Intent.createChooser(send, null)) }
                            }
                        }
                        if (Build.VERSION.SDK_INT >= 30 && f.uri.startsWith("content://media/")) {
                            Line("Delete", detail = "Android asks you once more", icon = Icons.Bin, alarm = true) {
                                over = null
                                runCatching { delete.launch(IntentSenderRequest.Builder(MediaStore.createDeleteRequest(activity.contentResolver, listOf(Uri.parse(f.uri))).intentSender).build()) }
                            }
                        }
                    }
                    is Over.OfFolder -> {
                        Section(o.folder.name)
                        Line("Sort", icon = Icons.Sort) { over = Over.Sort(o.folder.id) }
                        if (o.folder.picked) Line("Take this folder off", detail = "The files stay where they are", icon = Icons.Close) { over = null; app.library.removePicked(o.folder) }
                        else Line("Hide this folder", detail = "Bring it back in Settings", icon = Icons.Close) {
                            over = null
                            app.prefs.hiddenFolders.value = app.prefs.hiddenFolders.value + o.folder.id
                            app.library.refresh()
                        }
                    }
                    is Over.Sort -> {
                        val order by app.prefs.order(o.folder).live.collectAsState()
                        OrderList(order) { app.prefs.order(o.folder).value = it; over = null }
                    }
                    is Over.Details -> Details(o.film)
                    Over.Link -> {
                        var link by remember { mutableStateOf("") }
                        fun go() {
                            val l = link.trim()
                            if (l.isEmpty()) return
                            val full = if ("://" in l) l else "https://$l"
                            over = null
                            val name = Uri.decode(Uri.parse(full).lastPathSegment ?: full).ifBlank { full }
                            play(Film(full, full, name), listOf(Film(full, full, name)))
                        }
                        Section("Open a link")
                        Words("A direct link to a video, or an HLS or DASH stream.", LocalPrint.current.small, Modifier.padding(horizontal = 20.dp), color = LocalHouse.current.dim)
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) { Entry(link, "https://", Modifier.weight(1f).background(LocalHouse.current.hall), ImeAction.Go, { go() }) { link = it } }
                        Key("Play it", Modifier.padding(horizontal = 20.dp).fillMaxWidth(), icon = Icons.Play) { go() }
                    }
                    null -> Unit
                }
            }
        }
    }
}

private fun home(app: App, folders: List<Folder>, places: Map<String, app.secondshow.model.Place>, access: Library.Access, loading: Boolean): LibraryState {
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
private fun nextUp(films: List<Film>, places: Map<String, app.secondshow.model.Place>): Film? {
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
    }.sortedFor(app.secondshow.model.Order.Name).take(200)
}

@Composable
private fun StillPicture(stills: Stills, film: Film, modifier: Modifier) {
    val picture by produceState(stills.ready(film), film.key) { if (value == null) value = stills.load(film) }
    picture?.let { Image(it.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop) } ?: Box(modifier.background(app.secondshow.ui.paperFor(film.folderId.ifEmpty { film.key }).copy(alpha = 0.22f)))
}

@Composable
private fun Details(f: Film) {
    Section("Details")
    val rows = listOfNotNull(
        "File" to f.fileName,
        "Folder" to f.folderName.ifEmpty { "Not in the library" },
        if (f.durationMs > 0) "Length" to span(f.durationMs) else null,
        if (f.size > 0) "Size" to bytes(f.size) else null,
        if (f.width > 0) "Picture" to "${f.width}×${f.height}" + if (f.hdr) ", HDR" else "" else null,
        if (f.addedAt > 0) "Added" to java.text.DateFormat.getDateInstance().format(f.addedAt) else null,
    )
    rows.forEach { (k, v) ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
            Words(k, LocalPrint.current.small, Modifier.weight(0.28f), color = LocalHouse.current.dim)
            Words(v, LocalPrint.current.small, Modifier.weight(0.72f))
        }
    }
    Spacer(Modifier.height(8.dp))
}
