package il.elharar.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Background art of a theme, drawn in code (no bitmaps in the APK): one picture across the strip and the keys.
 * The strip is the only open window, so every scene keeps its best part there; under the keys it shows through
 * their frosted glass. Every scene stays within a tonal range where the theme's text is readable straight on it,
 * and ends in [KbTheme.bgBottom], the color of the navigation bar below.
 */
object ThemeArt {
    /** [bmp] null = there was no memory for it. */
    private class Entry(val key: SceneKey, val bmp: Bitmap?) {
        /** When the picture started to appear; 0 = it is simply there, [WAITED] = views were already drawn without it. */
        var since = 0L
    }
    private data class SceneKey(val art: String, val end: Int, val w: Int, val h: Int)
    /** Newest last. Two sizes: letters and symbols pages differ in height. */
    private val cache = ArrayList<Entry>(3)
    private val src = Rect()
    private val dst = RectF()
    private val fading = Paint(Paint.FILTER_BITMAP_FLAG)
    private const val WAITED = -1L

    /** What a view got from [draw]: the picture, the picture on its way in (draw again), a stretched stand-in, or nothing yet. */
    enum class State { READY, FADING, STRETCHED, WAITING }

    /**
     * Draws the slice of [t]'s art that belongs to a view of [w] x [h] px whose top is [offsetY] px below the top of
     * the whole keyboard ([totalHeight] px). No-op when the theme has no art.
     */
    fun draw(c: Canvas, t: KbTheme, w: Int, h: Int, offsetY: Int, totalHeight: Int) = draw(c, t, w, h, offsetY, totalHeight, null)

    /** The same with a [paint] (its alpha is used for cross-fades). */
    @Synchronized fun draw(c: Canvas, t: KbTheme, w: Int, h: Int, offsetY: Int, totalHeight: Int, paint: Paint?) {
        val art = t.art ?: return
        if (w <= 0 || h <= 0) return
        val total = max(totalHeight, offsetY + h)
        val e = find(art, t.bgBottom, w, total) ?: Entry(SceneKey(art, t.bgBottom, w, total), picture(t, w, total)).also { add(it) }
        blit(c, e, w, h, offsetY, total, paint)
    }

    /**
     * For views: never paints a scene on the main thread (that takes many frames). Until it is ready nothing is drawn,
     * or the same scene in another height, stretched; [view] is redrawn when it is there. [fade] = let it fade in.
     */
    @Synchronized fun draw(c: Canvas, t: KbTheme, w: Int, h: Int, offsetY: Int, totalHeight: Int, view: View, fade: Boolean): State {
        val art = t.art ?: return State.READY
        if (w <= 0 || h <= 0) return State.READY
        if (!Background.on) { draw(c, t, w, h, offsetY, totalHeight, null); return State.READY }
        val total = max(totalHeight, offsetY + h)
        val e = find(art, t.bgBottom, w, total)
        if (e == null) {
            val like = near(art, t.bgBottom, w, total)?.takeIf { it.bmp != null }
            if (like != null) blit(c, like, w, h, offsetY, total, null)
            make(t, w, total, view); return if (like != null) State.STRETCHED else State.WAITING
        }
        if (!fade || e.since == 0L) { blit(c, e, w, h, offsetY, total, null); return State.READY }
        val now = android.os.SystemClock.uptimeMillis()
        if (e.since == WAITED) e.since = now
        val q = (now - e.since) / KeyboardView.GHOST_MS
        if (q >= 1f) { e.since = 0L; blit(c, e, w, h, offsetY, total, null); return State.READY }
        near(art, t.bgBottom, w, total)?.let { blit(c, it, w, h, offsetY, total, null) }
        // In step with the keys, whose old picture fades out over the new one.
        fading.alpha = ((1 - (1 - q) * (1 - q)) * 255).toInt(); blit(c, e, w, h, offsetY, total, fading)
        return State.FADING
    }

    /** Only if the scene is still at hand (an old theme that is fading away is not worth painting again). */
    @Synchronized fun drawIfReady(c: Canvas, t: KbTheme, w: Int, h: Int, offsetY: Int, totalHeight: Int, paint: Paint) {
        val total = max(totalHeight, offsetY + h)
        find(t.art ?: return, t.bgBottom, w, total)?.let { blit(c, it, w, h, offsetY, total, paint) }
    }

    /** Starts painting the scene for a keyboard of this size, before its views are drawn for the first time. */
    @Synchronized fun prepare(t: KbTheme, w: Int, totalHeight: Int) {
        if (!Background.on || w <= 0 || totalHeight <= 0) return
        if (find(t.art ?: return, t.bgBottom, w, totalHeight) == null) make(t, w, totalHeight, null)
    }

    /** The phone needs memory. Views that still want a scene ask for it again. */
    @Synchronized fun clear() { cache.clear(); KeySprites.clear() }

    /** The keyboard is hidden: the scenes of other themes, which it showed before, go. */
    @Synchronized fun rest(t: KbTheme) { cache.removeAll { it.key.art != t.art || it.key.end != t.bgBottom } }

    private fun make(t: KbTheme, w: Int, h: Int, view: View?) {
        val key = SceneKey(t.art!!, t.bgBottom, w, h)
        Background.want(key, view, urgent = true) { waited ->
            val e = Entry(key, picture(t, w, h)); if (waited()) e.since = WAITED
            synchronized(this) { add(e) }
        }
    }

    private fun find(art: String, end: Int, w: Int, h: Int): Entry? {
        for (i in cache.indices) { val k = cache[i].key; if (k.w == w && k.h == h && k.end == end && k.art == art) return cache[i] }
        return null
    }
    private fun near(art: String, end: Int, w: Int, h: Int): Entry? {
        for (i in cache.indices.reversed()) { val k = cache[i].key; if (k.w == w && k.h != h && k.end == end && k.art == art) return cache[i] }
        return null
    }
    private fun add(e: Entry) {
        // Not recycled: a view may still be fading the old picture out.
        if (cache.size >= 2) cache.removeAt(0)
        cache += e
    }

    private fun blit(c: Canvas, e: Entry, w: Int, h: Int, offsetY: Int, total: Int, paint: Paint?) {
        val b = e.bmp ?: return
        if (b.height == total) src.set(0, offsetY, w, offsetY + h)
        else { val k = b.height / total.toFloat(); src.set(0, (offsetY * k).toInt(), w, min(b.height, ((offsetY + h) * k).toInt())) }
        dst.set(0f, 0f, w.toFloat(), h.toFloat())
        c.drawBitmap(b, src, dst, paint)
    }

    private fun picture(t: KbTheme, w: Int, h: Int): Bitmap? = try {
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { paint(Canvas(it), t, w.toFloat(), h.toFloat()) }
    } catch (_: Throwable) { null } // out of memory

    // ---------------- drawing kit ----------------

    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val path = Path()
    /** The kit is shared, so only one scene is painted at a time. Not the lock of the finished pictures: a view never waits for a brush. */
    private val kit = Any()

    private fun c(hex: Long) = hex.toInt()
    private fun a(color: Int, alpha: Float) = Tint.alpha(color, (alpha * 255).toInt().coerceIn(0, 255))

    /** Draws the whole scene of [t] at any size (also used small, for theme previews). */
    fun paint(c: Canvas, t: KbTheme, w: Float, h: Float): Unit = synchronized(kit) {
        p.reset(); p.isAntiAlias = true; p.isDither = true; p.isFilterBitmap = true
        // Landscape is wide and low: things keep the size that fits the height, and there are simply more of them.
        val s = Scene(c, w, h, min(w / 412f, h / 300f), t)
        when (t.art) {
            "jerusalem" -> s.jerusalem()
            "negev" -> s.negev()
            "sea" -> s.sea()
            "aurora" -> s.aurora()
            "almond" -> s.almond()
            "city" -> s.city()
            "topo" -> s.topo()
            "mosaic" -> s.mosaic()
            "wash" -> s.wash()
            "citrus" -> s.citrus()
            "orbs" -> s.orbs()
            else -> ThemeWorlds.paint(c, t, w, h)
        }
        p.shader = null
    }

    /** One picture: [w] x [h] px, [u] = one dp-like unit (the scene is composed for a 412 units wide keyboard). */
    private class Scene(val c: Canvas, val w: Float, val h: Float, val u: Float, val t: KbTheme) {
        val x1 = w / u
        val y1 = h / u

        fun fill(color: Int) { p.shader = null; p.style = Paint.Style.FILL; p.color = color }
        fun line(color: Int, width: Float) {
            p.shader = null; p.style = Paint.Style.STROKE; p.color = color; p.strokeWidth = width * u
            p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        }

        /** Vertical gradient over the whole width between two heights given as shares of the picture. */
        fun sky(vararg stops: Pair<Float, Int>) = band(0f, 1f, *stops)
        fun band(from: Float, to: Float, vararg stops: Pair<Float, Int>) {
            p.style = Paint.Style.FILL; p.color = Color.BLACK
            p.shader = LinearGradient(0f, from * h, 0f, to * h, IntArray(stops.size) { stops[it].second }, FloatArray(stops.size) { stops[it].first }, Shader.TileMode.CLAMP)
            c.drawRect(0f, from * h, w, to * h, p); p.shader = null
        }

