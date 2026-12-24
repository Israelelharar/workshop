package il.elharar.keyboard

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * What the user looks at while an app is written: a phone on which an imagined screen is put together, one piece for every few hundred
 * characters that really arrived. The pieces are only a picture; each wish gets its own colors and order.
 */
@SuppressLint("ViewConstructor")
class BuildView(private val ui: Ui, seed: Int) : View(ui.ctx) {
    private val rnd = Random(seed)
    private val look = LOOKS[rnd.nextInt(LOOKS.size)]
    private val main = look[0]; private val second = look[1]; private val third = look[2]
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val path = Path()

    /** [h] in parts of the screen's width. */
    private class Piece(val kind: Int, val h: Float, val a: Float, val b: Float) { var at = 0L }
    private val pieces = ArrayList<Piece>()
    private var kinds = emptyList<Int>()
    private var scrolled = 0f
    private var lastDraw = 0L

    init { contentDescription = "ציור של אפליקציה שנבנית"; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; add(-1) }

    private fun add(kind: Int) {
        val h = when (kind) { -1 -> 0.30f; 0 -> 0.26f; 1 -> 0.17f; 2 -> 0.30f; 3 -> 0.44f; 4 -> 0.36f; else -> 0.17f }
        pieces += Piece(kind, h, rnd.nextFloat(), rnd.nextFloat()).apply { at = SystemClock.uptimeMillis() }
    }

    /** [chars] = -1 when nobody knows how far it is; then the picture goes by the time. */
    fun progress(chars: Int, seconds: Int) {
        val want = 1 + if (chars >= 0) (chars + 250) / 500 else seconds / 2
        while (pieces.size < min(want, 60)) {
            if (kinds.isEmpty()) kinds = (0..5).shuffled(rnd)
            add(kinds[0]); kinds = kinds.drop(1)
        }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis(); val move = ui.animate
        val h = height - ui.dp(14f); val w = min(h * 0.56f, width * 0.6f); val x = (width - w) / 2; val y = ui.dp(4f)
        // Two soft shapes behind the phone.
        p.shader = null; p.color = KeyboardView.withAlpha(second, if (ui.night) 0x2E else 0x3A); c.drawCircle(x + w * 1.08f, y + h * 0.30f, w * 0.42f, p)
        p.color = KeyboardView.withAlpha(main, if (ui.night) 0x2E else 0x26); c.drawCircle(x - w * 0.10f, y + h * 0.72f, w * 0.50f, p)
        val edge = w * 0.045f; val rad = w * 0.15f
        p.color = 0x22000000; r.set(x + w * 0.04f, y + h * 0.03f, x + w * 0.96f, y + h + ui.dp(9f)); c.drawRoundRect(r, rad, rad, p)
        p.color = if (ui.night) 0xFF39435A.toInt() else 0xFF1C2333.toInt(); r.set(x, y, x + w, y + h); c.drawRoundRect(r, rad, rad, p)
        r.set(x + edge, y + edge, x + w - edge, y + h - edge)
        path.reset(); path.addRoundRect(r, rad - edge, rad - edge, Path.Direction.CW)
        val sx = r.left; val sy = r.top; val sw = r.width(); val sh = r.height()
        c.save(); c.clipPath(path)
        val paper = if (ui.night) Ui.blend(main, 0xFF10131A.toInt(), 0.86f) else Ui.blend(main, Color.WHITE, 0.90f)
        c.drawColor(paper)
        val gap = sw * 0.055f; var total = 0f; for (q in pieces) total += q.h * sw + gap
        val to = max(0f, total + sw * 0.18f - sh)
        val dt = if (lastDraw == 0L) 1f else min(1f, (now - lastDraw) / 260f); lastDraw = now
        scrolled = if (move) scrolled + (to - scrolled) * dt else to
        var py = sy - scrolled; var busy = kotlin.math.abs(to - scrolled) > 0.5f
        for (q in pieces) {
            val ph = q.h * sw; val t = if (move) ((now - q.at) / 420f).coerceIn(0f, 1f) else 1f
            if (t < 1f) busy = true
            if (py + ph > sy - 2 && py < sy + sh) {
                val k = if (t >= 1f) 1f else back(t)
                c.save(); c.translate(sx + sw / 2, py + ph / 2); c.scale(k, k); c.translate(-sw / 2, -ph / 2)
                piece(c, q, sw, ph, paper); c.restore()
            }
            py += ph + gap
        }
        // The place where the next piece will be, breathing.
        val a = if (move) (0.5f + 0.5f * sin(now / 260.0).toFloat()) else 0.6f
        p.style = Paint.Style.STROKE; p.strokeWidth = sw * 0.012f; p.color = KeyboardView.withAlpha(if (ui.night) Color.WHITE else main, (0x38 + 0x60 * a).toInt())
        p.pathEffect = dash ?: android.graphics.DashPathEffect(floatArrayOf(sw * 0.04f, sw * 0.03f), 0f).also { dash = it }
        r.set(sx + sw * 0.07f, py, sx + sw * 0.93f, py + sw * 0.13f); c.drawRoundRect(r, sw * 0.05f, sw * 0.05f, p); p.pathEffect = null; p.style = Paint.Style.FILL
        c.restore()
        if (move && isShown) if (busy) postInvalidateOnAnimation() else postInvalidateDelayed(50)
    }
    private var dash: android.graphics.DashPathEffect? = null
    private fun back(t: Float): Float { val u = t - 1; return max(0f, 1 + 2.4f * u.pow(3) + 1.4f * u * u) }

    private fun box(c: Canvas, l: Float, t: Float, rr: Float, b: Float, rad: Float, color: Int) { p.color = color; r.set(l, t, rr, b); c.drawRoundRect(r, rad, rad, p) }

