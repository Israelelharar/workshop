package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * The outline of one key, built once per layout: [cap] is the top surface, [rim] its edge, [wall] the whole of a deep key, [base] its
 * fixed foot. [like] = a key of the same size and shape: its outline is moved here, which is far quicker than making it again.
 */
class KeyForm(val rect: RectF, val shape: String, private val dp: Float, like: KeyForm? = null) {
    val cap = Path()
    val rim = Path()
    val wall = Path()
    val base = Path()
    /** How far a deep key stands out of the keyboard (0 = flat). */
    val depth = if (shape == "drop") min(5.4f * dp, rect.height() * 0.115f) else min(KeyMaterials.depth(shape) * dp, rect.height() * 0.1f)
    /** The top surface; labels are centered in it. */
    val top = RectF(rect.left, rect.top, rect.right, rect.bottom - depth)

    fun fits(r: RectF, shape: String, dp: Float) = rect.width() == r.width() && rect.height() == r.height() && this.shape == shape && this.dp == dp

    init {
        if (like != null) {
            val x = rect.left - like.rect.left; val y = rect.top - like.rect.top
            like.cap.offset(x, y, cap); like.rim.offset(x, y, rim); if (depth > 0) { like.base.offset(x, y, base); like.wall.offset(x, y, wall) }
        } else make()
    }

    private fun make() {
        outline(cap, top, shape, dp)
        val half = 0.5f * dp
        outline(rim, RectF(top.left + half, top.top + half, top.right - half, top.bottom - half), shape, dp)
        if (depth > 0) { outline(base, RectF(rect.left, rect.top + depth, rect.right, rect.bottom), shape, dp); wall.op(base, cap, Path.Op.UNION) }
    }

    companion object {
        fun outline(out: Path, r: RectF, shape: String, dp: Float) {
            out.reset()
            val half = min(r.width(), r.height()) / 2
            when (shape) {
                "round" -> out.addRoundRect(r, min(half, 27 * dp), min(half, 27 * dp), Path.Direction.CW)
                "square" -> out.addRoundRect(r, 2.6f * dp, 2.6f * dp, Path.Direction.CW)
                else -> if (!KeyMaterials.outline(out, r, shape, dp)) smooth(out, r, min(half, 8f * dp))
            }
        }

        /** Rounded rectangle whose corners flow into the sides (no visible point where the arc starts). */
        fun smooth(out: Path, r: RectF, radius: Float) {
            val a = min(radius * 1.32f, min(r.width(), r.height()) / 2); val b = a * 0.27f
            out.moveTo(r.left + a, r.top); out.lineTo(r.right - a, r.top)
            out.cubicTo(r.right - b, r.top, r.right, r.top + b, r.right, r.top + a); out.lineTo(r.right, r.bottom - a)
            out.cubicTo(r.right, r.bottom - b, r.right - b, r.bottom, r.right - a, r.bottom); out.lineTo(r.left + a, r.bottom)
            out.cubicTo(r.left + b, r.bottom, r.left, r.bottom - b, r.left, r.bottom - a); out.lineTo(r.left, r.top + a)
            out.cubicTo(r.left, r.top + b, r.left + b, r.top, r.left + a, r.top); out.close()
        }
    }
}

/**
 * The material of the keys: light falls from above on a slightly domed surface with a fine bright edge and a soft
 * shadow. Over art and photos the keys are frosted glass: they show a blurred picture, so letters stay readable.
 * All shaders are unit sized and moved with a matrix - nothing is allocated per key or per frame.
 */
