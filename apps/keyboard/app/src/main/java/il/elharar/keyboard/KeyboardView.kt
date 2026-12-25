package il.elharar.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.SparseArray
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

interface KeyboardListener {
    /** Fired on finger-down for immediate feedback (haptic / sound). */
    fun onPress(key: Key)
    fun onKey(key: Key)
    fun onText(text: String)
    fun onDeleteRepeat(count: Int)
    /** Positive = cursor moved visually right. */
    fun onCursorDrag(steps: Int)
    fun onShiftLongPress()
    fun onShiftChordRelease()
    fun onLangLongPress()
    fun onGlide(points: List<PointF>)
    /** Called every ~100 ms while gliding, for a live preview of the word. */
    fun onGlideProgress(points: List<PointF>) {}
    fun onLangSwipe() {}
    /** A glide was interrupted (cancel / keyboard hidden): drop any live preview. */
    fun onGlideCancel() {}
    /** Sliding left from delete: select this many whole words before the cursor (0 = none). */
    fun onDeleteSwipe(words: Int) {}
    /** The slide from delete ended: delete the selected words ([commit]) or put everything back. */
    fun onDeleteSwipeEnd(commit: Boolean) {}
}

class KeyGeom(val key: Key, val rect: RectF, var hitL: Float, var hitR: Float, val row: Int) {
    /** How the key looks (set with the geometry). */
    var form: KeyForm? = null
    internal var role = KeyRole(key.kind, row, 0)
}

@SuppressLint("ViewConstructor")
class KeyboardView(context: Context, private val overlay: PreviewOverlay?) : View(context), ArtUser {
    var listener: KeyboardListener? = null
    var theme: KbTheme = Themes.ALL[0]; set(v) {
        val fonts = readFonts(v)
        if (v == field && !fonts) return // the settings are re-applied each time the keyboard opens
        startCrossfade()
        if (KeyMaterials.shape(v.keyStyle, keyShape) != KeyMaterials.shape(field.keyStyle, keyShape)) geometryDirty = true
        field = v; styleDirty = true; dirty()
    }
    var layout: Layout = Layouts.hebrew(true); set(v) {
        if (v == field) return
        startCrossfade()
        field = v; requestLayout(); geometryDirty = true; dirty()
    }
    /** 0 = off, 1 = one-shot, 2 = caps lock. */
    var shiftState = 0; set(v) { if (field != v) { field = v; labelsDirty() } }
    var enterIcon = "enter"; set(v) { if (field != v) { field = v; labelsDirty() } }
    /** "soft", "round", "square" or "drop" (see [Prefs.keyShape]). */
    var keyShape = "soft"; set(v) { if (field != v) { startCrossfade(); field = v; styleDirty = true; geometryDirty = true; dirty() } }
    /** Key motion and cross-fades (the phone's own "no animations" setting always wins). */
    var animations = true
    var glideEnabled = true
    var showTrail = true
    var popupPreview = true
    var showHints = true; set(v) { if (field != v) { field = v; labelsDirty() } }
    var longPressMs = 320L
    var heightPercent = 100; set(v) { if (field != v) { field = v; requestLayout() } }
    var cursorDragging = false; private set
    /** Swipe on the space bar switches language instead of moving the cursor. */
    var spaceSwipeLang = false
    /**
     * Picks the intended letter for a touch: given the nearby letter keys with their distance from the finger
     * (in key units, nearest first), returns the key to use (e.g. weighing which one continues a real word).
     */
    var touchResolver: ((List<Pair<KeyGeom, Float>>) -> KeyGeom)? = null
    /** Which key a touch belongs to, if not simply the one under it (null result = the one under it). */
    var hitTest: ((Float, Float) -> KeyGeom?)? = null
    /** Letter key centers as the user really hits them, in key units (default: the real centers). */
    var aimCenters: (() -> Map<Char, GlideDecoder.Pt>)? = null
    /** Effects at the finger. Never told about a touch before [listener]. */
    var touchFx: KeyTouch? = null
    private val fading = ArrayList<Pair<KeyGeom, Long>>()
    private var lastGlideProgress = 0L

    private val dp = resources.displayMetrics.density
    private val uiFont: Typeface = Themes.uiFont(context)
    private var labelFont: Typeface = uiFont
    private var keyFont: Typeface = uiFont
    private var labelMetrics = FontMetrics(uiFont)
    private var keyMetrics = labelMetrics
    private var fontScale = 1f

    val keys = ArrayList<KeyGeom>()
    private var rowTops = FloatArray(0)
    private var rowHeight = 0f
    private var geometryDirty = true
    /** One outline of each size: a board has a few, and pages and languages share most of them. */
    private val forms = ArrayList<KeyForm>()
    /** The finished resting keyboard, and under it the same without labels (redrawn far less often). */
    private var cache: Bitmap? = null
    private var bodies: Bitmap? = null
    private var cacheDirty = true
    private var bodiesDirty = true
    private var styleDirty = true
    private val painter = KeyPainter(dp)
    private val trail = GlideTrail(dp)
    /** The previous look, fading out on top after a theme / layout change. */
    private var ghost: Bitmap? = null
    private var ghostStart = 0L
    private val ghostPaint = Paint()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val handler = Handler(Looper.getMainLooper())

    // ---- touch tracking ----
    private enum class Mode { NORMAL, SPACE_CURSOR, GLIDE, POPUP, DELETE_SWIPE, DONE }
    private inner class Tracker(val id: Int, var kg: KeyGeom?, val downX: Float, val downY: Float) {
        var mode = Mode.NORMAL
        var lastCursorX = downX
        /** Where the finger was last seen, and whether it has set out to choose in an open popup. */
        var x = downX; var y = downY
        var choosing = false
        /** When the current key went down (drives its sinking motion). */
        var pressedAt = SystemClock.uptimeMillis()
        var longPress: Runnable? = null
        var repeat: Runnable? = null
        var repeatCount = 0
        var chorded = false
        var swipeWords = 0
        /** The key under the finger at touch-down, and the one it was read as (they differ for a near miss). */
        var raw: Key? = null
        var downKey: Key? = null
    }
    private val trackers = SparseArray<Tracker>()
    private val glidePoints = ArrayList<PointF>()
    private var trailFadeStart = 0L

    fun dirty() { cacheDirty = true; bodiesDirty = true; invalidate() }

    /** Only what is written on the keys changed. */
    private fun labelsDirty() { labelsDirty = true; invalidate() }
    private var labelsDirty = false
    /** What the labels in the cached picture depend on, when it was made. Opening the keyboard sets some of it back and forth. */
    private var written: Any? = null
    private fun writing() = listOf(shiftState, enterIcon, showHints, labelSize, cursorDragging, spaceSwipeLang)

    init { readFonts(theme) }

