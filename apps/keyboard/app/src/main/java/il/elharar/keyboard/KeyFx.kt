package il.elharar.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The small effects where the finger lands: which there are, and which one fits a theme. */
object Fx {
    class Kind(val id: String, val name: String)
    /** The place in this list is also the effect's number in [KeyFx]. */
    val ALL = listOf(Kind("spark", "ניצוצות"), Kind("bubble", "בועות"), Kind("block", "קוביות"), Kind("confetti", "קונפטי"), Kind("ripple", "אדוות במים"),
        Kind("bolt", "ברק"), Kind("heart", "לבבות"), Kind("ink", "דיו"), Kind("pixel", "פיקסלים"), Kind("petal", "עלי כותרת"), Kind("star", "כוכבים"),
        Kind("fire", "אש"), Kind("pop", "בום!"))
    /** What [Prefs.keyFx] says besides an effect: the one that fits the theme, or nothing. */
    const val THEME = "theme"
    const val NONE = "none"

    /** Plain themes have none. An id that is not here is looked up by the words in it ([WORDS]). */
    private val BY_THEME = mapOf(
        "blocks" to "block", "arcade" to "pixel", "monsters" to "ink", "comic" to "pop", "space" to "star", "undersea" to "bubble", "candy" to "confetti", "castle" to "fire",
        "spacecat" to "star", "robot" to "bolt", "dinos" to "petal", "glowwood" to "spark", "wizard" to "star", "ninja" to "ink", "cats" to "heart",
        // scenes from before
        "sea" to "ripple", "almond" to "petal", "negev" to "star", "city" to "bolt")
    private val WORDS = listOf("block" to "block", "cube" to "block", "arcade" to "pixel", "pixel" to "pixel", "retro" to "pixel", "monster" to "ink", "ink" to "ink", "comic" to "pop",
        "space" to "star", "planet" to "star", "galaxy" to "star", "star" to "star", "magic" to "star", "wizard" to "star", "under" to "bubble", "aqua" to "bubble", "bubble" to "bubble", "ocean" to "bubble",
        "candy" to "confetti", "party" to "confetti", "circus" to "confetti", "dragon" to "fire", "castle" to "fire", "lava" to "fire", "volcano" to "fire", "fire" to "fire",
        "robot" to "bolt", "neon" to "bolt", "cyber" to "bolt", "storm" to "bolt", "hero" to "bolt", "love" to "heart", "heart" to "heart", "garden" to "petal", "flower" to "petal", "blossom" to "petal", "fairy" to "petal",
        "rain" to "ripple", "lake" to "ripple", "steam" to "spark", "metal" to "spark", "forge" to "spark")

    /** The effect of a theme, "" = none. Themes that existed before and are not named above stay as they were. */
    fun forTheme(id: String): String = BY_THEME[id] ?: if (id in PLAIN) "" else WORDS.firstOrNull { it.first in id }?.second ?: ""
    /** A theme that was made from a description has a chance name; what its keys are made of tells more. */
    fun forTheme(t: KbTheme): String = if (t.id.startsWith(AiThemes.PREFIX)) BY_STYLE[t.keyStyle] ?: "" else forTheme(t.id)
    private val BY_STYLE = mapOf("block" to "block", "pixel" to "pixel", "monster" to "ink", "ink" to "ink", "candy" to "confetti", "bubble" to "bubble", "comic" to "pop", "stone" to "fire",
        "metal" to "bolt", "wood" to "spark", "book" to "star", "moon" to "star", "cat" to "heart", "egg" to "petal")
    private val PLAIN = setOf("dark", "black", "blue", "light", "jerusalem", "aurora", "topo", "mosaic", "wash", "citrus", "sand_sea", "amoled_mint", "paper_ink", "coffee", "steel",
        "rashi", "stam_sefarad", "stam", "sunset", "pastel", "forest", "glass", Themes.SYSTEM_ID, Themes.CUSTOM_ID)

    /** The number of the effect to play, -1 = none. */
    fun resolve(pref: String, t: KbTheme): Int = (if (pref == THEME) forTheme(t) else pref).let { id -> ALL.indexOfFirst { it.id == id } }
}

/**
 * All that moves over the keys. Particles live in fixed arrays and each one's place is worked out from its age, so a
 * press only writes a few numbers and nothing has to be kept up to date between frames. Nothing here allocates after
 * the constructor, except for a new theme or effect ([setup]) and the pill of [party].
 */
class KeyFx(private val dp: Float) {
    private val kind = IntArray(N); private val col = IntArray(N); private val born = LongArray(N)
    private val x = FloatArray(N); private val y = FloatArray(N); private val dx = FloatArray(N); private val dy = FloatArray(N)
    /** Fall over the whole life, size, turn at the start and over the life, life in ms, a number that makes it differ from the others. */
    private val fall = FloatArray(N); private val size = FloatArray(N); private val rot = FloatArray(N); private val spin = FloatArray(N); private val life = FloatArray(N); private val own = FloatArray(N)
    private var next = 0
    /** Nothing moves any more after this moment. */
    private var until = 0L

    var effect = -1; private set
    private var light = false
    private var accent = 0; private var accent2 = 0
    private var pal = IntArray(1)
    /** A slow phone: half the particles. */
    var thin = false

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val r = RectF()
    private val pts = FloatArray(4 * 8)

