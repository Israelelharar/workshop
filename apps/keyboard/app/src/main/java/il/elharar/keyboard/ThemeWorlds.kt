package il.elharar.keyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import il.elharar.keyboard.Pen.Companion.a
import il.elharar.keyboard.Pen.Companion.dark
import il.elharar.keyboard.Pen.Companion.lite
import il.elharar.keyboard.Pen.Companion.mix
import java.util.Random
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The worlds: themes with their own characters and with keys made of something ([KeyMaterials]). All of it is original
 * and drawn in code. The keys are mostly solid, so a scene lives where they leave room: in the strip between the words,
 * in the gaps, and in the three half-key pockets at the ends of the Hebrew rows, where the characters live.
 */
internal object ThemeWorlds {
    private fun c(hex: Long) = hex.toInt()
    private fun l(vararg hex: Long) = hex.map { it.toInt() }

    val THEMES: List<KbTheme> = listOf(
        KbTheme("blocks", "עולם הקוביות", c(0xFF2A2C5E), c(0xFF1A1424), c(0xFF6E4430), c(0xFF9A6540), c(0xFF4B4663), c(0xFFFFFFFF), c(0xFFF3EFFF), c(0xFFF3E4C8),
            c(0xFFF2B33D), c(0xFF2B1700), c(0x90100818), accent2 = c(0xFFE8932F), art = "blocks", keyStyle = "block", keyTrim = c(0xFF1F8068)),
        KbTheme("monsters", "מפלצות חמודות", c(0xFFEDE7FF), c(0xFFCBBDF0), c(0xFFC8A6F5), c(0xFFFFFFFF), c(0xFFB39AE8), c(0xFF2A1B3D), c(0xFF2A1B3D), c(0xFF553E6E),
            c(0xFFFF8A5C), c(0xFF2A0F12), c(0x70503A80), light = true, accent2 = c(0xFFFFB04F), art = "monsters", keyStyle = "monster",
            tones = l(0xFFFF9E8A, 0xFFFFD35C, 0xFF7FE0B0, 0xFF86CDF7, 0xFFC8A6F5, 0xFFFF9CC4, 0xFFFFB35C, 0xFFC2E26B)),
        KbTheme("comic", "קומיקס", c(0xFFFFE566), c(0xFFFFB938), c(0xFFFFFDF5), c(0xFFFFE566), c(0xFF9FE1F5), c(0xFF17131F), c(0xFF17131F), c(0xFF5A5263),
            c(0xFFCB2C1B), c(0xFFFFFFFF), c(0x00000000), light = true, accent2 = c(0xFFC2281F), art = "comic", keyStyle = "comic", keyTrim = c(0xFFFFD23F),
            tones = l(0xFFFFB3C1, 0xFF9FE4F2, 0xFFFFDD6B, 0xFFC3EC98)),
        KbTheme("arcade", "ארקייד", c(0xFF0B0922), c(0xFF07051A), c(0xFF1A1440), c(0xFF4A3A9C), c(0xFF120E30), c(0xFFFFFFFF), c(0xFFD9CCFF), c(0xFFB3AAEA),
            c(0xFFFFC833), c(0xFF2A1700), c(0xB0000000), accent2 = c(0xFFFF8F3D), art = "arcade", keyStyle = "pixel", keyTrim = c(0xFF5BE36A),
            tones = l(0xFFFFD23F, 0xFFFF4F9A, 0xFF2FD8F0, 0xFF5BE36A, 0xFFB07BFF)),
        KbTheme("spacecat", "חתול בחלל", c(0xFF0F0C2E), c(0xFF120D2C), c(0xFF4A4580), c(0xFF7D73CF), c(0xFF2E2A5C), c(0xFFFFFFFF), c(0xFFDCD8FF), c(0xFFCFC9F2),
            c(0xFFFFA25C), c(0xFF2A1208), c(0x99050310), accent2 = c(0xFFFF7F7D), art = "spacecat", keyStyle = "moon",
            tones = l(0xFF4C4684, 0xFF3F4F86, 0xFF5A4380, 0xFF3A5578, 0xFF514A78)),
        KbTheme("undersea", "מתחת למים", c(0xFF0C4668), c(0xFF062338), c(0xA00B4467), c(0xE61A7C9C), c(0xB3072F4C), c(0xFFFFFFFF), c(0xFFD6F4FB), c(0xFFC4E9F3),
            c(0xFFFF9166), c(0xFF2E0E02), c(0x66021522), accent2 = c(0xFFFFB86B), art = "undersea", keyStyle = "bubble"),
        KbTheme("castle", "טירת הדרקון", c(0xFF171A3A), c(0xFF120E1C), c(0xFF565A72), c(0xFF8A7A90), c(0xFF33303F), c(0xFFFFFFFF), c(0xFFF2E6D2), c(0xFFDAD8EA),
            c(0xFFFFA63D), c(0xFF2A1000), c(0xB0060410), accent2 = c(0xFFEE6A32), art = "castle", keyStyle = "stone", keyTrim = c(0xFF4F8A4A),
            tones = l(0xFF5A5E82, 0xFF4C5672, 0xFF66587A, 0xFF4C6072, 0xFF5E5270)),
        KbTheme("candy", "ארץ הממתקים", c(0xFFFFEAF3), c(0xFFF8C3DA), c(0xFFFFF3F8), c(0xFFFFFFFF), c(0xFFF6B3CD), c(0xFF4A1B33), c(0xFF4A1B33), c(0xFF7A3F5C),
            c(0xFFD12C63), c(0xFFFFFFFF), c(0x70A04870), light = true, accent2 = c(0xFFB0247E), art = "candy", keyStyle = "candy",
            tones = l(0xFFFFB3CB, 0xFFFFDC8F, 0xFFB5EBC9, 0xFFB9DCFF, 0xFFD9C2FF, 0xFFFFC4A3)),
        KbTheme("robot", "הרובוט הטוב", c(0xFF263040), c(0xFF141922), c(0xFF4A5568), c(0xFF71839C), c(0xFF103036), c(0xFFF6FBFF), c(0xFF9CFFE0), c(0xFFCBD8E8),
            c(0xFFC93226), c(0xFFFFFFFF), c(0xA005080E), accent2 = c(0xFFA8241F), art = "robot", keyStyle = "metal", keyTrim = c(0xFF4DEBB5),
            tones = l(0xFF4A5568, 0xFF50586A, 0xFF46586A, 0xFF545468, 0xFF4A5062)),
        KbTheme("dinos", "דינוזאורים", c(0xFFFFEBC9), c(0xFFE6CB94), c(0xFFFFF1D6), c(0xFFFFFFFF), c(0xFFE3BE8A), c(0xFF3A2A1C), c(0xFF3A2A1C), c(0xFF75603F),
            c(0xFFF0743A), c(0xFF2A0E04), c(0x70805A28), light = true, accent2 = c(0xFFFFA04A), art = "dinos", keyStyle = "egg", keyTrim = c(0xFF5FAF6E),
            tones = l(0xFFFFF0D2, 0xFFCDEBD0, 0xFFCDE5F0, 0xFFFBDAC0, 0xFFF1E3B4, 0xFFE4D9F2)),
        KbTheme("glowwood", "יער קסום", c(0xFF0C2529), c(0xFF07130F), c(0xFF5A4030), c(0xFF8A6A48), c(0xFF34402F), c(0xFFFFF8E8), c(0xFFE2F2D0), c(0xFFE6D6B8),
            c(0xFFF0705A), c(0xFF2A0A05), c(0xB0020806), accent2 = c(0xFFFF9366), art = "glowwood", keyStyle = "wood", keyTrim = c(0xFF3F8A4E),
            tones = l(0xFF5A4030, 0xFF54432F, 0xFF4E3A30, 0xFF604632, 0xFF4A4034)),
        KbTheme("wizard", "חדר הקוסם", c(0xFF231642), c(0xFF150D2B), c(0xFF4A3A78), c(0xFF8A6AB0), c(0xFF36275A), c(0xFFFFF8E6), c(0xFFF2E2B8), c(0xFFE8D9B8),
            c(0xFF59D9A0), c(0xFF06281A), c(0xB0080414), accent2 = c(0xFF44C4D2), art = "wizard", keyStyle = "book", keyTrim = c(0xFFE2B659),
            tones = l(0xFF6B2F4A, 0xFF2F4F73, 0xFF4F3A7E, 0xFF2C5C50, 0xFF6E4430)),
        KbTheme("ninja", "הנינג'ה והשמש", c(0xFFF7F0DF), c(0xFFE6D8BC), c(0xFFFFFBF1), c(0xFFF3D9C6), c(0xFFE6DBC4), c(0xFF1D1A1A), c(0xFF2B2626), c(0xFF675C50),
            c(0xFFC8321F), c(0xFFFFFFFF), c(0x40705A38), light = true, accent2 = c(0xFFB02A22), art = "ninja", keyStyle = "ink"),
        KbTheme("cats", "בית החתולים", c(0xFFFDE8D3), c(0xFFF0C5A4), c(0xFFFFF4E2), c(0xFFFFFFFF), c(0xFFF0B79C), c(0xFF33222B), c(0xFF33222B), c(0xFF553C4B),
            c(0xFFC23B63), c(0xFFFFFFFF), c(0x70905038), light = true, accent2 = c(0xFFA8336F), art = "cats", keyStyle = "cat",
            tones = l(0xFFF9BC78, 0xFFD5CFD9, 0xFFFFF1DC, 0xFFFFFFFF, 0xFFDDB794, 0xFFBECAD8)),
    ).map { it.copy(veil = VEIL) }

    /** Behind the words of the strip a lively scene is veiled more than a landscape, so that every word can be read on it. */
    const val VEIL = 0xD6

    private val g = Pen()

    /** One scene is painted at a time (see [ThemeArt.paint]). */
    fun paint(cv: Canvas, t: KbTheme, w: Float, h: Float) {
        if (t.art!!.startsWith(AiThemes.ART)) { AiThemes.paint(cv, t, w, h); return }
        // Units are about a dp. Landscape is wide and low: things keep the size that fits the height.
        val u = if (h / w > 0.45f) w / 412f else h / 240f
        g.c = cv; cv.save(); cv.scale(u, u)
        val s = World(g, w / u, h / u, t, h / w <= 0.45f)
        when (t.art) {
            "blocks" -> s.blocks(); "monsters" -> s.monsters(); "comic" -> s.comic(); "arcade" -> s.arcade(); "spacecat" -> s.spacecat(); "undersea" -> s.undersea()
            "castle" -> s.castle(); "candy" -> s.candy(); "robot" -> s.robot(); "dinos" -> s.dinos(); "glowwood" -> s.glowwood(); "wizard" -> s.wizard(); "ninja" -> s.ninja(); "cats" -> s.cats()
        }
        s.settle(); cv.restore(); g.p.shader = null
    }

    private const val INK = 0xFF1B1626.toInt()
    private const val WHITE = Color.WHITE

    private class World(val g: Pen, val w: Float, val h: Float, val t: KbTheme, wide: Boolean) {
        /** Bottom of the strip. */
        val s = if (wide) 44f else 45f
        private val five = h / w >= if (wide) 0.25f else 0.715f
        private val rh = (h - s - 10f) / (if (five) 4.86f else 4f)
        /** The empty half keys: left of the top letter row, and at both ends of the bottom one. */
        private val pw = w / 20
        val pocketA = RectF(0f, s + 6 + (if (five) 0.86f else 0f) * rh, pw, s + 6 + (if (five) 1.86f else 1f) * rh)
        val pocketB = RectF(0f, s + 6 + (if (five) 2.86f else 2f) * rh, pw, s + 6 + (if (five) 3.86f else 3f) * rh)
        val pocketC = RectF(w - pw, pocketB.top, w, pocketB.bottom)
        /** Where the words leave the strip open: between the button and the first word, between the words, at the end. */
        val x1 = if (wide) 0.085f * w else 0.143f * w
        val x2 = (if (wide) 0.3f else 0.362f) * w; val x3 = 0.75f * w; val x4 = 0.957f * w
        private val r = Random(t.id.hashCode().toLong())

        fun rnd(a: Float, b: Float) = a + r.nextFloat() * (b - a)
        fun sky(vararg stops: Pair<Float, Int>) = band(0f, h, *stops)
        fun band(from: Float, to: Float, vararg stops: Pair<Float, Int>) {
            g.fill(Color.BLACK)
            g.p.shader = android.graphics.LinearGradient(0f, from, 0f, to, IntArray(stops.size) { stops[it].second }, FloatArray(stops.size) { stops[it].first }, android.graphics.Shader.TileMode.CLAMP)
            g.c.drawRect(0f, from, w, to, g.p); g.p.shader = null
        }
        /** Ends in the color of the navigation bar. */
        fun settle() = band(h * 0.86f, h, 0f to a(t.bgBottom, 0f), 0.75f to a(t.bgBottom, 0.8f), 0.98f to t.bgBottom, 1f to t.bgBottom)
        inline fun hill(color: Int, bottom: Float = h, step: Float = 4f, f: (Float) -> Float) {
            g.path.rewind(); g.path.moveTo(0f, bottom); var x = 0f
            while (x < w + step) { g.path.lineTo(x, f(x)); x += step }
            g.path.lineTo(w + step, bottom); g.path.close(); g.c.drawPath(g.path, g.fill(color))
        }
        fun stars(n: Int, bottom: Float, tint: Int, big: Float = 1f) { for (i in 0 until n) { val m = r.nextFloat(); g.dot(rnd(0f, w), rnd(0f, bottom), (0.35f + 0.7f * m * m) * big, a(tint, 0.25f + 0.6f * m * m)) } }
        fun sparkle(x: Float, y: Float, q: Float, col: Int) = g.at(x, y, q) { glow(0f, 0f, 2.4f, col, 0.5f); shape("M0 -1 Q0.1 -0.1 1 0 Q0.1 0.1 0 1 Q-0.1 0.1 -1 0 Q-0.1 -0.1 0 -1 Z", lite(col, 0.6f)) }
        /** Two round friendly eyes [d] apart, looking [look]. */
        fun Pen.eyes(x: Float, y: Float, d: Float, q: Float, look: Float = 0f) { for (e in listOf(-d / 2, d / 2)) { dot(x + e, y, q, WHITE); dot(x + e + q * look, y + q * 0.1f, q * 0.6f, INK); dot(x + e + q * (look + 0.25f), y - q * 0.25f, q * 0.22f, WHITE) } }

        // ---- blocks ----

