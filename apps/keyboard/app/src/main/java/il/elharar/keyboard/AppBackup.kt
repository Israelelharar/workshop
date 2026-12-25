package il.elharar.keyboard

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * The whole backup as a file: the text of [Backup], and after it a line for each theme made from a description, each work of [Works] and each small app of the user, with its versions. Apps are too
 * large for a shared text (Android carries about a megabyte between apps). What was saved inside the apps is kept by the browser part
 * of the phone and is not here. Slow: off the main thread.
 */
object AppBackup {
    private const val LINE = "app\t"
    private const val THEME = "design\t"
    private const val WORK = "work\t"
    /** All the works together, as text: a file that can still be sent and opened. Drawings are small; the oldest photos stay out. */
    private const val MAX_WORKS = 90_000_000L
    /** Longer than any real app; a file from outside must not fill the memory. */
    private const val MAX_LINE = 9_000_000
    private const val MAX_TEXT = 4_000_000
    private const val MAX_OPEN = 14_000_000

    /** [left] apps didn't go in: a damaged line, or (then [full]) no room in the list. [same]: here already. */
    class Result(val words: Int, val shortcuts: Int, val apps: Int, val same: Int, val left: Int, val full: Boolean, val themes: Int = 0, val themesLeft: Int = 0, val works: Int = 0, val worksLeft: Int = 0)

    /** What went into a file: [left] = works that were too large. */
    class Saved(val apps: Int, val works: Int, val left: Int)
    fun write(ctx: Context, prefs: Prefs, out: OutputStream): Saved {
        var n = 0; var works = 0; var left = 0; var room = MAX_WORKS; val w = out.bufferedWriter(Charsets.UTF_8)
        w.write(Backup.export(ctx, prefs).trimEnd('\n')); w.write("\n")
        for ((id, d) in AiThemes.designs(ctx)) { w.write(THEME); w.write(pack(JSONObject().put("id", id).put("spec", d.spec).put("svg", d.svg))); w.write("\n") }
        for (a in AppStore.mine(ctx)) {
            val o = AppStore.pack(ctx, a) ?: continue
            w.write(LINE); w.write(pack(o)); w.write("\n"); n++
        }
        for (x in Works.list(ctx)) {
            val o = Works.pack(ctx, x)?.let(::pack)
            if (o == null || o.length > MAX_LINE - 10 || o.length > room) { left++; continue }
            room -= o.length; w.write(WORK); w.write(o); w.write("\n"); works++
        }
        w.flush(); return Saved(n, works, left)
    }

    private fun pack(o: JSONObject): String {
        val z = ByteArrayOutputStream(); GZIPOutputStream(z).use { it.write(o.toString().toByteArray(Charsets.UTF_8)) }
        return Base64.encodeToString(z.toByteArray(), Base64.NO_WRAP)
    }

    /** True = added, false = here already, null = damaged or no room. Read the same way as an answer of the AI. */
    private fun theme(ctx: Context, o: JSONObject): Boolean? {
        val d = AiDesign.parse(o.getJSONObject("spec").toString() + o.getString("svg")) ?: return null
        if (AiThemes.designs(ctx).any { it.second.svg == d.svg }) return false
        return if (AiThemes.save(ctx, d, o.optString("id")) != null) true else null
    }

    /** Adds what isn't here yet; nothing that is here is changed or removed. Null = this is no backup. */
    fun read(ctx: Context, prefs: Prefs, input: InputStream): Result? {
        val r = input.bufferedReader(Charsets.UTF_8); val text = StringBuilder(); val sb = StringBuilder()
        var apps = 0; var same = 0; var left = 0; var full = false; var begun = false; var themes = 0; var themesLeft = 0; var works = 0; var worksLeft = 0
        val here = AppStore.pages(ctx) // as it was before: two apps of the backup may well be alike
        while (true) {
            sb.setLength(0); var over = false; var c = r.read(); if (c < 0) break
            while (c >= 0 && c != '\n'.code) { if (sb.length < MAX_LINE) sb.append(c.toChar()) else over = true; c = r.read() }
            if (sb.endsWith("\r")) sb.setLength(sb.length - 1)
            if (!begun) { if (sb.isBlank()) continue; if (!sb.trimStart('\uFEFF', ' ').startsWith(Backup.HEADER)) return null; begun = true; text.append(Backup.HEADER).append('\n'); continue }
            if (sb.startsWith(THEME)) { try { when (if (over) null else open(sb.substring(THEME.length))?.let { theme(ctx, it) }) { true -> themes++; false -> {}; null -> themesLeft++ } } catch (_: Exception) { themesLeft++ }; continue }
            if (sb.startsWith(WORK)) { try { when (if (over) null else open(sb.substring(WORK.length))?.let { Works.unpack(ctx, it) }) { true -> works++; false -> {}; null -> worksLeft++ } } catch (_: Throwable) { worksLeft++ }; continue }
            if (!sb.startsWith(LINE)) { if (!over && text.length + sb.length < MAX_TEXT) text.append(sb).append('\n'); continue }
            val o = if (over) null else open(sb.substring(LINE.length))
            try { when (if (o == null) null else AppStore.unpack(ctx, o, here)) { true -> apps++; false -> same++; null -> left++ } } catch (_: AppStore.Full) { left++; full = true } catch (_: Exception) { left++ }
        }
        val (w, s) = Backup.import(ctx, prefs, text.toString()) ?: return null
        return Result(w, s, apps, same, left, full, themes, themesLeft, works, worksLeft)
    }

