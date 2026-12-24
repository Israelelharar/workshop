package il.elharar.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A saved drawing: [title] = what the user asked for. */
class Work(val id: String, val kind: DrawKind, val title: String)

/** "My works": the last [MAX] drawings and edited photos, only in the app's private files. Slow: off the main thread. */
object Works {
    const val MAX = 60
    const val THUMB = 192
    /** Sent "to the chat" from the photo editor: the keyboard opens on it, if it comes up in the next few minutes. */
    private var next: Pair<String, Long>? = null
    fun openNext(id: String) { next = id to android.os.SystemClock.elapsedRealtime() }
    fun takeNext(): String? = next?.also { next = null }?.takeIf { android.os.SystemClock.elapsedRealtime() - it.second < 5 * 60_000 }?.first

    internal fun dir(c: Context) = File(c.filesDir, "works").apply { mkdirs() }
    private fun index(c: Context) = File(dir(c), "index.json")
    private var last = 0L

    /** Newest first. */
    @Synchronized fun list(c: Context): List<Work> {
        val a = try { JSONArray(index(c).readText()) } catch (_: Exception) { return found(c) }
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { Work(it.optString("id"), DrawKind.of(it.optString("kind")), it.optString("title")) }
            .filter { ID.matches(it.id) && (File(dir(c), "${it.id}.svg").isFile || photo(c, it.id) != null) }
    }
    /** The list is missing or broken (the phone went off in the middle): what is there from the files, or the next save would forget them all. */
    private fun found(c: Context) = (dir(c).list() ?: emptyArray()).filter { it.endsWith(".svg") || it.endsWith(".jpg") || it.endsWith(CLEAR) }.sortedDescending()
        .map { val k = if (!it.endsWith(".svg")) DrawKind.PHOTO else DrawKind.PICTURE; Work(it.substringBefore('.'), k, k.label) }.filter { ID.matches(it.id) }

    private fun save(c: Context, l: List<Work>) {
        val t = File(dir(c), "index.tmp"); t.writeText(JSONArray(l.map { JSONObject().put("id", it.id).put("kind", it.kind.id).put("title", it.title) }).toString())
        if (!t.renameTo(index(c))) throw java.io.IOException("index")
    }

    /** [svg] = the drawing, or [photo] = the finished picture; [art] = how it looks, for the small picture. Null if it couldn't be saved. */
    @Synchronized fun add(c: Context, kind: DrawKind, title: String, art: Bitmap, svg: String? = null, photo: File? = null): Work? {
        val id = "w" + maxOf(System.currentTimeMillis(), last + 1).also { last = it }
        return try { put(c, id, kind, title, art, svg, photo) } catch (_: Exception) { files(c, id).forEach(File::delete); null } // half a work only takes room
    }
    private fun put(c: Context, id: String, kind: DrawKind, title: String, art: Bitmap, svg: String?, photo: File?): Work {
        val k = THUMB.toFloat() / maxOf(art.width, art.height)
        val small = Bitmap.createScaledBitmap(art, (art.width * k).toInt().coerceAtLeast(1), (art.height * k).toInt().coerceAtLeast(1), true)
        File(dir(c), "$id.png").outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (svg != null) File(dir(c), "$id.svg").writeText(svg)
        photo?.copyTo(File(dir(c), id + if (photo.extension == "png") CLEAR else ".jpg"), true)
        val w = Work(id, kind, title.trim().take(120)); val all = listOf(w) + list(c).filter { it.id != id }
        save(c, all.take(MAX)); all.drop(MAX).forEach { files(c, it.id).forEach(File::delete) }
        return w
    }

    @Synchronized fun delete(c: Context, id: String) { files(c, id).forEach(File::delete); try { save(c, list(c)) } catch (_: Exception) { } } // the files first: with a full phone that is what makes room

    private fun files(c: Context, id: String) = dir(c).listFiles { f -> f.name.startsWith("$id.") }?.toList() ?: emptyList()
    fun svg(c: Context, id: String): String? = try { File(dir(c), "$id.svg").readText() } catch (_: Exception) { null }
    fun photo(c: Context, id: String): File? = listOf(".jpg", CLEAR).map { File(dir(c), id + it) }.firstOrNull { it.isFile }
    fun thumb(c: Context, id: String): Bitmap? = try { BitmapFactory.decodeFile(File(dir(c), "$id.png").path) } catch (_: Throwable) { null }
    private val ID = Regex("w\\d+")
    /** A finished picture without a background ("id.png" is the small one). */
    private const val CLEAR = ".full.png"
}
