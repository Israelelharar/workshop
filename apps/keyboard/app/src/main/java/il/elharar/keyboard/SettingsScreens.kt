package il.elharar.keyboard

import android.Manifest
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Vibrator
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** One screen: a title bar with "back", an optional part that stays put, and a scrolling column of [build]. */
abstract class Screen(protected val a: SettingsActivity, val cat: Cat?) {
    protected val ui: Ui get() = a.ui
    protected val prefs: Prefs get() = a.prefs
    lateinit var view: LinearLayout; private set
    lateinit var scroll: ScrollView; private set
    lateinit var body: LinearLayout; private set
    /** Rows that search and the keyboard can jump to, by [Entry.key]. */
    val anchors = LinkedHashMap<String, View>()

    protected open fun pinned(): View? = null
    protected open fun pinnedBar(): View? = null
    protected abstract fun build()
    /** True when the screen dealt with "back" itself. */
    open fun interceptBack() = false
    open fun openAt(entry: Entry) {}
    open fun onLeave() {}
    /** The user came back to this screen, or a permission / picture request ended. */
    open fun returned() = rebuild()

    fun create(): View {
        view = ui.column().apply { setBackgroundColor(ui.bg); layoutDirection = View.LAYOUT_DIRECTION_RTL; isFocusableInTouchMode = true; isClickable = true }
        val side = a.sidePad()
        scroll = ScrollView(ui.ctx).apply { isFillViewport = true; clipToPadding = false; isVerticalScrollBarEnabled = false }
        body = ui.column().apply { setPaddingRelative(side, ui.dp(if (cat == null) 12 else 8), side, ui.dp(32)) }
        if (cat != null) view.addView(titleBar(cat.title))
        val pin = pinned(); val bar = pinnedBar()
        // On a short (landscape) screen a fixed preview would leave no room, so there it scrolls with the page.
        if (pin != null) { if (a.short()) body.addView(pin) else view.addView(pin) }
        if (bar != null) view.addView(bar, LinearLayout.LayoutParams(-1, -2).apply { setMargins(side, 0, side, ui.dp(8)) })
        fixed = body.childCount
        scroll.addView(body)
        view.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        build()
        return view
    }
    private var fixed = 0

    private fun titleBar(title: String) = ui.row().apply {
        setPaddingRelative(ui.dp(6), ui.dp(4), ui.dp(16), ui.dp(4)); minimumHeight = ui.dp(56)
        addView(ui.iconButton("next", "חזרה") { a.back() }) // in a right-to-left screen "back" points right
        addView(ui.text(title, 21f, ui.text, ui.bold).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; Ui.heading(this) }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(4) })
    }

    /** Builds the content again (something it shows has changed), keeping the scroll position. */
    fun rebuild(top: Boolean = false) {
        a.commitFields()
        if (top) scroll.scrollTo(0, 0)
        while (body.childCount > fixed) body.removeViewAt(fixed)
        anchors.clear(); build()
    }

    /** Scrolls to a setting and blinks it once. */
    fun jump(key: String, blink: Boolean = true) {
        val v = anchors[key] ?: return
        scroll.post {
            var y = 0; var p: View? = v
            while (p != null && p !== scroll) { y += p.top; p = p.parent as? View }
            val to = maxOf(0, y - ui.dp(72))
            if (ui.animate) scroll.smoothScrollTo(0, to) else scroll.scrollTo(0, to)
            if (!blink) return@post
            val glow = GradientDrawable().apply { setColor((ui.accent and 0xFFFFFF) or 0x38000000); cornerRadius = ui.dp(18f); alpha = 0 }
            v.foreground = glow
            ObjectAnimator.ofInt(glow, "alpha", 0, 255, 255, 0).apply { duration = 1400; startDelay = 180; start() }
        }
    }

    // ---------- pieces ----------

    protected fun top(dp: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(dp) }

    protected fun heading(s: String, first: Boolean = false) {
        body.addView(ui.text(s, 14.5f, ui.sub, ui.bold).apply { setPaddingRelative(ui.dp(4), ui.dp(if (first || body.childCount == fixed) 4 else 24), ui.dp(4), ui.dp(10)); Ui.heading(this) })
    }

    protected fun card(fill: LinearLayout.() -> Unit): LinearLayout = ui.card().also { it.fill(); body.addView(it, top(if (body.childCount == fixed) 0 else 14)) }

    protected fun section(title: String, sub: String?, key: String? = null, fill: LinearLayout.() -> Unit): LinearLayout {
        heading(title)
        if (sub != null) body.addView(ui.text(sub, 13.5f, ui.sub).apply { setPaddingRelative(ui.dp(4), 0, ui.dp(4), ui.dp(10)) })
        return ui.card().also { it.fill(); body.addView(it, top(0)); if (key != null) anchors[key] = it }
    }

    private fun name(key: String?, title: String?) = title ?: SettingsIndex.title(key!!)

    protected fun LinearLayout.toggle(key: String?, sub: String?, value: Boolean, title: String? = null, onChange: SwitchRow.(Boolean) -> Unit): SwitchRow {
        val r = SwitchRow(ui, name(key, title), sub, value, onChange)
        addView(r); if (key != null) anchors[key] = r
        return r
    }

    /** A row whose control sits under its title. */
    protected fun LinearLayout.block(key: String?, sub: String?, title: String? = null, trailing: TextView? = null): LinearLayout {
        val b = ui.column().apply { setPaddingRelative(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(14)) }
        val h = ui.row()
        h.addView(ui.text(name(key, title), 16f, ui.text, ui.medium), LinearLayout.LayoutParams(0, -2, 1f))
        if (trailing != null) h.addView(trailing)
        b.addView(h)
        if (sub != null) b.addView(ui.text(sub, 13.5f, ui.sub).apply { setPaddingRelative(0, ui.dp(4), 0, 0) })
        addView(b); if (key != null) anchors[key] = b
        return b
    }

    protected fun <T> LinearLayout.segment(key: String?, sub: String?, options: List<Pair<T, String>>, value: T, title: String? = null, onPick: (T) -> Unit): Segmented<T> {
        val s = Segmented(ui, options, value) { onPick(it) }
        block(key, sub, title).addView(s, top(10)); return s
    }

    protected fun LinearLayout.slider(key: String, format: String, lo: Int, hi: Int, value: Int, step: Int, onLive: (Int) -> Unit, onDone: (Int) -> Unit): SliderView {
        val num = ui.text(format.format(value), 15f, ui.accent, ui.bold)
        val s = SliderView(ui, lo, hi, value, step, SettingsIndex.title(key), { num.text = format.format(it); onLive(it) }, onDone)
        block(key, null, trailing = num).addView(s, top(4)); return s
    }

    /** A row that opens something. */
    protected fun LinearLayout.link(key: String?, sub: String?, title: String? = null, icon: String? = null, value: String? = null, onClick: () -> Unit): View {
        val r = ui.row().apply {
            minimumHeight = ui.dp(64); setPaddingRelative(ui.dp(18), ui.dp(12), ui.dp(14), ui.dp(12)); background = ui.ripple(null, 0f)
            setOnClickListener { onClick() }
        }
        if (icon != null) r.addView(IconView(ui.ctx, icon, ui.accent, ui.dp(24)), LinearLayout.LayoutParams(-2, -2).apply { marginEnd = ui.dp(14) })
        val t = ui.column()
        t.addView(ui.text(name(key, title), 16f, ui.text, ui.medium))
        if (sub != null) t.addView(ui.text(sub, 13.5f, ui.sub).apply { setPaddingRelative(0, ui.dp(4), 0, 0) })
        r.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        if (value != null) r.addView(ui.text(value, 14f, ui.accent, ui.medium).apply { setPaddingRelative(ui.dp(8), 0, ui.dp(4), 0) })
        r.addView(IconView(ui.ctx, "more", ui.sub, ui.dp(20)))
        addView(r); if (key != null) anchors[key] = r
        return r
    }

    protected fun LinearLayout.note(s: CharSequence, color: Int = ui.sub) = addView(ui.text(s, 13.5f, color).apply { setPaddingRelative(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(14)) })

    /** Buttons side by side, sharing the width. */
    protected fun buttons(vararg b: View) = ui.row().apply {
        b.forEachIndexed { i, v -> addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = ui.dp(10) }) }
    }
    protected fun LinearLayout.buttonBar(vararg b: View): LinearLayout = buttons(*b).also { it.setPaddingRelative(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(14)); addView(it) }

    /** A sentence and what can be done about it, as one block. */
    protected fun LinearLayout.action(s: String, vararg b: View) {
        val c = ui.column().apply { setPaddingRelative(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(16)) }
        c.addView(ui.text(s, 15f, ui.text)); c.addView(buttons(*b), top(14)); addView(c)
    }

    protected fun tryField(hint: String = "כאן אפשר לנסות…") {
        body.addView(ui.edit(hint, a.tryText, multi = true).apply {
            background = ui.round(ui.card, 20f); minLines = 1
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { a.tryText = s.toString() }
            })
        }, top(14))
    }

    /** A small colored status line: a dot of meaning, not a card. */
    protected fun status(s: String, ok: Boolean) = ui.row().apply {
        background = ui.round(if (ok) ui.okSoft else ui.warnSoft, 16f); setPaddingRelative(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
        addView(IconView(ui.ctx, if (ok) "done" else "warn", if (ok) ui.ok else ui.warn, ui.dp(18)))
        addView(ui.text(s, 14f, if (ok) ui.ok else ui.warn, ui.medium), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(10) })
    }

    protected fun copy(label: String, text: String) = (a.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
        .setPrimaryClip(android.content.ClipData.newPlainText(label, text))
}