    private fun open(s: String): JSONObject? = try {
        GZIPInputStream(ByteArrayInputStream(Base64.decode(s, Base64.NO_WRAP))).use { i ->
            val out = ByteArrayOutputStream(); val b = ByteArray(1 shl 14)
            while (true) { val n = i.read(b); if (n < 0) break; out.write(b, 0, n); if (out.size() > MAX_OPEN) return null }
            JSONObject(out.toString("UTF-8"))
        }
    } catch (_: Exception) { null }

    /** What happened, in words. */
    fun told(r: Result?): String {
        if (r == null) return "זה לא גיבוי של המקלדת. בוחרים את הקובץ, או מעתיקים את כל הטקסט"
        val l = listOfNotNull("${r.words} מילים", "${r.shortcuts} קיצורים", if (r.apps == 1) "אפליקציה אחת" else if (r.apps > 1) "${r.apps} אפליקציות" else null,
            if (r.themes == 1) "עיצוב אחד" else if (r.themes > 1) "${r.themes} עיצובים" else null,
            if (r.works == 1) "יצירה אחת" else if (r.works > 1) "${r.works} יצירות" else null)
        return "שוחזרו " + l.dropLast(1).joinToString(", ") + " ו-" + l.last() +
            (if (r.same > 0) ". ${apps(r.same)} כבר כאן" else "") +
            (if (r.themesLeft > 0) ". ${if (r.themesLeft == 1) "עיצוב אחד לא נכנס" else "${r.themesLeft} עיצובים לא נכנסו"} (אפשר עד ${AiThemes.MAX})" else "") +
            (if (r.worksLeft > 0) ". ${if (r.worksLeft == 1) "יצירה אחת לא נכנסה" else "${r.worksLeft} יצירות לא נכנסו"} (אפשר עד ${Works.MAX})" else "") +
            if (r.left == 0) "" else if (r.full) ". ${apps(r.left)} לא נכנסו, כי הרשימה מלאה (${AppStore.MAX_APPS})" else ". ${apps(r.left)} לא נכנסו, כי הקובץ פגום"
    }
    /** What was saved, in words. */
    fun told(s: Saved): String = "הגיבוי נשמר" + listOfNotNull(if (s.apps == 0) null else if (s.apps == 1) "אפליקציה אחת" else "${s.apps} אפליקציות",
        if (s.works == 0) null else if (s.works == 1) "יצירה אחת" else "${s.works} יצירות").let { if (it.isEmpty()) "" else ", עם " + it.joinToString(" ו-") } +
        if (s.left == 0) "" else if (s.left == 1) ". יצירה אחת גדולה מדי ולא נכנסה" else ". ${s.left} יצירות גדולות מדי ולא נכנסו"
    private fun apps(n: Int) = if (n == 1) "אפליקציה אחת" else "$n אפליקציות"
    fun name(): String = "גיבוי מקלדת שלי " + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date()) + ".txt"

    // ---- used by [AppStore] ----

    internal fun mark(name: String, html: String) = name + "\n" + java.security.MessageDigest.getInstance("SHA-256").digest(html.trim().toByteArray()).joinToString("") { "%02x".format(it) }
    internal fun versions(a: JSONArray) = (0 until minOf(a.length(), 50)).mapNotNull { a.optJSONObject(it) }
}