        fun glow(x: Float, y: Float, r: Float, color: Int, alpha: Float) {
            p.style = Paint.Style.FILL; p.color = Color.BLACK
            // bell-shaped: no visible ring at the edge
            p.shader = RadialGradient(x, y, r, intArrayOf(a(color, alpha), a(color, alpha * 0.82f), a(color, alpha * 0.42f), a(color, alpha * 0.12f), a(color, 0f)), floatArrayOf(0f, 0.22f, 0.5f, 0.77f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, p); p.shader = null
        }

        /** Melts the bottom into the navigation bar's color. */
        fun settle(from: Float = 0.84f) = band(from, 1f, 0f to a(t.bgBottom, 0f), 0.8f to a(t.bgBottom, 0.85f), 1f to t.bgBottom)

        /** Calms the strip, where words stand directly on the picture. */
        fun quietStrip(alpha: Float) = band(0f, 0.2f, 0f to a(t.bgTop, alpha * 0.55f), 0.2f to a(t.bgTop, alpha), 0.5f to a(t.bgTop, alpha), 1f to a(t.bgTop, 0f))

        /** Fills under the curve y = [f](x) (px) down to [bottom]. */
        inline fun hill(color: Int, bottom: Float = h, step: Float = 4f * u, f: (Float) -> Float) {
            path.reset(); path.moveTo(0f, bottom)
            var x = 0f
            while (x < w + step) { path.lineTo(x, f(x)); x += step }
            path.lineTo(w + step, bottom); path.close()
            p.style = Paint.Style.FILL; p.color = color
            c.drawPath(path, p)
        }

        // ---- Jerusalem at dusk ----

        private fun dome(cx: Float, base: Float, r: Float, color: Int, tall: Float = 1.05f) {
            fill(color)
            path.reset(); path.moveTo(cx - r, base)
            path.cubicTo(cx - r * 1.12f, base - r * 0.72f * tall, cx - r * 0.5f, base - r * 1.02f * tall, cx, base - r * 1.22f * tall)
            path.cubicTo(cx + r * 0.5f, base - r * 1.02f * tall, cx + r * 1.12f, base - r * 0.72f * tall, cx + r, base)
            path.close(); c.drawPath(path, p)
        }

        private fun house(x: Float, base: Float, ww: Float, hh: Float, color: Int, r: Random, windows: Int) {
            fill(color); c.drawRect(x, base - hh, x + ww, h, p)
            when (r.nextInt(5)) {
                0 -> { dome(x + ww / 2, base - hh, ww * 0.36f, color, 0.8f) }
                1 -> c.drawRect(x + ww * 0.6f, base - hh - 5 * u, x + ww * 0.86f, base - hh, p)
                2 -> { c.drawRect(x + ww * 0.1f, base - hh - 3 * u, x + ww * 0.45f, base - hh, p) }
            }
            // Lit arched windows.
            fill(windows)
            val n = (ww / (9 * u)).toInt()
            for (i in 0 until n) for (row in 0 until 9) if (r.nextFloat() < 0.24f) {
                val wx = x + ww * (i + 0.5f) / n; val wy = base - hh + 8 * u + row * 11 * u
                c.drawRoundRect(wx - 1.1f * u, wy - 2.2f * u, wx + 1.1f * u, wy + 2.2f * u, 1.1f * u, 1.1f * u, p)
            }
        }

        private fun cypress(cx: Float, base: Float, hh: Float, color: Int) {
            val ww = hh * 0.13f
            fill(color); path.reset(); path.moveTo(cx, base - hh)
            path.cubicTo(cx + ww * 0.9f, base - hh * 0.62f, cx + ww * 1.45f, base - hh * 0.2f, cx + ww * 0.35f, base)
            path.lineTo(cx - ww * 0.35f, base)
            path.cubicTo(cx - ww * 1.45f, base - hh * 0.2f, cx - ww * 0.9f, base - hh * 0.62f, cx, base - hh)
            c.drawPath(path, p)
        }

        fun jerusalem() {
            val r = Random(7)
            sky(0f to c(0xFF16254A), 0.055f to c(0xFF3A3458), 0.105f to c(0xFF7A403C), 0.15f to c(0xFFA0522C), 0.2f to c(0xFF8C442D), 1f to c(0xFF2A1B2C))
            glow(0.67f * w, 0.15f * h, 150 * u, c(0xFFE08A3C), 0.26f)
            // thin evening clouds
            for (i in 0..6) {
                val y = (10 + i * 5.2f) * u; val x = r.nextFloat() * w; val l = (50 + r.nextInt(90)) * u
                fill(a(c(0xFFE79A62), 0.10f + 0.03f * i)); c.drawRoundRect(x - l, y, x + l, y + 1.5f * u, 1 * u, 1 * u, p)
            }
            // Far ridge: the Mount of Olives with its tower.
            hill(c(0xFF7A3F38), step = 6 * u) { x -> h * 0.135f - sin(x / w * PI.toFloat() * 1.3f + 0.4f) * 9 * u }
            fill(c(0xFF7A3F38)); c.drawRect(0.885f * w, 0.062f * h, 0.885f * w + 5 * u, 0.14f * h, p)
            path.reset(); path.moveTo(0.885f * w - 1 * u, 0.064f * h); path.lineTo(0.885f * w + 2.5f * u, 0.028f * h); path.lineTo(0.885f * w + 6 * u, 0.064f * h); path.close(); c.drawPath(path, p)
            // The old city: the golden dome stands in the strip, between the words.
            val base = 0.158f * h
            val far = c(0xFF4B2B38)
            var x = -6f * u
            while (x < w) { val ww = (15 + r.nextInt(17)) * u; house(x, base, ww, (3 + r.nextInt(11)) * u, far, r, a(c(0xFFFFC46B), 0.75f)); x += ww - 1 * u }
            fun grandDome(cx: Float, rr: Float) {
                fill(far); c.drawRect(cx - rr * 1.75f, base - rr * 0.62f, cx + rr * 1.75f, base + 6 * u, p)
                fill(c(0xFF6A3F3C)); c.drawRect(cx - rr, base - rr * 1.02f, cx + rr, base - rr * 0.6f, p)
                fill(a(c(0xFFFFC46B), 0.7f))
                for (i in -3..3) c.drawRoundRect(cx + i * rr * 0.27f - 0.8f * u, base - rr * 0.94f, cx + i * rr * 0.27f + 0.8f * u, base - rr * 0.7f, u, u, p)
                dome(cx, base - rr, rr * 0.96f, 0xFF000000.toInt())
                p.shader = LinearGradient(cx - rr, 0f, cx + rr, 0f, intArrayOf(c(0xFF8A5420), c(0xFFC98A2E), c(0xFFF0BE5A), c(0xFFA86A24)), floatArrayOf(0f, 0.38f, 0.68f, 1f), Shader.TileMode.CLAMP)
                p.color = Color.BLACK; c.drawPath(path, p); p.shader = null
                line(c(0xFFD9A040), 1.1f); c.drawLine(cx, base - rr * 2.25f, cx, base - rr * 2.6f, p)
            }
            grandDome(0.342f * w, 12.5f * u)
            fill(far)
            for ((tx, th) in listOf(0.115f to 25f, 0.435f to 20f, 0.72f to 29f)) { // towers and minarets
                c.drawRect(tx * w - 2.4f * u, base - th * u, tx * w + 2.4f * u, base, p); c.drawRect(tx * w - 3.8f * u, base - th * u * 0.78f, tx * w + 3.8f * u, base - th * u * 0.70f, p)
                dome(tx * w, base - th * u, 2.6f * u, far, 1.3f)
            }
            dome(0.60f * w, base - 9 * u, 9 * u, c(0xFF5A3340), 0.95f); fill(c(0xFF5A3340)); c.drawRect(0.60f * w - 9.6f * u, base - 9.5f * u, 0.60f * w + 9.6f * u, base + 4 * u, p)
            // Nearer roofs, then the city wall, then the valley.
            x = -10f * u
            while (x < w) { val ww = (24 + r.nextInt(24)) * u; house(x, 0.31f * h, ww, r.nextInt(30) * u, c(if (r.nextBoolean()) 0xFF3D2334 else 0xFF442838), r, a(c(0xFFFFBE62), 0.8f)); x += ww - 1 * u }
            for (i in 0..8) cypress((0.05f + i * 0.118f + r.nextFloat() * 0.05f) * w, 0.40f * h, (34 + r.nextInt(26)) * u, c(0xFF1E2A2C))
            val wall = 0.46f * h
            band(0.46f, 0.72f, 0f to c(0xFF8A5638), 1f to c(0xFF4B2C31))
            fill(c(0xFF8A5638)); x = 0f
            while (x < w) { c.drawRoundRect(x, wall - 7 * u, x + 8 * u, wall + 2 * u, 1.5f * u, 1.5f * u, p); x += 13 * u }
            line(a(c(0xFF2A1826), 0.35f), 0.9f)
            for (row in 0..7) { val y = wall + (8 + row * 11) * u; c.drawLine(0f, y, w, y, p); x = (row % 2) * 9 * u; while (x < w) { c.drawLine(x, y, x, y + 11 * u, p); x += (17 + r.nextInt(9)) * u } }
            fill(c(0xFF2A1828)) // the gate
            path.reset(); path.moveTo(0.5f * w - 17 * u, 0.72f * h); path.lineTo(0.5f * w - 17 * u, 0.56f * h)
            path.quadTo(0.5f * w - 16 * u, 0.50f * h, 0.5f * w, 0.485f * h); path.quadTo(0.5f * w + 16 * u, 0.50f * h, 0.5f * w + 17 * u, 0.56f * h); path.lineTo(0.5f * w + 17 * u, 0.72f * h); path.close(); c.drawPath(path, p)
            glow(0.5f * w, 0.64f * h, 36 * u, c(0xFFFFB45A), 0.4f)
            hill(c(0xFF33202C)) { xx -> 0.71f * h + sin(xx / w * 5f) * 8 * u }
            for (i in 0..10) { fill(c(0xFF27312C)); val cx = r.nextFloat() * w; val cy = (0.745f + r.nextFloat() * 0.06f) * h; c.drawOval(cx - 15 * u, cy - 8 * u, cx + 15 * u, cy + 8 * u, p) }
            hill(c(0xFF241826)) { xx -> 0.83f * h + sin(xx / w * 4f + 2f) * 9 * u }
            settle(0.8f)
        }

        // ---- Negev night ----

        fun stars(r: Random, n: Int, bottom: Float, tint: Int) {
            for (i in 0 until n) {
                val x = r.nextFloat() * w; val y = r.nextFloat().pow(1.25f) * bottom; val m = r.nextFloat()
                fill(a(if (r.nextInt(5) == 0) c(0xFFFFE0B8) else tint, 0.25f + 0.6f * m * m)); c.drawCircle(x, y, (0.35f + 0.75f * m * m) * u, p)
            }
        }

        /** A soft texture computed on a small grid and stretched smoothly: cheap even for a whole-keyboard glow. */
        inline fun soft(cell: Float, bottom: Float, f: (Float, Float) -> Int) {
            val gw = max(2, (x1 / cell).toInt()); val gh = max(2, (bottom / u / cell).toInt())
            val px = IntArray(gw * gh)
            for (j in 0 until gh) for (i in 0 until gw) px[j * gw + i] = f((i + 0.5f) / gw, (j + 0.5f) / gh * bottom / h)
            val b = Bitmap.createBitmap(px, gw, gh, Bitmap.Config.ARGB_8888)
            p.style = Paint.Style.FILL; p.shader = null; p.color = Color.BLACK
            c.drawBitmap(b, null, RectF(0f, 0f, w, bottom), p)
        }

        fun negev() {
            val r = Random(21)
            sky(0f to c(0xFF070D22), 0.12f to c(0xFF0F1D3C), 0.26f to c(0xFF22375A), 0.36f to c(0xFF4A4A5C), 1f to c(0xFF120E16))
            // The Milky Way: a diagonal band with dark lanes.
            soft(4f, h * 0.42f) { x, y ->
                val d = (y - 0.02f - x * 0.24f) / 0.075f
                val n = noise(x * 9f, y * 22f, 3) * 0.6f + noise(x * 24f, y * 50f, 5) * 0.4f
                val m = exp(-d * d) * (0.35f + 0.9f * n) - exp(-(d - 0.15f).pow(2) * 9f) * 0.45f * n
                a(Tint.mix(c(0xFF5B79B8), c(0xFFD9B79A), exp(-d * d * 2f) * n), (m * 0.62f).coerceIn(0f, 0.6f))
            }
            stars(r, 330, h * 0.34f, c(0xFFDCE8FF))
            for (i in 0..70) { val x = r.nextFloat(); fill(a(c(0xFFFFFFFF), 0.5f)); c.drawCircle(x * w, (0.02f + x * 0.24f + (r.nextGaussian() * 0.03f).toFloat()) * h, 0.5f * u, p) }
            for ((sx, sy, sr) in listOf(Triple(0.235f, 0.03f, 4.6f), Triple(0.50f, 0.115f, 3.4f), Triple(0.79f, 0.027f, 3.8f), Triple(0.045f, 0.118f, 3f))) { // sparkling ones
                glow(sx * w, sy * h, sr * 2.4f * u, c(0xFFBFD6FF), 0.5f)
                fill(c(0xFFF2F6FF)); path.reset(); val cx = sx * w; val cy = sy * h; val q = sr * u; val k = q * 0.12f
                path.moveTo(cx, cy - q); path.quadTo(cx + k, cy - k, cx + q, cy); path.quadTo(cx + k, cy + k, cx, cy + q); path.quadTo(cx - k, cy + k, cx - q, cy); path.quadTo(cx - k, cy - k, cx, cy - q); c.drawPath(path, p)
            }
            // Crescent moon
            val mx = 0.937f * w; val my = 0.052f * h; val mr = 7.2f * u
            glow(mx, my, 34 * u, c(0xFFF2D9A6), 0.35f)
            fill(c(0xFFF6E3BC)); path.reset(); path.addCircle(mx, my, mr, Path.Direction.CW)
            val bite = Path().apply { addCircle(mx - mr * 0.5f, my - mr * 0.28f, mr * 0.88f, Path.Direction.CW) }
            path.op(bite, Path.Op.DIFFERENCE); c.drawPath(path, p)
            // Dunes: each with a sharp crest, a moonlit side and a shaded one.
            fun dune(y0: Float, amp: Float, f: Float, ph: Float, lit: Int, dark: Int) {
                val crest = { x: Float -> y0 * h - amp * u * (sin(x / w * f + ph) + 0.38f * sin(x / w * f * 2.1f + ph * 1.7f)) }
                p.shader = LinearGradient(0f, y0 * h - amp * 1.3f * u, 0f, y0 * h + 90 * u, lit, dark, Shader.TileMode.CLAMP)
                hill(Color.BLACK, f = crest); p.shader = null
                // wind ripples
                line(a(dark, 0.4f), 0.8f)
                for (k in 1..7) { path.reset(); var x = 0f; while (x <= w) { val y = crest(x) + (k * 7.5f + 0.9f * k * sin(x / u / 23f + k)) * u; if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y); x += 6 * u }; c.drawPath(path, p) }
                line(a(c(0xFFE9C79A), 0.34f), 1f); path.reset(); var x = 0f; while (x <= w) { if (x == 0f) path.moveTo(x, crest(x)) else path.lineTo(x, crest(x)); x += 4 * u }; c.drawPath(path, p)
            }
            hill(c(0xFF2A3148), step = 7 * u) { x -> (0.335f - 0.03f * noise(x / w * 6f, 3f, 8)) * h } // the far crater rim
            dune(0.41f, 13f, 6.5f, 0.6f, c(0xFF8A5F48), c(0xFF452F36))
            dune(0.55f, 18f, 4.6f, 2.6f, c(0xFF734C3C), c(0xFF38252E))
            dune(0.71f, 20f, 3.7f, 5.0f, c(0xFF5A3C35), c(0xFF291C25))
            dune(0.87f, 15f, 5.1f, 1.4f, c(0xFF3C2A2D), c(0xFF17121A))
            settle(0.86f)
        }

