package il.elharar.keyboard

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The real keyboard (strip + keys) laid out at full phone width and scaled down, so what is shown is exactly what the
 * user will get. Keys can be pressed for fun; nothing is typed. A new theme spreads over the old one from the middle.
 */
@SuppressLint("ViewConstructor")
class KeyboardPreview(private val ui: Ui, private val scale: Float) : FrameLayout(ui.ctx) {
    private val fullW = ui.ctx.resources.displayMetrics.let { min(it.widthPixels, it.heightPixels) }
    private val bar = TopBar(ui.ctx).apply {
        setItems(listOf(BarItem(icon = "grid", style = BarStyle.ICON), BarItem("שלומי", weight = 1f),
            BarItem("שלום", style = BarStyle.BEST, weight = 1.2f), BarItem("שלוש", weight = 1f)))
    }
    val kb = KeyboardView(ui.ctx, null)
    private val rail = OneHandRail(ui.ctx, {}, {})
    private val keys = LinearLayout(ui.ctx).apply { orientation = LinearLayout.HORIZONTAL; layoutDirection = LAYOUT_DIRECTION_LTR }
    private val col = LinearLayout(ui.ctx).apply {
        orientation = LinearLayout.VERTICAL; layoutDirection = LAYOUT_DIRECTION_LTR; addView(bar); addView(keys)
    }
    private val clip = Path()
    private val radius = ui.dp(18f)
    private var old: Bitmap? = null
    private var reveal = 1f
    private var anim: ValueAnimator? = null
    private val revealPath = Path()

    init {
        layoutDirection = LAYOUT_DIRECTION_LTR
        addView(col)
        col.pivotX = 0f; col.pivotY = 0f; col.scaleX = scale; col.scaleY = scale
        // One line for TalkBack instead of 40 dead keys.
        col.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        setWillNotDraw(false)
    }

    /** Everything about the look that is saved in [prefs], in colors [t]. */
    fun show(prefs: Prefs, theme: KbTheme, photo: Bitmap?, animate: Boolean) {
        val t = if (prefs.artOn) theme else theme.copy(art = null)
        if (animate && ui.animate && isLaidOut && width > 0) startReveal()
        kb.animations = false; bar.animations = false // the reveal below is the transition here
        bar.big = prefs.bigStrip
        bar.theme = t; kb.theme = t; rail.theme = t; col.setBackgroundColor(t.bgBottom)
        kb.layout = Layouts.hebrew(prefs.numberRow, deleteTop = prefs.deleteTop)
        kb.heightPercent = prefs.heightPercent
        kb.keyShape = prefs.keyShape; rail.photo = photo != null
        kb.borderless = prefs.borderless && !prefs.contrast
        kb.labelSize = prefs.labelSizePct / 100f
        kb.showHints = prefs.keyHints
        kb.showTrail = prefs.glideTrail
        kb.bgOffsetY = bar.barHeight(); kb.bgImage = photo; bar.bgImage = photo
        bar.bgTotalHeight = bar.barHeight() + kb.desiredHeight()
        side(prefs.oneHand)
        kb.dirty()
        kb.animations = prefs.animations
        contentDescription = "תצוגה מקדימה של המקלדת בערכת ${t.name}"
    }
    private var side = -1
    private fun side(s: Int) {
        if (s == side) return
        side = s; keys.removeAllViews()
        val w = (fullW * OneHandRail.WIDTH).toInt()
        if (s == 0) keys.addView(kb, LinearLayout.LayoutParams(fullW, -2))
        else {
            val k = LinearLayout.LayoutParams(w, -2); val r = LinearLayout.LayoutParams(fullW - w, -1)
            if (s == 1) { keys.addView(rail, r); keys.addView(kb, k) } else { keys.addView(kb, k); keys.addView(rail, r) }
        }
    }

    fun height(pct: Int) { kb.heightPercent = pct }

