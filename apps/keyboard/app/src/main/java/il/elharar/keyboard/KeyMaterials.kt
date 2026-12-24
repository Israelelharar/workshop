package il.elharar.keyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import il.elharar.keyboard.Pen.Companion.a
import il.elharar.keyboard.Pen.Companion.dark
import il.elharar.keyboard.Pen.Companion.lite
import il.elharar.keyboard.Pen.Companion.mix
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Which key it is, as far as its looks go: what it does, its row and its place in the row. */
internal data class KeyRole(val kind: KeyKind, val row: Int, val col: Int)

/**
 * What the keys of a theme are made of ([KbTheme.keyStyle]). Everything lively sits on the edges of a key; the middle,
 * where the letter stands, and the top left corner, where its small sign is, stay calm. All colors come from the
 * theme, so a style works with any theme, also one that was written by the AI.
 */
internal class KeyMaterials {
    private val g = Pen()
    fun done() = g.done()

    companion object {
        /** The names an AI answer may use, with what they look like. */
        val STYLES = linkedMapOf(
            "glass" to "translucent frosted glass, the scene shows through", "block" to "square pixel-art blocks of earth, stone and wood", "pixel" to "arcade buttons with neon pixel borders",
            "monster" to "each key is a small furry monster", "comic" to "comic book panels with thick ink outlines and halftone dots", "moon" to "moon rocks with craters",
            "bubble" to "shiny translucent soap bubbles", "stone" to "castle stones with moss and cracks", "candy" to "glossy jelly candies", "metal" to "riveted metal plates",
            "egg" to "speckled eggs", "wood" to "logs with bark, moss and mushrooms", "book" to "old spell books with gold corners", "ink" to "paper with brush strokes", "cat" to "each key is a cat with ears and paws",
        )
        /** How many different keys a style has in a row before they repeat; how many rows look different. */
        private fun variants(style: String) = when (style) { "block" -> 3; "pixel" -> 1; "monster" -> 8; "candy" -> 6; "egg", "cat" -> 6; "metal", "book", "stone", "wood", "ink", "moon" -> 5; else -> 3 }

        /** The user's [chosen] key shape, or for the normal one ("soft") the shape that belongs to the material. */
        fun shape(style: String?, chosen: String) = if (chosen != "soft") chosen else when (style) {
            "block", "pixel" -> "step"; "monster" -> "fur"; "candy" -> "candy"; "metal" -> "plate"; "stone" -> "rock"; "moon", "egg", "cat" -> "puff"; "comic" -> "comic"; "book" -> "book"; "bubble" -> "bubble"; else -> chosen
        }

        /** Keys with the same number look the same: few enough to be painted once and copied. */
        fun look(style: String, k: KeyRole): Int = when {
            k.kind != KeyKind.CHAR -> 0
            style == "block" || style == "pixel" || style == "comic" -> min(k.row, 4) * 8 + k.col % variants(style)
            else -> (k.col + k.row * 3) % variants(style)
        }

        /** The colors of the letter keys: the theme's own set, or neighbors of its key color. The letter is readable on each. */
        fun tone(t: KbTheme, i: Int): Int {
            val c = if (t.tones.isNotEmpty()) t.tones[i % t.tones.size] else Tint.shift(Tint.solid(t.key), listOf(0f, 38f, -34f, 150f, 80f, -78f, 190f, 20f)[i % 8], 1f, 1f)
            return safe(c, Tint.solid(t.label), 5.6f)
        }

        /** [c] moved away from the color of the text on it until that is easy to read. */
        fun safe(c: Int, ink: Int, want: Float): Int {
            val to = if (Tint.lum(ink) > 0.3f) Color.BLACK else Color.WHITE
            var k = 0f
            while (k < 1f) { val m = mix(c, to, k); if (Tint.contrast(ink, m) >= want) return m; k += 0.06f }
            return to
        }

        /** The outline of the shapes above. False = not one of them. */
        fun outline(out: Path, r: RectF, shape: String, dp: Float): Boolean {
            val half = min(r.width(), r.height()) / 2
            when (shape) {
                "step" -> { val n = 2.6f * dp; out.addRect(r.left + n, r.top, r.right - n, r.bottom, Path.Direction.CW); out.op(Path().apply { addRect(r.left, r.top + n, r.right, r.bottom - n, Path.Direction.CW) }, Path.Op.UNION) }
                "candy", "bubble", "puff" -> KeyForm.smooth(out, r, min(half, 12f * dp))
                "comic" -> { val k = 4.5f * dp; out.addRoundRect(r, k, k, Path.Direction.CW) }
                "book" -> { val k = 2.5f * dp; val b = 6f * dp; out.addRoundRect(r, floatArrayOf(b, b, k, k, k, k, b, b), Path.Direction.CW) }
                "plate" -> {
                    val k = 5f * dp
                    out.moveTo(r.left + k, r.top); out.lineTo(r.right - k, r.top); out.lineTo(r.right, r.top + k); out.lineTo(r.right, r.bottom - k); out.lineTo(r.right - k, r.bottom)
                    out.lineTo(r.left + k, r.bottom); out.lineTo(r.left, r.bottom - k); out.lineTo(r.left, r.top + k); out.close()
                }
                "rock" -> { // no corner like the other
                    val q = floatArrayOf(4f * dp, 8f * dp, 5f * dp, 9f * dp); val d = 0.9f * dp
                    out.moveTo(r.left + q[0], r.top + d); out.lineTo(r.centerX() - 3 * dp, r.top); out.lineTo(r.right - q[1], r.top + d); out.quadTo(r.right, r.top + d, r.right - d, r.top + q[1])
                    out.lineTo(r.right, r.centerY()); out.lineTo(r.right - d, r.bottom - q[2]); out.quadTo(r.right - d, r.bottom, r.right - q[2], r.bottom - d * 0.4f); out.lineTo(r.centerX() + 4 * dp, r.bottom)
                    out.lineTo(r.left + q[3], r.bottom - d); out.quadTo(r.left, r.bottom - d, r.left + d, r.bottom - q[3]); out.lineTo(r.left, r.centerY() + 5 * dp); out.lineTo(r.left + d, r.top + q[0]); out.quadTo(r.left + d, r.top + d, r.left + q[0], r.top + d); out.close()
                }
                "fur" -> fur(out, r, dp)
                else -> return false
            }
            return true
        }

        /** A round body whose edge is all tufts of hair, combed downwards. */
        private fun fur(out: Path, r: RectF, dp: Float) {
            val base = Path(); KeyForm.smooth(base, RectF(r.left + 1.3f * dp, r.top + 2.6f * dp, r.right - 1.3f * dp, r.bottom - 1.4f * dp), min(13f * dp, min(r.width(), r.height()) * 0.42f))
            val m = android.graphics.PathMeasure(base, true); val n = max(12, (m.length / (4.6f * dp)).roundToInt()); val at = FloatArray(2); val tan = FloatArray(2)
            for (i in 0..n) {
                val s = (i % n) * m.length / n
                m.getPosTan(s, at, tan)
                if (i == 0) { out.moveTo(at[0], at[1]); continue }
                // the tip of the tuft lies between this point and the one before it, a little outside
                val tip = FloatArray(2); val tt = FloatArray(2); m.getPosTan(((i - 0.5f) % n) * m.length / n, tip, tt)
                val far = (if (i % 3 == 0) 2.5f else 1.7f) * dp; val lean = 0.9f * dp
                out.quadTo(tip[0] + tt[1] * far * 0.2f, tip[1] - tt[0] * far * 0.2f, tip[0] + tt[1] * far, tip[1] - tt[0] * far + lean)
                out.quadTo(tip[0] + tt[1] * far * 0.1f, tip[1] - tt[0] * far * 0.1f, at[0], at[1])
            }
            out.close()
        }

        /** How high a key of this shape stands, in dp. */
        fun depth(shape: String) = when (shape) { "candy" -> 4f; "rock" -> 3f; "book" -> 3.4f; "puff" -> 2.8f; "plate" -> 2.2f; else -> 0f }

        /** The scene shows through keys of this kind. */
        fun clear(style: String) = style == "bubble" || style == "glass"
    }

    private lateinit var t: KbTheme
    private var u = 1f
    private var w = 0f; private var h = 0f
    private var down = false

    /** Moves to the key's own units: (0, 0) is its top left corner, one unit is about a dp. */
    private inline fun local(c: Canvas, r: RectF, u: Float, f: () -> Unit) {
        this.u = u; g.c = c; w = r.width() / u; h = r.height() / u
        val n = c.save(); c.translate(r.left, r.top); c.scale(u, u); f(); c.restoreToCount(n)
    }

    /** What is under the top surface: the side of a high key, the hard shadow of a comic. */
    fun under(c: Canvas, t: KbTheme, style: String, role: KeyRole, f: KeyForm, u: Float) {
        this.t = t; g.c = c
        val face = face(t, style, role)
        when {
            style == "comic" -> { c.save(); c.translate(2f * u, 1.9f * u); c.drawPath(f.cap, g.fill(INK)); c.restore() }
            f.depth <= 0f -> {}
            style == "book" && role.kind != KeyKind.ENTER -> {
                c.drawPath(f.base, g.fill(dark(face, 0.45f)))
                local(c, f.base(), u) { val y = h; g.box(3f, y - 3.2f, w - 1.6f, y - 0.9f, 0xFFE9DDBE.toInt(), 0.6f); g.line(3.5f, y - 2.1f, w - 2f, y - 2.1f, 0xFFB9A67C.toInt(), 0.35f) }
            }
            else -> { c.drawPath(f.base, g.fill(dark(face, if (t.light) 0.24f else 0.46f))); c.save(); c.clipPath(f.base); local(c, f.base(), u) { c.drawRect(0f, h - 1.2f, w, h, g.fill(a(Color.BLACK, 0.18f))) }; c.restore() }
        }
    }
    private fun KeyForm.base() = rect

