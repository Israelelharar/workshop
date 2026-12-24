package il.elharar.keyboard

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Colors, type scale and controls of the settings app. The recurring motif is the thing the app is about: a key.
 * Icons sit on little keycaps and buttons are keycaps that go down when pressed ([CapDrawable]).
 */
class Ui(val ctx: Context) {
    val night = Themes.isNight(ctx)
    private fun c(light: Long, dark: Long) = (if (night) dark else light).toInt()

    val bg = c(0xFFF2F4F9, 0xFF0B0D12)
    val card = c(0xFFFFFFFF, 0xFF161A22)
    val field = c(0xFFEDF0F6, 0xFF222835)
    val text = c(0xFF0F1420, 0xFFF1F3F8)
    val sub = c(0xFF596275, 0xFF9DA6B8)
    val line = c(0xFFE8EBF2, 0xFF262C38)
    val accent = c(0xFF2459E6, 0xFF86ABFF)
    val onAccent = c(0xFFFFFFFF, 0xFF0A1533)
    val soft = c(0xFFE7EDFF, 0xFF1D2A4A)
    val ok = c(0xFF107A55, 0xFF56D3A3)
    val okSoft = c(0xFFDFF5EB, 0xFF12302A)
    val danger = c(0xFFC22F36, 0xFFFF8A8D)
    val dangerSoft = c(0xFFFDE9E9, 0xFF3A1D22)
    val warn = c(0xFF8A5200, 0xFFF3BE6A)
    val warnSoft = c(0xFFFFF1D9, 0xFF33270F)

    val regular: Typeface = Themes.uiFont(ctx)
    val medium: Typeface = weight(ctx, 500)
    val bold: Typeface = weight(ctx, 700)
    val black: Typeface = weight(ctx, 800)

    private val dm = ctx.resources.displayMetrics
    fun dp(v: Float) = v * dm.density
    fun dp(v: Int) = (v * dm.density + 0.5f).toInt()

    /** Control animations: the user's switch in the look screen, and the phone's own "no animations" setting. */
    val animate: Boolean get() = Prefs(ctx).animations && ValueAnimator.areAnimatorsEnabled()

