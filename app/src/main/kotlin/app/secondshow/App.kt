package app.secondshow

import android.app.Application
import app.secondshow.data.History
import app.secondshow.data.Prefs
import app.secondshow.library.Library
import app.secondshow.library.Stills
import app.secondshow.net.Net
import app.secondshow.net.Spots
import app.secondshow.play.Playback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val prefs by lazy { Prefs(this) }
    val history by lazy { History(this) }
    val spots by lazy { Spots(this) }
    val net by lazy { Net(this, spots) }
    val library by lazy { Library(this, prefs, scope) }
    val stills by lazy { Stills(this, net) }
    val playback by lazy { Playback(this, prefs, history, library, net, scope) }
}