        // ---- The Mediterranean ----

        fun sea() {
            val r = Random(5)
            sky(0f to c(0xFFFBEFD9), 0.07f to c(0xFFF3F2E2), 0.118f to c(0xFFD4EDEA), 1f to c(0xFF62B8C2))
            glow(0.83f * w, 0.115f * h, 62 * u, c(0xFFFFC46E), 0.6f)
            fill(c(0xFFFFD48A)); c.drawCircle(0.83f * w, 0.115f * h, 14 * u, p)
            fill(c(0xFF9AD5D6)); c.drawRect(0f, 0.118f * h, w, h, p)
            fill(a(c(0xFFFFE2A8), 0.8f)); for (i in 0..4) { val l = (13 - i * 2) * u; c.drawRoundRect(0.83f * w - l, (0.122f + i * 0.0085f) * h, 0.83f * w + l, (0.122f + i * 0.0085f) * h + 1.3f * u, u, u, p) }
            // A small sailing boat on the horizon
            val bx = 0.338f * w; val by = 0.1215f * h
            fill(c(0xFFFFFFFF)); path.reset(); path.moveTo(bx - 1 * u, by - 3.6f * u); path.lineTo(bx - 1 * u, by - 23 * u); path.lineTo(bx - 11 * u, by - 3.6f * u); path.close(); c.drawPath(path, p)
            fill(c(0xFFFFA27F)); path.reset(); path.moveTo(bx + 0.6f * u, by - 3.6f * u); path.lineTo(bx + 0.6f * u, by - 19 * u); path.quadTo(bx + 9 * u, by - 11 * u, bx + 9 * u, by - 3.6f * u); path.close(); c.drawPath(path, p)
            fill(c(0xFF2F7F8E)); path.reset(); path.moveTo(bx - 11 * u, by - 2.4f * u); path.lineTo(bx + 11 * u, by - 2.4f * u); path.quadTo(bx + 8 * u, by + 3 * u, bx + 4 * u, by + 3 * u); path.lineTo(bx - 6 * u, by + 3 * u); path.close(); c.drawPath(path, p)
            line(a(c(0xFF4E7F88), 0.55f), 1.1f) // gulls
            for ((gx, gy, gs) in listOf(Triple(0.655f, 0.026f, 5f), Triple(0.70f, 0.042f, 3.6f), Triple(0.625f, 0.047f, 2.8f))) {
                path.reset(); path.moveTo(gx * w - gs * u, gy * h - gs * 0.35f * u); path.quadTo(gx * w - gs * 0.4f * u, gy * h - gs * 0.7f * u, gx * w, gy * h); path.quadTo(gx * w + gs * 0.4f * u, gy * h - gs * 0.7f * u, gx * w + gs * u, gy * h - gs * 0.35f * u); c.drawPath(path, p)
            }
            // Swells like cut paper: each row lies on the one behind it, with a foaming crest.
            val tones = longArrayOf(0xFFA6DCDA, 0xFF94D3D4, 0xFF82CACE, 0xFF73C1C8, 0xFF67B9C3, 0xFF5EB2BE, 0xFF58ADBA)
            for ((i, tone) in tones.withIndex()) {
                val y0 = (0.172f + i * 0.122f) * h; val len = (58 + i * 7) * u; val amp = (6.5f + i * 0.9f) * u; val ph = i * 2.4f
                // round crests, wide flat troughs, a slower swell underneath
                val crest = { x: Float -> val q = 0.5f + 0.5f * cos(x / len * 2 * PI.toFloat() + ph); y0 - amp * 1.5f * q.pow(1.7f) + 3.2f * u * sin(x / w * 5f + ph) }
                fill(a(c(0xFF1E7F8C), 0.10f)); c.save(); c.translate(0f, -2.6f * u); hill(p.color, f = crest); c.restore()
                p.shader = LinearGradient(0f, y0 - amp * 1.6f, 0f, y0 + 0.13f * h, Tint.mix(tone.toInt(), c(0xFFFFFFFF), 0.10f), tone.toInt(), Shader.TileMode.CLAMP)
                hill(Color.BLACK, f = crest); p.shader = null
                line(a(c(0xFFFFFFFF), 0.92f), 2.1f); path.reset(); var x = 0f
                while (x <= w + 3 * u) { if (x == 0f) path.moveTo(x, crest(x)) else path.lineTo(x, crest(x)); x += 3 * u }
                c.drawPath(path, p)
                // foam lace under each crest
                fill(a(c(0xFFFFFFFF), 0.62f)); x = -len
                while (x < w + len) { val mid = x - ph / (2 * PI.toFloat()) * len; for (k in -3..3) { val fx = mid + k * 4.6f * u; c.drawCircle(fx, crest(fx) + (6.4f - abs(k) * 0.9f) * u, (1.7f - abs(k) * 0.3f) * u, p) }; x += len }
                line(a(c(0xFFFFFFFF), 0.34f), 1.1f)
                for (k in 0..5) { val fx = r.nextFloat() * w; val fy = y0 + (13 + r.nextInt(16)) * u; val l = (5 + r.nextInt(9)) * u; path.reset(); path.moveTo(fx - l, fy); path.quadTo(fx, fy - 2.6f * u, fx + l, fy); c.drawPath(path, p) }
            }
            settle(0.9f)
        }