        fun blocks() {
            val cell = 4f; val nx = (w / cell).toInt() + 1; val ny = (h / cell).toInt() + 1; val px = IntArray(nx * ny)
            fun set(x: Int, y: Int, c: Int) { if (x in 0 until nx && y in 0 until ny) px[y * nx + x] = c }
            fun rect(x: Int, y: Int, ww: Int, hh: Int, c: Int, v: Float = 0.08f) { for (j in y until y + hh) for (i in x until x + ww) set(i, j, if (v == 0f) c else mix(c, if (r.nextBoolean()) Color.BLACK else WHITE, r.nextFloat() * v)) }
            val steps = l(0xFF232A5C, 0xFF2B2C63, 0xFF352E69, 0xFF42316D, 0xFF54346E, 0xFF69386B, 0xFF7F3D64, 0xFF93435B, 0xFFA34A50, 0xFFAE5148, 0xFFB45A44)
            for (y in 0 until ny) for (x in 0 until nx) set(x, y, steps[min(steps.size - 1, y)])
            for (i in 0 until nx / 5) set(r.nextInt(nx), r.nextInt(4), a(WHITE, 1f).let { mix(steps[1], it, 0.3f + 0.5f * r.nextFloat()) })
            fun at(v: Float) = (v / cell).toInt()
            // a square sun, going down behind the hills
            val sx = at(x2) - 3; rect(sx - 1, 3, 9, 9, c(0xFF8E3F55), 0f); rect(sx, 2, 7, 9, c(0xFFC8553A), 0.03f); rect(sx, 2, 7, 1, c(0xFFE8783F), 0f); rect(sx + 1, 3, 2, 2, c(0xFFD9683C), 0f)
            // clouds of blocks
            for ((cx, cy, ww) in listOf(Triple(0.24f, 2, 9), Triple(0.55f, 1, 12), Triple(0.86f, 3, 8))) { rect(at(cx * w), cy, ww, 1, c(0xFF6B4A80), 0.06f); rect(at(cx * w) - 2, cy + 1, ww + 5, 1, c(0xFF7C4B7C), 0.06f) }
            // mountains in steps, then the green land
            for (x in 0 until nx) { val m = ((ThemeArt.noise(x / 9f, 1f, 5) * 9).toInt() / 2) * 2; rect(x, 11 - m / 2 - 1, 1, 9, c(0xFF4B3566), 0.05f) }
            val land = IntArray(nx) { 9 + ((ThemeArt.noise(it / 13f, 2f, 9) * 5).toInt()).coerceAtMost(3) }
            val grass = c(0xFF1F7A66); val earth = c(0xFF6A4030)
            for (x in 0 until nx) {
                val y0 = land[x]; set(x, y0, lite(grass, 0.18f)); rect(x, y0 + 1, 1, 1 + r.nextInt(2), grass)
                for (y in y0 + 3 until ny) {
                    val depth = y - y0; val n = ThemeArt.noise(x / 6f, y / 4f, 12); val cave = ThemeArt.noise(x / 7f + 40, y / 5f, 31)
                    val base = if (depth < 9) earth else if (depth < 26) mix(earth, c(0xFF4A3F58), (depth - 9) / 17f) else mix(c(0xFF4A3F58), c(0xFF2A2338), min(1f, (depth - 26) / 26f))
                    var col = if ((x / 3 + y / 3 + (n * 3).toInt()) % 2 == 0) base else dark(base, 0.12f)
                    if (r.nextInt(6) == 0) col = dark(col, 0.18f) else if (r.nextInt(12) == 0) col = lite(col, 0.10f)
                    if (depth > 5 && cave > 0.70f) col = mix(c(0xFF1B1528), col, 0.12f)
                    set(x, y, col)
                }
            }
            // ore that glitters in the gaps
            val ores = l(0xFF45E0D0, 0xFFFFC24A, 0xFFFF6F91, 0xFF9C8BFF)
            for (i in 0 until nx * ny / 60) { val x = r.nextInt(nx); val y = 19 + r.nextInt(max(1, ny - 24)); val o = dark(ores[r.nextInt(4)], 0.36f); set(x, y, o); set(x + 1, y, dark(o, 0.25f)); if (r.nextBoolean()) set(x, y + 1, dark(o, 0.35f)) else set(x + 1, y - 1, lite(o, 0.12f)) }
            fun tree(x: Int, tall: Int, leaf: Int) { val y = land[x.coerceIn(0, nx - 1)]; rect(x, y - tall, 1, tall + 1, c(0xFF5B3A33)); rect(x - 2, y - tall - 2, 5, 2, leaf, 0.16f); rect(x - 1, y - tall - 3, 3, 1, lite(leaf, 0.12f), 0.1f); set(x - 2, y - tall - 2, lite(leaf, 0.2f)) }
            tree(at(x1) - 3, 3, c(0xFFA2436A)); tree(at(x1) + 3, 2, c(0xFF2C7A5E)); tree(at(x3) + 5, 4, c(0xFF2C7A5E)); tree(at(w) - 3, 3, c(0xFFA2436A)); tree(at(w * 0.5f), 2, c(0xFF2C7A5E)); tree(at(w * 0.63f), 3, c(0xFFA2436A)); tree(at(w * 0.27f), 2, c(0xFF2C7A5E))
            // a small house with a light on
            val hx = at(x3) - 3; val hy = land[hx.coerceIn(0, nx - 1)]; rect(hx, hy - 4, 6, 5, c(0xFF7A5A4A)); rect(hx - 1, hy - 5, 8, 1, c(0xFF8A3B44)); rect(hx, hy - 6, 6, 1, c(0xFF9A444A)); rect(hx + 1, hy - 3, 2, 2, c(0xFFFFC94F), 0f); rect(hx + 4, hy - 3, 1, 4, c(0xFF4A2F2C))
            // rooms under the ground for those who live there
            for (q in listOf(pocketA, pocketB, pocketC)) { val x = at(q.left); val ww = at(q.width()) + 2; rect(x, at(q.top), ww, at(q.height()) + 1, c(0xFF211A30), 0.05f); rect(x, at(q.bottom) - 1, ww, 2, c(0xFF5A4A66)) }
            g.texture(px, nx, ny, 0f, 0f, cell)
            val col = mapOf('y' to c(0xFFFFC94F), 'Y' to c(0xFFFFF3B0), 'm' to c(0xFF8B7391), 'k' to INK, 'p' to c(0xFFFFA6B4), 'w' to WHITE, 'd' to c(0xFF6A5470), 'b' to c(0xFF3FB6C9), 'B' to c(0xFF8DE6EF), 'g' to c(0xFF7ED957), 'G' to c(0xFF4DA83C), 'r' to c(0xFFE5575F), 'o' to c(0xFFF29A3F))
            pocketA.let { g.glow(it.centerX() + 2, it.top + 20, 26f, c(0xFFFFC94F), 0.55f); g.pixels(MOLE, col, 1f, it.bottom - 27f, 1.55f) }
            pocketB.let { g.glow(it.centerX(), it.bottom - 12, 22f, c(0xFF45E0D0), 0.5f); g.pixels(CRYSTAL, mapOf('b' to c(0xFF45E0D0), 'B' to c(0xFFB8FFF4), 'd' to c(0xFF2A9C97), 'p' to c(0xFFFF8FB0), 'P' to c(0xFFC9527C)), 1.5f, it.bottom - 26f, 1.7f) }
            pocketC.let { g.pixels(CUBIT, col, it.right - 19.5f, it.bottom - 24f, 1.6f) }
            // the bird that carries letters
            g.pixels(BLOCKBIRD, mapOf('b' to c(0xFF3B7FA8), 'B' to c(0xFF5C9CC0), 'k' to INK, 'o' to c(0xFFF29A3F), 'w' to WHITE, 'l' to c(0xFFF4E8D0), 'r' to c(0xFFD8485A)), x1 - 12f, 6f, 1.7f)
            g.pixels(CUBIT, col, x4 - 9f, 20f, 1.35f)
        }

        // ---- monsters ----

        /** A round furry head and shoulders that looks over an edge at y = 0. */
        private fun Pen.fuzzy(col: Int, size: Float, face: Int) = at(0f, 0f, size) {
            val n = 22; path.rewind(); path.moveTo(-15f, 3f)
            for (i in 0..n) { val q = PI * (1 + i.toFloat() / n); val rr = if (i % 2 == 0) 1f else 1.13f; path.lineTo((Math.cos(q) * 14 * rr).toFloat(), (Math.sin(q) * 17 * rr).toFloat()) }
            path.lineTo(15f, 3f); path.close(); c.drawPath(path, fill(col)); c.drawPath(path, pen(a(dark(col, 0.5f), 0.45f), 0.8f))
            oval(0f, -5f, 9f, 7f, a(WHITE, 0.22f))
            when (face) {
                0 -> { eyes(0f, -8f, 0f, 5f, 0.1f); toonMouth(0f, -1.4f, 9f); toon("M-9 -13 q-3 -6 -1 -9 q4 2 5 6 Z", 0xFFFFF1D0.toInt(), a(INK, 0.5f), 0.6f); toon("M9 -13 q3 -6 1 -9 q-4 2 -5 6 Z", 0xFFFFF1D0.toInt(), a(INK, 0.5f), 0.6f) }
                1 -> { eyes(0f, -8f, 8f, 3.2f, -0.2f); toonMouth(0f, -2f, 7f) }
                2 -> { eyes(-5f, -7f, 6f, 2.6f, 0.2f); dot(6f, -10f, 2.6f, WHITE); dot(6.4f, -10f, 1.5f, INK); toonMouth(1f, -2f, 11f); stroke("M0 -17 q-3 -6 2 -8", dark(col, 0.25f), 1.2f); dot(2.4f, -25f, 2f, 0xFFFF7D92.toInt()) }
                else -> { dot(-11f, -14f, 5f, col); dot(11f, -14f, 5f, col); dot(-11f, -14f, 2.8f, 0xFFFFB3C4.toInt()); dot(11f, -14f, 2.8f, 0xFFFFB3C4.toInt()); eyes(0f, -7.6f, 9f, 3f, 0f); toonMouth(0f, -2f, 6f) }
            }
        }
        private fun Pen.toonMouth(x: Float, y: Float, mw: Float) { shape("M${x - mw / 2} ${y - 1.6f} q${mw / 2} 1.6 $mw 0 q-1 ${mw * 0.45f} ${-mw / 2} ${mw * 0.45f} q${-mw / 2 + 1} 0 ${-mw / 2} ${-mw * 0.45f} Z", 0xFF57182E.toInt()); shape("M${x - mw * 0.25f} ${y - 1.1f} h2.4 l-1.2 2.4 Z", WHITE) }

        fun monsters() {
            sky(0f to c(0xFFF3EEFF), 0.14f to c(0xFFE2D7FF), 0.5f to c(0xFFD2C3F7), 1f to c(0xFFBFAEEA))
            for (i in 0..9) { val x = i * w / 9 + rnd(-10f, 10f); val y = rnd(4f, 16f); for (k in -2..2) g.oval(x + k * 6, y - (2 - kotlin.math.abs(k)) * 1.6f, 6f, 4f, a(WHITE, 0.6f)) }
            g.at(w * 0.55f, 13f) { dot(0f, 0f, 8f, c(0xFFFFE9A8)); dot(3f, -2f, 7f, c(0xFFEDE6FF)) }
            hill(c(0xFFC5E3C9), 80f) { 34f + 5 * sin(it / 37f) + 3 * sin(it / 13f) }
            for (i in 0 until (w / 9).toInt()) { val x = i * 9f + rnd(-3f, 3f); val y = 36f + 5 * sin(x / 37f); g.stroke("M$x $y q-1 -4 -3 -5 M$x $y q1 -4 2 -6", c(0xFF9CCBA6), 1.1f) }
            for ((x, col, f) in listOf(Triple(x1, 0xFF86CDF7, 1), Triple(x2, 0xFFFF9CC4, 0), Triple(x3, 0xFFFFC552, 2), Triple(x4 - 2, 0xFF8FDDB2, 3))) g.at(x, s + 2) { fuzzy(c(col), 1.12f, f) }
            // underground: a lilac burrow with buttons, bones and stars, seen between the keys
            val conf = l(0xFFFF9E8A, 0xFFFFD35C, 0xFF7FE0B0, 0xFF86CDF7, 0xFFFF9CC4)
            for (i in 0..150) { val x = rnd(0f, w); val y = rnd(s + 4, h); when (i % 3) { 0 -> g.dot(x, y, rnd(1.2f, 2.6f), conf[r.nextInt(5)]); 1 -> g.c.drawPath(g.star(x, y, 3.2f, 1.3f, 5, rnd(0f, 90f)), g.fill(conf[r.nextInt(5)])); else -> g.ring(x, y, 1.8f, 1.8f, a(WHITE, 0.8f), 1f) } }
            pocketA.let { g.oval(it.centerX(), it.bottom, 15f, 9f, a(c(0xFF8C74C8), 0.5f)); g.at(it.centerX() - 1, it.bottom - 6, turn = 4f) { fuzzy(c(0xFFFFB35C), 0.78f, 1) }; g.stroke("M${it.right - 5} ${it.bottom - 12} q6 -6 2 -13", c(0xFFFFB35C), 4f) }
            pocketB.let { g.at(it.left + 6, it.bottom - 4, turn = 14f) { fuzzy(c(0xFF8FDDB2), 0.85f, 2) } }
            pocketC.let { g.at(it.right - 7, it.bottom - 5, turn = -12f) { fuzzy(c(0xFFFF9E8A), 0.85f, 0) } }
        }

        // ---- comic ----

        private fun burst(x: Float, y: Float, rr: Float, col: Int, word: String, size: Float, turn: Float) = g.at(x, y, turn = turn) {
            c.save(); c.translate(1.2f, 1.4f); c.drawPath(star(0f, 0f, rr, rr * 0.66f, 11, -80f), fill(INK)); c.restore()
            c.drawPath(star(0f, 0f, rr, rr * 0.66f, 11, -80f), fill(col)); c.drawPath(path, pen(INK, 1.1f))
            fill(INK); p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = size; c.drawText(word, 0f, size * 0.36f, p)
        }

        /** The night runner: a kite-shaped cape, a hood with two points, a mask like a leaf. Not anybody you know. */
        private fun Pen.hero() {
            val o = 1f; val suit = c(0xFF46C3CF); val cape = c(0xFFFF8FA3)
            toon("M-4 -3 Q-18 -11 -31 -6 L-26 -1 L-34 3 L-27 5 L-32 11 Q-16 10 -4 5 Z", cape, INK, o)
            stroke("M-7 -1 Q-17 -4 -25 -2 M-7 2 Q-17 3 -25 6", a(INK, 0.45f), 0.7f)
            toon("M-5 -3 L-19 1 L-24 -1 L-24 4 L-18 5 L-4 5 Z", suit, INK, o) // legs
            toon("M-6 -5 Q2 -7 8 -4 L8 5 Q1 8 -6 5 Z", suit, INK, o)
            toon("M4 0 L16 -7 L22 -8 L23 -4 L18 -3 L7 5 Z", suit, INK, o); dot(23f, -6f, 3f, c(0xFFFFE08A)); ring(23f, -6f, 3f, 3f, INK, o)
            toon("M4 -13 L6 -18 L10 -15 L15 -15 L18 -18 L20 -12 Q21 -3 13 -2 Q4 -3 4 -13 Z", suit, INK, o)
            toon("M7 -9 Q8 -3 13 -3 Q18 -3 19 -8 Z", c(0xFFFFD9B3), INK, 0.7f)
            shape("M5 -11 Q12 -14 20 -11 Q19 -6 14.5 -8 Q11 -5.4 5 -11 Z", INK); shape("M8 -10 l4 -0.4 l-1.6 2 Z M14 -10.2 l4.2 -0.4 l-2 2.2 Z", WHITE); stroke("M11 -4.8 q2 1.2 4 -0.2", INK, 0.8f)
            c.drawPath(star(0f, 0.4f, 3.4f, 1.4f, 4), fill(c(0xFFFFE566)))
        }