    /** The place of a thing that sits [d] above the lower edge; on a low key (landscape) it moves down, clear of the letter. */
    private fun low(d: Float) = max(h - d, h * 0.825f)

    /** The main color of the key (what its label has to be readable on). */
    fun face(t: KbTheme, style: String, k: KeyRole): Int = when (k.kind) {
        KeyKind.ENTER -> t.accent
        KeyKind.FUNCTION -> Tint.solid(t.fnKey)
        KeyKind.SPACE -> if (style == "block" || style == "stone") safe(mix(Tint.solid(t.key), WOOD, 0.55f), t.hint, 3.6f) else Tint.solid(t.key)
        else -> when (style) {
            "block", "pixel", "comic", "ink", "bubble" -> Tint.solid(t.key)
            else -> tone(t, look(style, k))
        }
    }

    /** Paints the top surface of the key [f]; [u] = the size of one dp here, [down] = pressed. */
    fun over(c: Canvas, t: KbTheme, style: String, role: KeyRole, f: KeyForm, u: Float, down: Boolean) {
        this.t = t; this.down = down; g.c = c
        val base = face(t, style, role).let { if (down && !clear(style)) mix(it, if (role.kind == KeyKind.ENTER) (if (t.light) Color.BLACK else Color.WHITE) else Tint.solid(t.keyPressed), if (role.kind == KeyKind.ENTER) 0.12f else 0.34f) else it }
        val ink = when (role.kind) { KeyKind.ENTER -> t.accentLabel; KeyKind.FUNCTION -> t.fnLabel; KeyKind.SPACE -> t.hint; else -> t.label }
        val col = if (down) safe(base, Tint.solid(ink), if (role.kind == KeyKind.SPACE) 3.6f else 5.2f) else base
        val v = look(style, role)
        c.save(); c.clipPath(f.cap)
        local(c, f.top, u) {
            when (style) {
                "block" -> block(col, role, v); "pixel" -> pixel(col, role); "monster" -> monster(col, role, v); "comic" -> comic(col, role, v); "moon" -> moon(col, role, v)
                "bubble" -> bubble(role); "stone" -> stone(col, role, v); "candy" -> candy(col, role, v); "metal" -> metal(col, role, v); "egg" -> egg(col, role, v)
                "wood" -> wood(col, role, v); "book" -> book(col, role, v); "ink" -> ink(col, role, v); "cat" -> cat(col, role, v)
                else -> g.c.drawRect(0f, 0f, w, h, g.fill(col))
            }
            if (t.calm && !clear(style)) quiet(col, role)
        }
        c.restore()
        // Outlines go over the edge that was cut.
        when (style) {
            "comic" -> c.drawPath(f.rim, g.pen(INK, 2f * u))
            "bubble" -> { g.across(f.top.left, f.top.right, 0xE6BFF6FF.toInt(), 0xB3FFFFFF.toInt(), 0xE6FFD0F2.toInt()); g.p.style = android.graphics.Paint.Style.STROKE; g.p.strokeWidth = 1.1f * u; c.drawPath(f.rim, g.p); g.p.shader = null }
            "candy", "moon", "egg", "cat" -> { g.down(f.top.top, f.top.bottom, a(Color.WHITE, if (t.light) 0.7f else 0.35f), a(Color.WHITE, 0.05f), a(Color.BLACK, 0.12f)); g.p.style = android.graphics.Paint.Style.STROKE; g.p.strokeWidth = u; c.drawPath(f.rim, g.p); g.p.shader = null }
            "monster" -> c.drawPath(f.cap, g.pen(a(dark(col, 0.5f), 0.55f), 0.8f * u))
            "metal" -> { g.down(f.top.top, f.top.bottom, a(Color.WHITE, 0.55f), a(Color.WHITE, 0.08f), a(Color.BLACK, 0.45f)); g.p.style = android.graphics.Paint.Style.STROKE; g.p.strokeWidth = 1.2f * u; c.drawPath(f.rim, g.p); g.p.shader = null }
        }
        // What stands out over the edge: horns, ears, stalked eyes. The gap between the keys is all the room there is.
        if (style == "monster" || style == "cat") {
            c.save(); c.clipRect(f.rect.left - EDGE_X * u, f.rect.top - EDGE_Y * u, f.rect.right + EDGE_X * u, f.rect.bottom + EDGE_Y * u)
            local(c, f.top, u) { if (style == "monster") monsterFace(col, role, v) else catFace(col, role, v) }
            c.restore()
        }
    }

    /** An even patch with soft edges where the letter stands. */
    private fun quiet(col: Int, k: KeyRole) {
        val c = if (k.kind == KeyKind.ENTER) mix(t.accent, t.accent2, 0.5f) else col
        for (i in 0..5) { val x = w * (0.10f + i * 0.018f); val y = h * (0.15f + i * 0.018f); g.r.set(x, y, w - x, h - y + h * 0.05f); g.c.drawRoundRect(g.r, 7f, 7f, g.fill(a(c, 0.42f))) }
    }

    /** The same numbers for the same kind of key, always. */
    private fun rnd(k: KeyRole, v: Int) = Random(k.kind.ordinal * 1000L + v * 37L + 5)

    // ---------------- blocks ----------------

    private fun block(col: Int, k: KeyRole, v: Int) {
        val cell = 2.6f; val nx = kotlin.math.ceil(w / cell).toInt(); val ny = kotlin.math.ceil(h / cell).toInt(); val r = rnd(k, v)
        val px = IntArray(nx * ny); val trim = t.keyTrim
        fun set(x: Int, y: Int, c: Int) { if (x in 0 until nx && y in 0 until ny) px[y * nx + x] = c }
        val row = k.row; val wood = k.kind == KeyKind.SPACE; val stone = k.kind == KeyKind.FUNCTION; val gem = k.kind == KeyKind.ENTER
        val deep = if (k.kind == KeyKind.CHAR && row >= 2) mix(col, Tint.solid(t.fnKey), if (row == 2) 0.35f else 0.75f) else col
        for (y in 0 until ny) for (x in 0 until nx) {
            val q = r.nextFloat()
            px[y * nx + x] = when {
                wood -> { val plank = y / 5; val c0 = if (plank % 2 == 0) deep else dark(deep, 0.07f); if (y % 5 == 4) dark(c0, 0.28f) else if ((x + plank * 7) % 23 == 0) dark(c0, 0.3f) else if (q < 0.16f) dark(c0, 0.1f) else if (q > 0.9f) lite(c0, 0.05f) else c0 }
                gem -> { val m = mix(t.accent, t.accent2, y / ny.toFloat()); val d = (x + y) % 7; if (d == 0) lite(m, 0.2f) else if (d == 1) lite(m, 0.1f) else if (q < 0.1f) dark(m, 0.07f) else m }
                stone -> { val j = (y / 4) * 5 % 8; if (y % 4 == 3 || (x + j) % 8 == 0) dark(deep, 0.22f) else if (q < 0.2f) dark(deep, 0.08f) else if (q > 0.86f) lite(deep, 0.06f) else deep }
                else -> if (q < 0.17f) dark(deep, 0.14f) else if (q < 0.24f) dark(deep, 0.24f) else if (q > 0.9f) lite(deep, 0.07f) else deep
            }
        }
        if (k.kind == KeyKind.CHAR) {
            if (row <= 1) { // grass that hangs over the edge
                val most = max(1, (h * 0.23f / cell).toInt())
                for (x in 0 until nx) { val d = min(most, 3 + (if (r.nextInt(3) == 0) 1 else 0) + if (r.nextInt(7) == 0) 1 else 0)
                    for (y in 0 until d) set(x, y, when { y == 0 -> lite(trim, 0.2f); y == d - 1 -> dark(trim, 0.2f); r.nextInt(4) == 0 -> dark(trim, 0.1f); else -> trim }) }
                if (row == 0 && v % 3 != 1) { val fx = if (v % 3 == 0) 2 else nx - 3; val petal = if (v % 3 == 0) 0xFFFF9FC0.toInt() else 0xFFFFE08A.toInt(); set(fx, 0, petal); set(fx - 1, 1, petal); set(fx + 1, 1, petal); set(fx, 2, petal); set(fx, 1, 0xFFFFFFFF.toInt()) }
            } else if (row == 2) for (q in 0 until 5) { // pebbles and roots along the sides
                val left = r.nextBoolean(); val x = if (left) r.nextInt(2) else nx - 1 - r.nextInt(2); val y0 = if (left) ny * 2 / 5 else 3; val y = y0 + r.nextInt(max(1, ny - 2 - y0)); set(x, y, lite(deep, 0.32f)); set(x + if (left) 1 else -1, y, lite(deep, 0.2f)); set(x, y + 1, dark(deep, 0.3f))
            }
            if (row >= 3 || row == 2 && v % 3 == 1) { // treasure in the bottom corners
                val ore = intArrayOf(0xFF45E0D0.toInt(), 0xFFFFC24A.toInt(), 0xFFFF6F91.toInt())[(v + row) % 3]
                for ((cx, cy) in listOf(nx - 3 to ny - 3, 2 to ny - 3)) { if (cx == 2 && v % 2 == 0) continue
                    set(cx, cy, ore); set(cx + 1, cy, lite(ore, 0.45f)); set(cx, cy + 1, dark(ore, 0.25f)); set(cx - 1, cy, dark(ore, 0.12f)); set(cx + 1, cy - 1, dark(ore, 0.3f)); set(cx - 1, cy + 1, dark(ore, 0.4f)) }
                if (v % 3 == 2) { set(nx - 1, 4, ore); set(nx - 2, 5, dark(ore, 0.25f)) }
            }
        }
        if (stone) { set(1, ny - 2, trim); set(2, ny - 2, dark(trim, 0.2f)); set(1, ny - 3, dark(trim, 0.1f)); set(nx - 2, ny - 2, trim) }
        if (wood) for (y in listOf(2, ny - 3)) for (x in listOf(2, nx - 3)) set(x, y, dark(deep, 0.5f))
        // light from above, shade below: that makes it a block
        for (x in 0 until nx) { val b = (ny - 1) * nx + x; px[b] = dark(px[b], 0.38f); if (row > 1 || k.kind != KeyKind.CHAR) px[x] = lite(px[x], 0.18f); if (ny > 2) px[b - nx] = dark(px[b - nx], 0.14f) }
        for (y in 0 until ny) { px[y * nx] = lite(px[y * nx], 0.1f); px[y * nx + nx - 1] = dark(px[y * nx + nx - 1], 0.22f) }
        g.texture(px, nx, ny, 0f, h - ny * cell, cell)
        if (down) g.box(0f, 0f, w, h, a(Color.WHITE, 0.05f))
    }