        // ---- Aurora ----

        fun aurora() {
            val r = Random(11)
            sky(0f to c(0xFF050D1A), 0.4f to c(0xFF08202B), 1f to c(0xFF050B10))
            stars(r, 150, h * 0.5f, c(0xFFD4F4FF))
            // Curtains of light: a bright lower hem that fades upwards in rays.
            soft(3f, h * 0.86f) { x, y ->
                var rr = 0f; var gg = 0f; var bb = 0f
                for (k in 0..2) {
                    val hem = when (k) {
                        0 -> 0.165f + 0.045f * sin(x * 7.2f + 0.5f) + 0.018f * sin(x * 17f)
                        1 -> 0.36f + 0.07f * sin(x * 5.1f + 2.4f) + 0.02f * sin(x * 14f + 1f)
                        else -> 0.60f + 0.06f * sin(x * 6.0f + 4.4f) + 0.02f * sin(x * 12f)
                    }
                    val d = hem - y
                    val rays = 0.5f + 0.5f * noise(x * 46f + k * 9f, y * 1.2f, 4 + k)
                    val len = (if (k == 0) 0.13f else 0.2f) * (0.65f + 0.7f * noise(x * 7f, k.toFloat(), 9))
                    val m = (if (d >= 0) exp(-d / len) else exp(d / 0.014f)) * rays * (if (k == 0) 1.05f else 0.7f) * (0.45f + 0.75f * noise(x * 4f + k * 3f, 1f, 6))
                    val up = (d / (len * 2.2f)).coerceIn(0f, 1f)
                    rr += m * (0.10f + 0.42f * up); gg += m * (0.86f - 0.55f * up); bb += m * (0.52f + 0.22f * up)
                }
                Color.argb((max(rr, max(gg, bb)) * 235).toInt().coerceIn(0, 200), (rr / max(gg, 0.01f) * 150).toInt().coerceIn(0, 190), 205, (bb / max(gg, 0.01f) * 205).toInt().coerceIn(0, 215))
            }
            // Snowy ridge and a spruce forest mirrored in the lake's edge
            hill(c(0xFF0E2A34), step = 5 * u) { x -> (0.66f - 0.07f * noise(x / w * 5f, 7f, 2) - 0.03f * noise(x / w * 16f, 2f, 3)) * h }
            for ((layer, col) in longArrayOf(0xFF0A1F27, 0xFF061419).withIndex()) {
                var x = -6f * u
                while (x < w + 8 * u) { spruce(x, (0.80f + layer * 0.09f) * h + r.nextInt(8) * u, (26 + r.nextInt(30) + layer * 8) * u, col.toInt()); x += (7 + r.nextInt(9)) * u }
                hill(col.toInt()) { xx -> (0.785f + layer * 0.09f) * h + 3 * u * sin(xx / w * 9f) }
            }
            settle(0.86f)
        }

        private fun spruce(cx: Float, base: Float, hh: Float, color: Int) {
            fill(color); path.reset(); path.moveTo(cx, base - hh)
            val n = 5
            for (i in 1..n) { val y = base - hh + hh * i / n; val ww = hh * 0.23f * i / n; path.lineTo(cx + ww, y); if (i < n) path.lineTo(cx + ww * 0.52f, y - hh * 0.02f) }
            for (i in n downTo 1) { val y = base - hh + hh * i / n; val ww = hh * 0.23f * i / n; if (i < n) path.lineTo(cx - ww * 0.52f, y - hh * 0.02f); path.lineTo(cx - ww, y) }
            path.close(); c.drawPath(path, p)
        }

        // ---- Almond blossom ----

        private fun blossom(x: Float, y: Float, s: Float, rot: Float, r: Random, back: Boolean) {
            c.save(); c.translate(x, y); c.rotate(rot); c.scale(1f, 0.82f + 0.18f * r.nextFloat())
            val tip = if (back) c(0xFFF7D3DA) else c(0xFFFFFBFA); val heart = if (back) c(0xFFEDB3C0) else c(0xFFF4B4C2)
            val sh = RadialGradient(0f, 0f, s, intArrayOf(heart, tip, tip), floatArrayOf(0.12f, 0.58f, 1f), Shader.TileMode.CLAMP)
            path.reset(); path.moveTo(0f, 0f)
            path.cubicTo(-s * 0.62f, -s * 0.35f, -s * 0.52f, -s * 1.05f, -s * 0.10f, -s * 0.98f)
            path.quadTo(0f, -s * 0.86f, s * 0.10f, -s * 0.98f)
            path.cubicTo(s * 0.52f, -s * 1.05f, s * 0.62f, -s * 0.35f, 0f, 0f)
            for (i in 0 until 5) {
                p.style = Paint.Style.FILL; p.color = Color.BLACK; p.shader = sh
                c.drawPath(path, p); p.shader = null
                line(a(c(0xFFD98BA0), 0.35f), 0.6f); c.drawPath(path, p)
                c.rotate(72f)
            }
            line(c(0xFFC2486A), 0.7f)
            for (i in 0 until 9) { val an = i * 40f / 57.3f; c.drawLine(0f, 0f, cos(an) * s * 0.36f, sin(an) * s * 0.36f, p) }
            fill(c(0xFFE8A93A)); for (i in 0 until 9) { val an = i * 40f / 57.3f; c.drawCircle(cos(an) * s * 0.38f, sin(an) * s * 0.38f, 0.055f * s + 0.35f * u, p) }
            c.restore()
        }