/** A bar that empties toward the side where reading starts. */
@SuppressLint("ViewConstructor")
class PartBar(private val ui: Ui, private val part: Float, private val color: Int) : View(ui.ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), ui.dp(10))
    override fun onDraw(c: Canvas) {
        val r = height / 2f; val w = width.toFloat()
        p.color = ui.field; c.drawRoundRect(0f, 0f, w, height.toFloat(), r, r, p)
        if (part > 0) { p.color = color; c.drawRoundRect(w - maxOf(height.toFloat(), w * part), 0f, w, height.toFloat(), r, r, p) }
    }
}

/** Two keycaps, "א" over "A": the app's sign. */
@SuppressLint("ViewConstructor")
class LogoView(private val ui: Ui, private val size: Int) : View(ui.ctx) {
    private val back = CapDrawable(0xFF149A93.toInt(), size * 0.2f, size * 0.07f)
    private val front = CapDrawable(0xFF2F6BFF.toInt(), size * 0.2f, size * 0.07f)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = Color.WHITE; typeface = ui.black }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((size * 1.12f).toInt(), size)
    override fun onDraw(c: Canvas) {
        val k = (size * 0.66f).toInt()
        c.save(); c.rotate(-9f, k / 2f, k / 2f)
        back.setBounds(size / 20, size / 20, size / 20 + k, size / 20 + k); back.draw(c)
        p.textSize = k * 0.52f; c.drawText("A", size / 20f + k * 0.36f, size / 20f + k * 0.56f, p)
        c.restore()
        val x = width - k; val y = size - k
        // A rim in the page color separates the two keys.
        p.color = ui.bg; val m = size * 0.045f
        c.drawRoundRect(x - m, y - m, width + m, size + m, size * 0.24f, size * 0.24f, p); p.color = Color.WHITE
        front.setBounds(x, y, width, size); front.draw(c)
        p.textSize = k * 0.62f; c.drawText("א", x + k / 2f, y + k * 0.465f - (p.ascent() + p.descent()) / 2, p)
    }
}

/** A category on the home screen: its keycap in front, and the same icon large and faint in the far corner. */
@SuppressLint("ViewConstructor")
class CatTile(private val ui: Ui, private val cat: Cat) : LinearLayout(ui.ctx) {
    init { orientation = VERTICAL; setWillNotDraw(false); clipToOutline = true }
    override fun onDraw(c: Canvas) {
        val s = ui.dp(84f); val x = if (layoutDirection == LAYOUT_DIRECTION_RTL) ui.dp(28f) else width - ui.dp(28f)
        Glyphs.draw(c, cat.icon, x, ui.dp(32f), s, (Ui.blend(cat.color, Color.WHITE, if (ui.night) 0.3f else 0f) and 0xFFFFFF) or (if (ui.night) 0x1A000000 else 0x12000000))
    }
}

class HomeScreen(a: SettingsActivity) : Screen(a, null) {
    private var stage: PreviewStage? = null

    override fun build() {
        header()
        setup()
        whatsNew()
        searchPill()
        hero()
        tryField()
        apps()
        categories()
        stats()
    }

    private fun header() {
        val r = ui.row().apply { setPaddingRelative(ui.dp(4), ui.dp(10), ui.dp(4), ui.dp(4)) }
        val t = ui.column()
        t.addView(ui.text(a.getString(R.string.app_name), 29f, ui.text, ui.black).also { Ui.heading(it) })
        t.addView(ui.text("עברית ואנגלית. הכל נשאר בטלפון שלך", 14f, ui.sub).apply { setPaddingRelative(0, ui.dp(5), 0, 0) })
        r.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        r.addView(LogoView(ui, ui.dp(58)))
        body.addView(r)
    }