    // ---------------- arcade ----------------

    private fun pixel(col: Int, k: KeyRole) {
        val n = when (k.kind) { KeyKind.ENTER -> t.accent; KeyKind.FUNCTION -> mix(t.accent2, t.fnLabel, 0.3f); KeyKind.SPACE -> t.keyTrim; else -> if (t.tones.isEmpty()) Tint.shift(t.accent, k.row * 50f, 1f, 1f) else t.tones[k.row % t.tones.size] }
        val s = 2f
        g.box(0f, 0f, w, h, col)
        if (k.kind == KeyKind.ENTER) { // a coin
            g.box(0f, 0f, w, h, dark(t.accent, 0.35f)); g.box(s, s, w - s, h - s * 2.5f, t.accent); g.box(s, s, w - s, s * 2, lite(t.accent, 0.55f)); g.box(s, s, s * 2, h - s * 3, lite(t.accent, 0.35f)); g.box(w - 2 * s, s * 2, w - s, h - s * 2.5f, t.accent2)
            return
        }
        g.c.drawRect(0f, 0f, w, h, g.down(0f, h, mix(col, n, 0.22f), col, dark(col, 0.25f))); g.p.shader = null
        g.box(0f, 0f, w, s, lite(n, 0.25f)); g.box(0f, 0f, s, h, n); g.box(w - s, 0f, w, h, dark(n, 0.15f)); g.box(0f, h - s * 2.2f, w, h, dark(n, 0.42f)); g.box(0f, h - s * 2.2f, w, h - s * 1.7f, dark(n, 0.1f))
        for ((x, y) in listOf(s to s, w - 2 * s to s, s to h - 3.2f * s, w - 2 * s to h - 3.2f * s)) g.box(x, y, x + s, y + s, if (y == s) n else dark(n, 0.1f))
        g.box(w - 4 * s, 2 * s, w - 2.5f * s, 2.75f * s, a(Color.WHITE, 0.75f)); g.box(w - 3.25f * s, 2 * s, w - 2.5f * s, 3.5f * s, a(Color.WHITE, 0.75f))
        if (k.kind == KeyKind.SPACE) for (i in 0..2) {
            g.pixels(HEART, mapOf('#' to t.accent2, 'o' to lite(t.accent2, 0.6f)), 6f + i * 9f, h / 2 - 3.6f, 1.1f)
            g.box(w - 14f - i * 9f, h / 2 - 3f - i * 0f, w - 9f - i * 9f, h / 2 + 3.5f, if (i == 2) dark(n, 0.6f) else n)
        }
    }

    // ---------------- monsters ----------------

    private fun monster(col: Int, k: KeyRole, v: Int) {
        val r = rnd(k, v); val shade = dark(col, 0.16f); val light = lite(col, 0.26f)
        g.c.drawRect(0f, 0f, w, h, g.down(0f, h, lite(col, 0.12f), col, mix(col, dark(col, 0.2f), 0.7f))); g.p.shader = null
        if (k.kind != KeyKind.ENTER) g.oval(w / 2, h * 0.54f, w * 0.36f, h * 0.3f, a(light, 0.45f)) // a soft belly behind the letter
        val n = (w * h / 60).toInt()
        for (i in 0 until n) { // hair, only around
            val side = r.nextInt(3); val x = when (side) { 0 -> r.nextFloat() * w * 0.16f; 1 -> w - r.nextFloat() * w * 0.16f; else -> r.nextFloat() * w }; val y = if (side == 2) h - r.nextFloat() * h * 0.17f else h * 0.28f + r.nextFloat() * h * 0.7f
            g.c.drawLine(x, y, x + (if (x < w / 2) -1.1f else 1.1f), y + 2.8f, g.pen(a(if (r.nextBoolean()) shade else light, 0.75f), 0.8f))
        }
        when (v) { // coats
            1 -> for (i in 0..2) { g.dot(3f + i * 1.5f, h * (0.4f + i * 0.17f), 2.1f, a(shade, 0.7f)); g.dot(w - 3f, h * (0.35f + i * 0.2f), 1.8f, a(shade, 0.7f)) }
            4 -> for (i in 0..2) { g.stroke("M0 ${h * (0.42f + i * 0.16f)} l5 2", a(shade, 0.8f), 1.8f); g.stroke("M$w ${h * (0.42f + i * 0.16f)} l-5 2", a(shade, 0.8f), 1.8f) }
        }
    }

    private fun eye(x: Float, y: Float, r: Float, look: Float = 0.25f, lid: Int = 0) {
        if (down) { g.stroke("M${x - r * 0.8f} ${y - r * 0.55f} L${x + r * 0.55f} $y L${x - r * 0.8f} ${y + r * 0.55f}", INK, 1.3f); return } // squeezed shut
        g.dot(x, y, r + 0.55f, a(INK, 0.75f)); g.dot(x, y, r, Color.WHITE)
        g.dot(x - r * look, y + r * 0.22f, r * 0.55f, INK); g.dot(x - r * look + r * 0.2f, y, r * 0.2f, Color.WHITE)
        if (lid != 0) { g.r.set(x - r - 0.3f, y - r - 0.3f, x + r + 0.3f, y + r + 0.3f); g.c.drawArc(g.r, 180f, 180f, true, g.fill(lid)); g.line(x - r, y, x + r, y, a(INK, 0.8f), 0.8f) }
    }

    /** A mouth along the bottom, [mw] wide; [teeth] of them from above. */
    private fun mouth(x: Float, mw: Float, teeth: Int, tongue: Boolean = false, grin: Boolean = true) {
        val y = low(9f) + (if (down) -0.6f else 0f); val d = min(if (down) 6.6f else 4.6f, h - y - 0.8f)
        val shape = if (grin) "M${x - mw / 2} $y Q$x ${y + 1.4f} ${x + mw / 2} $y Q${x + mw * 0.42f} ${y + d} $x ${y + d} Q${x - mw * 0.42f} ${y + d} ${x - mw / 2} $y Z"
            else "M${x - mw / 2} ${y + d - 1} Q$x ${y - 2.4f} ${x + mw / 2} ${y + d - 1} Q$x ${y + d + 0.6f} ${x - mw / 2} ${y + d - 1} Z"
        val q = Svg.path(shape); g.c.drawPath(q, g.fill(MOUTH))
        g.c.save(); g.c.clipPath(q)
        if (tongue) g.oval(x + 1f, y + d, mw * 0.3f, d * 0.55f, 0xFFFF7D92.toInt())
        for (i in 0 until teeth) { val tx = x - mw / 2 + mw * (i + 0.8f) / (teeth + 0.6f); val top = y - 1f; g.shape("M${tx - 1.6f} $top h3.2 l-1.6 ${if (down) 4.4f else 3.9f} Z", Color.WHITE) }
        g.c.restore(); g.c.drawPath(q, g.pen(a(INK, 0.7f), 0.7f))
    }

    private fun horn(x: Float, y: Float, s: Float, right: Boolean) = g.at(x, y, s, flip = !right) { toon("M-2.6 1.6 Q-1.6 -3.4 3 -5 Q2.6 -1 2.6 1.8 Z", 0xFFFFF1D0.toInt(), a(INK, 0.6f), 0.6f); stroke("M-0.8 -0.6 l2.6 0.9", 0xFFD9B98A.toInt(), 0.7f) }

