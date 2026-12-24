package il.elharar.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile

/** One small app of the user: a single HTML file with a name, an emoji and a color. [ready] = one that came with the keyboard, unchanged. */
class MiniApp(val id: String, val name: String, val icon: String, val color: Int, val created: Long, val used: Long, val version: Int, val versions: List<Ver>, val ready: Boolean = false) {
    /** [note]: what the user asked for. */
    class Ver(val n: Int, val note: String, val at: Long)
    val fresh get() = !ready && used == 0L
}

/** What can be read from the HTML that the model wrote. */
object AppCode {
    private val START = Regex("<!doctype\\s+html|<html[\\s>]", RegexOption.IGNORE_CASE)
    private val FENCE = Regex("```[a-zA-Z]*\\s*\\n(.*?)```", RegexOption.DOT_MATCHES_ALL)
    private val TITLE = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val META = Regex("<meta\\s[^>]*>", RegexOption.IGNORE_CASE)
    private val COLOR = Regex("#([0-9a-fA-F]{6}|[0-9a-fA-F]{3})")
    private fun count(s: String, tag: String) = Regex(tag, RegexOption.IGNORE_CASE).findAll(s).count()

    /** The file inside an answer, also when the model wrapped it in ``` or added a few words. Null = there is no whole app in it. */
    fun fromAnswer(answer: String): String? {
        val at = START.find(answer)?.range?.first
        var t = if (at != null) answer.substring(at) else FENCE.find(answer)?.groupValues?.get(1) ?: answer.trim().takeIf { it.startsWith("<") } ?: return null
        val end = t.lastIndexOf("</html>", ignoreCase = true)
        t = if (end > 0) t.substring(0, end + 7) else t.trimEnd().removeSuffix("```").trimEnd()
        if (count(t, "<script[\\s>]") > count(t, "</script\\s*>")) return null // stopped in the middle
        return t.takeIf { it.length >= 30 && Regex("<(script|style|body|main|div|button|input|canvas|svg|p|h1)[\\s>]", RegexOption.IGNORE_CASE).containsMatchIn(it) }
    }

    fun title(html: String): String {
        val s = TITLE.find(html)?.groupValues?.get(1).orEmpty().replace(Regex("<[^>]*>"), "")
            .replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        return clean(s).ifEmpty { "אפליקציה" }
    }
    /** A name on one line, without invisible characters. */
    fun clean(s: String) = s.map { if (it.isISOControl() || it in '\u200b'..'\u200f' || it in '\u2028'..'\u202e' || it in '\u2066'..'\u2069') ' ' else it }.joinToString("")
        .trim().replace(Regex("\\s+"), " ").let { if (it.length > 40) it.take(39).trimEnd() + "…" else it }

    private fun meta(html: String, name: String): String? {
        fun attr(tag: String, a: String) = Regex("\\b$a\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
        return META.findAll(html).firstOrNull { attr(it.value, "name").equals(name, true) }?.let { attr(it.value, "content") }
    }
    /** Its first emoji; words and markup are not an icon. */
    fun icon(html: String): String {
        val s = meta(html, "app-icon")?.trim().orEmpty()
        if (s.isEmpty() || s[0].code < 0x203C || s[0].isLetterOrDigit()) return "✨"
        return s.substring(0, firstGrapheme(s))
    }
    fun color(html: String, id: String): Int = meta(html, "theme-color")?.trim()?.let { COLOR.matchEntire(it)?.groupValues?.get(1) }
        ?.let { h -> Color.parseColor("#" + if (h.length == 3) h.map { "$it$it" }.joinToString("") else h) } ?: AppArt.COLORS[(id.hashCode() and 0x7fffffff) % AppArt.COLORS.size]
}

/** Length of the first visible character: an emoji can be many code units long. */
private fun firstGrapheme(s: String): Int =
    try { android.icu.text.BreakIterator.getCharacterInstance().run { setText(s); next() } } catch (_: Throwable) { Character.charCount(s.codePointAt(0)) }.coerceIn(1, minOf(s.length, 24))

/**
 * The user's apps, in files/apps/<id>: meta.json and v<n>.html, the last [KEEP] versions. Read from disk every time and
 * changed under a file lock, because the apps run in a process of their own (see [RunActivity]).
 */
object AppStore {
    const val MAX_APPS = 60
    const val MAX_HTML = 400_000
    const val KEEP = 5
    private val ID = Regex("[a-z0-9]{2,16}")
    /** [RunActivity] loads the page of a deleted app once more, only to empty its storage. */
    private const val WIPE = "wipe.txt"