        fun almond() {
            val r = Random(12)
            sky(0f to c(0xFFA9D8DC), 0.3f to c(0xFFBFE2E1), 0.7f to c(0xFFD6ECE6), 1f to t.bgBottom)
            // Visible brush strokes in the sky
            for (i in 0..240) { line(a(if (r.nextBoolean()) c(0xFFFFFFFF) else c(0xFF7FC0C8), 0.16f), 1.6f + r.nextFloat() * 1.6f); val x = r.nextFloat() * w; val y = r.nextFloat() * h * 0.92f; val l = (6 + r.nextInt(16)) * u; c.drawLine(x, y, x + l, y - l * 0.28f, p) }
            val flowers = ArrayList<FloatArray>()
            fun branch(x: Float, y: Float, ang: Float, len: Float, wd: Float, depth: Int) {
                var cx = x; var cy = y; var an = ang
                val n = 7
                for (i in 0 until n) {
                    val nx = cx + cos(an) * len / n; val ny = cy + sin(an) * len / n
                    val ww = wd * (1f - 0.6f * i / n)
                    line(c(0xFF7D6258), ww); c.drawLine(cx, cy, nx, ny, p)
                    line(a(c(0xFFB59A83), 0.8f), ww * 0.3f); c.drawLine(cx - 0.18f * ww * u, cy - 0.22f * ww * u, nx - 0.18f * ww * u, ny - 0.22f * ww * u, p)
                    cx = nx; cy = ny; an += (r.nextFloat() - 0.5f) * 0.5f
                    if (depth > 0 && i in 1..5 && r.nextFloat() < (if (depth == 2) 0.62f else 0.4f)) branch(cx, cy, an + (if (r.nextBoolean()) 1 else -1) * (0.5f + r.nextFloat() * 0.5f), len * (0.34f + r.nextFloat() * 0.2f), ww * 0.6f, depth - 1)
                    if (r.nextFloat() < (if (depth == 0) 0.3f else 0.4f)) flowers += floatArrayOf(cx, cy, 8f + r.nextFloat() * 5.5f)
                }
                if (depth < 2) flowers += floatArrayOf(cx, cy, 5f + r.nextFloat() * 4f)
            }
            branch(-8 * u, 0.02f * h, 0.24f, 0.62f * w, 6.5f, 2)
            branch(w + 8 * u, 0.20f * h, 3.35f, 0.56f * w, 6f, 2)
            branch(-8 * u, 0.56f * h, 0.05f, 0.6f * w, 6.5f, 2)
            branch(w + 8 * u, 0.80f * h, 3.45f, 0.72f * w, 7.5f, 2)
            for ((i, f) in flowers.withIndex()) if (i % 3 == 0) blossom(f[0] + 4 * u, f[1] + 3 * u, f[2] * 0.85f * u, r.nextInt(72).toFloat(), r, true)
            for (f in flowers) blossom(f[0], f[1], f[2] * u, r.nextInt(72).toFloat(), r, false)
            for (i in 0..34) { // falling petals
                fill(a(c(0xFFFFF4F4), 0.9f)); val x = r.nextFloat() * w; val y = r.nextFloat() * h
                c.save(); c.translate(x, y); c.rotate(r.nextInt(180).toFloat()); c.drawOval(-3.2f * u, -1.7f * u, 3.2f * u, 1.7f * u, p); c.restore()
            }
            quietStrip(0.5f); settle(0.88f)
        }

        // ---- Tel Aviv at night ----

        fun city() {
            val r = Random(33)
            val cyan = c(0xFF27E0E8); val hot = c(0xFFFF4D6D); val amber = c(0xFFFFC26B)
            sky(0f to c(0xFF050912), 0.10f to c(0xFF0A1B2E), 0.17f to c(0xFF10465A), 0.26f to c(0xFF07131F), 1f to c(0xFF04070D))
            glow(0.5f * w, 0.175f * h, 190 * u, c(0xFF1BA7B5), 0.34f); glow(0.87f * w, 0.16f * h, 90 * u, hot, 0.26f)
            val ground = 0.172f * h
            fun lit(x: Float, top: Float, ww: Float, color: Int, density: Float) {
                val sx = 3.4f * u; val sy = 4.1f * u; var y = top + 3.5f * u
                while (y < ground - 2 * u) { var x0 = x + 2.2f * u; while (x0 < x + ww - 2.4f * u) { if (r.nextFloat() < density) { fill(a(color, 0.35f + 0.5f * r.nextFloat())); c.drawRect(x0, y, x0 + 1.5f * u, y + 2f * u, p) }; x0 += sx }; y += sy }
            }
            var x = -4f * u
            while (x < w) { val ww = (9 + r.nextInt(14)) * u; val hh = (7 + r.nextInt(15)) * u; fill(c(0xFF0D2735)); c.drawRect(x, ground - hh, x + ww, ground, p); lit(x, ground - hh, ww, c(0xFF7FD6DC), 0.2f); x += ww + 0.6f * u }
            // The three famous towers: round, square, triangular.
            fun tower(tx: Float, ww: Float, hh: Float, neon: Int, kind: Int) {
                val l = tx * w; val top = ground - hh * u; val wd = ww * u
                fill(c(0xFF071620)); path.reset()
                when (kind) {
                    0 -> { path.moveTo(l, ground); path.lineTo(l, top + 3 * u); path.quadTo(l + wd / 2, top - 3 * u, l + wd, top + 3 * u); path.lineTo(l + wd, ground); path.close() }
                    1 -> { path.moveTo(l, ground); path.lineTo(l, top + 9 * u); path.lineTo(l + wd, top); path.lineTo(l + wd, ground); path.close() }
                    else -> path.addRect(l, top, l + wd, ground, Path.Direction.CW)
                }
                c.drawPath(path, p)
                val edge = Path(path)
                lit(l, top + 5 * u, wd, amber, 0.42f)
                line(a(neon, 0.22f), 3.4f); c.drawPath(edge, p); line(a(neon, 0.95f), 0.9f); c.drawPath(edge, p)
            }
            tower(0.312f, 15f, 33f, cyan, 0); tower(0.355f, 14f, 29f, hot, 2); tower(0.395f, 15f, 36f, cyan, 1)
            tower(0.115f, 14f, 24f, amber, 2); tower(0.672f, 12f, 31f, cyan, 2); tower(0.708f, 16f, 23f, amber, 2); tower(0.925f, 13f, 32f, hot, 1); tower(0.962f, 16f, 25f, cyan, 0)
            line(c(0xFF3C5F70), 0.8f); c.drawLine(0.6865f * w, ground - 31 * u, 0.6865f * w, ground - 40 * u, p); fill(hot); c.drawCircle(0.6865f * w, ground - 40 * u, 1.3f * u, p)
            // Wet boulevard: a glowing perspective grid with the towers' reflections.
            band(0.172f, 1f, 0f to c(0xFF0B3340), 0.12f to c(0xFF07131E), 1f to c(0xFF05080F))
            for ((rx, col) in listOf(0.330f to cyan, 0.372f to hot, 0.413f to cyan, 0.132f to amber, 0.687f to cyan, 0.727f to amber, 0.941f to hot, 0.981f to cyan)) {
                p.style = Paint.Style.FILL; p.color = Color.BLACK
                p.shader = LinearGradient(0f, ground, 0f, 0.62f * h, a(col, 0.42f), a(col, 0f), Shader.TileMode.CLAMP)
                c.drawRect(rx * w - 6 * u, ground, rx * w + 6 * u, 0.62f * h, p); p.shader = null
            }
            val vx = 0.5f * w
            for (pass in 0..1) {
                val al = if (pass == 0) 0.13f else 0.62f; val wd = if (pass == 0) 4.5f else 0.9f
                for (i in -14..14) { p.style = Paint.Style.STROKE; p.strokeWidth = wd * u; p.color = Color.BLACK
                    p.shader = LinearGradient(0f, ground, 0f, h, a(cyan, al), a(hot, al * 0.9f), Shader.TileMode.CLAMP); c.drawLine(vx + i * 15 * u, ground, vx + i * 78 * u, h, p) }
                for (k in 0..9) { val q = (k / 9f).pow(1.9f); val y = ground + 2 * u + q * (h - ground); c.drawLine(0f, y, w, y, p) }
                p.shader = null
            }
            settle(0.86f)
        }

        // ---- Topographic map ----

        fun topo() {
            sky(0f to c(0xFFEFE9D6), 1f to t.bgBottom)
            // Height field: a few hills of different size on gentle noise.
            val gw = 86; val gh = (gw * h / w).toInt().coerceAtLeast(8)
            val hills = arrayOf(floatArrayOf(0.20f, 0.10f, 0.17f, 1f), floatArrayOf(0.78f, 0.02f, 0.20f, 0.85f), floatArrayOf(0.55f, 0.42f, 0.22f, 0.9f), floatArrayOf(0.05f, 0.62f, 0.20f, 0.8f), floatArrayOf(0.90f, 0.62f, 0.17f, 0.95f), floatArrayOf(0.40f, 0.85f, 0.16f, 0.7f))
            val f = FloatArray((gw + 1) * (gh + 1))
            for (j in 0..gh) for (i in 0..gw) {
                val x = i / gw.toFloat(); val y = j / gw.toFloat(); var v = 0.55f * noise(x * 4.2f, y * 4.2f, 17) + 0.13f * noise(x * 10f, y * 10f, 18)
                for (q in hills) { val dx = (x - q[0]) / q[2]; val dy = (y - q[1] * h / w) / (q[2] * 0.8f); v += q[3] * exp(-(dx * dx + dy * dy)) }
                f[j * (gw + 1) + i] = v
            }
            val cw = w / gw; val ch = h / gh
            // Tinted elevation, like a printed hiking map: low ground greenish, summits warm.
            soft(4.8f, h) { x, y -> val v = f[(y * gh).toInt().coerceIn(0, gh) * (gw + 1) + (x * gw).toInt().coerceIn(0, gw)]
                if (v < 0.36f) a(c(0xFF9CCAC9), ((0.36f - v) * 4.5f).coerceIn(0f, 0.75f)) else if (v < 0.62f) a(c(0xFFB9CDA0), 0.42f) else a(c(0xFFE3B27C), ((v - 0.62f) * 0.75f).coerceIn(0f, 0.62f)) }
            val thin = Path(); val thick = Path()
            for (l in 0..18) {
                val lv = 0.18f + l * 0.085f; val out = if (l % 5 == 2) thick else thin
                for (j in 0 until gh) for (i in 0 until gw) {
                    val a0 = f[j * (gw + 1) + i] - lv; val b0 = f[j * (gw + 1) + i + 1] - lv; val d0 = f[(j + 1) * (gw + 1) + i] - lv; val c0 = f[(j + 1) * (gw + 1) + i + 1] - lv
                    var n = 0; var px = 0f; var py = 0f
                    fun hit(x: Float, y: Float) { if (n % 2 == 0) { px = x; py = y } else { out.moveTo(px * cw, py * ch); out.lineTo(x * cw, y * ch) }; n++ }
                    if (a0 * b0 < 0) hit(i + a0 / (a0 - b0), j.toFloat())
                    if (b0 * c0 < 0) hit(i + 1f, j + b0 / (b0 - c0))
                    if (d0 * c0 < 0) hit(i + d0 / (d0 - c0), j + 1f)
                    if (a0 * d0 < 0) hit(i.toFloat(), j + a0 / (a0 - d0))
                }
            }
            line(a(c(0xFFA8743F), 0.55f), 0.8f); c.drawPath(thin, p); line(a(c(0xFF9A6230), 0.75f), 1.5f); c.drawPath(thick, p)
            // A marked trail
            line(c(0xFFD9502E), 2f); p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(5.5f * u, 4.5f * u), 0f)
            path.reset(); path.moveTo(-4 * u, 0.10f * h); path.cubicTo(0.12f * w, 0.16f * h, 0.24f * w, 0.155f * h, 0.33f * w, 0.09f * h); path.cubicTo(0.40f * w, 0.04f * h, 0.42f * w, 0.17f * h, 0.62f * w, 0.135f * h); path.cubicTo(0.76f * w, 0.115f * h, 0.84f * w, 0.17f * h, 0.97f * w, 0.155f * h)
            path.cubicTo(1.06f * w, 0.4f * h, 0.62f * w, 0.36f * h, 0.45f * w, 0.47f * h); path.cubicTo(0.2f * w, 0.66f * h, 0.6f * w, 0.72f * h, 0.42f * w, 1.02f * h); c.drawPath(path, p); p.pathEffect = null
            for ((mx, my) in listOf(0.20f to 0.10f, 0.78f to 0.02f, 0.55f to 0.42f)) { fill(c(0xFF6E4A2A)); path.reset(); path.moveTo(mx * w, my * h - 3.4f * u); path.lineTo(mx * w + 3.4f * u, my * h + 2.4f * u); path.lineTo(mx * w - 3.4f * u, my * h + 2.4f * u); path.close(); c.drawPath(path, p) }
            quietStrip(0.36f); settle(0.9f)
        }