    fun text(s: CharSequence, size: Float, color: Int = text, tf: Typeface = regular): TextView = FitText(ctx).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color); typeface = tf
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START; includeFontPadding = false
        setLineSpacing(0f, 1.18f)
        textDirection = View.TEXT_DIRECTION_ANY_RTL // a Hebrew line that starts with "Shift" is still a Hebrew line
    }

    fun round(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius) }

    fun ripple(content: Drawable?, radius: Float): Drawable =
        RippleDrawable(ColorStateList.valueOf((text and 0xFFFFFF) or 0x1C000000), content, round(Color.WHITE, radius))

    fun column() = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    fun row() = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    /** A group of settings: a rounded sheet with hairlines between its rows. */
    fun card() = column().apply {
        background = round(card, 24f)
        clipToOutline = true
        dividerDrawable = InsetDrawable(object : ColorDrawable(line) { override fun getIntrinsicHeight() = dp(1) }, dp(18), 0, dp(18), 0)
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
    }

    enum class Kind { PRIMARY, SOFT, DANGER }

    /** A button shaped like a key: it has an edge below and moves down under the finger. At least 48dp tall. */
    fun button(label: String, kind: Kind = Kind.SOFT, icon: String? = null, onClick: () -> Unit) = KeyButton(this, icon).apply {
        text = label
        val (face, fg) = when (kind) {
            Kind.PRIMARY -> accent to onAccent
            Kind.SOFT -> soft to accent
            Kind.DANGER -> dangerSoft to danger
        }
        style(face, fg)
        setOnClickListener { onClick() }
    }

    /** A round 48dp icon button. */
    fun iconButton(icon: String, label: String, color: Int = text, size: Float = 22f, onClick: () -> Unit) = IconView(ctx, icon, color, dp(size).toInt()).apply {
        contentDescription = label
        background = ripple(null, 24f)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
    }

    fun chip(label: String, selected: Boolean, onClick: () -> Unit) = TextView(ctx).apply {
        text = label; textSize = 14f; includeFontPadding = false; gravity = Gravity.CENTER
        minHeight = dp(48); minWidth = dp(48); setPaddingRelative(dp(18), 0, dp(18), 0)
        setOnClickListener { onClick() }
        styleChip(this, selected)
        asRadio(this) { isSelected }
    }

    fun styleChip(v: TextView, selected: Boolean) {
        v.isSelected = selected
        v.typeface = if (selected) bold else medium
        v.setTextColor(if (selected) onAccent else text)
        v.background = InsetDrawable(ripple(round(if (selected) accent else card, 18f), 18f), dp(3), dp(6), dp(3), dp(6))
        v.setPaddingRelative(dp(18), 0, dp(18), 0)
    }

    fun edit(hint: String, value: String, password: Boolean = false, multi: Boolean = false) = EditText(ctx).apply {
        setText(value); this.hint = hint; textSize = 15.5f; setTextColor(this@Ui.text); setHintTextColor(sub); typeface = regular
        background = round(field, 16f)
        setPaddingRelative(dp(16), dp(14), dp(16), dp(14)); minHeight = dp(52)
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        inputType = when {
            password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            multi -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            else -> InputType.TYPE_CLASS_TEXT
        }
        typeface = regular // the password type switches to monospace
        if (multi) { minLines = 2; gravity = Gravity.TOP or Gravity.START }
        if (password) { isSaveEnabled = false; importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO } // a key never leaves the field
    }

    companion object {
        private val weights = HashMap<Int, Typeface>()

        /** Heebo is a variable font: the headings use its real heavy weights, not a faked bold. */
        fun weight(ctx: Context, w: Int): Typeface = weights.getOrPut(w) {
            try { Typeface.Builder(ctx.assets, "fonts/heebo.ttf").setFontVariationSettings("'wght' $w").build() } catch (_: Exception) { null }
                ?: Typeface.create(Themes.uiFont(ctx), if (w >= 600) Typeface.BOLD else Typeface.NORMAL)
        }

        fun blend(a: Int, b: Int, f: Float) = KeyboardView.blend(a, b, f)

        /** TalkBack: announce [v] as one of a set of choices. */
        fun asRadio(v: View, selected: () -> Boolean) = asChoice(v, "android.widget.RadioButton", selected)

        fun asChoice(v: View, cls: String, on: () -> Boolean) {
            v.accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = cls; info.isCheckable = true; info.isChecked = on()
                }
            }
        }

        /** TalkBack: [v] is a button; [long] names what a long press does. */
        fun asButton(v: View, long: String? = null) {
            v.accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info); info.className = "android.widget.Button"
                    if (long != null) info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, long))
                }
            }
        }

        fun heading(v: View) { if (Build.VERSION.SDK_INT >= 28) v.isAccessibilityHeading = true }
    }
}

/** A keycap: a face over a darker edge. In the pressed state the face goes down onto the edge. */
class CapDrawable(private val face: Int, private val radius: Float, private val depth: Float, night: Boolean = false, private val edge: Int = Ui.blend(face, Color.BLACK, if (night) 0.35f else 0.2f)) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var shade: Shader? = null
    var pressed = false; private set
    override fun isStateful() = true
    override fun onStateChange(state: IntArray): Boolean {
        val now = state.contains(android.R.attr.state_pressed)
        if (now == pressed) return false
        pressed = now; invalidateSelf(); return true
    }
    override fun onBoundsChange(b: android.graphics.Rect) {
        shade = LinearGradient(0f, b.top.toFloat(), 0f, b.bottom.toFloat(), Ui.blend(face, Color.WHITE, 0.10f), face, Shader.TileMode.CLAMP)
    }
    override fun draw(c: Canvas) {
        val b = bounds
        p.shader = null; p.color = edge
        r.set(b.left.toFloat(), b.top + depth, b.right.toFloat(), b.bottom.toFloat())
        c.drawRoundRect(r, radius, radius, p)
        p.shader = shade
        val dy = if (pressed) depth else 0f
        r.set(b.left.toFloat(), b.top + dy, b.right.toFloat(), b.bottom - depth + dy)
        c.drawRoundRect(r, radius, radius, p)
        p.shader = null
    }
    override fun setAlpha(a: Int) { p.alpha = a }
    override fun setColorFilter(f: android.graphics.ColorFilter?) { p.colorFilter = f }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