        fun comic() {
            sky(0f to c(0xFFFFEA7A), 0.5f to c(0xFFFFD34D), 1f to c(0xFFFFB938))
            val cx = w * 0.47f; val cy = s + 4
            for (i in 0 until 40) if (i % 2 == 0) { val q0 = i * PI / 20; val q1 = (i + 1) * PI / 20; val far = w; g.path.rewind(); g.path.moveTo(cx, cy); g.path.lineTo(cx + (Math.cos(q0) * far).toFloat(), cy + (Math.sin(q0) * far).toFloat()); g.path.lineTo(cx + (Math.cos(q1) * far).toFloat(), cy + (Math.sin(q1) * far).toFloat()); g.path.close(); g.c.drawPath(g.path, g.fill(a(c(0xFFFFF7C9), 0.75f))) }
            var y = 0f; var j = 0
            while (y < h) { var x = if (j % 2 == 0) 0f else 2.6f; while (x < w) { val q = 0.35f + 1.35f * min(1f, kotlin.math.hypot((x - cx) / w, (y - cy) / h * 0.7f) * 1.5f); g.dot(x, y, q, a(c(0xFFF59A2E), 0.55f)); x += 5.2f }; y += 4.5f; j++ }
            // rooftops
            var x = -4f
            while (x < w) { val ww = rnd(15f, 30f); val hh = rnd(8f, 21f); g.box(x, s - hh, x + ww, s + 12, c(0xFFF7A94A)); g.box(x, s - hh, x + ww * 0.3f, s + 12, c(0xFFFFC46B)); g.stroke("M$x ${s + 12} V${s - hh} H${x + ww} V${s + 12}", a(INK, 0.8f), 0.9f)
                for (k in 0..5) { val wx = x + 3 + (k % 3) * 6; val wy = s - hh + 4 + (k / 3) * 6; if (wx < x + ww - 4 && r.nextInt(3) > 0) g.box(wx, wy, wx + 2.6f, wy + 3, c(0xFFFFF3B8)) }; x += ww }
            g.at(x2 + 2, 24f, 0.92f, -8f) { hero() }
            burst(x4 - 3, 22f, 20f, c(0xFFFFFFFF), "בום!", 10f, -9f)
            burst(x1 - 1, 23f, 17f, c(0xFF9FE4F2), "זאפ", 9f, 10f)
            g.at(x3, 30f, 0.9f) { sidekick() }
            for ((q, word) in listOf(pocketA to "פאו!", pocketB to "אופס")) burst(q.centerX(), q.centerY(), min(q.width() * 0.86f, q.height() * 0.66f), if (word == "אופס") c(0xFFC3EC98) else c(0xFFFFB3C1), word, 7.4f, -14f)
            pocketC.let { g.at(it.centerX() + 1, it.bottom - 12, 0.86f) { sidekick() } }
        }
        /** The hero's friend: a round little bird with goggles. */
        private fun Pen.sidekick() {
            toon("M-10 4 Q-12 -10 0 -11 Q12 -10 10 4 Q8 13 0 13 Q-8 13 -10 4 Z", c(0xFFFFB45C), INK, 1.1f); shape("M-6 5 Q0 0 6 5 Q5 11 0 11 Q-5 11 -6 5 Z", c(0xFFFFE7C2))
            stroke("M-10.5 -3.5 H10.5", INK, 2.2f); for (e in listOf(-4.4f, 4.4f)) { dot(e, -3.4f, 4.1f, INK); dot(e, -3.4f, 3f, c(0xFFC9F4FF)); dot(e + 0.6f, -3f, 1.4f, INK) }
            toon("M-2 0.4 H2 L0 4 Z", c(0xFFFF8F3D), INK, 0.7f); toon("M-9.6 1 Q-16 2 -15 8 Q-11 8 -8.6 6 Z", c(0xFFFF9C40), INK, 1f); toon("M9.6 1 Q15 -2 17 -7 Q18 2 9 6 Z", c(0xFFFF9C40), INK, 1f); stroke("M-2 -11 q-1 -4 -4 -5 M1 -11 q1 -4 3 -5", INK, 1.1f)
        }

        // ---- arcade ----

        fun arcade() {
            sky(0f to c(0xFF0C0A28), 0.15f to c(0xFF170F3D), 0.5f to c(0xFF0B0824), 1f to c(0xFF07051A))
            val cell = 1.7f
            for (i in 0 until (w / 2.2f).toInt()) { val x = (rnd(0f, w) / 2).toInt() * 2f; val y = (rnd(0f, h) / 2).toInt() * 2f; g.box(x, y, x + (if (i % 9 == 0) 2f else 1.2f), y + (if (i % 9 == 0) 2f else 1.2f), a(l(0xFFFFFFFF, 0xFF7BE8FF, 0xFFFF8FC4)[i % 3], if (i % 9 == 0) 0.7f else 0.35f)) }
            // the score line
            digits("1UP 04200", 6f, 3f, 1.05f, c(0xFFE2437F)); digits("HI 99999", w * 0.5f - 18, 3f, 1.05f, c(0xFFE8B23A)); digits("LV 7", w - 24, 3f, 1.05f, c(0xFF35B9D0))
            val a1 = mapOf('#' to c(0xFF9A4DE0), 'o' to WHITE, 'k' to c(0xFF0C0A28), '+' to c(0xFFC48CFF)); val a2 = mapOf('#' to c(0xFF14859A), 'o' to WHITE, 'k' to c(0xFF0C0A28), '+' to c(0xFF52E0F2)); val a3 = mapOf('#' to c(0xFFC2336F), 'o' to WHITE, 'k' to c(0xFF0C0A28), '+' to c(0xFFFF7FB5)); val a4 = mapOf('#' to c(0xFF2F8A3E), 'o' to WHITE, 'k' to c(0xFF0C0A28), '+' to c(0xFF84F08E))
            g.pixels(JELLY, a3, x1 - 11, 13f, cell); g.pixels(EYEWING, a2, x2 - 13, 13f, cell); g.pixels(SPROUT, a4, x3 - 10, 12f, cell); g.pixels(JELLY, a1, x4 - 8, 13f, cell)
            for (i in 0..11) { val x = w * (0.42f + i * 0.026f); if (i % 2 == 0) g.box(x, 34f, x + 2, 38f, a(c(0xFFFFD23F), 0.8f)) }
            // a neon horizon of steps, and lines that run on in the gaps between the keys
            var x = 0f; var up = 3
            while (x < w) { val n = (up + r.nextInt(3) - 1).coerceIn(1, 5); val y0 = s - up * 2f; val y1 = s - n * 2f; g.box(x, y0, x + 9, y0 + 1.6f, c(0xFF2FD8F0)); g.box(x + 7.6f, min(y0, y1), x + 9, max(y0, y1) + 1.6f, c(0xFF2FD8F0)); g.box(x, y0 + 1.6f, x + 9, s + 4, a(c(0xFF2FD8F0), 0.14f)); up = n; x += 9 }
            g.glow(w / 2, s, 120f, c(0xFF7A3FF0), 0.18f)
            val neon = l(0xFFFF4F9A, 0xFF2FD8F0, 0xFF5BE36A, 0xFFB07BFF)
            for (i in 0..26) { val y = rnd(s + 8, h - 20); val xx = rnd(0f, w); val ll = rnd(20f, 80f); val col = a(neon[i % 4], 0.5f); if (i % 2 == 0) g.box(xx, y, xx + ll, y + 1.6f, col) else g.box(xx, y, xx + 1.6f, y + ll * 0.6f, col); g.box(xx - 1.4f, y - 1.4f, xx + 2.6f, y + 2.6f, neon[i % 4]) }
            pocketA.let { g.glow(it.centerX(), it.centerY(), 26f, c(0xFFFF4F9A), 0.35f); g.pixels(EYEWING, a3.mapValues { m -> if (m.key == '#') c(0xFFFF4F9A) else m.value }, -7f, it.centerY() - 14, 2f); g.pixels(SPARK, mapOf('#' to c(0xFFFFD23F)), 7f, it.bottom - 12, 1.6f) }
            pocketB.let { g.glow(it.centerX(), it.bottom - 14, 24f, c(0xFF5BE36A), 0.35f); g.pixels(SPROUT, a4.mapValues { m -> if (m.key == '#') c(0xFF5BE36A) else m.value }, 0.5f, it.bottom - 25, 1.75f) }
            pocketC.let { g.glow(it.centerX(), it.bottom - 14, 24f, c(0xFF2FD8F0), 0.35f); g.pixels(SHIP, mapOf('#' to c(0xFFE9E4FF), 'o' to c(0xFF2FD8F0), 'r' to c(0xFFFF4F9A), 'y' to c(0xFFFFD23F)), it.right - 19.6f, it.bottom - 30, 1.75f) }
        }
        /** Letters on a 3 x 5 grid. */
        private fun digits(text: String, x: Float, y: Float, q: Float, col: Int) {
            var cx = x
            for (ch in text) { val m = FONT[ch]; if (m != null) for (i in 0 until 15) if (m[i] == '#') g.box(cx + i % 3 * q, y + i / 3 * q, cx + (i % 3 + 1) * q, y + (i / 3 + 1) * q, col); cx += 4 * q }
        }

        // ---- the cat in space ----

        private fun Pen.spaceCat() {
            val suit = c(0xFF77729F); val hi = c(0xFF9A95C4); val fur = c(0xFFF2A35E)
            stroke("M-7 10 q-9 4 -8 -3 q1 -5 -4 -5", fur, 3.4f) // tail
            box(-9f, 0f, -4f, 13f, c(0xFF5A5585), 2f)
            shape("M-7 2 Q-8 15 -6 18 L-1.4 18 L-0.5 13 L0.5 13 L1.4 18 L6 18 Q8 15 7 2 Z", suit); shape("M-7 2 Q-8 9 -7.4 13 L-4 13 L-3.6 2 Z", hi)
            stroke("M-6 5 L-13 1 M6 5 L12 -2", suit, 4.4f); dot(-13.4f, 0.6f, 2.6f, c(0xFFE8606A)); dot(12.6f, -2.6f, 2.6f, c(0xFFE8606A)); box(-6.6f, 16f, -0.8f, 19.6f, c(0xFFE8606A), 1.4f); box(0.8f, 16f, 6.6f, 19.6f, c(0xFFE8606A), 1.4f)
            box(-2.8f, 5.4f, 3.2f, 9.4f, c(0xFF2E2A5C), 1f); dot(-1f, 7f, 0.8f, c(0xFF6BE3FF)); dot(1.4f, 7f, 0.8f, c(0xFFFFC24A))
            dot(0f, -6.5f, 11.4f, hi); dot(0f, -6.5f, 10f, c(0xFF1C1A44))
            shape("M-7.6 -8 L-7.4 -15 L-2.4 -11.6 Z M7.6 -8 L7.4 -15 L2.4 -11.6 Z", fur); shape("M-6.6 -9.6 L-6.4 -13 L-3.8 -11.4 Z M6.6 -9.6 L6.4 -13 L3.8 -11.4 Z", c(0xFFFFC7B0)); oval(0f, -5.6f, 7.8f, 6.6f, fur)
            stroke("M0 -11.6 v2.4 M-2.6 -11.2 v1.6 M2.6 -11.2 v1.6", c(0xFFC46E33), 1.2f); oval(0f, -3f, 3.6f, 2.6f, c(0xFFFFE6CC))
            for (e in listOf(-3.6f, 3.6f)) { oval(e, -6.2f, 1.7f, 2.1f, INK); dot(e + 0.5f, -7f, 0.7f, WHITE) }
            shape("M-1.1 -4.2 h2.2 l-1.1 1.2 Z", c(0xFFD9566B)); stroke("M0 -3 q-0.4 1.4 -1.8 1.1 M0 -3 q0.4 1.4 1.8 1.1", INK, 0.6f)
            arc(0f, -6.5f, 8.2f, 8.2f, 195f, 55f, a(WHITE, 0.8f), 1.4f); stroke("M9 -14 l3 -4", hi, 1.2f); dot(12.4f, -18.6f, 1.5f, c(0xFFFFC24A))
        }
        private fun Pen.planet(rr: Float, col: Int, ringCol: Int?) {
            glow(0f, 0f, rr * 1.8f, col, 0.4f)
            if (ringCol != null) at(0f, 0f, turn = -18f) { arc(0f, 0f, rr * 1.75f, rr * 0.5f, 180f, 180f, ringCol, rr * 0.2f) }
            dot(0f, 0f, rr, col); c.save(); c.clipPath(path.apply { rewind(); addCircle(0f, 0f, rr, android.graphics.Path.Direction.CW) })
            at(0f, 0f, turn = -18f) { oval(0f, -rr * 0.35f, rr * 1.2f, rr * 0.16f, a(WHITE, 0.16f)); oval(0f, rr * 0.25f, rr * 1.2f, rr * 0.2f, a(Color.BLACK, 0.16f)) }; dot(rr * 0.55f, rr * 0.45f, rr * 1.05f, a(Color.BLACK, 0.2f)); c.restore()
            if (ringCol != null) at(0f, 0f, turn = -18f) { arc(0f, 0f, rr * 1.75f, rr * 0.5f, 0f, 180f, ringCol, rr * 0.2f) }
        }

