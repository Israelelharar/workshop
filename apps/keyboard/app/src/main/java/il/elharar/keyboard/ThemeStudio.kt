package il.elharar.keyboard

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.LinearLayout
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/** WCAG contrast: 4.5 is the least for small text, 3 for icons and big letters. */
object Contrast {
    private fun ch(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }
    fun lum(c: Int) = 0.2126 * ch(Color.red(c)) + 0.7152 * ch(Color.green(c)) + 0.0722 * ch(Color.blue(c))
    fun ratio(a: Int, b: Int): Double { val x = lum(a); val y = lum(b); return (max(x, y) + 0.05) / (min(x, y) + 0.05) }

    private const val INK = 0xFF14161B.toInt()
    private const val SNOW = 0xFFFFFFFF.toInt()
    /** The label color (near-black or white) that reads better on [bg]. */
    fun best(bg: Int) = if (ratio(INK, bg) >= ratio(SNOW, bg)) INK else SNOW

    /** [c] pushed toward black / white just enough to reach [want] on [bg]. */
    fun readable(c: Int, bg: Int, want: Double): Int {
        val to = best(bg)
        for (i in 0..10) { val m = KeyboardView.blend(c, to, i / 10f); if (ratio(m, bg) >= want) return m }
        return to
    }
}

/** The three colors a custom theme is made of. */
data class StudioColors(val bg: Int, val key: Int, val accent: Int) {
    fun save() = "$bg,$key,$accent"
    fun theme() = Themes.makeCustom(bg, key, accent)

    enum class Problem(val text: String) {
        LABELS("האותיות קשות לקריאה על המקשים"),
        KEYS("המקשים נבלעים ברקע"),
        ACCENT("מקש ה-Enter כמעט לא נראה"),
    }

    fun problems(): List<Problem> {
        val t = theme(); val l = ArrayList<Problem>()
        if (Contrast.ratio(t.label, key) < 4.5) l += Problem.LABELS
        if (Contrast.ratio(key, bg) < 1.08) l += Problem.KEYS
        if (Contrast.ratio(accent, bg) < 1.5 || Contrast.ratio(accent, key) < 1.25) l += Problem.ACCENT
        return l
    }

    /** The nearest colors without problems: only brightness (then saturation) moves, the chosen hues stay. */
    fun fixed(): StudioColors {
        var s = this
        if (Problem.LABELS in s.problems() || Problem.KEYS in s.problems())
            s = s.copy(key = nearest(key) { k -> s.copy(key = k).problems().none { it != Problem.ACCENT } })
        if (Problem.ACCENT in s.problems())
            s = s.copy(accent = nearest(accent) { a -> Problem.ACCENT !in s.copy(accent = a).problems() })
        return s
    }