    private fun monsterFace(col: Int, k: KeyRole, v: Int) {
        val lid = dark(col, 0.14f)
        // On a low or wide key the eyes are smaller and stay near the corner, beside the letter.
        val q = (h / 50f).coerceIn(0.6f, 1f)
        fun at(x: Float) = w - (1f - x) * min(w, 40f) * (if (q < 0.8f) 0.8f else 1f)
        fun e(x: Float, y: Float, r: Float, look: Float = 0.25f, lid: Int = 0) = eye(at(x), y * q, r * q, look, lid)
        when (k.kind) {
            KeyKind.SPACE -> { // a long caterpillar that looks to the left
                for (i in 0..9) { val x = 12f + i * (w - 24f) / 9; if (x in w * 0.3f..w * 0.7f) continue; g.arc(x, h * 0.5f, 5f, h * 0.36f, -60f, 120f, a(dark(col, 0.3f), 0.35f), 1.2f) }
                eye(w - 27f, 11f, 5.2f, 0.3f); eye(w - 14f, 10f, 5.8f, 0.3f); g.at(w - 20f, 0f) { val y = this@KeyMaterials.h; this@KeyMaterials.mouthAt(w - 20f, y) }
                for (i in 0..11) if (i !in 4..7) g.oval(8f + i * (w - 16f) / 11, h - 1.6f, 3f, 2.2f, dark(col, 0.42f))
                horn(w - 5f, 1.8f, 0.8f, true); horn(w - 34f, 2f, 0.8f, false); return
            }
            KeyKind.ENTER -> { horn(8f, 3f, 1.15f, false); horn(w - 8f, 3f, 1.15f, true); if (q < 0.8f) e(0.72f, 8f, 5.6f, 0.15f) else eye(w / 2, 7f, 5.6f, 0.15f); mouth(w / 2, w * 0.66f, 6); return }
            KeyKind.FUNCTION -> { val m = if (q < 0.8f) w - 14f else w * 0.5f; eye(m - 6f * q, 6.4f * q, 3.6f * q, 0.2f, lid); eye(m + 6f * q, 6.4f * q, 3.6f * q, 0.2f, lid); mouth(w / 2, w * 0.42f, 3, grin = false); horn(w - 6f, 3f, 0.95f, true); horn(6f, 3f, 0.95f, false); return }
            else -> {}
        }
        when (v) {
            0 -> { e(0.66f, 7f, 5.2f); mouth(w * 0.5f, 15f, 2) }
            1 -> { for (x in listOf(0.56f, 0.82f)) { g.line(at(x), 5f * q, at(x), 2f * q, dark(col, 0.25f), 2.4f); e(x, 2.4f, 3.5f) }; mouth(w * 0.5f, 19f, 5) }
            2 -> { e(0.50f, 5.8f, 2.7f); e(0.69f, 4.6f, 2.9f); e(0.87f, 7.4f, 2.6f); mouth(w * 0.5f, 10f, 1, grin = false) }
            3 -> { horn(w - 6f, 3.2f, 1f, true); horn(at(0.44f), 2.6f, 0.85f, false); e(0.55f, 7.4f, 3.1f); e(0.77f, 7.4f, 3.1f); mouth(w * 0.5f, 14f, 1, tongue = true) }
            4 -> { g.dot(w - 5f, 4f, 4.2f, col); g.dot(w - 5f, 4f, 2.4f, 0xFFFFB3C4.toInt()); g.ring(w - 5f, 4f, 4.2f, 4.2f, a(INK, 0.35f), 0.7f); e(0.48f, 7.6f, 3f); e(0.70f, 7.6f, 3f); mouth(w * 0.5f, 12f, 2) }
            5 -> { e(0.54f, 7f, 3.6f, 0.2f, lid); e(0.80f, 7f, 3.6f, 0.2f, lid); mouth(w * 0.5f, 21f, 7) }
            6 -> { g.stroke("M${at(0.6f)} 4 q-1 -4 3 -5", dark(col, 0.3f), 1.2f); g.dot(at(0.6f) + 3.4f, -0.4f, 1.7f, 0xFFFF6F91.toInt()); e(0.72f, 7.2f, 4.6f, -0.1f); mouth(w * 0.44f, 13f, 0, tongue = true) }
            else -> { horn(w - 5f, 3f, 0.9f, true); e(0.52f, 6.6f, 2.5f); e(0.75f, 7.6f, 4.3f); mouth(w * 0.52f, 13f, 3, grin = false) }
        }
    }
    private fun mouthAt(x: Float, y: Float) { g.c.translate(-x, 0f); mouth(x, 17f, 3) }

    // ---------------- comic ----------------

    private fun comic(col: Int, k: KeyRole, v: Int) {
        val tint = when (k.kind) { KeyKind.FUNCTION -> dark(col, 0.18f); KeyKind.SPACE -> t.keyTrim; KeyKind.ENTER -> t.accent2; else -> if (t.tones.isEmpty()) Tint.shift(t.accent, 60f * k.row, 0.7f, 1.2f) else t.tones[k.row % t.tones.size] }
        g.box(0f, 0f, w, h, col)
        if (k.kind == KeyKind.ENTER) { g.c.drawPath(g.star(w / 2, h / 2, w * 0.62f, w * 0.44f, 14), g.fill(lite(t.accent, 0.05f))); g.c.drawPath(g.path, g.pen(a(INK, 0.5f), 0.8f)) }
        // Dots that shrink on their way in from the lower corner.
        val s = 3.3f; val corner = v % 2 == 0
        var j = 0; var y = h - 1f
        while (y > h * 0.35f) {
            var x = if (j % 2 == 0) 1f else 1f + s / 2
            while (x < w + s) {
                val dx = if (corner) w - x else x; val far = kotlin.math.hypot(dx * (if (k.kind == KeyKind.SPACE) 0.22f else 0.8f), h - y) / (h * 0.62f)
                val q = 1.55f * (1f - far); if (q > 0.25f) g.dot(x, y, q, tint)
                x += s
            }
            y -= s * 0.87f; j++
        }
        if (k.kind == KeyKind.SPACE) for (i in 0..4) { g.line(5f, 9f + i * 8f, 14f + (i % 2) * 7f, 9f + i * 8f, INK, 1.1f); g.line(w - 5f, 9f + i * 8f, w - 14f - (i % 2) * 7f, 9f + i * 8f, INK, 1.1f) }
        else if (k.kind != KeyKind.ENTER) g.stroke("M${w - 9} 4.6 H${w - 4.6f} V10", a(Color.WHITE, 0.95f), 1.6f)
        if (k.kind == KeyKind.FUNCTION) { g.line(w - 9f, h - 5f, w - 5f, h - 10f, a(INK, 0.6f), 1f); g.line(w - 5.5f, h - 4.5f, w - 4f, h - 6.5f, a(INK, 0.6f), 1f) }
    }

    // ---------------- moon rock ----------------

    private fun crater(x: Float, y: Float, r: Float, col: Int) {
        g.oval(x, y, r, r * 0.8f, a(dark(col, 0.35f), 0.8f)); g.arc(x, y, r, r * 0.8f, 20f, 140f, a(lite(col, 0.45f), 0.8f), 0.8f); g.arc(x, y, r * 0.96f, r * 0.76f, 190f, 160f, a(dark(col, 0.55f), 0.6f), 0.7f)
    }
    private fun moon(col: Int, k: KeyRole, v: Int) {
        g.c.drawRect(0f, 0f, w, h, g.down(0f, h, lite(col, 0.10f), col, dark(col, 0.2f))); g.p.shader = null
        when (k.kind) {
            KeyKind.SPACE -> { // a rocket that flies to the left
                val body = lite(col, 0.05f); g.box(0f, 0f, w, h, body)
                for (x in listOf(w * 0.25f, w * 0.75f)) { g.line(x, 0f, x, h, a(Color.BLACK, 0.3f), 1f); for (i in 0..4) g.dot(x + 3f, 5f + i * (h - 10f) / 4, 0.8f, a(Color.WHITE, 0.4f)) }
                for (i in 0..1) { val x = 13f + i * 14f; g.dot(x, h / 2, 5.4f, a(Color.WHITE, 0.55f)); g.dot(x, h / 2, 4.2f, if (i == 0) 0xFF6BE3FF.toInt() else 0xFF2E5B8C.toInt()); g.arc(x, h / 2, 2.6f, 2.6f, 190f, 80f, Color.WHITE, 0.9f) }
                g.shape("M$w 0 L$w $h L${w - 20} $h Q${w - 9} ${h / 2} ${w - 20} 0 Z", t.accent); g.shape("M$w 6 L$w ${h - 6} Q${w - 7} ${h * 0.75f} ${w - 14} ${h / 2} Q${w - 7} ${h * 0.25f} $w 6 Z", 0xFFFFE28A.toInt())
                g.box(0f, 0f, w, 2.4f, a(Color.WHITE, 0.14f)); return
            }
            KeyKind.ENTER -> { // a banded planet
                g.c.drawRect(0f, 0f, w, h, g.down(0f, h, t.accent, t.accent2)); g.p.shader = null
                for (i in 0..4) g.stroke("M0 ${6 + i * 9} q${w * 0.25f} ${3 - i % 2 * 5} ${w * 0.5f} 0 t${w * 0.5f} 0", a(if (i % 2 == 0) Color.WHITE else dark(t.accent2, 0.3f), 0.13f), 3f)
                g.at(w / 2, h / 2, turn = -16f) { arc(0f, 0f, w * 0.56f, 9f, 14f, 38f, a(lite(t.accent, 0.6f), 0.85f), 2f); arc(0f, 0f, w * 0.56f, 9f, 128f, 38f, a(lite(t.accent, 0.6f), 0.85f), 2f) }
                g.oval(w * 0.76f, h * 0.2f, 5f, 3f, a(Color.WHITE, 0.25f)); return
            }
            else -> {}
        }
        when (v) {
            0 -> { crater(w - 6f, h - 7f, 6f, col); crater(w - 4f, h * 0.3f, 2.6f, col); crater(5f, h - 4f, 2.2f, col) }
            1 -> { crater(5f, h - 6f, 5f, col); crater(w - 5f, 6f, 4f, col); crater(w - 13f, h - 2f, 2.4f, col) }
            2 -> { crater(w - 5f, h * 0.55f, 3.6f, col); crater(w - 12f, h - 3f, 4f, col); crater(2f, h * 0.62f, 3f, col) }
            3 -> { crater(w - 9f, 4f, 4.6f, col); crater(6f, h - 4f, 3.6f, col); crater(w - 4f, h - 10f, 2.6f, col) }
            else -> { crater(w * 0.5f, h - 1f, 6f, col); crater(w - 4f, h * 0.36f, 3f, col); crater(2f, h - 13f, 2.4f, col) }
        }
        if (k.kind == KeyKind.FUNCTION) g.stroke("M${w - 12} ${h - 5} h7", a(Color.WHITE, 0.25f), 1f)
        val r = rnd(k, v); for (i in 0..9) { val x = r.nextFloat() * w; val y = r.nextFloat() * h; if (x < w * 0.2f || x > w * 0.8f || y > h * 0.82f) g.dot(x, y, 0.7f, a(if (i % 2 == 0) Color.WHITE else Color.BLACK, 0.2f)) }
    }

