package il.elharar.keyboard

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * The photo editor: works without the network and without AI. Opened from the keyboard with a picture ([FILE]), or empty to pick one.
 * The result is a new picture; the photo in the gallery is never touched.
 */
class EditActivity : Activity(), EditView.Host {
    private enum class Tool(val label: String, val icon: String) {
        FILTER("מסננים", "palette"), ADJUST("כיוונון", "tune"), CROP("חיתוך", "cut"), HIDE("טשטוש", "private"), PEN("ציור", "brush"), WORDS("טקסט", "text"), STICKERS("מדבקות", "sticker"), AI("עם AI", "ai")
    }

    /** What outlives turning the phone. */
    private class Session {
        var photo: Photo? = null
        val steps = ArrayList<PhotoState>()
        /** Shown now; differs from the last step only while a finger is down. */
        var now: PhotoState? = null
        var tool = Tool.FILTER
        var busy: String? = null
        var ask: AiAsk? = null
        var owner: EditActivity? = null
        var stickers: List<Pair<String, Bitmap>>? = null
        var note = ""
        var from: Uri? = null
        var draft: EditDraft? = null
        /** A step was made in private mode: nothing of this work is written down. */
        var secret = false
        /** The question about the work of last time is open. */
        var offer = false
        var typing: Typing? = null
        /** Texts that were not used: a sheet closed by a tap beside it, a request that failed. */
        var words = ""; var wish = ""; var draw = ""
    }
    /** What is being written in a sheet: on the photo ([ai] false; [item] = what is changed), a wish for the AI, or a new [sticker]. */
    private class Typing(val ai: Boolean, val item: Long?, var text: String, val sticker: Boolean = false)
    private lateinit var ses: Session
    private lateinit var ui: Ui
    private lateinit var prefs: Prefs
    private lateinit var root: FrameLayout
    private lateinit var canvas: EditView
    private lateinit var options: FrameLayout
    private lateinit var tabs: LinearLayout
    private lateinit var header: LinearLayout
    private var undoView: View? = null
    private var doneView: View? = null
    private var busyView: View? = null
    private var sheet: Sheet? = null
    private var strip: HorizontalScrollView? = null
    private val main = Handler(Looper.getMainLooper())
    internal var ai: AiClient? = null

    override val photo get() = ses.photo
    override val state get() = ses.now