        fun spacecat() {
            sky(0f to c(0xFF0F0C2E), 0.3f to c(0xFF1D1448), 0.7f to c(0xFF191040), 1f to c(0xFF120D2C))
            g.glow(w * 0.2f, h * 0.12f, 120f, c(0xFF8A3FA8), 0.35f); g.glow(w * 0.75f, h * 0.05f, 110f, c(0xFF2F6FC4), 0.35f); g.glow(w * 0.55f, h * 0.55f, 170f, c(0xFFB0447A), 0.3f); g.glow(w * 0.05f, h * 0.7f, 120f, c(0xFF3F8FC4), 0.35f); g.glow(w * 0.95f, h * 0.65f, 120f, c(0xFFE07A4A), 0.3f)
            stars((w * 0.9f).toInt(), h, c(0xFFE8E4FF), 1.2f)
            for ((x, y, q) in listOf(Triple(0.235f, 9f, 4f), Triple(0.6f, 6f, 3.4f), Triple(0.68f, 36f, 3f), Triple(0.05f, 38f, 3f), Triple(0.86f, 8f, 3.6f), Triple(0.5f, 40f, 2.6f))) sparkle(x * w, y, q, c(0xFFC9D6FF))
            g.at(x1, 24f) { planet(9.5f, c(0xFF3C7FA8), null); oval(-3f, -3f, 3.4f, 2f, c(0xFF4C8F72)); oval(3f, 3f, 4f, 2.2f, c(0xFF4C8F72)); stroke("M1 -9 V-19", c(0xFFB9B4DE), 0.9f); shape("M1 -19 h8 l-2.4 2.6 l2.4 2.6 h-8 Z", c(0xFFE8606A)) }
            g.stroke("M${x2 + 8} 26 C${x2 + 30} 44 ${x2 + 60} 4 ${w * 0.6f} 30 S${x3 - 26} 20 ${x3 - 15} 24", a(c(0xFFB9B4DE), 0.55f), 0.9f)
            g.at(x2, 25f, 1.02f, 12f) { spaceCat() }
            g.at(x3 - 1, 24f) { planet(10f, c(0xFFC2587A), c(0xFFF0B27A)) }
            g.at(x4 + 2, 18f) { for (i in 0..3) stroke("M2 ${i * 2 - 3} L${16 + i * 3} ${-10 + i * 2}", a(c(0xFFFFC98A), 0.5f), 1.6f); glow(0f, 0f, 12f, c(0xFFFFC98A), 0.6f); dot(0f, 0f, 4.4f, c(0xFFFFDFA8)); dot(-1.4f, -0.4f, 0.8f, INK); dot(1.4f, -0.4f, 0.8f, INK); stroke("M-1 1.4 q1 0.9 2 0", INK, 0.6f) }
            pocketA.let { g.at(it.centerX() - 1, it.centerY() + 2, 0.98f, -8f) { spaceCat() } }
            pocketB.let { g.at(it.centerX(), it.centerY() + 4) { planet(8f, c(0xFFE8934F), c(0xFFFFD9A0)); eyes(0f, -1f, 5f, 1.5f); stroke("M-1.6 2.4 q1.6 1.4 3.2 0", INK, 0.8f) }; sparkle(it.centerX() + 4, it.top + 6, 4f, c(0xFFC9D6FF)) }
            pocketC.let { g.at(it.centerX() + 1, it.centerY() - 1) { // a mouse in a saucer
                shape("M-6 6 L6 6 L10 22 L-10 22 Z", a(c(0xFF8CF0D0), 0.35f)); dot(0f, -2f, 6.4f, a(c(0xFFBFE9FF), 0.45f)); dot(-3.4f, -5.4f, 2.2f, c(0xFFCFC9D9)); dot(3.4f, -5.4f, 2.2f, c(0xFFCFC9D9)); oval(0f, -1.6f, 4f, 3.8f, c(0xFFCFC9D9)); dot(-1.5f, -2.2f, 0.7f, INK); dot(1.5f, -2.2f, 0.7f, INK); dot(0f, -0.4f, 0.8f, c(0xFFFF8FA3))
                oval(0f, 3.4f, 11f, 4f, c(0xFF7C77B0)); oval(0f, 2.4f, 9f, 2.2f, c(0xFFA9A4D8)); for (i in -2..2) dot(i * 4f, 4.6f, 0.9f, c(0xFFFFC24A)) } }
        }

        // ---- under the sea ----

        private fun Pen.octopus(col: Int) {
            val d = dark(col, 0.18f)
            for (i in 0..3) for (e in listOf(-1, 1)) stroke("M${e * (2 + i * 2.4f)} 4 Q${e * (6 + i * 5)} ${12 - i * 2} ${e * (9 + i * 5)} ${9 - i * 4} q${e * 3} -3 ${e * 1.4f} -5", if (i % 2 == 0) col else d, 3.6f - i * 0.3f)
            shape("M-10 5 Q-14 -18 0 -18 Q14 -18 10 5 Q5 8 0 7 Q-5 8 -10 5 Z", col); oval(-4f, -12f, 3.4f, 2f, a(WHITE, 0.35f)); for ((x, y) in listOf(6f to -13f, 8f to -9f, 3f to -15f)) dot(x, y, 1f, a(WHITE, 0.35f))
            eyes(0f, -4.6f, 8f, 3.4f, 0.15f); stroke("M-2.4 1 q2.4 2.6 4.8 0", INK, 1.1f); oval(-7f, -0.2f, 1.8f, 1.1f, a(c(0xFFFF9FA8), 0.8f)); oval(7f, -0.2f, 1.8f, 1.1f, a(c(0xFFFF9FA8), 0.8f))
        }
        private fun Pen.fish(col: Int, stripe: Int) { shape("M8 0 Q14 -6 17 -5 Q14 0 17 5 Q14 6 8 0 Z", stripe); shape("M-11 0 Q-6 -8 3 -6.4 Q9 -4 10 0 Q9 4 3 6.4 Q-6 8 -11 0 Z", col); shape("M-1 -6.6 Q2 0 -1 6.6 L3 6.4 Q6 0 3 -6.4 Z", stripe); shape("M-1 -6 Q3 -11 7 -9 L5 -4.6 Z", stripe); dot(-5.6f, -1.4f, 2f, WHITE); dot(-6f, -1.3f, 1.1f, INK); stroke("M-9 2 q1.4 1 2.6 0.2", a(INK, 0.7f), 0.8f) }

        fun undersea() {
            sky(0f to c(0xFF11587C), 0.16f to c(0xFF0D4A6C), 0.55f to c(0xFF083552), 1f to c(0xFF062338))
            for (i in 0..6) { val x = w * (0.02f + i * 0.17f) + rnd(-8f, 8f); g.fill(Color.BLACK); g.p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h * 0.8f, a(c(0xFF8FE6F2), 0.17f), a(c(0xFF8FE6F2), 0f), android.graphics.Shader.TileMode.CLAMP); g.path.rewind(); g.path.moveTo(x, 0f); g.path.lineTo(x + 14, 0f); g.path.lineTo(x - 38, h * 0.8f); g.path.lineTo(x - 86, h * 0.8f); g.path.close(); g.c.drawPath(g.path, g.p); g.p.shader = null }
            // weed that sways up through the gaps
            for (i in 0 until (w / 20).toInt()) { val x = i * w / (w / 20).toInt() + 1f + rnd(-1.5f, 1.5f); val top = rnd(s + 2, h * 0.6f); val col = a(l(0xFF1B7A6E, 0xFF228A78, 0xFF15686A, 0xFF8C4468)[i % 4], 0.85f); g.path.rewind(); g.path.moveTo(x, h); var y = h; var k = 0; while (y > top) { g.path.quadTo(x + (if (k % 2 == 0) 5 else -5), y - 9, x, y - 18); y -= 18; k++ }; g.c.drawPath(g.path, g.pen(col, 3.4f)) }
            // coral at the edge of the strip
            for ((x, col, q) in listOf(Triple(w * 0.02f, 0xFFB5486A, 1f), Triple(w * 0.27f, 0xFFB0603A, 0.8f), Triple(w * 0.52f, 0xFF7A4AA0, 0.9f), Triple(w * 0.66f, 0xFFB5486A, 0.8f), Triple(w * 0.86f, 0xFFB0603A, 0.9f))) g.at(x, s + 5, q) { stroke("M0 0 V-10 M0 -4 L-6 -11 M0 -6 L6 -13 M-6 -11 L-9 -16 M-6 -11 L-4 -17 M6 -13 L9 -18 M6 -13 L4 -19 M0 -10 L-1 -18", c(col), 2.8f) }
            g.at(x2, 27f, 0.92f) { octopus(c(0xFFC05078)) }
            g.at(x1, 21f, 0.95f, flip = true) { fish(c(0xFFD07A2E), c(0xFFF3E3C8)) }; g.at(x3 + 2, 15f, 0.8f) { fish(c(0xFF8A66C8), c(0xFFE8C24A)) }; g.at(x3 - 5, 33f, 0.55f) { fish(c(0xFF2F9AA8), c(0xFFBDF0E0)) }
            g.at(x4 - 1, 25f) { // a jellyfish
                for (i in -2..2) stroke("M${i * 3.4f} 2 q3 4 0 8 t0 8", a(c(0xFFD9A8F0), 0.7f), 1.1f); shape("M-10 2 Q-11 -13 0 -13 Q11 -13 10 2 q-2.6 2.6 -5 0 q-2.5 2.6 -5 0 q-2.5 2.6 -5 0 q-2.5 2.6 -5 0 Z", c(0xFF9268B8)); oval(-3.6f, -8f, 3f, 1.8f, a(WHITE, 0.5f)); dot(-3f, -2.4f, 1.1f, INK); dot(3f, -2.4f, 1.1f, INK); stroke("M-1.2 -0.4 q1.2 1 2.4 0", INK, 0.7f) }
            for (i in 0..90) { val x = rnd(0f, w); val y = rnd(0f, h); val q = rnd(0.8f, 3f); g.ring(x, y, q, q, a(c(0xFFCFF6FF), 0.32f), 0.7f); if (q > 1.8f) g.dot(x - q * 0.35f, y - q * 0.35f, 0.5f, a(WHITE, 0.6f)) }
            pocketA.let { g.at(it.centerX(), it.centerY() + 6, 0.92f) { octopus(c(0xFFFF7E8E)) } }
            pocketB.let { g.at(it.centerX(), it.centerY() + 1) { // a sea horse
                stroke("M2 6 Q4 14 -1 17 Q-6 17 -4 13", c(0xFFFFC24A), 4f); shape("M-3 -4 Q-8 4 -1 9 Q6 9 5 1 Q5 -3 3 -5 Z", c(0xFFFFC24A)); shape("M-9 -10 L-3 -13 Q0 -19 4 -15 Q8 -10 3 -5 L-3 -5 Q-4 -8 -9 -7 Z", c(0xFFFFC24A)); shape("M5 -3 Q10 -2 9 4 Q7 3 5 4 Z M3 -16 l2 -4 l1 5 l3 -1 l-2 5 Z", c(0xFFF0883A)); dot(-0.4f, -11.4f, 1.7f, WHITE); dot(-0.7f, -11.3f, 1f, INK) } }
            pocketC.let { g.at(it.centerX(), it.bottom - 11) { // a crab
                for (i in 0..2) for (e in listOf(-1, 1)) stroke("M${e * 6} ${2 + i} l${e * (4 + i)} ${3 - i * 0.5f}", c(0xFFE0583F), 1.5f); for (e in listOf(-1, 1)) { stroke("M${e * 6} -2 Q${e * 11} -4 ${e * 9.4f} -9", c(0xFFE0583F), 2.2f); at(e * 8.6f, -12f, flip = e < 0) { shape("M0 3 Q-4 -1 -1 -5 L0.4 -1.6 L3 -4.6 Q5 0 0 3 Z", c(0xFFFF7A59)) }; line(e * 2.8f, -4f, e * 3.2f, -8f, c(0xFFE0583F), 1.2f); dot(e * 3.2f, -8.6f, 1.9f, WHITE); dot(e * 3f, -8.4f, 1f, INK) }; oval(0f, 0f, 8.4f, 5.8f, c(0xFFFF7A59)); stroke("M-2.4 1.6 q2.4 2 4.8 0", INK, 0.9f) } }
            hill(c(0xFF123A44)) { h - 16 + 4 * sin(it / 31f) }
        }

        // ---- the dragon's castle ----

        private fun Pen.dragonHead(col: Int, fire: Boolean) {
            val d = dark(col, 0.25f); val horn = c(0xFFE8D9B0)
            shape("M3 -9 Q8 -17 15 -18 Q12 -12 9 -7 Z M-1 -10 Q1 -16 6 -20 Q6 -13 4 -8 Z", horn)
            shape("M14 20 Q20 2 10 -5 Q4 -11 -4 -9 Q-9 -7 -11 -3 Q-17 -3 -20 1 Q-21 6 -15 6.6 L-6 7 Q-2 9 -1 20 Z", col)
            shape("M-19 4.4 Q-13 6 -7 4.6 L-6 7 L-15 6.8 Q-19 6.4 -19 4.4 Z", d); shape("M1 20 Q0 11 -4 7.4 Q2 9 6 20 Z", c(0xFFC9B87A))
            for (i in 0..3) shape("M${11.6f + i * 1.2f} ${-4 + i * 5.4f} l5.4 -2 l-3.4 6 Z", c(0xFFC2543A))
            dot(-3f, -2.4f, 2.8f, c(0xFFFFD75A)); oval(-3.4f, -2.4f, 0.9f, 2.3f, INK); stroke("M-6.6 -6 L0 -5.4", d, 1.6f); dot(-17.4f, 0.8f, 0.9f, INK); shape("M-15 6 l1.2 2.6 l1.2 -2.4 Z M-10.6 6.2 l1 2.2 l1 -2 Z", WHITE)
            if (fire) at(-7f, 6f, 0.72f, 52f) { glow(-32f, 5f, 17f, c(0xFFFF8A2B), 0.55f); shape("M-21 3 Q-30 -6 -44 0 Q-37 2 -46 7 Q-36 7 -39 12 Q-28 11 -21 6 Z", c(0xFFD9552B)); shape("M-22 4 Q-29 0 -37 4 Q-30 8 -22 5.4 Z", c(0xFFFFC24A)) }
        }
        private fun torch(x: Float, y: Float, q: Float) = g.at(x, y, q) { glow(0f, -9f, 30f, c(0xFFFF9A3D), 0.6f); shape("M-2 14 L-3.4 0 H3.4 L2 14 Z", c(0xFF6E4A2F)); box(-4.4f, -1.6f, 4.4f, 1.6f, c(0xFF8D95A8), 1f); shape("M-5 -1 Q-7 -9 -1 -17 Q0 -11 3 -12 Q7 -6 4.6 -1 Z", c(0xFFFF7A2B)); shape("M-2.6 -1 Q-3.6 -6 0.4 -10.6 Q3.4 -5 2.4 -1 Z", c(0xFFFFE07A)) }