@SuppressLint("ViewConstructor", "AppCompatCustomView")
class KeyButton(private val ui: Ui, private val icon: String?) : FitText(ui.ctx) {
    private val depth = ui.dp(3f)
    private var fg = 0
    init {
        textSize = 15f; typeface = ui.bold; gravity = Gravity.CENTER; includeFontPadding = false
        minHeight = ui.dp(50); minWidth = ui.dp(64)
        setPaddingRelative(ui.dp(if (icon != null) 44 else 18), ui.dp(6), ui.dp(18), ui.dp(6) + depth.toInt())
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info); info.className = "android.widget.Button"
            }
        }
    }
    fun style(face: Int, fg: Int) {
        this.fg = fg; setTextColor(fg)
        // Pale keys get an edge in their own hue; plain darkening would look like a grey smudge.
        background = if (Contrast.ratio(face, ui.card) < 2) CapDrawable(face, ui.dp(16f), depth, edge = Ui.blend(face, fg, if (ui.night) 0.16f else 0.28f)) else CapDrawable(face, ui.dp(16f), depth, ui.night)
    }
    override fun setEnabled(enabled: Boolean) { super.setEnabled(enabled); alpha = if (enabled) 1f else 0.45f }
    override fun onDraw(c: Canvas) {
        c.save()
        if (isPressed) c.translate(0f, depth)
        super.onDraw(c)
        if (icon != null) {
            // Next to the text (which is centered in what is left of the icon), on its start side.
            val tw = layout?.let { l -> (0 until l.lineCount).maxOfOrNull { l.getLineWidth(it) } } ?: 0f
            val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
            val mid = paddingLeft + (width - paddingLeft - paddingRight) / 2f
            val x = if (rtl) mid + tw / 2 + ui.dp(17f) else mid - tw / 2 - ui.dp(17f)
            Glyphs.draw(c, icon, x, (height - depth) / 2f, ui.dp(19f), fg)
        }
        c.restore()
    }
}

/** Text that gets smaller (to 45% at most) when its longest word is wider than the view, so large text never breaks inside a word. */
open class FitText(context: Context) : TextView(context) {
    private var full = 0f
    private var fitted = 0f
    private val measure = Paint()
    override fun onMeasure(ws: Int, hs: Int) {
        if (textSize != fitted) full = textSize // set from outside
        val s = text
        if (MeasureSpec.getMode(ws) != MeasureSpec.UNSPECIFIED && s.length in 1..200) {
            val room = MeasureSpec.getSize(ws) - compoundPaddingLeft - compoundPaddingRight
            val words = s.split(' ', '\n')
            measure.set(paint); measure.textSize = full
            while (room > 0 && measure.textSize > full * 0.45f && words.any { measure.measureText(it) > room }) measure.textSize *= 0.96f
            if (measure.textSize != textSize) setTextSize(TypedValue.COMPLEX_UNIT_PX, measure.textSize)
            fitted = textSize
        }
        super.onMeasure(ws, hs)
    }
}

/** The settings app's own line icons, on the same 24x24 grid as [Icons] (which draws all other names). */
object Glyphs {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val r = RectF()