        // ---- Armenian-style tiles with pomegranates ----

        private fun pomegranate(cx: Float, cy: Float, s: Float) {
            p.style = Paint.Style.FILL; p.color = Color.BLACK
            p.shader = RadialGradient(cx - s * 0.3f, cy - s * 0.25f, s * 1.5f, c(0xFFC8433F), c(0xFF7E1B27), Shader.TileMode.CLAMP)
            path.reset(); path.addCircle(cx, cy, s, Path.Direction.CW); c.drawPath(path, p)
            path.reset(); path.moveTo(cx - s * 0.30f, cy - s * 0.86f); path.lineTo(cx - s * 0.46f, cy - s * 1.52f); path.lineTo(cx - s * 0.14f, cy - s * 1.22f); path.lineTo(cx, cy - s * 1.62f); path.lineTo(cx + s * 0.14f, cy - s * 1.22f); path.lineTo(cx + s * 0.46f, cy - s * 1.52f); path.lineTo(cx + s * 0.30f, cy - s * 0.86f); path.close(); c.drawPath(path, p)
            p.shader = null
            // the open slice with its seeds
            fill(c(0xFFE7B98C)); c.drawOval(cx - s * 0.10f, cy - s * 0.5f, cx + s * 0.66f, cy + s * 0.62f, p)
            fill(c(0xFFB3202F)); for (i in 0..6) c.drawCircle(cx + s * (0.28f + 0.2f * cos(i * 1.05f)), cy + s * (0.06f + 0.34f * sin(i * 1.05f)), s * 0.12f, p); c.drawCircle(cx + s * 0.28f, cy + s * 0.06f, s * 0.12f, p)
        }

        fun mosaic() {
            sky(0f to c(0xFF123A66), 1f to c(0xFF0C2A50))
            val s = 412f * u / 6f; val teal = c(0xFF1C7C86); val pale = c(0xFF8FC7CF); val gold = c(0xFFC79A4B)
            fun square(cx: Float, cy: Float, r: Float, rot: Float) { path.reset(); for (i in 0..3) { val an = rot + i * PI.toFloat() / 2; val x = cx + r * cos(an); val y = cy + r * sin(an); if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }; path.close() }
            // The pattern starts so that a full star row stands in the strip.
            var j = 0; var cy = 0.068f * h
            while (cy - s < h) {
                for (i in 0..(w / s).toInt() + 1) {
                    val cx = i * s
                    // crosses between the stars
                    fill(teal); square(cx + s / 2, cy + s / 2, s * 0.34f, 0f); c.drawPath(path, p)
                    line(a(gold, 0.8f), 1f); c.drawPath(path, p)
                    for (k in 0..3) { val an = k * PI.toFloat() / 2; val lx = cx + s / 2 + cos(an) * s * 0.16f; val ly = cy + s / 2 + sin(an) * s * 0.16f; fill(a(pale, 0.55f)); c.save(); c.rotate(k * 90f, lx, ly); c.drawOval(lx - s * 0.10f, ly - s * 0.042f, lx + s * 0.10f, ly + s * 0.042f, p); c.restore() }
                    fill(gold); c.drawCircle(cx + s / 2, cy + s / 2, 1.8f * u, p)
                    // eight-pointed star
                    val star = Path(); square(cx, cy, s * 0.5f, 0f); star.set(path); square(cx, cy, s * 0.5f, PI.toFloat() / 4); star.op(path, Path.Op.UNION)
                    fill(if ((i + j) % 2 == 0) c(0xFF0D2B52) else c(0xFF1A4C80)); c.drawPath(star, p)
                    line(a(gold, 0.9f), 1.2f); c.drawPath(star, p)
                    val inner = Path(star); val m = Matrix().apply { setScale(0.86f, 0.86f, cx, cy) }; inner.transform(m); line(a(pale, 0.4f), 0.7f); c.drawPath(inner, p)
                    if ((i + j) % 2 == 0) {
                        for (side in intArrayOf(-1, 1)) { fill(c(0xFF3D8F7C)); c.save(); c.rotate(side * 48f, cx, cy + s * 0.12f); c.drawOval(cx - s * 0.05f, cy - s * 0.27f, cx + s * 0.05f, cy + s * 0.12f, p); c.restore() }
                        pomegranate(cx, cy + s * 0.05f, s * 0.165f)
                    } else { // a flower
                        for (k in 0..7) { fill(a(if (k % 2 == 0) pale else c(0xFF4FA3AF), 0.75f)); c.save(); c.rotate(k * 45f, cx, cy); c.drawOval(cx - s * 0.05f, cy - s * 0.30f, cx + s * 0.05f, cy - s * 0.07f, p); c.restore() }
                        fill(c(0xFFB93A3C)); c.drawCircle(cx, cy, s * 0.065f, p); fill(gold); c.drawCircle(cx, cy, s * 0.025f, p)
                    }
                }
                cy += s; j++
            }
            // Pull it back so words in the strip stay in front.
            c.drawColor(a(c(0xFF0C2A50), 0.26f)); quietStrip(0.48f)
            settle(0.88f)
        }

        // ---- Watercolor ----

        fun wash() {
            val r = Random(4)
            c.drawColor(c(0xFFFBF8F1))
            // Each wash is many thin, slightly different layers of the same blob: pigment gathers at the edge, like on paper.
            fun blob(cx: Float, cy: Float, rad: Float, color: Int) {
                val n = 34; val base = FloatArray(n) { rad * (0.78f + 0.44f * r.nextFloat()) }
                val layers = 15
                for (l in 0 until layers) {
                    path.reset()
                    var fx = 0f; var fy = 0f; var px = 0f; var py = 0f
                    for (i in 0..n) {
                        val k = i % n; val rr = (base[k] * 0.5f + base[(k + 1) % n] * 0.5f) * (1f + ((r.nextGaussian() * 0.055f).toFloat()))
                        val an = k * 2 * PI.toFloat() / n; val x = (cx + rr * cos(an)) * w / 412f; val y = (cy + rr * 0.72f * sin(an)) * u
                        if (i == 0) { fx = x; fy = y; path.moveTo(x, y) } else path.quadTo(px, py, (px + x) / 2, (py + y) / 2)
                        px = x; py = y
                    }
                    path.lineTo(fx, fy); path.close()
                    fill(a(color, 0.048f)); c.drawPath(path, p)
                    if (l % 5 == 0) { line(a(color, 0.17f), 0.9f); c.drawPath(path, p) }
                }
                for (i in 0..9) { fill(a(color, 0.28f)); val an = r.nextFloat() * 6.28f; val d = rad * (1.05f + r.nextFloat() * 0.35f); c.drawCircle((cx + d * cos(an)) * w / 412f, (cy + d * 0.72f * sin(an)) * u, (0.7f + r.nextFloat() * 1.9f) * u, p) }
            }
            blob(60f, 14f, 88f, c(0xFFEF8E6B)); blob(208f, 26f, 80f, c(0xFFF2BF55)); blob(352f, 8f, 92f, c(0xFF4FA6A8))
            blob(376f, 128f, 84f, c(0xFF6C93CF)); blob(20f, 148f, 86f, c(0xFFE77E94)); blob(196f, 158f, 98f, c(0xFF7DB88A))
            blob(330f, 262f, 98f, c(0xFFEFA45F)); blob(90f, 276f, 96f, c(0xFF5C9FC4)); blob(214f, 318f, 60f, c(0xFFD9809F))
            for (i in 0..500) { fill(a(if (r.nextBoolean()) c(0xFFFFFFFF) else c(0xFF8C7B66), 0.10f)); c.drawCircle(r.nextFloat() * w, r.nextFloat() * h, (0.4f + r.nextFloat() * 0.5f) * u, p) } // paper grain
            settle(0.88f)
        }

