package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader

/**
 * A small drawing kit for characters, scenes and key materials. Everything is in the canvas' own units, so a figure is
 * written once with plain numbers and placed with [at]. Belongs to one thread at a time.
 */
internal class Pen {
    var c = NOWHERE
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG)
    val path = Path()
    val r = RectF()
    private val paths = HashMap<String, Path>()
    private val src = Rect()

    /** Lets go of the canvas: its picture (a whole scene is megabytes) must not live as long as this kit. */
    fun done() { c = NOWHERE; p.shader = null }

    fun fill(color: Int): Paint { p.shader = null; p.style = Paint.Style.FILL; p.color = color; return p }
    fun pen(color: Int, width: Float): Paint {
        p.shader = null; p.style = Paint.Style.STROKE; p.color = color; p.strokeWidth = width; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; return p
    }

    /** Draws [f] around (0, 0), moved to [x], [y], in size [s] and turned by [turn] degrees. */
    inline fun at(x: Float, y: Float, s: Float = 1f, turn: Float = 0f, flip: Boolean = false, f: Pen.() -> Unit) {
        val n = c.save(); c.translate(x, y); if (turn != 0f) c.rotate(turn); c.scale(if (flip) -s else s, s); f(); c.restoreToCount(n)
    }

    fun oval(x: Float, y: Float, rx: Float, ry: Float, color: Int) { r.set(x - rx, y - ry, x + rx, y + ry); c.drawOval(r, fill(color)) }
    fun dot(x: Float, y: Float, rad: Float, color: Int) = c.drawCircle(x, y, rad, fill(color))
    fun ring(x: Float, y: Float, rx: Float, ry: Float, color: Int, width: Float) { r.set(x - rx, y - ry, x + rx, y + ry); c.drawOval(r, pen(color, width)) }
    fun box(l: Float, t: Float, rr: Float, b: Float, color: Int, rad: Float = 0f) { if (rad == 0f) c.drawRect(l, t, rr, b, fill(color)) else c.drawRoundRect(l, t, rr, b, rad, rad, fill(color)) }
    /** A filled shape in the language of SVG paths. */
    fun shape(d: String, color: Int) = c.drawPath(of(d), fill(color))
    fun stroke(d: String, color: Int, width: Float) = c.drawPath(of(d), pen(color, width))
    /** Filled, with an outline. */
    fun toon(d: String, color: Int, ink: Int, width: Float) { shape(d, color); stroke(d, ink, width) }
    fun of(d: String): Path = paths.getOrPut(d) { Svg.path(d) }
    fun line(x0: Float, y0: Float, x1: Float, y1: Float, color: Int, width: Float) = c.drawLine(x0, y0, x1, y1, pen(color, width))
    fun arc(x: Float, y: Float, rx: Float, ry: Float, from: Float, sweep: Float, color: Int, width: Float) { r.set(x - rx, y - ry, x + rx, y + ry); c.drawArc(r, from, sweep, false, pen(color, width)) }

    /** The paint with a vertical gradient. */
    fun down(y0: Float, y1: Float, vararg colors: Int): Paint { fill(Color.BLACK); p.shader = LinearGradient(0f, y0, 0f, y1, colors, null, Shader.TileMode.CLAMP); return p }
    fun across(x0: Float, x1: Float, vararg colors: Int): Paint { fill(Color.BLACK); p.shader = LinearGradient(x0, 0f, x1, 0f, colors, null, Shader.TileMode.CLAMP); return p }
    fun glow(x: Float, y: Float, rad: Float, color: Int, alpha: Float) {
        fill(Color.BLACK)
        p.shader = RadialGradient(x, y, rad, intArrayOf(a(color, alpha), a(color, alpha * 0.82f), a(color, alpha * 0.42f), a(color, alpha * 0.12f), a(color, 0f)), floatArrayOf(0f, 0.22f, 0.5f, 0.77f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, rad, p); p.shader = null
    }
    /** A star with [n] points between the radii [r0] and [r1]. */
    fun star(x: Float, y: Float, r0: Float, r1: Float, n: Int, turn: Float = -90f): Path {
        path.rewind()
        for (i in 0 until 2 * n) {
            val rad = if (i % 2 == 0) r0 else r1; val g = Math.toRadians(turn + i * 180.0 / n)
            val px = x + rad * Math.cos(g).toFloat(); val py = y + rad * Math.sin(g).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close(); return path
    }

    /** Square picture elements: each row of [art] is a line, each letter a color from [colors] ('.' or ' ' = nothing). */
    fun pixels(art: Array<String>, colors: Map<Char, Int>, x: Float, y: Float, cell: Float) {
        fill(0); p.isAntiAlias = false
        for (j in art.indices) {
            val s = art[j]; var i = 0
            while (i < s.length) {
                val ch = s[i]; var n = 1
                while (i + n < s.length && s[i + n] == ch) n++
                val col = colors[ch]
                if (col != null) { p.color = col; c.drawRect(x + i * cell, y + j * cell, x + (i + n) * cell, y + (j + 1) * cell, p) }
                i += n
            }
        }
        p.isAntiAlias = true
    }

    /** A picture of [w] x [h] colors with hard edges, from [x], [y] on. */
    fun texture(px: IntArray, w: Int, h: Int, x: Float, y: Float, cell: Float) {
        val b = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        fill(Color.BLACK); p.isFilterBitmap = false; p.isAntiAlias = false
        src.set(0, 0, w, h); r.set(x, y, x + w * cell, y + h * cell); c.drawBitmap(b, src, r, p)
        p.isFilterBitmap = true; p.isAntiAlias = true
    }

    companion object {
        private val NOWHERE = Canvas()
        fun a(color: Int, alpha: Float) = Tint.alpha(color, (alpha * 255).toInt().coerceIn(0, 255))
        fun mix(x: Int, y: Int, t: Float) = Tint.mix(x, y, t)
        fun lite(x: Int, t: Float) = Tint.mix(x, Color.WHITE, t)
        fun dark(x: Int, t: Float) = Tint.mix(x, Color.BLACK, t)
    }
}