        fun castle() {
            sky(0f to c(0xFF14173A), 0.08f to c(0xFF2A2560), 0.15f to c(0xFF5A3060), 0.3f to c(0xFF2A2238), 1f to c(0xFF120E1C))
            stars((w * 0.35f).toInt(), s, c(0xFFE8E4FF))
            g.glow(x2, 14f, 60f, c(0xFFB9B4F0), 0.4f); g.dot(x2 - 2, 17f, 13f, c(0xFF77739F)); g.dot(x2 - 6, 13f, 2.6f, c(0xFF6A6692)); g.dot(x2 + 3, 20f, 3.4f, c(0xFF6A6692)); g.dot(x2 + 4, 10f, 1.6f, c(0xFF6A6692))
            hill(c(0xFF2C2650), 90f) { 33f + 6 * sin(it / 29f + 1) + 3 * sin(it / 11f) }
            val wall = c(0xFF3A3550); val lit = c(0xFFFFB84A)
            fun tower(x: Float, ww: Float, top: Float, roof: Int?) {
                g.box(x - ww / 2, top, x + ww / 2, s + 14, wall); g.box(x - ww / 2, top, x - ww / 2 + ww * 0.28f, s + 14, lite(wall, 0.09f))
                if (roof != null) { g.shape("M${x - ww * 0.72f} $top L$x ${top - ww * 1.15f} L${x + ww * 0.72f} $top Z", roof); g.shape("M${x - ww * 0.72f} $top L$x ${top - ww * 1.15f} L${x - ww * 0.2f} $top Z", lite(roof, 0.12f)); g.line(x, top - ww * 1.15f, x, top - ww * 1.15f - 5, c(0xFFB9B4DE), 0.8f); g.shape("M$x ${top - ww * 1.15f - 5} l7 2 l-7 2 Z", c(0xFFC2543A)) }
                else { var bx = x - ww / 2 - 1.5f; while (bx < x + ww / 2) { g.box(bx, top - 4, bx + 3.4f, top + 2, wall); bx += 5.6f } }
                g.shape("M${x - 1.8f} ${top + 11} v-4 q1.8 -3 3.6 0 v4 Z", lit); g.glow(x, top + 8, 8f, lit, 0.35f)
            }
            tower(w * 0.045f, 17f, 20f, null); tower(x1 + 6, 13f, 23f, c(0xFF7A2F4A)); tower(w * 0.235f, 15f, 28f, null); tower(w * 0.44f, 14f, 26f, c(0xFF7A2F4A)); tower(w * 0.56f, 20f, 30f, null); tower(w * 0.665f, 12f, 24f, c(0xFF7A2F4A)); tower(w * 0.865f, 15f, 28f, null); tower(x4 + 8, 14f, 24f, c(0xFF7A2F4A))
            var x = -2f; while (x < w) { g.box(x, s - 8, x + 6, s + 2, wall); x += 10f }; g.box(0f, s - 3, w, s + 16, wall)
            g.at(x3 + 4, 26f, 0.92f) { dragonHead(c(0xFF2C7360), true) }
            g.at(w * 0.3f, 12f) { shape("M0 0 Q-3 -5 -9 -3 Q-7 -1 -8 1 Q-5 0 -3.4 2 Q-1.6 0.6 0 2.6 Q1.6 0.6 3.4 2 Q5 0 8 1 Q7 -1 9 -3 Q3 -5 0 0 Z", c(0xFF17142C)) } // a bat
            // the wall between the keys
            var y = s + 8; var row = 0
            while (y < h) { var bx = if (row % 2 == 0) -8f else -20f; while (bx < w) { val ww = rnd(22f, 32f); g.box(bx + 0.7f, y + 0.7f, bx + ww - 0.7f, y + 12.3f, mix(c(0xFF332C45), c(0xFF1E1830), r.nextFloat() * 0.7f + (y / h) * 0.3f), 1.4f); bx += ww }; y += 13f; row++ }
            for (i in 0..7) g.glow(rnd(0f, w), rnd(s + 20, h - 30), 52f, c(0xFFFF8A2B), 0.36f)
            pocketA.let { g.box(0f, it.top - 2, it.right, it.bottom + 2, c(0xFF1D1730)); torch(it.centerX() - 1, it.centerY() + 8, 1f) }
            pocketB.let { g.box(0f, it.top - 2, it.right, it.bottom + 2, c(0xFF1D1730)); g.glow(it.centerX(), it.bottom - 10, 22f, c(0xFFFFC24A), 0.5f); g.at(it.centerX(), it.bottom - 3) { // a treasure and its small keeper
                for (i in 0..8) oval(-8f + i * 2f, -1f - (i % 3) * 2f, 2.6f, 1.6f, if (i % 2 == 0) c(0xFFFFC24A) else c(0xFFE0982E)); at(0f, -12f, 0.72f, flip = true) { dragonHead(c(0xFF8A62C8), false) }; for (i in 0..5) oval(-8f + i * 3.2f, 1f, 2.6f, 1.7f, if (i % 2 == 0) c(0xFFFFD36B) else c(0xFFE0982E)) } }
            pocketC.let { g.box(it.left - 2, it.top - 2, w, it.bottom + 2, c(0xFF1D1730)); torch(it.centerX() + 1, it.centerY() + 8, 1f) }
        }

        // ---- the land of sweets ----

        private fun lolly(x: Float, y: Float, rr: Float, col: Int, stick: Float) = g.at(x, y) {
            line(0f, 0f, 0f, stick, c(0xFFFFFDF8), 2.4f); line(0.7f, 2f, 0.7f, stick, a(c(0xFFC98AA8), 0.5f), 0.8f); dot(0f, 0f, rr, col)
            path.rewind(); for (i in 0..60) { val q = i / 60f; val ang = q * 4.6f * PI; val px = (Math.cos(ang) * rr * 0.92f * q).toFloat(); val py = (Math.sin(ang) * rr * 0.92f * q).toFloat(); if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }; c.drawPath(path, pen(a(WHITE, 0.9f), rr * 0.17f)); arc(0f, 0f, rr * 0.8f, rr * 0.8f, 200f, 60f, WHITE, rr * 0.13f)
        }
        private fun Pen.sweetFace(y: Float) { for (e in listOf(-3.4f, 3.4f)) { dot(e, y, 1.6f, c(0xFF4A1B33)); dot(e + 0.5f, y - 0.6f, 0.55f, WHITE); oval(e * 1.7f, y + 2f, 1.5f, 1f, a(c(0xFFFF6F94), 0.55f)) }; stroke("M-1.8 ${y + 1.4f} q1.8 2.2 3.6 0", c(0xFF4A1B33), 0.9f) }
        private fun Pen.marshmallow(col: Int) { shape("M-9 -11 Q0 -15 9 -11 L9.6 8 Q0 12.4 -9.6 8 Z", col); oval(0f, -11f, 9f, 3f, lite(col, 0.6f)); shape("M6 -11 L9 -11 L9.6 8 L6.4 9.6 Z", a(c(0xFFB0506F), 0.12f)); stroke("M-9.4 0 l-4.4 -4 M9.4 0 l4.6 3 M-4 10.6 v4 M4 10.6 v4", c(0xFFB0506F), 1.3f); sweetFace(-3f) }
        private fun Pen.cupcake(col: Int) { shape("M-9 2 L-6.6 14 H6.6 L9 2 Z", c(0xFFE8A05C)); for (i in -2..2) line(i * 3.4f, 2.6f, i * 2.6f, 13.4f, a(c(0xFF9A5A2A), 0.45f), 0.9f); shape("M-11 3 Q-13 -3 -7 -4 Q-9 -10 -2 -10 Q0 -15 3 -10 Q9 -10 7 -4 Q13 -3 11 3 Q5 6 0 3.4 Q-5 6 -11 3 Z", col); dot(0.6f, -13f, 2.8f, c(0xFFE0386F)); dot(-0.2f, -14f, 0.8f, WHITE); sweetFace(-2.6f) }

        fun candy() {
            sky(0f to c(0xFFE6F4FF), 0.08f to c(0xFFFFEAF3), 0.16f to c(0xFFFFD9E8), 1f to c(0xFFF6BBD3))
            for (i in 0..8) { val x = i * w / 8 + rnd(-12f, 12f); val y = rnd(4f, 15f); for (k in 0..4) g.dot(x + k * 6 - 12, y - (if (k % 2 == 0) 0 else 3), 5.4f, c(if (i % 2 == 0) 0xFFFFFFFF else 0xFFFFDDF0)) }
            hill(c(0xFFFFC9A8), 90f) { 29f + 9 * sin(it / 30f + 2) } // caramel hills with cream on top
            g.path.rewind(); hill(c(0xFFFFF6EA), 90f) { 32f + 7 * sin(it / 30f + 2.2f) + 1.6f * sin(it / 4.4f) }
            hill(c(0xFFD6F0C8), 100f) { 38f + 4 * sin(it / 21f) }
            for (i in 0 until (w / 6).toInt()) g.at(i * 6f + 2, 41f + 3 * sin(i * 6f / 21f), turn = rnd(0f, 180f)) { line(-1.4f, 0f, 1.4f, 0f, l(0xFFFF8FB4, 0xFFFFC24A, 0xFF8AC8FF, 0xFFB08AF0)[i % 4], 1.3f) }
            lolly(x1 - 8, 17f, 9.5f, c(0xFFFF9CBC), 34f); lolly(x1 + 10, 27f, 6.4f, c(0xFFFFCB6B), 22f); lolly(w * 0.985f, 15f, 8.6f, c(0xFFB79CF5), 34f); lolly(w * 0.545f, 32f, 6f, c(0xFF8FD0FF), 20f)
            g.at(x2, 32f, 1.05f) { cupcake(c(0xFFFFB8D2)) }; g.at(x3, 30f, 1f, -6f) { marshmallow(c(0xFFFFFFFF)) }; g.at(x4 - 6, 34f, 0.72f, 8f) { marshmallow(c(0xFFFFD6E6)) }
            // wrapped sweets and sprinkles between the keys
            for (i in 0..150) g.at(rnd(0f, w), rnd(s + 4, h), turn = rnd(0f, 180f)) { val col = l(0xFFFFFFFF, 0xFFE85A8C, 0xFFFFC24A, 0xFF6CC5F0, 0xFF9C7AE8, 0xFF6CCB98)[i % 6]; if (i % 5 == 0) { shape("M-3 0 L-7 -3 V3 Z M3 0 L7 -3 V3 Z", col); dot(0f, 0f, 3.4f, col); arc(0f, 0f, 1.8f, 1.8f, 180f, 90f, WHITE, 0.9f) } else line(-2f, 0f, 2f, 0f, col, 1.9f) }
            pocketA.let { g.at(it.centerX(), it.centerY() + 3, 0.98f) { // an ice cream that smiles
                shape("M-7.6 2 L0 21 L7.6 2 Z", c(0xFFEBA860)); stroke("M-4.6 8 L2 15 M-1.6 3 L4.6 9 M4.6 8 L-2 15 M1.6 3 L-4.6 9", c(0xFFC07A34), 0.9f); shape("M-9.6 2 Q-11 -4 -8 -7 Q-8 -17 0 -17 Q8 -17 8 -7 Q11 -4 9.6 2 q-2.4 3.4 -4.8 0 q-2.4 3.4 -4.8 0 q-2.4 3.4 -4.8 0 q-2.4 3 -4.8 0 Z", c(0xFFFFFFFF)); dot(1f, -18f, 2.8f, c(0xFFE0386F)); sweetFace(-6f) } }
            pocketB.let { g.at(it.centerX(), it.bottom - 14, 0.96f) { marshmallow(c(0xFFFFFFFF)) } }
            pocketC.let { g.at(it.centerX(), it.bottom - 15, 0.9f) { cupcake(c(0xFFC9B0FF)) } }
        }

        // ---- the good robot ----

        private fun Pen.robot(body: Int, glowCol: Int) {
            stroke("M0 -19 V-24", c(0xFF8FA0B5), 1.6f); glow(0f, -25.6f, 8f, glowCol, 0.6f); dot(0f, -25.6f, 2.4f, glowCol)
            box(-15.4f, -12f, -11f, -4f, c(0xFF8A97A8), 1.4f); box(11f, -12f, 15.4f, -4f, c(0xFF8A97A8), 1.4f)
            box(-12.4f, -19f, 12.4f, 2f, body, 6f); box(-12.4f, -19f, 12.4f, -13f, a(WHITE, 0.12f), 6f); box(-9.6f, -15.4f, 9.6f, -2.4f, c(0xFF0E2126), 4f)
            for (e in listOf(-4.4f, 4.4f)) { glow(e, -9.6f, 5.4f, glowCol, 0.6f); box(e - 1.9f, -12.2f, e + 1.9f, -7.2f, glowCol, 1.7f) }; stroke("M-3 -5 q3 2 6 0", glowCol, 1.1f)
            box(-3.4f, 2f, 3.4f, 4f, c(0xFF6A7788)); shape("M-9 4 H9 L10.4 18 H-10.4 Z", body); box(-5.4f, 6.4f, 5.4f, 12.4f, c(0xFF0E2126), 1.4f); stroke("M-4 9.6 h2 l1 -2 l1.6 4 l1 -2 h2.4", glowCol, 0.8f); for (e in listOf(-7.6f, 7.6f)) dot(e, 6f, 0.9f, a(Color.BLACK, 0.4f))
        }
        private fun gear(x: Float, y: Float, rr: Float, col: Int, turn: Float) = g.at(x, y, turn = turn) { val n = 9; for (i in 0 until n) at(0f, 0f, turn = i * 360f / n) { box(-rr * 0.16f, -rr * 1.24f, rr * 0.16f, -rr * 0.8f, col, rr * 0.05f) }; dot(0f, 0f, rr, col); ring(0f, 0f, rr * 0.74f, rr * 0.74f, a(Color.BLACK, 0.25f), rr * 0.09f); dot(0f, 0f, rr * 0.34f, c(0xFF1A2230)); arc(0f, 0f, rr * 0.94f, rr * 0.94f, 200f, 80f, a(WHITE, 0.25f), rr * 0.07f) }

