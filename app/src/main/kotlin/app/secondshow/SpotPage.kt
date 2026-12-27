package app.secondshow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.secondshow.net.DavLine
import app.secondshow.net.Kind
import app.secondshow.net.NotAllowed
import app.secondshow.net.Spot
import app.secondshow.net.nearby
import app.secondshow.ui.Choices
import app.secondshow.ui.Entry
import app.secondshow.ui.Hint
import app.secondshow.ui.IconKey
import app.secondshow.ui.Icons
import app.secondshow.ui.Key
import app.secondshow.ui.Line
import app.secondshow.ui.LocalHouse
import app.secondshow.ui.LocalPrint
import app.secondshow.ui.Section
import app.secondshow.ui.Switch
import app.secondshow.ui.Words
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val wide = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp)

fun netWords(e: Throwable): String {
    val all = generateSequence(e) { it.cause }.toList()
    return when {
        e is NotAllowed || e is java.io.FileNotFoundException -> e.message ?: ""
        all.any { it is java.net.UnknownHostException } -> "No computer with that name answered."
        all.any { it is java.net.ConnectException || it is java.net.NoRouteToHostException } -> "That computer is there, but nothing listens at that address. Check the kind and the port."
        all.any { it is java.net.SocketTimeoutException || it is java.util.concurrent.TimeoutException } -> "It didn't answer. Check that it's on, and that this phone is on the same Wi-Fi."
        all.any { it is javax.net.ssl.SSLException } -> "Its certificate isn't one phones know."
        else -> e.message ?: "The connection dropped."
    }
}

@Composable
fun NetTrouble(spot: Spot, e: Throwable, pad: PaddingValues, onBack: () -> Unit, onChange: () -> Unit, onAgain: () -> Unit) {
    Column(Modifier.fillMaxSize().background(LocalHouse.current.hall).padding(top = pad.calculateTopPadding() + 10.dp)) {
        IconKey(Icons.Back, "Back", Modifier.padding(start = 4.dp), onClick = onBack)
        Words("${spot.title} can't be opened", LocalPrint.current.marquee, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        Words(netWords(e), LocalPrint.current.body, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), color = LocalHouse.current.dim)
        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Key("Try again", icon = Icons.Restart, onClick = onAgain)
            Spacer(Modifier.width(10.dp))
            Key("Change it", main = false, onClick = onChange)
        }
    }
}