    /** Came with the keyboard (assets/apps). The names are here so that no file is read just to list them. */
    val READY = listOf(
        MiniApp("tip", "חלוקת חשבון", "🧾", 0xFF0F5C4D.toInt(), 0, 0, 0, emptyList(), true),
        MiniApp("list", "רשימת קניות", "🛒", 0xFFE4572E.toInt(), 0, 0, 0, emptyList(), true),
        MiniApp("wheel", "גלגל המזל", "🎡", 0xFFC2185B.toInt(), 0, 0, 0, emptyList(), true),
        MiniApp("memory", "משחק זיכרון", "🃏", 0xFF5B3DF5.toInt(), 0, 0, 0, emptyList(), true),
        MiniApp("train", "רכבת הנוסעים", "🚂", 0xFF1F6F5C.toInt(), 0, 0, 0, emptyList(), true),
    )

    private fun root(ctx: Context) = File(ctx.filesDir, "apps").apply { mkdirs() }
    private fun dir(ctx: Context, id: String) = File(root(ctx), id)

    @Synchronized private fun <T> locked(ctx: Context, f: () -> T): T =
        RandomAccessFile(File(root(ctx), ".lock"), "rw").use { r -> val l = try { r.channel.lock() } catch (_: Exception) { null }; try { f() } finally { try { l?.release() } catch (_: Exception) { } } }

    private fun write(f: File, s: String) {
        val t = File(f.path + ".tmp")
        try { t.writeText(s); if (!t.renameTo(f)) throw java.io.IOException("rename") } catch (e: Exception) { t.delete(); throw e }
    }

    private fun json(ctx: Context, id: String): JSONObject? = try { JSONObject(File(dir(ctx, id), "meta.json").readText()) } catch (_: Exception) { null }
    private fun parse(id: String, o: JSONObject): MiniApp {
        val a = o.getJSONArray("versions")
        return MiniApp(id, o.getString("name"), o.getString("icon"), o.getInt("color"), o.optLong("created"), o.optLong("used"), o.getInt("v"),
            (0 until a.length()).map { a.getJSONObject(it).let { v -> MiniApp.Ver(v.getInt("n"), v.optString("note"), v.optLong("at")) } })
    }
    private fun edit(ctx: Context, id: String, f: (JSONObject) -> Unit) = locked(ctx) {
        val o = json(ctx, id) ?: return@locked false
        f(o); write(File(dir(ctx, id), "meta.json"), o.toString()); true
    }

    /** The user's own, the last used (or made) first. */
    fun mine(ctx: Context): List<MiniApp> = (root(ctx).list() ?: emptyArray()).filter { ID.matches(it) }
        .mapNotNull { id -> json(ctx, id)?.let { try { parse(id, it) } catch (_: Exception) { null } } }.sortedByDescending { maxOf(it.used, it.created) }
    /** Those that came with the keyboard; one that was changed is among [mine]. */
    fun ready(ctx: Context) = READY.filter { !File(dir(ctx, it.id), "meta.json").isFile }

    /** Null for anything that is not an app here: ids also come from outside (home screen shortcuts). */
    fun find(ctx: Context, id: String?): MiniApp? {
        if (id == null || !ID.matches(id)) return null
        return json(ctx, id)?.let { try { parse(id, it) } catch (_: Exception) { null } } ?: READY.firstOrNull { it.id == id }
    }

