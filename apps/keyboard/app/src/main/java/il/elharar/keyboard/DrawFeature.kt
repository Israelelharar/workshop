package il.elharar.keyboard

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityManager
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.exp

/**
 * Stickers, pictures and greeting cards that a text model paints as SVG and [Svg] draws, the saved works, and the way to the
 * photo editor. One request per tap; the drawing is seen while it is being painted, and sent only by another tap.
 */
class DrawFeature(h: KeyboardHost) : Feature(h) {
    override val id = "draw"

    private enum class Stage { HOME, WORKING, SHOW, ERROR, WORKS, DELETE, PHOTOS }
    /** One drawing of the current run. [art] is dropped when memory is short and made again. */
    private class Version(val svg: String?, var art: Bitmap?, val photo: File? = null) {
        /** A moving sticker: null = not made yet, empty = nothing in the drawing moves. */
        var frames: List<Bitmap>? = null
        var making = false
    }
    /** What was asked, to ask again. */
    private class Wish(val kind: DrawKind, val style: DrawStyle, val text: String, val words: String = "", val again: Int = 0, val base: String? = null, val change: String = "")

    private var stage = Stage.HOME
    private var kind = DrawKind.STICKER
    private var style = DrawStyle.of(host.prefs.drawStyle)
    private var ideas = emptyList<String>()

    private var wish: Wish? = null
    private var ask: AiAsk? = null
    private var retried = false
    private var percent = 0
    private var live: Bitmap? = null
    private var error = ""

    private val versions = ArrayList<Version>()
    private var at = 0
    private var again = 0
    /** Set when a saved work is shown. */
    private var opened: Work? = null
    private var toDelete: Work? = null
    private var sending = false

    private var works: List<Work>? = null
    private val thumbs = HashMap<String, Bitmap>()

