package il.elharar.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.max

/** What the AI answered to a wish: a few colors and the kind of keys ([spec]), and the scene ([svg]). */
internal class AiDesign(val spec: JSONObject, val svg: String) {
    val name get() = spec.optString("name")

    companion object {
        /** Reads an answer that has the JSON and the picture in it, also with words or ``` around them, or the picture inside the JSON. Null = nothing usable. */
        fun parse(answer: String): AiDesign? {
            val o = firstObject(answer) ?: return null
            val svg = o.optString("svg").takeIf { "<svg" in it } ?: answer.indexOf("<svg").let { i -> if (i < 0) return null else answer.substring(i) }
            if (Svg.parse(svg) == null) return null
            val to = svg.lastIndexOf("</svg>")
            val keep = JSONObject()
            for (k in listOf("dark", "top", "bottom", "key", "fn", "accent", "accent2", "trim", "keys", "tones")) if (o.has(k)) keep.put(k, o.get(k))
            keep.put("name", cleanName(o.optString("name")).ifEmpty { "העיצוב שלי" })
            return AiDesign(keep, if (to > 0) svg.substring(0, to + 6) else svg)
        }

        fun cleanName(s: String) = s.replace(Regex("\\s+"), " ").filter { !it.isISOControl() }.trim().take(24).trim()

        private fun firstObject(s: String): JSONObject? {
            val from = s.indexOf('{'); if (from < 0) return null
            var depth = 0; var quoted = false; var i = from
            while (i < s.length) {
                val c = s[i]
                if (quoted) { if (c == '\\') i++ else if (c == '"') quoted = false }
                else when (c) { '"' -> quoted = true; '{' -> depth++; '}' -> if (--depth == 0) return try { JSONObject(s.substring(from, i + 1)) } catch (_: Exception) { null } }
                i++
            }
            return null
        }
    }

    /**
     * The theme. The model only suggests: every color is moved until the text on it is clearly readable. All of a theme
     * is dark with light letters or light with dark ones, because letters, signs and strip share their backgrounds.
     */
    fun theme(id: String): KbTheme {
        fun color(k: String, or: Int) = colorOf(spec.optString(k)) ?: or
        val rawTop = color("top", if (spec.optBoolean("dark", true)) 0xFF1D2240.toInt() else 0xFFEAF1FF.toInt())
        val light = if (spec.has("dark")) !spec.optBoolean("dark") else Tint.lum(rawTop) > 0.3f
        val ink = if (light) Tint.mix(0xFF120F1A.toInt(), rawTop, 0.06f) else Color.WHITE
        fun on(c: Int, want: Float) = KeyMaterials.safe(Tint.solid(c), ink, want)
        val style = spec.optString("keys").takeIf { it in KeyMaterials.STYLES } ?: "glass"; val clear = KeyMaterials.clear(style)
        val top = on(rawTop, if (light) 9.5f else 8.5f); val bottom = on(color("bottom", rawTop), 8f)
        val key = on(color("key", Tint.mix(rawTop, ink, 0.12f)), if (clear) 8f else 6.5f)
        val shade = if (light) Color.BLACK else Color.WHITE
        val fn = on(color("fn", Tint.mix(key, top, 0.5f)), if (clear) 7.5f else 6f).let { if (Tint.contrast(it, key) < 1.06f) on(Tint.mix(it, shade, 0.08f), 6f) else it }
        val rawAccent = color("accent", 0xFFFFB347.toInt()); val on = Tint.inkOn(rawAccent)
        val accent = KeyMaterials.safe(rawAccent, on, 4.9f); val accent2 = KeyMaterials.safe(color("accent2", rawAccent), on, 4.9f)
        val tones = spec.optJSONArray("tones")?.let { a -> (0 until minOf(8, a.length())).mapNotNull { colorOf(a.optString(it)) }.map { on(it, 5.8f) } } ?: emptyList()
        return KbTheme(id, name, top, bottom, if (clear) Tint.alpha(key, 0xD6) else key, if (clear) Tint.alpha(on(Tint.mix(key, accent, 0.4f), 6.5f), 0xE0) else on(Tint.mix(key, accent, 0.34f), 5.2f),
            if (clear) Tint.alpha(fn, 0xD6) else fn, ink, Tint.mix(ink, top, 0.05f), Tint.readable(Tint.mix(ink, key, 0.2f), key, 4.4f), accent, on, Tint.alpha(Color.BLACK, if (light) 0x50 else 0x98),
            keyStroke = if (Tint.contrast(key, top) < 1.12f) Tint.mix(key, shade, 0.18f) else 0, light = light, accent2 = accent2, art = AiThemes.ART + id, keyStyle = style,
            keyTrim = color("trim", accent), tones = tones, veil = ThemeWorlds.VEIL, calm = true)
    }

    private fun colorOf(s: String): Int? = if (!s.trim().startsWith("#")) null else try { Tint.solid(Color.parseColor(s.trim().let { if (it.length == 4) "#" + it.drop(1).map { c -> "$c$c" }.joinToString("") else it })) } catch (_: Exception) { null }
}