    // Shapes of size 1, drawn scaled.
    private val heart = Path().apply { moveTo(0f, 0.95f); cubicTo(-1.5f, -0.1f, -0.95f, -1.05f, -0.42f, -0.95f); cubicTo(-0.15f, -0.92f, 0f, -0.7f, 0f, -0.52f); cubicTo(0f, -0.7f, 0.15f, -0.92f, 0.42f, -0.95f); cubicTo(0.95f, -1.05f, 1.5f, -0.1f, 0f, 0.95f); close() }
    private val star = Path().apply { for (i in 0..9) { val a = -PI / 2 + i * PI / 5; val q = if (i % 2 == 0) 1.0 else 0.46; val px = (cos(a) * q).toFloat(); val py = (sin(a) * q).toFloat(); if (i == 0) moveTo(px, py) else lineTo(px, py) }; close() }
    private val twinkle = Path().apply { moveTo(0f, -1f); quadTo(0.12f, -0.12f, 1f, 0f); quadTo(0.12f, 0.12f, 0f, 1f); quadTo(-0.12f, 0.12f, -1f, 0f); quadTo(-0.12f, -0.12f, 0f, -1f); close() }
    private val petal = Path().apply { moveTo(0f, 1f); cubicTo(-0.95f, 0.45f, -0.75f, -0.75f, -0.16f, -0.95f); quadTo(0f, -0.72f, 0.16f, -0.95f); cubicTo(0.75f, -0.75f, 0.95f, 0.45f, 0f, 1f); close() }
    private val petalFold = Path().apply { moveTo(0f, 1f); cubicTo(0.95f, 0.45f, 0.75f, -0.75f, 0.16f, -0.95f); quadTo(0.02f, -0.1f, 0f, 1f); close() }
    private val flame = Path().apply { moveTo(0.08f, -1.45f); cubicTo(0.2f, -0.75f, 0.85f, -0.4f, 0.72f, 0.28f); cubicTo(0.6f, 0.85f, -0.6f, 0.85f, -0.72f, 0.28f); cubicTo(-0.82f, -0.2f, -0.25f, -0.45f, 0.08f, -1.45f); close() }
    private val wedge = Path().apply { moveTo(-0.2f, 0f); lineTo(0f, -1f); lineTo(0.2f, 0f); quadTo(0f, 0.14f, -0.2f, 0f); close() }
    private val cubeTop = Path().apply { moveTo(0f, -1f); lineTo(0.87f, -0.5f); lineTo(0f, 0f); lineTo(-0.87f, -0.5f); close() }
    private val cubeLeft = Path().apply { moveTo(-0.87f, -0.5f); lineTo(0f, 0f); lineTo(0f, 1f); lineTo(-0.87f, 0.5f); close() }
    private val cubeRight = Path().apply { moveTo(0.87f, -0.5f); lineTo(0f, 0f); lineTo(0f, 1f); lineTo(0.87f, 0.5f); close() }

    // Whole numbers mixed in place: java.util.Random would be locked and boxed in lists.
    private var seed = SEED
    private fun rnd(): Float { seed = seed xor (seed shl 13); seed = seed xor (seed ushr 17); seed = seed xor (seed shl 5); return (seed ushr 8) / 16777216f }
    private fun rnd(a: Float, b: Float) = a + (b - a) * rnd()
    /** A steady "random" number for part [i] of a particle. */
    private fun part(own: Float, i: Int): Float { val v = sin(own * 91.7f + i * 47.3f) * 437.58f; return v - kotlin.math.floor(v) }

    fun setup(effect: Int, t: KbTheme) {
        this.effect = effect; light = t.light; accent = Tint.solid(t.accent); accent2 = Tint.solid(t.accent2)
        val vivid = Tint.mix(accent, if (light) Color.BLACK else Color.WHITE, 0.2f)
        fun c(vararg v: Long) = IntArray(v.size) { v[it].toInt() }
        pal = when (effect) {
            SPARK -> if (light) c(0xFFF08A00, 0xFFE2501E, 0xFFFFB300, 0xFFD93A2B) else c(0xFFFFE28A, 0xFFFFC247, 0xFFFFFFFF, 0xFFFF9A3D)
            BUBBLE -> if (light) c(0xFF2E9CCB, 0xFF4C86D8, 0xFF2BB5B0) else c(0xFFBDEBFF, 0xFFD9F4FF, 0xFFB5D2FF)
            BLOCK -> c(0xFF6DB33F, 0xFF8A5E3B, 0xFF8D939C, 0xFFDDBB73, 0xFF9A6B44, 0xFF58A03A)
            CONFETTI -> c(0xFFFF4D6D, 0xFFFFC93C, 0xFF36C98F, 0xFF3FA7FF, 0xFFA66BFF, 0xFFFF8A3D)
            RIPPLE -> if (light) intArrayOf(0xFF2A87B0.toInt(), 0xFFFFFFFF.toInt()) else intArrayOf(0xFFE6FBFF.toInt(), 0xFF7FD6F2.toInt())
            BOLT -> if (light) intArrayOf(Tint.mix(accent, 0xFF3A2BD8.toInt(), 0.45f), 0xFF6A5CFF.toInt()) else intArrayOf(0xFFFFFFFF.toInt(), Tint.mix(accent, 0xFF8FB8FF.toInt(), 0.35f))
            HEART -> c(0xFFFF4F7B, 0xFFFF7FA3, 0xFFE8315F, 0xFFFFA3BE)
            INK -> if (light) c(0xFF27306B, 0xFF3A3F8F, 0xFF1E2A55) else c(0xFF8E7BFF, 0xFF5FC9D8, 0xFFA48BFF)
            PIXEL -> if (light) c(0xFFE8315F, 0xFF1F8FE0, 0xFF18A36B, 0xFFE08900) else c(0xFFFF5C8A, 0xFF4FD8FF, 0xFF6BFF9E, 0xFFFFE45C)
            PETAL -> c(0xFFFFB7CB, 0xFFFF9DB8, 0xFFFFD3DF, 0xFFF98BAA)
            STAR -> if (light) intArrayOf(0xFFF2A900.toInt(), 0xFFFF7A45.toInt(), vivid) else intArrayOf(0xFFFFF3C4.toInt(), 0xFFFFD84D.toInt(), vivid)
            FIRE -> c(0xFFFFF1A6, 0xFFFFC531, 0xFFFF7A1F, 0xFFD9301C)
            POP -> c(0xFFFFD21F, 0xFFFF4B3E, 0xFF1E1E28, 0xFFFFFFFF)
            else -> intArrayOf(vivid)
        }
    }