    fun draw(c: Canvas, name: String, cx: Float, cy: Float, size: Float, color: Int) {
        if (name !in OWN) { Icons.draw(c, name, cx, cy, size, color); return }
        val s = size / 24f
        c.save(); c.translate(cx - size / 2, cy - size / 2); c.scale(s, s)
        p.color = color; p.strokeWidth = 1.9f; p.style = Paint.Style.STROKE; path.reset()
        when (name) {
            "sound" -> {
                path.moveTo(4f, 9.5f); path.lineTo(7.5f, 9.5f); path.lineTo(12f, 5.5f); path.lineTo(12f, 18.5f); path.lineTo(7.5f, 14.5f); path.lineTo(4f, 14.5f); path.close()
                r.set(11.5f, 8.5f, 16.5f, 15.5f); path.addArc(r, -55f, 110f)
                r.set(11f, 5f, 21f, 19f); path.addArc(r, -55f, 110f)
                c.drawPath(path, p)
            }
            "spell" -> { // a line of text with a tick under it
                c.drawLine(4f, 6f, 20f, 6f, p); c.drawLine(12f, 11f, 20f, 11f, p)
                path.moveTo(4f, 15.5f); path.lineTo(8.5f, 20f); path.lineTo(17f, 14.5f); c.drawPath(path, p)
            }
            "bolt" -> {
                path.moveTo(13.5f, 2.5f); path.lineTo(5f, 13.5f); path.lineTo(11f, 13.5f); path.lineTo(10f, 21.5f); path.lineTo(19f, 10f); path.lineTo(12.8f, 10f); path.close()
                c.drawPath(path, p)
            }
            "box" -> { // backup: into the box
                path.moveTo(4f, 14f); path.lineTo(4f, 18f); path.quadTo(4f, 20.5f, 6.5f, 20.5f); path.lineTo(17.5f, 20.5f); path.quadTo(20f, 20.5f, 20f, 18f); path.lineTo(20f, 14f)
                path.moveTo(12f, 3.5f); path.lineTo(12f, 15f); path.moveTo(7.5f, 10.5f); path.lineTo(12f, 15f); path.lineTo(16.5f, 10.5f)
                c.drawPath(path, p)
            }
            "out" -> { // share
                path.moveTo(4f, 14f); path.lineTo(4f, 18f); path.quadTo(4f, 20.5f, 6.5f, 20.5f); path.lineTo(17.5f, 20.5f); path.quadTo(20f, 20.5f, 20f, 18f); path.lineTo(20f, 14f)
                path.moveTo(12f, 15f); path.lineTo(12f, 3.5f); path.moveTo(7.5f, 8f); path.lineTo(12f, 3.5f); path.lineTo(16.5f, 8f)
                c.drawPath(path, p)
            }
            "help" -> {
                c.drawCircle(12f, 12f, 9f, p)
                path.moveTo(9.3f, 9.6f); path.cubicTo(9.3f, 5.9f, 14.9f, 6f, 14.7f, 9.6f); path.cubicTo(14.6f, 11.6f, 12f, 11.7f, 12f, 13.9f); c.drawPath(path, p)
                p.style = Paint.Style.FILL; c.drawCircle(12f, 17f, 1.25f, p)
            }
            "info" -> {
                c.drawCircle(12f, 12f, 9f, p); c.drawLine(12f, 11.3f, 12f, 16.5f, p)
                p.style = Paint.Style.FILL; c.drawCircle(12f, 7.8f, 1.25f, p)
            }
            "more" -> { path.moveTo(14.5f, 6f); path.lineTo(8.5f, 12f); path.lineTo(14.5f, 18f); c.drawPath(path, p) } // "go on", in a right-to-left screen
            "plus" -> { c.drawLine(12f, 4.5f, 12f, 19.5f, p); c.drawLine(4.5f, 12f, 19.5f, 12f, p) }
            "dice" -> {
                r.set(4f, 4f, 20f, 20f); c.drawRoundRect(r, 4f, 4f, p); p.style = Paint.Style.FILL
                for ((x, y) in DICE) c.drawCircle(x, y, 1.4f, p)
            }
            "list" -> {
                for (y in 0..2) { c.drawLine(4f, 6.5f + y * 5.5f, 14f, 6.5f + y * 5.5f, p); c.drawPoint(19f, 6.5f + y * 5.5f, p) }
            }
            "warn" -> {
                path.moveTo(12f, 3.8f); path.lineTo(21.2f, 19.8f); path.lineTo(2.8f, 19.8f); path.close(); c.drawPath(path, p)
                c.drawLine(12f, 10f, 12f, 14f, p); p.style = Paint.Style.FILL; c.drawCircle(12f, 16.9f, 1.1f, p)
            }
            "key" -> {
                c.drawCircle(8f, 12f, 4.2f, p); path.moveTo(12.2f, 12f); path.lineTo(21f, 12f); path.lineTo(21f, 15.5f); path.moveTo(17f, 12f); path.lineTo(17f, 14.8f); c.drawPath(path, p)
            }
            "burst" -> { // a key with sparks over it
                r.set(5f, 12f, 19f, 21f); c.drawRoundRect(r, 3f, 3f, p); c.drawLine(12f, 8.6f, 12f, 3f, p); c.drawLine(7.2f, 9f, 4f, 5f, p); c.drawLine(16.8f, 9f, 20f, 5f, p)
            }
            "gift" -> {
                r.set(4f, 8.5f, 20f, 12f); c.drawRoundRect(r, 1f, 1f, p); path.moveTo(5.5f, 12f); path.lineTo(5.5f, 20.5f); path.lineTo(18.5f, 20.5f); path.lineTo(18.5f, 12f)
                path.moveTo(12f, 8.5f); path.lineTo(12f, 20.5f); path.moveTo(12f, 8.5f); path.cubicTo(5f, 8.5f, 7f, 1.5f, 12f, 8.5f); path.cubicTo(17f, 1.5f, 19f, 8.5f, 12f, 8.5f)
                c.drawPath(path, p)
            }
        }
        c.restore()
    }
    private val DICE = listOf(8.3f to 8.3f, 15.7f to 8.3f, 12f to 12f, 8.3f to 15.7f, 15.7f to 15.7f)
    private val OWN = setOf("sound", "spell", "bolt", "box", "out", "help", "info", "more", "plus", "dice", "list", "warn", "key", "gift", "burst")
}