    /** Two steps with one button for the one that is next; when all is done, a thin green line. */
    private fun setup() {
        val enabled = a.isEnabledIme(); val selected = a.isSelectedIme()
        if (enabled && selected) {
            val r = ui.row().apply { setPaddingRelative(ui.dp(4), ui.dp(8), 0, 0) }
            r.addView(IconView(ui.ctx, "done", ui.ok, ui.dp(17)))
            r.addView(ui.text("המקלדת פעילה", 14f, ui.ok, ui.medium).apply { setPaddingRelative(ui.dp(7), 0, 0, 0) })
            body.addView(r); anchors["setup"] = r
            return
        }
        val c = ui.card().apply { showDividers = 0; setPaddingRelative(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20)) }
        c.addView(ui.text("עוד רגע אפשר להקליד", 20f, ui.text, ui.bold))
        fun step(n: Int, s: String, done: Boolean, now: Boolean) {
            val r = ui.row().apply { setPaddingRelative(0, ui.dp(16), 0, 0) }
            r.addView(TextView(ui.ctx).apply {
                text = if (done) "✓" else "$n"; setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 16f); // the circle doesn't grow with the text
                 typeface = ui.bold; gravity = Gravity.CENTER; includeFontPadding = false
                setTextColor(if (done) ui.ok else if (now) ui.onAccent else ui.sub)
                background = ui.round(if (done) ui.okSoft else if (now) ui.accent else ui.field, 16f)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)))
            r.addView(ui.text(s, 16f, if (now) ui.text else ui.sub, if (now) ui.bold else ui.regular).apply { if (done) contentDescription = "$s, בוצע" }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(12) })
            c.addView(r)
        }
        step(1, "מדליקים את \"מקלדת שלי\" ברשימה", enabled, !enabled)
        step(2, "בוחרים אותה כמקלדת הפעילה", selected, enabled)
        c.addView(if (!enabled) ui.button("פתיחת הרשימה", Ui.Kind.PRIMARY) { a.openImeList() } else ui.button("בחירת המקלדת", Ui.Kind.PRIMARY) { a.showImePicker() }, top(20))
        body.addView(c, top(16)); anchors["setup"] = c
    }

    private fun whatsNew() {
        val v = a.version()
        if (prefs.sp.getString("seen_version", "") == v) return
        val r = ui.row().apply {
            background = ui.ripple(ui.round(ui.soft, 20f), 20f); setPaddingRelative(ui.dp(16), 0, ui.dp(4), 0); minimumHeight = ui.dp(56)
            setOnClickListener { a.open(Cat.NEW) }
        }
        r.addView(IconView(ui.ctx, "gift", ui.accent, ui.dp(22)))
        r.addView(ui.text("מה חדש בגרסה $v", 15.5f, ui.accent, ui.bold), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(12) })
        r.addView(ui.iconButton("close", "הסתרה", ui.accent, 18f) { a.markNewsSeen(); rebuild() })
        body.addView(r, top(16)); anchors["new"] = r
    }

    private fun searchPill() {
        val r = ui.row().apply {
            background = ui.ripple(ui.round(ui.card, 18f), 18f); setPaddingRelative(ui.dp(16), 0, ui.dp(16), 0); minimumHeight = ui.dp(52)
            setOnClickListener { a.open(Cat.SEARCH) }; contentDescription = "חיפוש הגדרה"
        }
        r.addView(IconView(ui.ctx, "search", ui.sub, ui.dp(20)))
        r.addView(ui.text("חיפוש הגדרה", 15.5f, ui.sub).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(10) })
        body.addView(r, top(16))
    }

    private fun hero() {
        val c = ui.card().apply { showDividers = 0 }
        val s = PreviewStage(ui, a.heroScale(), 16); stage = s
        s.show(prefs, a.theme(), a.photo(), false)
        c.addView(s)
        val strip = ui.row().apply { setPaddingRelative(ui.dp(10), 0, ui.dp(10), 0) }
        val cards = ArrayList<Pair<String, ThemeCard>>()
        val cur = a.themeId()
        // The one in use, then the drawn ones: the strip is a taste, the whole gallery is one tap away.
        for (t in Themes.available(a).sortedBy { if (it.id == cur) 0 else if (it.art != null) 1 else 2 }) {
            val v = ThemeCard(ui, t, t.name, 0.66f) {
                a.pickTheme(t.id); s.show(prefs, a.theme(), a.photo(), true); for ((i, k) in cards) k.isSelected = i == t.id
            }
            v.isSelected = t.id == cur; cards += t.id to v
            strip.addView(v, LinearLayout.LayoutParams(ui.dp(104), -2).apply { marginEnd = ui.dp(4) })
        }
        c.addView(HorizontalScrollView(ui.ctx).apply { isHorizontalScrollBarEnabled = false; addView(strip) })
        c.addView(buttons(ui.button("עיצוב המקלדת", icon = "palette") { a.lookTab = 0; a.open(Cat.LOOK) }, ui.button("ערכה משלי", icon = "wand") { a.open(Cat.STUDIO) })
            .apply { setPaddingRelative(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(16)) })
        body.addView(c, top(14))
    }

    private fun summary(cat: Cat): String = when (cat) {
        Cat.LOOK -> "ערכת ${a.theme().name}"
        Cat.TYPING -> listOfNotNull("החלקה".takeIf { prefs.glide }, "שורת מספרים".takeIf { prefs.numberRow }).joinToString(", ").ifEmpty { "פריסה ומקשים" }
        Cat.WORDS -> if (prefs.incognito) "מצב פרטי דולק" else listOfNotNull("הצעות".takeIf { prefs.suggestions }, "תיקון".takeIf { prefs.autocorrect }).joinToString(" ו").ifEmpty { "כבוי" }
        Cat.FEEL -> when { prefs.vibrate && prefs.sound -> "רטט וצליל"; prefs.vibrate -> "רטט " + FeelScreen.LEVELS.first { it.first == prefs.vibrateLevel.coerceIn(1, 3) }.second; prefs.sound -> "צליל"; else -> "שקט" }
        Cat.FX -> listOfNotNull(Fx.ALL.getOrNull(Fx.resolve(prefs.keyFx, a.theme()))?.name, Buddies.name(prefs.buddy).ifEmpty { null }).joinToString(", ").ifEmpty { "ניצוצות, צלילים וחבר" }
        Cat.BAR -> Toolbar.hidden(prefs.toolbar).size.let { if (it == 0) "כל הכפתורים מוצגים" else if (it == 1) "כפתור אחד מוסתר" else "$it כפתורים מוסתרים" }
        Cat.ACCESS -> if (prefs.easy) "גדול וברור" else listOfNotNull("ניגודיות".takeIf { prefs.contrast }, "מודגש".takeIf { prefs.boldLabels }).joinToString(", ").ifEmpty { "גודל, צבעים ולחיצה" }
        Cat.CLIP -> if (prefs.clipboardHistory) "ההיסטוריה דולקת" else "ההיסטוריה כבויה"
        Cat.AI -> if (prefs.aiEnabled) "מחוברת" else "כבויה"
        Cat.SHORTCUTS -> prefs.shortcuts().size.let { if (it == 0) "טקסטים מוכנים" else if (it == 1) "קיצור אחד" else "$it קיצורים" }
        Cat.BACKUP -> "שמירה ושחזור"
        Cat.HELP -> "מדריך ודוח תקלות"
        Cat.ABOUT -> "גרסה ${a.version()}"
        else -> ""
    }

    /** The way to the small apps ([AppsActivity]). */
    private fun apps() {
        val r = ui.row().apply {
            background = ui.ripple(ui.round(ui.card, 22f), 22f); setPaddingRelative(ui.dp(16), ui.dp(14), ui.dp(14), ui.dp(14))
            setOnClickListener { a.startActivity(AppsActivity.intent(a)) }
        }
        r.addView(CapIcon(ui, "app", 0xFFD9480F.toInt(), ui.dp(46)))
        val t = ui.column()
        t.addView(ui.text("אפליקציות קטנות", 17f, ui.text, ui.bold))
        t.addView(ui.text("כותבים מה רוצים, ומקבלים אפליקציה", 13.5f, ui.sub).apply { setPaddingRelative(0, ui.dp(4), 0, 0) })
        r.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(14) })
        r.addView(IconView(ui.ctx, "more", ui.sub, ui.dp(20)))
        body.addView(r, top(14)); anchors["apps"] = r
    }

    private fun categories() {
        heading("הגדרות")
        val g = CellGrid(ui.ctx, if (a.wide()) 3 else 2, ui.dp(10))
        for (cat in Cat.values()) if (cat.onHome) {
            val t = CatTile(ui, cat).apply {
                background = ui.ripple(ui.round(ui.card, 22f), 22f); setPaddingRelative(ui.dp(16), ui.dp(16), ui.dp(14), ui.dp(16))
                setOnClickListener { a.open(cat) }
            }
            t.addView(CapIcon(ui, cat.icon, cat.color, ui.dp(42)))
            t.addView(ui.text(cat.title, 16f, ui.text, ui.bold).apply { setPaddingRelative(0, ui.dp(12), 0, 0) })
            t.addView(ui.text(summary(cat), 13f, ui.sub).apply { setPaddingRelative(0, ui.dp(4), 0, 0); maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END })
            g.addView(t); anchors["cat_${cat.id}"] = t
        }
        body.addView(g, top(0))
    }

    private fun stats() {
        val st = Stats(prefs)
        if (st.words < 20) return
        heading("עד היום")
        val r = ui.row().apply { background = ui.round(ui.card, 22f); setPaddingRelative(ui.dp(8), ui.dp(18), ui.dp(8), ui.dp(18)) }
        for ((n, l) in listOf(st.words to "מילים", st.savedKeys to "הקשות נחסכו", st.autocorrects to "תיקונים", st.glides to "בהחלקה")) {
            val b = ui.column().apply { setPadding(ui.dp(3), 0, ui.dp(3), 0) }
            b.addView(ui.text("%,d".format(n), 21f, ui.text, ui.black).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER })
            b.addView(ui.text(l, 12.5f, ui.sub).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER; setPaddingRelative(0, ui.dp(5), 0, 0) })
            r.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
        body.addView(r, top(0)); anchors["stats"] = r
    }
}

class SearchScreen(a: SettingsActivity) : Screen(a, Cat.SEARCH) {
    private lateinit var field: EditText
    private lateinit var list: LinearLayout
    override fun returned() {}
    override fun pinnedBar(): View {
        field = ui.edit("למשל: רטט, גודל, צילום מסך", a.query).apply {
            background = ui.round(ui.card, 18f)
            inputType = android.text.InputType.TYPE_CLASS_TEXT; imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { a.query = s.toString(); results() }
            })
            setOnEditorActionListener { _, _, _ -> SettingsIndex.search(a.query).firstOrNull()?.let { a.goTo(it) }; true }
        }
        return field
    }
    override fun build() {
        list = ui.column(); body.addView(list); results()
        field.post { if (field.isAttachedToWindow && a.query.isEmpty()) { field.requestFocus(); (a.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(field, 0) } }
    }
    private fun results() {
        list.removeAllViews()
        val q = a.query.trim()
        val found = if (q.isEmpty()) POPULAR.map { k -> SettingsIndex.ALL.first { it.key == k } } else SettingsIndex.search(q)
        if (q.isEmpty()) list.addView(ui.text("מחפשים הרבה", 14.5f, ui.sub, ui.bold).apply { setPaddingRelative(ui.dp(4), ui.dp(8), 0, ui.dp(10)) })
        if (found.isEmpty()) {
            list.addView(ui.text("לא נמצא \"$q\". אפשר לנסות מילה אחרת, כמו \"צבע\" או \"תיקון\"", 15f, ui.sub).apply { setPaddingRelative(ui.dp(4), ui.dp(16), ui.dp(4), 0) }); return
        }
        val c = ui.card()
        for (e in found) {
            val r = ui.row().apply { minimumHeight = ui.dp(64); setPaddingRelative(ui.dp(16), ui.dp(10), ui.dp(14), ui.dp(10)); background = ui.ripple(null, 0f); setOnClickListener { a.goTo(e) } }
            r.addView(CapIcon(ui, e.cat.icon, e.cat.color, ui.dp(36)))
            val t = ui.column()
            t.addView(ui.text(e.title, 16f, ui.text, ui.medium)); t.addView(ui.text(e.cat.title, 13f, ui.sub).apply { setPaddingRelative(0, ui.dp(3), 0, 0) })
            r.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(14) })
            r.addView(IconView(ui.ctx, "more", ui.sub, ui.dp(20)))
            c.addView(r)
        }
        list.addView(c)
    }
    companion object { val POPULAR = listOf("theme", "height", "number_row", "vibrate", "autocorrect", "clip_shots", "ai_key") }
}

class TypingScreen(a: SettingsActivity) : Screen(a, Cat.TYPING) {
    override fun build() {
        val stage = PreviewStage(ui, a.previewScale(), 14)
        fun show() = stage.show(prefs, a.theme(), a.photo(), false)
        show()
        body.addView(ui.card().apply {
            showDividers = 0; addView(stage)
            toggle("number_row", "1-0 תמיד מעל האותיות", prefs.numberRow) { prefs.numberRow = it; show() }
            segment("delete_pos", null, listOf(true to "בשורה העליונה", false to "בשורה השלישית"), prefs.deleteTop) { prefs.deleteTop = it; show() }
        }, top(0))
        section("החלקה", null) {
            toggle("glide", "כותבים מילה בלי להרים את האצבע", prefs.glide) { prefs.glide = it }
            toggle("trail", null, prefs.glideTrail) { prefs.glideTrail = it }
            toggle("space_swipe", "כבוי: ההחלקה מזיזה את הסמן", prefs.spaceSwipeLang) { prefs.spaceSwipeLang = it }
        }
        section("עזרה בכתיבה", null) {
            toggle("double_space", null, prefs.doubleSpacePeriod) { prefs.doubleSpacePeriod = it }
            toggle("auto_cap", "באנגלית", prefs.autoCap) { prefs.autoCap = it }
            toggle("aim", "לומדת לאן האצבע נוחתת בכל מקש. נשמרים מספרים בלבד, כיבוי מוחק אותם", prefs.learnAim) { prefs.learnAim = it; if (!it) TouchModels.forget(a) }
            segment("long_press", null, LONG_PRESS, prefs.longPressMs) { prefs.longPressMs = it }
        }
        tryField()
    }
}

