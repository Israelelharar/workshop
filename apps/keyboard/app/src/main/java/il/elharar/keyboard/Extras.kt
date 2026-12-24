package il.elharar.keyboard

import android.content.ClipboardManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.io.FileOutputStream

/** Opt-in clipboard history (max 20). Pinned items stay at the top and are never pushed out. */
/** Keys and tokens that must never leave the phone, be kept or be shown, wherever they were copied from. */
object Secrets {
    const val IN_WISH = "בבקשה, או בסגנון הכתיבה שבהגדרות, יש משהו שנראה כמו מפתח או סיסמה. לכן שום דבר לא נשלח."
    /** The public starts of known keys: Claude, OpenAI, Groq, Google, GitHub, Slack, AWS; signed tokens; key files. */
    private val KNOWN = Regex("(?<![A-Za-z0-9])(?:sk-[A-Za-z0-9_-]{8,}|gsk_[A-Za-z0-9]{8,}|AIza[A-Za-z0-9_-]{8,}|AQ\\.[A-Za-z0-9_-]{12,}|gh[pousr]_[A-Za-z0-9]{16,}|github_pat_\\w{16,}|" +
        "xox[abprs]-[A-Za-z0-9-]{10,}|(?:AKIA|ASIA)[A-Z0-9]{16}|eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,})|-----BEGIN [A-Z ]*PRIVATE KEY")
    private val TOKEN = Regex("[A-Za-z0-9_+/=-]{24,}")
    private val SPACES = Regex("\\s+")

    /** True if [text] holds something that looks like a key: a known kind, or a long random mix of big and small letters and digits. */
    fun inText(text: String): Boolean = KNOWN.containsMatchIn(text) || text.split(SPACES).any { w ->
        TOKEN.matches(w) && w.any { it.isDigit() } && w.any { it.isUpperCase() } && w.any { it.isLowerCase() } }
}

class ClipHistory(private val prefs: Prefs) {
    data class Clip(val text: String, val pinned: Boolean)

    fun all(): List<Clip> = prefs.sp.getString("clips", "")!!.split('\u0003').filter { it.length > 1 }
        .map { Clip(it.substring(1), it[0] == 'P') }

    private fun save(l: List<Clip>) = prefs.sp.edit().putString("clips", l.joinToString("\u0003") { (if (it.pinned) "P" else "U") + it.text }).apply()

    fun add(text: String) {
        if (text.isBlank() || text.length > 5000) return
        if (Secrets.inText(text)) return // an API key on its way to our settings: a secret, kept only encrypted
        val l = all().toMutableList()
        val existing = l.firstOrNull { it.text == text }
        l.removeAll { it.text == text }
        l.add(0, Clip(text, existing?.pinned ?: false))
        val pinned = l.filter { it.pinned }
        val rest = l.filter { !it.pinned }.take(maxOf(0, MAX - pinned.size))
        save(pinned + rest)
    }

    fun remove(text: String) = save(all().filter { it.text != text })
    fun togglePin(text: String) = save(all().map { if (it.text == text) it.copy(pinned = !it.pinned) else it }.sortedByDescending { it.pinned })
    fun clear() = prefs.sp.edit().remove("clips").apply()
    fun search(q: String): List<Clip> = q.trim().let { t -> if (t.isEmpty()) all() else all().filter { it.text.contains(t, ignoreCase = true) } }

    companion object { const val MAX = 20 }
}

/** What a copied text is, for its icon and caption in the clipboard panel. Decided on the phone from the text alone. */
enum class ClipKind(val icon: String) {
    LINK("link"), MAIL("mail"), PHONE("phone"), CODE("code"), TEXT("text");

    /** A short caption: the site of a link, the code inside a message, or what kind of text it is. */
    fun note(text: String): String = when (this) {
        LINK -> host(text) ?: "קישור"
        MAIL -> "אימייל"
        PHONE -> "טלפון"
        CODE -> "קוד " + (codeIn(text) ?: "")
        TEXT -> { val n = text.trim().split(SPACES).size; if (n > 12) "$n מילים" else "טקסט" }
    }
    /** The text on the card. Links drop the technical start; leading blank lines go. */
    fun shown(text: String): String = text.trim().take(400).let { if (this == LINK) it.replaceFirst(Regex("^(?i)https?://(www\\.)?"), "") else it }

