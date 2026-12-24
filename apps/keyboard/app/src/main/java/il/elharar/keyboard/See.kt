package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** A picture made ready to be asked about: small enough to send, and what the user sees is what is sent. */
class SeenPicture(val bitmap: Bitmap, val jpeg: ByteArray) {
    companion object {
        const val SIDE = 1568
        const val QUALITY = 80

        /** Slow: never on the main thread. null = not a picture that can be read. */
        fun of(bytes: ByteArray): SeenPicture? = try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            if (o.outWidth <= 0 || o.outHeight <= 0) null else {
                var n = 1; while (max(o.outWidth, o.outHeight) / (n * 2) >= SIDE) n *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = n })?.let { fit(it, turn(bytes)) }
            }
        } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }

        private fun fit(b: Bitmap, deg: Int): SeenPicture {
            val s = minOf(1f, SIDE.toFloat() / max(b.width, b.height)); val w = max(1, Math.round(b.width * s)); val h = max(1, Math.round(b.height * s)); val side = deg % 180 != 0
            val out = Bitmap.createBitmap(if (side) h else w, if (side) w else h, Bitmap.Config.ARGB_8888)
            val c = Canvas(out); c.drawColor(0xFFFFFFFF.toInt()) // JPEG has no "see-through": it would turn black
            val m = Matrix().apply { setTranslate(-b.width / 2f, -b.height / 2f); postScale(w / b.width.toFloat(), h / b.height.toFloat()); postRotate(deg.toFloat()); postTranslate(out.width / 2f, out.height / 2f) }
            c.drawBitmap(b, m, Paint(Paint.FILTER_BITMAP_FLAG)); if (b !== out) b.recycle()
            return SeenPicture(out, ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }.toByteArray())
        }

        /** Photos are often stored lying on their side, with a note how to turn them. */
        private fun turn(bytes: ByteArray) = try {
            when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) { 6 -> 90; 3 -> 180; 8 -> 270; else -> 0 }
        } catch (_: Exception) { 0 }
    }
}

/** "קרא מצילום מסך": the user picks a screenshot or a copied picture, sees it, and only then sends it with a question. */
class SeeFeature(host: KeyboardHost) : AnswerFeature(host) {
    override val id = "see"
    private var shot: Shot? = null
    private var seen: SeenPicture? = null
    private var loading = false
    private var failed = false
    private var big = false

    override val onText = true
    override fun tiles(): List<PanelEl.Btn> = if (!host.ai.isReady()) emptyList() else listOf(PanelEl.Btn("קרא מצילום מסך", "scan", look = PanelEl.Look.TILE, ai = true) { start() })

    fun start() {
        if (!unseen()) { state = State.Home; choose(null) }
        host.findPictures(); host.open(this)
    }

    private fun choose(s: Shot?) { shot = s; seen = null; failed = false; big = false; loading = false }

    private fun load(s: Shot) {
        if (loading || failed) return
        loading = true
        host.work({ host.readPicture(s)?.let { SeenPicture.of(it) } }) { p ->
            if (shot?.uri != s.uri) return@work
            loading = false; seen = p; failed = p == null; host.refresh(this)
        }
    }

    override fun home(): List<PanelEl> {
        val l = ArrayList<PanelEl>()
        val s = shot
        if (s == null) list(l) else look(l, s)
        return l
    }