    // ---------------- soap bubbles ----------------

    private fun bubble(k: KeyRole) {
        val base = when (k.kind) { KeyKind.ENTER -> t.accent; KeyKind.FUNCTION -> t.fnKey; else -> t.key }
        if (k.kind == KeyKind.ENTER) { g.fill(Color.BLACK); g.p.shader = android.graphics.LinearGradient(0f, 0f, w, h, t.accent, t.accent2, android.graphics.Shader.TileMode.CLAMP); g.c.drawRect(0f, 0f, w, h, g.p); g.p.shader = null }
        else g.box(0f, 0f, w, h, if (down) mix(base, t.keyPressed, 0.8f) else base)
        val white = Color.WHITE
        g.c.drawRect(0f, 0f, w, h, g.down(0f, h, a(white, 0.16f), a(white, 0f), a(white, 0f), a(white, 0.10f))); g.p.shader = null
        g.arc(w / 2, h / 2, w / 2 - 3f, h / 2 - 3f, 30f, 62f, a(0xFFBDF5FF.toInt(), 0.5f), 1.6f) // light from below
        g.stroke("M${w - 12f} 3.6 Q${w - 5f} 4 ${w - 4.4f} 11", a(white, 0.95f), 2f); g.dot(w - 4.4f, 15f, 1.1f, a(white, 0.9f))
        if (k.kind == KeyKind.SPACE) for ((x, y, r) in listOf(Triple(14f, h - 13f, 5f), Triple(25f, 14f, 3f), Triple(w - 26f, h - 12f, 4f), Triple(w - 38f, 13f, 2.2f))) { g.ring(x, y, r, r, a(white, 0.55f), 0.9f); g.arc(x, y, r * 0.6f, r * 0.6f, 200f, 70f, white, 0.9f) }
        else if (k.col % 3 == 0) { g.ring(6f, h - 7f, 2.6f, 2.6f, a(white, 0.55f), 0.8f); g.ring(11.5f, h - 4.6f, 1.4f, 1.4f, a(white, 0.5f), 0.7f) }
    }

    // ---------------- castle stone ----------------

    private fun stone(col: Int, k: KeyRole, v: Int) {
        val r = rnd(k, v); val lo = dark(col, 0.3f); val hi = lite(col, 0.22f)
        if (k.kind == KeyKind.SPACE) { // the drawbridge
            g.box(0f, 0f, w, h, col); val n = 5; val ph = h / n
            for (i in 0 until n) { g.box(0f, i * ph, w, (i + 1) * ph, if (i % 2 == 0) col else dark(col, 0.08f)); g.line(0f, (i + 1) * ph, w, (i + 1) * ph, dark(col, 0.45f), 1f); g.line(0f, i * ph + 1.2f, w, i * ph + 1.2f, a(Color.WHITE, 0.08f), 0.8f)
                for (q in 0..2) { val x = r.nextFloat() * w; if (x < w * 0.3f || x > w * 0.7f) g.stroke("M$x ${i * ph + ph * 0.55f} q6 -1.6 13 0", a(Color.BLACK, 0.22f), 0.7f) } }
            for (x in listOf(17f, w - 17f)) { g.box(x - 4f, 0f, x + 4f, h, 0xFF3A3F4C.toInt()); g.box(x - 4f, 0f, x - 2.8f, h, 0x40FFFFFF); for (i in 0 until n) { g.dot(x, (i + 0.5f) * ph, 1.7f, 0xFF8D95A8.toInt()); g.dot(x - 0.5f, (i + 0.5f) * ph - 0.5f, 0.6f, Color.WHITE) } }
            return
        }
        if (k.kind == KeyKind.ENTER) { // embers behind the grate
            g.c.drawRect(0f, 0f, w, h, g.down(0f, h, t.accent, t.accent2)); g.p.shader = null
            g.shape("M0 $h L0 ${h * 0.62f} Q4 ${h * 0.72f} 5 ${h * 0.82f} Q9 ${h * 0.7f} 8 ${h * 0.6f} Q15 ${h * 0.76f} 14 ${h * 0.9f} Q${w * 0.5f} ${h * 0.82f} ${w * 0.52f} ${h * 0.86f} Q${w - 14} ${h * 0.92f} ${w - 13} ${h * 0.7f} Q${w - 8} ${h * 0.84f} ${w - 7} ${h * 0.86f} Q${w - 4} ${h * 0.7f} $w ${h * 0.56f} V$h Z", a(0xFFFFE27A.toInt(), 0.75f))
            g.box(0f, 0f, w, 2f, a(Color.WHITE, 0.4f)); return
        }
        g.c.drawRect(0f, 0f, w, h, g.down(0f, h, lite(col, 0.07f), col, dark(col, 0.14f))); g.p.shader = null
        for (i in 0 until (w * h / 38).toInt()) { val x = r.nextFloat() * w; val y = r.nextFloat() * h; val mid = x > w * 0.18f && x < w * 0.82f && y > h * 0.22f && y < h * 0.82f; g.dot(x, y, 0.4f + r.nextFloat() * 0.6f, a(if (r.nextBoolean()) lo else hi, if (mid) 0.16f else 0.5f)) }
        g.box(0f, 0f, w, 1.6f, a(hi, 0.9f)); g.box(0f, 0f, 1.3f, h, a(hi, 0.35f)); g.box(w - 1.8f, 0f, w, h, a(lo, 0.6f)); g.box(0f, h - 2f, w, h, a(lo, 0.9f))
        if (k.kind == KeyKind.FUNCTION) { for (x in listOf(4.4f, w - 4.4f)) for (y in listOf(4.6f, h - 5f)) { g.dot(x, y, 2f, dark(col, 0.45f)); g.dot(x - 0.4f, y - 0.5f, 1.2f, lite(col, 0.4f)) }; return }
        val crack = a(dark(col, 0.6f), 0.85f)
        when (v) {
            0 -> g.stroke("M$w ${h * 0.24f} l-4 3 l1 4 l-4 3", crack, 0.9f)
            1 -> moss(0f, 13f, r)
            2 -> { g.stroke("M${w * 0.7f} $h l1 -5 l4 -2 l1 -5", crack, 0.9f); g.stroke("M${w * 0.7f + 5} ${h - 7} l4 1", crack, 0.7f) }
            3 -> { moss(w - 15f, w, r); g.stroke("M0 ${h * 0.6f} l3 2 l0 4", crack, 0.8f) }
            else -> { g.stroke("M${w - 8} 0 l-1 4 l3 3 l-1 3", crack, 0.9f); g.stroke("M3 $h l1 -4 l3 -2", crack, 0.8f) }
        }
    }
    /** Moss along the bottom edge from [x0] to [x1]. */
    private fun moss(x0: Float, x1: Float, r: Random) { for (i in 0..13) { val x = x0 + r.nextFloat() * (x1 - x0); g.dot(x, h - r.nextFloat() * 4.6f, 1.2f + r.nextFloat() * 1.3f, if (i % 3 == 0) lite(t.keyTrim, 0.25f) else if (i % 3 == 1) t.keyTrim else dark(t.keyTrim, 0.25f)) } }

    // ---------------- candy ----------------

    private fun candy(col: Int, k: KeyRole, v: Int) {
        val rich = Tint.shift(col, 0f, 1.35f, 0.97f)
        g.c.drawRect(0f, 0f, w, h, g.down(0f, h, lite(col, 0.32f), col, rich)); g.p.shader = null
        if (k.kind == KeyKind.SPACE) { // a stick of rock, wrapped at both ends
            for (e in 0..1) g.at(if (e == 0) 0f else w, 0f, flip = e == 1) { for (i in 0..3) { val x = i * 9f - 8f; shape("M$x 0 h4.8 l9 ${this@KeyMaterials.h} h-4.8 Z", t.accent) }; box(33f, 0f, 34.4f, this@KeyMaterials.h, a(t.accent, 0.35f)) }
        }
        if (k.kind == KeyKind.ENTER) { g.c.drawRect(0f, 0f, w, h, g.down(0f, h, lite(t.accent, 0.1f), t.accent, t.accent2)); g.p.shader = null }
        if (k.kind == KeyKind.CHAR) when (v) {
            0 -> for (i in 0..6) sprinkle(floatArrayOf(4f, 10f, 17f, 24f, 31f, w - 3f, w - 4f)[i], floatArrayOf(h - 9f, h - 3.4f, h - 5.6f, h - 3f, h - 6.4f, h - 14f, 14f)[i], i)
            1 -> { g.c.save(); for (i in 0..5) g.line(-4f + i * 9f, h + 2f, 5f + i * 9f, h - 7f, a(Color.WHITE, 0.6f), 2.4f); g.c.restore() }
            2 -> { g.dot(w - 5f, h - 6f, 4f, a(Color.WHITE, 0.55f)); g.dot(6f, h - 4f, 2.8f, a(Color.WHITE, 0.55f)); g.dot(w - 3f, h * 0.45f, 2f, a(Color.WHITE, 0.5f)) }
            3 -> drip(0xFFFFFDF8.toInt())
            4 -> g.at(w - 5f, h - 6f) { for (i in 0..2) arc(0f, 0f, 2.4f + i * 2.6f, 2.4f + i * 2.6f, i * 70f, 250f, a(Color.WHITE, 0.6f), 1.3f) }
            else -> for (i in 0..5) g.c.drawPath(g.star(floatArrayOf(5f, 13f, 22f, w - 5f, w - 3f, 3f)[i], floatArrayOf(h - 5f, h - 3f, h - 4.4f, h - 6f, h * 0.45f, h * 0.55f)[i], 2.4f, 1f, 5), g.fill(a(Color.WHITE, 0.75f)))
        }
        // gloss
        val gl = min(13f, h * 0.24f); g.r.set(3f, 1.8f, w - 3f, gl); g.c.drawRoundRect(g.r, 7f, 7f, g.down(1.8f, gl, a(Color.WHITE, 0.72f), a(Color.WHITE, 0.10f))); g.p.shader = null
        g.oval(w / 2, h - 2f, w * 0.38f, 2f, a(Color.WHITE, 0.28f)); g.oval(w - 7.4f, 6.2f, 2.8f, 1.7f, a(Color.WHITE, 0.95f))
    }
    private fun sprinkle(x: Float, y: Float, i: Int) = g.at(x, y, turn = i * 47f) { line(-1.6f, 0f, 1.6f, 0f, intArrayOf(0xFF27B8C4.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF8A2B.toInt(), 0xFF8A5BE0.toInt())[i % 4], 1.7f) }
    /** Icing that runs down from the top right. */
    private fun drip(c: Int) = g.shape("M${w * 0.42f} 0 H$w V${h * 0.36f} q-2.4 4 -5 0 V9 q-2 -2.4 -3.6 0 v3 q-2 3 -4 0 V6 q-3 -3 -${w * 0.58f - 12.6f} -6 Z", a(c, 0.9f))