class WordsScreen(a: SettingsActivity) : Screen(a, Cat.WORDS) {
    override fun build() {
        card {
            toggle("suggestions", "שלוש הצעות מעל המקלדת", prefs.suggestions) { prefs.suggestions = it }
            toggle("autocorrect", "ברווח. מחיקה מיד אחריו מבטלת את התיקון", prefs.autocorrect) { prefs.autocorrect = it }
            toggle("wrong_lang", "התחלתם בשפה הלא נכונה? המילה הנכונה מוצעת מעל המקלדת", prefs.wrongLang) { prefs.wrongLang = it }
            toggle("learn", "מציע גם את המילה הבאה לפי ההרגלים שלך", prefs.learnWords) { prefs.learnWords = it }
            toggle("dict", "62,000 מילים בעברית, 40,000 באנגלית", prefs.builtinDict) { prefs.builtinDict = it }
        }
        card { toggle("incognito", "בלי ללמוד מילים ובלי לשמור העתקות", prefs.incognito) { prefs.incognito = it } }
        body.addView(ui.text("הכל קורה בטלפון, בלי אינטרנט", 13.5f, ui.sub).apply { setPaddingRelative(ui.dp(4), ui.dp(12), 0, 0) })
        tryField()
    }
}

/** Which buttons the toolbar has, and in what order. */
class BarScreen(a: SettingsActivity) : Screen(a, Cat.BAR) {
    private lateinit var bar: TopBar

    override fun pinned(): View {
        bar = TopBar(ui.ctx).apply {
            theme = a.theme().copy(art = null); animations = false; layoutDirection = View.LAYOUT_DIRECTION_LTR
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, ui.dp(16f))
            }
            clipToOutline = true
        }
        show()
        return android.widget.FrameLayout(ui.ctx).apply { addView(bar); setPadding(a.sidePad(), ui.dp(4), a.sidePad(), ui.dp(4)) }
    }
    private fun show() { bar.big = prefs.bigStrip; bar.setItems((Toolbar.shown(prefs.toolbar) + "hide").asReversed().map { BarItem(icon = it, style = BarStyle.ICON) }) }

    override fun build() {
        val shown = Toolbar.shown(prefs.toolbar)
        fun save(l: List<String>, focus: String, say: String) {
            prefs.toolbar = Toolbar.save(l); show(); rebuild()
            // The row was built again somewhere else: a screen reader stays on it and hears where it is now.
            body.findViewWithTag<View>(focus)?.let { it.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null) }
            body.announceForAccessibility(say)
        }
        body.addView(ui.text("הראשון ברשימה הוא הימני ביותר בסרגל. מה שמסתירים עובר לכפתור הכלים", 13.5f, ui.sub).apply { setPaddingRelative(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(10)) })
        val c = card {
            for (id in shown + Toolbar.hidden(prefs.toolbar)) {
                val i = shown.indexOf(id); val on = i >= 0; val name = Toolbar.name(id)
                val r = ui.row().apply { minimumHeight = ui.dp(60); setPaddingRelative(ui.dp(18), ui.dp(6), ui.dp(14), ui.dp(6)); tag = id }
                r.addView(IconView(ui.ctx, id, if (on) ui.accent else ui.sub, ui.dp(24)), LinearLayout.LayoutParams(-2, -2).apply { marginEnd = ui.dp(12) })
                r.addView(ui.text(name, 15.5f, if (on) ui.text else ui.sub, ui.medium), LinearLayout.LayoutParams(0, -2, 1f))
                fun move(to: Int, icon: String, label: String) {
                    val can = on && to in shown.indices
                    r.addView(ui.iconButton(icon, "$name: $label", if (can) ui.text else ui.sub) {
                        save(shown.toMutableList().also { it.removeAt(i); it.add(to, id) }, id, "$name, מקום ${to + 1}")
                    }.apply { if (!can) { isEnabled = false; alpha = 0.3f } })
                }
                move(i - 1, "up", "להזיז למעלה"); move(i + 1, "hide", "להזיז למטה")
                val sw = ToggleView(ui).apply { set(on, false) }
                r.addView(android.widget.FrameLayout(ui.ctx).apply {
                    addView(sw, android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)); setPaddingRelative(ui.dp(4), 0, 0, 0)
                    contentDescription = if (id == Toolbar.FIXED) "$name, תמיד מוצג" else name; Ui.asChoice(this, "android.widget.Switch") { sw.on }
                    if (id == Toolbar.FIXED) alpha = 0.45f
                    setOnClickListener {
                        if (id == Toolbar.FIXED) a.toast("הכפתור הזה תמיד מוצג: בו נמצא כל מה שמסתירים")
                        else save(if (on) shown - id else shown + id, id, if (on) "$name הוסתר" else "$name מוצג")
                    }
                }, LinearLayout.LayoutParams(-2, ui.dp(48)))
                addView(r)
            }
        }
        anchors["toolbar"] = c
        if (prefs.toolbar.isNotEmpty()) body.addView(ui.button("חזרה לסדר הרגיל", icon = "undo") { prefs.toolbar = ""; show(); rebuild(top = true) }, top(14))
        card { toggle("mic_strip", "מופיע כשלא באמצע מילה", prefs.micStrip) { prefs.micStrip = it } }
        tryField()
    }
}

/** Everything that makes the keyboard easier to see and to press, in one place. */
class AccessScreen(a: SettingsActivity) : Screen(a, Cat.ACCESS) {
    private lateinit var stage: PreviewStage
    override fun pinned(): View { stage = PreviewStage(ui, a.previewScale(), 10); show(); return stage }
    private fun show() = stage.show(prefs, a.theme(), a.photo(), false)
    private val HEIGHTS = listOf(90 to "נמוך", 100 to "רגיל", 110 to "גבוה", 120 to "גבוה מאוד")

    override fun build() {
        card {
            toggle("easy", "אותיות ענקיות, צבעים חדים ומקשים גבוהים בלחיצה אחת. כיבוי מחזיר את מה שהיה", prefs.easy) { prefs.easy = it; show(); rebuild() }
        }
        section("לראות טוב יותר", null) {
            segment(null, null, LABEL_SIZES, prefs.labelSizePct, "גודל האותיות") { prefs.labelSizePct = it; show() }
            toggle("bold", "חוץ מכתב רש\"י וסת\"ם", prefs.boldLabels) { prefs.boldLabels = it; show() }
            toggle("contrast", "שחור ולבן עם מסגרת לכל מקש, בכל ערכה", prefs.contrast) { prefs.contrast = it; show() }
            toggle("big_strip", "גם הכפתורים והלוחות שנפתחים", prefs.bigStrip) { prefs.bigStrip = it; show() }
            toggle(null, "האות קופצת מעל האצבע", prefs.popupPreview, SettingsIndex.title("popup")) { prefs.popupPreview = it }
            toggle(null, "כיבוי משאיר מקשים נקיים יותר", prefs.keyHints, SettingsIndex.title("hints")) { prefs.keyHints = it; show() }
        }
        section("ללחוץ בנוחות", null) {
            segment(null, "מקשים גבוהים קל יותר לפגוע בהם", HEIGHTS, HEIGHTS.minByOrNull { kotlin.math.abs(it.first - prefs.heightPercent) }!!.first, SettingsIndex.title("height")) { prefs.heightPercent = it; show() }
            segment(null, "למי שהאצבע נשארת על המקש: לבחור ארוך", LONG_PRESS, prefs.longPressMs, SettingsIndex.title("long_press")) { prefs.longPressMs = it }
            toggle(null, null, prefs.vibrate, SettingsIndex.title("vibrate")) { prefs.vibrate = it }
            toggle(null, null, prefs.sound, SettingsIndex.title("sound")) { prefs.sound = it }
            toggle(null, "כיבוי עוצר את כל התנועות", prefs.animations, SettingsIndex.title("animations")) { prefs.animations = it }
        }
        section("קורא מסך (TalkBack)", null) { note("מניחים אצבע על המקלדת ומזיזים: כל מקש מוקרא. מרימים את האצבע כדי להקליד אותו.") }
        tryField()
    }
}

