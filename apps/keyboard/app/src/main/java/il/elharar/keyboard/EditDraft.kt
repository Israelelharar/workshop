package il.elharar.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.RectF
import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.util.IdentityHashMap
import java.util.concurrent.Executors

/**
 * The photo that is being edited, in the app's private files, in case the phone closes the editor in the middle: the picture once,
 * each sticker once, and the steps as text. There is one draft at a time. Never written in private mode (the editor sees to that).
 */
class EditDraft private constructor(private val ctx: Context, val id: String, private val arts: IdentityHashMap<PhotoLook.Art, String>) {
    constructor(ctx: Context) : this(ctx.applicationContext, java.lang.Long.toString(System.currentTimeMillis(), 36), IdentityHashMap())

    /** Dropped or finished: a save that is still waiting must not bring it back. */
    @Volatile private var over = false
    /** Only the newest state is worth writing. */
    @Volatile private var newest = 0

    /** Comes back at once. [from]: where the picture was opened from; if it can't be read any more, [photo] itself is saved. */
    fun save(photo: Photo, from: Uri?, steps: List<PhotoState>, tool: String) {
        val l = ArrayList(steps); val n = ++newest
        work { if (!over && n == newest) try { write(photo, from, l, tool) } catch (_: Throwable) { File(dir(ctx), "tmp").delete() } }
    }
    /** Back at the start: there is nothing to come back to. The next step begins it again. */
    fun empty() { newest++; work { arts.clear(); wipe(ctx) } }
    fun drop() { over = true; empty() }