    companion object {
        private val SPACES = Regex("\\s+")
        private val URL = Regex("^(?i)(?:https?://|www\\.)\\S+$|^(?i)[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.(?:com|co\\.il|org\\.il|gov\\.il|ac\\.il|net|org|io|app|dev|me|info|il)(?:/\\S*)?$")
        private val EMAIL = Regex("^[\\w.+%-]+@[\\w-]+(?:\\.[\\w-]+)+$")
        private val DIAL = Regex("^(?:\\+|0|1-?[5789]00|972)[\\d\\s()./-]*$")
        private val STAR = Regex("^\\*\\d{3,6}$")
        private val CODE_ONLY = Regex("^\\d{4,8}$|^\\d{3}[- ]\\d{3}$")
        private val CODE_WORD = Regex("קוד|סיסמה חד|(?i)\\b(?:code|otp|pin)\\b")
        private val DIGITS = Regex("(?<![\\d.,/:-])\\d{4,8}(?![\\d/:-]|[.,]\\d)")

        fun of(raw: String): ClipKind {
            val t = raw.trim()
            if (t.isEmpty() || t.length > 2000) return TEXT
            return when {
                CODE_ONLY.matches(t) -> CODE
                EMAIL.matches(t) -> MAIL
                URL.matches(t) -> LINK
                STAR.matches(t) || DIAL.matches(t) && t.count { it.isDigit() } in 9..15 -> PHONE
                t.length < 300 && CODE_WORD.containsMatchIn(t) && DIGITS.containsMatchIn(t) -> CODE
                else -> TEXT
            }
        }
        /** The one-time code in a message ("קוד האימות שלך הוא 482913"). */
        fun codeIn(t: String): String? = t.trim().takeIf { CODE_ONLY.matches(it) } ?: DIGITS.find(t)?.value
        fun host(t: String): String? = t.trim().replaceFirst(Regex("^(?i)https?://"), "").replaceFirst(Regex("^(?i)www\\."), "")
            .substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@').takeIf { it.isNotEmpty() }
    }
}

/** Watches the clipboard while the keyboard is up (Android only lets the active keyboard read it). */
class ClipWatcher(private val context: Context, private val onClip: (String) -> Unit) {
    private val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    private val l = ClipboardManager.OnPrimaryClipChangedListener {
        try {
            val clip = cm.primaryClip ?: return@OnPrimaryClipChangedListener
            // Password managers mark copied secrets with this extra (on every Android version, not only 13+).
            if (clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return@OnPrimaryClipChangedListener
            if (clip.itemCount > 0) clip.getItemAt(0).coerceToText(context)?.toString()?.let(onClip)
        } catch (_: Exception) { }
    }
    private var on = false
    fun start() { if (!on) { cm.addPrimaryClipChangedListener(l); on = true } }
    fun stop() { if (on) { cm.removePrimaryClipChangedListener(l); on = false } }
}

/**
 * Voice typing: explicit start/stop only. Uses the on-device recognizer when the device reports one (API 31+),
 * otherwise the default recognizer (which may use the network - the disclosure says so).
 */
class VoiceInput(private val context: Context, private val cb: Callback) {
    interface Callback {
        fun onPartial(text: String)
        fun onFinal(text: String)
        fun onVoiceError(msg: String)
        /** The phone itself can't recognize [lang]; the phone's regular speech service took over by itself. */
        fun onVoiceOnline(lang: String) {}
        /** A sentence was delivered: go on listening for the next one? */
        fun onVoiceMore(): Boolean = false
        fun onVoiceEnd()
    }

    /** Errors that another recognizer would not solve: silence, no permission, no sound. */
    private val OWN_ERRORS = intArrayOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, SpeechRecognizer.ERROR_AUDIO)
    private var rec: SpeechRecognizer? = null
    var listening = false; private set
    /** The user asked to stop: the sentence under way is the last one. */
    private var finishing = false
    private val main = Handler(Looper.getMainLooper())

    val onDevice: Boolean get() = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    fun available(): Boolean = onDevice || SpeechRecognizer.isRecognitionAvailable(context)

    /** Currently using the on-device recognizer. */
    var usingOnDevice = false; private set

