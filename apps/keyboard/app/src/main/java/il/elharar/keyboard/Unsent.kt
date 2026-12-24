package il.elharar.keyboard

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * What the user wrote for a small app and was not made (yet): the app's id -> his words ([NEW] = a wish for a new app).
 * From private mode, or with something like a key in it, it is only in memory. On the main thread.
 */
object Unsent {
    const val NEW = ""
    private var all: LinkedHashMap<String, String>? = null
    private val secret = HashSet<String>()

    private fun file(c: Context) = File(File(c.filesDir, "apps").apply { mkdirs() }, "unsent.json")
    private fun map(c: Context) = all ?: LinkedHashMap<String, String>().also { m ->
        try { JSONObject(file(c).readText()).let { o -> for (k in o.keys()) m[k] = o.getString(k) } } catch (_: Exception) { }
        all = m
    }
    private fun save(c: Context) {
        val m = map(c).filterKeys { it !in secret }; val f = file(c)
        try { if (m.isEmpty()) f.delete() else { val t = File(f.path + ".tmp"); t.writeText(JSONObject(m as Map<*, *>).toString()); t.renameTo(f) } } catch (_: Exception) { }
    }

    fun get(c: Context, id: String): String = map(c)[id].orEmpty()
    /** Blank = nothing waits. */
    fun put(c: Context, id: String, text: String) {
        val m = map(c); if (m[id].orEmpty() == text) return
        if (text.isBlank()) { m.remove(id); secret -= id } else { m[id] = text; if (Prefs(c).incognito || Secrets.inText(text)) secret += id }
        save(c)
    }
    /** Beside what waits already. */
    fun add(c: Context, id: String, text: String) { val was = get(c, id); if (text.isNotBlank() && !was.contains(text)) put(c, id, if (was.isBlank()) text else was + "\n\n" + text) }
    /** The changes that wait, with their apps. */
    fun changes(c: Context): List<Pair<MiniApp, String>> = map(c).filterKeys { it != NEW }.mapNotNull { (id, t) -> AppStore.find(c, id)?.let { it to t } }
    /** Tests: as after the process was stopped. */
    internal fun forget() { all = null; secret.clear() }
}