    /** The next press looks like the first one did (still pictures in the settings). */
    fun replay() { seed = SEED; next = 0 }
    fun alive(now: Long) = now < until
    fun clear() { until = 0L; waveAt = 0L; partyAt = 0L; for (i in 0 until N) life[i] = 0f }
    internal fun countForTest(now: Long): Int { var n = 0; for (i in 0 until N) if (life[i] > 0 && now < born[i] + life[i]) n++; return n }

    private fun add(k: Int, now: Long, delay: Int, px: Float, py: Float, mx: Float, my: Float, down: Float, sz: Float, ms: Float, color: Int, turn: Float = 0f, turning: Float = 0f) {
        val i = next; next = (i + 1) % N
        kind[i] = k; born[i] = now + delay; x[i] = px; y[i] = py; dx[i] = mx * dp; dy[i] = my * dp; fall[i] = down * dp; size[i] = sz * dp; life[i] = ms
        col[i] = color; rot[i] = turn; spin[i] = turning; own[i] = rnd()
        until = max(until, now + delay + ms.toLong())
    }
    private fun any() = pal[(rnd() * pal.size).toInt().coerceIn(0, pal.size - 1)]
    /** Between -1 and 1: evenly spread over [n] particles, in a mixed order and a little off. Pure chance makes clumps. */
    private fun spread(i: Int, n: Int) = ((i * 5) % n + rnd()) / n * 2 - 1
    private fun amount(n: Int) = if (thin) (n + 1) / 2 else n

