package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File

/** "תמונה כמו צילום": the user says what should be in the picture, Google makes it with the user's own key, and it is sent in the chat. */
class PhotoFeature(host: KeyboardHost) : Feature(host) {
    override val id = "photo"

    enum class Look(val label: String, val words: String, val clear: Boolean = false) {
        PHOTO("צילום", "A realistic photograph, natural light, sharp detail."),
        STICKER("מדבקה", "A die-cut sticker: one clear subject, bold clean shapes, thick white outline, nothing behind it.", clear = true),
        TOY("תלת-ממד", "A cute 3D render, soft studio light, rounded toy-like shapes."),
        PAINT("ציור שמן", "An oil painting with visible brush strokes and rich color."),
        COMIC("קומיקס", "A comic book panel of an original character, bold ink lines, flat vivid colors."),
    }

    private class Made(val file: File, val bytes: ByteArray, val bmp: Bitmap, val words: String, val look: Look)
    /** One picture being made: the request itself is only there after a picture to change was made ready. */
    private class Run { var ask: AiAsk? = null }
    private var look = Look.PHOTO
    private var made: Made? = null
    private var working: Run? = null
    private var error: String? = null
    private var again: (() -> Unit)? = null

    override fun tiles() = if (!host.ai.isReady()) emptyList() else listOf(PanelEl.Btn("תמונה כמו צילום", "camera", look = PanelEl.Look.TILE, ai = true) { host.open(this) })

    override fun panel(): List<PanelEl> {
        val l = ArrayList<PanelEl>()
        val m = made; val e = error
        l += PanelEl.Title("תמונה כמו צילום", "camera")
        when {
            !host.ai.photoReady() -> {
                l += PanelEl.Body("Claude מצייר איורים. תמונות שנראות כמו צילום יוצרת Google, והיא גובה על זה כסף: בערך 3-4 סנט לתמונה, ישירות מהחשבון שלך שם. צריך מפתח של Google עם חיוב פעיל.", boxed = true)
                l += PanelEl.Btn("הגדרות תמונות", "settings", BarStyle.CHIP_ACCENT, footer = true) { host.openSettings("photo_ai") }
            }
            working != null -> {
                l += PanelEl.Loading("Google יוצרת את התמונה…")
                l += PanelEl.Btn("ביטול", "close", footer = true) { working?.ask?.cancel(); working = null; host.refresh(this) }
            }
            e != null -> {
                l += PanelEl.Body(e, boxed = true, tone = PanelEl.Tone.WARN)
                again?.let { a -> l += PanelEl.Btn("נסה שוב", "retry", BarStyle.CHIP_ACCENT, footer = true) { a() } }
                l += PanelEl.Btn("סגור", "close", footer = true) { error = null; host.refresh(this) }
            }
            m != null -> {
                l += PanelEl.Picture(m.bmp, "התמונה: ${m.words}", checker = m.look.clear)
                l += PanelEl.Btn("שלח", "send", BarStyle.CHIP_ACCENT, footer = true) { if (there(m) && host.sendPicture(m.file, if (m.look.clear) "image/png" else "image/jpeg", if (m.look.clear) "מדבקה" else "תמונה")) host.keys() }
                l += PanelEl.Btn("שנה", "brush", footer = true) { host.ask(Prompt("מה לשנות בתמונה?", "שנה", "brush", onCancel = { host.open(this) }) { w -> make(w, m) }) }
                l += PanelEl.Btn("עוד אחת", "retry", footer = true) { make(m.words, null) }
                l += PanelEl.Body((if (host.prefs.incognito) "במצב פרטי התמונה לא נשמרת. " else "נשמרה ב\"היצירות שלי\". ") + "כל שינוי או תמונה נוספת עולים שוב בערך 3-4 סנט", tone = PanelEl.Tone.NOTE)
                l += PanelEl.Btn("חדש", "close", footer = true) { made = null; host.refresh(this) }
            }
            else -> {
                for (k in Look.values()) l += PanelEl.Btn(k.label, style = if (k == look) BarStyle.CHIP_ACCENT else BarStyle.CHIP, on = k == look) { look = k; host.refresh(this) }
                l += PanelEl.Body("מה שתכתוב יישלח אל Google. כל תמונה עולה בערך 3-4 סנט מהחשבון שלך שם. Google מוסיפה לתמונה סימן נסתר שהיא נוצרה ב-AI.", tone = PanelEl.Tone.NOTE)
                l += PanelEl.Btn("מה ליצור?", "keyboard", BarStyle.CHIP_ACCENT, footer = true) { host.ask(Prompt("למשל: כלב גולש על הגלים", "צור", "camera", onCancel = { host.open(this) }) { w -> make(w, null) }) }
            }
        }
        return l
    }

    /** The file is in the cache, which is cleaned after a while. */
    private fun there(m: Made) = try { if (!m.file.isFile) { m.file.parentFile?.mkdirs(); m.file.writeBytes(m.bytes) }; true } catch (_: Exception) { host.toast(FULL); false }

    private fun make(words: String, from: Made?) {
        val k = from?.look ?: look; val r = Run()
        working?.ask?.cancel(); working = r
        error = null; again = { make(words, from) }
        fun end(m: Made?, e: String?) { if (working !== r) return; working = null; if (m != null) made = m else error = e; host.refresh(this) }
        fun send(jpg: ByteArray?) {
            val prompt = if (from != null) "Change this picture as asked and keep everything else as it is: $words" else "$words\n\nStyle: ${k.words} No text in the picture unless it was asked for."
            r.ask = host.ai.photo(prompt, jpg, "1:1", k.clear, { !host.sensitive && host.ai.photoReady() }) { bytes, err ->
                if (bytes == null) end(null, err ?: UNREADABLE) else host.work({ save(bytes, if (from == null) words else "${from.words}, $words", k) }) { m -> end(m?.first, m?.second ?: UNREADABLE) }
            }
        }
        host.open(this)
        if (from == null) send(null) else host.work({ jpeg(from.bmp) }) { jpg -> if (working === r) { if (jpg == null) end(null, "אין מספיק זיכרון פנוי בטלפון. אפשר לסגור אפליקציות ולנסות שוב") else send(jpg) } }
    }

    /** Slow. The picture, or what is wrong. */
    private fun save(bytes: ByteArray, words: String, k: Look): Pair<Made?, String?> {
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null to UNREADABLE
        return try {
            val f = File(File(host.context.cacheDir, "images").apply { mkdirs() }, "photo_${System.currentTimeMillis()}.${if (k.clear) "png" else "jpg"}"); f.writeBytes(bytes)
            if (!host.prefs.incognito) Works.add(host.context, DrawKind.PHOTO, words, b, photo = f) // it was paid for
            Made(f, bytes, b, words, k) to null
        } catch (_: Exception) { null to FULL }
    }

    /** A picture without a background is put on white: a JPEG has no see-through. */
    private fun jpeg(b: Bitmap): ByteArray {
        val flat = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888); android.graphics.Canvas(flat).apply { drawColor(0xFFFFFFFF.toInt()); drawBitmap(b, 0f, 0f, null) }
        return ByteArrayOutputStream().also { flat.compress(Bitmap.CompressFormat.JPEG, 90, it); flat.recycle() }.toByteArray()
    }

    private companion object { const val UNREADABLE = "התמונה שהתקבלה לא נפתחה"; const val FULL = "אין מקום פנוי בטלפון" }
}