    companion object {
        val START = StudioColors(0xFF0B1026.toInt(), 0xFF1B2447.toInt(), 0xFF6C8CFF.toInt())

        fun parse(s: String): StudioColors? {
            val v = s.split(',').mapNotNull { it.trim().toIntOrNull() }
            return if (v.size == 3) StudioColors(v[0], v[1], v[2]) else null
        }

        private fun nearest(c: Int, ok: (Int) -> Boolean): Int {
            val h = FloatArray(3); Color.colorToHSV(c, h)
            for (sat in listOf(1f, 0.6f, 0.25f, 0f)) for (i in 1..50) for (d in listOf(i, -i)) {
                val v = h[2] + d / 50f
                if (v !in 0f..1f) continue
                val m = Color.HSVToColor(floatArrayOf(h[0], h[1] * sat, v))
                if (ok(m)) return m
            }
            return c
        }

        /** "Surprise me": random, but always a matching set - one hue family for the board, a related or opposite accent. */
        fun surprise(rnd: Random): StudioColors {
            repeat(40) {
                val hue = rnd.nextFloat() * 360
                val accentHue = (hue + listOf(0f, 28f, -32f, 150f, 180f, 205f).random(rnd) + 360) % 360
                fun c(h: Float, s: Float, v: Float) = Color.HSVToColor(floatArrayOf(h, s, v))
                fun f(a: Float, b: Float) = a + rnd.nextFloat() * (b - a)
                val r = if (rnd.nextInt(5) < 3) { // dark
                    val s = f(0.35f, 0.75f)
                    StudioColors(c(hue, s, f(0.08f, 0.2f)), c(hue, s * 0.8f, f(0.26f, 0.36f)), c(accentHue, f(0.45f, 0.8f), f(0.85f, 1f)))
                } else StudioColors(c(hue, f(0.06f, 0.2f), f(0.9f, 0.96f)), c(hue, f(0f, 0.05f), 1f), c(accentHue, f(0.65f, 0.95f), f(0.5f, 0.82f)))
                if (r.problems().isEmpty()) return r
            }
            return START
        }

        val PALETTES: List<Pair<String, StudioColors>> = listOf(
            "לילה כחול" to START,
            "לגונה" to p(0xFF062B33, 0xFF0F4954, 0xFF2FD6C3), "גחלים" to p(0xFF17110F, 0xFF33261F, 0xFFFF7038),
            "תות" to p(0xFF2A0E1F, 0xFF4D1D39, 0xFFFF6B95), "יער" to p(0xFF10231A, 0xFF1F4030, 0xFF9AD84F),
            "סגול עמוק" to p(0xFF1A0F33, 0xFF33215F, 0xFFBE9BFF), "לבנדר" to p(0xFFE9E3FA, 0xFFFFFFFF, 0xFF6D4AE0),
            "מנטה" to p(0xFFDDF3EB, 0xFFFFFFFF, 0xFF0B8567), "מדבר" to p(0xFFF0DDBF, 0xFFFFF8EA, 0xFFB65523),
            "דובדבן" to p(0xFFF8E1E5, 0xFFFFFFFF, 0xFFBE1238), "לימון" to p(0xFFFBEFB6, 0xFFFFFDF2, 0xFF8A6100),
            "אבן" to p(0xFFDDE0E5, 0xFFFBFBFC, 0xFF39445A),
        )
        private fun p(a: Long, b: Long, c: Long) = StudioColors(a.toInt(), b.toInt(), c.toInt())
    }
}

/** Saturation (across) and brightness (down) of one hue, with a hue bar below it. One view, two draggable knobs. */
@SuppressLint("ViewConstructor")
class HsvPicker(private val ui: Ui, private val onChange: (Int) -> Unit) : View(ui.ctx) {
    private val hsv = floatArrayOf(220f, 0.6f, 0.4f)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val panel = RectF(); private val bar = RectF()
    private val clip = Path()
    private var satShader: Shader? = null
    private var valShader: Shader? = null
    private var hueShader: Shader? = null
    private var shaderHue = -1f
    private var drag = 0 // 1 = panel, 2 = hue bar
    init { isFocusable = true; contentDescription = "בחירת גוון. אפשר גם להקליד קוד צבע למטה" }