    /** @param online go straight to the regular (possibly network) recognizer: the phone itself is known not to do [lang]. */
    fun start(lang: String, online: Boolean = false) {
        stop()
        val regular = SpeechRecognizer.isRecognitionAvailable(context)
        usingOnDevice = onDevice && !(online && regular) && Build.VERSION.SDK_INT >= 31
        var heard = false; var rounds = 0; var again = false
        finishing = false
        lateinit var go: () -> Unit
        val r = if (usingOnDevice && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(b: Bundle?) {
                if (rec !== r) return // stopped meanwhile
                heard = true
                b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { cb.onPartial(it) }
            }
            override fun onResults(b: Bundle?) {
                if (rec !== r) return
                val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrBlank()) cb.onFinal(t)
                // (Writing the words can also stop us: the field may have changed.)
                if (rec === r && !finishing && !t.isNullOrBlank() && cb.onVoiceMore()) { rounds++; again = false; go(); return }
                listening = false
                cb.onVoiceEnd()
            }
            override fun onError(error: Int) {
                if (rec !== r) return
                if (rounds > 0) {
                    // Between sentences some recognizers need a moment before they listen again; silence simply ends it.
                    if (!again && !finishing && (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT)) {
                        again = true; main.postDelayed({ if (rec === r && !finishing) go() }, 300); return
                    }
                    listening = false; cb.onVoiceEnd(); return
                }
                listening = false
                val langMissing = Build.VERSION.SDK_INT >= 31 && (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
                // The phone's own recognizer gave up before hearing anything: go on with the regular one, without another tap.
                if (usingOnDevice && regular && !heard && error !in OWN_ERRORS) {
                    if (langMissing) cb.onVoiceOnline(lang)
                    start(lang, online = true); return
                }
                cb.onVoiceError(when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "לא נקלט דיבור"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "אין הרשאת מיקרופון - אפשר לתת אותה בהגדרות המקלדת"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "בעיית רשת בזיהוי הדיבור"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "הזיהוי תפוס, נסה שוב"
                    else -> if (Build.VERSION.SDK_INT >= 31 && error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
                        "השפה לא זמינה לזיהוי במכשיר" else "שגיאה בזיהוי דיבור ($error)"
                })
                cb.onVoiceEnd()
            }
        })
        val tag = if (lang == "en") "en-US" else "he-IL"
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        if (usingOnDevice) i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        // Punctuation, where the recognizer can add it.
        if (Build.VERSION.SDK_INT >= 33) i.putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
        go = { r.startListening(i) }
        listening = true
        go()
    }

    /** Stop listening but still deliver what was said (the user tapped "stop"). */
    fun finish() {
        finishing = true
        val r = rec ?: return
        try { r.stopListening() } catch (_: Exception) { }
    }

    /** Cancel and release everything (field changed, keyboard closed). Nothing is delivered. */
    fun stop() {
        listening = false
        rec?.let { try { it.cancel(); it.destroy() } catch (_: Exception) { } }
        rec = null
    }
}

/** Renders text to a PNG with the theme's real font (Rashi etc.), styled like a small note. */
object TextImage {
    /** Fixed pixel scale so images look the same (and sharp) on every phone. */
    private const val U = 3f

    /** Long texts are cut so the picture stays a sane size (and never runs the keyboard out of memory). */
    const val MAX_CHARS = 700

    fun bitmap(context: Context, fullText: String, theme: KbTheme): Bitmap {
        val text = if (fullText.length > MAX_CHARS) fullText.take(MAX_CHARS).trimEnd() + "…" else fullText
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Themes.labelFont(context, theme); textSize = 25 * U * theme.labelScale; color = theme.label
        }
        val maxW = (300 * U).toInt()
        val longest = text.lines().maxOfOrNull { tp.measureText(it) } ?: 0f
        val want = minOf(maxW, (longest + 2).toInt().coerceAtLeast((40 * U).toInt()))
        val sl = StaticLayout.Builder.obtain(text, 0, text.length, tp, want)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(5 * U, 1f).build()
        val padX = (18 * U).toInt(); val padY = (14 * U).toInt()
        val w = want + 2 * padX; val h = sl.height + 2 * padY
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = 14 * U
        val bg = Paint(Paint.ANTI_ALIAS_FLAG)
        bg.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(),
            KeyboardView.blend(KeyboardView.solidKey(theme), 0xFFFFFFFF.toInt(), 0.15f), KeyboardView.solidKey(theme), android.graphics.Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), r, r, bg)
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * U; color = theme.keyShadow }
        c.drawRoundRect(0.75f * U, 0.75f * U, w - 0.75f * U, h - 0.75f * U, r, r, border)
        c.translate(padX.toFloat(), padY.toFloat())
        sl.draw(c)
        return bmp
    }

    /** Pictures of texts and copies of screenshots that were already sent are not kept. */
    fun clean(context: Context) {
        File(context.cacheDir, "images").listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3600_000) it.delete() }
    }

    fun render(context: Context, text: String, theme: KbTheme): File {
        val bmp = bitmap(context, text, theme)
        val dir = File(context.cacheDir, "images").apply { mkdirs() }
        clean(context)
        val f = File(dir, "text_${System.currentTimeMillis()}.png")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return f
    }
}

/** Serves only PNGs from cache/images, read-only, to apps the keyboard grants access to. */
class ImageProvider : ContentProvider() {
    override fun onCreate() = true
    private fun fileFor(uri: Uri): File? {
        val name = uri.lastPathSegment ?: return null
        if (!NAME.matches(name)) return null
        val f = File(File(context!!.cacheDir, "images"), name)
        return if (f.isFile) f else null
    }
    override fun getType(uri: Uri) = mimeOf(uri.lastPathSegment ?: "")
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") return null
        val f = fileFor(uri) ?: return null
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val f = fileFor(uri) ?: return null
        val c = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
        c.addRow(arrayOf<Any>(f.name, f.length()))
        return c
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        const val AUTHORITY = "il.elharar.keyboard.images"
        /** Only plain file names of our own pictures - never a path. */
        private val NAME = Regex("[A-Za-z0-9_.-]+\\.(png|jpg|webp|gif)")
        fun uriFor(f: File): Uri = Uri.parse("content://$AUTHORITY/${f.name}")
        fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
            "jpg" -> "image/jpeg"; "webp" -> "image/webp"; "gif" -> "image/gif"; else -> "image/png"
        }
    }
}