    /** The effect at a finger that landed at ([px], [py]); [half] = half the height of the key, [k] = how strong (1 = a letter). */
    fun press(px: Float, py: Float, half: Float, now: Long, k: Float = 1f) {
        val more = if (k > 1.2f) 5 else 0
        when (effect) {
            SPARK -> {
                add(GLOW, now, 0, px, py, 0f, 0f, 0f, 24f * k, 190f, pal[1])
                val n = amount(9 + more); for (i in 0 until n) { val a = (i + rnd()) / n * TAU; val d = rnd(34f, 62f) * k; add(SPARK, now, 0, px + cos(a) * half * 0.35f, py + sin(a) * half * 0.35f, cos(a) * d, sin(a) * d * 0.85f - 12f, 26f, rnd(1.3f, 2.3f), rnd(320f, 470f), any()) }
            }
            BUBBLE -> { val n = amount(6 + more); for (i in 0 until n) add(BUBBLE, now, i * 22, px + spread(i, n) * 0.8f * half, py + rnd(-0.2f, 0.4f) * half, spread(i, n) * 34f * k, -rnd(38f, 78f) * k, 0f, if (i % 3 == 0) rnd(6.5f, 9f) else rnd(2.8f, 5.2f), rnd(400f, 500f), pal[i % pal.size], rnd() * TAU) }
            BLOCK -> { // the key's own pile of cubes, then apart
                val n = amount(8 + more / 2); for (i in 0 until n) { val cx = (i % 4) - 1.5f; add(BLOCK, now, 0, px + cx * 9f * dp, py + (if (i < 4) -7f else 3f) * dp, cx * rnd(15f, 26f) * k, -rnd(26f, 50f) * k, 66f, rnd(4.2f, 6.4f), rnd(400f, 500f), pal[i % pal.size], 0f, rnd(-70f, 70f)) }
            }
            CONFETTI -> { val n = amount(11 + more); for (i in 0 until n) { val a = -PI.toFloat() / 2 + spread(i, n) * 1.45f; val d = rnd(36f, 78f) * k; add(CONFETTI, now, 0, px, py, cos(a) * d, sin(a) * d, 62f, rnd(3f, 4.4f), rnd(420f, 520f), pal[i % pal.size], rnd() * 360f, rnd(-320f, 320f)) } }
            RIPPLE -> {
                for (i in 0 until if (thin) 2 else 3) add(RING, now, i * 85, px, py, 0f, 0f, 0f, (52f - i * 9f) * k, 420f, pal[0])
                for (i in 0 until amount(5)) add(DROP, now, 0, px, py, rnd(-30f, 30f) * k, -rnd(30f, 48f) * k, 52f, rnd(1.6f, 2.8f), rnd(300f, 400f), pal[if (light) 0 else 1])
            }
            BOLT -> { add(GLOW, now, 0, px, py, 0f, 0f, 0f, 26f * k, 180f, pal[1]); val n = amount(5); val a0 = rnd() * TAU; for (i in 0 until n) { val a = a0 + (i + rnd(-0.22f, 0.22f)) / n * TAU; add(BOLT, now, i * 16, px + cos(a) * half * 0.35f, py + sin(a) * half * 0.35f, cos(a), sin(a), 0f, rnd(36f, 54f) * k, rnd(230f, 300f), pal[0]) } }
            HEART -> { val n = amount(6 + more); for (i in 0 until n) add(HEART, now, i * 24, px + spread(i, n) * 0.8f * half, py, spread(i, n) * 36f * k, -rnd(34f, 70f) * k, 0f, rnd(4.2f, 8f), rnd(400f, 500f), pal[i % pal.size], rnd() * TAU, rnd(-16f, 16f)) }
            INK -> {
                add(BLOT, now, 0, px, py, 0f, 0f, 0f, 21f * min(k, 1.3f), 480f, pal[0])
                val n = amount(9 + more); for (i in 0 until n) { val a = (i + rnd()) / n * TAU; val d = rnd(26f, 48f) * k; add(INK, now, 0, px, py, cos(a) * d, sin(a) * d, 4f, rnd(1.6f, 4.2f), rnd(380f, 480f), pal[i % pal.size]) }
            }
            PIXEL -> { val n = amount(12 + more); for (i in 0 until n) { val a = (i + rnd() * 0.6f) / n * TAU; val d = rnd(28f, 56f) * k; add(PIXEL, now, 0, px, py, cos(a) * d, sin(a) * d - 8f, 14f, if (i % 3 == 0) 6f else 4f, rnd(340f, 460f), pal[i % pal.size]) } }
            PETAL -> { val n = amount(7 + more); for (i in 0 until n) { val a = -PI.toFloat() / 2 + spread(i, n) * 1.9f; val d = rnd(28f, 56f) * k; add(PETAL, now, i * 10, px, py, cos(a) * d, sin(a) * d * 0.8f, 34f, rnd(4.6f, 7.4f), rnd(430f, 500f), pal[i % pal.size], rnd() * 360f, rnd(-150f, 150f)) } }
            STAR -> { val n = amount(7 + more); for (i in 0 until n) { val a = (i + rnd() * 0.7f) / n * TAU; val d = rnd(30f, 58f) * k; add(if (i % 3 == 2) TWINKLE else STAR, now, (i % 3) * 18, px + cos(a) * half * 0.4f, py + sin(a) * half * 0.4f, cos(a) * d, sin(a) * d - 6f, 10f, if (i % 3 == 2) rnd(7f, 10f) else rnd(3.8f, 6.6f), rnd(380f, 490f), pal[i % pal.size], rnd() * 72f, rnd(-120f, 120f)) } }
            FIRE -> {
                add(GLOW, now, 0, px, py, 0f, 0f, 0f, 30f * k, 260f, pal[2])
                val n = amount(9 + more); for (i in 0 until n) { val s = (i + 0.5f) / n * 2 - 1; add(FIRE, now, (rnd() * 70).toInt(), px + s * half * 0.95f, py + half * 0.1f, -s * 5f, -rnd(34f, 60f) * (1.15f - abs(s) * 0.45f) * k, 0f, rnd(9f, 13.5f) * (1.15f - abs(s) * 0.45f), rnd(320f, 430f), 0, rnd(-10f, 10f)) }
                for (i in 0 until amount(4)) add(EMBER, now, 40, px + rnd(-0.6f, 0.6f) * half, py, rnd(-26f, 26f), -rnd(50f, 84f) * k, 0f, rnd(1.1f, 2f), 440f, pal[2])
            }
            POP -> {
                add(BURST, now, 0, px, py, 0f, 0f, 0f, 33f * min(k, 1.4f), 340f, pal[0])
                val n = if (thin) 6 else 9; val a0 = rnd() * TAU; for (i in 0 until n) { val a = a0 + i * TAU / n; add(RAY, now, 30, px, py, cos(a), sin(a), 0f, (if (i % 2 == 0) 20f else 13f) * k, 330f, pal[1]) }
            }
        }
    }

    // ---------------- special moments ----------------

    private var waveAt = 0L; private var waveX = 0f; private var waveY = 0f; private var waveReach = 0f; private var waveMs = 1f
    private var waveKeys: List<KeyGeom>? = null; private var waveDx = 0f; private var waveDy = 0f

    /** A ring of light that runs over [keys] (which start at ([ox], [oy]) of this layer) from ([px], [py]), [reach] px far. */
    fun wave(keys: List<KeyGeom>, ox: Float, oy: Float, px: Float, py: Float, reach: Float, now: Long) {
        waveKeys = keys; waveDx = ox; waveDy = oy; waveX = px; waveY = py; waveReach = reach; waveAt = now; waveMs = 300f + reach / dp * 0.8f
        until = max(until, now + waveMs.toLong())
    }

    private fun drawWave(c: Canvas, now: Long) {
        val keys = waveKeys; if (waveAt == 0L || keys == null) return
        val t = (now - waveAt) / waveMs
        if (t >= 1f) { waveAt = 0L; waveKeys = null; return }
        val band = 62f * dp; val front = (waveReach + band) * (1 - (1 - t) * (1 - t) * (1 - 0.35f * t)); val strong = (if (light) 0.62f else 0.7f) * (1 - t * t)
        c.save(); c.translate(waveDx, waveDy)
        for (i in keys.indices) {
            val kg = keys[i]; val f = kg.form ?: continue
            val d = hypot(kg.rect.centerX() + waveDx - waveX, kg.rect.centerY() + waveDy - waveY); val q = 1 - abs(front - d) / band
            if (q <= 0f) continue
            val a = q * q * (3 - 2 * q) * strong; val co = Tint.mix(accent, accent2, d / waveReach)
            fill.color = Tint.alpha(co, (a * 150).toInt()); c.drawPath(f.cap, fill)
            line.strokeWidth = 1.6f * dp; line.color = Tint.alpha(if (light) co else Tint.mix(co, Color.WHITE, 0.45f), (a * 255).toInt()); c.drawPath(f.rim, line)
        }
        c.restore()
    }