    val color: Int get() = Color.HSVToColor(hsv)
    /** Shows [c]. Grey has no hue of its own, so the bar stays where it was instead of jumping to red. */
    fun set(c: Int) {
        val n = FloatArray(3); Color.colorToHSV(c, n)
        if (n[1] > 0.02f && n[2] > 0.02f) hsv[0] = n[0]
        hsv[1] = n[1]; hsv[2] = n[2]; invalidate()
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), ui.dp(248))
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val m = ui.dp(2f)
        panel.set(m, m, w - m, h - ui.dp(64f))
        bar.set(m, h - ui.dp(36f), w - m, h - ui.dp(12f))
        clip.reset(); clip.addRoundRect(panel, ui.dp(20f), ui.dp(20f), Path.Direction.CW)
        valShader = LinearGradient(0f, panel.top, 0f, panel.bottom, 0x00000000, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
        hueShader = LinearGradient(bar.left + knob(), 0f, bar.right - knob(), 0f, IntArray(13) { Color.HSVToColor(floatArrayOf(it * 30f, 0.92f, 1f)) }, null, Shader.TileMode.CLAMP)
        shaderHue = -1f
    }
    private fun knob() = ui.dp(13f)

    override fun onDraw(c: Canvas) {
        if (shaderHue != hsv[0]) {
            shaderHue = hsv[0]
            satShader = LinearGradient(panel.left, 0f, panel.right, 0f, Color.WHITE, Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f)), Shader.TileMode.CLAMP)
        }
        c.save(); c.clipPath(clip)
        p.color = Color.WHITE
        p.shader = satShader; c.drawRect(panel, p); p.shader = valShader; c.drawRect(panel, p); p.shader = null
        c.restore()
        p.shader = hueShader; c.drawRoundRect(bar, bar.height() / 2, bar.height() / 2, p); p.shader = null
        val k = knob()
        dot(c, panel.left + k + hsv[1] * (panel.width() - 2 * k), panel.top + k + (1 - hsv[2]) * (panel.height() - 2 * k), if (drag == 1) k * 1.35f else k * 1.1f, color)
        dot(c, bar.left + k + hsv[0] / 360f * (bar.width() - 2 * k), bar.centerY(), if (drag == 2) k * 1.5f else k * 1.25f, Color.HSVToColor(floatArrayOf(hsv[0], 0.92f, 1f)))
    }
    private fun dot(c: Canvas, x: Float, y: Float, r: Float, col: Int) {
        p.color = 0x40000000; c.drawCircle(x, y + ui.dp(1.5f), r + ui.dp(1f), p)
        p.color = Color.WHITE; c.drawCircle(x, y, r, p)
        p.color = col; c.drawCircle(x, y, r - ui.dp(3.5f), p)
    }

    private fun move(x: Float, y: Float) {
        val k = knob()
        if (drag == 1) {
            hsv[1] = ((x - panel.left - k) / (panel.width() - 2 * k)).coerceIn(0f, 1f)
            hsv[2] = 1 - ((y - panel.top - k) / (panel.height() - 2 * k)).coerceIn(0f, 1f)
        } else hsv[0] = ((x - bar.left - k) / (bar.width() - 2 * k)).coerceIn(0f, 1f) * 360f
        invalidate(); onChange(color)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                drag = if (e.y > (panel.bottom + bar.top) / 2) 2 else 1
                parent?.requestDisallowInterceptTouchEvent(true); move(e.x, e.y)
            }
            MotionEvent.ACTION_MOVE -> move(e.x, e.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { drag = 0; invalidate() }
        }
        return true
    }

    // TalkBack: swipe up / down goes around the color wheel.
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0f, 360f, hsv[0])
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }
    override fun performAccessibilityAction(action: Int, args: android.os.Bundle?): Boolean {
        val d = when (action) { AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 15f; AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -15f; else -> return super.performAccessibilityAction(action, args) }
        hsv[0] = (hsv[0] + d + 360) % 360; invalidate(); onChange(color); return true
    }
}

/** A color as "#RRGGBB" that can be typed or pasted; reports only complete, valid codes. */
fun hexField(ui: Ui, onColor: (Int) -> Unit): EditText = ui.edit("#RRGGBB", "").apply {
    textDirection = View.TEXT_DIRECTION_LTR; textAlignment = View.TEXT_ALIGNMENT_CENTER; typeface = ui.medium
    contentDescription = "קוד צבע"
    inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    filters = arrayOf(InputFilter.LengthFilter(9))
    addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: Editable?) { if (hasFocus()) parseHex(s.toString())?.let(onColor) }
    })
}
fun hexOf(c: Int) = "#%06X".format(c and 0xFFFFFF)
fun parseHex(s: String): Int? = s.trim().removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)?.let { it or 0xFF000000.toInt() }

/** "Make your own theme": three colors, chosen by eye, from a palette or by chance, on a live keyboard. */
class StudioScreen(a: SettingsActivity) : Screen(a, Cat.STUDIO) {
    private val saved = StudioColors.parse(prefs.customTheme)
    var colors = saved ?: StudioColors.START; private set
    private var part = 0
    private val shown = ArrayList<StudioColors>() // for "back" after a surprise
    private lateinit var stage: PreviewStage
    private lateinit var picker: HsvPicker
    private lateinit var hex: EditText
    private lateinit var tabs: Segmented<Int>
    private lateinit var warn: LinearLayout
    private lateinit var parts: List<ColorDot>
    private var cards: List<ThemeCard> = emptyList()
    private val changed get() = colors != (saved ?: StudioColors.START)

    override fun pinned(): View {
        stage = PreviewStage(ui, a.previewScale()); stage.show(prefs, colors.theme(), null, false)
        return stage
    }