    // ---------------- metal ----------------

    private fun rivet(x: Float, y: Float, col: Int) { g.dot(x, y + 0.4f, 2.1f, dark(col, 0.5f)); g.dot(x, y, 1.7f, lite(col, 0.22f)); g.dot(x - 0.5f, y - 0.5f, 0.6f, a(Color.WHITE, 0.85f)) }
    private fun metal(col: Int, k: KeyRole, v: Int) {
        val r = rnd(k, v)
        if (k.kind == KeyKind.FUNCTION || k.kind == KeyKind.SPACE) { // a small screen in a frame
            val frame = lite(Tint.solid(t.key), 0.1f); g.c.drawRect(0f, 0f, w, h, g.down(0f, h, lite(frame, 0.2f), frame, dark(frame, 0.3f))); g.p.shader = null
            val s = if (k.kind == KeyKind.SPACE) Tint.solid(t.key).let { safe(dark(it, 0.45f), t.hint, 4f) } else col
            g.box(3f, 3f, w - 3f, h - 3.4f, dark(s, 0.5f), 3.4f); g.box(4f, 4f, w - 4f, h - 4.4f, s, 2.6f)
            var y = 6f; while (y < h - 5f) { g.line(4.4f, y, w - 4.4f, y, a(Color.BLACK, 0.13f), 0.7f); y += 2.6f }
            if (k.kind == KeyKind.SPACE) for (e in 0..1) for (i in 0..5) { val bh = floatArrayOf(6f, 13f, 20f, 11f, 17f, 7f)[(i + e * 2) % 6]; val x = if (e == 0) 9f + i * 5f else w - 12f - i * 5f; g.box(x, h / 2 - bh / 2, x + 3f, h / 2 + bh / 2, a(t.keyTrim, if (i > 3) 0.35f else 0.85f), 1f) }
            else g.stroke("M7 ${h - 8} h4", a(t.keyTrim, 0.9f), 1.4f)
            g.shape("M${w - 5} 4.6 h-9 l-5 9 h3 z", a(Color.WHITE, 0.07f)); if (down) g.box(4f, 4f, w - 4f, h - 4.4f, a(t.keyTrim, 0.14f), 2.6f)
            return
        }
        if (k.kind == KeyKind.ENTER) {
            g.box(0f, 0f, w, h, 0xFF22252C.toInt()); for (i in -2..9) g.shape("M${i * 10f} 0 h5 l-6 $h h-5 Z", 0xFFFFC533.toInt())
            g.box(4.4f, 4.4f, w - 4.4f, h - 4.8f, dark(t.accent, 0.4f), 6f); g.r.set(5.2f, 4.8f, w - 5.2f, h - 6.4f); g.c.drawRoundRect(g.r, 5.4f, 5.4f, g.down(5f, h - 6f, lite(t.accent, 0.07f), t.accent, t.accent2)); g.p.shader = null
            g.oval(w / 2, min(7.4f, h * 0.18f), w * 0.3f, min(1.4f, h * 0.03f), a(Color.WHITE, 0.4f)); return
        }
        g.c.drawRect(0f, 0f, w, h, g.down(0f, h, lite(col, 0.12f), col, lite(col, 0.02f), dark(col, 0.18f))); g.p.shader = null
        for (i in 0 until (h * 1.3f).toInt()) { val y = r.nextFloat() * h; val x = r.nextFloat() * w; g.c.drawLine(x, y, min(w, x + 4f + r.nextFloat() * 14f), y, g.pen(a(if (r.nextBoolean()) Color.WHITE else Color.BLACK, 0.055f), 0.5f)) } // brushed
        rivet(w - 4.6f, 4.8f, col); rivet(4.6f, h - 5f, col); if (v != 1) rivet(w - 4.6f, h - 5f, col)
        when (v) {
            1 -> { g.dot(w - 6f, h - 6f, 2.8f, dark(col, 0.6f)); g.dot(w - 6f, h - 6f, 2f, if (down) 0xFFFFFFFF.toInt() else t.keyTrim); g.glow(w - 6f, h - 6f, 6f, t.keyTrim, 0.5f) }
            2 -> for (i in 0..2) g.line(w * 0.34f, h - 7.4f + i * 2.2f, w * 0.66f, h - 7.4f + i * 2.2f, a(Color.BLACK, 0.45f), 0.9f)
            3 -> { g.line(0f, h * 0.24f, 4f, h * 0.3f, a(Color.BLACK, 0.4f), 0.8f); g.stroke("M${w * 0.34f} ${h - 3.4f} h${w * 0.32f}", a(0xFFFF8A3D.toInt(), 0.8f), 1.4f) }
            4 -> g.at(w * 0.5f, h - 5.4f) { box(-5f, -1.6f, 5f, 1.6f, a(Color.BLACK, 0.45f), 1.6f); box(-4.2f, -0.9f, 0.6f, 0.9f, t.keyTrim, 0.9f) }
        }
    }

    // ---------------- eggs ----------------

    private fun egg(col: Int, k: KeyRole, v: Int) {
        val r = rnd(k, v)
        g.c.drawRect(0f, 0f, w, h, g.down(0f, h, lite(col, 0.28f), col, dark(col, 0.12f))); g.p.shader = null
        when (k.kind) {
            KeyKind.SPACE -> { for (e in 0..1) g.at(if (e == 0) 0f else w, h / 2, flip = e == 1) { // a big bone lies on it
                    box(14f, -6.5f, 40f, 6.5f, 0xFFFFFAEC.toInt()); dot(13f, -7.6f, 7.6f, 0xFFFFFAEC.toInt()); dot(13f, 7.6f, 7.6f, 0xFFFFFAEC.toInt()); stroke("M40 -6.5 H20 A7.6 7.6 0 1 0 8 0 A7.6 7.6 0 1 0 20 6.5 H40", a(dark(col, 0.45f), 0.6f), 0.9f); stroke("M40 -6.5 q-3 3 0 6.5 q3 3 0 6.5", a(dark(col, 0.45f), 0.6f), 0.9f) }; return }
            KeyKind.ENTER -> { g.c.drawRect(0f, 0f, w, h, g.down(0f, h, t.accent, t.accent2)); g.p.shader = null
                g.shape("M0 $h L0 ${h * 0.86f} L${w * 0.2f} ${h * 0.8f} L${w * 0.32f} $h Z M$w $h V${h * 0.8f} L${w * 0.84f} ${h * 0.86f} L${w * 0.7f} $h Z", dark(t.accent2, 0.45f)); g.shape("M0 0 H$w V3 q-4 5 -7 0 q-4 4 -8 0 q-3 7 -6 0 H0 Z", a(0xFFFFF0A8.toInt(), 0.7f)); return }
            KeyKind.FUNCTION -> { g.at(w - 9f, h - 9f, 0.9f, 20f) { foot(a(dark(col, 0.4f), 0.55f)) }; if (w > 45) g.at(9f, h - 6f, 0.6f, -14f) { foot(a(dark(col, 0.4f), 0.4f)) }; return }
            else -> {}
        }
        val spot = if (v % 2 == 0) mix(col, t.keyTrim, 0.6f) else dark(col, 0.24f)
        for (i in 0..15) { val x = r.nextFloat() * w; val y = r.nextFloat() * h; if (x < w * 0.17f && y > h * 0.34f || x > w * 0.83f || y > h * 0.83f) g.oval(x, y, 0.9f + r.nextFloat() * 1.8f, 0.8f + r.nextFloat() * 1.3f, a(spot, 0.75f)) }
        val shell = a(dark(col, 0.55f), 0.9f)
        when (v) {
            1 -> g.stroke("M$w ${h * 0.3f} l-5 2 l1 -5 l-5 -1 l1 -4 l-4 -2", shell, 1f)
            3 -> { // someone is about to come out
                val y = max(h - 6.8f, h * 0.86f); g.shape("M4 $h L5 ${y + 2} l4 -3.4 l3 3 l4 -3.6 l4 3.4 l3.6 -3 l4 3.6 L${w - 4} $h Z", 0xFF2B2A33.toInt()); g.stroke("M4 ${h - 1} L5 ${y + 2} l4 -3.4 l3 3 l4 -3.6 l4 3.4 l3.6 -3 l4 3.6", shell, 0.8f)
                if (down) { g.stroke("M${w / 2 - 6} ${h - 4} q2 -2.4 4 0 M${w / 2 + 2} ${h - 4} q2 -2.4 4 0", Color.WHITE, 1.1f) } else for (x in listOf(w / 2 - 4f, w / 2 + 4f)) { g.dot(x, h - 3.8f, 2.5f, Color.WHITE); g.dot(x + 0.5f, h - 3.5f, 1.3f, INK) }
            }
            5 -> { g.at(w - 3f, h - 1f, turn = -35f) { shape("M0 0 Q-3 -11 -14 -10 Q-11 -2 0 0 Z", t.keyTrim); line(0f, 0f, -10f, -7f, dark(t.keyTrim, 0.25f), 0.8f) } }
        }
    }
    /** A three-toed footprint. */
    private fun Pen.foot(c: Int) { oval(0f, 2f, 3f, 3.4f, c); for (i in -1..1) at(i * 3.2f, -3f, turn = i * 22f) { oval(0f, -1f, 1.5f, 3.2f, c) } }