    private val main = Handler(Looper.getMainLooper())
    private val io by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "drawing").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } } }
    /** For slow work; [f] gets what [work] returned, on the main thread (null after an error, also out of memory). */
    private fun <T> later(work: () -> T?, f: (T?) -> Unit) = io.execute { val r = try { work() } catch (_: Throwable) { null }; main.post { f(r) } }

    private val ctx: Context get() = host.context
    private val ready get() = host.ai.isReady()
    private fun painter() = when (host.prefs.aiProvider) { AiProvider.CLAUDE -> "Claude"; AiProvider.GEMINI -> "Gemini"; else -> "המודל" }

    // ---------------- the tools panel ----------------

    override fun tiles(): List<PanelEl.Btn> {
        fun tile(label: String, icon: String, ai: Boolean, f: () -> Unit) = PanelEl.Btn(label, icon, look = PanelEl.Look.TILE, ai = ai, action = f)
        return listOf(DrawKind.STICKER, DrawKind.MOVING, DrawKind.PICTURE, DrawKind.CARD).map { k -> tile(k.label, k.icon, true) { start(k) } } +
            tile("עריכת תמונה", "brush", false) { go(Stage.PHOTOS) } +
            PanelEl.Btn("היצירות שלי", "album", look = PanelEl.Look.LINK) { works = null; go(Stage.WORKS) }
    }

    private fun go(s: Stage) { stage = s; host.open(this) }

    /** Goes back to a drawing that is on its way or was not looked at yet; otherwise a new one. */
    private fun start(k: DrawKind) {
        if (ask != null) { wish?.let { kind = it.kind }; go(Stage.WORKING); return }
        if (k == kind && opened == null && versions.isNotEmpty() && stage == Stage.SHOW) { host.open(this); return }
        fresh(k)
    }
    private fun fresh(k: DrawKind) { kind = k; opened = null; versions.clear(); at = 0; again = 0; ideas = emptyList(); go(Stage.HOME) }

    private var seen = false
    override fun panel(): List<PanelEl> {
        seen = true
        return when (stage) {
            Stage.HOME -> home(); Stage.WORKING -> working(); Stage.SHOW -> show(); Stage.WORKS -> worksPanel(); Stage.PHOTOS -> photos()
            Stage.DELETE -> deletePanel()
            Stage.ERROR -> listOf(
                PanelEl.Title(kind.label, kind.icon), PanelEl.Body(error, boxed = true, tone = PanelEl.Tone.WARN),
                PanelEl.Btn("נסה שוב", "retry", BarStyle.CHIP_ACCENT, footer = true) { wish?.let { run(it) } },
                PanelEl.Btn("חזרה", "close", footer = true) { go(if (versions.isEmpty()) Stage.HOME else Stage.SHOW) },
            )
        }
    }

    private fun home(): List<PanelEl> {
        val l = ArrayList<PanelEl>()
        if (!ready) {
            l += PanelEl.Title(kind.label, kind.icon)
            l += PanelEl.Body("כותבים מה לצייר, והבינה המלאכותית מציירת. כדי להפעיל: בהגדרות המקלדת מדביקים מפתח API ומדליקים. שום דבר לא נשלח לפני כן.", boxed = true)
            l += PanelEl.Btn("פתח הגדרות", "settings", BarStyle.CHIP_ACCENT, footer = true) { host.openSettings("ai") }
            l += PanelEl.Btn("עריכת תמונה", "brush", footer = true) { go(Stage.PHOTOS) }
            return l
        }
        l += PanelEl.Title(kind.label + " · באיזה סגנון?", kind.icon)
        for (s in DrawStyle.values()) l += PanelEl.Btn(s.label, style = if (s == style) BarStyle.CHIP_ACCENT else BarStyle.CHIP, look = PanelEl.Look.CELL) { style = s; host.prefs.drawStyle = s.id; host.refresh(this) }
        if (kind == DrawKind.CARD) {
            l += PanelEl.Title("מה כותבים בברכה? נגיעה מציירת", "text")
            for (w in DrawPrompts.WORDS) l += PanelEl.Btn(w) { run(Wish(kind, style, "", w)) }
            l += PanelEl.Btn("מילים אחרות…", "keyboard", BarStyle.CHIP_ACCENT, full = true) { write("מה לכתוב בברכה?") { run(Wish(kind, style, "", it.take(60))) } }
        } else {
            l += PanelEl.Title("מה לצייר?", "brush", btn = PanelEl.Btn("רעיונות אחרים", "retry", look = PanelEl.Look.LINK) { ideas = emptyList(); host.refresh(this) })
            l += PanelEl.Btn("כתוב מה לצייר…", "keyboard", BarStyle.CHIP_ACCENT, full = true) { write("מה לצייר?") { run(Wish(kind, style, it)) } }
            if (ideas.isEmpty()) ideas = DrawPrompts.IDEAS.getValue(kind).shuffled().take(5)
            for (i in ideas) l += PanelEl.Btn(i) { run(Wish(kind, style, i)) }
        }
        l += PanelEl.Body("נגיעה ברעיון שולחת אותו ל-${painter()}, והציור יוצג כאן קודם. \u200F${painter()} מצייר איורים, לא תצלומים.", tone = PanelEl.Tone.NOTE)
        return l
    }

    private fun write(hint: String, start: String = "", button: String = "צייר", f: (String) -> Unit) =
        host.ask(Prompt(hint, button, "brush", start, onCancel = { host.open(this) }) { if (it.isBlank()) host.open(this) else f(it.trim().take(400)) })

    // ---------------- painting ----------------

    private fun run(w: Wish, retry: Boolean = false) {
        ask?.cancel()
        wish = w; kind = w.kind; retried = retry; percent = 0; live = null; sending = false
        val touch = (ctx.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isTouchExplorationEnabled == true
        var shownAt = 0L; var busy = false; var last = ""
        lateinit var a: AiAsk
        a = AiAsk(DrawPrompts.system(w.kind, w.style), w.base?.let { DrawPrompts.change(w.kind, it, w.change) } ?: DrawPrompts.ask(w.kind, w.text, w.words, w.again), depth = 1, maxTokens = 24_000,
            progress = { n ->
                val p = (100 * (1 - exp(-n / 4200.0))).toInt().coerceAtMost(96)
                if (ask === a && p > percent) { percent = p; if (live == null && !touch) host.refresh(this) }
            },
            // The picture grows before the user's eyes.
            partial = { s ->
                last = s; val now = System.currentTimeMillis()
                if (!touch && !busy && now - shownAt > LIVE_MS && s.length > 500) {
                    busy = true; shownAt = now
                    later({ Svg.parse(s)?.bitmap(LIVE_PX, font = StickerArt.font(ctx))?.takeIf { StickerArt.bounds(it) != null } }) { b -> busy = false; if (b != null && ask === a) { live = b; host.refresh(this) } }
                }
            })
        ask = a
        // The second try begins by itself: it must not push away the keys of a user who went on typing.
        if (retry) { stage = Stage.WORKING; host.refresh(this) } else go(Stage.WORKING)
        host.ai.make(a, { ask === a && host.mayCreate() }) { out, err ->
            if (ask !== a) return@make
            // Stopped at the length limit: what is there is usually a whole drawing without its last details.
            val text = out ?: last.takeIf { err != null && err.contains("נחתכה") && it.length > 6000 }
            if (text == null) { ask = null; fail(if (err != null && err.contains("נחתכה")) "הציור יצא ארוך מדי ונחתך. נסה לבקש משהו פשוט יותר" else err ?: "לא התקבלה תשובה"); return@make }
            later({ finish(w, text) }) { v ->
                if (ask !== a) return@later
                ask = null; live = null
                when {
                    v != null -> done(v, w)
                    !retried && host.mayCreate() -> run(w, retry = true)
                    else -> fail("הציור לא יצא הפעם, גם בניסיון שני. כדאי לנסח קצת אחרת, או לנסות שוב.")
                }
            }
        }
    }

    /** From the answer to a finished picture; null = nothing that can be shown. */
    private fun finish(w: Wish, text: String): Version? {
        var src = StickerArt.fromAnswer(text, w.kind.cut) ?: return null
        if (w.words.isNotEmpty() && w.base == null) src = withWords(src, w.words)
        val svg = Svg.parse(src) ?: return null; val art = StickerArt.finished(ctx, w.kind, svg)
        return if (StickerArt.blank(art)) null else Version(src, art)
    }

    private fun done(v: Version, w: Wish) {
        // Meanwhile the user may have looked at a saved work, of another kind.
        if (opened != null && (w.base == null || versions.getOrNull(at)?.svg != w.base)) { versions.clear(); at = 0 }
        kind = w.kind
        while (versions.size > at + 1) versions.removeAt(versions.size - 1) // a change of an older version: the later ones go
        versions.forEach { it.frames = null } // large; made again if the user goes back
        versions += v; if (versions.size > MAX_VERSIONS) versions.removeAt(0); at = versions.size - 1; opened = null
        stage = Stage.SHOW; show(v)
        val art = v.art
        if (!host.prefs.incognito && art != null) later({ Works.add(ctx, w.kind, title(w), art, v.svg) }) { works = null }
    }
    private fun fail(msg: String) { wish?.let { kind = it.kind }; error = msg; stage = Stage.ERROR; show(null) }

    /** The result is ready; if the user has gone on typing, a word about it is enough. */
    private fun show(v: Version?) { seen = false; host.refresh(this); if (!seen) host.toast(if (v != null) "${kind.ready} · בכלים › ${kind.label}" else error) }

    private fun title(w: Wish) = w.words.ifEmpty { w.text }.ifEmpty { w.kind.label }

    private fun working(): List<PanelEl> {
        val l = ArrayList<PanelEl>(); val b = live
        val what = wish?.let { if (it.base != null) it.change else title(it) } ?: ""
        if (b != null) { l += PanelEl.Title("מצייר… $percent%", "brush"); l += PanelEl.Picture(b, "הציור עד עכשיו", checker = kind.cut, maxH = 0.76f) }
        else {
            l += PanelEl.Title(if (retried) "הציור לא יצא, מנסה עוד פעם…" else kind.label + " בדרך · בערך 15 שניות", kind.icon)
            l += PanelEl.Loading(if (percent == 0) "\u200F${painter()} חושב איך לצייר…" else "מצייר… $percent%")
            l += PanelEl.Body("\"$what\" · אפשר להמשיך לכתוב, הציור יחכה כאן.", tone = PanelEl.Tone.NOTE)
        }
        l += PanelEl.Btn("ביטול", "close", footer = true) { ask?.cancel(); ask = null; live = null; go(if (versions.isEmpty()) Stage.HOME else Stage.SHOW) }
        return l
    }

    // ---------------- the result ----------------

    private fun show(): List<PanelEl> {
        val v = versions.getOrNull(at) ?: return home()
        val work = opened
        val art = v.art
        val k = kind
        if (art == null) later({ v.photo?.let { shrunk(it, 1000) } ?: v.svg?.let { Svg.parse(it) }?.let { StickerArt.finished(ctx, k, it) } }) { b -> if (b != null) { v.art = b; host.refresh(this) } }
        // The still picture is seen at once; the loop takes a little longer.
        else if (k == DrawKind.MOVING && v.frames == null && !v.making) { v.making = true; later({ v.svg?.let { Svg.parse(it) }?.takeIf { it.moves }?.let { StickerArt.frames(it, StickerArt.font(ctx)) } }) { l -> v.making = false; v.frames = l ?: emptyList(); if (versions.getOrNull(at) === v) host.refresh(this) } }
        val film = v.frames; val waits = k == DrawKind.MOVING && film == null
        val moves = if (k != DrawKind.MOVING) "" else if (film == null) " · מכין את התנועה…" else if (film.isEmpty()) " · יצאה בלי תנועה, אפשר לנסות \"עוד אחת\"" else if (!StickerArt.takesGif(host.pictureTypes)) " · האפליקציה הזאת לא מקבלת תמונות זזות, ולכן תישלח מדבקה רגילה" else ""
        val side = ArrayList<PanelEl.Btn>()
        if (v.svg != null) side += PanelEl.Btn("שנה…", "brush") { change(v) }
        if (work == null) {
            side += PanelEl.Btn("עוד אחת", "retry") { wish?.let { again++; run(Wish(it.kind, it.style, it.text, it.words, again)) } }
            if (at > 0) side += PanelEl.Btn("הקודמת", "undo") { at--; host.refresh(this) }
            if (at < versions.size - 1) side += PanelEl.Btn("הבאה", "left") { at++; host.refresh(this) }
        } else {
            side += PanelEl.Btn("מחק", "trash") { toDelete = work; go(Stage.DELETE) }
            side += PanelEl.Btn("חזרה", "right") { go(Stage.WORKS) }
        }
        val name = work?.title ?: wish?.let { title(it) } ?: ""
        val l = ArrayList<PanelEl>()
        l += PanelEl.Picture(art, kind.label + ": " + name, checker = kind.cut, side = side, frames = v.frames, frameMs = StickerArt.FRAME_MS)
        l += PanelEl.Body("\"$name\"" + moves + if (host.prefs.incognito && work == null) " · במצב פרטי היצירות לא נשמרות" else "", tone = PanelEl.Tone.NOTE)
        if (work == null && v.svg != null) host.ai.creditOrNull()?.let { l += PanelEl.Body(it.line(), tone = PanelEl.Tone.NOTE) }
        l += PanelEl.Btn(if (sending) "שולח…" else "שלח", "send", BarStyle.CHIP_ACCENT, footer = true, enabled = art != null && !sending && !waits) { send(v) }
        if (work == null) l += PanelEl.Btn("חדש", kind.icon, footer = true) { fresh(kind) }
        else l += PanelEl.Btn("סגור", "close", footer = true) { host.keys() }
        return l
    }

    private fun change(v: Version) {
        val svg = v.svg ?: return
        if (!ready) { host.openSettings("ai"); return }
        write("מה לשנות? למשל: תוסיף כובע", button = "שנה") { t -> val w = wish; run(Wish(kind, style, opened?.title ?: w?.text ?: "", if (opened != null) "" else w?.words ?: "", base = svg, change = t)) }
    }

    private fun send(v: Version) {
        val art = v.art ?: return
        sending = true; host.refresh(this)
        val field = host.field()
        val types = host.pictureTypes; val k = kind; val frames = v.frames
        later({ TextImage.clean(ctx); if (v.photo != null) File(File(ctx.cacheDir, "images").apply { mkdirs() }, "draw_${System.currentTimeMillis()}.${v.photo.extension}").also { v.photo.copyTo(it, true) } to if (v.photo.extension == "png") "image/png" else "image/jpeg" else StickerArt.file(ctx, k, art, types, frames) }) { f ->
            sending = false
            if (f == null) { host.refresh(this); host.toast("לא הצלחתי להכין את התמונה"); return@later }
            // Making a file takes a moment; the tap was meant for the chat that was open then.
            if (field != null && !host.here(field)) { host.refresh(this); host.toast("עברת לשדה אחר, ולכן התמונה לא נשלחה"); return@later }
            if (host.sendPicture(f.first, f.second, k.label)) host.keys() else host.refresh(this)
        }
    }

    // ---------------- saved works ----------------

    private fun worksPanel(): List<PanelEl> {
        val l = ArrayList<PanelEl>(); val all = works
        l += PanelEl.Title("היצירות שלי", "album")
        if (all == null) { later({ Works.list(ctx) }) { works = it ?: emptyList(); host.refresh(this) }; return l }
        if (all.isEmpty()) { l += PanelEl.Empty("עוד אין כאן יצירות", "כל מדבקה, תמונה וברכה שתיצור תישמר כאן, במכשיר בלבד. במצב פרטי לא נשמר כלום.", "album"); l += PanelEl.Btn("מדבקה חדשה", "sticker", BarStyle.CHIP_ACCENT, footer = true) { fresh(DrawKind.STICKER) }; return l }
        val missing = all.filter { it.id !in thumbs }
        if (missing.isNotEmpty()) later({ missing.mapNotNull { w -> Works.thumb(ctx, w.id)?.let { w.id to it } } }) { r -> if (!r.isNullOrEmpty()) { thumbs.putAll(r); host.refresh(this) } }
        for (w in all) l += PanelEl.Thumb(thumbs[w.id], w.kind.label + ": " + w.title, onLong = { toDelete = w; go(Stage.DELETE) }, longLabel = "מחיקה", grid = true) { open(w) }
        l += PanelEl.Body("נשמרות ${Works.MAX} היצירות האחרונות, במכשיר בלבד. לחיצה ארוכה מוחקת.", tone = PanelEl.Tone.NOTE)
        return l
    }

    private fun open(w: Work) = later({ val s = Works.svg(ctx, w.id); val p = Works.photo(ctx, w.id); if (s == null && p == null) null else Version(s, null, p) }) { v ->
        if (v == null) { host.toast("היצירה הזאת כבר לא נמצאת"); works = null; host.refresh(this); return@later }
        opened = w; kind = w.kind; versions.clear(); versions += v; at = 0; stage = Stage.SHOW; host.refresh(this)
    }

    /** The picture that was just edited, ready to be sent. */
    fun openSaved(id: String) = later({ Works.list(ctx).firstOrNull { it.id == id } }) { w -> works = null; if (w != null) { stage = Stage.WORKS; host.open(this); open(w) } }

    private fun deletePanel(): List<PanelEl> {
        val w = toDelete ?: return worksPanel()
        return listOf(PanelEl.Title("למחוק את היצירה הזאת?", "trash"), PanelEl.Picture(thumbs[w.id], w.title, checker = w.kind.cut, maxH = 0.7f),
            PanelEl.Btn("מחק", "trash", BarStyle.CHIP_DANGER, footer = true) {
                toDelete = null; if (opened?.id == w.id) { opened = null; versions.clear() }
                later({ Works.delete(ctx, w.id) }) { works = null; thumbs.remove(w.id); go(Stage.WORKS) }
            },
            PanelEl.Btn("השאר", "close", footer = true) { go(Stage.WORKS) })
    }

    // ---------------- photos ----------------

    private fun photos(): List<PanelEl> {
        val l = ArrayList<PanelEl>(); val pics = host.recentPictures()
        l += PanelEl.Title("עריכת תמונה", "brush")
        for ((s, b) in pics) l += PanelEl.Thumb(b, "עריכת תמונה אחרונה", "עריכה") { host.copyPicture(s) { f -> if (f == null) host.toast("לא הצלחתי לקרוא את התמונה") else edit(f) } }
        l += PanelEl.Btn("בחר תמונה מהגלריה", "image", BarStyle.CHIP_ACCENT, full = true) { edit(null) }
        l += PanelEl.Body("מסננים, חיתוך, טשטוש פרטים, ציור, טקסט ומדבקות. הכול קורה במכשיר. בסוף אפשר לשלוח, לחזור איתה לצ'אט, או לעשות ממנה מקלדת.", tone = PanelEl.Tone.NOTE)
        return l
    }

    private fun edit(f: File?) {
        works = null
        try { ctx.startActivity(Intent(ctx, EditActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).apply { if (f != null) putExtra(EditActivity.FILE, f.name) }) }
        catch (_: Exception) { host.toast("לא הצלחתי לפתוח את העריכה") }
    }

    override fun trim() { thumbs.clear(); live = null; versions.forEach { it.art = null; it.frames = null } }

    companion object {
        private const val LIVE_MS = 450L
        private const val LIVE_PX = 360
        private const val MAX_VERSIONS = 12

        fun shrunk(f: File, side: Int): Bitmap? {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
            var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= side) s *= 2
            return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
        }

        private fun letters(s: String) = s.filter { it.isLetterOrDigit() }

        /** A card must carry the user's words: written backwards they are turned around, missing they are added by us. */
        fun withWords(svg: String, words: String): String {
            val want = letters(words); if (want.isEmpty()) return svg
            if (letters(Svg.parse(svg)?.words() ?: "").contains(want)) return svg
            var s = svg
            for (w in listOf(words) + words.split(' ')) if (w.length > 1 && !s.contains(w)) s = s.replace(w.reversed(), w)
            val now = letters(Svg.parse(s)?.words() ?: "")
            if (now.contains(want) || words.split(' ').all { now.contains(letters(it)) }) return s
            val end = s.lastIndexOf("</svg>").let { if (it < 0) s.length else it }
            val safe = words.replace("&", "&amp;").replace("<", "&lt;")
            return s.substring(0, end) + "<text x=\"240\" y=\"104\" text-anchor=\"middle\" font-size=\"76\" font-weight=\"800\" fill=\"#fff\" stroke=\"#33204a\" stroke-width=\"12\">$safe</text></svg>"
        }
    }
}