    private fun startReveal() {
        anim?.cancel()
        old = try { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) } } catch (_: Throwable) { return }
        reveal = 0f
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420; interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { reveal = it.animatedValue as Float; if (reveal >= 1f) old = null; invalidate() }
            start()
        }
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); anim?.cancel(); old = null; reveal = 1f }

    override fun onMeasure(ws: Int, hs: Int) {
        col.measure(MeasureSpec.makeMeasureSpec(fullW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        setMeasuredDimension((fullW * scale).toInt(), (col.measuredHeight * scale).toInt())
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        col.layout(0, 0, col.measuredWidth, col.measuredHeight)
        clip.reset(); clip.addRoundRect(0f, 0f, (r - l).toFloat(), (b - t).toFloat(), radius, radius, Path.Direction.CW)
    }
    override fun dispatchDraw(c: Canvas) {
        c.save(); c.clipPath(clip)
        super.dispatchDraw(c)
        val o = old
        if (o != null) {
            revealPath.rewind()
            revealPath.addCircle(width / 2f, height * 0.6f, reveal * hypot(width / 2f, height * 0.6f), Path.Direction.CW)
            c.clipOutPath(revealPath)
            c.drawBitmap(o, 0f, 0f, null)
        }
        c.restore()
    }
}

/** Where the preview stands: a soft glow in the theme's accent color behind it. */
@SuppressLint("ViewConstructor")
class PreviewStage(private val ui: Ui, scale: Float, private val pad: Int = 14) : FrameLayout(ui.ctx) {
    val preview = KeyboardPreview(ui, scale)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var glow = 0
    init {
        setWillNotDraw(false)
        setPaddingRelative(0, ui.dp(pad), 0, ui.dp(pad))
        addView(preview, LayoutParams(-2, -2, Gravity.CENTER))
    }
    fun show(prefs: Prefs, t: KbTheme, photo: Bitmap?, animate: Boolean) {
        preview.show(prefs, t, photo, animate)
        if (glow != t.accent) { glow = t.accent; shade(); invalidate() }
    }
    private fun shade() {
        if (width == 0 || height == 0) return
        // An ellipse that ends exactly at the edges, so the glow has no visible border.
        val k = if (ui.night) 0x90 else 0x80
        p.shader = RadialGradient(0f, 0f, 1f, IntArray(6) { i -> val f = 1 - i / 5f; (glow and 0xFFFFFF) or ((k * f * f * (3 - 2 * f)).toInt() shl 24) }, null, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(width * 0.64f, height * 0.56f); postTranslate(width / 2f, height * 0.5f) })
        }
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = shade()
    override fun onDraw(c: Canvas) {
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        // An edge under the board, so a light theme on a light page still stands out.
        val r = ui.dp(18f)
        shadow.color = if (ui.night) 0x66000000 else 0x26101828
        c.drawRoundRect(preview.left - ui.dp(1f), preview.top + ui.dp(2f), preview.right + ui.dp(1f), preview.bottom + ui.dp(4f), r, r, shadow)
    }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
}

/** Sets the size at which [s] fits in [w] px: a bit smaller if needed (down to 80%), then cut with "…". */
private fun fitName(p: TextPaint, s: String, size: Float, w: Float): String {
    p.textSize = size
    val m = p.measureText(s)
    if (m <= w || w <= 0) return s
    p.textSize = size * max(0.8f, w / m)
    var n = s.length
    while (n > 1 && p.measureText(s.substring(0, n) + if (n < s.length) "…" else "") > w) n--
    return if (n == s.length) s else s.substring(0, n).trimEnd() + "…"
}