    // ---------------- wood ----------------

    private fun wood(col: Int, k: KeyRole, v: Int) {
        val r = rnd(k, v); val bark = dark(col, 0.32f)
        if (k.kind == KeyKind.ENTER) { // the cap of a mushroom
            g.c.drawRect(0f, 0f, w, h, g.down(0f, h, lite(t.accent, 0.08f), t.accent, t.accent2)); g.p.shader = null
            for ((x, y, q) in listOf(Triple(5f, 7f, 4.4f), Triple(w - 8f, 5f, 5f), Triple(w - 3f, h * 0.55f, 3.6f), Triple(w * 0.45f, 1f, 3f), Triple(3f, h * 0.62f, 3f), Triple(w - 13f, h - 2f, 4f), Triple(15f, h - 1f, 3.4f))) g.oval(x, y, q, q * 0.8f, a(0xFFFFF6E0.toInt(), 0.9f))
            return
        }
        g.c.drawRect(0f, 0f, w, h, g.across(0f, w, bark, col, lite(col, 0.05f), col, bark)); g.p.shader = null
        for (i in 0 until (w / 3.4f).toInt()) { // grain
            val x = 1.5f + i * 3.4f + r.nextFloat(); val mid = x > w * 0.2f && x < w * 0.8f
            g.stroke("M$x 0 q${r.nextFloat() * 2 - 1} ${h * 0.25f} 0 ${h * 0.5f} t0 ${h * 0.5f}", a(if (i % 3 == 0) lite(col, 0.3f) else Color.BLACK, if (mid) 0.10f else 0.34f), 0.9f)
        }
        if (k.kind == KeyKind.SPACE) { for (e in 0..1) g.at(if (e == 0) 12f else w - 12f, h / 2) { val hh = this@KeyMaterials.h; oval(0f, 0f, 9f, hh * 0.47f, bark); for (i in 4 downTo 1) oval(0f, 0f, i * 2f, hh * 0.11f * i, if (i % 2 == 0) lite(col, 0.34f) else lite(col, 0.18f)) }; return }
        val m = t.keyTrim
        if (k.kind == KeyKind.CHAR || k.kind == KeyKind.FUNCTION) { // moss on top, thin over the small sign
            g.path.rewind(); g.path.moveTo(0f, 0f); g.path.lineTo(w, 0f); var x = w; var i = 0
            while (x > 0f) { val nx = max(0f, x - 5f - r.nextFloat() * 3); val d = ((if (x > w * 0.55f) 4.6f else 2.2f) + r.nextFloat() * 2f) * min(1f, h / 48f); if (i == 0) g.path.lineTo(w, d); g.path.quadTo((x + nx) / 2, d + 2.6f, nx, d * 0.7f); x = nx; i++ }
            g.path.close(); g.c.drawPath(g.path, g.fill(m)); g.box(0f, 0f, w, 1.1f, a(Color.WHITE, 0.25f))
        }
        when (v) {
            0 -> { mushroom(w - 8f, h - 1f, 1f, t.accent2); mushroom(w - 3f, h, 0.65f, t.accent2) }
            1 -> { g.oval(5f, h * 0.72f, 2.6f, 4.4f, dark(col, 0.55f)); g.ring(5f, h * 0.72f, 3.6f, 5.6f, a(lite(col, 0.3f), 0.5f), 0.8f) }
            2 -> { mushroom(6f, h - 0.6f, 0.9f, t.accent); g.dot(w - 4f, h - 7f, 1f, lite(t.accent, 0.4f)) }
            3 -> { val dark = !down; for (e in listOf(w - 11f, w - 5f)) { g.oval(e, h - 6f, 2.2f, 2.8f, dark(col, 0.7f)); if (dark) { g.dot(e, h - 5.6f, 1.2f, 0xFFFFF2A0.toInt()) } } } // someone lives inside
            else -> g.at(4f, h - 2f, turn = 30f) { for (i in 0..2) at(0f, 0f, turn = i * 34f - 20f) { shape("M0 0 Q-2.6 -6 0 -11 Q2.6 -6 0 0 Z", if (i == 1) m else dark(m, 0.2f)) } }
        }
    }
    private fun mushroom(x: Float, y: Float, s: Float, cap: Int) = g.at(x, y, s * min(1f, h / 58f)) { glow(0f, -7f, 11f, cap, 0.55f); shape("M-1.5 0 L-1 -6 H1 L1.5 0 Z", 0xFFFFF1DC.toInt()); shape("M-5.4 -5 Q-5 -11 0 -11.4 Q5 -11 5.4 -5 Q0 -3.6 -5.4 -5 Z", cap); dot(-2f, -8f, 0.9f, a(Color.WHITE, 0.8f)); dot(1.8f, -6.8f, 0.7f, a(Color.WHITE, 0.8f)) }

    // ---------------- spell books ----------------

    private fun book(col: Int, k: KeyRole, v: Int) {
        val gold = t.keyTrim
        if (k.kind == KeyKind.ENTER) { // a glowing potion
            g.c.drawRect(0f, 0f, w, h, g.down(0f, h, lite(t.accent, 0.1f), t.accent, t.accent2)); g.p.shader = null
            g.stroke("M0 7 q${w * 0.25f} -4 ${w * 0.5f} 0 t${w * 0.5f} 0", a(Color.WHITE, 0.6f), 1.4f)
            for ((x, y, r) in listOf(Triple(6f, h - 8f, 2.4f), Triple(w - 7f, h - 12f, 3f), Triple(w - 12f, h - 5f, 1.6f), Triple(12f, h - 4f, 1.4f), Triple(w - 5f, 14f, 1.4f))) { g.ring(x, y, r, r, a(Color.WHITE, 0.75f), 0.9f) }
            return
        }
        g.c.drawRect(0f, 0f, w, h, g.across(0f, w, lite(col, 0.05f), col, dark(col, 0.10f))); g.p.shader = null
        val r = rnd(k, v); for (i in 0..20) g.dot(r.nextFloat() * w, r.nextFloat() * h, 0.5f, a(if (i % 2 == 0) Color.BLACK else Color.WHITE, 0.08f))
        val line = a(gold, 0.85f)
        // Hebrew books open from the other side: the spine is on the right.
        g.box(w - 5f, 0f, w, h, dark(col, 0.3f)); for (y in listOf(h * 0.24f, h * 0.76f)) g.box(w - 5f, y - 1f, w, y + 1f, line); g.line(w - 6f, 0f, w - 6f, h, a(Color.BLACK, 0.35f), 0.8f); g.line(w - 7f, 0f, w - 7f, h, a(Color.WHITE, 0.12f), 0.6f)
        g.shape("M0 $h V${h - 8} L8 $h Z", line); g.shape("M0 0 H6 L0 6 Z", a(gold, 0.8f)); g.dot(2.6f, h - 2.6f, 0.8f, dark(gold, 0.4f))
        if (k.kind == KeyKind.SPACE) { g.r.set(9f, 5f, w - 12f, h - 5f); g.c.drawRoundRect(g.r, 3f, 3f, g.pen(a(gold, 0.6f), 0.9f)); for (x in listOf(22f, w - 26f)) { g.c.drawPath(g.star(x, h / 2, 6.4f, 2.6f, 5), g.fill(line)); g.ring(x, h / 2, 9f, 9f, a(gold, 0.55f), 0.8f) }; return }
        if (k.kind == KeyKind.FUNCTION) { g.r.set(4f, 4f, w - 9f, h - 4f); g.c.drawRoundRect(g.r, 3f, 3f, g.pen(a(gold, 0.35f), 0.8f)); return }
        when (v) {
            0 -> g.c.drawPath(g.star(w - 14f, h - 6f, 3.4f, 1.3f, 5), g.fill(line))
            1 -> { g.shape("M${w - 18} $h v-7 l2.4 2 l2.4 -2 v7 Z", t.accent) } // a ribbon between the pages
            2 -> { g.dot(w - 14f, h - 6f, 3.4f, line); g.dot(w - 12.6f, h - 6.8f, 3f, dark(col, 0.06f)) }
            3 -> { g.oval(w - 15f, h - 5.6f, 4.6f, 2.7f, line); if (down) g.line(w - 19f, h - 5.6f, w - 11f, h - 5.6f, INK, 1f) else { g.dot(w - 15f, h - 5.6f, 2f, INK); g.dot(w - 15.6f, h - 6.2f, 0.6f, Color.WHITE) } } // it looks back
            else -> { g.line(w * 0.3f, h - 4.6f, w * 0.62f, h - 4.6f, line, 1f); g.dot(w * 0.46f, h - 4.6f, 1.7f, line) }
        }
    }

    // ---------------- ink on paper ----------------