    fun html(ctx: Context, app: MiniApp, version: Int = app.version): String? = try {
        if (app.ready) ctx.assets.open("apps/${app.id}.html").use { it.readBytes().toString(Charsets.UTF_8) } else File(dir(ctx, app.id), "v$version.html").readText()
    } catch (_: Exception) { null }

    class Full : Exception()
    class TooBig : Exception()

    private fun put(ctx: Context, id: String, html: String, note: String, name: String? = null, n: Int = 1): MiniApp {
        if (html.length > MAX_HTML) throw TooBig()
        val now = System.currentTimeMillis(); dir(ctx, id).mkdirs()
        write(File(dir(ctx, id), "v$n.html"), html)
        val o = JSONObject().put("name", name ?: AppCode.title(html)).put("named", name != null).put("icon", AppCode.icon(html)).put("color", AppCode.color(html, id))
            .put("created", now).put("used", 0).put("v", n).put("versions", JSONArray().put(JSONObject().put("n", n).put("note", note).put("at", now)))
        write(File(dir(ctx, id), "meta.json"), o.toString())
        return parse(id, o)
    }
    private fun newId(ctx: Context): String { while (true) { val s = "a" + (1..9).map { ALPHABET.random() }.joinToString(""); if (!dir(ctx, s).exists()) return s } }

    /** Only what the user sees in his list counts: a folder left by a save that failed can't be deleted there. */
    fun full(ctx: Context) = (root(ctx).list() ?: emptyArray()).count { ID.matches(it) && File(dir(ctx, it), "meta.json").isFile } >= MAX_APPS

    fun create(ctx: Context, html: String, note: String): MiniApp = locked(ctx) { if (full(ctx)) throw Full(); put(ctx, newId(ctx), html, note) }

    /** The new version becomes the one that runs. A ready-made app turns into one of the user's, under the same id, so what was saved in it stays. */
    fun addVersion(ctx: Context, id: String, html: String, note: String): MiniApp = locked(ctx) {
        if (html.length > MAX_HTML) throw TooBig()
        var o = json(ctx, id)
        if (o == null) {
            val r = READY.firstOrNull { it.id == id } ?: throw java.io.FileNotFoundException(id)
            if (full(ctx)) throw Full()
            put(ctx, id, html(ctx, r) ?: throw java.io.FileNotFoundException(id), "הגרסה המקורית"); o = json(ctx, id)!!
        }
        val vs = o.getJSONArray("versions"); val list = (0 until vs.length()).map { vs.getJSONObject(it) }
        val n = list.maxOf { it.getInt("n") } + 1; val was = o.getInt("v"); val now = System.currentTimeMillis()
        write(File(dir(ctx, id), "v$n.html"), html)
        // The one it was made from stays even when it is old.
        val keep = ArrayList(list).apply { while (size > KEEP - 1) remove(first { it.getInt("n") != was }) }
        o.put("versions", JSONArray(keep + JSONObject().put("n", n).put("note", note).put("at", now))).put("v", n)
        if (!o.optBoolean("named")) o.put("name", AppCode.title(html))
        o.put("icon", AppCode.icon(html)).put("color", AppCode.color(html, id))
        write(File(dir(ctx, id), "meta.json"), o.toString())
        for (v in list - keep.toSet()) File(dir(ctx, id), "v${v.getInt("n")}.html").delete()
        parse(id, o)
    }