    /** Right to left, like the app will be. */
    private fun piece(c: Canvas, q: Piece, w: Float, h: Float, paper: Int) {
        val m = w * 0.07f; val e = w - m; val rad = w * 0.06f
        val card = if (ui.night) Ui.blend(paper, Color.WHITE, 0.10f) else Color.WHITE
        val ink = if (ui.night) Ui.blend(paper, Color.WHITE, 0.62f) else Ui.blend(main, 0xFF1C2333.toInt(), 0.6f); val soft = Ui.blend(ink, card, 0.66f)
        when (q.kind) {
            -1 -> { // the head of the screen
                p.color = Color.WHITE; p.shader = LinearGradient(0f, 0f, w, h, main, Ui.blend(main, second, 0.45f), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, p); p.shader = null
                box(c, e - w * 0.46f, h * 0.40f, e, h * 0.58f, h, Color.WHITE); box(c, e - w * 0.30f, h * 0.70f, e, h * 0.79f, h, KeyboardView.withAlpha(Color.WHITE, 0xA0))
                p.color = third; c.drawCircle(m + w * 0.09f, h * 0.58f, w * 0.085f, p)
            }
            0 -> { // a line with a switch or a tick
                box(c, m, 0f, e, h, rad, card); p.color = KeyboardView.withAlpha(second, 0xFF); c.drawCircle(e - w * 0.11f, h / 2, w * 0.062f, p)
                box(c, e - w * (0.40f + 0.22f * q.a), h * 0.30f, e - w * 0.21f, h * 0.46f, h, ink); box(c, e - w * (0.36f + 0.14f * q.b), h * 0.58f, e - w * 0.21f, h * 0.68f, h, soft)
                box(c, m + w * 0.05f, h * 0.36f, m + w * 0.19f, h * 0.64f, h, if (q.a > 0.4f) main else soft); p.color = Color.WHITE; c.drawCircle(if (q.a > 0.4f) m + w * 0.086f else m + w * 0.154f, h / 2, h * 0.105f, p)
            }
            1 -> { box(c, m, h * 0.10f, e, h, rad, Ui.blend(main, Color.BLACK, 0.28f)); box(c, m, 0f, e, h * 0.90f, rad, main); box(c, w * 0.36f, h * 0.37f, w * 0.64f, h * 0.53f, h, Color.WHITE) }
            2 -> for (i in 0..2) { // three keys
                val s = (e - m - w * 0.10f) / 3; val l = m + i * (s + w * 0.05f); box(c, l, 0f, l + s, h, rad, if (i == (q.a * 3).toInt().coerceIn(0, 2)) third else card)
                p.color = if (i == (q.a * 3).toInt().coerceIn(0, 2)) 0xE6FFFFFF.toInt() else listOf(main, second, third)[i]; c.drawCircle(l + s / 2, h * 0.40f, s * 0.21f, p); box(c, l + s * 0.24f, h * 0.72f, l + s * 0.76f, h * 0.82f, h, if (i == (q.a * 3).toInt().coerceIn(0, 2)) 0xE6FFFFFF.toInt() else soft)
            }
            3 -> { // a picture: sun and hills
                path.reset(); r.set(m, 0f, e, h); path.addRoundRect(r, rad, rad, Path.Direction.CW); c.save(); c.clipPath(path)
                p.color = Ui.blend(second, Color.WHITE, 0.55f); c.drawRect(m, 0f, e, h, p); p.color = third; c.drawCircle(m + (e - m) * (0.22f + 0.5f * q.a), h * 0.36f, h * 0.17f, p)
                p.color = Ui.blend(main, Color.WHITE, 0.30f); c.drawOval(m - w * 0.2f, h * 0.52f, w * 0.66f, h * 1.7f, p); p.color = main; c.drawOval(w * 0.32f, h * 0.64f, w * 1.25f, h * 1.9f, p); c.restore()
            }
            4 -> { // a chart
                box(c, m, 0f, e, h, rad, card); val n = 6; val s = (e - m - w * 0.12f) / n
                for (i in 0 until n) { val v = 0.25f + 0.5f * ((q.a * 7 + i * (1 + q.b * 3)) % 1f); box(c, m + w * 0.06f + i * s + s * 0.16f, h * 0.88f - h * v, m + w * 0.06f + (i + 1) * s - s * 0.16f, h * 0.88f, s * 0.24f, if (i == 3) third else main) }
            }
            else -> { // a slider
                box(c, m, h * 0.42f, e, h * 0.58f, h, Ui.blend(main, paper, 0.72f)); val v = m + (e - m) * (0.25f + 0.5f * q.a); box(c, v, h * 0.42f, e, h * 0.58f, h, main)
                p.color = Ui.blend(main, Color.BLACK, 0.25f); c.drawCircle(v, h * 0.54f, h * 0.30f, p); p.color = Color.WHITE; c.drawCircle(v, h * 0.50f, h * 0.30f, p); p.color = main; c.drawCircle(v, h * 0.50f, h * 0.13f, p)
            }
        }
    }

    private companion object {
        fun k(v: Long) = v.toInt()
        val LOOKS = listOf(
            intArrayOf(k(0xFF0F766E), k(0xFF5EC7B4), k(0xFFFF9F43)), intArrayOf(k(0xFF3457D5), k(0xFF6EC3F4), k(0xFFFFC145)), intArrayOf(k(0xFFC2415C), k(0xFFFF9A8B), k(0xFF3CB8A9)),
            intArrayOf(k(0xFF7A4BD6), k(0xFFE58FD0), k(0xFFFFB454)), intArrayOf(k(0xFFB4530A), k(0xFFF6C667), k(0xFF2E9E8F)), intArrayOf(k(0xFF1E6F9F), k(0xFF9BD770), k(0xFFFF7A59)))
    }
}