    // ---------------- life ----------------

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        prefs = Prefs(this); ui = Ui(this)
        @Suppress("DEPRECATION") val kept = lastNonConfigurationInstance as? Session
        ses = kept ?: Session(); ses.owner = this
        build()
        if (kept != null) { if (!ses.offer) typeOn() else if (ses.busy == null) offer(); return }
        b?.getString(TEXT)?.let { ses.typing = Typing(b.getBoolean(AI), b.getLong(ITEM).takeIf { it > 0 }, it, b.getBoolean(STICKER)) }
        val left = EditDraft.waiting(this)
        when {
            // The phone closed the app in the background, and the user came back to it: straight to where he was.
            left != null && left == b?.getString(DRAFT) -> later("פותח את העריכה…", { EditDraft.read(this) }) { k -> if (k == null) { toast(LOST); ses.typing = null; open(b) } else { goOn(k); typeOn() } }
            left != null -> offer()
            b?.getBoolean(CHANGED) == true -> { toast(LOST); open(b) }
            else -> open(b)
        }
    }
    private fun open(b: Bundle?) { val u = if (b == null) given(intent) else b.getString(FROM)?.let { Uri.parse(it) }; if (u != null) load(u) else if (b == null) pick() }

    // ---------------- the draft ----------------

    /** Work that was left in the middle. Nothing is deleted before the user says so. */
    private fun offer() {
        ses.offer = true
        later("רגע…", { EditDraft.read(this)?.let { it to it.photo.render(it.steps.last(), 640) } }) { r ->
            if (r == null) { ses.offer = false; open(null); return@later }
            val given = given(intent) != null
            Sheet(ui, "יש תמונה שלא סיימת לערוך", "אפשר להמשיך בדיוק מאיפה שעצרת. אם פותחים תמונה אחרת, העריכה הזאת תימחק.").add(PictureCell(ui, r.second, "התמונה שבאמצע עריכה", 170, whole = true))
                .button(if (given) "לתמונה החדשה" else "תמונה אחרת", Ui.Kind.DANGER) { ses.offer = false; r.first.draft.drop(); open(null); true }
                .button("להמשיך", Ui.Kind.PRIMARY) { ses.offer = false; goOn(r.first); true }
                .apply { sheet = this; setOnCancelListener { finishAndRemoveTask() } }.show()
        }
    }
    private fun goOn(k: EditDraft.Kept) {
        ses.from = null; ses.note = ""; ses.draft = k.draft; ses.photo = k.photo; ses.steps.clear(); ses.steps += k.steps; ses.now = k.steps.last()
        ses.tool = Tool.values().firstOrNull { it.name == k.tool } ?: Tool.FILTER; refresh()
    }
    /** After every step: the phone doesn't say before it closes an app. */
    private fun keep() {
        val ph = ses.photo ?: return
        if (prefs.incognito) ses.secret = true
        if (ses.secret) return
        if (ses.steps.size < 2) ses.draft?.empty() else (ses.draft ?: EditDraft(this).also { ses.draft = it }).save(ph, ses.from, ses.steps, ses.tool.name)
    }
    private fun dropDraft() { ses.draft?.drop(); ses.draft = null }
    /** The work is finished, or the user gave it up. */
    private fun close() { dropDraft(); finishAndRemoveTask() }

    // ---------------- sheets with a text ----------------

    /** What is written in [e] outlives turning the phone. A tap beside the sheet closes it, but the text waits for the next time. */
    private fun Sheet.typed(e: EditText, ai: Boolean, item: Long?, sticker: Boolean = false) = apply {
        val t = Typing(ai, item, e.text.toString(), sticker); ses.typing = t; sheet = this
        e.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { t.text = s.toString() }
        })
        setOnCancelListener { if (sticker) ses.draw = t.text else if (ai) ses.wish = t.text else if (item == null) ses.words = t.text }
        setOnDismissListener { if (ses.typing === t) ses.typing = null; if (sheet === this) sheet = null }
    }
    private fun typeOn() { val t = ses.typing ?: return; if (ses.now == null || sheet?.isShowing == true) return; if (t.sticker) askSticker(t.text) else if (t.ai) askAi(t.text) else askWords(t.item?.let { ses.now?.item(it) }, t.text) }
    /** Only a plain name of a file of ours. */
    private fun given(i: Intent) = i.getStringExtra(FILE)?.takeIf { Regex("[A-Za-z0-9_.-]+").matches(it) }?.let { File(File(cacheDir, "images"), it) }?.takeIf { it.isFile }?.let { Uri.fromFile(it) }

    /** Another picture was chosen in the keyboard while this one is still open. */
    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        if (ses.offer) { intent = i; return } // the question about the unfinished picture is still open
        if (ses.busy != null) { toast("עוד רגע, הפעולה הקודמת עוד לא הסתיימה"); return }
        val open = { val u = given(i); if (u != null) load(u) else pick() }
        if (ses.steps.size < 2) { open(); return }
        Sheet(ui, "יש כאן תמונה באמצע עריכה", "אם פותחים תמונה אחרת, השינויים בתמונה הזאת יימחקו.").button("להמשיך לערוך", Ui.Kind.PRIMARY).button("תמונה אחרת", Ui.Kind.DANGER) { open(); true }.show()
    }
    /** The AI may have been turned on in the settings meanwhile. */
    override fun onResume() { super.onResume(); if (ses.tool == Tool.AI) refresh() }
    @Deprecated("plain Activity API") override fun onRetainNonConfigurationInstance(): Any = ses
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); (ses.from ?: given(intent))?.let { out.putString(FROM, it.toString()) }; out.putBoolean(CHANGED, ses.steps.size > 1)
        if (!ses.secret) out.putString(DRAFT, ses.draft?.id)
        val t = ses.typing; if (t != null && !prefs.incognito) { out.putString(TEXT, t.text.take(2000)); out.putBoolean(AI, t.ai); out.putBoolean(STICKER, t.sticker); out.putLong(ITEM, t.item ?: 0) } }
    override fun onDestroy() { super.onDestroy(); if (ses.owner === this) ses.owner = null; if (isFinishing) ses.ask?.cancel(); sheet?.let { it.setOnDismissListener(null); it.dismiss() } }
    @Deprecated("plain Activity API") override fun onBackPressed() = leave()

    private fun leave() {
        if (ses.steps.size < 2) { finishAndRemoveTask(); return }
        Sheet(ui, "לצאת בלי לשמור?", "השינויים בתמונה יימחקו. התמונה המקורית נשארת כמו שהיא.").button("להמשיך לערוך", Ui.Kind.PRIMARY).button("לצאת", Ui.Kind.DANGER) { close(); true }.show()
    }

    /** Slow work with a word on the screen; [then] runs on the activity that is there when it is done. */
    private fun <T> later(what: String?, work: () -> T?, then: EditActivity.(T?) -> Unit) {
        val s = ses; if (what != null) { s.busy = what; showBusy() }
        val go = { val r = try { work() } catch (_: Throwable) { null }; main.post { if (what != null) s.busy = null; s.owner?.let { it.showBusy(); it.then(r) } }; Unit }
        if (inline) go() else Thread(go, "photo").start()
    }

    // ---------------- the photo ----------------

    private fun pick() {
        val get = if (Build.VERSION.SDK_INT >= 33) Intent("android.provider.action.PICK_IMAGES").setType("image/*") else Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
        try { @Suppress("DEPRECATION") startActivityForResult(get, PICK) } catch (_: Exception) {
            try { @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PICK) } catch (_: Exception) { toast("אין אפליקציה לבחירת תמונות") } }
    }
    @Deprecated("plain Activity API") override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        val u = data?.data
        if (code == PICK && result == RESULT_OK && u != null) load(u) else if (code == PICK) main.post { if (ses.photo == null && ses.busy == null) finishAndRemoveTask() }
    }

    internal fun load(u: Uri) = later("פותח את התמונה…", { Photo.read(this, u)?.let { Photo(it) } }) { ph ->
        if (ph == null) { toast("לא הצלחתי לפתוח את התמונה"); refresh(); return@later }
        dropDraft(); ses.secret = false
        ses.from = u; ses.note = ""; canvas.selected = null; canvas.ratio = null; ses.photo = ph; ses.steps.clear(); ses.steps += ph.start; ses.now = ph.start; refresh(); typeOn()
    }

    override fun change(s: PhotoState, done: Boolean) {
        ses.now = s
        if (done) { ses.steps += s; if (ses.steps.size > 60) ses.steps.removeAt(1); undoState(); keep() }
        canvas.invalidate()
    }
    private fun step(s: PhotoState) = change(s, true)

    private fun undo() {
        if (ses.steps.size < 2) return
        ses.steps.removeAt(ses.steps.size - 1); ses.now = ses.steps.last(); ses.note = ""; canvas.selected = canvas.selected?.takeIf { ses.now?.item(it) != null }; refresh(); keep()
    }

    // ---------------- layout ----------------

    @SuppressLint("ClickableViewAccessibility")
    private fun build() {
        val land = resources.configuration.isLandscapeShort
        root = FrameLayout(this).apply { layoutDirection = View.LAYOUT_DIRECTION_RTL; setBackgroundColor(ui.bg) }
        setContentView(root) // first, so that everything added knows it is right-to-left
        canvas = EditView(ui, this)
        options = FrameLayout(this); tabs = ui.row()
        header = ui.row().apply {
            setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4))
            addView(ui.iconButton("close", "סגירה") { leave() })
            addView(ui.text("עריכת תמונה", 18f, ui.text, ui.bold).apply { setPaddingRelative(ui.dp(4), 0, 0, 0); maxLines = 1; Ui.heading(this) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(ui.iconButton("undo", "ביטול הצעד האחרון") { undo() }.also { undoView = it })
            addView(ui.button("סיום", Ui.Kind.PRIMARY, "done") { finishPhoto() }.apply { layoutDirection = View.LAYOUT_DIRECTION_RTL; setPaddingRelative(ui.dp(42), paddingTop, ui.dp(16), paddingBottom); doneView = this }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = ui.dp(6) })
        }
        // All tools side by side if they fit.
        val each = maxOf(ui.dp(42), ((if (land) 0.5f else 1f) * resources.displayMetrics.widthPixels - ui.dp(24)).toInt() / Tool.values().size)
        for (t in Tool.values()) tabs.addView(ToolTab(ui, t.label, t.icon) { if (ses.photo != null) { ses.tool = t; canvas.selected = null; refresh() } }.apply { tag = t }, LinearLayout.LayoutParams(each, ui.dp(60)))
        strip = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; isFillViewport = true; addView(tabs.apply { gravity = Gravity.CENTER; setPadding(ui.dp(4), 0, ui.dp(4), 0) }) }
        val tools = ui.column().apply { background = ui.round(ui.card, 24f); addView(options, LinearLayout.LayoutParams(-1, if (land) 0 else ui.dp(184), if (land) 1f else 0f)); addView(strip, LinearLayout.LayoutParams(-1, -2)) }
        val all = if (land) ui.row() else ui.column()
        if (land) {
            all.addView(canvas, LinearLayout.LayoutParams(0, -1, 1f))
            all.addView(ui.column().apply { addView(header); addView(tools, LinearLayout.LayoutParams(-1, 0, 1f).apply { setMargins(ui.dp(8), 0, ui.dp(8), ui.dp(8)) }) }, LinearLayout.LayoutParams(0, -1, 1f))
        } else {
            all.addView(header); all.addView(canvas, LinearLayout.LayoutParams(-1, 0, 1f))
            all.addView(tools, LinearLayout.LayoutParams(-1, -2).apply { setMargins(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(8)) })
        }
        root.addView(all, FrameLayout.LayoutParams(-1, -1)); edges(); refresh(); showBusy()
        strip?.let { s -> s.post { s.fullScroll(View.FOCUS_RIGHT) } }
    }

    @Suppress("DEPRECATION")
    private fun edges() {
        window.statusBarColor = 0; window.navigationBarColor = 0
        var f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (!ui.night) f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        window.decorView.systemUiVisibility = f
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        root.setOnApplyWindowInsetsListener { v, i ->
            if (Build.VERSION.SDK_INT >= 30) { val b = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()); v.setPadding(b.left, b.top, b.right, b.bottom) }
            else v.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom)
            i
        }
    }

    private fun undoState() { undoView?.let { it.isEnabled = ses.steps.size > 1; it.alpha = if (it.isEnabled) 1f else 0.35f } }

    private fun refresh() {
        for (i in 0 until tabs.childCount) (tabs.getChildAt(i) as ToolTab).let { it.isSelected = it.tag == ses.tool }
        canvas.mode = when (ses.tool) { Tool.CROP -> EditView.Mode.CROP; Tool.HIDE -> EditView.Mode.HIDE; Tool.PEN -> EditView.Mode.PEN; else -> EditView.Mode.MOVE }
        undoState(); options.removeAllViews()
        val s = ses.now
        // Without a photo there is one thing to do, and only that is shown.
        doneView?.let { it.isEnabled = s != null; it.alpha = if (s != null) 1f else 0.4f }; strip?.visibility = if (s != null) View.VISIBLE else View.GONE
        val item = canvas.selected?.let { s?.item(it) }
        val v = when {
            s == null -> empty()
            item != null -> itemOptions(item)
            else -> when (ses.tool) { Tool.FILTER -> filters(); Tool.ADJUST -> sliders(); Tool.CROP -> cropping(); Tool.HIDE -> hiding(); Tool.PEN -> pens(); Tool.WORDS -> words(); Tool.STICKERS -> stickers(); Tool.AI -> aiPart() }
        }
        options.addView(v, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL)); canvas.invalidate()
    }

    private fun showBusy() {
        busyView?.let { root.removeView(it) }; busyView = null
        val what = ses.busy ?: return
        busyView = FrameLayout(this).apply {
            setBackgroundColor(if (ui.night) 0xB3000000.toInt() else 0xB3FFFFFF.toInt()); isClickable = true
            addView(ui.column().apply {
                gravity = Gravity.CENTER_HORIZONTAL; background = ui.round(ui.card, 24f); setPadding(ui.dp(28), ui.dp(24), ui.dp(28), ui.dp(20))
                addView(android.widget.ProgressBar(context), LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)))
                addView(ui.text(what, 16f, ui.text, ui.medium).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = ui.dp(14) })
                if (ses.ask != null) addView(ui.button("ביטול") { ses.ask?.cancel(); ses.ask = null; ses.busy = null; showBusy() }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = ui.dp(16) })
            }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            root.addView(this, FrameLayout.LayoutParams(-1, -1)); announceForAccessibility(what)
        }
    }

    // ---------------- the tools ----------------

    private fun lane(vararg v: View, gap: Int = 8): View = HorizontalScrollView(this).apply {
        // The margins belong to the row: a scroll to the end leaves the padding of the scroller out.
        isHorizontalScrollBarEnabled = false; isFillViewport = true
        addView(ui.row().apply { setPadding(ui.dp(12), 0, ui.dp(12), 0); for ((i, x) in v.withIndex()) addView(x, (x.layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(-2, -2)).apply { if (i > 0) marginStart = ui.dp(gap) }) })
        post { fullScroll(View.FOCUS_RIGHT) }
    }
    private fun note(s: String) = ui.text(s, 13.5f, ui.sub).apply { setPaddingRelative(ui.dp(18), ui.dp(2), ui.dp(18), ui.dp(4)) }
    private fun col(vararg v: View) = ui.column().apply { for ((i, x) in v.withIndex()) addView(x, LinearLayout.LayoutParams(-1, -2).apply { if (i > 0) topMargin = ui.dp(6) }) }

    private fun empty() = col(ui.button("בחירת תמונה", Ui.Kind.PRIMARY, "image") { pick() }).apply { setPadding(ui.dp(24), 0, ui.dp(24), 0) }

    private fun filters(): View {
        val ph = ses.photo!!; val s = ses.now!!
        val small = Photo.square(ph.base, ui.dp(66))
        return col(lane(*PhotoFilter.ALL.map { f -> FilterCell(ui, f, small, f.id == s.filter) { step((ses.now ?: s).copy(filter = f.id)); reselect(it) } }.toTypedArray(), gap = 4), note("החזקת אצבע על התמונה מראה אותה בלי השינויים."))
    }
    private fun reselect(v: View) { (v.parent as? LinearLayout)?.let { for (i in 0 until it.childCount) it.getChildAt(i).isSelected = it.getChildAt(i) === v } }

    private fun sliders(): View {
        fun row(label: String, v: Int, set: (PhotoState, Int) -> PhotoState) = ui.row().apply {
            setPaddingRelative(ui.dp(18), 0, ui.dp(12), 0)
            addView(ui.text(label, 14.5f, ui.text, ui.medium), LinearLayout.LayoutParams(ui.dp(66), -2))
            addView(SliderView(ui, -100, 100, v, 2, label, { ses.now?.let { s -> change(set(s, snap(it)), false) } }, { ses.now?.let { s -> step(set(s, snap(it))) } }), LinearLayout.LayoutParams(0, -2, 1f))
        }
        val s = ses.now!!
        return col(row("בהירות", s.bright) { a, v -> a.copy(bright = v) }, row("ניגודיות", s.contrast) { a, v -> a.copy(contrast = v) }, row("חום", s.warmth) { a, v -> a.copy(warmth = v) }).apply { for (i in 1..2) (getChildAt(i).layoutParams as LinearLayout.LayoutParams).topMargin = 0 }
    }
    /** The middle is easy to find again. */
    private fun snap(v: Int) = if (v in -5..5) 0 else v

    private fun cropping(): View {
        val s = ses.now!!; val shapes = listOf("חופשי" to null, "ריבוע" to 1f, "4:5" to 0.8f, "3:4" to 0.75f, "9:16" to 9f / 16, "4:3" to 4f / 3, "16:9" to 16f / 9)
        return col(lane(*shapes.map { (n, r) -> ui.chip(n, canvas.ratio == r) { canvas.ratio = r; step(ses.now!!.shaped(r)); refresh() } }.toTypedArray(), gap = 0),
            lane(ui.button("סיבוב", icon = "retry") { step(ses.now!!.turned()); canvas.ratio = null; refresh() }, ui.button("היפוך", icon = "swap") { step(ses.now!!.flipped()) },
                ui.button("כל התמונה", icon = "expand") { canvas.ratio = null; step(ses.now!!.let { it.copy(crop = RectF(0f, 0f, it.w, it.h)) }); refresh() }.apply { isEnabled = s.crop.width() < s.w - 1 || s.crop.height() < s.h - 1 || canvas.ratio != null }))
    }

    private fun hiding() = col(ui.text("העבר אצבע על מה שרוצים להסתיר", 16f, ui.text, ui.medium).apply { setPaddingRelative(ui.dp(18), 0, ui.dp(18), 0) },
        note("שם, מספר, פנים. בתמונה המוכנה הפרטים האלה נמחקים ממש, ואי אפשר לשחזר אותם ממנה."))

    private fun pens(): View {
        val dots = PENS.map { (c, n) -> ColorDot(ui, c, c == canvas.penColor, n) { canvas.penColor = c; refresh() } }.toTypedArray<View>()
        val sizes = listOf("דק" to 0.7f, "רגיל" to 1.4f, "עבה" to 3f)
        return col(lane(*dots, gap = 0), lane(*sizes.map { (n, w) -> ui.chip(n, canvas.penWidth == w && !canvas.penGlow) { canvas.penWidth = w; canvas.penGlow = false; refresh() } }.toTypedArray<View>(), ui.chip("ניאון", canvas.penGlow) { canvas.penGlow = true; canvas.penWidth = 1.4f; refresh() }, gap = 0))
    }

    private fun words() = col(ui.button("הוספת טקסט", Ui.Kind.PRIMARY, "text") { askWords(null) }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2) }, note("אצבע אחת מזיזה, שתי אצבעות מגדילות ומסובבות.")).apply { setPadding(ui.dp(12), 0, ui.dp(12), 0) }

    private fun askWords(old: PhotoItem?, start: String? = null) {
        val was = old?.look as? PhotoLook.Words
        val e = ui.edit("מה לכתוב?", start ?: was?.text ?: ses.words, multi = true).also { it.setSelection(it.text.length) }; if (old == null) ses.words = ""
        Sheet(ui, if (old == null) "טקסט על התמונה" else "שינוי הטקסט").add(e).button("אישור", Ui.Kind.PRIMARY) {
            val t = e.text.toString().trim().take(200); if (t.isEmpty()) return@button false
            if (old == null) add(PhotoLook.Words(this, t, "", -1, 0), 0.6f) else ses.now?.item(old.id)?.let { step(ses.now!!.with(it.copy(look = PhotoLook.Words(this, t, was?.font ?: "", was?.color ?: -1, was?.style ?: 0)))); refresh() }
            true
        }.button("ביטול").typed(e, false, old?.id).show(); e.requestFocus()
    }

    /** Puts something in the middle, [part] of the picture wide, and chooses it. */
    private fun add(look: PhotoLook, part: Float) {
        val s = ses.now ?: return; val r = s.crop
        val k = minOf(r.width() * part / look.w, r.height() * 0.6f / look.h).let { if (look is PhotoLook.Words && !look.emoji) minOf(it, r.width() * 0.16f / 100) else it }
        // Several in a row don't hide each other.
        val n = s.items.size % 5; val i = PhotoItem(look, r.centerX() + (n - 2) * 0.03f * r.width() * (if (n == 0) 0 else 1), r.centerY() + n * 0.05f * r.height(), k)
        step(s.copy(items = s.items + i)); canvas.selected = i.id; refresh()
    }

    override fun chosen(id: Long?) = refresh()
    override fun again(id: Long) { ses.now?.item(id)?.let { if ((it.look as? PhotoLook.Words)?.emoji == false) askWords(it) } }

    private fun itemOptions(i: PhotoItem): View {
        val del = ui.button("מחיקה", Ui.Kind.DANGER, "trash") { ses.now?.let { s -> canvas.selected = null; step(s.copy(items = s.items.filter { it.id != i.id })); refresh() } }
        val up = ui.button("לפנים", icon = "up") { ses.now?.let { s -> s.item(i.id)?.let { x -> step(s.copy(items = s.items.filter { it.id != i.id } + x)) } } }
        val ok = ui.button("מוכן", icon = "done") { canvas.selected = null; refresh() }
        fun size(f: Float) = { ses.now?.let { s -> s.item(i.id)?.let { x -> step(s.with(x.copy(s = x.s * f))) } }; Unit }
        val w = i.look as? PhotoLook.Words
        if (w == null || w.emoji) return col(lane(ok, del, ui.iconButton("plus", "הגדלה", ui.accent, onClick = size(1.15f)), MinusButton(ui, size(1 / 1.15f)), up), note("אצבע אחת מזיזה, שתי אצבעות מגדילות ומסובבות."))
        fun look(font: String = w.font, color: Int = w.color, style: Int = w.style) { ses.now?.let { s -> s.item(i.id)?.let { x -> step(s.with(x.copy(look = PhotoLook.Words(this, w.text, font, color, style)))); refresh() } } }
        val fonts = KeyFonts.ALL.map { f -> ui.chip(f.name, f.id == w.font) { look(font = f.id) }.apply { typeface = PhotoLook.Words.face(this@EditActivity, f.id) } }.toTypedArray<View>()
        val styles = listOf("מסגרת", "תווית", "צל").mapIndexed { n, l -> ui.chip(l, n == w.style) { look(style = n) } }
        return col(lane(ok, ui.button("שינוי", icon = "text") { ses.now?.item(i.id)?.let { askWords(it) } }, del, *styles.toTypedArray(), up), lane(*INKS.map { (c, n) -> ColorDot(ui, c, c == w.color, n) { look(color = c) } }.toTypedArray<View>(), gap = 0), lane(*fonts, gap = 0)).apply { for (k in 1..2) (getChildAt(k).layoutParams as LinearLayout.LayoutParams).topMargin = 0 }
    }

    private fun stickers(): View {
        val mine = ses.stickers
        if (mine == null) {
            val c = applicationContext; ses.stickers = emptyList()
            later(null, { Works.list(c).filter { it.kind.cut }.take(24).mapNotNull { w -> Works.thumb(c, w.id)?.let { w.id to it } } }) { l -> ses.stickers = l ?: emptyList(); if (ses.tool == Tool.STICKERS && canvas.selected == null) refresh() }
        }
        val emoji = EMOJI.map { e -> TextView(this).apply { text = e; textSize = 30f; setTextColor(ui.text); /* the default color is half see-through, and so were the emoji */ gravity = Gravity.CENTER; includeFontPadding = false; contentDescription = "הוספת $e"; background = ui.ripple(null, 16f); setOnClickListener { add(PhotoLook.Words(this@EditActivity, e, "", Color.BLACK, 2, emoji = true), 0.24f) }; layoutParams = LinearLayout.LayoutParams(ui.dp(52), ui.dp(56)) } }.toTypedArray<View>()
        val own = mine.orEmpty().map { (id, b) -> PictureCell(ui, b, "מדבקה שלי") {
            val c = applicationContext
            later("מוסיף…", { Works.svg(c, id)?.let { Svg.parse(it) }?.let { StickerArt.sticker(it, StickerArt.font(c)) } }) { art -> if (art == null) toast("המדבקה לא נמצאה") else add(PhotoLook.Art(art, "מדבקה"), 0.42f) }
        } }.toTypedArray<View>()
        // Looks like the field it opens.
        val box = ui.row().apply {
            background = ui.ripple(ui.round(ui.field, 16f), 16f); minimumHeight = ui.dp(48); setPaddingRelative(ui.dp(14), 0, ui.dp(14), 0); gravity = Gravity.CENTER_VERTICAL
            addView(IconView(context, "brush", ui.accent, ui.dp(20)), LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)))
            addView(ui.text(if (client().isReady()) "מה לצייר? או כל אימוג'י" else "כל אימוג'י או מילה", 15.5f, ui.sub).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(10) })
            contentDescription = "מדבקה חדשה"; setOnClickListener { askSticker() }; Ui.asButton(this)
        }
        val hold = FrameLayout(this).apply { setPadding(ui.dp(12), 0, ui.dp(12), 0); addView(box, FrameLayout.LayoutParams(-1, -2)) }
        return if (own.isEmpty()) col(lane(*emoji, gap = 0), hold).apply { (getChildAt(1).layoutParams as LinearLayout.LayoutParams).topMargin = ui.dp(14) }
            else col(lane(*own, gap = 4), lane(*emoji, gap = 0), hold).apply { for (k in 1..2) (getChildAt(k).layoutParams as LinearLayout.LayoutParams).topMargin = ui.dp(2) }
    }

    /** Any emoji goes on the photo at once; words are drawn by the AI if it is on, and are written on the photo if it isn't. */
    private fun askSticker(start: String = ses.draw) {
        val ready = client().isReady()
        val e = ui.edit(if (ready) "למשל: חתול עם כובע מסיבה" else "אימוג'י או מילה", start, multi = true).also { it.setSelection(it.text.length) }; ses.draw = ""
        Sheet(ui, "מדבקה חדשה", if (ready) "כותבים מה לצייר, ו-\u2068${who()}\u2069 מצייר מדבקה. התמונה עצמה לא נשלחת. אימוג'י נכנס מיד." else "אימוג'י או מילה נכנסים מיד לתמונה. כדי לצייר מדבקות ממילים מחברים בינה מלאכותית בהגדרות.").add(e)
            .button("הוספה", Ui.Kind.PRIMARY) {
                val t = e.text.toString().trim().take(400)
                when {
                    t.isEmpty() -> return@button false
                    onlySigns(t) -> add(PhotoLook.Words(this, t.take(24).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it }, "", Color.BLACK, 2, emoji = true), 0.24f)
                    ready -> drawSticker(t)
                    else -> add(PhotoLook.Words(this, t.take(200), "", -1, 0), 0.6f)
                }
                true
            }.button("ביטול").typed(e, false, null, sticker = true).show(); e.requestFocus()
    }
    /** Emoji (or signs) without a letter. A digit counts as a letter, except in 1️⃣. */
    private fun onlySigns(t: String) = t.codePoints().noneMatch { Character.isLetter(it) } && (t.none { it.isDigit() } || '\u20E3' in t) && t.codePoints().anyMatch { it >= 0x203C }

    internal fun drawSticker(wish: String) {
        val se = ses
        val a = AiAsk(DrawPrompts.system(DrawKind.STICKER, DrawStyle.of(prefs.drawStyle)), DrawPrompts.ask(DrawKind.STICKER, wish), depth = 1, maxTokens = 24_000, progress = { })
        se.draw = wish // until there is a result
        se.ask = a; se.busy = "\u200F${who()} מצייר…\nבדרך כלל 10 עד 30 שניות"; showBusy()
        client().make(a, { se.ask === a && prefs.aiEnabled }) { out, err ->
            if (se.ask !== a) return@make
            val o = se.owner ?: return@make
            if (out == null) { se.ask = null; se.busy = null; o.showBusy(); o.toast(err ?: "לא התקבלה תשובה"); return@make }
            val c = o.applicationContext; val keep = !o.prefs.incognito && !se.secret
            o.later("מדביק…", { StickerArt.fromAnswer(out, true)?.let { s -> Svg.parse(s)?.let { StickerArt.sticker(it, StickerArt.font(c)) }?.takeIf { !StickerArt.blank(it) }?.also { b -> if (keep) Works.add(c, DrawKind.STICKER, wish, b, s) } } }) { b ->
                if (ses.ask !== a) return@later // "cancel" at the last moment
                ses.ask = null
                if (b == null) { toast("הציור לא יצא הפעם. כדאי לנסות שוב במילים אחרות"); return@later }
                ses.draw = ""; if (keep) ses.stickers = null; add(PhotoLook.Art(b, "מדבקה"), 0.42f)
            }
        }
    }

    // ---------------- with AI ----------------

    private fun client() = ai ?: AiClient(prefs, SecureStore(this)).also { ai = it }
    private fun who() = when (prefs.aiProvider) { AiProvider.CLAUDE -> "Claude"; AiProvider.GEMINI -> "Google Gemini"; else -> "ספק ה-AI שלך" }

    private fun aiPart(): View {
        if (!client().isReady()) return col(note("הבינה המלאכותית כבויה. כל שאר הכלים עובדים בלעדיה."), ui.button("הגדרות", icon = "settings") { startActivity(Intent(this, SettingsActivity::class.java).putExtra("section", "ai")) }).apply { setPadding(ui.dp(12), 0, ui.dp(12), 0) }
        val told = if (ses.note.isNotEmpty()) ses.note else "\u200F${who()} מקשט ומכוונן: צבעים, חיתוך, כיתוב וציורים מעל התמונה. הוא לא מצייר את התמונה מחדש."
        return col(note(told).apply { maxLines = 4 }, ui.button(if (ses.note.isNotEmpty()) "עוד בקשה…" else "מה לעשות בתמונה?", Ui.Kind.PRIMARY, "ai") { askAi() }).apply { setPadding(ui.dp(12), 0, ui.dp(12), 0) }
    }

    private fun askAi(start: String = ses.wish) {
        val e = ui.edit("למשל: כובע יום הולדת וכיתוב מזל טוב", start, multi = true).also { it.setSelection(it.text.length) }
        val chips = ui.row().apply { for (i in WISHES) addView(ui.chip(i, false) { e.setText(i); e.setSelection(i.length) }.apply { background = ui.ripple(ui.round(ui.field, 18f), 18f) }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = ui.dp(8) }) }
        Sheet(ui, "מה לעשות בתמונה?").add(e).add(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips); post { fullScroll(View.FOCUS_RIGHT) } })
            .add(ui.text("עותק קטן של התמונה (עד 1024 נקודות) יישלח אל ${who()} יחד עם הבקשה. מה שטשטשת נשלח מטושטש, ומה שחתכת לא נשלח.", 14f, ui.warn).apply { background = ui.round(ui.warnSoft, 14f); setPaddingRelative(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12)) })
            .button("שלח את התמונה", Ui.Kind.PRIMARY) { val t = e.text.toString().trim().take(500); if (t.isEmpty()) false else { sendAi(t); true } }.button("ביטול").typed(e, true, null).show()
    }

    internal fun sendAi(wish: String) {
        val ph = ses.photo ?: return; val s = ses.now ?: return; val se = ses; se.wish = wish // until there is a result
        later("מכין עותק קטן…", { ph.render(s, 1024, looks = false).let { b -> Triple(ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray(), b.width, b.height) } }) { r ->
            if (r == null) { toast("לא הצלחתי להכין את התמונה"); return@later }
            val a = AiAsk(PhotoPlan.prompt(r.second, r.third, prefs.answerLang), "The wish: $wish", images = listOf(r.first), depth = 1, maxTokens = 12_000, progress = { })
            se.ask = a; se.busy = "\u200F${who()} מסתכל על התמונה…\nבדרך כלל 10 עד 20 שניות"; showBusy()
            client().make(a, { se.ask === a && prefs.aiEnabled }) { out, err ->
                if (se.ask !== a) return@make
                val o = se.owner ?: return@make
                val c = o.applicationContext
                if (out == null) { se.ask = null; se.busy = null; o.showBusy(); o.toast(err ?: "לא התקבלה תשובה"); return@make }
                val before = se.now ?: s
                o.later("מניח על התמונה…", { PhotoPlan.parse(out)?.let { p -> p to p.apply(c, before) } }) { done ->
                    if (ses.ask !== a) return@later // "cancel" at the last moment
                    ses.ask = null
                    if (done == null) { toast("לא יצא משהו שאפשר להשתמש בו. כדאי לנסות שוב במילים אחרות"); return@later }
                    ses.wish = ""; ses.note = done.first.say.ifEmpty { "בוצע." } + " אפשר להזיז ולמחוק כל דבר, או לבטל הכול בחץ למעלה."; canvas.selected = null; step(done.second); refresh()
                }
            }
        }
    }

    // ---------------- done ----------------

    internal fun finishPhoto() {
        val ph = ses.photo ?: return; val s = ses.now ?: return
        canvas.selected = null
        val c = applicationContext
        later("שומר…", {
            TextImage.clean(c)
            val b = ph.render(s); val f = File(File(c.cacheDir, "images").apply { mkdirs() }, "edit_${System.currentTimeMillis()}.jpg")
            f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 93, it) }; f to b
        }) { r ->
            refresh()
            if (r == null) { toast("לא הצלחתי לשמור את התמונה"); return@later }
            val (f, b) = r; val saves = !prefs.incognito
            val s = Sheet(ui, "התמונה מוכנה", if (saves) "\"לצ'אט\": חוזרים לשיחה, והמקלדת נפתחת עם התמונה, מוכנה לשליחה." else "במצב פרטי התמונה לא נשמרת במקלדת, אבל אפשר לשלוח אותה.")
            s.add(PictureCell(ui, b, "התמונה המוכנה", 170, whole = true)).add(ui.button("לעשות ממנה מקלדת", icon = "palette") { s.dismiss(); wear(f, b) })
                .button("שלח", Ui.Kind.PRIMARY) { share(f); false }.apply { if (saves) button("לצ'אט") { toChat(f, b); true } }.show()
        }
    }

    /** The picture becomes the look of the keyboard, and the keyboard opens at once to show it. */
    private fun wear(f: File, b: Bitmap) {
        val c = applicationContext
        later("מכין את המקלדת…", { BgImage.wear(c, prefs, f, StickerArt.mainColor(b)) }) { ok ->
            if (ok != true) { toast("לא הצלחתי להכין את המקלדת"); return@later }
            val e = ui.edit("כותבים כאן כדי לנסות", "")
            Sheet(ui, "זאת המקלדת החדשה שלך", if (prefs.contrast) "הניגודיות הגבוהה דלוקה, ולכן התמונה לא מוצגת. מכבים אותה בהגדרות, בנגישות." else null).add(e)
                .button("מעולה", Ui.Kind.PRIMARY) { close(); true }.button("להחזיר את הקודמת") { BgImage.takeOff(c, prefs); true }
                .also { sheet = it; it.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE) }.show()
            e.requestFocus(); e.post { (getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(e, 0) }
        }
    }

    internal fun toChat(f: File, b: Bitmap) {
        val c = applicationContext
        later("שומר…", { Works.add(c, DrawKind.PHOTO, "תמונה ערוכה", b, photo = f) }) { w -> if (w == null) toast("לא הצלחתי לשמור") else { Works.openNext(w.id); close() } }
    }

    private fun share(f: File) {
        val u = ImageProvider.uriFor(f)
        val i = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", u) }
        try { startActivity(Intent.createChooser(i, "שליחת תמונה")) } catch (_: Exception) { toast("לא הצלחתי לשלוח את התמונה") }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    internal fun toolForTest(name: String) { ses.tool = Tool.valueOf(name); canvas.selected = null; refresh() }
    internal fun canvasForTest() = canvas
    internal fun addForTest(l: PhotoLook, part: Float) = add(l, part)

    companion object {
        /** Extra: the name of a picture in cacheDir/images. */
        const val FILE = "file"
        private const val PICK = 31
        private const val FROM = "from"; private const val CHANGED = "changed"; private const val DRAFT = "draft"
        private const val TEXT = "text"; private const val AI = "ai"; private const val ITEM = "item"; private const val STICKER = "sticker"
        private const val LOST = "הטלפון סגר את העריכה באמצע, והשינויים לא נשמרו"
        /** Tests: no background threads. */
        internal var inline = false
        private val PENS = listOf(0xFFFF3B5C.toInt() to "אדום", 0xFFFF9F1C.toInt() to "כתום", 0xFFFFE14D.toInt() to "צהוב", 0xFF37D67A.toInt() to "ירוק", 0xFF2D9CFF.toInt() to "כחול", 0xFFB04DFF.toInt() to "סגול", 0xFFFFFFFF.toInt() to "לבן", 0xFF14161B.toInt() to "שחור")
        private val INKS = listOf(0xFFFFFFFF.toInt() to "לבן", 0xFF14161B.toInt() to "שחור", 0xFFFFE14D.toInt() to "צהוב", 0xFFFF9F1C.toInt() to "כתום", 0xFFFF3B5C.toInt() to "אדום", 0xFFFF7BC0.toInt() to "ורוד", 0xFFB04DFF.toInt() to "סגול", 0xFF2D9CFF.toInt() to "כחול", 0xFF37D67A.toInt() to "ירוק")
        private val EMOJI = "😂 ❤️ 😍 🥳 😎 🤩 😭 😱 🤔 🙈 👍 🙏 👏 💪 🔥 ✨ 🎉 🎈 🎂 🎁 👑 ⭐ 🌈 ☀️ 🌙 🌸 🌹 💯 ✅ ❌ ➡️ ⬇️ 💥 💬 🐶 🐱 🦄 🍕 ☕ ⚽".split(' ')
        private val WISHES = listOf("תקשט ליום הולדת", "שהתמונה תיראה חמה ונעימה", "מסגרת חגיגית עם שבת שלום", "בועת דיבור מצחיקה", "חיתוך וצבעים מקצועיים")
    }
}

