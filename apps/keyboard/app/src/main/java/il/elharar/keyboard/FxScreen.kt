package il.elharar.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.os.Vibrator
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.min

/**
 * A small live keyboard for trying effects, sounds, vibration and the companion: the real strip, keys and layer, scaled
 * down as one. It types nothing. Presses go through [KeyFeel], exactly as in the keyboard itself.
 */
@SuppressLint("ViewConstructor")
class FxBoard(private val ui: Ui, private val prefs: Prefs, private val scale: Float) : FrameLayout(ui.ctx) {
    private val fullW = ui.ctx.resources.displayMetrics.let { min(it.widthPixels, it.heightPixels) }
    val feel = KeyFeel(ui.ctx, prefs)
    private val bar = TopBar(ui.ctx)
    val kb = KeyboardView(ui.ctx, null)
    private val inner = FrameLayout(ui.ctx).apply { layoutDirection = LAYOUT_DIRECTION_LTR; pivotX = 0f; pivotY = 0f }
    private val clip = Path(); private val radius = ui.dp(18f)
    private var typed = 0

    init {
        layoutDirection = LAYOUT_DIRECTION_LTR
        val col = LinearLayout(ui.ctx).apply { orientation = LinearLayout.VERTICAL; addView(feel.attach(kb, bar), LinearLayout.LayoutParams(fullW, -2)); addView(kb, LinearLayout.LayoutParams(fullW, -2)) }
        inner.addView(col, LayoutParams(fullW, -2)); feel.layerOn(inner)
        inner.scaleX = scale; inner.scaleY = scale; addView(inner)
        kb.listener = object : KeyboardListener {
            override fun onPress(key: Key) = feel.press(key)
            override fun onKey(key: Key) { if (key.code == Codes.ENTER) feel.sent() else if (key.code == Codes.SPACE) { if (++typed % 3 == 0) feel.finished(WORDS[typed / 3 % WORDS.size]) } }
            override fun onText(text: String) {}
            override fun onDeleteRepeat(count: Int) = feel.deleting(count)
            override fun onCursorDrag(steps: Int) {}; override fun onShiftLongPress() {}; override fun onShiftChordRelease() {}
            override fun onLangLongPress() {}; override fun onGlide(points: List<android.graphics.PointF>) {}
        }
        kb.glideEnabled = false; kb.popupPreview = false
        bar.setItems(listOf(BarItem(icon = "grid", style = BarStyle.ICON), BarItem("שלומי", weight = 1f), BarItem("שלום", style = BarStyle.BEST, weight = 1.2f), BarItem("שלוש", weight = 1f)))
        // For TalkBack the choices below say it all; here there is one line and not 40 dead keys.
        inner.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        contentDescription = "מקלדת קטנה לניסיון"
    }

    fun show(theme: KbTheme, photo: Bitmap?) {
        val t = if (prefs.artOn) theme else theme.copy(art = null)
        bar.theme = t; kb.theme = t; inner.setBackgroundColor(t.bgBottom)
        kb.layout = Layouts.hebrew(false, deleteTop = prefs.deleteTop); kb.keyShape = prefs.keyShape; kb.showHints = false
        kb.borderless = prefs.borderless && !prefs.contrast; kb.labelSize = prefs.labelSizePct / 100f; kb.animations = prefs.animations; bar.animations = false
        kb.bgOffsetY = bar.barHeight(); kb.bgImage = photo; bar.bgImage = photo; bar.bgTotalHeight = bar.barHeight() + kb.desiredHeight()
        feel.apply(t, false); feel.show()
    }

    private var script: Runnable? = null
    /** Types a few letters by itself, to show what was just chosen; [enter] also sends. */
    fun demo(enter: Boolean = false) {
        stopDemo()
        val chars = listOf("ד", "ח", "ב", "ל") + if (enter) listOf("↵") else emptyList(); var i = 0; var waited = 0
        script = object : Runnable {
            override fun run() {
                // A sound that is chosen for the first time is being made now.
                if (i == 0 && !feel.soundReady() && waited++ < 25) { postDelayed(this, 100); return }
                if (i >= chars.size * 2) { script = null; return }
                kb.rowUnitPx() // (works out where the keys are)
                val kg = kb.keys.firstOrNull { if (chars[i / 2] == "↵") it.key.code == Codes.ENTER else it.key.label == chars[i / 2] }
                if (kg != null) { val t = SystemClock.uptimeMillis(); val e = MotionEvent.obtain(t, t, if (i % 2 == 0) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_UP, kg.rect.centerX(), kg.rect.centerY(), 0); kb.onTouchEvent(e); e.recycle() }
                i++; postDelayed(this, if (i % 2 == 0) 170 else 70)
            }
        }.also { postDelayed(it, 180) }
    }
    private fun stopDemo() { script?.let { removeCallbacks(it); kb.cancelAll() }; script = null }
    fun close() { stopDemo(); feel.release() }