    fun useVersion(ctx: Context, id: String, n: Int) = File(dir(ctx, id), "v$n.html").isFile && edit(ctx, id) { it.put("v", n) }
    fun used(ctx: Context, id: String) = edit(ctx, id) { it.put("used", System.currentTimeMillis()) }
    fun rename(ctx: Context, id: String, name: String): Boolean {
        val s = AppCode.clean(name); if (s.isEmpty()) return false
        if (json(ctx, id) == null) READY.firstOrNull { it.id == id }?.let { r -> val h = html(ctx, r) ?: return false; locked(ctx) { if (full(ctx)) throw Full(); put(ctx, id, h, "הגרסה המקורית") } }
        return edit(ctx, id) { it.put("name", s).put("named", true) }
    }
    fun copy(ctx: Context, app: MiniApp): MiniApp { val h = html(ctx, app) ?: throw java.io.FileNotFoundException(app.id); return locked(ctx) { if (full(ctx)) throw Full(); put(ctx, newId(ctx), h, "עותק של ${app.name}", AppCode.clean(app.name.take(32) + " 2")) } }
    fun delete(ctx: Context, id: String) { if (!ID.matches(id)) return; locked(ctx) { dir(ctx, id).deleteRecursively(); File(root(ctx), WIPE).appendText("$id\n") } }
    /** Ids whose saved data still has to be emptied; each is given once. */
    fun takeWipes(ctx: Context): List<String> = locked(ctx) {
        val f = File(root(ctx), WIPE); if (!f.isFile) return@locked emptyList()
        f.readLines().filter { ID.matches(it) }.distinct().also { f.delete() }
    }

    // ---- for the backup ([AppBackup]) ----

    fun pack(ctx: Context, a: MiniApp): JSONObject? {
        val o = json(ctx, a.id) ?: return null; val vs = JSONArray()
        for (v in a.versions) html(ctx, a, v.n)?.let { vs.put(JSONObject().put("n", v.n).put("note", v.note).put("at", v.at).put("html", it)) }
        return if (vs.length() == 0) null else JSONObject().put("id", a.id).put("name", a.name).put("named", o.optBoolean("named")).put("created", a.created).put("used", a.used).put("v", a.version).put("versions", vs)
    }
    /** Marks of the user's apps: those that are here are not added once more. */
    fun pages(ctx: Context): Set<String> = mine(ctx).flatMapTo(HashSet()) { a -> a.versions.mapNotNull { v -> html(ctx, a, v.n)?.let { AppBackup.mark(a.id, it) } } + listOfNotNull(html(ctx, a)?.let { AppBackup.mark(a.name, it) }) }
    /** True = added, false = it is here already ([here] from [pages]), null = not a whole app. Every page passes what a new one has to pass. */
    fun unpack(ctx: Context, o: JSONObject, here: Set<String>): Boolean? = locked(ctx) {
        class V(val n: Int, val note: String, val at: Long, val html: String)
        val now = System.currentTimeMillis()
        val all = AppBackup.versions(o.getJSONArray("versions")).mapNotNull { v -> AppCode.fromAnswer(v.optString("html"))?.takeIf { it.length <= MAX_HTML }?.let { V(v.optInt("n"), v.optString("note").take(AppMaker.MAX_TEXT), v.optLong("at").coerceIn(0, now), it) } }.takeLast(KEEP)
        val open = all.firstOrNull { it.n == o.optInt("v") } ?: all.lastOrNull() ?: return@locked null
        val name = AppCode.clean(o.optString("name")).ifEmpty { AppCode.title(open.html) }
        val old = o.optString("id").takeIf { i -> i.length == 10 && ID.matches(i) || READY.any { it.id == i } }
        if (AppBackup.mark(name, open.html) in here || old != null && AppBackup.mark(old, open.html) in here) return@locked false
        if (full(ctx)) throw Full()
        // Its own id if it is free: then a shortcut on the home screen and what was saved in it still fit.
        val id = old?.takeIf { !File(dir(ctx, it), "meta.json").isFile } ?: newId(ctx)
        dir(ctx, id).deleteRecursively(); dir(ctx, id).mkdirs()
        all.forEachIndexed { i, v -> write(File(dir(ctx, id), "v${i + 1}.html"), v.html) }
        write(File(dir(ctx, id), "meta.json"), JSONObject().put("name", name).put("named", o.optBoolean("named")).put("icon", AppCode.icon(open.html)).put("color", AppCode.color(open.html, id))
            .put("created", o.optLong("created").coerceIn(0, now)).put("used", o.optLong("used").coerceIn(0, now)).put("v", all.indexOf(open) + 1)
            .put("versions", JSONArray(all.mapIndexed { i, v -> JSONObject().put("n", i + 1).put("note", v.note).put("at", v.at) })).toString())
        true
    }