/** A theme as a small picture with its name. [theme] null = "make your own". */
@SuppressLint("ViewConstructor")
class ThemeCard(private val ui: Ui, private val theme: KbTheme?, private val label: String, private val ratio: Float, onClick: () -> Unit) : View(ui.ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val nameSize = ui.dp(13.5f) * resources.configuration.fontScale.coerceAtMost(1.3f)
    private val r = RectF(); private val ring = RectF()
    private var name = label
    private val gap = ui.dp(5f)
    init {
        contentDescription = label
        isClickable = true
        setOnClickListener { onClick() }
        Ui.asRadio(this) { isSelected }
    }
    override fun setSelected(s: Boolean) { if (s != isSelected) { super.setSelected(s); fit(); invalidate() } }
    override fun drawableStateChanged() { super.drawableStateChanged(); if (ui.animate) animate().scaleX(if (isPressed) 0.96f else 1f).scaleY(if (isPressed) 0.96f else 1f).setDuration(90).start() }
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        setMeasuredDimension(w, ((w - 2 * gap) * ratio + 2 * gap + nameSize * 1.9f).toInt())
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        r.set(gap, gap, w - gap, gap + (w - 2 * gap) * ratio); fit()
    }
    private fun fit() {
        tp.typeface = if (isSelected) ui.bold else ui.medium
        name = fitName(tp, label, nameSize, width - ui.dp(4f))
    }
    override fun onDraw(c: Canvas) {
        val rad = r.height() * 0.12f
        if (theme != null) ThemeMini.draw(c, r, theme, context, this) else drawNew(c, rad)
        p.style = Paint.Style.STROKE
        if (isSelected) {
            val g = gap - ui.dp(1.5f)
            ring.set(r.left - g, r.top - g, r.right + g, r.bottom + g)
            p.color = ui.accent; p.strokeWidth = ui.dp(3f)
            c.drawRoundRect(ring, rad + g, rad + g, p)
        } else { p.color = if (ui.night) 0x26FFFFFF else 0x1F101828; p.strokeWidth = ui.dp(1f); c.drawRoundRect(r, rad, rad, p) }
        p.style = Paint.Style.FILL
        if (isSelected) {
            val k = ui.dp(11f); val x = r.left + k + ui.dp(4f); val y = r.top + k + ui.dp(4f)
            p.color = ui.card; c.drawCircle(x, y, k + ui.dp(2f), p)
            p.color = ui.accent; c.drawCircle(x, y, k, p)
            Icons.draw(c, "done", x, y, ui.dp(14f), ui.onAccent)
        }
        tp.color = if (isSelected) ui.accent else ui.text
        c.drawText(name, width / 2f, r.bottom + gap + nameSize * 1.15f, tp)
    }
    private var rainbow: Shader? = null
    private fun drawNew(c: Canvas, rad: Float) {
        val s = rainbow ?: android.graphics.LinearGradient(r.left, r.top, r.right, r.bottom, intArrayOf(0xFF2F6BFF.toInt(), 0xFF7657E8.toInt(), 0xFFDB4167.toInt(), 0xFFF08A3C.toInt()), null, Shader.TileMode.CLAMP).also { rainbow = it }
        p.shader = s; p.color = Color.WHITE; c.drawRoundRect(r, rad, rad, p); p.shader = null
        val k = r.height() * 0.2f
        p.color = 0x33FFFFFF; c.drawCircle(r.centerX(), r.centerY(), k * 1.35f, p)
        Glyphs.draw(c, "plus", r.centerX(), r.centerY(), k * 1.7f, Color.WHITE)
    }
}