@SuppressLint("ViewConstructor")
class IconView(context: Context, private val icon: String, private val color: Int, private val size: Int) : View(context) {
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(resolveSize(size, w), resolveSize(size, h))
    override fun onDraw(c: Canvas) = Glyphs.draw(c, icon, width / 2f, height / 2f, size.toFloat(), color)
}

/** A colored keycap with an icon: how every category looks, on the home screen and in search. */
@SuppressLint("ViewConstructor")
class CapIcon(ui: Ui, private val icon: String, face: Int, private val size: Int) : View(ui.ctx) {
    private val depth = size * 0.085f
    private val cap = CapDrawable(face, size * 0.29f, depth, ui.night)
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(size, size)
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = cap.setBounds(0, 0, w, h)
    override fun onDraw(c: Canvas) {
        cap.draw(c)
        Glyphs.draw(c, icon, width / 2f, (height - depth) / 2f, size * 0.54f, Color.WHITE)
    }
}

/** On / off switch. Only the picture: the row around it is what is tapped and what TalkBack reads. */
@SuppressLint("ViewConstructor")
class ToggleView(private val ui: Ui) : View(ui.ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pos = 0f
    private var anim: ValueAnimator? = null
    var on = false; private set

    fun set(v: Boolean, animate: Boolean) {
        on = v; anim?.cancel()
        val to = if (v) 1f else 0f
        if (!animate || !isLaidOut) { pos = to; invalidate(); return }
        anim = ValueAnimator.ofFloat(pos, to).apply {
            duration = 180; interpolator = DecelerateInterpolator()
            addUpdateListener { pos = it.animatedValue as Float; invalidate() }; start()
        }
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(ui.dp(52), ui.dp(32))
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val rad = h / 2
        val off = if (ui.night) 0xFF3A4252.toInt() else 0xFFC6CDDB.toInt()
        p.color = Ui.blend(off, ui.accent, pos)
        c.drawRoundRect(0f, 0f, w, h, rad, rad, p)
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val x0 = if (rtl) w - rad else rad; val x1 = if (rtl) rad else w - rad
        val x = x0 + (x1 - x0) * pos
        // The knob is a tiny key too: a face with an edge below it.
        val k = h * 0.375f; val d = ui.dp(1.6f)
        p.color = if (ui.night) Ui.blend(0xFF6D7688.toInt(), 0xFF3F63B8.toInt(), pos) else Ui.blend(0xFF98A1B3.toInt(), 0xFF163C9F.toInt(), pos)
        c.drawRoundRect(x - k, rad - k + d, x + k, rad + k + d * 0.4f, k, k, p)
        p.color = if (ui.night) Ui.blend(0xFFD5DAE4.toInt(), 0xFF0A1533.toInt(), pos) else Color.WHITE
        c.drawRoundRect(x - k, rad - k - d * 0.4f, x + k, rad + k - d, k, k, p)
    }
}