class FeelScreen(a: SettingsActivity) : Screen(a, Cat.FEEL) {
    private var player: KeySound? = null
    override fun build() {
        lateinit var level: View; lateinit var volume: View
        fun dim(v: View, on: Boolean) { v.alpha = if (on) 1f else 0.45f }
        section("רטט", null) {
            toggle("vibrate", null, prefs.vibrate) { prefs.vibrate = it; dim(level, it); if (it) buzz() }
            segment("vibrate_level", null, LEVELS, prefs.vibrateLevel) { prefs.vibrateLevel = it; if (prefs.vibrate) buzz() }
            level = anchors["vibrate_level"]!!; dim(level, prefs.vibrate)
        }
        section("צליל", null) {
            toggle("sound", "עובד גם כשצלילי המגע של הטלפון כבויים", prefs.sound) { prefs.sound = it; dim(volume, it); if (it) click() }
            slider("volume", "%d%%", 0, 100, prefs.soundVolume, 5, {}) { prefs.soundVolume = it; click() }
            volume = anchors["volume"]!!; dim(volume, prefs.sound)
        }
        card { link(null, "סוגי צלילים, תחושת הרטט, ניצוצות בלחיצה וחבר למקלדת", "אפקטים וצלילים", "burst") { a.open(Cat.FX) } }
        section("הקלדה קולית", null, "voice") {
            val granted = a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val v = VoiceInput(a, object : VoiceInput.Callback {
                override fun onPartial(text: String) {}; override fun onFinal(text: String) {}
                override fun onVoiceError(msg: String) {}; override fun onVoiceEnd() {}
            })
            val b = block(null, "לוחצים על המיקרופון בסרגל העליון ומדברים, והמילים נכתבות ישר בשיחה. אין האזנה ברקע.", "מיקרופון")
            b.addView(status(if (granted) "המיקרופון מאושר" else "צריך לאשר את המיקרופון", granted), top(12))
            if (!granted) b.addView(ui.button("אישור מיקרופון", Ui.Kind.PRIMARY, "mic") { a.requestMic() }, top(12))
            note(if (v.onDevice && prefs.voiceOnline.isEmpty()) "הזיהוי נעשה בטלפון כשהוא תומך בשפה. אחרת ההקלטה עוברת לשירות הדיבור של הטלפון, דרך האינטרנט."
                else "ההקלטה עוברת לשירות הדיבור של הטלפון (בדרך כלל של Google), שעשוי להשתמש באינטרנט.")
        }
        card {
            toggle("voice_long", "ההקלטה נעצרת לבד כשיש שקט, או בלחיצה על \"עצירה\"", prefs.voiceLong) { prefs.voiceLong = it }
            toggle("voice_marks", "אומרים \"פסיק\", \"סימן שאלה\" או \"שורה חדשה\", והסימן נכתב", prefs.voiceMarks) { prefs.voiceMarks = it }
        }
    }

    /** A taste of the chosen strength (the same effects the keyboard plays). */
    private fun buzz() {
        val v = a.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        try { KeyVibe.play(v, KeyVibe.effects(v, prefs.vibrateFeel, prefs.vibrateLevel)[0], false) } catch (_: Exception) { }
    }

    private fun click() {
        val fresh = player == null
        val ks = player ?: try { KeySound(a) } catch (_: Exception) { return }
        player = ks; ks.use(prefs.soundPack)
        // A new player needs a moment to load its sounds.
        Handler(a.mainLooper).postDelayed({ if (player === ks) ks.play(0, prefs.soundVolume / 100f) }, if (fresh) 350 else 0)
    }
    override fun onLeave() { player?.release(); player = null }

    companion object { val LEVELS = listOf(1 to "עדין", 2 to "בינוני", 3 to "חזק") }
}

class ClipScreen(a: SettingsActivity) : Screen(a, Cat.CLIP) {
    override fun build() {
        card {
            toggle("clip_history", "עד 20 העתקות, רק בטלפון. לא משדות סיסמה", prefs.clipboardHistory) { prefs.clipboardHistory = it }
            toggle("clip_shots", "הצילומים האחרונים מחכים במקלדת. שום תמונה לא נשלחת לפני שבוחרים אותה. צריך לאשר גישה לתמונות.",
                prefs.clipScreenshots && Screenshots.hasPermission(a)) { on ->
                when {
                    !on -> prefs.clipScreenshots = false
                    Screenshots.hasPermission(a) -> prefs.clipScreenshots = true
                    else -> { set(false); a.requestPhotos() } // on only once access is given
                }
            }
        }
        val all = ClipHistory(prefs).all(); val n = all.size; val pinned = all.count { it.pinned }
        fun clear() { ClipHistory(prefs).clear(); a.toast("ההיסטוריה נוקתה"); rebuild() }
        section("ניקוי", null, "clip_clear") {
            action(if (n == 0) "ההיסטוריה ריקה" else if (n == 1) "העתקה אחת שמורה" else "$n העתקות שמורות", ui.button(SettingsIndex.title("clip_clear"), Ui.Kind.DANGER, "trash") {
                // What was pinned was meant to stay: ask before it goes too.
                if (pinned == 0) clear() else Sheet(ui, "למחוק גם את הנעוצות?", if (pinned == 1) "העתקה אחת נעוצה, והיא תימחק עם השאר." else "$pinned העתקות נעוצות, והן יימחקו עם השאר.")
                    .button("מחיקת הכל", Ui.Kind.DANGER) { clear(); true }.button("ביטול").show()
            }.apply { isEnabled = n > 0 })
        }
    }
}

class AiScreen(a: SettingsActivity) : Screen(a, Cat.AI) {
    /** Test hook: a fake server address. */
    internal var prepareClient: (AiClient) -> Unit = {}

    override fun returned() { showCredit() } // no rebuild: a half-typed key must not vanish when the user goes to copy the rest

    // ---- how much of the credit is left ----

    private val credit = Credit(prefs.sp)
    private var creditBox: LinearLayout? = null