    private fun ink(col: Int, k: KeyRole, v: Int) {
        val r = rnd(k, v); val black = Tint.solid(t.label)
        g.box(0f, 0f, w, h, col)
        for (i in 0..14) g.stroke("M${r.nextFloat() * w} ${r.nextFloat() * h} l${2 + r.nextFloat() * 4} ${r.nextFloat() - 0.5f}", a(black, 0.05f), 0.6f) // fibers
        if (k.kind == KeyKind.ENTER) { // the rising sun
            g.c.drawRect(0f, 0f, w, h, g.down(0f, h, t.accent, t.accent2)); g.p.shader = null
            for (i in 0..5) g.stroke("M${2 + i * 1.5f} ${h - 3 - i * 1.7f} q${w * 0.4f} ${3 - i} ${w - 6 - i * 3f} ${-i * 0.4f}", a(Color.WHITE, 0.07f), 1f)
            return
        }
        if (k.kind == KeyKind.SPACE) { // one long stroke of a dry brush
            for (i in 0..15) { val y = h * 0.2f + i * h * 0.04f; val l = 10f + r.nextFloat() * 16f; val e = w - 8f - r.nextFloat() * 26f; g.line(l, y, e, y + r.nextFloat() - 0.5f, a(black, 0.055f), 1.9f) }
            g.stroke("M8 ${h * 0.86f} q${w * 0.4f} ${-min(5f, h * 0.05f)} ${w - 18} -1", a(black, 0.5f), 1.6f)
        }
        // A frame of one quick stroke: thick where the brush landed, thin where it left.
        val e = 2.2f; val b = black
        for (i in 0..3) { val d = i * 0.35f
            g.stroke("M${w - e - d} ${6f + i} Q${w - e + 0.5f} ${h * 0.5f} ${w - e - d} ${h - 6f} Q${w - 3} ${h - e} ${w - 9} ${h - e - d}", a(b, 0.75f), 1.5f - i * 0.25f)
            g.stroke("M${w - 9} ${h - e - d} Q${w * 0.4f} ${h - 1.4f} 6 ${h - e - d}", a(b, 0.62f), 1.7f - i * 0.3f)
        }
        g.stroke("M6 ${h - e} Q${e} ${h - e} $e ${h - 8} Q1.6 ${h * 0.45f} $e 8", a(b, 0.5f), 1.1f); g.stroke("M7 $e Q${w * 0.5f} 1.5 ${w - 8} $e", a(b, 0.38f), 0.8f)
        if (k.kind != KeyKind.CHAR) return
        when (v) {
            0 -> g.at(w - 4f, h - 4f, 1f, -8f) { for ((x, y, d) in listOf(Triple(0f, 0f, -70f), Triple(-2f, -1f, -40f), Triple(-1f, -5f, -100f))) at(x, y, turn = d) { shape("M0 0 Q5 -2.4 11 0 Q5 1.8 0 0 Z", a(b, 0.55f)) } } // bamboo
            2 -> { g.at(w - 7f, h - 7f) { for (i in 0..4) at(0f, 0f, turn = i * 72f) { oval(0f, -2.3f, 1.5f, 1.9f, a(t.accent, 0.6f)) }; dot(0f, 0f, 0.9f, dark(t.accent, 0.3f)) }; g.at(7f, h - 5f, 0.7f) { for (i in 0..4) at(0f, 0f, turn = i * 72f) { oval(0f, -2.3f, 1.5f, 1.9f, a(t.accent, 0.4f)) } } }
            3 -> { g.dot(6f, h - 6f, 1.6f, a(b, 0.5f)); g.dot(9f, h - 4.4f, 0.8f, a(b, 0.5f)); g.dot(4.6f, h - 9.6f, 0.6f, a(b, 0.5f)) }
            4 -> g.at(w - 7f, h - 7f, turn = if (down) 45f else 12f) { c.drawPath(star(0f, 0f, 5f, 1.7f, 4), fill(a(b, 0.72f))); dot(0f, 0f, 1f, col) } // a throwing star
        }
    }

    // ---------------- cats ----------------

    private fun cat(col: Int, k: KeyRole, v: Int) {
        g.c.drawRect(0f, 0f, w, h, g.down(0f, h, lite(col, 0.14f), col, dark(col, 0.06f))); g.p.shader = null
        val s = a(if (v == 3) 0xFFE58A3C.toInt() else dark(col, 0.36f), 0.72f)
        when {
            k.kind == KeyKind.SPACE -> for (i in 0..7) { val x = 16f + i * (w - 32f) / 7; if (x < w * 0.32f || x > w * 0.68f) { g.stroke("M$x 0 q3 5 0 11", s, 3f); g.stroke("M${x + 2} $h q3 -4 0 -9", s, 2.6f) } }
            k.kind != KeyKind.CHAR -> {}
            v == 0 || v == 4 -> { g.stroke("M${w * 0.62f} 1 v${min(6f, h * 0.14f)} M${w * 0.62f + 5} 0 v${min(4.6f, h * 0.11f)} M${w * 0.62f - 5} 0 v${min(3.6f, h * 0.09f)}", s, 2.1f); for (e in 0..1) g.at(if (e == 0) 0f else w, h * 0.5f, flip = e == 1) { stroke("M0 -4 l4.6 1 M0 1 l5.4 0", s, 2f) } }
            v == 2 -> { g.oval(w * 0.88f, h * 0.22f, 9f, 10f, a(0xFF3B3540.toInt(), 0.5f)); g.oval(1f, h * 0.9f, 8f, 7f, a(0xFFE58A3C.toInt(), 0.75f)) }
            v == 3 -> { g.oval(w * 0.92f, h * 0.9f, 8f, 9f, s); g.oval(w * 0.72f, 0f, 9f, 5f, s) }
        }
    }

    private fun catFace(col: Int, k: KeyRole, v: Int) {
        val lineC = a(INK, 0.7f); val inner = 0xFFFFA9B4.toInt()
        fun ear(x: Float, right: Boolean, s: Float = 1f) = g.at(x, 0f, s, flip = !right) { toon("M-6.6 3.4 Q-3 -2.6 3.4 -2.2 Q4.4 2 3.6 8 Z", col, a(INK, 0.45f), 0.8f); shape("M-3.6 2.4 Q-1 -1 2.2 -0.8 Q2.6 2 2.2 4.8 Z", inner) }
        fun paw(x: Float) { g.oval(x, h - 0.6f, 4.6f, 3.7f, lite(col, 0.45f)); g.arc(x, h - 0.6f, 4.6f, 3.7f, 180f, 180f, a(INK, 0.4f), 0.7f); g.line(x - 1.5f, h - 1.4f, x - 1.5f, h + 1f, a(INK, 0.4f), 0.7f); g.line(x + 1.5f, h - 1.4f, x + 1.5f, h + 1f, a(INK, 0.4f), 0.7f) }
        when (k.kind) {
            KeyKind.SPACE -> { // a long cat, asleep; it wakes up when pressed
                ear(w - 8f, true, 1.2f); ear(w - 38f, false, 1.2f); val y = h * 0.42f
                for (x in listOf(w - 31f, w - 15f)) if (down) { g.dot(x, y, 3f, INK); g.dot(x + 0.9f, y - 1f, 1f, Color.WHITE) } else g.stroke("M${x - 3} $y q3 2.8 6 0", INK, 1.3f)
                nose(w - 23f, y + 6f); g.stroke("M${w - 10} ${y + 6} l7 -1.4 M${w - 10} ${y + 8} l7 1", lineC, 0.8f); paw(w - 44f); paw(w - 56f); paw(20f); paw(32f)
                g.stroke("M4 ${h * 0.62f} q8 6 12 -3 q3 -8 9 -5", dark(col, 0.18f), 4.4f); return
            }
            KeyKind.ENTER -> { g.at(w - 9f, h - 8f, 1f) { ring(0f, 0f, 5.4f, 5.4f, a(Color.WHITE, 0.5f), 1f); arc(0f, 0f, 3.4f, 5f, 20f, 200f, a(Color.WHITE, 0.55f), 0.9f); arc(0f, 0f, 5f, 2.6f, 200f, 200f, a(Color.WHITE, 0.55f), 0.9f); stroke("M-4 3.8 q-5 4 -10 2 t-9 1", a(Color.WHITE, 0.6f), 1f) }; ear(w - 4f, true, 1.1f); ear(4f, false, 1.1f); return }
            KeyKind.FUNCTION -> { ear(w - 4f, true); ear(4f, false); for ((x, y) in listOf(w - 8f to h - 7f)) { g.oval(x, y + 1f, 2.6f, 2.1f, a(INK, 0.35f)); for (i in -1..1) g.dot(x + i * 2.4f, y - 2.2f + kotlin.math.abs(i) * 0.8f, 1.1f, a(INK, 0.35f)) }; return }
            else -> {}
        }
        ear(w - 4f, true); ear(2.6f, false, 0.82f)
        g.stroke("M0.6 ${h * 0.72f} l5 1 M0.6 ${h * 0.79f} l5 0 M${w - 0.6f} ${h * 0.72f} l-5 1 M${w - 0.6f} ${h * 0.79f} l-5 0", a(INK, 0.55f), 0.7f)
        nose(w / 2, low(8.4f), min(1f, h * 0.17f / 6f))
        if (v % 2 == 0) { paw(6f); paw(w - 6f) }
    }
    private fun nose(x: Float, y: Float, s: Float = 1f) = g.at(x, y, s) {
        shape("M-1.9 0 h3.8 l-1.9 2 Z", 0xFFE8707E.toInt())
        if (down) oval(0f, 4.4f, 2.4f, 2.4f, 0xFFB03A4C.toInt()) else stroke("M0 2 q-0.6 2.4 -3 1.8 M0 2 q0.6 2.4 3 1.8", a(INK, 0.85f), 1f)
    }

    private val HEART = arrayOf(".##.##.", "#o#####", "#######", ".#####.", "..###..", "...#...")
}

private const val INK = 0xFF1B1626.toInt()
private const val MOUTH = 0xFF57182E.toInt()
private const val WOOD = 0xFF8A5530.toInt()
/** How far things may stand out of a key, in dp: half the gap between two keys. */
internal const val EDGE_X = 2.6f
internal const val EDGE_Y = 2f