/** Title, explanation and a switch; the whole row toggles. */
@SuppressLint("ViewConstructor")
class SwitchRow(private val ui: Ui, title: String, sub: String?, value: Boolean, private val onChange: SwitchRow.(Boolean) -> Unit) : LinearLayout(ui.ctx) {
    private val sw = ToggleView(ui)
    private val subView: TextView?
    val checked get() = sw.on
    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = ui.dp(64)
        setPaddingRelative(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12))
        background = ui.ripple(null, 0f)
        val t = ui.column()
        t.addView(ui.text(title, 16f, ui.text, ui.medium))
        subView = sub?.let { s -> ui.text(s, 13.5f, ui.sub).also { it.setPaddingRelative(0, ui.dp(4), 0, 0); t.addView(it) } }
        addView(t, LayoutParams(0, -2, 1f).apply { marginEnd = ui.dp(14) })
        addView(sw)
        sw.set(value, false)
        Ui.asChoice(this, "android.widget.Switch") { sw.on }
        setOnClickListener { set(!sw.on); onChange(sw.on) }
    }
    fun set(v: Boolean) = sw.set(v, ui.animate)
}

/** A few choices side by side; the marker slides to the chosen one. Each choice is its own TalkBack item. */
@SuppressLint("ViewConstructor")
class Segmented<T>(private val ui: Ui, private val options: List<Pair<T, String>>, value: T, private val onPick: (T) -> Unit) : LinearLayout(ui.ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var at = max(0, options.indexOfFirst { it.first == value }).toFloat()
    private var anim: ValueAnimator? = null
    var index = at.toInt(); private set
    init {
        orientation = HORIZONTAL
        background = ui.round(ui.field, 16f)
        for ((i, o) in options.withIndex()) addView(FitText(ui.ctx).apply {
            text = o.second; textSize = 14f; gravity = Gravity.CENTER; includeFontPadding = false; maxLines = 2
            setPaddingRelative(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(6)); minHeight = ui.dp(48)
            setOnClickListener { if (i != index) { select(i); onPick(o.first) } }
            Ui.asRadio(this) { i == index }
        }, LayoutParams(0, -1, 1f))
        tint()
    }
    private fun tint() { for (i in 0 until childCount) (getChildAt(i) as TextView).apply {
        val on = i == index; setTextColor(if (on) ui.accent else ui.sub); typeface = if (on) ui.bold else ui.medium } }

    fun select(i: Int) {
        if (i !in options.indices) return
        index = i; tint(); anim?.cancel()
        if (!ui.animate || !isLaidOut) { at = i.toFloat(); invalidate(); return }
        anim = ValueAnimator.ofFloat(at, i.toFloat()).apply {
            duration = 220; interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { at = it.animatedValue as Float; invalidate() }; start()
        }
    }
    fun value(v: T) = select(options.indexOfFirst { it.first == v })

    override fun dispatchDraw(c: Canvas) {
        val a = getChildAt(at.toInt()) ?: return super.dispatchDraw(c)
        val b = getChildAt(min(at.toInt() + 1, childCount - 1)); val f = at - at.toInt()
        val g = ui.dp(4f)
        r.set(a.left + (b.left - a.left) * f + g, g, a.right + (b.right - a.right) * f - g, height - g)
        if (!ui.night) { // a hairline edge, so white on light grey still reads as raised
            p.color = 0xFFD3D9E6.toInt(); r.offset(0f, ui.dp(1f)); c.drawRoundRect(r, ui.dp(12f), ui.dp(12f), p); r.offset(0f, -ui.dp(1f))
        }
        p.color = if (ui.night) 0xFF38435C.toInt() else ui.card
        c.drawRoundRect(r, ui.dp(12f), ui.dp(12f), p)
        super.dispatchDraw(c)
    }
}