    private fun showCredit() {
        val b = creditBox ?: return; b.removeAllViews()
        if (!credit.on) {
            b.action("כמה נשאר מהקרדיט של Claude, אחרי כל בקשה. כותבים פעם אחת כמה יש עכשיו, והמקלדת מורידה את מה שהיא משתמשת.", ui.button("הפעלת המד", Ui.Kind.PRIMARY, "gauge") { askCredit() })
            return
        }
        val c = ui.column().apply { setPaddingRelative(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(14)) }
        c.addView(ui.text(credit.title(), 22f, if (credit.low) ui.warn else ui.text, ui.bold))
        c.addView(PartBar(ui, credit.part, if (credit.low) ui.warn else ui.accent), top(12))
        c.addView(ui.text(credit.todayLine(), 14.5f, ui.text), top(12))
        if (credit.monthly > 0) c.addView(ui.text("כל חודש, ביום ${credit.day}: ${Credit.dollars(credit.monthly)}. מה שלא נוצל לא עובר הלאה", 13.5f, ui.sub), top(4))
        if (credit.uncounted > 0) c.addView(ui.text("לא נספרו ${credit.uncounted} בקשות, למודל שהמחיר שלו לא ידוע למקלדת", 13.5f, ui.warn), top(4))
        if (prefs.aiProvider != AiProvider.CLAUDE) c.addView(ui.text("עכשיו נבחר ספק אחר. המד סופר רק את Claude", 13.5f, ui.warn), top(4))
        b.addView(c)
        b.buttonBar(ui.button("עדכון", Ui.Kind.PRIMARY) { askCredit() }, ui.button("היתרה באתר") {
            try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Credit.BALANCE_PAGE))) } catch (_: Exception) { a.toast("אין דפדפן בטלפון") }
        })
        b.note("זה אומדן: Claude לא נותן למקלדת לקרוא את היתרה, ולכן היא סופרת בעצמה לפי המחירון. שימוש באותו קרדיט מחוץ למקלדת לא נספר. אם יש הבדל מהאתר, לוחצים \"עדכון\" וכותבים מה שכתוב שם.")
    }

    private fun askCredit() {
        fun field(hint: String, value: String) = ui.edit(hint, value).apply { inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL }
        fun plain(n: Long) = Credit.dollars(n).drop(1).removeSuffix(".00")
        val now = field("למשל 200", if (credit.on) plain(credit.left) else ""); val month = field("ריק = לא מתחדש", if (credit.monthly > 0) plain(credit.monthly) else ""); val day = field("מ-1 עד 31", if (credit.day > 0) "${credit.day}" else "")
        fun label(s: String) = ui.text(s, 15f, ui.text, ui.medium)
        val s = Sheet(ui, "מד קרדיט", "הסכום המדויק כתוב באתר של Claude, בדף החיוב.").add(label("כמה דולר נשארו עכשיו?"), 16).add(now, 8)
            .add(label("כמה דולר מתקבלים כל חודש?"), 16).add(month, 8).add(label("באיזה יום בחודש?"), 16).add(day, 8)
        if (credit.on) s.add(ui.button("כיבוי המד", Ui.Kind.DANGER) { credit.off(); showCredit(); s.dismiss() }, 16)
        s.button("שמירה", Ui.Kind.PRIMARY) {
            val n = Credit.amount(now.text.toString()); val m = month.text.toString().trim(); val mm = if (m.isEmpty()) 0L else Credit.amount(m); val d = day.text.toString().trim().toIntOrNull() ?: 0
            if (n == null || n == 0L) { a.toast("צריך לכתוב כמה דולר נשארו"); return@button false }
            if (mm == null || mm > 0 && d !in 1..31) { a.toast("כדי לחדש כל חודש צריך סכום, ויום מ-1 עד 31"); return@button false }
            credit.set(n, mm, d); showCredit(); true
        }.button("ביטול").show()
    }

    override fun build() {
        val secure = a.secure
        val provider = prefs.aiProvider
        val hasKey = secure.has(SecureStore.keyName(provider))
        card {
            toggle("ai_on", if (hasKey) "שכתוב, תשובות, ניקוד ותרגום" else "קודם שומרים מפתח, כאן למטה", prefs.aiEnabled) { on ->
                if (on && !secure.has(SecureStore.keyName(prefs.aiProvider))) { a.toast("קודם שומרים מפתח API"); set(false); return@toggle }
                prefs.aiEnabled = on
            }
        }
        body.addView(ui.text("נשלח רק כשלוחצים על פעולה, או בתרגום חי שהדלקת. \"שאל AI\" שולח גם מה שכתבת ושלחת באותה שיחה. בשדות סיסמה תמיד כבוי.", 13.5f, ui.sub).apply { setPaddingRelative(ui.dp(4), ui.dp(12), ui.dp(4), 0) })

        section("חיבור", null) {
            segment("ai_provider", when (provider) {
                AiProvider.CLAUDE -> "בתשלום לפי שימוש, או עם קרדיט ממנוי Max"
                AiProvider.GEMINI -> "יש מפתח חינמי, עם מגבלות. בחינם, Google רשאית להשתמש בטקסט לשיפור המוצרים שלה"
                else -> "יש מפתח חינמי, עם מגבלות" },
                listOf(AiProvider.CLAUDE to "Claude", AiProvider.GEMINI to "Gemini", AiProvider.OPENAI to "Groq / OpenAI"), provider) {
                prefs.aiProvider = it
                if (!secure.has(SecureStore.keyName(it))) { // no key for this provider yet
                    if (prefs.aiEnabled) a.toast("הבינה המלאכותית כבתה: אין עדיין מפתח לספק הזה")
                    prefs.aiEnabled = false
                }
                rebuild()
            }
            val b = block("ai_key", if (hasKey) null else "נשמר מוצפן, רק בטלפון")
            if (hasKey) b.addView(status("המפתח שמור ומוצפן", true), top(12))
            val key = ui.edit(if (hasKey) "מפתח חדש, להחלפה" else "להדביק כאן את המפתח", "", password = true)
            b.addView(key, top(12))
            val save = ui.button("שמירת מפתח", if (hasKey) Ui.Kind.SOFT else Ui.Kind.PRIMARY, "key") {
                val k = AiProvider.cleanKey(key.text.toString())
                if (k.length < 10) { a.toast("המפתח קצר מדי"); return@button }
                // The phone's key store can fail (rare); say so instead of crashing, and never log the key.
                // A key pasted under the wrong provider would be sent to the wrong company: file it where it belongs.
                val owner = AiProvider.ofKey(k) ?: prefs.aiProvider
                if (owner == AiProvider.CLAUDE && !k.startsWith("sk-ant-")) { a.toast("זה לא מפתח של Claude. מפתח של Claude מתחיל ב-sk-ant"); return@button }
                try { secure.put(SecureStore.keyName(owner), k) } catch (_: Exception) { a.toast("הטלפון לא הצליח להצפין את המפתח. נסה שוב"); return@button }
                key.setText("")
                val moved = owner != prefs.aiProvider
                prefs.aiProvider = owner
                a.toast(if (moved) "זה מפתח של ${AiProvider.displayName(owner)}. נשמר מוצפן, והספק הוחלף" else "המפתח נשמר מוצפן"); rebuild()
                if (!prefs.aiEnabled) offerToTurnOn()
            }
            val second = if (hasKey) ui.button("מחיקה", Ui.Kind.DANGER) { secure.remove(SecureStore.keyName(prefs.aiProvider)); prefs.aiEnabled = false; rebuild() }
            else ui.button("איפה משיגים?") {
                try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(when (provider) {
                    AiProvider.CLAUDE -> "https://platform.claude.com/settings/keys"; AiProvider.GEMINI -> "https://aistudio.google.com/apikey"; else -> "https://console.groq.com/keys"
                }))) } catch (_: Exception) { a.toast("אין דפדפן בטלפון") }
            }
            b.addView(buttons(save, second), top(12))
            link("ai_test", "שולח הודעה קצרה אחת") {
                a.commitFields() // the edited model / address first
                if (!hasKey) { a.toast("קודם שומרים מפתח API"); return@link }
                if (!prefs.aiEnabled) { a.toast("קודם מדליקים את הבינה המלאכותית"); return@link }
                test()
            }
        }
        section(SettingsIndex.title("credit"), null, "credit") { creditBox = this; showCredit() }
        section(SettingsIndex.title("ai_model"), null, "ai_model") {
            if (provider == AiProvider.OPENAI) saved(block(null, null, "כתובת השרת"), "https://api.groq.com/openai/v1", prefs.openaiBaseUrl) { prefs.openaiBaseUrl = it }
            val good = AiModels.of(provider, prefs.openaiBaseUrl)
            for ((i, m) in good.withIndex()) addView(modelRow(m.name, m.note, m.id == model, i == 0) { a.commitFields(); model = m.id; rebuild() })
            if (good.none { it.id == model }) addView(modelRow(model, "המודל שבחרת", true, false) {})
            val b = block(null, "אפשר גם להקליד שם", "מודל אחר")
            saved(b, good.firstOrNull()?.id ?: "model", if (good.any { it.id == model }) "" else model) { model = it; body.post { if (!a.isDestroyed) rebuild() } }
            if (hasKey) b.addView(ui.button("כל המודלים של הספק", icon = "list") { pickModel { model = it; rebuild() } }, top(12))
        }
        section("תמונות כמו צילום", null) {
            val has = secure.has(SecureStore.keyName(AiProvider.GEMINI))
            toggle("photo_ai", "Google יוצרת אותן, בתשלום מהחשבון שלך שם: בערך 3-4 סנט לתמונה (מחירון דצמבר 2026). Claude ו-Groq יודעים רק לכתוב ולצייר איורים", prefs.photoAi) { on ->
                if (on && !secure.has(SecureStore.keyName(AiProvider.GEMINI))) { a.toast("קודם שומרים כאן מפתח של Google"); set(false); return@toggle }
                prefs.photoAi = on
            }
            if (!has || prefs.photoAi) {
                val b = block(null, if (has) "מפתח Google שמור ומוצפן" else "נשמר מוצפן, רק בטלפון. הספק של הטקסט לא משתנה", "מפתח של Google לתמונות")
                val k = ui.edit(if (has) "מפתח חדש, להחלפה" else "להדביק כאן את המפתח", "", password = true); b.addView(k, top(12))
                b.addView(buttons(ui.button("שמירה", Ui.Kind.SOFT, "key") {
                    val key = AiProvider.cleanKey(k.text.toString())
                    if (AiProvider.ofKey(key) != AiProvider.GEMINI) { a.toast("זה לא מפתח של Google"); return@button }
                    try { secure.put(SecureStore.keyName(AiProvider.GEMINI), key) } catch (_: Exception) { a.toast("הטלפון לא הצליח להצפין את המפתח. נסה שוב"); return@button }
                    k.setText(""); a.toast("המפתח נשמר מוצפן"); rebuild()
                }, ui.button("איפה משיגים?") {
                    try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"))) } catch (_: Exception) { a.toast("אין דפדפן בטלפון") }
                }), top(12))
            }
        }
        section("ניסוח ותרגום", null) {
            segment("answer_lang", "הסברים, סיכומים ותשובות לשאלות. מה שנכתב לאחרים נשאר בשפה שלו", listOf("he" to "עברית", "en" to "אנגלית"), prefs.answerLang) { prefs.answerLang = it }
            val st = ui.edit("למשל: קצר וישיר, בלי אימוג'ים", prefs.styleProfile, multi = true)
            st.setOnFocusChangeListener { _, f -> if (!f) prefs.styleProfile = st.text.toString() }
            block("style", "מצורף לבקשות שכתוב").addView(st, top(12))
            link(null, "מה לעשות עם הטקסט, במילים שלכם", "הכפתורים שלי") { a.open(Cat.MINE) }
            segment("translate", "לאיזו שפה לתרגם תוך כדי כתיבה", listOf("en" to "אנגלית", "he" to "עברית"), prefs.translateTarget) { prefs.translateTarget = it }
        }
    }

    /** A saved key does nothing until the AI is on, and turning it on is the user's own choice: ask right away. */
    private fun offerToTurnOn() {
        Sheet(ui, "להדליק את הבינה המלאכותית?", "הטקסט יישלח אל ${AiProvider.displayName(prefs.aiProvider)} רק כשלוחצים על פעולה, או בתרגום חי. עכשיו תישלח הודעת בדיקה קצרה אחת.")
            .button("הדלקה ובדיקה", Ui.Kind.PRIMARY) { prefs.aiEnabled = true; rebuild(); test(); true }.button("לא עכשיו").show()
    }

    /** One short request, to see that the key and the model work. */
    private fun test() {
        a.toast("בודק…")
        val c = AiClient(prefs, a.secure).also(prepareClient); val asked = prefs.aiProvider
        c.run("Reply with the single word OK.", "ping", { true }) { res, err ->
            if (!a.isDestroyed) showCredit()
            val notice = c.takeNotice() // the model was gone and another one was chosen
            a.toast(when {
                notice != null -> "החיבור עובד ✓ $notice"
                res != null -> "החיבור עובד ✓ (${AiProvider.displayName(asked)})"
                else -> "לא עובד: ${err ?: "שגיאה לא ידועה"}" + if (asked == AiProvider.GEMINI && err?.contains("המפתח") == true) ". מפתח חדש מתחיל לעבוד אחרי דקה בערך" else ""
            })
            if (notice != null && !a.isDestroyed && !a.isFinishing) rebuild()
        }
    }

    private fun modelRow(name: String, note: String, on: Boolean, best: Boolean, pick: () -> Unit) = ui.row().apply {
        minimumHeight = ui.dp(66); background = ui.ripple(null, 0f)
        setPaddingRelative(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12))
        val c = ui.column(); val t = ui.row()
        t.addView(ui.text(name, 16f, if (on) ui.accent else ui.text, ui.bold))
        if (best) t.addView(ui.text("מומלץ", 12f, ui.accent, ui.bold).apply { background = ui.round(ui.soft, 9f); setPaddingRelative(ui.dp(8), ui.dp(2), ui.dp(8), ui.dp(2)) },
            LinearLayout.LayoutParams(-2, -2).apply { marginStart = ui.dp(8) })
        c.addView(t); c.addView(ui.text(note, 13.5f, ui.sub), top(2))
        addView(c, LinearLayout.LayoutParams(0, -2, 1f))
        if (on) addView(IconView(ui.ctx, "done", ui.accent, ui.dp(22)))
        contentDescription = "$name. $note"
        Ui.asRadio(this) { on }
        setOnClickListener { if (!on) pick() }
    }

    /** The chosen model of the current provider. */
    private var model: String
        get() = when (prefs.aiProvider) { AiProvider.CLAUDE -> prefs.claudeModel; AiProvider.GEMINI -> prefs.geminiModel; else -> prefs.openaiModel }
        set(v) = when (prefs.aiProvider) { AiProvider.CLAUDE -> prefs.claudeModel = v; AiProvider.GEMINI -> prefs.geminiModel = v; else -> prefs.openaiModel = v }

    /** A Latin-text field that is saved when it loses focus. */
    private fun saved(b: LinearLayout, hint: String, value: String, save: (String) -> Unit) {
        val e = ui.edit(hint, value).apply { textDirection = View.TEXT_DIRECTION_LTR; textAlignment = View.TEXT_ALIGNMENT_VIEW_END }
        e.setOnFocusChangeListener { _, f -> if (!f && e.text.isNotBlank()) save(e.text.toString().trim()) }
        b.addView(e, top(10))
    }

    /** Fetches the provider's model list (one request, only on this tap) and lets the user pick. */
    private fun pickModel(onPick: (String) -> Unit) {
        a.commitFields()
        a.toast("טוען את רשימת המודלים…")
        AiClient(prefs, a.secure).listModels { list, err ->
            if (a.isDestroyed || a.isFinishing) return@listModels
            if (list.isNullOrEmpty()) { a.toast(err ?: "לא נמצאו מודלים"); return@listModels }
            val s = Sheet(ui, "בחירת מודל")
            val now = model
            val c = ui.column()
            // The recommended ones that this key can use come first.
            val good = AiModels.of(prefs.aiProvider, prefs.openaiBaseUrl).map { it.id }
            for (m in good.filter { it in list } + (list - good.toSet())) c.addView(ui.text(if (m in good) "★ $m" else m, 15.5f, if (m == now) ui.accent else ui.text, if (m == now) ui.bold else ui.regular).apply {
                minHeight = ui.dp(48); gravity = Gravity.CENTER_VERTICAL; background = ui.ripple(null, 12f); setPaddingRelative(ui.dp(8), ui.dp(10), ui.dp(8), ui.dp(10)); textDirection = View.TEXT_DIRECTION_LTR
                setOnClickListener { s.dismiss(); onPick(m); a.toast("נבחר: $m") }
            })
            s.add(c).button("ביטול").show()
        }
    }
}

