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
enum class Engine { Auto, Mpv }
enum class Decoding { Direct, Copied, Software }
enum class Anime(val label: String) { Off("Off"), A("A"), B("B"), C("C"), AA("A+A"), BB("B+B"), CA("C+A") }
enum class Effort { Light, Medium, Strong }
enum class Deband { Off, Quick, Fine }
enum class Channels { Film, Mono, Stereo, Swapped }
enum class Edge { Outline, Shadow, Box, None }
enum class Lean { Left, Middle, Right }
enum class Turning { Film, Wide, Tall, Phone, Free }
enum class Watching { Next, One, All }
enum class Shelves { List, Grid }
enum class Arrange { Name, Recent, Size, Length, Count }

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

    // ---- Everything mpv can do and the chip can't
    val engine = pick("engine", Engine.Auto)
    val decoding = pick("decoding", Decoding.Direct)
    val profile = text("mpv-profile", "fast")
    val gpuNext = bool("gpu-next", false)
    val vulkan = bool("vulkan", false)
    val plainColour = bool("yuv420p", false)
    val anime = pick("anime", Anime.Off)
    val effort = pick("anime-effort", Effort.Medium)
    val brightness = num("p-brightness", 0f)
    val contrast = num("p-contrast", 0f)
    val saturation = num("p-saturation", 0f)
    val gamma = num("p-gamma", 0f)
    val hue = num("p-hue", 0f)
    val sharpen = num("p-sharpen", 0f)
    val deband = pick("deband", Deband.Off)
    val debandRounds = int("deband-rounds", 1)
    val debandThreshold = int("deband-threshold", 48)
    val debandRange = int("deband-range", 16)
    val debandGrain = int("deband-grain", 32)
    val chatty = bool("chatty", false)

    // ---- Subtitles
    val subFont = text("sub-font", "")
    val subColour = int("sub-colour", 0xFFFFFFFF.toInt())
    val subEdge = pick("sub-edge", if (sp.getBoolean("sub-box", false)) Edge.Box else Edge.Outline)
    val subEdgeColour = int("sub-edge-colour", 0xFF000000.toInt())
    val subEdgeWidth = num("sub-edge-width", 1f)
    val subBoxColour = int("sub-box-colour", 0xB3000000.toInt())
    val subItalic = bool("sub-italic", false)
    val subLean = pick("sub-lean", Lean.Middle)
    val subPlain = bool("sub-plain", false)
    val secondUnder = bool("second-under", false)
    val secondLanguage = text("second-language", "")
    val firstDelay = int("sub-delay", 0)

    // ---- Sound
    val keepPitch = bool("keep-pitch", true)
    val channels = pick("channels", Channels.Film)
    val roof = num("roof", 2f)
    val soundDelay = int("sound-delay", 0)

    // ---- The player
    val exactSeek = bool("exact-seek", true)
    val turning = pick("turning", Turning.Film)
    val aspect = num("aspect", 0f)
    val aspects = text("aspects", "")
    val zoom = num("zoom", 1f)
    val speeds = text("speeds", "0.75,1,1.25,1.5,2")
    val hideAfter = num("hide-after", 3.2f)
    val totalTime = bool("total-time", false)
    val swapSides = bool("swap-sides", false)
    val swipeReach = num("swipe-reach", 120f)
    val sideReach = num("side-reach", 1f)
    val doubleSides = bool("double-sides", true)
    val doubleMiddle = bool("double-middle", true)
    val longSkip = int("long-skip", 85)
    val watching = pick("watching", Watching.Next)
    val shuffle = bool("shuffle", false)
    val stayAwake = bool("stay-awake", false)
    val closeAtEnd = bool("close-at-end", false)
    val systemBars = bool("system-bars", false)
    val thinLine = bool("thin-line", false)
    val keysSkip = bool("keys-skip", false)
    /** The buttons on the glass, by name, in the order they stand. */
    val topKeys = text("keys-top", "subtitles,sound,more")
    val leftKeys = text("keys-left", "lock,speed")
    val rightKeys = text("keys-right", "pip,rotate,fit")

    // ---- The library
    val shelves = pick("shelves", Shelves.List)
    val columns = int("columns", 2)
    val tree = bool("tree", false)
    val arrange = pick("arrange", Arrange.Name)
    val arrangeBack = bool("arrange-back", false)
    val rowFacts = Setting(sp.getStringSet("row-facts", null)?.toSet() ?: setOf("quality", "size", "folder", "length")) { sp.edit().putStringSet("row-facts", it).apply() }
    val pictures = bool("pictures", true)
    val marksNew = bool("marks-new", true)
    val watchedAt = int("watched-at", 96)
    val black = bool("black", false)
    /** Where on the colour wheel the house is painted. Below nought it keeps its own green. */
    val paint = int("house-hue", -1)
    val phoneColours = bool("phone-colours", false)
    fun back(folder: String): Setting<Boolean> = backs.getOrPut(folder) { bool("order-back:$folder", false) }
    private val backs = HashMap<String, Setting<Boolean>>()

    val pickedFolders = set("picked-folders")
    val hiddenFolders = set("hidden-folders")
    private val orders = HashMap<String, Setting<Order>>()
    fun order(folder: String): Setting<Order> = orders.getOrPut(folder) { pick("order:$folder", Order.Name) }

    /** Every choice as text, to carry to another phone. Folders and passwords stay behind: they mean nothing there. */
    fun export(): String = org.json.JSONObject().apply {
        put("app", "second-show")
        put("choices", org.json.JSONObject().apply {
            sp.all.filterKeys { it != "picked-folders" && it != "hidden-folders" && !it.startsWith("order") }.forEach { (k, v) -> put(k, if (v is Set<*>) org.json.JSONArray(v) else if (v is Float) v.toString() + "f" else v) }
        })
    }.toString(2)

    /** Takes in what [export] gave out. The app starts again afterwards, so every part of it reads the new choices. */
    fun import(text: String): Boolean = runCatching {
        val o = org.json.JSONObject(text)
        require(o.getString("app") == "second-show")
        val c = o.getJSONObject("choices")
        val e = sp.edit()
        for (k in c.keys()) when (val v = c.get(k)) {
            is Boolean -> e.putBoolean(k, v)
            is Int -> e.putInt(k, v)
            is org.json.JSONArray -> e.putStringSet(k, (0 until v.length()).map { v.getString(it) }.toSet())
            is String -> if (Regex("-?[0-9.E-]+f").matches(v)) e.putFloat(k, v.dropLast(1).toFloat()) else e.putString(k, v)
        }
        e.commit()
    }.getOrDefault(false)

    fun reset() { val folders = pickedFolders.value; sp.edit().clear().putStringSet("picked-folders", folders).commit() }

    companion object {
        const val LEAVE_LIGHT = -9f
    }
}