        fun robot() {
            sky(0f to c(0xFF2A3546), 0.15f to c(0xFF222C3B), 1f to c(0xFF141922))
            for (x in 0..(w / 56).toInt()) { val px = x * 56f; g.line(px, 0f, px, s + 4, a(Color.BLACK, 0.3f), 1f); g.line(px + 1, 0f, px + 1, s + 4, a(WHITE, 0.06f), 0.8f); for (y in listOf(4f, s - 4)) { g.dot(px + 4, y, 1.1f, c(0xFF566479)); g.dot(px + 52, y, 1.1f, c(0xFF566479)) } }
            // pipes and wires
            for ((y, col, q) in listOf(Triple(7f, 0xFF3E4C60, 5f), Triple(38f, 0xFF6E4A34, 4f))) { g.line(0f, y, w, y, c(col), q); g.line(0f, y - q * 0.25f, w, y - q * 0.25f, a(WHITE, 0.14f), q * 0.2f); for (i in 0..(w / 74).toInt()) g.box(i * 74f + 20, y - q * 0.8f, i * 74f + 25, y + q * 0.8f, lite(c(col), 0.12f), 1f) }
            gear(x1 - 7, 28f, 11f, c(0xFF8A5A34), 8f); gear(x1 + 10, 14f, 7.4f, c(0xFF667389), 20f); gear(x4 + 6, 30f, 12f, c(0xFF667389), 4f); gear(x4 - 9, 14f, 7f, c(0xFF8A5A34), 12f); gear(w * 0.545f, 42f, 10f, c(0xFF46546A), 0f)
            g.at(x2, 36f, 0.98f) { robot(c(0xFF4E7AA0), c(0xFF4DEBB5)) }
            g.at(x3, 25f) { // a pressure gauge with an eye for work
                ring(0f, 0f, 12.6f, 12.6f, c(0xFF7D6A48), 3f); dot(0f, 0f, 11f, c(0xFF1B2A33)); arc(0f, 0f, 8f, 8f, 150f, 130f, c(0xFF38A585), 2.2f); arc(0f, 0f, 8f, 8f, 290f, 90f, c(0xFFC84B34), 2.2f); line(0f, 0f, 5f, -5f, c(0xFFFFD9A0), 1.5f); dot(0f, 0f, 2f, c(0xFFFFD9A0)) }
            // printed circuits in the gaps
            for (i in 0..70) { val x = rnd(0f, w); val y = rnd(s + 4, h - 10); val col = a(l(0xFF4DEBB5, 0xFF3A9C88, 0xFFFFB02E)[i % 3], 0.6f); val dx = rnd(16f, 60f); val dy = if (r.nextBoolean()) 9f else -9f; g.stroke("M$x $y h$dx l9 $dy h${dx * 0.6f}", col, 1.2f); g.dot(x, y, 2f, col); g.dot(x + dx * 1.6f + 9, y + dy, 2f, col) }
            pocketA.let { g.at(it.centerX(), it.centerY() + 8, 0.72f) { robot(c(0xFFE0883A), c(0xFF6BE3FF)) } }
            pocketB.let { g.at(it.centerX(), it.bottom - 13, 0.72f) { robot(c(0xFF7C6AC0), c(0xFFFFC24A)) } }
            pocketC.let { g.at(it.centerX(), it.bottom - 10) { // a dog of tin
                stroke("M-8 -2 q-4 -3 -2 -7", c(0xFF9FB0C4), 1.4f); box(-8f, -4f, 7f, 4f, c(0xFF5E8AA8), 2.6f); for (e in listOf(-6f, 4f)) box(e, 3f, e + 3, 9f, c(0xFF7D8CA0), 1f); box(-1f, -16f, 10f, -5f, c(0xFF6FA0C0), 3f); box(1f, -13.4f, 8.4f, -8.4f, c(0xFF0E2126), 2f); dot(3f, -11f, 1.2f, c(0xFF4DEBB5)); dot(6.6f, -11f, 1.2f, c(0xFF4DEBB5)); shape("M-1 -15 l-3 -4 l5 1 Z M9 -16 l3 -3 l0 5 Z", c(0xFF7D8CA0)) } }
        }

        // ---- dinosaurs ----

        private fun Pen.longNeck(col: Int) {
            val d = dark(col, 0.16f); shape("M30 22 Q28 8 14 8 Q4 8 1 0 Q-2 -14 -8 -17 Q-13 -20 -19 -16 Q-24 -13 -20 -10 Q-15 -9 -13 -9 Q-9 -6 -8 4 Q-8 14 -8 24 H34 Q46 22 54 12 Q42 18 30 22 Z", col)
            for (i in 0..4) oval(-3f + i * 6f, 6f + (if (i < 1) -4 else 5), 2.2f, 1.7f, a(d, 0.8f)); dot(-14f, -14.6f, 1.9f, WHITE); dot(-14.5f, -14.4f, 1.1f, INK); stroke("M-20 -11.6 q3 0.8 5 -0.8", a(INK, 0.7f), 0.8f); oval(-11.4f, -11.6f, 1.6f, 1f, a(c(0xFFFF7A6B), 0.6f))
        }
        private fun Pen.babyRex(col: Int) {
            val b = lite(col, 0.45f); shape("M4 12 Q12 14 16 6 Q12 7 8 2 Z", col); shape("M-8 14 Q-10 2 -6 -2 L6 -2 Q11 4 8 14 Z", col); shape("M-5 14 Q-6 5 -3 2 H2 Q5 6 4 14 Z", b); shape("M-11 -4 Q-13 -9 -9 -11 Q-8 -18 0 -18 Q9 -18 9 -8 Q9 -1 0 -1 Q-8 0 -11 -4 Z", col)
            for (i in 0..3) shape("M${2 + i * 2.6f} ${-18.4f + i * i * 0.9f} l3.4 -2.4 l0.4 4 Z", dark(col, 0.25f)); eyes(-2f, -11f, 7f, 2.5f, -0.2f); stroke("M-10 -5.6 Q-4 -2.6 4 -5", INK, 0.9f); shape("M-8 -5 l1 2 l1 -1.6 Z M-4.6 -4.2 l1 2 l1 -1.8 Z", WHITE); stroke("M-6 3 l-3.4 1.4 M4 3 l3 1.8", dark(col, 0.2f), 1.8f); box(-7f, 13f, -1f, 17f, dark(col, 0.1f), 1.6f); box(1.6f, 13f, 7.6f, 17f, dark(col, 0.1f), 1.6f)
        }
        private fun palm(x: Float, y: Float, q: Float) = g.at(x, y, q) { stroke("M0 0 Q3 -10 1 -21", c(0xFFC08A56), 2.8f); for (k in listOf(-160f, -125f, -80f, -40f, -10f)) at(1f, -21f, turn = k) { shape("M0 0 Q7 -4.4 14 1 Q7 -0.4 0 0 Z", if (k < -90) c(0xFF7CC48A) else c(0xFF5FB077)) }; dot(0f, -19.6f, 1.6f, c(0xFFA9713F)); dot(2.6f, -19.2f, 1.6f, c(0xFFA9713F)) }

        fun dinos() {
            sky(0f to c(0xFFFFE2B8), 0.08f to c(0xFFFFEFD0), 0.16f to c(0xFFFFF0CF), 1f to c(0xFFE6CB94))
            g.glow(w * 0.52f, 22f, 60f, c(0xFFFFC46E), 0.6f); g.dot(w * 0.52f, 20f, 10f, c(0xFFFFCF8A))
            g.at(w * 0.655f, s + 1) { shape("M-34 0 L-9 -30 Q0 -26 9 -30 L36 0 Z", c(0xFFDDA27A)); shape("M9 -30 L36 0 H12 Q4 -14 2 -28 Z", c(0xFFCC8D66)); shape("M-9 -30 Q0 -26 9 -30 L7 -23 L4 -26 L1 -19 L-2 -26 L-5 -22 Z", c(0xFFFF9A5C)); for (i in 0..3) dot(3f + i * 6, -34f - i * 3.4f, 3.4f + i * 0.8f, a(c(0xFFE9CDB4), 0.95f)) }
            hill(c(0xFFCDE0A4), 90f) { 37f + 4 * sin(it / 33f) }; hill(c(0xFFB9D694), 100f) { 42f + 3 * sin(it / 19f + 1) }
            palm(x1 - 10, 43f, 1f); palm(w * 0.985f, 44f, 1.1f); palm(w * 0.29f, 44f, 0.75f)
            g.at(x2 - 6, 24f, 0.94f) { longNeck(c(0xFF8CC7A2)) }; g.at(x3 + 1, 31f, 0.98f) { babyRex(c(0xFFF2A06B)) }
            g.at(x1 + 8, 16f, 1.05f) { shape("M0 0 Q-8 -9 -19 -5 Q-12 -3 -9 1 Q-4 2 -1 4 Q3 2 8 1 Q12 -4 18 -6 Q8 -9 2 0 Z", c(0xFFC59AD0)); shape("M-2 1 Q-2 -4 1 -5 L4 -9 L3.4 -4.6 L9 -3.6 L3 -1.6 Q2 3 -2 6 Z", c(0xFFAF80BE)); dot(2f, -3.6f, 0.8f, INK) } // a flying one
            g.at(x4 - 6, 36f, 0.72f) { babyRex(c(0xFF9BB4E8)) }
            // sand with bones, footprints and shells
            for (i in 0..60) g.at(rnd(0f, w), rnd(s + 6, h), turn = rnd(0f, 360f)) { val col = a(c(0xFFB08A52), 0.75f); when (i % 4) { 0 -> { line(-4f, 0f, 4f, 0f, c(0xFFFFFAEC), 2.4f); for (e in listOf(-4.4f, 4.4f)) { dot(e, -1.4f, 1.7f, c(0xFFFFFAEC)); dot(e, 1.4f, 1.7f, c(0xFFFFFAEC)) } }; 1 -> { oval(0f, 1.6f, 2f, 2.4f, col); for (k in -1..1) at(k * 2f, -1.6f, turn = k * 22f) { oval(0f, -0.8f, 0.9f, 2f, col) } }; 2 -> { for (k in 1..3) arc(0f, 0f, k * 1.3f, k * 1.3f, k * 60f, 250f, col, 0.9f) }; else -> oval(0f, 0f, 2f, 1.3f, a(c(0xFF8FBF7E), 0.9f)) } }
            pocketA.let { g.at(it.centerX(), it.centerY() + 2, 0.95f) { babyRex(c(0xFF77C08A)) } }
            pocketB.let { g.at(it.centerX(), it.bottom - 11) { shape("M-9 4 Q-10 -9 0 -14 Q10 -9 9 4 Q5 10 0 10 Q-5 10 -9 4 Z", c(0xFFFFF6E0)); for ((x, y) in listOf(-5f to 3f, 5f to 1f, 1f to 6f, -2f to -8f)) oval(x, y, 1.6f, 1.3f, c(0xFF7CC48A)); shape("M-9 -2 l3 2.4 l3 -3 l3 3 l3 -3 l3 3 l3 -2.4 V-4 Q8 -10 0 -13 Q-8 -10 -9 -4 Z", c(0xFFFFF0D2)); stroke("M-9 -2 l3 2.4 l3 -3 l3 3 l3 -3 l3 3 l3 -2.4", INK, 0.9f); eyes(0f, 3.4f, 6f, 1.9f) } }
            pocketC.let { g.at(it.centerX() + 1, it.bottom - 11, 0.62f) { // three horns
                shape("M-14 14 Q-16 0 -6 -4 Q-12 -12 -4 -20 Q8 -26 16 -16 Q22 -6 14 2 V14 Z", c(0xFFE89AA8)); shape("M-14 -2 Q-16 -12 -4 -14 Q8 -14 8 -4 Q6 6 -6 6 Q-16 6 -14 -2 Z", c(0xFFF7BCC4)); shape("M-9 -12 l-5 -10 l8 8 Z M2 -13 l3 -11 l4 12 Z M-13 -1 l-5 -5 l6 0 Z", c(0xFFFFFAEC)); dot(-4f, -5f, 2.4f, WHITE); dot(-4.6f, -4.8f, 1.4f, INK); stroke("M-11 2 q4 2.6 8 0.4", INK, 1.2f) } }
        }

        // ---- the forest that glows ----

        private fun shroom(x: Float, y: Float, q: Float, cap: Int, face: Boolean) = g.at(x, y, q) {
            glow(0f, -14f, 26f, cap, 0.42f); shape("M-3.4 0 Q-2 -7 -3 -12 H3 Q2 -7 3.4 0 Z", c(0xFFB9A98E)); shape("M-12 -9 Q-12 -22 0 -23 Q12 -22 12 -9 Q0 -5 -12 -9 Z", cap); shape("M-10.4 -8.8 Q0 -5.6 10.4 -8.8 Q0 -12 -10.4 -8.8 Z", lite(cap, 0.45f)); for ((dx, dy, rr) in listOf(Triple(-5f, -16f, 1.9f), Triple(1f, -19.4f, 1.6f), Triple(6f, -14.6f, 1.7f))) dot(dx, dy, rr, a(WHITE, 0.45f))
            if (face) { dot(-1.4f, -5.4f, 0.7f, INK); dot(1.4f, -5.4f, 0.7f, INK); stroke("M-0.8 -3.6 q0.8 0.7 1.6 0", INK, 0.5f) }
        }
        /** A leaf spirit: a drop of light in a leaf hood, with a bell. */
        private fun Pen.sprite(col: Int) {
            glow(0f, 0f, 20f, col, 0.55f); shape("M-7 2 Q-8 -5 0 -9 Q8 -5 7 2 Q7 10 0 11 Q-7 10 -7 2 Z", lite(col, 0.55f)); shape("M-8.4 1 Q-9 -9 3 -17 Q3 -11 8.4 1 Q4 -4.4 0 -4.4 Q-4 -4.4 -8.4 1 Z", c(0xFF4F9E5A)); stroke("M2 -14 Q-1 -9 0 -4.6", c(0xFF2F6E3E), 0.8f)
            for (e in listOf(-2.8f, 2.8f)) { oval(e, 1.4f, 1.1f, 1.6f, INK); oval(e * 1.6f, 4f, 1.3f, 0.8f, a(c(0xFFFF8F7A), 0.8f)) }; stroke("M-1 4.4 q1 0.9 2 0", INK, 0.7f); stroke("M-6 7 q-4 0 -4 -4 M6 7 q4 1 5 -3", lite(col, 0.4f), 1.6f)
        }