        // ---- Jaffa oranges ----

        private fun leaf(x: Float, y: Float, len: Float, rot: Float, color: Int) {
            c.save(); c.translate(x, y); c.rotate(rot)
            fill(color); path.reset(); path.moveTo(0f, 0f); path.cubicTo(len * 0.25f, -len * 0.34f, len * 0.75f, -len * 0.26f, len, 0f); path.cubicTo(len * 0.75f, len * 0.26f, len * 0.25f, len * 0.34f, 0f, 0f); c.drawPath(path, p)
            fill(a(c(0xFFFFFFFF), 0.10f)); path.reset(); path.moveTo(0f, 0f); path.cubicTo(len * 0.25f, -len * 0.34f, len * 0.75f, -len * 0.26f, len, 0f); path.close(); c.drawPath(path, p)
            line(a(c(0xFFE9F0C8), 0.65f), 0.8f); c.drawLine(len * 0.04f, 0f, len * 0.92f, 0f, p)
            for (i in 1..4) { val q = i * 0.18f * len; c.drawLine(q, 0f, q + len * 0.12f, -len * 0.13f, p); c.drawLine(q, 0f, q + len * 0.12f, len * 0.13f, p) }
            c.restore()
        }

        private fun orange(x: Float, y: Float, s: Float) {
            p.style = Paint.Style.FILL; p.color = Color.BLACK
            p.shader = RadialGradient(x - s * 0.32f, y - s * 0.36f, s * 1.6f, intArrayOf(c(0xFFFFC76A), c(0xFFFBA540), c(0xFFF08A22)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(x, y, s, p); p.shader = null
            val r = Random((x + y).toLong()); fill(a(c(0xFFC96A12), 0.28f)); for (i in 0..26) { val an = r.nextFloat() * 6.28f; val d = sqrt(r.nextFloat()) * s * 0.9f; c.drawCircle(x + d * cos(an), y + d * sin(an), 0.5f * u, p) }
            fill(c(0xFF6F8B3A)); path.reset(); for (i in 0..9) { val an = i * 0.628f; val rr = if (i % 2 == 0) s * 0.17f else s * 0.07f; val px = x + s * 0.2f + rr * cos(an); val py = y - s * 0.45f + rr * 0.7f * sin(an); if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }; path.close(); c.drawPath(path, p)
        }

        private fun slice(x: Float, y: Float, s: Float, rot: Float) {
            fill(c(0xFFF39A2C)); c.drawCircle(x, y, s, p); fill(c(0xFFFFF0D2)); c.drawCircle(x, y, s * 0.9f, p)
            c.save(); c.translate(x, y); c.rotate(rot)
            for (i in 0 until 10) {
                fill(c(0xFFFDB04C)); path.reset(); path.moveTo(0f, -s * 0.09f); path.lineTo(s * 0.215f, -s * 0.70f); path.quadTo(s * 0.2f, -s * 0.82f, 0f, -s * 0.83f); path.quadTo(-s * 0.2f, -s * 0.82f, -s * 0.215f, -s * 0.70f); path.close(); c.drawPath(path, p)
                fill(a(c(0xFFFFE0A6), 0.75f)); c.drawOval(-s * 0.035f, -s * 0.62f, s * 0.035f, -s * 0.40f, p); c.rotate(36f)
            }
            c.restore()
        }

        fun citrus() {
            val r = Random(9)
            sky(0f to c(0xFFFFF3DA), 1f to t.bgBottom)
            val greens = longArrayOf(0xFF8DAE62, 0xFF7C9F58, 0xFFA3BE74)
            fun spray(x: Float, y: Float, s: Float, kind: Int) {
                val n = 4 + r.nextInt(3); val off = r.nextInt(360)
                for (i in 0 until n) leaf(x, y, s * (1.65f + r.nextFloat() * 0.5f), off + i * 360f / n + r.nextInt(30), greens[r.nextInt(3)].toInt())
                if (kind == 0) orange(x, y, s) else slice(x, y, s, r.nextInt(36).toFloat())
            }
            fun flower(x: Float, y: Float, s: Float) { for (i in 0 until 5) { c.save(); c.rotate(i * 72f + x, x, y); fill(c(0xFFFFFFFF)); c.drawOval(x - s * 0.28f, y - s, x + s * 0.28f, y, p); line(a(c(0xFFD8C79A), 0.8f), 0.6f); c.drawOval(x - s * 0.28f, y - s, x + s * 0.28f, y, p); c.restore() }; fill(c(0xFFF1B53A)); c.drawCircle(x, y, s * 0.24f, p) }
            // A loose grove; the strip gets fruit between and behind the words.
            val spots = arrayOf(floatArrayOf(0.005f, 0.0f, 20f, 0f), floatArrayOf(0.335f, 0.012f, 16f, 1f), floatArrayOf(0.51f, 0.162f, 16f, 0f), floatArrayOf(0.70f, 0.012f, 16f, 0f), floatArrayOf(1.0f, 0.075f, 19f, 1f), floatArrayOf(0.13f, 0.158f, 14f, 1f), floatArrayOf(0.86f, 0.165f, 13f, 0f),
                floatArrayOf(0.20f, 0.27f, 23f, 0f), floatArrayOf(0.74f, 0.30f, 24f, 0f), floatArrayOf(0.47f, 0.40f, 22f, 1f), floatArrayOf(0.02f, 0.47f, 22f, 1f), floatArrayOf(0.97f, 0.47f, 22f, 1f), floatArrayOf(0.25f, 0.60f, 24f, 0f),
                floatArrayOf(0.66f, 0.62f, 24f, 0f), floatArrayOf(0.03f, 0.80f, 24f, 0f), floatArrayOf(0.45f, 0.82f, 23f, 1f), floatArrayOf(0.93f, 0.80f, 25f, 0f))
            for (q in spots) spray(q[0] * w, q[1] * h, q[2] * u, q[3].toInt())
            for ((fx, fy, fs) in listOf(Triple(0.165f, 0.022f, 7f), Triple(0.52f, 0.018f, 6.5f), Triple(0.345f, 0.128f, 8f), Triple(0.875f, 0.022f, 7f), Triple(0.70f, 0.135f, 8f), Triple(0.6f, 0.23f, 8f), Triple(0.1f, 0.35f, 8f), Triple(0.62f, 0.48f, 9f), Triple(0.82f, 0.68f, 9f), Triple(0.24f, 0.78f, 9f), Triple(0.66f, 0.86f, 8f))) flower(fx * w, fy * h, fs * u)
            quietStrip(0.30f); settle(0.9f)
        }

        // ---- Soft lights behind glass ----

        fun orbs() {
            val u = max(this.u, w / 412f)
            sky(0f to c(0xFF0C2438), 1f to t.bgBottom)
            glow(0.10f * w, 0.05f * h, 190 * u, c(0xFF1FA3A3), 0.58f); glow(0.52f * w, 0.16f * h, 170 * u, c(0xFF2C63C8), 0.53f); glow(0.95f * w, 0.02f * h, 185 * u, c(0xFFD9684A), 0.46f)
            glow(0.88f * w, 0.52f * h, 190 * u, c(0xFF2F86C2), 0.49f); glow(0.18f * w, 0.55f * h, 185 * u, c(0xFFC9605A), 0.41f); glow(0.55f * w, 0.80f * h, 190 * u, c(0xFF1A8F8A), 0.46f)
            settle(0.8f)
        }
    }

    /** Smooth value noise in 0..1 (the same numbers for the same place, always). */
    internal fun noise(x: Float, y: Float, seed: Int): Float {
        val xi = kotlin.math.floor(x).toInt(); val yi = kotlin.math.floor(y).toInt()
        val fx = x - xi; val fy = y - yi
        fun v(i: Int, j: Int): Float { var n = i * 374761393 + j * 668265263 + seed * 1274126177; n = (n xor (n ushr 13)) * 1274126177; return ((n xor (n ushr 16)) and 0xffff) / 65535f }
        val sx = fx * fx * (3 - 2 * fx); val sy = fy * fy * (3 - 2 * fy)
        val a = v(xi, yi) + (v(xi + 1, yi) - v(xi, yi)) * sx; val b = v(xi, yi + 1) + (v(xi + 1, yi + 1) - v(xi, yi + 1)) * sx
        return a + (b - a) * sy
    }
}

/** A tiny live picture of a theme (background, art, keys, Enter) for theme pickers. */
object ThemeMini {
    /** [seen]: it was drawn at least once, so it may go when there are too many. [bmp] null = no memory for it. */
    private class Entry(val key: MiniKey, val bmp: Bitmap?, var seen: Boolean = false)
    /** [font]: the user's letters are in the picture too. */
    private data class MiniKey(val t: KbTheme, val w: Int, val h: Int, val font: Typeface)
    /** Rendered once per theme and size, so scrolling a long row of themes stays smooth. */
    private val cache = ArrayDeque<Entry>()
    /** Room for the whole gallery in the settings app; given back when it closes. */
    private const val MAX_BYTES = 32 shl 20
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val blit = Paint(Paint.FILTER_BITMAP_FLAG)
    private val hold = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val k = RectF()
    private val clip = Path()
    private val form = Path()
    private val material by lazy { KeyMaterials() }
    private val kit = Any()

