package app.secondshow.data

import android.content.Context
import android.content.SharedPreferences
import app.secondshow.model.Order
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class Look { Phone, Matinee, SecondShow }
enum class Leaving { SmallWindow, KeepSound, Pause }
enum class Desk { Plain, Voices, Night }
enum class Frame { Fit, Fill, Stretch }

/** One remembered choice. Reading never touches the disk after start, and every change is saved at once. */
class Setting<T>(first: T, private val save: (T) -> Unit) {
    private val flow = MutableStateFlow(first)
    val live: StateFlow<T> get() = flow
    var value: T
        get() = flow.value
        set(v) {
            if (v == flow.value) return
            flow.value = v
            save(v)
        }
}

class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("second-show", Context.MODE_PRIVATE)

    private fun bool(key: String, d: Boolean) = Setting(sp.getBoolean(key, d)) { sp.edit().putBoolean(key, it).apply() }
    private fun num(key: String, d: Float) = Setting(sp.getFloat(key, d)) { sp.edit().putFloat(key, it).apply() }
    private fun int(key: String, d: Int) = Setting(sp.getInt(key, d)) { sp.edit().putInt(key, it).apply() }
    private fun text(key: String, d: String) = Setting(sp.getString(key, d) ?: d) { sp.edit().putString(key, it).apply() }
    private fun set(key: String) = Setting(sp.getStringSet(key, emptySet()).orEmpty().toSet()) { sp.edit().putStringSet(key, it).apply() }
    private inline fun <reified E : Enum<E>> pick(key: String, d: E) =
        Setting(enumValues<E>().firstOrNull { it.name == sp.getString(key, null) } ?: d) { sp.edit().putString(key, it.name).apply() }

    val look = pick("look", Look.Phone)
    val leaving = pick("leaving", Leaving.SmallWindow)
    val desk = pick("desk", Desk.Plain)
    val frame = pick("frame", Frame.Fit)

    val skipSeconds = int("skip", 10)
    val holdSpeed = num("hold-speed", 2f)
    val swipeSeek = bool("swipe-seek", true)
    val swipeLight = bool("swipe-light", true)
    val swipeLoud = bool("swipe-loud", true)
    val pinch = bool("pinch", true)
    val buzz = bool("buzz", true)

    /** Below zero is darker than the phone itself allows. -1 is "leave it to the phone". */
    val light = num("light", LEAVE_LIGHT)
    val keepLight = bool("keep-light", false)
    val autoNext = bool("auto-next", true)
    val speed = num("speed", 1f)
    val keepSpeed = bool("keep-speed", false)
    val skipSilence = bool("skip-silence", false)
    val bass = num("bass", 0f)
    val treble = num("treble", 0f)

    val subSize = num("sub-size", 1f)
    val subLift = num("sub-lift", 0.06f)
    val subBox = bool("sub-box", false)
    val subBold = bool("sub-bold", false)
    val subLanguage = text("sub-language", "")
    val audioLanguage = text("audio-language", "")
    val subsOff = bool("subs-off", false)

    val pickedFolders = set("picked-folders")
    val hiddenFolders = set("hidden-folders")
    private val orders = HashMap<String, Setting<Order>>()
    fun order(folder: String): Setting<Order> = orders.getOrPut(folder) { pick("order:$folder", Order.Name) }

    companion object {
        const val LEAVE_LIGHT = -9f
    }
}