        fun glowwood() {
            sky(0f to c(0xFF0C2529), 0.12f to c(0xFF154046), 0.2f to c(0xFF123338), 0.6f to c(0xFF0B1E1C), 1f to c(0xFF07130F))
            g.glow(w * 0.5f, 26f, 130f, c(0xFF3FB8A0), 0.32f)
            for (layer in 0..1) { val col = if (layer == 0) c(0xFF123A3C) else c(0xFF0A2226); var x = rnd(-10f, 4f); while (x < w) { val q = rnd(4f, 9f) * (1 + layer * 0.5f); g.shape("M$x 0 Q${x + q * 0.3f} ${s * 0.6f} ${x - q * 0.7f} ${s + 20} H${x + q * 1.8f} Q${x + q * 0.8f} ${s * 0.6f} ${x + q} 0 Z", col); g.stroke("M${x + q * 0.6f} ${s * 0.3f} q${q * 1.6f} -4 ${q * 2.4f} -12", col, q * 0.3f); x += rnd(26f, 46f) * (1 + layer * 0.9f) } }
            var x = -10f; while (x < w + 10) { val q = rnd(10f, 16f); g.oval(x, -2f, q * 1.4f, q * 0.7f, c(0xFF0A2424)); x += q * 1.4f }
            hill(c(0xFF0C2A22), 100f) { 41f + 3 * sin(it / 17f) }
            shroom(x1 - 6, s + 1, 1.15f, c(0xFF2A8A8C), true); shroom(x1 + 11, s + 2, 0.7f, c(0xFF8A4E9C), false); shroom(x3 + 11, s + 2, 1f, c(0xFFA8485A), true); shroom(x3 - 8, s + 2, 0.66f, c(0xFF2A8A8C), false); shroom(w * 0.99f, s + 2, 1.2f, c(0xFF8A4E9C), true); shroom(w * 0.57f, s + 2, 0.7f, c(0xFFA8485A), false); shroom(w * 0.025f, s + 2, 0.8f, c(0xFFA8485A), false)
            g.at(x2 - 1, 29f, 1.05f, -6f) { sprite(c(0xFF6FAF8A)) }
            g.at(x4 - 7, 17f) { // an owl on a branch
                line(-14f, 10f, 18f, 9f, c(0xFF07191A), 2.6f); shape("M-7 9 Q-9 -8 -6 -11 L-3 -8.6 H3 L6 -11 Q9 -8 7 9 Z", c(0xFF6A4F3C)); shape("M-4 9 Q-5 1 0 0 Q5 1 4 9 Z", c(0xFF8A6C50)); for (e in listOf(-3f, 3f)) { dot(e, -4f, 3f, c(0xFFD9C08A)); dot(e, -4f, 1.6f, INK) }; shape("M-1 -2 h2 l-1 2.4 Z", c(0xFFF0A040)) }
            for (i in 0..(w / 4).toInt()) { val fx = rnd(0f, w); val fy = rnd(2f, h); val q = rnd(0.7f, 1.5f); val col = if (i % 3 == 0) c(0xFF8CF5D0) else c(0xFFF2E58A); g.glow(fx, fy, q * 5, col, 0.55f); g.dot(fx, fy, q * 0.8f, lite(col, 0.5f)) }
            // roots and ferns between the keys
            for (i in 0..34) { val fx = rnd(0f, w); val fy = rnd(s + 10, h); g.at(fx, fy, turn = rnd(-40f, 40f)) { val col = l(0xFF2E7A4A, 0xFF3F9A5E, 0xFF1F5E48)[i % 3]; stroke("M0 0 Q2 -10 0 -20", col, 1.2f); for (k in 1..5) { stroke("M0 ${-k * 3.4f} l${6 - k * 0.8f} -3 M0 ${-k * 3.4f} l${-6 + k * 0.8f} -3", col, 1.3f) } } }
            pocketA.let { g.at(it.centerX(), it.centerY() + 2, 1.05f) { sprite(c(0xFF8CF0B8)) } }
            pocketB.let { shroom(it.centerX() + 1, it.bottom, 1.02f, c(0xFFE0566E), true); shroom(it.left + 4, it.bottom + 1, 0.5f, c(0xFF59D9E8), false) }
            pocketC.let { shroom(it.centerX() + 3, it.bottom + 1, 0.62f, c(0xFF59D9E8), false); g.at(it.centerX(), it.top + 17, 0.86f, 8f) { sprite(c(0xFFF2D06B)) } }
        }

        // ---- the wizard's room ----

        private fun bottle(x: Float, y: Float, q: Float, col: Int, round: Boolean) = g.at(x, y, q) {
            glow(0f, -6f, 14f, col, 0.35f); if (round) { dot(0f, -7f, 7f, a(c(0xFFBFD6F0), 0.35f)); c.save(); c.clipRect(-8f, -8f, 8f, 1f); dot(0f, -7f, 6.2f, col); c.restore() } else { shape("M-2.4 -15 V-10 L-6.6 -1.4 Q-6.6 0 -5 0 H5 Q6.6 0 6.6 -1.4 L2.4 -10 V-15 Z", a(c(0xFFBFD6F0), 0.35f)); shape("M-4.4 -6 L-6 -1.6 Q-6 -0.6 -5 -0.6 H5 Q6 -0.6 6 -1.6 L4.4 -6 Z", col) }
            box(-2.2f, -18f, 2.2f, -13f, a(c(0xFFBFD6F0), 0.35f), 0.8f); box(-2.8f, -20f, 2.8f, -17f, c(0xFF8A5F3C), 0.8f); dot(-2.4f, -5f, 0.9f, a(WHITE, 0.6f)); dot(1.6f, -3f, 0.7f, a(WHITE, 0.6f)); arc(0f, -7f, 5f, 5f, 190f, 50f, a(WHITE, 0.5f), 0.9f)
        }
        /** A frog who studies magic. */
        private fun Pen.wizardFrog() {
            shape("M-13 18 Q-13 4 0 3 Q13 4 13 18 Z", c(0xFF6A4FC0)); dot(0f, 8.4f, 1.3f, c(0xFFE2B659)); dot(0f, 13f, 1.3f, c(0xFFE2B659))
            shape("M-12 -1 Q-13 -8 -7 -9 Q0 -11 7 -9 Q13 -8 12 -1 Q10 6 0 6 Q-10 6 -12 -1 Z", c(0xFF5FA85A)); shape("M-9 1.6 Q0 5.6 9 1.6 Q7 5.6 0 5.6 Q-7 5.6 -9 1.6 Z", c(0xFFA8CF7A)); for (e in listOf(-6.4f, 6.4f)) { dot(e, -8f, 4.4f, c(0xFF5FA85A)); dot(e, -8f, 3.2f, WHITE); oval(e + 0.4f, -7.7f, 1.7f, 1.5f, INK); dot(e + 1f, -8.6f, 0.6f, WHITE) }; stroke("M-8.6 0.6 Q0 4 8.6 0.6", INK, 0.9f)
            shape("M-15 -10 Q0 -15 15 -10 Q15 -7.4 0 -10.6 Q-15 -7.4 -15 -10 Z M-9.6 -11.6 Q-4 -24 8 -30 Q5 -22 9.6 -11.6 Q0 -14.6 -9.6 -11.6 Z", c(0xFF54409A)); shape("M-9 -12.8 Q0 -16 8.6 -13 L9.6 -11.4 Q0 -14.6 -9.6 -11.4 Z", c(0xFFE2B659)); c.drawPath(star(1f, -20f, 2.8f, 1.1f, 5), fill(c(0xFFE2B659)))
        }
        private fun candle(x: Float, y: Float, tall: Float) = g.at(x, y) { glow(0f, -tall - 4, 18f, c(0xFFFFB84A), 0.55f); box(-2.6f, -tall, 2.6f, 0f, c(0xFFA8977A), 1f); shape("M-2.6 ${-tall} h5.2 v3 q-1 2 -2 0 q-1.6 1.6 -3.2 0 Z", c(0xFFC9B894)); shape("M0 ${-tall - 9} Q3.4 ${-tall - 4} 0 ${-tall - 1} Q-3.4 ${-tall - 4} 0 ${-tall - 9} Z", c(0xFFFFC95A)) }

        fun wizard() {
            sky(0f to c(0xFF2A1A4E), 0.15f to c(0xFF22153F), 1f to c(0xFF150D2B))
            // a round window on the night
            g.at(w * 0.5f, 16f) { dot(0f, 0f, 24f, c(0xFF4A3460)); dot(0f, 0f, 21f, c(0xFF141B46)); for (i in 0..16) dot(rnd(-17f, 17f), rnd(-12f, 14f), rnd(0.4f, 1f), a(WHITE, 0.7f)); line(0f, -20f, 0f, 21f, c(0xFF4A3460), 1.8f); line(-21f, 0f, 21f, 0f, c(0xFF4A3460), 1.8f) }
            for ((x0, x9) in listOf(0f to w * 0.42f, w * 0.58f to w)) { g.box(x0, s - 4, x9, s + 1, c(0xFF5E3D30)); g.box(x0, s - 4, x9, s - 3, c(0xFF7A5240)); g.box(x0, s + 1, x9, s + 5, a(Color.BLACK, 0.35f)) }
            val leather = l(0xFF7A3450, 0xFF35597F, 0xFF57418A, 0xFF326657, 0xFF7C4E38)
            fun books(from: Float, n: Int) { var x = from; for (i in 0 until n) { val bw = rnd(4f, 7f); val bh = rnd(18f, 28f); val col = leather[r.nextInt(5)]; g.box(x, s - 4 - bh, x + bw, s - 4, col, 0.8f); g.box(x, s - 4 - bh * 0.82f, x + bw, s - 4 - bh * 0.76f, c(0xFFA8843E)); g.box(x, s - 4 - bh * 0.24f, x + bw, s - 4 - bh * 0.18f, c(0xFFA8843E)); g.box(x, s - 4 - bh, x + 1, s - 4, a(WHITE, 0.14f)); x += bw + 0.4f } }
            books(1f, 6); books(x1 + 14, 4); books(x2 - 44, 4); books(w * 0.6f, 5); books(x3 + 16, 7); books(w - 14, 3)
            bottle(x1 - 5, s - 4, 1.2f, c(0xFF2F9A74), true); bottle(x1 + 8, s - 4, 1f, c(0xFFB04A86), false)
            g.at(x2, 32f, 0.92f) { wizardFrog() }; candle(x2 + 20, s - 4, 11f)
            g.at(x3 - 1, 27f) { glow(0f, 0f, 24f, c(0xFF8F7BFF), 0.5f); shape("M-8 14 Q-6 8 0 8 Q6 8 8 14 Z", c(0xFFA8843E)); dot(0f, 0f, 11f, c(0xFF5F4FB4)); g.c.save(); at(0f, 0f) { oval(-2f, 3f, 7f, 3f, a(c(0xFFFF8FD0), 0.35f)); oval(3f, -3f, 5f, 2.4f, a(c(0xFF6BE3FF), 0.35f)) }; g.c.restore(); arc(0f, 0f, 8f, 8f, 195f, 55f, a(WHITE, 0.7f), 1.6f) }
            candle(x4 - 6, s - 4, 14f); bottle(x4 + 8, s - 4, 1.05f, c(0xFFC07A2C), false)
            // stars, moons and signs drawn in gold dust on the wall
            for (i in 0..90) { val x = rnd(0f, w); val y = rnd(s + 8, h); val col = a(c(0xFFE2B659), rnd(0.25f, 0.55f)); when (i % 4) { 0 -> g.c.drawPath(g.star(x, y, 3.6f, 1.4f, 5, rnd(0f, 90f)), g.fill(col)); 1 -> { g.dot(x, y, 3f, col); g.dot(x + 1.2f, y - 0.8f, 2.6f, c(0xFF1C1238)) }; 2 -> g.dot(x, y, 0.9f, col); else -> sparkle(x, y, 2.6f, c(0xFF6A54B8)) } }
            pocketA.let { g.at(it.centerX(), it.centerY() + 8, 0.82f) { wizardFrog() } }
            pocketB.let { bottle(it.centerX(), it.bottom - 1, 1.25f, c(0xFFFF7FB0), true); sparkle(it.centerX() + 4, it.top + 9, 4.4f, c(0xFFFFE08A)) }
            pocketC.let { g.at(it.centerX(), it.bottom - 12) { // a kettle that boils over
                glow(0f, -6f, 22f, c(0xFF59D9A0), 0.6f); stroke("M-6 9 l-2 4 M6 9 l2 4", c(0xFF3A344E), 2f); dot(0f, 1f, 9.6f, c(0xFF4A4462)); box(-9.6f, -9f, 9.6f, -5f, c(0xFF5F587C), 2f); shape("M-8 -9 Q-7 -15 -2 -12 Q1 -18 4 -12 Q8 -13 8 -9 Z", c(0xFF59D9A0)); dot(-4f, -19f, 2f, c(0xFF8CF5C8)); dot(3f, -23f, 1.4f, c(0xFF8CF5C8)); eyes(0f, 0f, 7f, 2f); arc(0f, 1f, 7.4f, 7.4f, 200f, 40f, a(WHITE, 0.4f), 1.2f) } }
        }

        // ---- ink and a red sun ----

        private fun Pen.ninja(peek: Boolean) {
            val b = c(0xFF26222B); val hi = c(0xFF4A4453)
            if (!peek) { shape("M5 2 Q14 -3 21 1 Q14 1 20 6 Q11 6 5 5 Z", c(0xFFD94A36)); stroke("M-4 8 L-13 12 L-18 8 M3 9 L9 15 L16 14", b, 3.4f); shape("M-6 -2 L6 -1 L5 11 L-5 11 Z", b); stroke("M-5 1 L-13 -2 L-16 -8 M5 2 L12 7", b, 3f); box(-6f, 6.4f, 6f, 8.8f, c(0xFFD94A36)); line(5f, -8f, 14f, -17f, c(0xFF8A8494), 1.3f); line(3.4f, -6.4f, 6.4f, -9.4f, hi, 2.2f) }
            else { shape("M-13 22 Q-13 6 0 5 Q13 6 13 22 Z", b); box(-11f, 13f, 11f, 16f, c(0xFFD94A36)) }
            dot(0f, -6f, 9.4f, b); arc(0f, -6f, 8f, 8f, 200f, 50f, hi, 1.2f); shape("M-8.6 -8.4 Q0 -11 8.6 -8.4 Q9 -4 7 -3 Q0 -5 -7 -3 Q-9 -4 -8.6 -8.4 Z", c(0xFFFFDDBB)); for (e in listOf(-3.6f, 3.6f)) { oval(e, -6f, 1.5f, 1.9f, INK); dot(e + 0.5f, -6.7f, 0.6f, WHITE) }; stroke("M-6 -9 l4 1 M6 -9 l-4 1", INK, 1.1f); shape("M8 -9 Q15 -14 18 -9 Q14 -9 17 -5 Q12 -5 8.6 -7 Z", c(0xFFD94A36)); shape("M-9 -10.4 Q0 -13 9 -10.4 L9 -8.6 Q0 -11.4 -9 -8.6 Z", c(0xFFD94A36))
        }
        private fun bamboo(x: Float, y0: Float, y1: Float, q: Float, alpha: Float) { val col = a(c(0xFF4A4A44), alpha); var y = y1; while (y > y0) { g.line(x, y, x + 0.6f, y - 15 * q, col, 3.2f * q); g.line(x - 2.2f * q, y - 15.6f * q, x + 2.8f * q, y - 15.6f * q, a(c(0xFF4A4A44), alpha * 0.9f), 0.9f); if (r.nextInt(3) > 0) g.at(x, y - 12 * q, q, if (r.nextBoolean()) rnd(-60f, -10f) else rnd(190f, 240f)) { shape("M0 0 Q8 -3.4 17 0 Q8 2.4 0 0 Z", col); at(2f, 1f, turn = 28f) { shape("M0 0 Q6 -3 13 0 Q6 2 0 0 Z", col) } }; y -= 16.4f * q } }