    /** Draws it now, whatever it takes. */
    fun draw(c: Canvas, r: RectF, t: KbTheme, context: Context) = draw(c, r, t, context, null)

    /** With a [view], a preview that is not ready is made in the background: only its colors are shown until then. */
    fun draw(c: Canvas, r: RectF, t: KbTheme, context: Context, view: View?) {
        val w = r.width().toInt(); val h = r.height().toInt()
        if (w < 4 || h < 4) return
        val font = Themes.labelFont(context, t)
        val e = find(t, w, h, font) ?: if (view == null || !Background.on) make(MiniKey(t, w, h, font)) else {
            hold.shader = LinearGradient(0f, r.top, 0f, r.bottom, t.bgTop, t.bgBottom, Shader.TileMode.CLAMP)
            c.drawRoundRect(r, r.height() * 0.13f, r.height() * 0.13f, hold)
            val key = MiniKey(t, w, h, font)
            Background.want(key, view, urgent = false) { make(key) }; return
        }
        e.seen = true
        if (e.bmp != null) c.drawBitmap(e.bmp, null, r, blit)
    }

    /** One preview to keep, not from the list of small ones. Not on the main thread. Null = no memory. */
    fun picture(t: KbTheme, w: Int, h: Int, context: Context): Bitmap? = try {
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { synchronized(kit) { render(Canvas(it), w.toFloat(), h.toFloat(), t, Themes.labelFont(context, t)) } }
    } catch (_: Throwable) { null }

    @Synchronized private fun find(t: KbTheme, w: Int, h: Int, font: Typeface): Entry? {
        for (i in cache.indices) { val q = cache[i].key; if (q.w == w && q.h == h && q.font === font && q.t == t) return cache[i] }
        return null
    }

    private fun make(key: MiniKey): Entry {
        val b = try { Bitmap.createBitmap(key.w, key.h, Bitmap.Config.ARGB_8888).also { synchronized(kit) { render(Canvas(it), key.w.toFloat(), key.h.toFloat(), key.t, key.font) } } } catch (_: Throwable) { null }
        val e = Entry(key, b)
        synchronized(this) {
            cache.addLast(e)
            var sum = cache.sumOf { it.bmp?.byteCount ?: 0 }
            // Not recycled: may still be on screen.
            while (sum > MAX_BYTES) { val i = cache.indexOfFirst { it.seen }; if (i < 0) break; sum -= cache.removeAt(i).bmp?.byteCount ?: 0 }
        }
        return e
    }

    @Synchronized fun clear() = cache.clear()

    private fun render(c: Canvas, w: Float, h: Float, t: KbTheme, font: Typeface) {
        val corner = h * 0.13f
        clip.reset(); clip.addRoundRect(0f, 0f, w, h, corner, corner, Path.Direction.CW)
        c.save(); c.clipPath(clip)
        p.shader = LinearGradient(0f, 0f, 0f, h, t.bgTop, t.bgBottom, Shader.TileMode.CLAMP); p.color = Color.BLACK
        c.drawRect(0f, 0f, w, h, p); p.shader = null
        // Composed for the keyboard's proportions; a wider card shows its top part.
        if (t.art != null) ThemeArt.paint(c, t, w, max(h, w * 0.76f))
        val pad = w * 0.035f
        // strip: three words
        p.color = Tint.alpha(t.stripText, 0xB0)
        val sy = h * 0.115f; val sh = max(1.5f, h * 0.026f)
        for (i in 0..2) { val cw = w * (if (i == 1) 0.15f else 0.11f); val cx = w * (0.2f + 0.3f * i); p.alpha = if (i == 1) 0xE6 else 0x90; c.drawRoundRect(cx - cw / 2, sy - sh, cx + cw / 2, sy + sh, sh, sh, p) }
        val rows = arrayOf("קראטופ", "שדגעחל", "זסבמצת")
        val top = h * 0.215f; val rh = (h - top - pad * 0.7f) / 4; val gap = w * 0.011f
        p.textAlign = Paint.Align.CENTER
        fun key(l: Float, tt: Float, r: Float, b: Float, kind: Int, row: Int = 4, col: Int = 0) {
            k.set(l + gap, tt + gap, r - gap, b - gap); val rad = min(k.height() * 0.24f, w * 0.03f)
            if (t.keyStyle != null && t.keyStyle != "glass") {
                // The real thing, a bit smaller: a unit is about a dp on a keyboard of this width.
                val q = w / 330f; val f = KeyForm(RectF(k), KeyMaterials.shape(t.keyStyle, "soft"), q); val role = KeyRole(arrayOf(KeyKind.CHAR, KeyKind.FUNCTION, KeyKind.ENTER, KeyKind.SPACE)[kind], row, col)
                c.save(); c.clipOutPath(f.cap); p.color = t.keyShadow; c.translate(0f, 1.4f * q); c.drawPath(if (f.depth > 0f) f.wall else f.cap, p); c.restore()
                material.under(c, t, t.keyStyle, role, f, q); material.over(c, t, t.keyStyle, role, f, q, false); return
            }
            form.rewind(); form.addRoundRect(k, rad, rad, Path.Direction.CW)
            c.save(); c.clipOutPath(form); p.color = t.keyShadow; c.drawRoundRect(k.left, k.top + h * 0.011f, k.right, k.bottom + h * 0.011f, rad, rad, p); c.restore()
            if (kind == 2) { p.shader = LinearGradient(k.left, k.top, k.right, k.bottom, t.accent, t.accent2, Shader.TileMode.CLAMP); p.color = Color.BLACK } else p.color = if (kind == 1) t.fnKey else t.key
            c.drawRoundRect(k, rad, rad, p); p.shader = null
            p.shader = LinearGradient(0f, k.top, 0f, k.bottom, Tint.alpha(Color.WHITE, if (t.light) 0 else 26), Tint.alpha(Color.BLACK, if (t.light) 8 else 20), Shader.TileMode.CLAMP); p.color = Color.BLACK
            c.drawRoundRect(k, rad, rad, p); p.shader = null
        }
        for (ri in rows.indices) {
            val n = rows[ri].length; val inset = if (ri == 2) (w - 2 * pad) / n * 0.32f else 0f
            val kw = (w - 2 * pad - 2 * inset) / n
            for (i in 0 until n) {
                val x = pad + inset + i * kw; val y = top + ri * rh
                key(x, y, x + kw, y + rh, 0, ri + 1, i)
                p.color = t.label; p.typeface = font; p.textSize = rh * 0.60f * t.labelScale
                c.drawText(rows[ri], i, i + 1, x + kw / 2, y + rh * 0.69f, p)
            }
        }
        val y = top + 3 * rh; val iw = w - 2 * pad
        key(pad, y, pad + iw * 0.2f, y + rh, 1); key(pad + iw * 0.2f, y, pad + iw * 0.76f, y + rh, if (t.keyStyle == null) 0 else 3); key(pad + iw * 0.76f, y, pad + iw, y + rh, 2)
        Icons.draw(c, "enter", pad + iw * 0.88f, y + rh / 2, rh * 0.52f, t.accentLabel)
        c.restore()
        if (t.keyStyle != null) material.done()
        // a hairline so light themes keep an edge on a light page
        p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, h * 0.007f); p.color = if (t.light) 0x1F000000 else 0x24FFFFFF
        c.drawRoundRect(p.strokeWidth / 2, p.strokeWidth / 2, w - p.strokeWidth / 2, h - p.strokeWidth / 2, corner, corner, p); p.style = Paint.Style.FILL
    }
}

/** Letter fonts the user can choose for the keys. [asset] null = the default UI font. */
class KeyFont(val id: String, val name: String, val asset: String?, /** Optical size, on top of matching letter heights. */ val scale: Float = 1f)

object KeyFonts {
    /** All OFL, cut down to Hebrew letters + basic Latin (licenses/fonts-keys-OFL.txt). */
    val ALL: List<KeyFont> = listOf(
        KeyFont("", "היבו", null),
        KeyFont("rubik", "רוביק", "fonts/key_rubik.ttf"),
        KeyFont("varela", "וארלה עגול", "fonts/key_varela.ttf"),
        KeyFont("secular", "סקולר", "fonts/key_secular.ttf"),
        KeyFont("suez", "סואץ", "fonts/key_suez.ttf"),
        KeyFont("frank", "פרנק־ריהל", "fonts/key_frank.ttf"),
        KeyFont("karantina", "קרנטינה", "fonts/key_karantina.ttf", 1.14f),
        KeyFont("gveret", "כתב יד", "fonts/key_gveret.ttf", 0.93f),
    )

    fun scale(id: String): Float = ALL.firstOrNull { it.id == id }?.scale ?: 1f

    /** The font itself, for showing each choice in its own letters. */
    fun typeface(context: Context, id: String): Typeface = Themes.keyFont(context, id)
}