/** The saved themes that were made from a description: a short list in the settings, and a picture file for each. */
internal object AiThemes {
    /** [KbTheme.art] of a scene that is an SVG picture. */
    const val ART = "svg:"
    const val PREFIX = "ai_"
    const val MAX = 12
    private var raw = ""
    private var list: List<KbTheme> = emptyList()
    private var dir: File? = null
    /** Scenes that are not saved (yet). */
    private val drafts = object : LinkedHashMap<String, Svg>() { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Svg>) = size > 3 }

    fun isAi(id: String) = id.startsWith(PREFIX)

    /** Called on every opening of the keyboard, so it reads the list only when it changed. The pictures are read when they are painted. */
    @Synchronized fun all(context: Context): List<KbTheme> {
        val now = Prefs(context).aiThemes
        dir = File(context.filesDir, "themes")
        if (now != raw) { list = entries(now).mapNotNull { (id, o) -> try { AiDesign(o, "").theme(id) } catch (_: Exception) { null } }; raw = now }
        return list
    }

    private fun entries(s: String): List<Pair<String, JSONObject>> = try { JSONArray(s).let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { it.getString("id") to it.getJSONObject("spec") } } } catch (_: Exception) { emptyList() }
    private fun store(context: Context, l: List<Pair<String, JSONObject>>) {
        Prefs(context).aiThemes = if (l.isEmpty()) "" else JSONArray(l.map { (id, o) -> JSONObject().put("id", id).put("spec", o) }).toString()
        all(context)
    }

    fun full(context: Context) = all(context).size >= MAX

    /** Shows [d] without saving it. */
    @Synchronized fun draft(d: AiDesign, id: String): KbTheme { Svg.parse(d.svg)?.let { drafts[id] = it }; return d.theme(id) }

    /** Saves [d] as a new theme and returns its id; null = there is no room, or it could not be written. */
    fun save(context: Context, d: AiDesign, wanted: String = ""): String? {
        if (full(context)) return null
        var at = System.currentTimeMillis(); while (all(context).any { it.id == PREFIX + at.toString(36) }) at++ // several come at once from a backup
        // One that comes back from a backup keeps its id: a deleted theme is the same theme again.
        val id = if (Regex("ai_[a-z0-9]{1,12}").matches(wanted) && all(context).none { it.id == wanted }) wanted else PREFIX + at.toString(36)
        return try {
            val f = File(dir!!.apply { mkdirs() }, "$id.svg"); f.writeText(d.svg)
            store(context, listOf(id to d.spec) + entries(Prefs(context).aiThemes)); id
        } catch (_: Exception) { null }
    }

    /** For the backup: the description and the picture of each, the oldest first. */
    fun designs(context: Context): List<Pair<String, AiDesign>> { all(context); return entries(Prefs(context).aiThemes).reversed().mapNotNull { (id, o) -> try { id to AiDesign(o, File(dir!!, "$id.svg").readText()) } catch (_: Exception) { null } } }

    fun rename(context: Context, id: String, name: String) {
        val n = AiDesign.cleanName(name); if (n.isEmpty()) return
        store(context, entries(Prefs(context).aiThemes).onEach { (i, o) -> if (i == id) o.put("name", n) })
    }

    fun delete(context: Context, id: String) {
        val p = Prefs(context)
        if (p.themeId == id) p.themeId = Themes.DEFAULT_ID
        if (p.nightThemeId == id) p.nightThemeId = ""
        store(context, entries(p.aiThemes).filter { it.first != id })
        try { File(dir!!, "$id.svg").delete() } catch (_: Exception) { }
    }

    private fun scene(id: String): Svg? = synchronized(this) { drafts[id] } ?: try { dir?.let { Svg.parse(File(it, "$id.svg").readText()) } } catch (_: Exception) { null }

    /** Paints the scene of [t]; without a picture there is still its sky. */
    fun paint(c: Canvas, t: KbTheme, w: Float, h: Float) {
        val p = Paint(Paint.DITHER_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h, t.bgTop, t.bgBottom, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, p)
        val svg = scene(t.art!!.removePrefix(ART))
        if (svg != null) try {
            if (w / h < 1.9f) { val s = max(w / 412f, h / 300f); svg.draw(c, RectF(w / 2 - 206 * s, 0f, w / 2 + 206 * s, 300 * s), true) }
            else for (side in 0..1) { // a low, wide keyboard: the scene twice, side by side like in a mirror, so that its top still fits in the strip
                val s = max(w / 824f, h / 300f)
                c.save(); if (side == 1) { c.translate(w, 0f); c.scale(-1f, 1f) }; c.clipRect(0f, 0f, w / 2 + 0.5f, h); svg.draw(c, RectF(0f, 0f, 412 * s, 300 * s), true); c.restore()
            }
        } catch (_: Exception) { }
        p.shader = LinearGradient(0f, h * 0.84f, 0f, h, intArrayOf(Tint.alpha(t.bgBottom, 0), Tint.alpha(t.bgBottom, 0xC0), t.bgBottom, t.bgBottom), floatArrayOf(0f, 0.7f, 0.97f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, h * 0.84f, w, h, p)
    }
}