/** A sample on the current theme's colors with a name under it: used for key shapes and key fonts. */
@SuppressLint("ViewConstructor")
class SampleCard(private val ui: Ui, private val label: String, private val shape: String?, private val face: Typeface?, onClick: () -> Unit) : View(ui.ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val r = RectF(); private val k = RectF()
    var theme: KbTheme = Themes.ALL[0]; set(v) { field = v; invalidate() }
    private val nameSize = ui.dp(13f) * resources.configuration.fontScale.coerceAtMost(1.3f)
    init { contentDescription = label; setOnClickListener { onClick() }; Ui.asRadio(this) { isSelected } }
    override fun setSelected(s: Boolean) { super.setSelected(s); invalidate() }
    override fun onMeasure(ws: Int, hs: Int) = setMeasuredDimension(MeasureSpec.getSize(ws), ui.dp(74) + (nameSize * 1.9f).toInt())
    override fun onDraw(c: Canvas) {
        val m = ui.dp(4f); val rad = ui.dp(16f)
        r.set(m, m, width - m, ui.dp(70f))
        p.style = Paint.Style.FILL; p.color = theme.bgTop; c.drawRoundRect(r, rad, rad, p)
        if (shape != null) {
            // Two keys and a slice of Enter: enough to see how a whole row will feel.
            val kw = min(ui.dp(30f), (r.width() - ui.dp(22f)) / 2); val kh = ui.dp(40f); val g = ui.dp(6f)
            key(c, r.centerX() - g / 2 - kw, kw, kh, theme.key, theme.label, "ב")
            key(c, r.centerX() + g / 2, kw, kh, theme.accent, theme.accentLabel, "א")
        } else {
            tp.typeface = face; tp.color = theme.label; tp.textSize = ui.dp(25f)
            val s = "אבגש"; val max = r.width() - ui.dp(12f)
            val w = tp.measureText(s); if (w > max) tp.textSize *= max / w
            c.drawText(s, r.centerX(), r.centerY() - (tp.ascent() + tp.descent()) / 2, tp)
        }
        p.style = Paint.Style.STROKE
        if (isSelected) { p.color = ui.accent; p.strokeWidth = ui.dp(3f); k.set(r); k.inset(-ui.dp(2f), -ui.dp(2f)); c.drawRoundRect(k, rad + ui.dp(2f), rad + ui.dp(2f), p) }
        else { p.color = if (ui.night) 0x26FFFFFF else 0x1F101828; p.strokeWidth = ui.dp(1f); c.drawRoundRect(r, rad, rad, p) }
        p.style = Paint.Style.FILL
        tp.typeface = if (isSelected) ui.bold else ui.medium; tp.color = if (isSelected) ui.accent else ui.text; 
        val s = fitName(tp, label, nameSize, width - ui.dp(4f))
        c.drawText(s, width / 2f, r.bottom + nameSize * 1.45f, tp)
    }
    private fun key(c: Canvas, x: Float, w: Float, h: Float, face: Int, fg: Int, s: String) {
        val y = r.centerY() - h / 2
        val deep = shape == "drop"
        val rad = when (shape) { "round" -> w / 2; "square" -> ui.dp(2.5f); "drop" -> ui.dp(8f); else -> ui.dp(8f) }
        val d = ui.dp(if (deep) 5f else 1.4f)
        val solid = KeyboardView.over(face, theme.bgTop)
        p.color = if (deep) Ui.blend(solid, Color.BLACK, 0.38f) else KeyboardView.over(theme.keyShadow, theme.bgTop)
        k.set(x, y + d, x + w, y + h); c.drawRoundRect(k, rad, rad, p)
        p.color = solid; k.set(x, y, x + w, y + h - d); c.drawRoundRect(k, rad, rad, p)
        tp.typeface = ui.medium; tp.color = fg; tp.textSize = h * 0.42f
        c.drawText(s, k.centerX(), k.centerY() - (tp.ascent() + tp.descent()) / 2, tp)
    }

    companion object {
        val SHAPES = listOf("soft" to "רך", "round" to "עגול", "square" to "ישר", "drop" to "תלת־ממד")
        private val faces = HashMap<String, Typeface?>()
        fun face(ctx: Context, f: KeyFont): Typeface = f.asset?.let { a -> faces.getOrPut(a) { try { Typeface.createFromAsset(ctx.assets, a) } catch (_: Exception) { null } } } ?: Ui.weight(ctx, 500) // Heebo itself, not the font that is chosen now
    }
}

/** Everything about how the keyboard looks, in four short tabs under a keyboard that shows each change at once. */
/** Sizes of the letters on the keys, in percent. */
val LABEL_SIZES = listOf(90 to "קטן", 100 to "רגיל", 115 to "גדול", 130 to "ענק")
/** Long press, in milliseconds. */
val LONG_PRESS = listOf(250 to "קצר", 320 to "רגיל", 450 to "ארוך", 650 to "ארוך מאוד")

class LookScreen(a: SettingsActivity) : Screen(a, Cat.LOOK) {
    private lateinit var stage: PreviewStage
    private lateinit var tabs: Segmented<Int>
    private var filter = "הכל"
    private var chips: HorizontalScrollView? = null
    private var chipsX = -1

    override fun pinned(): View {
        stage = PreviewStage(ui, a.previewScale(), 10)
        stage.show(prefs, a.theme(), a.photo(), false)
        return stage
    }

    override fun pinnedBar(): View {
        tabs = Segmented(ui, listOf(0 to "ערכות", 1 to "צבעים", 2 to "מקשים", 3 to "גודל"), a.lookTab) { a.lookTab = it; rebuild(top = true) }
        return tabs
    }

    /** Applies the saved look to the preview. */
    private fun refresh(reveal: Boolean = false) = stage.show(prefs, a.theme(), a.photo(), reveal)

    override fun returned() { refresh(); rebuild() }

    override fun openAt(entry: Entry) { if (a.lookTab != entry.tab) { a.lookTab = entry.tab; tabs.select(entry.tab); rebuild(top = true) } }

    override fun build() = when (a.lookTab) { 0 -> themesTab(); 1 -> colorsTab(); 2 -> keysTab(); else -> sizeTab() }