    /** Measured heights of a font's letters, for optical centering (ascent/descent differ wildly between fonts). */
    private class FontMetrics(tf: Typeface) {
        val hebrew: Float; val x: Float; val cap: Float; val digit: Float
        init {
            val p = Paint().apply { typeface = tf; textSize = 200f }; val r = android.graphics.Rect()
            fun top(s: String): Float { p.getTextBounds(s, 0, 1, r); return (-r.top / 200f).coerceIn(0.2f, 1.2f) }
            hebrew = top("ה"); x = top("x"); cap = top("H"); digit = top("0")
        }
    }

    /** Loads the letter fonts for [t]; true if they changed (the user may have picked another one). */
    private fun readFonts(t: KbTheme): Boolean {
        val l = Themes.labelFont(context, t); val k = Themes.keyFont(context)
        if (l === labelFont && k === keyFont) return false
        fontScale = KeyFonts.scale(Prefs(context).keyFont)
        labelFont = l; labelMetrics = FontMetrics(l); keyFont = k; keyMetrics = if (k === l) labelMetrics else FontMetrics(k)
        return true
    }

    private fun moving() = animations && android.animation.ValueAnimator.areAnimatorsEnabled()

    /** Keeps the current picture and lets it dissolve over the new one. Input is never held back by it. */
    private fun startCrossfade() {
        val old = cache ?: return
        if (cacheDirty || labelsDirty || !isAttachedToWindow || !isShown || !moving()) return
        ghost?.recycle(); ghost = old; cache = null; ghostStart = 0L
    }

    /** Relative height of each row: a number row is a bit shorter than letter rows. */
    private fun rowWeight(i: Int): Float = if (i == 0 && layout.rows.size >= 5) 0.86f else 1f

    private fun rowHeightPx(): Float {
        // Roomy keys (close to Samsung's default size) - bigger targets, fewer typos.
        val base = if (layout.rows.size >= 5) 53f else 57f
        val numeric = layout.id == "num" || layout.id == "phone"
        // In landscape the screen is short: keep the keyboard from covering most of it.
        val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        return (if (numeric) 60f else base) * dp * heightPercent / 100f * (if (landscape) 0.72f else 1f)
    }