        fun ninja() {
            sky(0f to c(0xFFF9F3E4), 0.16f to c(0xFFF5EBD6), 1f to c(0xFFE6D8BC))
            g.dot(x3 - 2, 22f, 18f, c(0xFFEE8A72)); g.dot(x3 - 2, 22f, 16.4f, c(0xFFEA765E))
            for ((base, col, f) in listOf(Triple(30f, 0xFFDCD8CC, 41f), Triple(36f, 0xFFC4C0B6, 29f), Triple(41f, 0xFFA9A59C, 23f))) { g.fill(Color.BLACK); g.path.rewind(); g.path.moveTo(0f, s + 20); var x = 0f; while (x < w + 4) { val n = ThemeArt.noise(x / f, base, 4); g.path.lineTo(x, base - 16 * n * n * 1.6f - 2); x += 3 }; g.path.lineTo(w, s + 20); g.path.close(); g.p.shader = android.graphics.LinearGradient(0f, base - 18, 0f, base + 20, c(col), a(c(col), 0.05f), android.graphics.Shader.TileMode.CLAMP); g.c.drawPath(g.path, g.p); g.p.shader = null }
            for (i in 0..2) { val y = 14f + i * 11; g.stroke("M${w * (0.44f + i * 0.05f)} $y q14 -5 26 0 t30 0", a(WHITE, 0.85f), 2.6f) }
            bamboo(w * 0.012f, -4f, s + 8, 1f, 0.5f); bamboo(w * 0.985f, -4f, s + 8, 1.05f, 0.5f); bamboo(w * 0.94f, 8f, s + 8, 0.7f, 0.35f)
            g.at(x1 + 3, s + 4) { // the gate on the hill
                val red = c(0xFFC8503C); line(-10f, 0f, -9f, -24f, red, 2.8f); line(10f, 0f, 9f, -24f, red, 2.8f); line(-11f, -18f, 11f, -18f, red, 1.9f); shape("M-16 -29 Q0 -25 16 -29 L14 -24 Q0 -22 -14 -24 Z", red); shape("M-17 -31 Q0 -27 17 -31 L16 -28.6 Q0 -24.6 -16 -28.6 Z", c(0xFF5A4A48)) }
            g.at(x2 + 2, 27f, 0.92f, -6f) { ninja(false) }; g.at(x3 + 25, 11f, turn = 20f) { c.drawPath(star(0f, 0f, 5f, 1.7f, 4), fill(c(0xFF6A646E))); dot(0f, 0f, 1.1f, c(0xFFF5EBD6)) }
            for (i in 0..46) { val x = rnd(0f, w); val y = rnd(2f, h); g.at(x, y, turn = rnd(0f, 360f)) { shape("M0 0 Q2.6 -3 5 0 Q2.6 1.8 0 0 Z", a(if (i % 3 == 0) c(0xFFE0705A) else c(0xFFF0A79A), 0.9f)) } }
            for (i in 0 until (w / 34).toInt()) bamboo(i * 34f + rnd(8f, 20f), s + 20, h + 10, rnd(0.8f, 1.1f), 0.42f)
            pocketA.let { g.at(it.centerX() - 1, it.centerY() + 7, 0.88f) { ninja(true) } }
            pocketB.let { g.at(it.centerX(), it.centerY() + 6) { line(0f, -24f, 0f, -15f, c(0xFF5A4A48), 1f); glow(0f, -2f, 20f, c(0xFFFF9A5C), 0.5f); box(-4f, -16f, 4f, -13.6f, c(0xFF3A3238), 0.8f); shape("M-5 -13 Q-11 -4 -5 5 H5 Q11 -4 5 -13 Z", c(0xFFE0604A)); for (i in -1..2) stroke("M${-8.4f + kotlin.math.abs(i - 0.5f)} ${-6.6f + i * 3.6f} H${8.4f - kotlin.math.abs(i - 0.5f)}", a(c(0xFF8A2A20), 0.5f), 0.7f); box(-4f, 5f, 4f, 7.4f, c(0xFF3A3238), 0.8f); line(0f, 7f, 0f, 13f, c(0xFFC8321F), 1.4f); eyes(0f, -4f, 6f, 1.7f) } }
            pocketC.let { g.at(it.centerX() + 1, it.centerY() + 7, 0.88f, flip = true) { ninja(true) } }
        }

        // ---- the house of cats ----

        /** Looks over an edge at y = 0. */
        private fun Pen.catHead(col: Int, mark: Int, awake: Boolean, look: Float = 0f) {
            shape("M-12 -9 Q-13 -19 -11 -21 Q-6 -19 -3.4 -15.6 H3.4 Q6 -19 11 -21 Q13 -19 12 -9 Q13 2 0 2.6 Q-13 2 -12 -9 Z", col); stroke("M-12 -9 Q-13 -19 -11 -21 Q-6 -19 -3.4 -15.6 H3.4 Q6 -19 11 -21 Q13 -19 12 -9", a(INK, 0.4f), 0.8f); shape("M-10.2 -14 L-9.8 -18.4 L-6 -15.6 Z M10.2 -14 L9.8 -18.4 L6 -15.6 Z", c(0xFFFFA9B4))
            stroke("M0 -15 v4 M-3.4 -14.6 v2.6 M3.4 -14.6 v2.6 M-12 -6 l3 0.6 M12 -6 l-3 0.6", mark, 1.6f); oval(0f, -2.4f, 5.4f, 3.6f, a(WHITE, 0.65f))
            if (awake) for (e in listOf(-5f, 5f)) { oval(e, -7.4f, 2.5f, 2.8f, c(0xFFFFF3B8)); oval(e + look, -7.4f, 1.3f, 2.4f, INK); dot(e + look + 0.5f, -8.6f, 0.6f, WHITE) } else stroke("M-7.6 -7.4 q2.6 2.4 5 0 M2.6 -7.4 q2.6 2.4 5 0", INK, 1.1f)
            shape("M-1.4 -4.4 h2.8 l-1.4 1.6 Z", c(0xFFE8707E)); stroke("M0 -2.8 q-0.6 1.8 -2.4 1.4 M0 -2.8 q0.6 1.8 2.4 1.4", INK, 0.8f); stroke("M-7 -3 l-8 -1.4 M-7 -1.6 l-8 1 M7 -3 l8 -1.4 M7 -1.6 l8 1", a(INK, 0.55f), 0.6f)
        }
        private fun Pen.paws(col: Int) { for (e in listOf(-6f, 6f)) { oval(e, 1f, 3.8f, 3.2f, lite(col, 0.4f)); arc(e, 1f, 3.8f, 3.2f, 180f, 180f, a(INK, 0.35f), 0.7f); line(e - 1.2f, 1f, e - 1.2f, 3f, a(INK, 0.35f), 0.7f); line(e + 1.2f, 1f, e + 1.2f, 3f, a(INK, 0.35f), 0.7f) } }
        private fun yarn(x: Float, y: Float, rr: Float, col: Int) = g.at(x, y) { dot(0f, 0f, rr, col); for (i in 0..2) { arc(0f, 0f, rr * 0.9f, rr * (0.25f + i * 0.28f), 20f, 150f, a(WHITE, 0.55f), rr * 0.12f); arc(0f, 0f, rr * (0.25f + i * 0.28f), rr * 0.9f, 110f, 150f, a(dark(col, 0.4f), 0.35f), rr * 0.12f) }; stroke("M${rr * 0.7f} ${rr * 0.7f} q8 6 14 0 t12 1", col, 1.2f) }

        fun cats() {
            sky(0f to c(0xFFFFF1DF), 0.15f to c(0xFFFDE3CB), 1f to c(0xFFF0C5A4))
            for (i in 0..(w / 13).toInt()) g.box(i * 13f, 0f, i * 13f + 6.5f, s + 5, a(c(0xFFFFD3B0), 0.4f)) // striped wallpaper
            for ((x, y, k) in listOf(Triple(w * 0.235f, 14f, 0), Triple(w * 0.46f, 15f, 1), Triple(w * 0.64f, 14f, 0), Triple(w * 0.86f, 13f, 1))) { g.box(x - 9, y - 8, x + 9, y + 8, c(0xFFE8B48C), 1.4f); g.box(x - 7, y - 6, x + 7, y + 6, c(0xFFFFF9EF), 0.8f); if (k == 0) g.at(x, y, 0.5f) { shape("M8 0 Q14 -6 17 -5 Q14 0 17 5 Q14 6 8 0 Z", c(0xFF7FC4D9)); oval(-1f, 0f, 10f, 6f, c(0xFF7FC4D9)); dot(-5f, -1f, 1.3f, INK) } else g.at(x, y + 1, 0.42f) { oval(0f, 4f, 5.6f, 4.6f, c(0xFFE8A0A8)); for (e in -1..1) oval(e * 5f, -4f - (1 - kotlin.math.abs(e)) * 2f, 2.3f, 3f, c(0xFFE8A0A8)) } }
            g.box(0f, s - 5, w, s + 1, c(0xFFE8B48C)); g.box(0f, s - 5, w, s - 3.8f, c(0xFFF7D0AE)); g.box(0f, s + 1, w, s + 5, a(c(0xFF9A5A38), 0.25f))
            for ((x, q) in listOf(Triple(x1, 0xFFF9BC78, 0xFFD9853C) to 0, Triple(x2, 0xFFCFC9D6, 0xFF948CA4) to 1, Triple(x3, 0xFFFFF4E4, 0xFFE8A765) to 2, Triple(x4 - 4, 0xFFBCA08C, 0xFF8A6C5A) to 3)) g.at(x.first, s - 4, 1.16f) { catHead(c(x.second), c(x.third), q != 2, listOf(0.6f, -0.6f, 0f, -0.8f)[q]); paws(c(x.second)) }
            yarn(w * 0.545f, s - 11, 6.4f, c(0xFFE87F96))
            for (x in listOf(w * 0.225f, w * 0.44f)) g.stroke("M$x ${s + 1} q-3 10 2 16 q3 6 -1 10", c(0xFFF0A35E), 3.6f) // tails hang from the shelf
            for (i in 0..80) g.at(rnd(0f, w), rnd(s + 10, h), turn = rnd(-40f, 40f)) { when (i % 3) { 0 -> { val col = a(c(0xFFC27A52), 0.8f); oval(0f, 1.4f, 2.6f, 2.1f, col); for (e in -1..1) oval(e * 2.4f, -1.8f - (1 - kotlin.math.abs(e)) * 0.8f, 1f, 1.4f, col) }; 1 -> { val col = l(0xFFE87F96, 0xFF7FC4D9, 0xFFFFF4E4)[i % 9 / 3]; dot(0f, 0f, 2.7f, col); arc(0f, 0f, 1.7f, 1.7f, 30f, 200f, a(WHITE, 0.7f), 0.7f) }; else -> { shape("M4 0 Q7 -3 9 -2.6 Q7 0 9 2.6 Q7 3 4 0 Z", c(0xFF7FC4D9)); oval(0f, 0f, 5f, 2.8f, c(0xFF7FC4D9)); dot(-2.4f, -0.6f, 0.6f, INK) } } }
            pocketA.let { g.at(it.centerX(), it.bottom - 1) { stroke("M7 -4 q9 -6 2 -14", c(0xFF8C8597), 3.4f); shape("M-9 0 Q-10 -16 0 -18 Q10 -16 9 0 Z", c(0xFFB4ACBE)); oval(0f, -5f, 4.6f, 7f, a(WHITE, 0.6f)); at(0f, -17f, 0.86f) { catHead(c(0xFFC6BFCF), c(0xFF8C8597), true, 0.7f) }; oval(-4f, -0.6f, 3.2f, 2.2f, c(0xFFECE8F0)); oval(4f, -0.6f, 3.2f, 2.2f, c(0xFFECE8F0)) } }
            pocketB.let { yarn(it.centerX(), it.bottom - 8, 7.6f, c(0xFFE87F96)); g.at(it.centerX(), it.bottom - 17, 0.84f) { catHead(c(0xFFF9BC78), c(0xFFD9853C), true, -0.6f); paws(c(0xFFF9BC78)) } }
            pocketC.let { g.at(it.centerX() + 1, it.bottom) { shape("M-9 0 Q-10 -15 0 -17 Q10 -15 9 0 Z", c(0xFF4A434E)); at(0f, -16f, 0.86f) { catHead(c(0xFF5A525E), c(0xFF3A343E), true, -0.7f) }; oval(-4f, -0.6f, 3.2f, 2.2f, WHITE); oval(4f, -0.6f, 3.2f, 2.2f, WHITE) } }
        }
    }

    // ---- small pictures of square dots ----

    private val MOLE = arrayOf("...yyyyyy...", "..yyyYYyyy..", ".yyyyyyyyyy.", "..mmmmmmmm..", ".mmkmmmmkmm.", ".mmmmppmmmm.", ".mdmwwwwmdm.", "pmmmwwwwmmmp", "pp.mmmmmm.pp", "...mm..mm...", "...pp..pp...")
    private val CRYSTAL = arrayOf("....B......", "...bBb.....", "...bBb..P..", "...bBb..Pp.", ".B.bBbd.Pp.", ".bBbBbd.Ppp", ".bBbBbdBPpp", ".bBbBbdBbpp", "ddbbBbddbdd", ".ddddddddd.")
    private val CUBIT = arrayOf("...o....o...", "....g..g....", ".gggggggggg.", ".gwwggggwwg.", ".gwkggggwkg.", ".gggggggggg.", ".gggkkkkggg.", "GggggrrggggG", "G.GGGGGGGG.G", "..GG....GG..", "..oo....oo..")
    private val BLOCKBIRD = arrayOf("......BBBB...", ".....BBBBBB..", ".....BwkBBB..", "...ooBBBBBB..", "....obbbbbbbb", "lll..bbBBBbbb", "lrl.bbBBBBbb.", "lll..bbbbbb..", ".......o.o...")
    private val JELLY = arrayOf("....####....", "..########..", ".##+####+##.", ".#oo####oo#.", ".#ok####ko#.", ".##########.", "..##.##.##..", ".##..##..##.", "#...#..#...#")
    private val EYEWING = arrayOf("#....####....#", "##..######..##", "+##########.##".replace('.', '#'), ".####oooo####.", "..###okko###..", ".####okko####.", "##.##oooo##.##", "#...######...#", ".....#..#.....", "....#....#....")
    private val SPROUT = arrayOf("..+....+..", "...#..#...", "..######..", ".########.", ".#oo##oo#.", ".#ko##ok#.", "##########", "#.######.#", "#.#+##+#.#", "..##..##..", ".##....##.")
    private val SHIP = arrayOf(".....#.....", ".....#.....", "....###....", "....#o#....", "...##o##...", "...##o##...", ".r.#####.r.", ".#.#####.#.", ".#########.", "###########", "##.##.##.##", "...y...y...", "....y.y....")
    private val SPARK = arrayOf("..#..", "..#..", "##.##", "..#..", "..#..")
    private val FONT = mapOf('0' to "####.##.##.####", '1' to ".#.##..#..#.###", '2' to "###..#####..###", '4' to "#.##.####..#..#", '7' to "###..#..#.#..#.", '9' to "####.####..####", 'U' to "#.##.##.##.####", 'P' to "####.#####..#..", 'H' to "#.##.#####.##.#", 'I' to "###.#..#..#.###", 'L' to "#..#..#..#..###", 'V' to "#.##.##.##.#.#.")
}
