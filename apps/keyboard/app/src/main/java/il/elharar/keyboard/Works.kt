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

    // ---- for the backup ([AppBackup]) ----

    /** Everything about one work; null if it can't be read or is too large for a backup. */
    internal fun pack(c: Context, w: Work): JSONObject? = try {
        fun b64(f: File) = android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
        val p = photo(c, w.id); val s = svg(c, w.id)
        if (p != null && p.length() > MAX_PHOTO || p == null && s == null) null
        else JSONObject().put("id", w.id).put("kind", w.kind.id).put("title", w.title).put("small", b64(File(dir(c), "${w.id}.png")))
            .also { o -> if (s != null) o.put("svg", s); if (p != null) o.put("photo", b64(p)).put("clear", p.name.endsWith(CLEAR)) }
    } catch (_: Throwable) { null }

    /** True = added in its place by age, false = here already, null = damaged or no room (nothing that is here makes way). */
    @Synchronized internal fun unpack(c: Context, o: JSONObject): Boolean? {
        val all = list(c); var id = o.getString("id"); if (!ID.matches(id) || id.length > 16) return null
        val s = o.optString("svg").ifEmpty { null }; val p = o.optString("photo").ifEmpty { null }?.let { android.util.Base64.decode(it, android.util.Base64.NO_WRAP) }
        if (s == null && p == null || s != null && Svg.parse(s) == null) return null
        if (all.any { w -> if (p != null) photo(c, w.id)?.takeIf { it.length() == p.size.toLong() }?.readBytes()?.contentEquals(p) == true else svg(c, w.id) == s }) return false
        if (all.size >= MAX) return null
        while (all.any { it.id == id }) id = "w" + (id.drop(1).toLong() + 1)
        val small = android.util.Base64.decode(o.getString("small"), android.util.Base64.NO_WRAP)
        fun picture(b: ByteArray, side: Int) = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(b, 0, b.size, it) }.let { it.outWidth in 1..side && it.outHeight in 1..side }
        if (!picture(small, 2 * THUMB) || p != null && (p.size > MAX_PHOTO || !picture(p, 8000))) return null // a file from outside
        return try {
            File(dir(c), "$id.png").writeBytes(small)
            if (s != null) File(dir(c), "$id.svg").writeText(s)
            if (p != null) File(dir(c), id + if (o.optBoolean("clear")) CLEAR else ".jpg").writeBytes(p)
            save(c, (all + Work(id, DrawKind.of(o.optString("kind")), o.optString("title").take(120))).sortedByDescending { it.id.drop(1).toLong() }); true
        } catch (e: Exception) { files(c, id).forEach(File::delete); null }
    }

    @Synchronized fun delete(c: Context, id: String) { files(c, id).forEach(File::delete); try { save(c, list(c)) } catch (_: Exception) { } } // the files first: with a full phone that is what makes room

    private fun files(c: Context, id: String) = dir(c).listFiles { f -> f.name.startsWith("$id.") }?.toList() ?: emptyList()
    fun svg(c: Context, id: String): String? = try { File(dir(c), "$id.svg").readText() } catch (_: Exception) { null }
    fun photo(c: Context, id: String): File? = listOf(".jpg", CLEAR).map { File(dir(c), id + it) }.firstOrNull { it.isFile }
    fun thumb(c: Context, id: String): Bitmap? = try {
        val f = File(dir(c), "$id.png").path; val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f, o)
        o.inSampleSize = 1; while (maxOf(o.outWidth, o.outHeight) / o.inSampleSize > 2 * THUMB) o.inSampleSize *= 2
        o.inJustDecodeBounds = false; BitmapFactory.decodeFile(f, o)
    } catch (_: Throwable) { null }
    private const val MAX_PHOTO = 4_500_000L
    private val ID = Regex("w\\d+")
    /** A finished picture without a background ("id.png" is the small one). */
    private const val CLEAR = ".full.png"
}