    private fun write(photo: Photo, from: Uri?, steps: List<PhotoState>, tool: String) {
        val d = dir(ctx); val mine = File(d, "$id.json")
        if (!mine.isFile) { wipe(ctx); arts.clear(); d.mkdirs(); savePhoto(photo, from) }
        val lines = IdentityHashMap<PhotoStroke, Int>(); val looks = IdentityHashMap<PhotoLook, Int>(); val jl = JSONArray(); val jk = JSONArray(); val js = JSONArray()
        for (s in steps) js.put(JSONObject().put("w", s.w.toDouble()).put("h", s.h.toDouble()).put("turn", floats(FloatArray(9).also { s.turn.getValues(it) })).put("crop", floats(floatArrayOf(s.crop.left, s.crop.top, s.crop.right, s.crop.bottom)))
            .put("filter", s.filter).put("bright", s.bright).put("contrast", s.contrast).put("warmth", s.warmth)
            .put("lines", JSONArray(s.strokes.map { k -> lines.getOrPut(k) { jl.put(JSONObject().put("p", floats(k.pts)).put("w", k.width.toDouble()).put("c", k.color).put("hide", k.hide).put("glow", k.glow)); jl.length() - 1 } }))
            .put("items", JSONArray(s.items.map { i -> JSONObject().put("id", i.id).put("at", floats(floatArrayOf(i.x, i.y, i.s, i.deg))).put("look", looks.getOrPut(i.look) { jk.put(look(i.look)); jk.length() - 1 }) })))
        val t = File(d, "tmp")
        t.writeText(JSONObject().put("tool", tool).put("lines", jl).put("looks", jk).put("steps", js).toString())
        if (over) t.delete() else if (!t.renameTo(mine)) throw java.io.IOException("rename")
    }
    private fun savePhoto(photo: Photo, from: Uri?) {
        val f = File(dir(ctx), PHOTO)
        // The file as it is: nothing gets worse, and it is quicker than writing a picture anew.
        val same = from != null && try { (ctx.contentResolver.openInputStream(from)?.use { i -> f.outputStream().use { o -> val b = ByteArray(1 shl 16); var n = 0L; while (true) { val k = i.read(b); if (k < 0) break; n += k; if (n > MOST) break; o.write(b, 0, k) }; n } } ?: 0L) in 1..MOST } catch (_: Exception) { false }
        if (!same) f.outputStream().use { if (!photo.base.compress(if (photo.base.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 96, it)) throw java.io.IOException("photo") }
    }
    private fun look(l: PhotoLook): JSONObject = when (l) {
        is PhotoLook.Words -> JSONObject().put("text", l.text).put("font", l.font).put("color", l.color).put("style", l.style).put("emoji", l.emoji)
        is PhotoLook.Art -> JSONObject().put("art", arts.getOrPut(l) { "a${arts.size}.png".also { n -> File(dir(ctx), n).outputStream().use { o -> l.bmp.compress(Bitmap.CompressFormat.PNG, 100, o) } } }).put("desc", l.desc)
    }

    /** What was read back. */
    class Kept(val draft: EditDraft, val photo: Photo, val steps: List<PhotoState>, val tool: String)

    companion object {
        private const val PHOTO = "photo"
        private const val MOST = 40_000_000L
        private val ID = Regex("[a-z0-9]{1,14}\\.json")
        /** One after the other, so that a deleted draft stays deleted. Tests: at once ([EditActivity.inline]). */
        private val line = Executors.newSingleThreadExecutor { r -> Thread(r, "draft").apply { isDaemon = true } }
        private fun work(f: () -> Unit) { if (EditActivity.inline) f() else line.execute { try { f() } catch (_: Throwable) { } } }

        internal fun dir(c: Context) = File(c.filesDir, "edit_draft")
        private fun wipe(c: Context) { dir(c).deleteRecursively() }
        /** The id of the draft that waits, or null. */
        fun waiting(c: Context): String? = dir(c).list()?.firstOrNull { ID.matches(it) }?.removeSuffix(".json")

        /** Slow: it reads the picture. Null = there is none, or it is broken. */
        fun read(c: Context): Kept? {
            val id = waiting(c) ?: return null; val d = dir(c)
            return try {
                val o = JSONObject(File(d, "$id.json").readText()); val photo = Photo(Photo.read(c, Uri.fromFile(File(d, PHOTO)))!!)
                val arts = IdentityHashMap<PhotoLook.Art, String>()
                val lines = list(o, "lines") { PhotoStroke(floats(it.getString("p")), it.getDouble("w").toFloat(), it.getInt("c"), it.getBoolean("hide"), it.getBoolean("glow")) }
                val looks = list(o, "looks") { l -> if (l.has("art")) l.getString("art").let { n -> PhotoLook.Art(BitmapFactory.decodeFile(File(d, n).path)!!, l.getString("desc")).also { arts[it] = n } }
                    else PhotoLook.Words(c.applicationContext, l.getString("text"), l.getString("font"), l.getInt("color"), l.getInt("style"), l.getBoolean("emoji")) }
                val steps = list(o, "steps") { s -> val r = floats(s.getString("crop")); val on = s.getJSONArray("lines")
                    PhotoState(s.getDouble("w").toFloat(), s.getDouble("h").toFloat(), Matrix().apply { setValues(floats(s.getString("turn"))) }, RectF(r[0], r[1], r[2], r[3]), s.getString("filter"), s.getInt("bright"), s.getInt("contrast"), s.getInt("warmth"),
                        (0 until on.length()).map { lines[on.getInt(it)] }, list(s, "items") { i -> val a = floats(i.getString("at")); PhotoItem(looks[i.getInt("look")], a[0], a[1], a[2], a[3], i.getLong("id").also(PhotoItem::seen)) }) }
                // The places are counted on the picture: with another one they would mean nothing.
                if (steps.isEmpty() || steps[0].w != photo.start.w || steps[0].h != photo.start.h) null else Kept(EditDraft(c.applicationContext, id, arts), photo, steps, o.optString("tool"))
            } catch (_: Throwable) { null }
        }
        private fun <T> list(o: JSONObject, name: String, f: (JSONObject) -> T): List<T> = o.getJSONArray(name).let { a -> (0 until a.length()).map { f(a.getJSONObject(it)) } }
        private fun floats(v: FloatArray): String = Base64.encodeToString(ByteBuffer.allocate(v.size * 4).apply { v.forEach { putFloat(it) } }.array(), Base64.NO_WRAP)
        private fun floats(s: String): FloatArray = ByteBuffer.wrap(Base64.decode(s, Base64.NO_WRAP)).let { b -> FloatArray(b.remaining() / 4) { b.getFloat() } }
    }
}