    /** A finger of the user takes over from the demonstration. The page must not scroll away under it. */
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean { if (e.actionMasked == MotionEvent.ACTION_DOWN) { stopDemo(); parent?.requestDisallowInterceptTouchEvent(true) }; return false }

    override fun onMeasure(ws: Int, hs: Int) {
        inner.measure(MeasureSpec.makeMeasureSpec(fullW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val h = inner.getChildAt(0).measuredHeight
        inner.measure(MeasureSpec.makeMeasureSpec(fullW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        setMeasuredDimension((fullW * scale).toInt(), (h * scale).toInt())
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        inner.layout(0, 0, inner.measuredWidth, inner.measuredHeight)
        clip.reset(); clip.addRoundRect(0f, 0f, (r - l).toFloat(), (b - t).toFloat(), radius, radius, Path.Direction.CW)
    }
    override fun dispatchDraw(c: Canvas) { c.save(); c.clipPath(clip); super.dispatchDraw(c); c.restore() }

    private companion object { val WORDS = listOf("אהבה", "פיצה", "כלב", "מסיבה") }
}

/** One choice as a small picture with its name. [picture] draws it around (0,0), given the size of a dp. */
@SuppressLint("ViewConstructor")
class FxTile(private val ui: Ui, private val label: String, private val picture: (Canvas, Float) -> Unit, onClick: () -> Unit) : View(ui.ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF()
    private val name = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val size = ui.dp(13.5f) * resources.configuration.fontScale.coerceAtMost(1.5f)
    init { contentDescription = label; setOnClickListener { onClick() }; Ui.asRadio(this) { isSelected }; background = ui.ripple(null, 18f) }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (ui.dp(66f) + size * 2.1f).toInt())
    override fun setSelected(s: Boolean) { super.setSelected(s); invalidate() }
    override fun onDraw(c: Canvas) {
        val g = ui.dp(2f); r.set(g, g, width - g, height - g); val rad = ui.dp(18f)
        p.style = Paint.Style.FILL; p.color = if (isSelected) ui.soft else ui.card; c.drawRoundRect(r, rad, rad, p)
        if (isSelected) { p.style = Paint.Style.STROKE; p.strokeWidth = ui.dp(2.5f); p.color = ui.accent; c.drawRoundRect(r, rad, rad, p); p.style = Paint.Style.FILL }
        c.save(); c.clipRect(r.left, r.top, r.right, height - size * 1.95f); c.translate(width / 2f, ui.dp(37f)); picture(c, ui.dp(1f)); c.restore()
        name.typeface = if (isSelected) ui.bold else ui.medium; name.color = if (isSelected) ui.accent else ui.text; name.textSize = size
        val w = name.measureText(label); val room = width - ui.dp(10f); if (w > room) name.textSize = size * room / w
        c.drawText(label, width / 2f, height - size * 0.95f, name)
    }
}

/** "אפקטים וצלילים": everything that makes the keys feel alive, with a live board on top to try it on. */
class FxScreen(a: SettingsActivity) : Screen(a, Cat.FX) {
    private var board: FxBoard? = null

    override fun pinned(): View {
        val b = FxBoard(ui, prefs, a.previewScale()); board = b; b.show(a.theme(), a.photo())
        return FrameLayout(ui.ctx).apply { setPaddingRelative(0, ui.dp(6), 0, ui.dp(12)); addView(b, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)) }
    }
    override fun returned() { board?.show(a.theme(), a.photo()); rebuild() }
    override fun onLeave() { board?.close(); board = null }

    private fun changed(enter: Boolean = false) { board?.show(a.theme(), a.photo()); board?.demo(enter) }

    /** A grid of pictures of which one is chosen. */
    private fun <T> choices(key: String, items: List<T>, current: () -> T, name: (T) -> String, picture: (T, Canvas, Float) -> Unit, pick: (T) -> Unit) {
        val g = CellGrid(ui.ctx, if (a.wide()) 6 else if (a.bigText()) 2 else 4, ui.dp(6)); val tiles = ArrayList<FxTile>()
        fun mark() { for ((i, t) in tiles.withIndex()) t.isSelected = items[i] == current() }
        for (it in items) FxTile(ui, name(it), { c, dp -> picture(it, c, dp) }) { pick(it); mark() }.let { t -> tiles += t; g.addView(t) }
        mark(); body.addView(g, top(0)); anchors[key] = g
    }

    override fun build() {
        val why = when {
            !prefs.animations -> "האנימציות כבויות במקלדת, ולכן אין אפקטים. אפשר להדליק אותן במסך מראה, מקשים."
            !android.animation.ValueAnimator.areAnimatorsEnabled() -> "האנימציות כבויות בהגדרות הטלפון, ולכן אין אפקטים."
            KeyFeel.saving(a) -> "הטלפון חוסך סוללה, ולכן האפקטים נחים עכשיו. הם יחזרו לבד."
            else -> null
        }
        if (why != null) card { note(why, ui.warn) }

        val t = a.theme(); val own = Fx.forTheme(t).let { id -> Fx.ALL.firstOrNull { it.id == id } }
        text("אפקט בלחיצה", if (own != null) "לערכת ${t.name} מתאים: ${own.name}" else "לערכת ${t.name} אין אפקט משלה. אפשר לבחור אחד:")
        choices("fx", listOf(Fx.THEME, Fx.NONE) + Fx.ALL.map { it.id }, { prefs.keyFx }, { id -> when (id) { Fx.THEME -> "לפי הערכה"; Fx.NONE -> "בלי"; else -> Fx.ALL.first { it.id == id }.name } },
            { id, c, dp -> when (id) { Fx.THEME -> Glyphs.draw(c, "palette", 0f, 0f, 30 * dp, ui.accent); Fx.NONE -> none(c, dp); else -> still(id, c, dp) } }) { prefs.keyFx = it; changed() }
        card { toggle("fx_moments", "גל על המקשים בשליחה, אימוג'י שעולה ממילה שנגמרה, וחגיגה קטנה אחרי 100 מילים ביום. עובד כשיש אפקט או חבר.", prefs.fxMoments) { prefs.fxMoments = it; board?.show(a.theme(), a.photo()); if (it) board?.demo(true) } }

        text("חבר למקלדת", "יושב בקצה שורת ההצעות ומגיב להקלדה. לחיצה עליו: תעלול. הוא לא קורא מה כותבים, ובסיסמאות הוא מכסה את העיניים.")
        val art = BuddyArt(); val pose = Pose()
        choices("buddy", listOf("") + Buddies.ALL.map { it.id }, { prefs.buddy }, { if (it.isEmpty()) "בלי" else Buddies.name(it) },
            { id, c, dp -> if (id.isEmpty()) none(c, dp) else { c.scale(1.22f * dp, 1.22f * dp); c.translate(-20f, -21.5f); art.draw(c, id, pose) } }) { prefs.buddy = it; changed(enter = true) }

        text("צליל", "עובד גם כשצלילי המגע של הטלפון כבויים")
        choices("sound_pack", listOf("") + SoundPacks.ALL.map { it.id }, { if (prefs.sound) SoundPacks.byId(prefs.soundPack).id else "" }, { if (it.isEmpty()) "שקט" else SoundPacks.byId(it).name },
            { id, c, dp -> if (id.isEmpty()) none(c, dp) else SoundIcons.draw(c, id, dp, ui.accent) }) { if (it.isEmpty()) prefs.sound = false else { prefs.soundPack = it; prefs.sound = true }; changed() }

        text("תחושת הרטט", null)
        card {
            val row = ui.column().apply { setPaddingRelative(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14)) }
            val seg = Segmented(ui, KeyVibe.ALL, prefs.vibrateFeel) { prefs.vibrateFeel = it; prefs.vibrate = true; changed(enter = true) }
            row.addView(seg); addView(row); anchors["vibrate_feel"] = row
            val v = a.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (v != null && !v.hasAmplitudeControl()) note("הטלפון הזה לא יודע לרטוט חלש או חזק, ולכן חלק מהסוגים ירגישו דומים.")
            link(null, "כיבוי והדלקה, עוצמת הצליל ועוצמת הרטט", "קול ורטט", "sound") { a.open(Cat.FEEL) }
        }
    }

    private fun text(title: String, sub: String?) { heading(title); if (sub != null) body.addView(ui.text(sub, 13.5f, ui.sub).apply { setPaddingRelative(ui.dp(4), 0, ui.dp(4), ui.dp(10)) }) }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private fun none(c: Canvas, dp: Float) { p.color = ui.sub; p.strokeWidth = 2 * dp; c.drawCircle(0f, 0f, 11 * dp, p); c.drawLine(-7.6f * dp, 7.6f * dp, 7.6f * dp, -7.6f * dp, p) }

    private val stills = HashMap<String, KeyFx>()
    private val cap = Paint(Paint.ANTI_ALIAS_FLAG)
    /** An effect caught in the middle, over a small key. */
    private fun still(id: String, c: Canvas, dp: Float) {
        cap.color = Ui.blend(ui.field, if (ui.night) ui.text else ui.sub, 0.12f); c.drawRoundRect(-12 * dp, -13 * dp, 12 * dp, 13 * dp, 5 * dp, 5 * dp, cap)
        c.scale(0.62f, 0.62f)
        // (shifted by a constant: age 0 is time 1000)
        stills.getOrPut(id) { KeyFx(dp).also { it.setup(Fx.ALL.indexOfFirst { e -> e.id == id }, if (ui.night) Themes.ALL[0] else Themes.ALL.first { t -> t.id == "light" }) } }.let { fx -> fx.clear(); fx.replay(); fx.press(0f, if (id in RISING) 14 * dp else 0f, 21 * dp, 1000L); fx.draw(c, 1000L + if (id == "fire") 125 else 150) }
    }
    private companion object { val RISING = setOf("bubble", "heart", "fire", "confetti", "block") }
}

/** Small pictures for the sound packs, drawn around (0,0). */
object SoundIcons {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path(); private val r = RectF()
    fun draw(c: Canvas, id: String, dp: Float, color: Int) {
        c.save(); c.scale(dp * 1.35f, dp * 1.35f); p.color = color; p.strokeWidth = 1.7f; p.style = Paint.Style.STROKE; path.reset()
        when (id) {
            "click" -> { r.set(-8f, -3f, 8f, 9f); c.drawRoundRect(r, 3f, 3f, p); for ((x, y, x2, y2) in listOf(floatArrayOf(0f, -6f, 0f, -10f), floatArrayOf(-6f, -6f, -8.4f, -9f), floatArrayOf(6f, -6f, 8.4f, -9f))) c.drawLine(x, y, x2, y2, p) }
            "type" -> { r.set(-6f, -10f, 6f, -2f); c.drawRect(r, p); c.drawLine(-10f, -2f, 10f, -2f, p); path.moveTo(-8f, -2f); path.lineTo(-10f, 9f); path.lineTo(10f, 9f); path.lineTo(8f, -2f); c.drawPath(path, p); p.style = Paint.Style.FILL; for (k in 0..6) c.drawCircle(-5.4f + (k % 4) * 3.6f + (if (k > 3) 1.8f else 0f), 2f + (k / 4) * 3.6f, 1.1f, p) }
            "mech" -> { path.moveTo(-6f, -8f); path.lineTo(6f, -8f); path.lineTo(9f, 4f); path.lineTo(-9f, 4f); path.close(); c.drawPath(path, p); c.drawLine(-9f, 4f, -9f, 9f, p); c.drawLine(9f, 4f, 9f, 9f, p); c.drawLine(-9f, 9f, 9f, 9f, p); c.drawLine(-3f, 4f, -3f, 9f, p); c.drawLine(3f, 4f, 3f, 9f, p) }
            "bubble" -> { c.drawCircle(-3f, 2.4f, 6.6f, p); c.drawCircle(6.6f, -5.4f, 3.4f, p); r.set(-7f, -1.6f, 1f, 6.4f); c.drawArc(r, 185f, 60f, false, p) }
            "bit" -> { path.moveTo(-10f, 4f); path.lineTo(-6f, 4f); path.lineTo(-6f, -6f); path.lineTo(-1f, -6f); path.lineTo(-1f, 6f); path.lineTo(4f, 6f); path.lineTo(4f, -6f); path.lineTo(9f, -6f); path.lineTo(9f, 4f); c.drawPath(path, p) }
            "drum" -> { r.set(-9f, -4f, 9f, 2f); c.drawOval(r, p); path.moveTo(-9f, -1f); path.lineTo(-9f, 6f); path.quadTo(0f, 11.4f, 9f, 6f); path.lineTo(9f, -1f); c.drawPath(path, p); c.drawLine(-2f, -2f, -8f, -10f, p); c.drawLine(3f, -2f, 9f, -10f, p) }
            "piano" -> { r.set(-9.6f, -8f, 9.6f, 8f); c.drawRoundRect(r, 2f, 2f, p); c.drawLine(-3.2f, 1f, -3.2f, 8f, p); c.drawLine(3.2f, 1f, 3.2f, 8f, p); p.style = Paint.Style.FILL; c.drawRect(-5.2f, -8f, -1.2f, 1.4f, p); c.drawRect(1.2f, -8f, 5.2f, 1.4f, p) }
            "water" -> { path.moveTo(0f, -10f); path.cubicTo(2f, -5f, 6f, -2.6f, 6f, 1.4f); path.cubicTo(6f, 8.4f, -6f, 8.4f, -6f, 1.4f); path.cubicTo(-6f, -2.6f, -2f, -5f, 0f, -10f); path.close(); c.drawPath(path, p); r.set(-10f, 6.6f, 10f, 11f); c.drawArc(r, 20f, 140f, false, p) }
            "wood" -> { for (k in 0..3) { r.set(-10f + k * 5.2f, -8f + k * 1.3f, -5.8f + k * 5.2f, 8f - k * 1.3f); c.drawRoundRect(r, 1.4f, 1.4f, p) } }
        }
        c.restore()
    }
}
