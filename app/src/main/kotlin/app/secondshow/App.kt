package app.secondshow

import android.app.Application
import app.secondshow.data.History
import app.secondshow.data.Prefs
import app.secondshow.data.Playlists
import app.secondshow.library.Files
import app.secondshow.library.Library
import app.secondshow.library.Probe
import app.secondshow.library.Stills
import app.secondshow.net.Net
import app.secondshow.net.Spots
import app.secondshow.play.Playback
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Trouble.watch(this)
        // While Android gets the first screen ready, everything that screen needs is read on the other cores.
        library.refresh()
        thread(name = "warm-up") { history; playlists; spots; stills }
    }

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val prefs by lazy { Prefs(this) }
    val history by lazy { History(this) }
    val spots by lazy { Spots(this) }
    val net by lazy { Net(this, spots) }
    val library by lazy { Library(this, prefs, scope) }
    val files by lazy { Files(this, library, history, scope) }
    val probe by lazy { Probe(this, net, scope) }
    val playlists by lazy { Playlists(this, scope) }
    val stills by lazy { Stills(this, net) }
    val playback by lazy { Playback(this, prefs, history, library, net, scope) }
}