    private var emoji = ""
    /** The emoji of the word that was just finished floats up and away. */
    fun emoji(s: String, px: Float, py: Float, now: Long) {
        emoji = s
        for (i in 0 until amount(4)) add(EMOJI, now, i * 55, px + (i - 1.5f) * 17f * dp, py, (i - 1.5f) * 12f, -rnd(52f, 88f), 0f, if (i % 2 == 0) 19f else 13.5f, 620f, 0, rnd() * TAU, rnd(-14f, 14f))
    }

    private var partyAt = 0L; private var partyText = ""; private val pill = RectF(); private var pillColor = 0; private var pillInk = 0
    /** Confetti over the strip ([w] x [h] at ([left], [top])) and a few words, for a second and a half. */
    fun party(s: String, left: Float, top: Float, w: Float, h: Float, font: android.graphics.Typeface, t: KbTheme, now: Long) {
        val n = amount(30)
        for (i in 0 until n) add(CONFETTI, now, (rnd() * 380).toInt(), left + w * (i + rnd()) / n, top - 6 * dp, rnd(-12f, 12f), h / dp * rnd(0.35f, 0.75f), h / dp * 0.55f, rnd(2.8f, 4.2f), rnd(800f, 1050f), PARTY[i % PARTY.size], rnd() * 360f, rnd(-500f, 500f))
        partyAt = now; partyText = s; text.typeface = font; text.textSize = 15f * dp
        val tw = text.measureText(s) / 2 + 18 * dp; val cx = left + w / 2; val cy = top + h / 2
        pill.set(cx - tw, cy - 15 * dp, cx + tw, cy + 15 * dp); pillColor = accent; pillInk = t.accentLabel
        until = max(until, now + PARTY_MS.toLong())
    }

    private fun drawParty(c: Canvas, now: Long) {
        if (partyAt == 0L) return
        val t = (now - partyAt) / PARTY_MS
        if (t >= 1f) { partyAt = 0L; return }
        val a = min(1f, min(t / 0.1f, (1 - t) / 0.16f)); val s = 0.8f + 0.2f * a + 0.06f * sin(min(1f, t / 0.18f) * PI.toFloat())
        c.save(); c.scale(s, s, pill.centerX(), pill.centerY())
        fill.color = Tint.alpha(pillColor, (a * 255).toInt()); c.drawRoundRect(pill, pill.height() / 2, pill.height() / 2, fill)
        text.color = Tint.alpha(pillInk, (a * 255).toInt()); c.drawText(partyText, pill.centerX(), pill.centerY() - (text.ascent() + text.descent()) / 2, text)
        c.restore()
    }

    // ---------------- drawing ----------------

    /** Draws everything as it is at [now]; false = there was nothing left to draw. */
    fun draw(c: Canvas, now: Long): Boolean {
        if (now >= until) return false
        drawWave(c, now)
        for (j in 0 until N) {
            val i = (next + j) % N
            if (life[i] <= 0f) continue
            val t = (now - born[i]) / life[i]
            if (t >= 1f) { life[i] = 0f; continue }
            if (t >= 0f) draw(c, i, t)
        }
        drawParty(c, now)
        return true
    }

    /** Fast at first, then slowing down. */
    private fun ease(t: Float): Float { val u = 1 - t; return 1 - u * u * u }
    private fun px(i: Int, t: Float) = x[i] + dx[i] * ease(t)
    private fun py(i: Int, t: Float) = y[i] + dy[i] * ease(t) + fall[i] * t * t
    /** Opaque, then gone smoothly from [from] on. */
    private fun fade(t: Float, from: Float): Float { if (t <= from) return 1f; val u = 1 - (t - from) / (1 - from); return u * u * (3 - 2 * u) }
    private fun a(c: Int, f: Float) = Tint.alpha(c, (f * 255).toInt().coerceIn(0, 255))

    private fun shape(c: Canvas, p: Path, px: Float, py: Float, s: Float, deg: Float, color: Int) {
        c.save(); c.translate(px, py); c.rotate(deg); c.scale(s, s); fill.color = color; c.drawPath(p, fill); c.restore()
    }