/** Adds a folder on another computer, or changes one. */
@Composable
fun SpotPage(app: App, old: Spot?, pad: PaddingValues, onBack: () -> Unit, onSaved: (Spot) -> Unit) {
    val house = LocalHouse.current
    var spot by remember { mutableStateOf(old ?: Spot()) }
    var port by remember { mutableStateOf(old?.port?.takeIf { it > 0 }?.toString().orEmpty()) }
    var found by remember { mutableStateOf<List<Spot>>(emptyList()) }
    var trouble by remember { mutableStateOf<String?>(null) }
    var print by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (old == null) LaunchedEffect(Unit) { nearby(app).collect { found = it } }

    /** People paste whole addresses. They are taken apart, so any form works. */
    fun tidy(): Spot {
        var s = spot
        var host = s.host.trim()
        var kind = s.kind
        var secure = s.secure
        Regex("^([a-zA-Z]+)://").find(host)?.let { m ->
            when (m.groupValues[1].lowercase()) { "smb" -> kind = Kind.Smb; "ftp" -> { kind = Kind.Ftp; secure = false }; "ftps" -> { kind = Kind.Ftp; secure = true }; "http", "dav", "webdav" -> { kind = Kind.Dav; secure = false }; "https", "davs", "webdavs" -> { kind = Kind.Dav; secure = true } }
            host = host.drop(m.value.length)
        }
        host = host.replace('\\', '/').trimStart('/')
        var path = s.path.trim().replace('\\', '/')
        if ('/' in host) { path = (host.substringAfter('/').trimEnd('/') + "/" + path.trimStart('/')).trimEnd('/'); host = host.substringBefore('/') }
        var p = port.trim().toIntOrNull() ?: 0
        if (':' in host && host.count { it == ':' } == 1) { p = host.substringAfter(':').toIntOrNull() ?: p; host = host.substringBefore(':') }
        s = s.copy(kind = kind, secure = secure && kind != Kind.Smb, host = host, path = path, port = p, user = s.user.trim(), name = s.name.trim())
        return s
    }

    fun save(pinned: String = spot.pinned) {
        if (busy) return
        val s = tidy().copy(pinned = pinned)
        if (s.host.isEmpty()) { trouble = "Type the address of the computer first."; return }
        busy = true
        trouble = null
        print = null
        scope.launch {
            val e = withContext(Dispatchers.IO) { runCatching { app.net.connect(s).use { it.list("/") } }.exceptionOrNull() }
            busy = false
            if (e == null) { app.spots.save(s); onSaved(s); return@launch }
            trouble = netWords(e)
            if (s.kind == Kind.Dav && s.secure && s.pinned.isEmpty() && generateSequence<Throwable>(e) { it.cause }.any { it is javax.net.ssl.SSLException }) {
                print = withContext(Dispatchers.IO) { runCatching { DavLine.fingerprint(s.host, s.realPort) }.getOrNull() }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(house.hall).verticalScroll(rememberScrollState()).imePadding()
            .padding(top = pad.calculateTopPadding() + 10.dp, bottom = pad.calculateBottomPadding() + 32.dp).widthIn(max = 640.dp),
    ) {
        IconKey(Icons.Back, "Back", Modifier.padding(start = 4.dp), onClick = onBack)
        Words(if (old == null) "Add a computer" else old.title, LocalPrint.current.marquee, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        if (found.isNotEmpty()) {
            Section("Found on this Wi-Fi")
            found.forEach { f -> Line(f.name, detail = f.under, icon = Icons.Server, chosen = if (spot.host == f.host && spot.kind == f.kind) true else null) { spot = spot.copy(kind = f.kind, host = f.host, name = f.name); port = f.port.takeIf { it > 0 }?.toString().orEmpty() } }
            Section("Or type it")
        }
        Choices(listOf(Kind.Smb to "Windows or NAS", Kind.Ftp to "FTP", Kind.Dav to "WebDAV"), spot.kind, wide) { spot = spot.copy(kind = it, pinned = "") }
        Entry(spot.host, if (spot.kind == Kind.Smb) "Address, like 192.168.1.20" else "Address, like 192.168.1.20 or nas.local", wide, ImeAction.Next, keys = KeyboardType.Uri) { spot = spot.copy(host = it) }
        Entry(spot.path, if (spot.kind == Kind.Smb) "Shared folder (empty shows them all)" else "Folder (optional)", wide, ImeAction.Next) { spot = spot.copy(path = it) }
        Entry(spot.user, "Name (empty for a guest)", wide, ImeAction.Next) { spot = spot.copy(user = it) }
        Entry(spot.password, "Password", wide, ImeAction.Next, secret = true) { spot = spot.copy(password = it) }
        Entry(port, "Port (usually ${if (spot.secure) spot.kind.securePort else spot.kind.port})", wide, ImeAction.Next, keys = KeyboardType.Number) { port = it.filter(Char::isDigit).take(5) }
        Entry(spot.name, "What to call it (optional)", wide, ImeAction.Done, { save() }) { spot = spot.copy(name = it) }
        if (spot.kind != Kind.Smb) Switch(if (spot.kind == Kind.Dav) "Secure (https)" else "Secure (FTPS)", spot.secure) { spot = spot.copy(secure = it, pinned = "") }
        if (!spot.secure && spot.kind != Kind.Smb && spot.password.isNotEmpty()) Hint("Without Secure, others on the same network can read the password. At home that is usually fine.")
        trouble?.let { Words(it, LocalPrint.current.body, Modifier.padding(horizontal = 20.dp, vertical = 10.dp), color = house.alarm) }
        print?.let { p ->
            Hint("Home servers often make their own certificate. If this is yours, you can trust it. Its fingerprint starts with ${p.take(16).chunked(4).joinToString(" ").uppercase()}. The app then accepts only this one.")
            Key("Trust it and connect", Modifier.padding(horizontal = 20.dp, vertical = 4.dp).fillMaxWidth(), main = false) { spot = spot.copy(pinned = p); save(p) }
        }
        Spacer(Modifier.height(8.dp))
        Key(if (busy) "Connecting…" else if (old == null) "Connect" else "Save", Modifier.padding(horizontal = 20.dp).fillMaxWidth()) { save() }
        Hint("The password is locked with a key that never leaves this phone.")
    }
}