    // ---- the request that is being answered, so that it is not lost with the process ----

    private fun pendingFile(ctx: Context) = File(root(ctx), "pending.json")
    fun savePending(ctx: Context, kind: String, text: String, appId: String?) = try { write(pendingFile(ctx), JSONObject().put("kind", kind).put("text", text).put("app", appId ?: "").toString()) } catch (_: Exception) { }
    fun pending(ctx: Context): Triple<String, String, String?>? = try { JSONObject(pendingFile(ctx).readText()).let { Triple(it.getString("kind"), it.getString("text"), it.getString("app").ifEmpty { null }) } } catch (_: Exception) { null }
    fun clearPending(ctx: Context) { pendingFile(ctx).delete() }

    private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"
}

/** How an app looks from outside: its emoji on a keycap of its own color. */
object AppArt {
    val COLORS = intArrayOf(0xFF3B5BDB.toInt(), 0xFF0B7285.toInt(), 0xFF2B8A3E.toInt(), 0xFFD9480F.toInt(), 0xFFC2255C.toInt(), 0xFF6741D9.toInt(), 0xFF9C5700.toInt(), 0xFF364FC7.toInt())
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    /** Never so dark or so pale that it is lost on the screen behind it. */
    private fun face(color: Int): Int { val hsv = FloatArray(3); Color.colorToHSV(color, hsv); hsv[2] = hsv[2].coerceIn(0.42f, 0.94f); return Color.HSVToColor(hsv) }

    private fun emoji(c: Canvas, s: String, x: Float, y: Float, size: Float) {
        p.shader = null; p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = size
        val w = p.measureText(s); if (w > size * 1.4f) p.textSize = size * size * 1.4f / w
        val m = p.fontMetrics; c.drawText(s, x, y - (m.ascent + m.descent) / 2, p)
    }

    @Synchronized fun draw(c: Canvas, app: MiniApp, x: Float, y: Float, s: Float) {
        val f = face(app.color); val d = s * 0.06f; val rad = s * 0.27f
        p.shader = null; p.color = Ui.blend(f, Color.BLACK, 0.34f); r.set(x, y + d, x + s, y + s); c.drawRoundRect(r, rad, rad, p)
        p.color = Color.WHITE; p.shader = LinearGradient(0f, y, 0f, y + s, Ui.blend(f, Color.WHITE, 0.28f), f, Shader.TileMode.CLAMP)
        r.set(x, y, x + s, y + s - d); c.drawRoundRect(r, rad, rad, p)
        emoji(c, app.icon, x + s / 2, y + (s - d) / 2, s * 0.54f)
    }

    /** For the home screen: the launcher cuts its own shape out of the middle two thirds. */
    @Synchronized fun adaptive(app: MiniApp, size: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val c = Canvas(b); val f = face(app.color); val s = size.toFloat()
        p.color = Color.WHITE; p.shader = LinearGradient(0f, 0f, 0f, s, Ui.blend(f, Color.WHITE, 0.3f), f, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, s, s, p)
        emoji(c, app.icon, s / 2, s / 2, s * 0.37f)
        return b
    }

    /** The picture of the keyboard's panel: the tile stands above the caption. */
    @Synchronized fun card(app: MiniApp, w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val f = face(app.color)
        p.color = Color.WHITE; p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Ui.blend(f, Color.WHITE, 0.3f), Ui.blend(f, Color.BLACK, 0.12f), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        emoji(c, app.icon, w / 2f, h * 0.40f, w * 0.56f)
        return b
    }
}