    private fun draw(c: Canvas, i: Int, t: Float) {
        val s = size[i]; val co = col[i]
        when (kind[i]) {
            GLOW -> { val f = (1 - t) * (1 - t); val q = s * (0.55f + 0.45f * ease(t)); for (k in 1..4) { fill.color = a(co, 0.13f * f); c.drawCircle(x[i], y[i], q * k / 4f, fill) } }
            EMBER -> { // a glowing dot that sways as it rises
                val f = fade(t, 0.4f); val hx = px(i, t) + sin(own[i] * TAU + t * 10f) * 3f * dp; val hy = y[i] + dy[i] * t
                fill.color = a(co, 0.3f * f); c.drawCircle(hx, hy, s * 2.2f, fill); fill.color = a(if (light) co else pal[1], f); c.drawCircle(hx, hy, s * (1 - 0.4f * t), fill)
            }
            SPARK -> {
                val f = fade(t, 0.45f); val b = max(0f, t - 0.13f); val hx = px(i, t); val hy = py(i, t)
                line.color = a(co, 0.32f * f); line.strokeWidth = s * 2.6f; c.drawLine(px(i, b), py(i, b), hx, hy, line)
                line.color = a(co, f); line.strokeWidth = s; c.drawLine(px(i, b), py(i, b), hx, hy, line)
                fill.color = a(if (light) co else Color.WHITE, f); c.drawCircle(hx, hy, s * 0.75f, fill)
            }
            BUBBLE -> {
                val bx = px(i, t) + sin(rot[i] + t * 7f) * 3.5f * dp; val by = y[i] + dy[i] * (0.35f * ease(t) + 0.65f * t); val pop = (t - 0.84f) / 0.16f
                if (pop > 0f) { // it bursts into a little crown of lines
                    line.color = a(co, 1 - pop); line.strokeWidth = 1.1f * dp
                    for (k in 0..5) { val an = k * TAU / 6 + rot[i]; val r0 = s * (0.95f + 0.25f * pop); val r1 = r0 + s * 0.42f * (1 - pop * 0.5f); c.drawLine(bx + cos(an) * r0, by + sin(an) * r0, bx + cos(an) * r1, by + sin(an) * r1, line) }
                } else {
                    val q = s * min(1f, 0.35f + t * 5f)
                    fill.color = a(co, 0.17f); c.drawCircle(bx, by, q, fill)
                    line.color = a(co, 0.95f); line.strokeWidth = max(1f * dp, q * 0.16f); c.drawCircle(bx, by, q, line)
                    r.set(bx - q * 0.62f, by - q * 0.62f, bx + q * 0.62f, by + q * 0.62f); line.color = a(Color.WHITE, 0.95f); line.strokeWidth = q * 0.2f; c.drawArc(r, 195f, 55f, false, line)
                }
            }
            BLOCK -> {
                val q = s * (0.6f + 0.4f * min(1f, t * 6f)) * (1 - 0.45f * max(0f, t - 0.6f) / 0.4f); val f = fade(t, 0.66f)
                c.save(); c.translate(px(i, t), py(i, t)); c.rotate(spin[i] * t); c.scale(q, q)
                fill.color = a(Tint.mix(co, Color.WHITE, 0.32f), f); c.drawPath(cubeTop, fill)
                fill.color = a(co, f); c.drawPath(cubeLeft, fill)
                fill.color = a(Tint.mix(co, Color.BLACK, 0.34f), f); c.drawPath(cubeRight, fill); c.restore()
            }
            CONFETTI -> {
                val flip = cos(own[i] * TAU + t * 11f); val f = fade(t, 0.62f)
                c.save(); c.translate(px(i, t), py(i, t)); c.rotate(rot[i] + spin[i] * t); c.scale(1f, 0.22f + 0.78f * abs(flip))
                fill.color = a(if (flip < 0) Tint.mix(co, Color.BLACK, 0.22f) else co, f)
                if (own[i] < 0.28f) c.drawCircle(0f, 0f, s * 0.8f, fill) else c.drawRect(-s * 0.62f, -s, s * 0.62f, s, fill)
                c.restore()
            }
            RING -> {
                val q = s * ease(t) + 5f * dp; val f = (1 - t) * (1 - t); val w = (3.4f - 2f * t) * dp
                line.strokeWidth = w * 2.4f; line.color = a(co, 0.16f * f); c.drawCircle(x[i], y[i], q, line)
                line.strokeWidth = w * 0.62f; line.color = a(co, 0.95f * f); c.drawCircle(x[i], y[i], q, line)
                line.strokeWidth = w * 0.45f; line.color = a(pal[min(1, pal.size - 1)], 0.6f * f); c.drawCircle(x[i], y[i], q - w * 0.8f, line)
            }
            DROP -> { fill.color = a(co, fade(t, 0.6f)); val q = s * (1 - 0.4f * t); c.drawCircle(px(i, t), py(i, t), q, fill); fill.color = a(Color.WHITE, 0.8f * fade(t, 0.6f)); c.drawCircle(px(i, t) - q * 0.3f, py(i, t) - q * 0.3f, q * 0.35f, fill) }
            BOLT -> {
                val step = (t * 4).toInt(); val f = (if (step == 1) 0.55f else 1f) * fade(t, 0.5f); val o = own[i] + step * 0.37f
                val reach = s * min(1f, 0.55f + t * 2f); val ux = dx[i] / dp; val uy = dy[i] / dp
                var ax = x[i]; var ay = y[i]; var n = 0; val seg = 6
                for (k in 1..seg) {
                    val along = reach * k / seg; val off = if (k == seg) 0f else (part(o, k) - 0.5f) * 15f * dp
                    val bx = x[i] + ux * along - uy * off; val by = y[i] + uy * along + ux * off
                    pts[n++] = ax; pts[n++] = ay; pts[n++] = bx; pts[n++] = by
                    if (k == 3) { val side = if (part(o, 9) > 0.5f) 1 else -1; pts[n++] = bx; pts[n++] = by; pts[n++] = bx + (ux * 0.7f - uy * side) * reach * 0.2f; pts[n++] = by + (uy * 0.7f + ux * side) * reach * 0.2f }
                    ax = bx; ay = by
                }
                val glow = pal[min(1, pal.size - 1)]
                line.color = a(glow, 0.22f * f); line.strokeWidth = 6.5f * dp; c.drawLines(pts, 0, n, line)
                line.color = a(glow, 0.65f * f); line.strokeWidth = 3f * dp; c.drawLines(pts, 0, n, line)
                line.color = a(co, f); line.strokeWidth = 1.35f * dp; c.drawLines(pts, 0, n, line)
            }
            HEART -> {
                val grow = min(1f, t * 5f); val q = s * (grow + 0.25f * sin(grow * PI.toFloat())); val hx = px(i, t) + sin(rot[i] + t * 6f) * 4f * dp; val hy = y[i] + dy[i] * (0.45f * ease(t) + 0.55f * t); val f = fade(t, 0.55f)
                shape(c, heart, hx, hy, q, spin[i], a(co, f))
                fill.color = a(Color.WHITE, 0.55f * f); c.drawCircle(hx - q * 0.42f, hy - q * 0.5f, q * 0.17f, fill)
            }
            BLOT -> {
                val q = s * ease(min(1f, t * 2.2f)); val f = (if (light) 0.42f else 0.5f) * fade(t, 0.3f)
                // A round spill with arms of different lengths, each ending in a drop.
                val n = 9; burst.rewind()
                for (k in 0 until n) {
                    val a0 = (k + own[i]) * TAU / n; val a1 = a0 + TAU / n * 0.5f; val a2 = a0 + TAU / n; val d = q * (0.78f + 0.62f * part(own[i], k)); val inner = q * 0.66f
                    if (k == 0) burst.moveTo(x[i] + cos(a0) * inner, y[i] + sin(a0) * inner)
                    burst.cubicTo(x[i] + cos(a0 + 0.3f) * inner * 1.15f, y[i] + sin(a0 + 0.3f) * inner * 1.15f, x[i] + cos(a1 - 0.17f) * d * 0.95f, y[i] + sin(a1 - 0.17f) * d * 0.95f, x[i] + cos(a1) * d, y[i] + sin(a1) * d)
                    burst.cubicTo(x[i] + cos(a1 + 0.17f) * d * 0.95f, y[i] + sin(a1 + 0.17f) * d * 0.95f, x[i] + cos(a2 - 0.3f) * inner * 1.15f, y[i] + sin(a2 - 0.3f) * inner * 1.15f, x[i] + cos(a2) * inner, y[i] + sin(a2) * inner)
                }
                burst.close(); fill.color = a(co, f); c.drawPath(burst, fill)
            }
            INK -> {
                val f = 0.9f * fade(t, 0.45f); val b = max(0f, t - 0.09f); val hx = px(i, t); val hy = py(i, t)
                line.color = a(co, f * (1 - min(1f, t * 2.4f))); line.strokeWidth = s * 0.8f; c.drawLine(px(i, b), py(i, b), hx, hy, line)
                fill.color = a(co, f); c.drawCircle(hx, hy, s, fill)
            }
            PIXEL -> {
                // Moves in steps and on a grid, like an old screen.
                val g = 2f * dp; val u = ((t * 9).toInt()) / 9f; val sx = Math.round(px(i, u) / g) * g; val sy = Math.round(py(i, u) / g) * g
                if (u > 0.66f && ((t * 18).toInt() and 1) == 1) return
                val q = if (u > 0.55f) s / 2 else s
                fill.isAntiAlias = false; fill.color = co; c.drawRect(sx - q / 2, sy - q / 2, sx + q / 2, sy + q / 2, fill)
                fill.color = Tint.mix(co, Color.WHITE, 0.55f); if (q > 3 * dp) c.drawRect(sx - q / 2, sy - q / 2, sx - q / 2 + g, sy - q / 2 + g, fill)
                fill.isAntiAlias = true
            }
            PETAL -> {
                val q = s * min(1f, 0.4f + t * 4f); val f = fade(t, 0.6f); val hx = px(i, t) + sin(own[i] * TAU + t * 6f) * 5f * dp; val deg = rot[i] + spin[i] * t
                shape(c, petal, hx, py(i, t), q, deg, a(co, f)); shape(c, petalFold, hx, py(i, t), q, deg, a(Tint.mix(co, 0xFFC2456B.toInt(), 0.34f), f * 0.75f))
            }
            STAR, TWINKLE -> {
                val q = s * sin(min(1f, 0.18f + t * 0.95f) * PI.toFloat()).coerceAtLeast(0f).let { 0.25f + 0.85f * it }; val f = fade(t, 0.6f)
                shape(c, if (kind[i] == STAR) star else twinkle, px(i, t), py(i, t), q, rot[i] + spin[i] * t, a(co, f))
                if (kind[i] == TWINKLE) { fill.color = a(Color.WHITE, f * 0.9f); c.drawCircle(px(i, t), py(i, t), q * 0.17f, fill) }
            }
            FIRE -> {
                val u = 1f + t * (pal.size - 2); val k = min(pal.size - 2, u.toInt()); val hot = Tint.mix(pal[k], pal[k + 1], u - k); val q = s * (if (t < 0.2f) 0.55f + t * 2.25f else 1f - (t - 0.2f) * 0.85f)
                val hx = px(i, t) + sin(own[i] * TAU + t * 9f) * 2.6f * dp; val hy = y[i] + dy[i] * t; val f = 0.88f * fade(t, 0.5f)
                shape(c, flame, hx, hy, q, rot[i], a(hot, f)); if (t < 0.55f) shape(c, flame, hx, hy + q * 0.24f, q * 0.5f, rot[i], a(Tint.mix(hot, pal[0], 0.75f), f))
            }
            BURST -> { // the spiky cloud of a comic
                val grow = min(1f, t * 4.5f); val q = s * (0.45f + 0.55f * ease(grow) + 0.1f * sin(grow * PI.toFloat())); val f = fade(t, 0.5f)
                burst.rewind(); for (k in 0 until 22) { val an = own[i] * TAU + k * TAU / 22; val d = q * if (k % 2 == 0) 0.88f + 0.2f * part(own[i], k) else 0.62f; if (k == 0) burst.moveTo(x[i] + cos(an) * d, y[i] + sin(an) * d) else burst.lineTo(x[i] + cos(an) * d, y[i] + sin(an) * d) }; burst.close()
                fill.color = a(pal[0], (if (light) 0.55f else 0.07f) * f); c.drawPath(burst, fill)
                line.strokeWidth = 4.6f * dp; line.color = a(pal[2], f); c.drawPath(burst, line); line.strokeWidth = 2.2f * dp; line.color = a(if (light) pal[2] else pal[0], f); c.drawPath(burst, line)
            }
            RAY -> {
                val f = fade(t, 0.55f); val d = 37f * dp + 13f * dp * ease(t); val deg = (Math.atan2(dy[i].toDouble(), dx[i].toDouble()) * 180 / PI).toFloat() + 90f
                shape(c, wedge, x[i] + dx[i] / dp * d, y[i] + dy[i] / dp * d, s * (1 - 0.5f * t), deg, a(co, f))
            }
            EMOJI -> {
                val grow = min(1f, t * 6f); val hx = px(i, t) + sin(rot[i] + t * 5f) * 5f * dp; val hy = y[i] + dy[i] * (0.4f * ease(t) + 0.6f * t)
                c.save(); c.translate(hx, hy); c.rotate(spin[i]); val q = 0.4f + 0.6f * grow; c.scale(q, q)
                text.typeface = null; text.textSize = s; text.color = a(Color.BLACK, fade(t, 0.55f)); c.drawText(emoji, 0f, s * 0.35f, text); c.restore()
            }
        }
    }
    private val burst = Path()