class ShortcutsScreen(a: SettingsActivity) : Screen(a, Cat.SHORTCUTS) {
    override fun build() {
        section(SettingsIndex.title("shortcuts"), "כותבים קיצור ורווח, והוא נפתח לטקסט המלא", "shortcuts") {
            val m = prefs.shortcuts()
            if (m.isEmpty()) note("אין עדיין קיצורים. למשל: \"כת\" יכול לפתוח את הכתובת המלאה שלך.")
            for ((k, v) in m) {
                val r = ui.row().apply { minimumHeight = ui.dp(60); setPaddingRelative(ui.dp(18), 0, ui.dp(6), 0); background = ui.ripple(null, 0f); setOnClickListener { edit(k, v) } }
                r.addView(ui.text(k, 15f, ui.accent, ui.bold).apply { background = ui.round(ui.soft, 10f); setPaddingRelative(ui.dp(10), ui.dp(7), ui.dp(10), ui.dp(7)); maxWidth = ui.dp(120) })
                r.addView(ui.text(v.replace('\n', ' '), 15f, ui.text).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(12) })
                r.addView(ui.iconButton("close", "מחיקת הקיצור $k", ui.sub, 18f) { prefs.saveShortcuts(prefs.shortcuts() - k); rebuild() })
                addView(r)
            }
            buttonBar(ui.button("קיצור חדש", Ui.Kind.PRIMARY, "plus") { edit(null, null) })
        }
        val n = UserDictionary(Backup.dictFile(a)).size()
        section(SettingsIndex.title("learned"), null, "learned") {
            if (n == 0) { note("עוד אין. מילים שכותבים כמה פעמים יופיעו בהצעות.", ui.text); return@section }
            val r = ui.row().apply { setPaddingRelative(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(16)) }
            r.addView(ui.text("%,d".format(n), 27f, ui.text, ui.black))
            r.addView(ui.text("לחיצה ארוכה על הצעה מוחקת מילה אחת", 13.5f, ui.sub), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(14) })
            addView(r)
            buttonBar(ui.button("מחיקת כל המילים", Ui.Kind.DANGER, "trash") {
                Sheet(ui, "למחוק את כל המילים שנלמדו?", "אי אפשר לבטל. אפשר לשמור גיבוי קודם.").button("מחיקה", Ui.Kind.DANGER) {
                    UserDictionary(Backup.dictFile(a)).clear(); TouchModels.forget(a); Backup.dictChanged(prefs); a.toast("המילים נמחקו"); rebuild(); true
                }.button("ביטול").show()
            })
        }
    }

    private fun edit(key: String?, value: String?) {
        val k = ui.edit("הקיצור, בלי רווחים", key ?: ""); val v = ui.edit("הטקסט המלא", value ?: "", multi = true)
        Sheet(ui, if (key == null) "קיצור חדש" else "עריכת קיצור").add(k, 16).add(v, 10).button("שמירה", Ui.Kind.PRIMARY) {
            val kk = k.text.toString().trim(); val vv = v.text.toString()
            if (kk.isEmpty() || kk.contains(' ') || vv.isBlank()) { a.toast("צריך קיצור בלי רווחים, וטקסט מלא"); return@button false }
            val m = LinkedHashMap(prefs.shortcuts()); if (key != null) m.remove(key); m[kk] = vv
            prefs.saveShortcuts(m); rebuild(); true
        }.button("ביטול").show()
    }
}

class BackupScreen(a: SettingsActivity) : Screen(a, Cat.BACKUP) {
    override fun build() {
        body.addView(FrameLayout(ui.ctx).apply { addView(CapIcon(ui, Cat.BACKUP.icon, Cat.BACKUP.color, ui.dp(76)), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)) }, top(20))
        section(SettingsIndex.title("backup"), null, "backup") {
            action("הכול בקובץ אחד: המילים שנלמדו, הקיצורים, הכפתורים שלך, העיצובים שהמצאת, האפליקציות הקטנות, והציורים והתמונות מ\"היצירות שלי\". בוחרים איפה לשמור, למשל ב-Drive. לא נכנס: מה שרשמת בתוך האפליקציות.", ui.button("שמירה לקובץ", Ui.Kind.PRIMARY, "box") { a.saveBackup() })
            action("או כטקסט, בלי האפליקציות. שולחים בהודעה לעצמך.", ui.button("גיבוי ושיתוף", icon = "out") {
                a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Backup.export(a, prefs))
                    .putExtra(Intent.EXTRA_SUBJECT, "גיבוי מקלדת שלי"), "איפה לשמור את הגיבוי?"))
            })
        }
        section(SettingsIndex.title("restore"), null, "restore") {
            action("בוחרים את קובץ הגיבוי. מה שיש עכשיו לא נמחק.", ui.button("שחזור מקובץ", Ui.Kind.PRIMARY, "box") { a.openBackup() })
            action("אם הגיבוי הוא טקסט: מעתיקים את כולו, חוזרים לכאן ולוחצים.", ui.button("שחזור מההעתקה", icon = "box") {
                val cm = a.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val t = try { cm.primaryClip?.getItemAt(0)?.coerceToText(a)?.toString() } catch (_: Exception) { null }
                val r = if (t == null) null else Backup.import(a, prefs, t)
                a.toast(if (r == null) "לא נמצא גיבוי בהעתקה. מעתיקים את כל הטקסט ומנסים שוב" else "שוחזרו ${r.first} מילים ו-${r.second} קיצורים")
            })
        }
    }
}