    /** Total keyboard height for the current layout, used to size panels the same. */
    fun desiredHeight(): Int = (rowHeightPx() * layout.rows.indices.sumOf { rowWeight(it).toDouble() }.toFloat() + 10 * dp).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), desiredHeight())
    }

    /** Called when the keys area changes height (e.g. letters -> symbols), so the strip can re-align its photo slice. */
    var onHeightChanged: ((Int) -> Unit)? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        geometryDirty = true; cacheDirty = true; bodiesDirty = true
        if (h != oldh) onHeightChanged?.invoke(h)
    }

    /** Keys are drawn on whole pixels: crisp edges, and equal keys are exactly equal. */
    private fun px(v: Float) = Math.round(v).toFloat()

    private fun computeGeometry() {
        keys.clear(); centersCache = null
        val w = width.toFloat()
        if (w <= 0) return
        val padTop = 6 * dp; val padBottom = 4 * dp
        val totalWeight = layout.rows.indices.sumOf { rowWeight(it).toDouble() }.toFloat()
        rowHeight = (height - padTop - padBottom) / totalWeight
        val unit = w / layout.units
        val gapX = 2.6f * dp; val gapY = 4.2f * dp
        val shape = KeyMaterials.shape(theme.keyStyle, keyShape)
        rowTops = FloatArray(layout.rows.size + 1)
        if (forms.size > MAX_FORMS) forms.clear()
        fun form(r: RectF) = forms.firstOrNull { it.fits(r, shape, dp) }.let { like -> KeyForm(r, shape, dp, like).also { if (like == null) forms += it } }
        var top = padTop
        layout.rows.forEachIndexed { ri, row ->
            rowTops[ri] = top
            val rowH = rowHeight * rowWeight(ri)
            var x = (w - row.units * unit) / 2f + (row.indent + row.lead) * unit
            val start = keys.size
            row.keys.forEach { k ->
                val kw = k.width * unit
                keys += KeyGeom(k, RectF(px(x + gapX), px(top + gapY / 2), px(x + kw - gapX), px(top + rowH - gapY / 2)), x, x + kw, ri).also { it.form = form(it.rect); it.role = KeyRole(if (k.kind == KeyKind.SPACE && it.rect.width() < 100 * dp) KeyKind.FUNCTION else k.kind, ri, ((it.rect.centerX() / unit - k.width / 2) + 0.25f).toInt()) }
                x += kw
            }
            // Extend touch areas so there are no dead zones at row edges.
            if (keys.size > start) { keys[start].hitL = 0f; keys[keys.size - 1].hitR = w }
            // The space bar is the most pressed key and hitting its neighbors instead is costly (🌐 switches the
            // language mid-sentence): give it a slightly bigger touch area than it looks.
            for (j in start until keys.size) if (keys[j].key.code == Codes.SPACE) {
                val grow = unit * SPACE_GROW
                if (j > start) { keys[j].hitL -= grow; keys[j - 1].hitR -= grow }
                if (j < keys.size - 1) { keys[j].hitR += grow; keys[j + 1].hitL += grow }
            }
            top += rowH
        }
        rowTops[layout.rows.size] = top
        geometryDirty = false
        // Keys still glowing from a release continue on the same key of the new layout, if there is one.
        for (i in fading.size - 1 downTo 0) {
            val old = fading[i].first
            val now = keys.firstOrNull { it.key.code == old.key.code && it.rect == old.rect }
            if (now == null) fading.removeAt(i) else if (now !== old) fading[i] = now to fading[i].second
        }
    }

    fun keyAt(x: Float, y: Float): KeyGeom? {
        if (geometryDirty) computeGeometry()
        if (keys.isEmpty()) return null
        var row = layout.rows.size - 1
        for (i in 0 until layout.rows.size) if (y < rowTops[i + 1]) { row = i; break }
        var best: KeyGeom? = null
        for (kg in keys) {
            if (kg.row != row) continue
            if (x >= kg.hitL && x < kg.hitR) return kg
            if (best == null || abs(kg.rect.centerX() - x) < abs(best.rect.centerX() - x)) best = kg
        }
        return best
    }

    /**
     * Where the finger landed for the letter being delivered right now, in key units (x / key width, y / row height);
     * null when the key was not tapped (accessibility, popups). Lets the keyboard re-read near misses once the
     * whole word is in.
     */
    var tapPoint: GlideDecoder.Pt? = null
        private set
    /** The letter actually under the finger for [tapPoint] (before a near miss was read as a neighbor), or null. */
    var tapRaw: Char? = null
        private set

    private fun deliverTap(t: Tracker, k: Key) {
        // Only a plain tap: a finger that slid onto another key has no single touch point for it.
        val tapped = k.isLetter && rowHeight > 0 && k === t.downKey
        tapPoint = if (tapped) GlideDecoder.Pt(t.downX / keyWidthPx(), t.downY / rowHeight) else null
        tapRaw = if (tapped) t.raw?.takeIf { it.isLetter }?.label?.get(0) else null
        try { listener?.onKey(k) } finally { tapPoint = null; tapRaw = null }
    }

    private var centersCache: Map<Char, GlideDecoder.Pt>? = null

    /** Letter key centers in key units, the same units as [tapPoint]. */
    fun letterCenters(): Map<Char, GlideDecoder.Pt> {
        if (geometryDirty) computeGeometry()
        centersCache?.let { return it }
        val kw = keyWidthPx()
        val m = HashMap<Char, GlideDecoder.Pt>()
        if (kw > 0 && rowHeight > 0) for (kg in keys) if (kg.key.isLetter) m[kg.key.label[0].lowercaseChar()] = GlideDecoder.Pt(kg.rect.centerX() / kw, kg.rect.centerY() / rowHeight)
        return m.also { if (it.isNotEmpty()) centersCache = it }
    }

    /** Where the letters of another language would be if [l] came up now, in the units of [letterCenters]. */
    fun lettersOf(l: Layout): Map<Char, GlideDecoder.Pt> {
        if (geometryDirty) computeGeometry()
        if (rowHeight <= 0 || width <= 0 || !layout.isAlpha) return emptyMap()
        return WrongLang.centers(l, layout.units, layout.rows.indices.map { (rowTops[it] + rowTops[it + 1]) / 2f / rowHeight })
    }

    /** Center of the key that outputs [c] (for glide decoding). */
    fun keyCenters(): Map<Char, GlideDecoder.Pt> {
        if (geometryDirty) computeGeometry()
        val m = HashMap<Char, GlideDecoder.Pt>()
        for (kg in keys) if (kg.key.isLetter) m[kg.key.label[0].lowercaseChar()] = GlideDecoder.Pt(kg.rect.centerX(), kg.rect.centerY())
        return m
    }
    /** Height of a normal key row: the vertical key unit. */
    fun rowUnitPx(): Float { if (geometryDirty) computeGeometry(); return rowHeight }
    fun keyWidthPx(): Float { if (geometryDirty) computeGeometry(); return width / layout.units }

    // ---------------- drawing ----------------

    override fun onDraw(canvas: Canvas) {
        if (geometryDirty) computeGeometry()
        if (width <= 0 || height <= 0) return
        if (labelsDirty) { labelsDirty = false; if (written != writing()) cacheDirty = true }
        if (cacheDirty || cache == null || cache!!.width != width || cache!!.height != height) try { renderCache() } catch (_: OutOfMemoryError) { drawPlain(canvas); return }
        canvas.drawBitmap(cache!!, 0f, 0f, null)
        val now = SystemClock.uptimeMillis()
        val move = moving()
        var again = false
        for (i in 0 until trackers.size()) {
            val t = trackers.valueAt(i)
            val kg = t.kg ?: continue
            if (t.mode == Mode.NORMAL || t.mode == Mode.SPACE_CURSOR || t.mode == Mode.POPUP) {
                // Already half way down in the first frame: the answer to a touch must be instant.
                val q = if (move) min(1f, (now - t.pressedAt) / PRESS_MS) else 1f
                drawLive(canvas, kg, 0.45f + 0.55f * (1 - (1 - q) * (1 - q)), -1f)
                if (q < 1f) again = true
            }
        }
        // Released keys spring back with a short glow instead of snapping.
        if (fading.isNotEmpty()) {
            if (!move) fading.clear()
            var i = 0
            while (i < fading.size) {
                val kg = fading[i].first; val q = (now - fading[i].second) / FADE_MS
                if (q >= 1f) { fading.removeAt(i); continue }
                if (!isDown(kg)) {
                    val back = (1 - q) * (1 - q)
                    drawLive(canvas, kg, back * (1 - 1.9f * q), q)
                }
                i++; again = true
            }
        }
        ghost?.let { g ->
            if (ghostStart == 0L) ghostStart = now
            val q = (now - ghostStart) / GHOST_MS
            if (q >= 1f || g.width != width || g.height != height) { ghost = null; g.recycle() }
            else { ghostPaint.alpha = ((1 - q) * (1 - q) * 255).toInt(); canvas.drawBitmap(g, 0f, 0f, ghostPaint); again = true }
        }
        if (drawTrail(canvas, now, move)) again = true
        if (again) postInvalidateOnAnimation()
    }

    private fun isDown(kg: KeyGeom): Boolean {
        for (i in 0 until trackers.size()) if (trackers.valueAt(i).kg === kg) return true
        return false
    }

    private fun sized(b: Bitmap?): Bitmap {
        if (b != null && b.width == width && b.height == height) return b
        b?.recycle()
        return bitmaps(width, height)
    }

    /** No memory for the cached picture: the keys are drawn straight on the screen, so typing goes on. The next change tries again. */
    private fun drawPlain(c: Canvas) {
        cache = null; bodies = null; ghost = null; bodiesDirty = true
        ThemeMini.clear(); KeySprites.clear()
        painter.setup(theme, keyShape, bgImage != null); trail.setup(theme); styleDirty = false; painter.frostFrom(null)
        bgShader = bgShader ?: LinearGradient(0f, 0f, 0f, height.toFloat(), theme.bgTop, theme.bgBottom, Shader.TileMode.CLAMP)
        drawBackground(c)
        for (kg in keys) drawLive(c, kg, if (isDown(kg)) 1f else 0f, -1f, spare = false)
    }

    /** Test hook: a phone without memory. */
    internal var bitmaps: (Int, Int) -> Bitmap = { w, h -> Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }

    /** Test hooks: how often the whole board was drawn, and how often its keys were painted too. */
    internal var drawn = 0; private set
    internal var painted = 0; private set
    internal fun formsForTest(): List<KeyForm> = forms

    /** Redraws the resting keyboard: background and keys only when they changed, then the labels. */
    private fun renderCache() {
        if (bodies.let { it == null || it.width != width || it.height != height }) { bodies = sized(bodies); bodiesDirty = true }
        val base = bodies!!; drawn++; if (bodiesDirty) painted++
        if (styleDirty) { painter.setup(theme, keyShape, bgImage != null); trail.setup(theme); styleDirty = false }
        if (bodiesDirty) {
            bgShader = LinearGradient(0f, 0f, 0f, height.toFloat(), theme.bgTop, theme.bgBottom, Shader.TileMode.CLAMP)
            val c = Canvas(base)
            val art = drawBackground(c); artMissing = art != ThemeArt.State.READY
            // (a plain gradient looks the same through frosted glass: nothing to blur while the art is on its way)
            painter.frostFrom(if (bgImage != null || theme.art != null && art != ThemeArt.State.WAITING) base else null)
            if (!painter.resting(c, if (borderless) keys.filter { !isBare(it) } else keys, this) { keyBg(it) }) artMissing = true
            bodiesDirty = false
        }
        val done = sized(cache); cache = done
        val c = Canvas(done)
        c.drawBitmap(base, 0f, 0f, null)
        for (kg in keys) {
            if (kg.key.code == Codes.SHIFT && shiftState > 0) drawLive(c, kg, 0f, -1f) else drawFace(c, kg)
        }
        cacheDirty = false; written = writing()
    }

    /** Borderless style: letters stand directly on the background until pressed (function keys keep their frame). */
    private fun isBare(kg: KeyGeom) = borderless && kg.key.kind == KeyKind.CHAR

    /**
     * A key in motion, drawn over the cached picture: [press] 1 = fully down, 0 = at rest (slightly negative while it
     * springs back); [bloom] 0..1 = progress of the release glow, -1 = none. [spare] = there is memory to prepare pictures of keys.
     */
    private fun drawLive(c: Canvas, kg: KeyGeom, press: Float, bloom: Float, spare: Boolean = true) {
        val r = kg.rect; val f = kg.form ?: return
        // Wipe the resting key first: a pressed key is smaller, and glass must not lie on glass.
        c.save(); c.clipRect(r.left - 2.6f * dp, r.top - 2 * dp, r.right + 2.6f * dp, r.bottom + 2 * dp); drawBackground(c); c.restore()
        val p = max(0f, press)
        val k = kg.key
        c.save()
        if (f.depth == 0f) {
            val s = 1f - 0.055f * press
            c.scale(s, s, r.centerX(), r.centerY() + r.height() * 0.12f)
        }
        val bare = isBare(kg); val onKey = !bare || bloom < 0f
        if (onKey && painter.styled) painter.live(c, kg, keyBg(k), p, k.code == Codes.SHIFT && shiftState > 0, keys, if (spare) this else null)
        else if (onKey) {
            if (p < 0.5f) painter.contact(c, f, 1f - 2 * p)
            painter.body(c, f, pressedBg(k, p), k.kind == KeyKind.ENTER, p)
            if (k.kind == KeyKind.ENTER && p > 0f) painter.dim(c, f, p)
        }
        if (f.depth > 0f) c.translate(0f, f.depth * 0.82f * p)
        if (bloom >= 0f && k.kind != KeyKind.ENTER) painter.bloom(c, f, bloom)
        drawFace(c, kg, onKey)
        c.restore()
    }

    /** Draw the user's photo behind the keys (null = theme colors). Set by the service. */
    var bgImage: Bitmap? = null; set(v) { if (field !== v) { field = v; styleDirty = true; dirty() } }
    /** How far below the top of the whole keyboard this view starts (for the photo and art slices). */
    var bgOffsetY = 0; set(v) { if (field != v) { field = v; dirty() } }

    private var bgShader: Shader? = null
    private val bgPaint = Paint(Paint.DITHER_FLAG)
    /** The cached picture was made before the theme's art was ready. */
    private var artMissing = false

    /** The art is painted in the background; the board that was shown without it dissolves into the one with it. */
    override fun onArtReady() { if (artMissing) { artMissing = false; startCrossfade(); dirty() } else invalidate() }

    private fun drawBackground(c: Canvas): ThemeArt.State {
        bgImage?.let { bmp ->
            BgImage.draw(c, bmp, width, height, bgOffsetY, bgOffsetY + height, withAlpha(theme.bgBottom, 0x80))
            return ThemeArt.State.READY
        }
        bgPaint.shader = bgShader
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        return ThemeArt.draw(c, theme, width, height, bgOffsetY, bgOffsetY + height, this, fade = false)
    }

    private fun keyBg(k: Key): Int = when {
        k.kind == KeyKind.ENTER -> theme.accent
        k.code == Codes.SHIFT && shiftState > 0 && !bodiesDirty -> theme.key
        k.kind == KeyKind.FUNCTION -> theme.fnKey
        else -> theme.key
    }

    private fun pressedBg(k: Key, p: Float): Int = if (p <= 0f) keyBg(k) else Tint.mix(keyBg(k), theme.keyPressed, p)

    /** User's letter-size choice (1.0 = normal). */
    var labelSize = 1f; set(v) { if (field != v) { field = v; labelsDirty() } }

    /** Borderless style: letter keys have no frame until pressed (function keys keep theirs). */
    var borderless = false; set(v) { if (field != v) { field = v; dirty() } }

    /** Something other than a calm color behind the keys. */
    private val busy get() = bgImage != null || theme.art != null

    /** What is written on the key ([onKey] = there is a key under it, not the bare background). */
    private fun drawFace(c: Canvas, kg: KeyGeom, onKey: Boolean = !isBare(kg)) {
        val k = kg.key
        halo = !onKey && busy
        val r = kg.form?.top ?: kg.rect
        val cx = r.centerX(); val cy = r.centerY()
        val iconSize = min(r.height() * 0.47f, 25 * dp)
        when (k.code) {
            // The arrow's point makes the delete icon look shifted to the right: pull it back.
            Codes.DELETE -> Icons.draw(c, "delete", cx - iconSize * 0.03f, cy, iconSize, theme.fnLabel)
            Codes.SHIFT -> Icons.draw(c, if (shiftState == 2) "capslock" else "shift", cx, cy + iconSize * 0.03f, iconSize,
                if (shiftState > 0) (if (painter.styled) Tint.readable(theme.accent, Tint.mix(Tint.solid(theme.fnKey), Tint.solid(theme.keyPressed), 0.34f), 3.2f) else theme.accent) else theme.fnLabel, filled = shiftState == 1)
            Codes.ENTER -> Icons.draw(c, enterIcon, cx, cy + (if (enterIcon == "enter") iconSize * 0.06f else 0f), iconSize * 1.04f, theme.accentLabel)
            Codes.LANG -> Icons.draw(c, "lang", cx, cy, iconSize * 0.9f, theme.fnLabel)
            Codes.SPACE -> {
                if (cursorDragging) Icons.draw(c, if (spaceSwipeLang) "lang" else "cursor", cx, cy, iconSize, theme.hint)
                else {
                    textPaint.typeface = uiFont; textPaint.textSize = r.height() * 0.27f; textPaint.color = if (painter.styled && kg.role.kind == KeyKind.FUNCTION) theme.fnLabel else theme.hint
                    c.drawText(k.label, cx, cy - (textPaint.ascent() + textPaint.descent()) / 2, textPaint)
                }
            }
            else -> drawLabel(c, kg, r)
        }
    }

    /** Letters that stand right on a picture get a soft halo in the theme's background color. */
    private var halo = false
    private fun drawInk(c: Canvas, s: String, x: Float, y: Float, p: Paint) {
        if (halo) {
            p.setShadowLayer(2.6f * dp, 0f, 0f, if (theme.light) Tint.mix(Tint.solid(theme.bgTop), 0xFFFFFFFF.toInt(), 0.45f) else Tint.solid(theme.bgBottom))
            c.drawText(s, x, y, p); c.drawText(s, x, y, p) // (one pass is too thin around fine strokes)
            p.clearShadowLayer()
        }
        c.drawText(s, x, y, p)
    }

    private val one = CharArray(1)
    private val ink = android.graphics.Rect()

    /** The resting keys without labels (to measure how readable labels are on them). */
    internal fun bodiesForTest(): Bitmap? = bodies

    private fun drawLabel(c: Canvas, kg: KeyGeom, r: RectF) {
        val k = kg.key
        val isFn = k.kind == KeyKind.FUNCTION
        val label = k.label
        val rh = rowHeight * rowWeight(kg.row) - 4.2f * dp
        val hint = if (showHints && !isFn) k.hint else null
        // Letters make a little room for the hint above them; in a pill the hint sits on the middle line.
        val pill = keyShape == "round"
        val hintSize = max(rh * (if (pill) 0.19f else 0.205f), MIN_HINT_DP * dp)
        val cx = r.centerX(); val cy = r.centerY() + (if (hint == null) 0f else if (pill) r.height() * 0.075f else r.height() * 0.035f)
        if (k.isLetter) {
            var ch = label[0]
            if (shiftState > 0 && layout.lang == "en") ch = Character.toUpperCase(ch)
            val m = labelMetrics
            val he = ch in '\u0590'..'\u05FF'
            // The user's fonts differ in size on the same line: bring them to a common height.
            val own = if (theme.hasDecorativeFont) theme.labelScale else (if (he) HEBREW_H / m.hebrew else CAP_H / m.cap).coerceIn(0.85f, 1.5f) * fontScale
            textPaint.typeface = labelFont
            textPaint.textSize = rh * 0.485f * own * labelSize
            val up = if (he) m.hebrew else if (Character.isUpperCase(ch)) m.cap else m.x + (m.cap - m.x) * 0.3f
            textPaint.color = theme.label; one[0] = ch
            val y = fitLetter(hint, hintSize, r, pill, cx, cy + up * textPaint.textSize / 2)
            if (halo) drawInk(c, ch.toString(), letterX, y, textPaint) else c.drawText(one, 0, 1, letterX, y, textPaint)
        } else {
            val single = !isFn && label.length == 1
            textPaint.typeface = if (isFn) uiFont else keyFont
            val own = if (single) (CAP_H / keyMetrics.digit).coerceIn(0.85f, 1.4f) * fontScale else 1f
            textPaint.textSize = own * when {
                isFn || label.length > 2 -> rh * 0.30f
                layout.id == "num" || layout.id == "phone" -> rh * 0.43f
                else -> rh * 0.42f
            } * (if (isFn) 1f else labelSize)
            textPaint.color = if (isFn) theme.fnLabel else theme.label
            val y = if (single) cy + keyMetrics.digit * textPaint.textSize / 2 + raisedSign(label) else cy - (textPaint.ascent() + textPaint.descent()) / 2
            drawInk(c, label, cx, y, textPaint)
        }
        if (hint != null) {
            hintPaint.textSize = hintSize; hintPaint.color = if (halo) Tint.mix(theme.hint, theme.label, 0.7f) else if (bgImage != null) Tint.mix(theme.hint, theme.label, 0.5f) else theme.hint
            drawInk(c, hint, hintX(hint, r, pill), hintY(r, pill), hintPaint)
        }
    }

    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = uiFont }
    private val hintInk = android.graphics.Rect()
    private fun hintX(hint: String, r: RectF, pill: Boolean) = if (pill) r.centerX() else r.left + max(7.2f * dp, hintPaint.measureText(hint) / 2 + 3.2f * dp)
    private fun hintY(r: RectF, pill: Boolean) = r.top + r.height() * (if (pill) 0.215f else 0.245f)

    /**
     * The baseline (and [letterX]) for the letter in [one], as near [y] as it can be with the whole letter on the key and clear of the
     * hint (ל, the loops of handwriting, the crowns of STaM). A letter too big for that is made smaller.
     */
    private var letterX = 0f
    private fun fitLetter(hint: String?, size: Float, r: RectF, pill: Boolean, cx: Float, y: Float): Float {
        textPaint.getTextBounds(one, 0, 1, ink)
        val wide = ink.width() / (r.width() - (if (labelSize > 1.2f) 8 else 5) * dp)
        if (wide > 1f) { textPaint.textSize /= wide; textPaint.getTextBounds(one, 0, 1, ink) }
        val low = r.bottom - 2.4f * dp; var high = r.top + 2.4f * dp
        if (hint != null) {
            hintPaint.textSize = size; hintPaint.getTextBounds(hint, 0, hint.length, hintInk)
            val hl = hintX(hint, r, pill) - hintPaint.measureText(hint) / 2; val l = cx - textPaint.measureText(one, 0, 1) / 2
            val gap = 1.2f * dp
            if (l + ink.left < hl + hintInk.right + gap && l + ink.right > hl + hintInk.left - gap) high = hintY(r, pill) + hintInk.bottom + gap
        }
        val tall = ink.height() / (low - high)
        if (tall > 1f) { textPaint.textSize /= tall; textPaint.getTextBounds(one, 0, 1, ink) }
        val l = cx - textPaint.measureText(one, 0, 1) / 2 + ink.left; val side = 2.4f * dp
        letterX = cx + max(r.left + side - l, min(r.right - side - (l + ink.width()), 0f)) // slanted letters lean out of their own width
        return max(high - ink.top, min(low - ink.bottom, y))
    }

    /** Signs that hang near the top of the line (° ™ ״ ^) come part of the way down to the key's middle. Low ones stay: that is how . , _ are told from · ' - */
    private fun raisedSign(sign: String): Float {
        if (sign[0].isDigit()) return 0f
        textPaint.getTextBounds(sign, 0, 1, ink)
        return max(0f, -ink.exactCenterY() - (keyMetrics.digit / 2 + 0.08f) * textPaint.textSize) * 0.55f
    }

    /** Returns true while the trail still moves. */
    private fun drawTrail(c: Canvas, now: Long, move: Boolean): Boolean {
        if (glidePoints.size < 2) return false
        val fade = if (trailFadeStart == 0L) 1f else 1f - (now - trailFadeStart) / TRAIL_FADE_MS
        if (fade <= 0f) { glidePoints.clear(); trail.clear(); trailFadeStart = 0; return false }
        if (!showTrail) return trailFadeStart != 0L
        trail.draw(c, now, fade, !move)
        return move || trailFadeStart != 0L
    }

    // ---------------- touch ----------------

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) cancelPendingLift()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                onDown(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) {
                val t = trackers[e.getPointerId(i)] ?: continue
                if (t.mode == Mode.GLIDE) for (h in 0 until e.historySize) addGlidePoint(e.getHistoricalX(i, h), e.getHistoricalY(i, h))
                onMove(t, e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                trackers[e.getPointerId(i)]?.let { onUp(it, e.getX(i), e.getY(i)) }
            }
            MotionEvent.ACTION_CANCEL -> cancelAll()
        }
        return true
    }

    private fun onDown(id: Int, x: Float, y: Float) {
        // A running glide owns the keyboard.
        for (i in 0 until trackers.size()) if (trackers.valueAt(i).mode == Mode.GLIDE) return
        // Rollover: a new finger commits any pending key immediately, so fast two-thumb typing never drops or swaps
        // anything: letter after enter, or a symbol right after the page key (read on the new page). Shift stays held,
        // and delete already did its work.
        val shown = parent != null
        for (i in trackers.size() - 1 downTo 0) {
            if (i >= trackers.size()) continue // the key just delivered let go of everything
            val t = trackers.valueAt(i)
            val kg = t.kg ?: continue
            if (t.mode == Mode.NORMAL && kg.key.code != Codes.SHIFT && kg.key.code != Codes.DELETE) {
                cancelTimers(t); t.mode = Mode.DONE
                trackers.removeAt(i)
                fading += kg to SystemClock.uptimeMillis()
                deliverTap(t, kg.key)
                if (kg.key.kind != KeyKind.FUNCTION) markChord()
            }
        }
        if (shown && parent == null) return // that key replaced the keys with a panel
        var kg = (hitTest?.invoke(x, y) ?: keyAt(x, y)) ?: return
        val rawKey = kg.key
        if (kg.key.isLetter) touchResolver?.let { res -> candidates(kg, x, y).takeIf { it.size > 1 }?.let { kg = res(it) } }
        val t = Tracker(id, kg, x, y)
        t.raw = rawKey; t.downKey = kg.key
        trackers.put(id, t)
        listener?.onPress(kg.key)
        touchFx?.touch(this, kg, x, y)
        val k = kg.key
        if (k.kind == KeyKind.CHAR && popupPreview) showPreview(kg)
        // Shift acts on finger-down, so holding it while typing another key works.
        if (k.code == Codes.SHIFT) listener?.onKey(k)
        if (k.code == Codes.DELETE) {
            listener?.onKey(k)
            val rep = object : Runnable {
                override fun run() {
                    t.repeatCount++
                    listener?.onDeleteRepeat(t.repeatCount)
                    handler.postDelayed(this, deleteRepeatDelay(t.repeatCount))
                }
            }
            t.repeat = rep
            handler.postDelayed(rep, 380L)
        }
        if (k.popup.isNotEmpty() || k.code == Codes.SHIFT || k.code == Codes.LANG) {
            val lp = Runnable { onLongPress(t) }
            t.longPress = lp
            handler.postDelayed(lp, if (k.code == Codes.SHIFT) 420L else longPressMs)
        }
        invalidate()
    }

    /** Letter keys near the touch: the key under the finger first, then up to 2 neighbors that are almost as close. */
    private fun candidates(kg: KeyGeom, x: Float, y: Float): List<Pair<KeyGeom, Float>> {
        val kw = keyWidthPx(); val rh = rowHeight
        val aim = aimCenters?.invoke()
        fun d(g: KeyGeom): Float {
            val c = aim?.get(g.key.label[0].lowercaseChar())
            val dx = x / kw - (c?.x ?: (g.rect.centerX() / kw)); val dy = y / rh - (c?.y ?: (g.rect.centerY() / rh))
            return kotlin.math.sqrt(dx * dx + dy * dy)
        }
        val d0 = d(kg)
        val others = keys.filter { it !== kg && it.key.isLetter && kotlin.math.abs(it.row - kg.row) <= 1 }
            .map { it to d(it) }.filter { it.second - d0 < AMBIGUOUS }.sortedBy { it.second }.take(2)
        return listOf(kg to d0) + others
    }

    private fun markChord() {
        for (i in 0 until trackers.size()) {
            val t = trackers.valueAt(i)
            if (t.kg?.key?.code == Codes.SHIFT) { t.chorded = true; t.longPress?.let { handler.removeCallbacks(it) }; t.longPress = null }
        }
    }

    val isShiftHeld: Boolean get() {
        for (i in 0 until trackers.size()) if (trackers.valueAt(i).kg?.key?.code == Codes.SHIFT) return true
        return false
    }

    private fun onMove(t: Tracker, x: Float, y: Float) {
        val kg = t.kg ?: return
        if (t.mode != Mode.POPUP) { t.x = x; t.y = y }
        when (t.mode) {
            Mode.NORMAL -> {
                val k = kg.key
                val dx = x - t.downX; val dy = y - t.downY
                if (k.code == Codes.SPACE) {
                    // Tolerant: a sloppy thumb on the space bar must still type a space.
                    if (abs(dx) > SPACE_DRAG_DP * dp && abs(dx) > 2 * abs(dy)) {
                        t.mode = Mode.SPACE_CURSOR; cancelTimers(t)
                        t.lastCursorX = t.downX + (if (dx > 0) 1 else -1) * SPACE_DRAG_DP * dp
                        cursorDragging = true; labelsDirty()
                        onMove(t, x, y)
                    }
                    return
                }
                if (k.code == Codes.DELETE) {
                    // Slide left from delete (before it starts repeating): select whole words to delete at once.
                    if (t.repeatCount == 0 && dx < -DELETE_SWIPE_DP * dp && abs(dx) > 1.5f * abs(dy)) {
                        t.mode = Mode.DELETE_SWIPE; cancelTimers(t); t.swipeWords = 0
                        onMove(t, x, y)
                    }
                    return
                }
                if (k.kind != KeyKind.CHAR) return
                val dist = hypot(dx, dy)
                // Glide only once the finger has clearly left its key (not a slightly sliding fast tap).
                if (glideEnabled && layout.isAlpha && k.isLetter && trackers.size() == 1 && dist > keyWidthPx() * 0.8f &&
                    keyAt(x, y) !== kg) {
                    t.mode = Mode.GLIDE; cancelTimers(t); overlay?.hide()
                    glidePoints.clear(); trail.clear(); trailFadeStart = 0
                    addGlidePoint(t.downX, t.downY)
                    addGlidePoint(x, y)
                    invalidate(); return
                }
                if (!glideEnabled || !layout.isAlpha) {
                    val nk = keyAt(x, y)
                    // (a tap that jitters in place keeps the key it was read as, even if that is a neighbor)
                    if (nk != null && nk !== kg && nk.key.kind == KeyKind.CHAR && dist > keyWidthPx() * 0.25f) {
                        cancelTimers(t); t.kg = nk; t.pressedAt = SystemClock.uptimeMillis()
                        if (popupPreview) showPreview(nk)
                        if (nk.key.popup.isNotEmpty()) { val lp = Runnable { onLongPress(t) }; t.longPress = lp; handler.postDelayed(lp, longPressMs) }
                        invalidate()
                    }
                }
            }
            Mode.DELETE_SWIPE -> {
                // Past the start threshold: one word, then one more for every DELETE_SWIPE_STEP keys; back to the key = none.
                val d = t.downX - x - DELETE_SWIPE_DP * dp
                val n = if (d < 0) 0 else 1 + (d / (keyWidthPx() * DELETE_SWIPE_STEP)).toInt()
                if (n != t.swipeWords) { t.swipeWords = n; listener?.onDeleteSwipe(n) }
            }
            Mode.SPACE_CURSOR -> {
                if (spaceSwipeLang) return
                val step = 11 * dp
                val d = x - t.lastCursorX
                val n = (d / step).toInt()
                if (n != 0) { t.lastCursorX += n * step; listener?.onCursorDrag(n) }
            }
            Mode.GLIDE -> {
                addGlidePoint(x, y); invalidate()
                val now = SystemClock.uptimeMillis()
                if (now - lastGlideProgress > 100 && glidePoints.size > 3) { lastGlideProgress = now; listener?.onGlideProgress(ArrayList(glidePoints)) }
            }
            Mode.POPUP -> choose(t, x, y)
            Mode.DONE -> {}
        }
    }

    /** A held finger is never quite still: the popup's first sign stays chosen until the finger really sets out. */
    private fun choose(t: Tracker, x: Float, y: Float) {
        if (!t.choosing && hypot(x - t.x, y - t.y) < keyWidthPx() * POPUP_SLOP) return
        t.choosing = true
        overlay?.popupTrack(x + overlayOffsetX(), y + overlayOffsetY())
    }

    private fun addGlidePoint(x: Float, y: Float) {
        val last = glidePoints.lastOrNull()
        if (last == null || hypot(x - last.x, y - last.y) > 2.5f * dp) { glidePoints += PointF(x, y); trail.add(x, y, SystemClock.uptimeMillis()) }
    }

    private fun onUp(t: Tracker, x: Float, y: Float) {
        cancelTimers(t)
        trackers.remove(t.id)
        val kg = t.kg
        if (kg != null && (t.mode == Mode.NORMAL || t.mode == Mode.SPACE_CURSOR || t.mode == Mode.POPUP)) fading += kg to SystemClock.uptimeMillis()
        when (t.mode) {
            Mode.NORMAL -> if (kg != null) {
                val k = kg.key
                when {
                    k.code == Codes.DELETE -> {}
                    k.code == Codes.SHIFT -> if (t.chorded) listener?.onShiftChordRelease()
                    else -> {
                        if (k.kind == KeyKind.CHAR) markChord()
                        deliverTap(t, k)
                    }
                }
            }
            Mode.SPACE_CURSOR -> {
                cursorDragging = false; labelsDirty()
                if (spaceSwipeLang) {
                    // A real swipe switches language; a short slide was just a sloppy tap - type the space.
                    if (kotlin.math.abs(x - t.downX) > width * 0.12f) listener?.onLangSwipe() else kg?.let { listener?.onKey(it.key) }
                }
            }
            Mode.DELETE_SWIPE -> listener?.onDeleteSwipeEnd(t.swipeWords > 0)
            Mode.GLIDE -> {
                addGlidePoint(x, y)
                listener?.onGlide(ArrayList(glidePoints))
                trailFadeStart = SystemClock.uptimeMillis()
            }
            Mode.POPUP -> {
                choose(t, x, y)
                val s = overlay?.popupSelection()
                overlay?.hide() // even if another finger is still down
                if (s != null) { markChord(); listener?.onText(s) }
            }
            Mode.DONE -> {}
        }
        if (trackers.size() == 0) overlay?.hide()
        invalidate()
    }

    private fun onLongPress(t: Tracker) {
        val kg = t.kg ?: return
        if (t.mode != Mode.NORMAL) return
        val k = kg.key
        when (k.code) {
            // Held as a modifier for other keys: that's a chord, not a request for caps lock.
            Codes.SHIFT -> if (!t.chorded) { t.mode = Mode.DONE; listener?.onShiftLongPress() }
            Codes.LANG -> { t.mode = Mode.DONE; listener?.onLangLongPress() }
            else -> if (k.popup.isNotEmpty()) {
                var items = k.popup
                if (shiftState > 0 && layout.lang == "en") items = items.map { if (it.length == 1) it.uppercase(java.util.Locale.ROOT) else it }
                t.mode = Mode.POPUP
                val ov = overlayOffsetY(); val ox = overlayOffsetX()
                overlay?.animate = moving()
                overlay?.showPopup(RectF(kg.rect.left + ox, kg.rect.top + ov, kg.rect.right + ox, kg.rect.bottom + ov), items, theme, uiFont)
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            }
        }
        invalidate()
    }

    private fun cancelTimers(t: Tracker) {
        t.longPress?.let { handler.removeCallbacks(it) }; t.longPress = null
        t.repeat?.let { handler.removeCallbacks(it) }; t.repeat = null
    }

    /**
     * Lets go of everything. [keepTaps]: only the field changed under the fingers (code boxes jump to the next box after
     * every digit); a digit that is already down is still typed when it is lifted.
     */
    fun cancelAll(keepTaps: Boolean = false) {
        var gliding = false; var swiping = false
        for (i in trackers.size() - 1 downTo 0) {
            val t = trackers.valueAt(i)
            if (keepTaps && t.mode == Mode.NORMAL && t.kg.let { it != null && (it.key.kind == KeyKind.CHAR || it.key.kind == KeyKind.SPACE) }) continue
            cancelTimers(t)
            if (t.mode == Mode.GLIDE) gliding = true
            if (t.mode == Mode.DELETE_SWIPE) swiping = true
            trackers.removeAt(i)
        }
        if (gliding) listener?.onGlideCancel()
        if (swiping) listener?.onDeleteSwipeEnd(false)
        fading.clear()
        cursorDragging = false
        overlay?.hide()
        glidePoints.clear(); trail.clear()
        labelsDirty()
    }

    private fun overlayOffsetY(): Float = overlayOffset(1)
    /** Non-zero when the keyboard is narrowed to one side (one-handed) under the full-width overlay. */
    private fun overlayOffsetX(): Float = overlayOffset(0)

    private fun overlayOffset(axis: Int): Float {
        val ov = overlay ?: return 0f
        val a = IntArray(2); val b = IntArray(2)
        getLocationInWindow(a); ov.getLocationInWindow(b)
        return (a[axis] - b[axis]).toFloat()
    }

    private fun showPreview(kg: KeyGeom) {
        val ov = overlay ?: return
        var label = kg.key.label
        if (shiftState > 0 && layout.lang == "en" && kg.key.isLetter) label = label.uppercase(java.util.Locale.ROOT)
        val off = overlayOffsetY(); val ox = overlayOffsetX()
        ov.animate = moving()
        ov.showPreview(RectF(kg.rect.left + ox, kg.rect.top + off, kg.rect.right + ox, kg.rect.bottom + off), label, theme,
            if (kg.key.isLetter) labelFont else keyFont)
    }

    // ---------------- accessibility (TalkBack) ----------------

    /** Spoken name of a key. */
    fun spokenName(k: Key): String = when (k.code) {
        Codes.DELETE -> "מחיקה"
        Codes.SHIFT -> if (shiftState == 2) "אותיות גדולות נעולות" else if (shiftState == 1) "אות גדולה דולקת" else "אות גדולה"
        Codes.ENTER -> when (enterIcon) { "send" -> "שליחה"; "search" -> "חיפוש"; "next" -> "הבא"; "done" -> "סיום"; else -> "שורה חדשה" }
        Codes.SPACE -> "רווח"
        Codes.LANG -> "החלפת שפה"
        Codes.SYMBOLS -> "סימנים"
        Codes.ALPHA -> "אותיות"
        Codes.MORE_SYMBOLS -> "עוד סימנים"
        else -> when (k.label) { "," -> "פסיק"; "." -> "נקודה"; else -> if (shiftState > 0 && layout.lang == "en" && k.isLetter) k.label.uppercase(java.util.Locale.ROOT) else k.label }
    }

    private var hoverKey: KeyGeom? = null
    private var hoverSince = 0L
    private val a11yManager by lazy { context.getSystemService(Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager }
    /** A lift is typed a moment later, unless a touch stream starts (TalkBack also ends hovering for 2-finger scrolls). */
    private var pendingLift: Runnable? = null

    /**
     * With TalkBack's touch exploration: sliding announces keys, lifting the finger types the key ("lift to type").
     * Resting on a key for a while = long press (caps lock, keyboard menu, or the key's first extra symbol).
     */
    override fun onHoverEvent(e: MotionEvent): Boolean {
        if (!a11yManager.isTouchExplorationEnabled) return super.onHoverEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                val kg = keyAt(e.x, e.y)
                if (kg != null && kg !== hoverKey) {
                    hoverKey = kg; hoverSince = e.eventTime
                    val extra = kg.key.popup.firstOrNull()
                    announceForAccessibility(spokenName(kg.key) + if (extra != null) ", החזקה: $extra" else "")
                }
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                val kg = hoverKey; hoverKey = null
                if (kg != null && e.y >= 0 && e.y <= height) {
                    val held = e.eventTime - hoverSince >= A11Y_LONG_MS
                    val r = Runnable {
                        pendingLift = null
                        listener?.onPress(kg.key)
                        val k = kg.key
                        when {
                            held && k.code == Codes.SHIFT -> listener?.onShiftLongPress()
                            held && k.code == Codes.LANG -> listener?.onLangLongPress()
                            held && k.popup.isNotEmpty() -> { listener?.onText(k.popup[0]); announceForAccessibility(k.popup[0]) }
                            else -> listener?.onKey(k)
                        }
                    }
                    pendingLift = r
                    handler.postDelayed(r, A11Y_LIFT_DELAY)
                }
            }
        }
        return true
    }

    /** A touch stream right after a hover exit means TalkBack passed a gesture through - not a lift. */
    private fun cancelPendingLift() { pendingLift?.let { handler.removeCallbacks(it) }; pendingLift = null }

    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.contentDescription = when {
            !layout.isAlpha -> if (layout.id == "num" || layout.id == "phone") "מקלדת מספרים" else "מקלדת סימנים"
            layout.lang == "en" -> "מקלדת באנגלית"
            else -> "מקלדת בעברית"
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (trackers.size() > 0) cancelAll() // a key that was held must not come back pressed
        handler.removeCallbacksAndMessages(null)
        ghost?.recycle(); ghost = null
        if (!backSoon) release()
    }

    /** A panel takes the place of the keys for a moment: their pictures stay, so coming back to type is instant. */
    var backSoon = false; set(v) { field = v; if (!v && !isAttachedToWindow) release() }

    /** Gives back the pictures of a keyboard that is not on the screen. */
    private fun release() { cache?.recycle(); cache = null; bodies?.recycle(); bodies = null; painter.trim() }

    /** The whole keyboard was hidden. */
    fun rest() { backSoon = false; if (!geometryDirty) painter.rest(keys) }

    companion object {
        const val PRESS_MS = 55f
        private const val MAX_FORMS = 24
        const val FADE_MS = 200f
        const val GHOST_MS = 170f
        const val TRAIL_FADE_MS = 240f
        /** Letter heights (share of the text size) that sizes are tuned for; other fonts are scaled to match. */
        const val HEBREW_H = 0.575f
        const val CAP_H = 0.711f
        /** Hints never get smaller than this (low keyboard, landscape). */
        const val MIN_HINT_DP = 8.4f
        const val A11Y_LIFT_DELAY = 90L
        const val A11Y_LONG_MS = 900L
        /** After this many repeats, holding delete removes whole words. */
        const val WORD_DELETE_AFTER = 24
        /** Letters speed up a little; whole words go at a calm ~5 per second so text isn't wiped by accident. */
        fun deleteRepeatDelay(count: Int): Long = when {
            count < 10 -> 60L
            count < WORD_DELETE_AFTER -> 45L
            else -> 190L
        }
        const val SPACE_DRAG_DP = 26f
        /** How far (in keys) a finger holding a popup open moves before it chooses another sign than the first. */
        const val POPUP_SLOP = 0.3f
        /** How far left from delete before the slide selects the first word, and how far (in keys) for each next one. */
        const val DELETE_SWIPE_DP = 24f
        const val DELETE_SWIPE_STEP = 0.6f
        /** How far (in key units) the space bar's touch area reaches into each neighbor. */
        @JvmField var SPACE_GROW = 0.35f
        /** A neighbor counts as a candidate if it is at most this much farther (in key units) than the key under the finger. */
        const val AMBIGUOUS = 0.45f
        fun blend(a: Int, b: Int, t: Float): Int {
            val ia = 1 - t
            val r = ((a shr 16 and 0xff) * ia + (b shr 16 and 0xff) * t).toInt()
            val g = ((a shr 8 and 0xff) * ia + (b shr 8 and 0xff) * t).toInt()
            val bl = ((a and 0xff) * ia + (b and 0xff) * t).toInt()
            return (0xff shl 24) or (r shl 16) or (g shl 8) or bl
        }
        fun withAlpha(c: Int, a: Int) = (c and 0x00ffffff) or (a shl 24)

        /** [fg] painted over opaque [bg] (alpha compositing). Translucent key colors become what you actually see. */
        fun over(fg: Int, bg: Int): Int {
            val a = (fg ushr 24) / 255f
            if (a >= 1f) return fg
            fun ch(sh: Int) = ((fg shr sh and 0xff) * a + (bg shr sh and 0xff) * (1 - a)).toInt()
            return (0xff shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        /** The key color as seen on the keyboard background. */
        fun solidKey(t: KbTheme) = over(t.key, t.bgTop)
        @Suppress("unused") private fun clamp(v: Float, lo: Float, hi: Float) = max(lo, min(hi, v))
    }
}