class KeyPainter(private val dp: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp }
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(2.6f * dp, BlurMaskFilter.Blur.NORMAL) }
    private val m = Matrix()
    private lateinit var theme: KbTheme
    private var deep = false
    private lateinit var shade: Shader
    private lateinit var accentShade: Shader
    private lateinit var edge: Shader
    private lateinit var accent: Shader
    private lateinit var wallShade: Shader
    private lateinit var glow: Shader
    private var ground = 0
    private var frost: Shader? = null
    /** Stronger veil over a photo, whose brightness is unknown. */
    private var overPhoto = false

    fun setup(t: KbTheme, shape: String, photo: Boolean) {
        theme = t; deep = shape == "drop"; overPhoto = photo; trim()
        look = if (t.keyStyle == null || t.keyStyle == "glass") null else KeySprites.Look(t, shape, photo, dp)
        val w = Color.WHITE; val b = Color.BLACK
        shade = when {
            t.light -> unit(Tint.alpha(w, 90), Tint.alpha(w, 0), Tint.alpha(b, if (deep) 14 else 8))
            else -> unit(Tint.alpha(w, if (deep) 34 else 20), Tint.alpha(w, 4), Tint.alpha(b, if (deep) 34 else 22))
        }
        accentShade = unit(Tint.alpha(w, if (t.light) 26 else 58), Tint.alpha(w, 0), Tint.alpha(b, 16))
        // The bright edge lives on the top of the key only; lower down it would read as an outline.
        edge = if (t.light) unit(Tint.alpha(w, 235), Tint.alpha(w, 60), Tint.alpha(b, 8), 0.4f) else unit(Tint.alpha(w, 72), Tint.alpha(w, 10), Tint.alpha(w, 3), 0.3f)
        accent = LinearGradient(0f, 0f, 1f, 1f, t.accent, t.accent2, Shader.TileMode.CLAMP)
        wallShade = unit(0, 0, Tint.alpha(b, if (t.light) 26 else 90), 0.86f)
        ground = Tint.mix(t.bgTop, t.bgBottom, 0.5f)
        val g = if (t.light) Tint.mix(t.accent, w, 0.15f) else Tint.mix(t.accent, w, 0.3f)
        glow = RadialGradient(0f, 0f, 1f, intArrayOf(Tint.alpha(g, if (t.light) 120 else 170), Tint.alpha(g, if (t.light) 60 else 80), Tint.alpha(g, 0)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
    }

    private fun unit(a: Int, b: Int, c: Int, mid: Float = 0.48f) = LinearGradient(0f, 0f, 0f, 1f, intArrayOf(a, b, c), floatArrayOf(0f, mid, 1f), Shader.TileMode.CLAMP)

    /** Makes the blurred picture that shows through translucent keys, from the finished background [bg]. */
    fun frostFrom(bg: Bitmap?) {
        if (bg == null) { frost = null; return }
        val w = max(2, bg.width / CELL); val h = max(2, bg.height / CELL)
        val small = Bitmap.createScaledBitmap(bg, w, h, true)
        val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        repeat(2) { blur(px, tmp, w, h, 1, w); blur(tmp, px, h, w, w, 1) }
        val out = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        frost = BitmapShader(out, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { m.setScale(bg.width / w.toFloat(), bg.height / h.toFloat()); setLocalMatrix(m) }
    }

    /** Box blur of radius 1 along one axis of an opaque picture. */
    private fun blur(src: IntArray, dst: IntArray, n: Int, lines: Int, step: Int, line: Int) {
        for (l in 0 until lines) for (i in 0 until n) {
            val o = l * line
            val a = src[o + max(0, i - 1) * step]; val b = src[o + i * step]; val c = src[o + min(n - 1, i + 1) * step]
            val r = ((a shr 16 and 0xff) + (b shr 16 and 0xff) + (c shr 16 and 0xff)) / 3
            val g = ((a shr 8 and 0xff) + (b shr 8 and 0xff) + (c shr 8 and 0xff)) / 3
            val bl = ((a and 0xff) + (b and 0xff) + (c and 0xff)) / 3
            dst[o + i * step] = (0xff shl 24) or (r shl 16) or (g shl 8) or bl
        }
    }

    private fun place(s: Shader, r: RectF, square: Boolean = false): Shader {
        m.setScale(if (square) r.width() else 1f, r.height()); m.postTranslate(r.left, r.top); s.setLocalMatrix(m); return s
    }

    /** One size of key drawn once: [under] = shadow and side wall, [over] = its lit surface. Keys sit on whole pixels, so it fits all alike. */
    private class Sprite(val w: Float, val h: Float, val fill: Int, val accent: Boolean, val under: Bitmap, val over: Bitmap)
    /** Kept between pages and languages, whose keys have mostly the same sizes: changing them is then quick. */
    private val sprites = ArrayList<Sprite>()
    /** Forgets the painted keys (the look changed, or the keyboard left the screen). */
    fun trim() { for (q in sprites) { q.under.recycle(); q.over.recycle() }; sprites.clear() }

    /**
     * Draws all resting keys (only for the cached picture: blurring needs a software canvas). Most keys share a few
     * sizes, so each kind is painted once and copied - a page change stays within a frame or two.
     */
    fun resting(c: Canvas, keys: List<KeyGeom>, view: View? = null, fillOf: (Key) -> Int): Boolean {
        if (styled) return styledKeys(c, keys, view, fillOf)
        if (sprites.size > MAX_SPRITES) trim()
        val chosen = keys.map { kg ->
            val r = kg.rect; val fill = fillOf(kg.key); val acc = kg.key.kind == KeyKind.ENTER
            sprites.firstOrNull { it.w == r.width() && it.h == r.height() && it.fill == fill && it.accent == acc } ?: run {
                val w = (r.width() + 2 * pad).toInt() + 1; val h = (r.height() + 2 * pad).toInt() + 1
                val under = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val over = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val f = kg.form!!
                Canvas(under).let { it.translate(pad - r.left, pad - r.top); shadow(it, f); if (f.depth > 0f) foot(it, f, fill, acc) }
                Canvas(over).let { it.translate(pad - r.left, pad - r.top); surface(it, f, fill, acc) }
                Sprite(r.width(), r.height(), fill, acc, under, over).also { sprites += it }
            }
        }
        for (i in keys.indices) c.drawBitmap(chosen[i].under, keys[i].rect.left - pad, keys[i].rect.top - pad, null)
        for (i in keys.indices) { glass(c, keys[i].form!!, chosen[i].fill, chosen[i].accent); c.drawBitmap(chosen[i].over, keys[i].rect.left - pad, keys[i].rect.top - pad, null) }
        return true
    }

    // ---- keys made of something ([KbTheme.keyStyle]) ----

    private val pad = kotlin.math.ceil(7 * dp)
    private val material by lazy { KeyMaterials() }
    private val fade = Paint(Paint.FILTER_BITMAP_FLAG)
    private var look: KeySprites.Look? = null
    val styled get() = look != null

    /** Paints one key for [KeySprites]. */
    internal fun sprite(kg: KeyGeom): KeySprite {
        val r = kg.rect; val f = kg.form!!; val role = kg.role; val style = theme.keyStyle!!
        fun paper(paint: (Canvas) -> Unit) = Bitmap.createBitmap((r.width() + 2 * pad).toInt() + 1, (r.height() + 2 * pad).toInt() + 1, Bitmap.Config.ARGB_8888).also { b -> paint(Canvas(b).apply { translate(pad - r.left, pad - r.top) }) }
        return KeySprite(role.kind, KeyMaterials.look(style, role), r.width(), r.height(), paper { shadow(it, f); material.under(it, theme, style, role, f, dp) },
            paper { material.over(it, theme, style, role, f, dp, false) }, paper { material.over(it, theme, style, role, f, dp, true) }).also { material.done() }
    }

    /** The keyboard left the screen: only what its [keys] need stays. */
    internal fun rest(keys: List<KeyGeom>) = KeySprites.rest(look, keys)

    /** The resting keys of such a theme. False = they are still being painted, and plain keys in the same colors stand in for them. */
    private fun styledKeys(c: Canvas, keys: List<KeyGeom>, view: View?, fillOf: (Key) -> Int): Boolean {
        val l = look!!
        if (!KeySprites.ready(l, keys, view)) {
            for (kg in keys) { paint.shader = null; paint.color = if (KeyMaterials.clear(l.theme.keyStyle!!)) fillOf(kg.key) else material.face(theme, l.theme.keyStyle!!, kg.role); c.drawPath(kg.form!!.cap, paint) }
            return false
        }
        val all = keys.map { KeySprites.find(l, it) }
        for (i in keys.indices) all[i]?.let { c.drawBitmap(it.under, keys[i].rect.left - pad, keys[i].rect.top - pad, null) }
        for (i in keys.indices) { glass(c, keys[i].form!!, fillOf(keys[i].key), false); all[i]?.let { c.drawBitmap(it.over, keys[i].rect.left - pad, keys[i].rect.top - pad, null) } }
        return true
    }

    /** A key of such a theme in motion: [p] 1 = fully down. [lit] = Shift is on. */
    fun live(c: Canvas, kg: KeyGeom, fill: Int, p: Float, lit: Boolean, keys: List<KeyGeom>, view: View?) {
        val f = kg.form!!; val r = kg.rect; val s = KeySprites.find(look!!, kg); val style = theme.keyStyle!!; val q = if (lit) 1f else p
        c.save(); c.clipRect(r.left - EDGE_X * dp, r.top - EDGE_Y * dp, r.right + EDGE_X * dp, r.bottom + EDGE_Y * dp)
        if (s == null) { // not painted yet, given back while the keyboard was hidden, or no memory
            if (view != null && Background.on) KeySprites.ready(look!!, keys, view)
            material.under(c, theme, style, kg.role, f, dp); c.translate(0f, f.depth * 0.82f * p); material.over(c, theme, style, kg.role, f, dp, q > 0.3f); material.done()
        } else {
            val x = r.left - pad; val y = r.top - pad
            c.drawBitmap(s.under, x, y, null); c.translate(0f, f.depth * 0.82f * p); glass(c, f, fill, false)
            if (q < 1f) c.drawBitmap(s.over, x, y, null)
            if (q > 0f) { fade.alpha = (q * 255).toInt(); c.drawBitmap(s.down, x, y, fade) }
        }
        c.restore()
    }

    private fun shadow(c: Canvas, f: KeyForm) {
        val col = if (overPhoto) 0x50000000 else theme.keyShadow
        if (col ushr 24 == 0) return
        val body = if (f.depth > 0f) f.wall else f.cap
        c.save(); c.clipOutPath(body) // translucent keys must not show their own shadow
        soft.color = col; soft.alpha = (col ushr 24) * (if (theme.light) 120 else 170) / 255
        c.translate(0f, 1.7f * dp); c.drawPath(body, soft)
        paint.shader = null; paint.color = col; if (theme.light) paint.alpha = (col ushr 24) * 215 / 255
        c.translate(0f, -0.6f * dp); c.drawPath(body, paint)
        c.restore()
    }

    /** The crisp part of the shadow alone, for a key in motion ([strength] 0..1). */
    fun contact(c: Canvas, f: KeyForm, strength: Float) {
        val col = if (overPhoto) 0x50000000 else theme.keyShadow
        if (col ushr 24 == 0) return
        paint.shader = null; paint.color = col; paint.alpha = ((col ushr 24) * strength * 0.8f).toInt()
        val body = if (f.depth > 0f) f.wall else f.cap
        c.save(); c.clipOutPath(body); c.translate(0f, 1.1f * dp); c.drawPath(body, paint); c.restore()
    }

    /** Darkens a pressed Enter (its color is a gradient, not one that can be mixed). */
    fun dim(c: Canvas, f: KeyForm, p: Float) {
        paint.shader = null; paint.color = if (theme.light) Tint.alpha(Color.BLACK, (46 * p).toInt()) else Tint.alpha(Color.WHITE, (56 * p).toInt())
        c.save(); c.translate(0f, f.depth * 0.82f * p); c.drawPath(f.cap, paint); c.restore()
    }

    /** One key in motion; [isAccent] = the Enter gradient instead of [fill]. [sink] 0..1 = how far a deep key is pressed. */
    fun body(c: Canvas, f: KeyForm, fill: Int, isAccent: Boolean, sink: Float = 0f) {
        if (f.depth > 0f) { foot(c, f, fill, isAccent); c.save(); c.translate(0f, f.depth * 0.82f * sink) }
        glass(c, f, fill, isAccent); surface(c, f, fill, isAccent)
        if (f.depth > 0f) c.restore()
    }

    private fun foot(c: Canvas, f: KeyForm, fill: Int, isAccent: Boolean) {
        paint.shader = null; paint.color = side(fill, isAccent); c.drawPath(f.base, paint)
        paint.color = Color.BLACK; paint.shader = place(wallShade, f.rect); c.drawPath(f.base, paint); paint.shader = null
    }

    /** The blurred background seen through a translucent key. */
    private fun glass(c: Canvas, f: KeyForm, fill: Int, isAccent: Boolean) {
        val fr = frost ?: return
        if (isAccent || (fill ushr 24 == 255 && !overPhoto)) return
        paint.color = Color.BLACK; paint.shader = fr; c.drawPath(f.cap, paint); paint.shader = null
    }

    private fun surface(c: Canvas, f: KeyForm, fill: Int, isAccent: Boolean) {
        if (isAccent) { paint.color = Color.BLACK; paint.shader = place(accent, f.top, true) }
        else {
            // Over a photo every key gets the same veil; clear glass (שקיעה, זכוכית) would leave white letters on a bright sky.
            paint.shader = null; paint.color = if (overPhoto) Tint.alpha(KeyboardView.over(fill, ground), PHOTO_VEIL) else fill
        }
        c.drawPath(f.cap, paint)
        paint.color = Color.BLACK; paint.shader = place(if (isAccent) accentShade else shade, f.top); c.drawPath(f.cap, paint); paint.shader = null
        if (theme.keyStroke != 0 && !isAccent) { stroke.shader = null; stroke.color = theme.keyStroke; c.drawPath(f.rim, stroke) }
        stroke.color = Color.BLACK; stroke.shader = place(edge, f.top); c.drawPath(f.rim, stroke); stroke.shader = null
    }

    /** The side wall of a deep key: its own color in the shade (tinted, never plain gray). */
    private fun side(fill: Int, isAccent: Boolean): Int = when {
        isAccent -> Tint.mix(theme.accent2, Color.BLACK, 0.34f)
        theme.light -> Tint.mix(KeyboardView.over(fill, ground), Tint.mix(Tint.solid(theme.keyShadow), Color.BLACK, 0.06f), 0.78f)
        else -> Tint.mix(KeyboardView.over(fill, ground), Color.BLACK, 0.42f)
    }

    /** A light that blooms from the middle of a released key and fades ([t] 0..1). */
    fun bloom(c: Canvas, f: KeyForm, t: Float) {
        val r = f.top; val rad = max(r.height(), min(r.width(), r.height() * 2f)) * (0.45f + 0.65f * t)
        m.setScale(rad, rad); m.postTranslate(r.centerX(), r.centerY()); glow.setLocalMatrix(m)
        paint.color = Color.BLACK; paint.alpha = ((1f - t) * 255).toInt(); paint.shader = glow
        c.drawPath(f.cap, paint); paint.shader = null; paint.alpha = 255
    }

    private companion object {
        const val CELL = 8
        const val MAX_SPRITES = 60
        const val PHOTO_VEIL = 0x9C
    }
}

/**
 * The light that follows a gliding finger: a comet that tapers and fades towards its tail, from accent to accent2.
 * Points live in fixed arrays and the ribbon is one reused path, so drawing it allocates nothing.
 */
class GlideTrail(private val dp: Float) {
    private val xs = FloatArray(N); private val ys = FloatArray(N); private val ts = LongArray(N)
    private var head = 0; private var count = 0
    private val px = FloatArray(N); private val py = FloatArray(N); private val pw = FloatArray(N)
    private val ribbon = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val m = Matrix()
    private var color: Shader? = null
    private var spark = Color.WHITE

    fun setup(t: KbTheme) {
        // Radial around the finger: works for loops too, where a line from tail to head has no direction.
        color = RadialGradient(0f, 0f, 1f, intArrayOf(t.accent, t.accent, t.accent2), floatArrayOf(0f, 0.2f, 1f), Shader.TileMode.CLAMP)
        spark = Tint.mix(t.accent, Color.WHITE, if (t.light) 0.55f else 0.8f)
    }

    fun clear() { count = 0 }
    fun add(x: Float, y: Float, time: Long) { xs[head] = x; ys[head] = y; ts[head] = time; head = (head + 1) % N; if (count < N) count++ }

    /** Draws the trail as it looks at [now], all of it at [fade] opacity; [still] = no motion (animations off). */
    fun draw(c: Canvas, now: Long, fade: Float, still: Boolean) {
        if (count < 2 || fade <= 0f) return
        // Newest first; the width shrinks with age and along the line.
        var n = 0; var far = 1f
        for (i in 0 until count) {
            val k = (head - 1 - i + N) % N
            val life = if (still) 1f - i / (count * 1.15f) else 1f - (now - ts[k]) / LIFE
            if (life <= 0f && n >= 2) break
            // light smoothing takes the jitter out of the finger's samples
            val a = (head - 1 - max(0, i - 1) + N) % N; val b = (head - 1 - min(count - 1, i + 1) + N) % N
            px[n] = if (i == 0) xs[k] else (xs[a] + 2 * xs[k] + xs[b]) / 4; py[n] = if (i == 0) ys[k] else (ys[a] + 2 * ys[k] + ys[b]) / 4
            pw[n] = max(0f, life).let { it * (0.55f + 0.45f * it) }
            val dx = px[n] - px[0]; val dy = py[n] - py[0]; far = max(far, kotlin.math.hypot(dx, dy)); n++
        }
        if (n < 2) return
        val sh = color ?: return
        m.setScale(far, far); m.postTranslate(px[0], py[0]); sh.setLocalMatrix(m)
        paint.color = Color.BLACK; paint.shader = sh
        layer(c, n, 11f, 0.055f * fade); layer(c, n, 8.8f, 0.065f * fade); layer(c, n, 6.9f, 0.085f * fade); layer(c, n, 5.2f, 0.12f * fade); layer(c, n, 3.2f, 0.96f * fade)
        paint.shader = null; paint.color = spark; layer(c, n, 1.15f, 0.85f * fade)
        paint.alpha = (255 * fade).toInt(); c.drawCircle(px[0], py[0], 2.6f * dp, paint)
    }

    /** One ribbon around the line, [half] dp to each side at the finger. */
    private fun layer(c: Canvas, n: Int, half: Float, alpha: Float) {
        ribbon.rewind()
        side(n, half * dp, false); side(n, half * dp, true)
        ribbon.close()
        paint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        c.drawPath(ribbon, paint)
        c.drawCircle(px[0], py[0], half * dp * pw[0], paint.also { if (alpha < 0.5f) it.alpha = (alpha * 160).toInt() })
    }

    private fun side(n: Int, half: Float, back: Boolean) {
        var lx = 0f; var ly = 0f
        for (j in 0 until n) {
            val i = if (back) n - 1 - j else j
            val a = max(0, i - 1); val b = min(n - 1, i + 1)
            var dx = px[b] - px[a]; var dy = py[b] - py[a]; val d = max(0.01f, kotlin.math.hypot(dx, dy)); dx /= d; dy /= d
            val s = (if (back) -half else half) * pw[i]
            val x = px[i] - dy * s; val y = py[i] + dx * s
            if (j == 0) { if (back) ribbon.lineTo(x, y) else ribbon.moveTo(x, y) } else ribbon.quadTo(lx, ly, (lx + x) / 2, (ly + y) / 2)
            lx = x; ly = y
        }
        ribbon.lineTo(lx, ly)
    }

    private companion object {
        const val N = 160
        /** How long a point of the trail stays lit, ms. */
        const val LIFE = 620f
    }
}