    private fun themesTab() {
        val day = ui.row().apply { setPaddingRelative(ui.dp(4), 0, 0, 0) }
        val words = ui.column()
        words.addView(ui.text(if (a.nightSlot) "ערכה ללילה" else "ערכה ליום", 16f, ui.text, ui.bold))
        words.addView(ui.text(if (a.nightSlot) "כשהטלפון במצב כהה" else "הערכה הרגילה", 13f, ui.sub).apply { setPaddingRelative(0, ui.dp(4), 0, 0) })
        day.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        day.addView(Segmented(ui, listOf(false to "יום", true to "לילה"), a.nightSlot) { a.nightSlot = it; refresh(true); rebuild() }, LinearLayout.LayoutParams(ui.dp(168), -2))
        body.addView(day, top(4)); anchors["night_theme"] = day

        val themes = Themes.available(a).filter { it.id != Themes.CUSTOM_ID }
        val groups = ThemeGroups.sorted(themes)
        val row = ui.row()
        // "שלי" is always there: the user's own theme is made in it.
        val kinds = listOf("הכל") + groups.map { it.first }.filter { it != ThemeGroups.MINE } + ThemeGroups.MINE
        if (filter !in kinds) filter = kinds[0]
        for (k in kinds) row.addView(ui.chip(k, k == filter) { filter = k; chipsX = chips?.scrollX ?: -1; rebuild() })
        val from = chipsX
        chips = object : HorizontalScrollView(ui.ctx) {
            private var placed = from < 0
            // Built again after each choice: stay where the finger was, or the chosen one could be out of sight.
            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(changed, l, t, r, b); if (!placed) { placed = true; scrollTo(from, 0) } }
        }.apply { isHorizontalScrollBarEnabled = false; addView(row) }
        body.addView(chips, top(6))

        body.addView(ui.button("עיצוב לפי תיאור", icon = "design") { describe() }.apply { contentDescription = "עיצוב לפי תיאור, עם בינה מלאכותית" }, top(8)); anchors["theme_maker"] = body.getChildAt(body.childCount - 1)