/** A tool in the bottom row. */
@SuppressLint("ViewConstructor")
class ToolTab(private val ui: Ui, private val label: String, private val icon: String, onClick: () -> Unit) : View(ui.ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = ui.dp(11.5f) }
    init { contentDescription = label; background = ui.ripple(null, 18f); setOnClickListener { onClick() }; Ui.asChoice(this, "android.widget.Button") { isSelected } }
    override fun setSelected(s: Boolean) { super.setSelected(s); invalidate() }
    override fun onDraw(c: Canvas) {
        val x = width / 2f; val col = if (isSelected) ui.accent else ui.sub
        if (isSelected) { p.color = ui.soft; c.drawRoundRect(x - ui.dp(23f), ui.dp(5f), x + ui.dp(23f), ui.dp(33f), ui.dp(14f), ui.dp(14f), p) }
        Glyphs.draw(c, icon, x, ui.dp(19f), ui.dp(21f), col)
        p.color = col; p.typeface = if (isSelected) ui.bold else ui.medium; c.drawText(Draw.fitStart(label, width.toFloat(), p), x, ui.dp(49f), p)
    }
}

/** A filter shown on the photo itself. */
@SuppressLint("ViewConstructor")
class FilterCell(private val ui: Ui, private val f: PhotoFilter, private val pic: Bitmap, chosen: Boolean, onClick: (View) -> Unit) : View(ui.ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val small = Photo(pic); private val path = Path()
    init { isSelected = chosen; contentDescription = "מסנן ${f.label}"; setOnClickListener { onClick(this) }; Ui.asRadio(this) { isSelected } }
    override fun setSelected(s: Boolean) { super.setSelected(s); invalidate() }
    override fun onMeasure(a: Int, b: Int) = setMeasuredDimension(ui.dp(76), ui.dp(98))
    override fun onDraw(c: Canvas) {
        val m = ui.dp(5f); val s = width - 2 * m; val r = RectF(m, m, m + s, m + s); val rad = ui.dp(16f)
        c.save(); path.reset(); path.addRoundRect(r, rad, rad, Path.Direction.CW); c.clipPath(path); c.translate(m, m); c.scale(s / pic.width, s / pic.height); small.draw(c, small.start.copy(filter = f.id)); c.restore()
        if (isSelected) { p.style = Paint.Style.STROKE; p.strokeWidth = ui.dp(3f); p.color = ui.accent; r.inset(-ui.dp(2.5f), -ui.dp(2.5f)); c.drawRoundRect(r, rad + ui.dp(2.5f), rad + ui.dp(2.5f), p); p.style = Paint.Style.FILL }
        p.textAlign = Paint.Align.CENTER; p.textSize = ui.dp(12.5f); p.typeface = if (isSelected) ui.bold else ui.medium; p.color = if (isSelected) ui.accent else ui.text
        c.drawText(f.label, width / 2f, ui.dp(91f), p)
    }
}