class HelpScreen(a: SettingsActivity) : Screen(a, Cat.HELP) {
    override fun build() {
        val done = HelpData.CHECKS.count { prefs.sp.getInt("chk_${it.first}", 0) != 0 }
        card { link("check", "רשימה קצרה, ודוח אחד לשליחה", icon = "list", value = if (done > 0) "$done/${HelpData.CHECKS.size}" else null) { a.open(Cat.CHECK) } }
        val log = CrashLog.read(a)
        section(SettingsIndex.title("faults"), null, "faults") {
            if (log.isEmpty()) { block(null, null, "הכל תקין").addView(status("לא נרשמו תקלות", true), top(12)); return@section }
            val n = log.lines().count { it.startsWith("===") }
            val b = block(null, "אפשר לשלוח למי שמתקן. אין בדוח שום טקסט שהקלדת.", if (n == 1) "תקלה אחת" else "$n תקלות")
            b.addView(buttons(ui.button("העתקת דוח", Ui.Kind.PRIMARY, "copy") { copy("faults", log); a.toast("הדוח הועתק") }, ui.button("ניקוי") { CrashLog.clear(a); rebuild() }), top(12))
        }
        section(SettingsIndex.title("guide"), null, "guide") {
            for ((icon, title, line) in HelpData.GUIDE) {
                val r = ui.row().apply { setPaddingRelative(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12)) }
                r.addView(FrameLayout(ui.ctx).apply { background = ui.round(ui.soft, 12f); addView(IconView(ui.ctx, icon, ui.accent, ui.dp(21)), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)) }, LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)))
                val t = ui.column()
                t.addView(ui.text(title, 15.5f, ui.text, ui.bold)); t.addView(ui.text(line, 14f, ui.sub).apply { setPaddingRelative(0, ui.dp(4), 0, 0) })
                r.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(14) })
                addView(r)
            }
        }
    }
}

/** A short on-phone checklist; the result + fault log becomes one report to paste back to whoever fixes bugs. */
class CheckScreen(a: SettingsActivity) : Screen(a, Cat.CHECK) {
    override fun build() {
        body.addView(buttons(ui.button("העתקת דוח", Ui.Kind.PRIMARY, "copy") { copy("report", a.report()); a.toast("הדוח הועתק. אפשר להדביק אותו בצ'אט") },
            ui.button("שיתוף", icon = "out") { a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, a.report()), "שליחת דוח")) }), top(4))
        card { for ((id, title, how) in HelpData.CHECKS) row(id, title, how) }
        body.addView(ui.button("איפוס הסימונים") { val e = prefs.sp.edit(); HelpData.CHECKS.forEach { (id, _, _) -> e.remove("chk_$id").remove("chkn_$id") }; e.apply(); rebuild() }, top(14))
    }

    private fun LinearLayout.row(id: String, title: String, how: String) {
        val sp = prefs.sp
        val r = ui.row().apply { setPaddingRelative(ui.dp(18), ui.dp(12), ui.dp(10), ui.dp(12)) }
        val t = ui.column()
        t.addView(ui.text(title, 15.5f, ui.text, ui.medium)); t.addView(ui.text(how, 13f, ui.sub).apply { setPaddingRelative(0, ui.dp(4), 0, 0) })
        val note = ui.text("", 13f, ui.danger, ui.medium).apply { minHeight = ui.dp(48); gravity = Gravity.CENTER_VERTICAL; setOnClickListener { noteSheet(id, title) } }
        t.addView(note)
        r.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(6) })
        fun mark(icon: String, value: Int, fg: Int, soft: Int, label: String) = object : View(ui.ctx) {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val o = RectF()
            override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(ui.dp(48), ui.dp(48))
            override fun onDraw(c: Canvas) {
                val on = sp.getInt("chk_$id", 0) == value; val m = ui.dp(5f)
                o.set(m, m, width - m, height - m); p.color = if (on) fg else soft; c.drawRoundRect(o, ui.dp(13f), ui.dp(13f), p)
                Icons.draw(c, icon, width / 2f, height / 2f, ui.dp(19f), if (on) ui.card else fg)
            }
        }.apply { contentDescription = "$title: $label"; Ui.asRadio(this) { sp.getInt("chk_$id", 0) == value } }
        val yes = mark("done", 1, ui.ok, ui.okSoft, "עובד"); val no = mark("close", 2, ui.danger, ui.dangerSoft, "לא עובד")
        fun sync() {
            yes.invalidate(); no.invalidate()
            val n = sp.getString("chkn_$id", null)?.takeIf { sp.getInt("chk_$id", 0) == 2 && it.isNotBlank() }
            note.visibility = if (n == null) View.GONE else View.VISIBLE; note.text = "הערה: $n"
        }
        fun tap(value: Int) {
            val was = sp.getInt("chk_$id", 0)
            sp.edit().putInt("chk_$id", if (was == value) 0 else value).apply(); sync()
            if (value == 2 && was != 2) noteSheet(id, title)
        }
        yes.setOnClickListener { tap(1) }; no.setOnClickListener { tap(2) }
        r.addView(yes); r.addView(no); sync(); addView(r)
    }

    private fun noteSheet(id: String, title: String) {
        val e = ui.edit("מה קרה? באיזו אפליקציה? (לא חובה)", prefs.sp.getString("chkn_$id", "") ?: "", multi = true)
        Sheet(ui, title).add(e, 16).button("שמירה", Ui.Kind.PRIMARY) { prefs.sp.edit().putString("chkn_$id", e.text.toString().trim()).apply(); rebuild(); true }.button("דילוג").show()
    }
}

class NewScreen(a: SettingsActivity) : Screen(a, Cat.NEW) {
    override fun build() {
        a.markNewsSeen()
        body.addView(ui.text("גרסה ${a.version()}", 27f, ui.text, ui.black).apply { setPaddingRelative(ui.dp(4), ui.dp(8), 0, ui.dp(4)) })
        card {
            for (l in HelpData.WHATS_NEW) {
                val r = ui.row().apply { setPaddingRelative(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(14)); gravity = Gravity.TOP }
                r.addView(IconView(ui.ctx, "ai", ui.accent, ui.dp(20)))
                r.addView(ui.text(l, 15.5f, ui.text), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(12) })
                addView(r)
            }
        }
        body.addView(ui.button("מעולה", Ui.Kind.PRIMARY) { a.back() }, top(18))
    }
}

class AboutScreen(a: SettingsActivity) : Screen(a, Cat.ABOUT) {
    override fun build() {
        val h = ui.column().apply { gravity = Gravity.CENTER_HORIZONTAL; setPaddingRelative(0, ui.dp(12), 0, ui.dp(8)) }
        h.addView(LogoView(ui, ui.dp(84)), LinearLayout.LayoutParams(-2, -2))
        h.addView(ui.text(a.getString(R.string.app_name), 25f, ui.text, ui.black).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER; setPaddingRelative(0, ui.dp(16), 0, 0) })
        h.addView(ui.text("גרסה ${a.version()}", 14.5f, ui.sub).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER; setPaddingRelative(0, ui.dp(5), 0, 0) })
        body.addView(h); anchors["about"] = h
        card { link(null, null, "מה חדש", "gift") { a.open(Cat.NEW) } }
        section("קרדיטים", null) { 
            for (c in HelpData.CREDITS) block(null, c.text, c.title)
            val more = KeyFonts.ALL.filter { it.asset != null && it.asset != "fonts/heebo.ttf" }
            if (more.isNotEmpty()) block(null, more.joinToString(", ") { it.name } + ". SIL Open Font License 1.1.", "גופני המקשים")
        }
        section(SettingsIndex.title("licenses"), null, "licenses") {
            // Listed from the files themselves, so a new font can't be shipped without showing its license.
            for (f in a.assets.list("licenses").orEmpty().sorted()) link(null, null, HelpData.LICENSE_NAMES[f] ?: f.substringBeforeLast('.')) { show("licenses/$f") }
        }
    }

    private fun show(path: String) {
        val t = try { a.assets.open(path).bufferedReader().use { it.readText() } } catch (_: Exception) { "" }
        Sheet(ui, "רישיון").add(ui.text(t, 12.5f, ui.sub).apply { layoutDirection = View.LAYOUT_DIRECTION_LTR; textDirection = View.TEXT_DIRECTION_LTR; textAlignment = View.TEXT_ALIGNMENT_VIEW_START }).button("סגירה").show()
    }
}