        val cur = if (a.nightSlot) prefs.nightThemeId else prefs.themeId
        val cards = ArrayList<Pair<String, ThemeCard>>()
        lateinit var g: CellGrid
        fun grid() { g = CellGrid(ui.ctx, if (a.wide()) 4 else 2, ui.dp(12)); body.addView(g, top(4)) }
        fun add(id: String, t: KbTheme?, name: String, click: () -> Unit) { val v = ThemeCard(ui, t, name, 0.62f, click); v.isSelected = id == cur; cards += id to v; g.addView(v) }
        fun pick(id: String) { a.pickTheme(id); refresh(true); for ((i, v) in cards) v.isSelected = i == id }
        for (kind in kinds.drop(1)) {
            if (filter != kinds[0] && filter != kind) continue
            if (filter == kinds[0]) heading(kind)
            grid()
            if (a.nightSlot && (kind == filter || kind == kinds[1])) add("", Themes.byId(a, prefs.themeId), "כמו ביום") { pick("") }
            anchors.putIfAbsent("theme", g)
            if (kind == ThemeGroups.MINE) {
                val own = StudioColors.parse(prefs.customTheme)?.theme()
                if (own != null) add(Themes.CUSTOM_ID, own, own.name) { pick(Themes.CUSTOM_ID) }
                add("+", null, if (own == null) "ערכה משלי" else "עריכת הערכה שלי") { a.open(Cat.STUDIO) }
            }
            for (t in groups.firstOrNull { it.first == kind }?.second ?: emptyList()) add(t.id, t, t.name) { pick(t.id) }
            if (kind == ThemeGroups.MINE && AiThemes.all(a).isNotEmpty()) body.addView(ui.button("שינוי שם או מחיקה של עיצובים", icon = "settings") { manage() }, top(8))
        }
    }

    internal var makerForTest: ThemeMakerSheet? = null
    private fun describe() {
        val ai = AiClient(prefs, a.secure).also(prepareClient)
        if (!ai.isReady()) {
            Sheet(ui, "עיצוב לפי תיאור", "כותבים מה רוצים, למשל \"חללית של פינגווינים\", ומקבלים מקלדת כזאת: רקע מצויר, מקשים וצבעים.\n\nבשביל זה צריך קודם להפעיל את הבינה המלאכותית.")
                .button("להפעלה", Ui.Kind.PRIMARY) { a.open(Cat.AI); true }.button("לא עכשיו").show(); return
        }
        makerForTest = ThemeMakerSheet(ui, ai) { id -> a.pickTheme(id); filter = ThemeGroups.MINE; refresh(true); rebuild() }.also { it.show() }
    }
    /** Test hook: a fake server. */
    internal var prepareClient: (AiClient) -> Unit = {}

    /** Names and deletes the themes that were made from a description. */
    private fun manage() {
        val s = Sheet(ui, "העיצובים שלי")
        for (t in AiThemes.all(a)) {
            val r = ui.row(); r.addView(ui.text(t.name, 16f, ui.text), LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(ui.button("שם") { s.dismiss(); rename(t) }.apply { contentDescription = "שינוי השם של ${t.name}" }, LinearLayout.LayoutParams(-2, -2))
            r.addView(ui.button("מחיקה", Ui.Kind.DANGER) { s.dismiss(); delete(t) }.apply { contentDescription = "מחיקת ${t.name}" }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = ui.dp(8) })
            s.add(r.apply { layoutDirection = View.LAYOUT_DIRECTION_RTL }, 10)
        }
        s.button("סגירה").show()
    }
    private fun rename(t: KbTheme) {
        val e = ui.edit("שם", t.name)
        Sheet(ui, "שם לעיצוב").add(e).button("שמירה", Ui.Kind.PRIMARY) { AiThemes.rename(a, t.id, e.text.toString()); rebuild(); true }.button("ביטול").show()
    }
    private fun delete(t: KbTheme) = Sheet(ui, "למחוק את \"${t.name}\"?", "אי אפשר להחזיר עיצוב שנמחק.").button("מחיקה", Ui.Kind.DANGER) { AiThemes.delete(a, t.id); refresh(true); rebuild(); true }.button("ביטול").show()

    private fun colorsTab() {
        section("צבע הדגשה", "מקש Enter, ההחלקה והבחירה", "accent") {
            val g = CellGrid(ui.ctx, if (a.wide()) 10 else 5, ui.dp(4))
            val names = mapOf(0 to "הצבע של הערכה", 0xFF2F6BFF to "כחול", 0xFF1C8C9C to "טורקיז", 0xFF2EB872 to "ירוק", 0xFFFFB347 to "ענבר", 0xFFFF7A3D to "כתום",
                0xFFE5484D to "אדום", 0xFFFF5FA2 to "ורוד", 0xFF8B5CF6 to "סגול").mapKeys { it.key.toLong().toInt() }
            fun cell(v: View) = g.addView(FrameLayout(ui.ctx).apply { addView(v, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)) })
            val dots = ArrayList<Pair<Int, ColorDot>>()
            fun pick(c: Int) { prefs.accentColor = c; refresh(); for ((k, d) in dots) d.isSelected = k == c }
            for ((i, col) in Themes.ACCENTS.withIndex()) {
                val d = ColorDot(ui, if (col == 0) Themes.byId(a, a.themeId()).accent else col, prefs.accentColor == col, names[col] ?: "צבע ${i + 1}", if (col == 0) "undo" else null) { pick(col) }
                dots += col to d; cell(d)
            }
            val own = prefs.accentColor.takeIf { it !in Themes.ACCENTS }
            cell(ColorDot(ui, own ?: ui.field, own != null, "צבע אחר", if (own == null) "plus" else null) { accentSheet() })
            addView(g, LinearLayout.LayoutParams(-1, -2).apply { setMargins(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8)) })
            note("העיגול הראשון מחזיר את הצבע המקורי של הערכה")
        }
        card {
            toggle("art", "איור ברקע, בערכות שיש להן ציור", prefs.artOn) { prefs.artOn = it; refresh() }
            link("studio", "לבחור רקע, מקשים והדגשה בעצמכם", icon = "wand") { a.open(Cat.STUDIO) }
        }
        section("תמונת רקע", null, "photo") {
            val has = BgImage.exists(a)
            val r = ui.row().apply { setPaddingRelative(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(16)) }
            if (has) r.addView(ImageView(ui.ctx).apply {
                setImageBitmap(a.picture()); scaleType = ImageView.ScaleType.CENTER_CROP; background = ui.round(ui.field, 14f); clipToOutline = true
                contentDescription = "תמונת הרקע שלך"
            }, LinearLayout.LayoutParams(ui.dp(72), ui.dp(52)).apply { marginEnd = ui.dp(12) })
            else r.addView(ui.text("תמונה מהגלריה מאחורי המקשים", 14.5f, ui.sub), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(12) })
            val stack = a.bigText()
            val keys = if (stack) ui.row().apply { setPaddingRelative(0, ui.dp(14), 0, 0) } else r
            keys.addView(ui.button(if (has) "החלפה" else "בחירת תמונה", if (has) Ui.Kind.SOFT else Ui.Kind.PRIMARY, "image") { a.pickPhoto() }, LinearLayout.LayoutParams(if (has || stack) 0 else -2, -2, if (has || stack) 1f else 0f))
            if (has) keys.addView(ui.button("הסרה", Ui.Kind.DANGER) { BgImage.clear(a); prefs.bgImageOn = false; refresh(true); rebuild() }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = ui.dp(10) })
            addView(if (stack) ui.column().apply { setPadding(r.paddingLeft, r.paddingTop, r.paddingRight, r.paddingBottom); r.setPadding(0, 0, 0, 0); addView(r); addView(keys) } else r)
            if (has) toggle(null, "המקשים נעשים שקופים למחצה", prefs.bgImageOn, "להציג את התמונה") { prefs.bgImageOn = it; refresh(true) }
        }
    }

    private fun accentSheet() {
        val s = Sheet(ui, "צבע הדגשה משלי")
        val box = ui.column().apply { layoutDirection = View.LAYOUT_DIRECTION_RTL }
        lateinit var picker: HsvPicker
        val hex = hexField(ui) { picker.set(it) }
        picker = HsvPicker(ui) { hex.setText(hexOf(it)) }
        val start = a.theme().accent; picker.set(start); hex.setText(hexOf(start))
        box.addView(picker); box.addView(hex)
        s.add(box, 16).button("בחירה", Ui.Kind.PRIMARY) { prefs.accentColor = picker.color; refresh(); rebuild(); true }.button("ביטול").show()
    }

    private fun <T> samples(key: String, cols: Int, list: List<Triple<T, String, Typeface?>>, current: T, onPick: (T) -> Unit) {
        val g = CellGrid(ui.ctx, cols, ui.dp(8))
        val all = ArrayList<Pair<T, SampleCard>>()
        for ((id, name, face) in list) {
            val v = SampleCard(ui, name, if (face == null) id as String else null, face) { onPick(id); for ((i, s) in all) s.isSelected = i == id; refresh() }
            v.theme = a.theme(); v.isSelected = id == current; all += id to v; g.addView(v)
        }
        body.addView(g, top(0)); anchors[key] = g
    }

    private fun keysTab() {
        heading(SettingsIndex.title("shape"), first = true)
        samples("shape", 4, SampleCard.SHAPES.map { Triple(it.first, it.second, null) }, prefs.keyShape) { prefs.keyShape = it }
        heading(SettingsIndex.title("font"))
        samples("font", if (a.wide()) 5 else 3, KeyFonts.ALL.map { Triple(it.id, it.name, SampleCard.face(a, it)) }, prefs.keyFont) { prefs.keyFont = it }
        card {
            toggle("borderless", "רק האותיות. המסגרת מופיעה בלחיצה", prefs.borderless) { prefs.borderless = it; refresh() }
            toggle("hints", "מה מקבלים בלחיצה ארוכה, כמו דגש או גרש", prefs.keyHints) { prefs.keyHints = it; refresh() }
            toggle("popup", null, prefs.popupPreview) { prefs.popupPreview = it }
            toggle("animations", "תנועות עדינות במקשים ובמעברים", prefs.animations) { prefs.animations = it }
            toggle("font_send", "בערכות רש\"י וסת\"ם, \"שלח\" שולח תמונה: כך גם מי שמקבל רואה את הכתב", prefs.fontSend) { prefs.fontSend = it }
        }
    }

    private fun sizeTab() {
        card {
            slider("height", "%d%%", 75, 130, prefs.heightPercent, 1, { stage.preview.height(it) }) { prefs.heightPercent = it; refresh() }
            segment("label_size", null, LABEL_SIZES, prefs.labelSizePct) { prefs.labelSizePct = it; refresh() }
            segment("one_hand", "המקלדת נצמדת לצד של האגודל", listOf(0 to "כבוי", 1 to "ימין", 2 to "שמאל"), prefs.oneHand) { prefs.oneHand = it; refresh() }
        }
        if (prefs.heightPercent != 100) { val b = ui.button("חזרה לגובה הרגיל", icon = "undo") { prefs.heightPercent = 100; refresh(); rebuild() }; body.addView(b, top(14)) }
    }
}
