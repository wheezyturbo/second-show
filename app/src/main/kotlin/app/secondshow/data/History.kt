package app.secondshow.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.secondshow.model.Film
import app.secondshow.model.Place
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What was picked for one film, so it opens the way it was left. */
data class Picks(
    val audio: String? = null, val subtitle: String? = null, val sidecar: String? = null, val audioDelay: Int? = null, val subDelay: Int? = null,
    val second: String? = null, val subSpeed: Float = 1f,
)

/**
 * Where every film was left. The list lives in memory and is written through on one thread,
 * so saving a place never waits for the disk and never gets lost between two saves.
 */
class History(context: Context) {
    private val helper = object : SQLiteOpenHelper(context, "history.db", null, 2) {
        override fun onCreate(db: SQLiteDatabase) = db.execSQL(
            "CREATE TABLE places(key TEXT PRIMARY KEY, uri TEXT, name TEXT, folder TEXT, position INTEGER, duration INTEGER, seen INTEGER, " +
                "finished INTEGER, audio TEXT, subtitle TEXT, sidecar TEXT, audio_delay INTEGER, sub_delay INTEGER, second TEXT, sub_speed REAL)",
        )

        override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) {
            if (from < 2) { db.execSQL("ALTER TABLE places ADD COLUMN second TEXT"); db.execSQL("ALTER TABLE places ADD COLUMN sub_speed REAL") }
        }
    }
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "history") }
    private val picks = HashMap<String, Picks>()
    private val flow: MutableStateFlow<Map<String, Place>>
    val places: StateFlow<Map<String, Place>> get() = flow

    /** Films that were played but aren't in the library, such as links and files opened from other apps. */
    private val visitors = HashMap<String, Film>()
    fun visitor(key: String): Film? = synchronized(visitors) { visitors[key] }

    init {
        val all = HashMap<String, Place>()
        helper.readableDatabase.rawQuery("SELECT key,uri,name,folder,position,duration,seen,finished,audio,subtitle,sidecar,audio_delay,sub_delay,second,sub_speed FROM places", null).use { c ->
            while (c.moveToNext()) {
                val key = c.getString(0)
                all[key] = Place(key, c.getLong(4), c.getLong(5), c.getLong(6), c.getInt(7) != 0)
                picks[key] = Picks(c.getString(8), c.getString(9), c.getString(10), if (c.isNull(11)) null else c.getInt(11), if (c.isNull(12)) null else c.getInt(12), c.getString(13), if (c.isNull(14)) 1f else c.getFloat(14))
                val uri = c.getString(1)
                if (uri != null && (uri.startsWith("http") || uri.startsWith("net://"))) visitors[key] = Film(key, uri, c.getString(2) ?: uri, c.getLong(5), folderId = c.getString(3).orEmpty())
            }
        }
        flow = MutableStateFlow(all)
    }

    fun save(film: Film, positionMs: Long, durationMs: Long, finished: Boolean) {
        val place = Place(film.key, positionMs, durationMs, System.currentTimeMillis(), finished)
        flow.value = flow.value + (film.key to place)
        if (film.uri.startsWith("http") || film.uri.startsWith("net://")) synchronized(visitors) { visitors[film.key] = film }
        write(film.key) {
            put("uri", film.uri); put("name", film.fileName); put("folder", film.folderId)
            put("position", positionMs); put("duration", durationMs); put("seen", place.seenAt); put("finished", if (finished) 1 else 0)
        }
    }

    fun picks(key: String): Picks = picks[key] ?: Picks()

    fun choose(key: String, change: (Picks) -> Picks) {
        val p = change(picks(key))
        picks[key] = p
        write(key) {
            put("audio", p.audio); put("subtitle", p.subtitle); put("sidecar", p.sidecar); put("audio_delay", p.audioDelay); put("sub_delay", p.subDelay); put("second", p.second); put("sub_speed", p.subSpeed)
        }
    }

    fun forget(key: String) {
        flow.value = flow.value - key
        picks.remove(key)
        writer.execute { runCatching { helper.writableDatabase.delete("places", "key=?", arrayOf(key)) } }
    }

    /** A film got another name. Its place goes with it. */
    fun rename(old: String, new: String) {
        val p = flow.value[old] ?: return
        flow.value = flow.value - old + (new to p.copy(key = new))
        picks.remove(old)?.let { picks[new] = it }
        writer.execute { runCatching { helper.writableDatabase.update("places", ContentValues().apply { put("key", new) }, "key=?", arrayOf(old)) } }
    }

    fun forgetAll() {
        flow.value = emptyMap()
        picks.clear()
        writer.execute { runCatching { helper.writableDatabase.delete("places", null, null) } }
    }

    private fun write(key: String, fill: ContentValues.() -> Unit) {
        val values = ContentValues().apply(fill)
        writer.execute {
            runCatching {
                val db = helper.writableDatabase
                if (db.update("places", values, "key=?", arrayOf(key)) == 0) {
                    values.put("key", key)
                    db.insertWithOnConflict("places", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
        }
    }
}