    private fun list(l: ArrayList<PanelEl>) {
        l += PanelEl.Title("קרא מצילום מסך", "scan", btn = last?.let { d -> PanelEl.Btn("התשובה האחרונה", "undo", look = PanelEl.Look.LINK) { state = d; host.open(this) } })
        val pics = host.pictures(); val can = host.shotsAllowed()
        if (pics.isNotEmpty()) {
            l += PanelEl.Body("המקלדת לא רואה מה כתבו לך. בוחרים תמונה, והיא תישלח רק אחרי שתבחר מה לעשות איתה.", tone = PanelEl.Tone.NOTE)
            for (p in pics) l += PanelEl.Thumb(host.thumb(p), if (p.takenMs == 0L) "תמונה שהעתקת" else "צילום מסך", if (p.takenMs == 0L) "הועתקה" else Screenshots.ago(p.takenMs)) { choose(p); host.open(this) }
            if (!can) l += PanelEl.Body("כדי לראות כאן גם צילומי מסך צריך לאשר למקלדת גישה לתמונות.", tone = PanelEl.Tone.NOTE)
        } else l += when {
            host.prefs.incognito -> PanelEl.Empty("מצב פרטי דולק", "במצב פרטי צילומי מסך לא מוצגים. תמונה שמעתיקים כן תופיע כאן.", "private")
            can -> PanelEl.Empty("אין צילומי מסך מהימים האחרונים", "מצלמים את השיחה: כפתור ההפעלה יחד עם הנמכת הקול. אחר כך חוזרים לכאן.", "scan")
            else -> PanelEl.Empty("מצלמים מסך, ומקבלים תשובות", "המקלדת לא רואה מה כתבו לך. עם גישה לתמונות יופיעו כאן צילומי המסך האחרונים. שום תמונה לא נשלחת בלי לחיצה שלך.", "scan")
        }
        if (!can && !host.prefs.incognito) l += PanelEl.Btn("אשר גישה לתמונות", "image", BarStyle.CHIP_ACCENT, footer = true) { host.openSettings("clip") }
        l += PanelEl.Btn("סגור", "close", footer = true) { host.keys() }
    }

    private fun look(l: ArrayList<PanelEl>, s: Shot) {
        val p = seen
        if (p == null && !failed) load(s)
        if (failed) {
            l += PanelEl.Empty("לא הצלחתי לפתוח את התמונה", "אולי היא נמחקה בינתיים. אפשר לבחור תמונה אחרת.", "image")
            l += PanelEl.Btn("תמונה אחרת", "image", BarStyle.CHIP_ACCENT, footer = true) { choose(null); host.open(this) }
            return
        }
        l += PanelEl.Title("התמונה שבחרת", "image", btn = PanelEl.Btn("תמונה אחרת", "undo", look = PanelEl.Look.LINK) { choose(null); host.open(this) })
        l += PanelEl.Body("⚠ כל פעולה כאן שולחת את התמונה הזאת אל ${host.ai.providerName()}", tone = PanelEl.Tone.WARN)
        l += PanelEl.Picture(p?.bitmap, if (big) "התמונה שבחרת, מוגדלת. לחיצה מקטינה" else "התמונה שבחרת. לחיצה מגדילה", maxH = if (big) 9f else 0.5f, zoom = true) { big = !big; host.refresh(this) }
        if (p == null) return
        fun act(title: String, icon: String, system: String, source: String = "", shape: Shape = Shape.TEXT, labels: List<Pair<String, String>> = emptyList(), user: String = "Here is the picture.") =
            run(Job(title, icon, system, source, shape, 1, images = listOf(p.jpeg), labels = labels, user = user))
        fun tile(label: String, icon: String, a: () -> Unit) { l += PanelEl.Btn(label, icon, look = PanelEl.Look.TILE, ai = true, action = a) }
        tile("מה כתוב כאן", "📝") { act("מה כתוב כאן", "📝", Ask.SEE_TEXT) }
        tile("תרגם לעברית", "🌍") { act("תרגום לעברית", "🌍", Ask.SEE_HEBREW) }
        tile("הסבר לי", "💡") { act("הסבר", "💡", Ask.SEE_EXPLAIN) }
        tile("שאלה משלי", "❓") {
            host.ask(Prompt("מה לשאול על התמונה? היא תישלח", "שלח", "❓", onCancel = { host.open(this) }) { q -> act(q.take(40), "❓", Ask.SEE_ASK, q, user = Ask.wrap("question", q)) })
        }
        l += PanelEl.Btn("הצע 3 תשובות לשיחה", "reply", BarStyle.CHIP_ACCENT, footer = true) { act("3 תשובות לשיחה", "reply", Ask.seeReplies(host.prefs.styleProfile), shape = Shape.PICKS, labels = Spells.THREE) }
        l += PanelEl.Btn("סגור", "close", footer = true) { choose(null); host.keys() }
    }

    override fun trim() { if (state !is State.Busy) { seen = null; loading = false } } // read again when it is looked at
}