    companion object {
        const val N = 40
        private const val SEED = 0x2545F491
        private const val TAU = 6.2831855f
        private const val PARTY_MS = 1700f
        private val PARTY = intArrayOf(0xFFFF4D6D.toInt(), 0xFFFFC93C.toInt(), 0xFF36C98F.toInt(), 0xFF3FA7FF.toInt(), 0xFFA66BFF.toInt(), 0xFFFF8A3D.toInt())
        // The effects, in the order of Fx.ALL; then the parts they are made of.
        private const val SPARK = 0; private const val BUBBLE = 1; private const val BLOCK = 2; private const val CONFETTI = 3; private const val RIPPLE = 4; private const val BOLT = 5
        private const val HEART = 6; private const val INK = 7; private const val PIXEL = 8; private const val PETAL = 9; private const val STAR = 10; private const val FIRE = 11; private const val POP = 12
        private const val GLOW = 20; private const val RING = 21; private const val DROP = 22; private const val BLOT = 23; private const val TWINKLE = 24; private const val EMBER = 25
        private const val BURST = 26; private const val RAY = 27; private const val EMOJI = 28
    }
}

/**
 * The transparent layer the effects are drawn on, over the keys and under the letter bubbles. It never takes a touch, asks
 * for no size of its own, and draws only while something moves: each frame asks for the next one, and the last does not.
 */