    override fun returned() {}
    fun restore(c: StudioColors) = apply(c)

    private fun current() = when (part) { 0 -> colors.bg; 1 -> colors.key; else -> colors.accent }

    override fun build() {
        val c = ui.card().apply { setPaddingRelative(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16)); showDividers = 0 }
        tabs = Segmented(ui, listOf(0 to "רקע", 1 to "מקשים", 2 to "הדגשה"), part) { part = it; sync() }
        c.addView(tabs)
        picker = HsvPicker(ui) { put(it, fromPicker = true) }
        c.addView(picker, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(14) })
        val r = ui.row()
        parts = listOf("רקע", "מקשים", "הדגשה").mapIndexed { i, n -> ColorDot(ui, 0, false, "הצבע של: $n") { part = i; tabs.select(i); sync() }.also { r.addView(it) } }
        hex = hexField(ui) { put(it, fromHex = true) }
        r.addView(hex, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(12) })
        c.addView(r)
        warn = ui.row().apply { background = ui.round(ui.warnSoft, 16f); setPaddingRelative(ui.dp(14), ui.dp(8), ui.dp(8), ui.dp(8)) }
        c.addView(warn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(12) })
        body.addView(c, top(4))

        val b = ui.row()
        b.addView(ui.button("הפתע אותי", icon = "dice") { apply(StudioColors.surprise(Random.Default)) }, LinearLayout.LayoutParams(0, -2, 1f))
        b.addView(ui.button("שמירה ושימוש", Ui.Kind.PRIMARY) { save() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(10) })
        body.addView(b, top(14))

        heading("פלטות מוכנות")
        val g = CellGrid(ui.ctx, if (a.wide()) 5 else 3, ui.dp(12))
        cards = StudioColors.PALETTES.map { (name, col) -> ThemeCard(ui, col.theme(), name, 0.66f) { apply(col) }.also { g.addView(it) } }
        body.addView(g, top(0))
        sync()
    }

    private fun put(c: Int, fromPicker: Boolean = false, fromHex: Boolean = false) {
        colors = when (part) { 0 -> colors.copy(bg = c); 1 -> colors.copy(key = c); else -> colors.copy(accent = c) }
        sync(picker = !fromPicker, hexText = !fromHex)
    }

    private fun apply(c: StudioColors) { colors = c; sync(reveal = true) }

    private fun sync(picker: Boolean = true, hexText: Boolean = true, reveal: Boolean = false) {
        if (picker) this.picker.set(current())
        if (hexText) hex.setText(hexOf(current()))
        parts.forEachIndexed { i, d -> d.color = listOf(colors.bg, colors.key, colors.accent)[i]; d.isSelected = i == part }
        cards.forEachIndexed { i, t -> t.isSelected = StudioColors.PALETTES[i].second == colors }
        stage.show(prefs, colors.theme(), null, reveal)
        val bad = colors.problems()
        if (bad.isEmpty()) { warn.visibility = View.GONE; return }
        val fresh = warn.tag != bad
        warn.visibility = View.VISIBLE
        if (!fresh) return
        warn.tag = bad; warn.removeAllViews()
        warn.addView(IconView(ui.ctx, "warn", ui.warn, ui.dp(22)))
        warn.addView(ui.text(bad.joinToString("\n") { it.text }, 14f, ui.warn, ui.medium), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(10); marginEnd = ui.dp(8) })
        warn.addView(ui.chip("תיקון", false) { apply(colors.fixed()) })
        warn.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    fun save() {
        prefs.customTheme = colors.save()
        prefs.accentColor = 0 // the theme has its own accent; an older override would hide it
        a.pickTheme(Themes.CUSTOM_ID)
        // The board must look like the preview: a photo would cover the chosen background (it stays saved).
        a.toast(if (prefs.bgImageOn) "הערכה שלך פעילה. תמונת הרקע כובתה" else "הערכה שלך פעילה")
        prefs.bgImageOn = false
        a.leave()
    }

    override fun interceptBack(): Boolean {
        if (!changed) return false
        Sheet(ui, "לשמור את הערכה?").button("שמירה", Ui.Kind.PRIMARY) { save(); true }.button("בלי לשמור") { a.leave(); true }.show()
        return true
    }
}