/** A slider whose low end is on the start side. [onLive] fires while dragging, [onDone] once at the end. */
@SuppressLint("ViewConstructor")
class SliderView(private val ui: Ui, private val lo: Int, private val hi: Int, value: Int, private val step: Int, private val label: String,
    private val onLive: (Int) -> Unit, private val onDone: (Int) -> Unit) : View(ui.ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var value = value.coerceIn(lo, hi); private set
    private var downX = 0f
    private var dragging = false
    init { isFocusable = true; contentDescription = label }

    fun set(v: Int) { value = v.coerceIn(lo, hi); invalidate() }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), ui.dp(48))
    private val rtl get() = layoutDirection == LAYOUT_DIRECTION_RTL
    private fun inset() = ui.dp(14f)

    override fun onDraw(c: Canvas) {
        val y = height / 2f; val a = inset(); val b = width - inset(); val t = ui.dp(3.5f)
        val f = (value - lo).toFloat() / (hi - lo)
        val x = if (rtl) b - (b - a) * f else a + (b - a) * f
        p.color = ui.field; c.drawRoundRect(a - t, y - t, b + t, y + t, t, t, p)
        p.color = ui.accent
        if (rtl) c.drawRoundRect(x, y - t, b + t, y + t, t, t, p) else c.drawRoundRect(a - t, y - t, x, y + t, t, t, p)
        val k = ui.dp(if (dragging) 14f else 12f)
        p.color = Ui.blend(ui.accent, Color.BLACK, 0.3f); c.drawCircle(x, y + ui.dp(1.8f), k, p)
        p.color = ui.accent; c.drawCircle(x, y, k, p)
        p.color = ui.onAccent; c.drawCircle(x, y, ui.dp(4f), p)
    }

    private fun toValue(x: Float): Int {
        val a = inset(); val f = ((x - a) / (width - 2 * a)).coerceIn(0f, 1f).let { if (rtl) 1 - it else it }
        return (lo + Math.round(f * (hi - lo) / step) * step).coerceIn(lo, hi)
    }
    private fun move(v: Int) { if (v != value) { value = v; invalidate(); onLive(v) } }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> downX = e.x
            MotionEvent.ACTION_MOVE -> {
                // A page scroll that starts on the slider must not change it: only a sideways move takes over.
                if (!dragging && abs(e.x - downX) > ui.dp(6f)) { dragging = true; parent?.requestDisallowInterceptTouchEvent(true) }
                if (dragging) move(toValue(e.x))
            }
            MotionEvent.ACTION_UP -> { move(toValue(e.x)); dragging = false; invalidate(); onDone(value) }
            MotionEvent.ACTION_CANCEL -> { if (dragging) onDone(value); dragging = false; invalidate() }
        }
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, lo.toFloat(), hi.toFloat(), value.toFloat())
        if (value < hi) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        if (value > lo) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }
    override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean {
        val by = max(step, (hi - lo) / 10)
        when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> move((value + by).coerceAtMost(hi))
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> move((value - by).coerceAtLeast(lo))
            else -> return super.performAccessibilityAction(action, args)
        }
        onDone(value); return true
    }
}