/** A small picture to tap ([onClick]) or only to see. */
@SuppressLint("ViewConstructor")
class PictureCell(private val ui: Ui, private val b: Bitmap, label: String, private val side: Int = 68, private val whole: Boolean = false, onClick: (() -> Unit)? = null) : View(ui.ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    init { contentDescription = label; if (onClick != null) { background = ui.ripple(ui.round(ui.field, 16f), 16f); setOnClickListener { onClick() } } }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(if (whole) MeasureSpec.getSize(w) else ui.dp(side), ui.dp(side))
    override fun onDraw(c: Canvas) { val m = if (whole) 0f else ui.dp(4f); val k = minOf((width - 2 * m) / b.width, (height - 2 * m) / b.height); val w = b.width * k / 2; val h = b.height * k / 2
        c.drawBitmap(b, null, RectF(width / 2f - w, height / 2f - h, width / 2f + w, height / 2f + h), p) }
}

@SuppressLint("ViewConstructor")
class MinusButton(private val ui: Ui, onClick: () -> Unit) : View(ui.ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ui.accent; strokeWidth = ui.dp(1.8f); strokeCap = Paint.Cap.ROUND }
    init { contentDescription = "הקטנה"; background = ui.ripple(null, 24f); setOnClickListener { onClick() }; layoutParams = LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)) }
    override fun onDraw(c: Canvas) = c.drawLine(width / 2f - ui.dp(7f), height / 2f, width / 2f + ui.dp(7f), height / 2f, p)
}