@SuppressLint("ViewConstructor")
class FxLayer(context: Context) : View(context) {
    val fx = KeyFx(resources.displayMetrics.density)
    private var lastFrame = 0L
    private var slow = 0
    /** Frames asked for and drawn so far (tests: an idle layer asks for none). */
    internal var frames = 0; private set

    init { isClickable = false; isFocusable = false; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    @SuppressLint("ClickableViewAccessibility") override fun onTouchEvent(event: MotionEvent?) = false
    override fun hasOverlappingRendering() = false
    override fun onMeasure(ws: Int, hs: Int) =
        setMeasuredDimension(MeasureSpec.getSize(ws), if (MeasureSpec.getMode(hs) == MeasureSpec.EXACTLY) MeasureSpec.getSize(hs) else 0)

    /** Where [v] starts on this layer. They share an ancestor; walking up to it allocates nothing. */
    fun offsetX(v: View): Float { var x = 0f; var p: View? = v; while (p != null && p !== parent) { x += p.left + p.translationX; p = p.parent as? View }; return x - left }
    fun offsetY(v: View): Float { var y = 0f; var p: View? = v; while (p != null && p !== parent) { y += p.top + p.translationY; p = p.parent as? View }; return y - top }

    fun stop() { fx.clear(); invalidate() }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        if (!fx.draw(c, now)) { lastFrame = 0L; return }
        // Frames that keep coming late: this phone (or this moment) has better things to do.
        if (lastFrame != 0L && !fx.thin) { val gap = now - lastFrame; if (gap in 34..250) slow++ else if (slow > 0 && gap < 20) slow--; if (slow > 12) fx.thin = true }
        lastFrame = now; frames++
        postInvalidateOnAnimation()
    }
    /** The keyboard opens again: another chance for all the particles. */
    fun fresh() { fx.thin = false; slow = 0; lastFrame = 0L }
}