/** A round color choice in a 52dp touch area; the chosen one gets a ring and a tick. */
@SuppressLint("ViewConstructor")
class ColorDot(private val ui: Ui, color: Int, selected: Boolean, label: String, private val icon: String? = null, onClick: () -> Unit) : View(ui.ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var color = color; set(v) { field = v; invalidate() }
    init {
        isSelected = selected; contentDescription = label
        setOnClickListener { onClick() }; Ui.asRadio(this) { isSelected }
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(ui.dp(52), ui.dp(52))
    override fun setSelected(s: Boolean) { super.setSelected(s); invalidate() }
    override fun onDraw(c: Canvas) {
        val x = width / 2f; val y = height / 2f
        val r = ui.dp(if (isSelected) 16f else 19f)
        p.style = Paint.Style.FILL; p.color = color; c.drawCircle(x, y, r, p)
        p.style = Paint.Style.STROKE
        if (isSelected) { p.color = color.let { if (Contrast.ratio(it, ui.card) < 1.6) ui.sub else it }; p.strokeWidth = ui.dp(2.5f); c.drawCircle(x, y, ui.dp(21f), p) }
        else { p.color = 0x22808080; p.strokeWidth = ui.dp(1f); c.drawCircle(x, y, r, p) }
        val g = icon ?: if (isSelected) "done" else null
        if (g != null) Glyphs.draw(c, g, x, y, ui.dp(18f), Contrast.best(color))
    }
}

/** Equal-width cells in rows; a row is as tall as its tallest cell. */
@SuppressLint("ViewConstructor")
class CellGrid(context: Context, private val cols: Int, private val gap: Int) : ViewGroup(context) {
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val cw = (w - gap * (cols - 1)) / cols
        var h = 0
        for (row in 0 until (childCount + cols - 1) / cols) {
            val cells = (row * cols until min(childCount, (row + 1) * cols)).map { getChildAt(it) }
            var rh = 0
            for (c in cells) { c.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)); rh = max(rh, c.measuredHeight) }
            for (c in cells) c.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(rh, MeasureSpec.EXACTLY))
            h += rh + if (row > 0) gap else 0
        }
        setMeasuredDimension(w, h)
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val cw = (r - l - gap * (cols - 1)) / cols
        var y = 0
        for (i in 0 until childCount) {
            val col = i % cols
            if (i > 0 && col == 0) y += getChildAt(i - 1).measuredHeight + gap
            val x = (if (rtl) cols - 1 - col else col) * (cw + gap)
            getChildAt(i).let { it.layout(x, y, x + it.measuredWidth, y + it.measuredHeight) }
        }
    }
}

/** A dialog in the app's own look: a rounded card near the bottom, where the thumb is. */
@SuppressLint("ViewConstructor")
class Sheet(private val ui: Ui, title: String, message: String? = null) : Dialog(ui.ctx, R.style.SheetTheme) {
    val body: LinearLayout = ui.column()
    private val buttons = ui.row()
    init {
        val box = ui.column().apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = InsetDrawable(ui.round(ui.card, 28f), ui.dp(12))
            setPaddingRelative(ui.dp(34), ui.dp(34), ui.dp(34), ui.dp(30))
            isFocusableInTouchMode = true
        }
        box.addView(ui.text(title, 20f, ui.text, ui.bold).also { Ui.heading(it) })
        if (message != null) body.addView(ui.text(message, 15f, ui.sub).apply { setPaddingRelative(0, ui.dp(8), 0, 0) })
        box.addView(ScrollView(ui.ctx).apply { addView(body); isVerticalScrollBarEnabled = false }, LinearLayout.LayoutParams(-1, -2, 1f))
        box.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(18) })
        setContentView(box)
        setCanceledOnTouchOutside(true)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(0))
            setGravity(Gravity.BOTTOM)
            setLayout(min(ui.dp(560), ui.ctx.resources.displayMetrics.widthPixels), -2)
            @Suppress("DEPRECATION") setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            if (!ui.animate) setWindowAnimations(0)
        }
    }
    fun add(v: View, top: Int = 12) = apply { body.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(top) }) }

    /** [onClick] returns false to keep the sheet open (e.g. something is missing). */
    fun button(label: String, kind: Ui.Kind = Ui.Kind.SOFT, onClick: () -> Boolean = { true }) = apply {
        buttons.addView(ui.button(label, kind) { if (onClick()) dismiss() }, LinearLayout.LayoutParams(0, -2, 1f).apply { if (buttons.childCount > 0) marginStart = ui.dp(10) })
    }
}

val Configuration.isLandscapeShort: Boolean get() = screenHeightDp < 560
