package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Duration
import kotlin.math.max
import kotlin.math.min

/** The keys' look: shapes, art, fonts, motion, the custom theme and the tiny previews (renders + measured rules). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class LookTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val out = File("build/screenshots/look").apply { mkdirs() }
    private val words = listOf(BarItem(icon = "grid", style = BarStyle.ICON), BarItem("שלומי", weight = 1f),
        BarItem("שלום", style = BarStyle.BEST, weight = 1.2f), BarItem("שלוש", weight = 1f))
    private val w = 1236

    private class Board(val root: FrameLayout, val kb: KeyboardView, val bar: TopBar, val ov: PreviewOverlay)

    private fun board(t: KbTheme, shape: String = "soft", layout: Layout = Layouts.hebrew(true), items: List<BarItem> = words, w: Int = this.w, setup: KeyboardView.() -> Unit = {}): Board {
        val ov = PreviewOverlay(app)
        val kb = KeyboardView(app, ov).apply { theme = t; keyShape = shape; this.layout = layout; setup() }
        val bar = TopBar(app).apply { theme = t; setItems(items); bgTotalHeight = barHeight() + kb.desiredHeight() }
        kb.bgOffsetY = bar.barHeight()
        val col = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL; addView(bar); addView(kb) }
        val root = FrameLayout(app).apply { addView(col); addView(ov, FrameLayout.LayoutParams(-1, -1)) }
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        kb.keyWidthPx()
        return Board(root, kb, bar, ov)
    }

    private fun shot(v: View): Bitmap = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
    private fun save(b: Bitmap, name: String) = FileOutputStream(File(out, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private val artThemes get() = Themes.ALL.filter { it.art != null }

    @Test fun artThemes() { for (t in artThemes) save(shot(board(t).root), "art_${t.id}") }

    @Test fun rawArt() {
        for (t in artThemes) {
            val b = Bitmap.createBitmap(w, 960, Bitmap.Config.ARGB_8888)
            ThemeArt.paint(Canvas(b), t, w.toFloat(), 960f)
            val t0 = System.nanoTime(); ThemeArt.paint(Canvas(b), t, w.toFloat(), 960f)
            println("ART ${t.id} ${(System.nanoTime() - t0) / 1_000_000} ms"); save(b, "raw_${t.id}")
        }
    }

    @Test fun shapes() {
        for (id in listOf("dark", "light", "jerusalem", "sea", "black", "glass")) for (s in listOf("soft", "round", "square", "drop"))
            save(shot(board(Themes.ALL.first { it.id == id }, s).root), "shape_${id}_$s")
    }

    @Test fun fonts() {
        for (f in KeyFonts.ALL) {
            Prefs(app).keyFont = f.id
            save(shot(board(Themes.ALL.first { it.id == "light" }, layout = Layouts.hebrew(true)).root), "font_he_${f.id}")
            save(shot(board(Themes.ALL[0], layout = Layouts.english(true)).root), "font_en_${f.id}")
        }
        Prefs(app).keyFont = ""
    }

    @Test fun minis() {
        val list = Themes.ALL + Themes.makeCustom(0xFF203040.toInt(), 0xFF35506A.toInt(), 0xFFFFC857.toInt())
        val cols = 6; val cw = 288; val ch = 210; val g = 30
        val b = Bitmap.createBitmap(cols * (cw + g) + g, ((list.size + cols - 1) / cols) * (ch + g) + g, Bitmap.Config.ARGB_8888); b.eraseColor(0xFFF3F4F8.toInt())
        val c = Canvas(b)
        list.forEachIndexed { i, t -> val x = g + (i % cols) * (cw + g).toFloat(); val y = g + (i / cols) * (ch + g).toFloat(); ThemeMini.draw(c, RectF(x, y, x + cw, y + ch), t, app) }
        save(b, "minis")
    }

    private fun touch(kb: KeyboardView, action: Int, x: Float, y: Float) { val t = SystemClock.uptimeMillis(); kb.onTouchEvent(MotionEvent.obtain(t, t, action, x, y, 0)) }
    private fun later(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun motion() {
        for ((id, shape) in listOf("dark" to "soft", "jerusalem" to "drop", "light" to "drop", "sea" to "round", "negev" to "soft", "citrus" to "square")) {
            val b = board(Themes.ALL.first { it.id == id }, shape); val kb = b.kb
            shot(b.root)
            val k = kb.keys.first { it.key.label == "ג" }
            touch(kb, MotionEvent.ACTION_DOWN, k.rect.centerX(), k.rect.centerY()); later(120)
            save(shot(b.root), "press_${id}_$shape")
            later(300); save(shot(b.root), "popup_${id}_$shape")
            touch(kb, MotionEvent.ACTION_CANCEL, 0f, 0f)
            val sp = kb.keys.first { it.key.code == Codes.ENTER }
            touch(kb, MotionEvent.ACTION_DOWN, sp.rect.centerX(), sp.rect.centerY()); later(20)
            touch(kb, MotionEvent.ACTION_UP, sp.rect.centerX(), sp.rect.centerY())
            touch(kb, MotionEvent.ACTION_DOWN, k.rect.centerX(), k.rect.centerY()); later(10); touch(kb, MotionEvent.ACTION_UP, k.rect.centerX(), k.rect.centerY()); later(45)
            save(shot(b.root), "release_${id}_$shape")
            // glide ש ל ו ם
            val pts = "שלום".map { ch -> kb.keys.first { it.key.label == ch.toString() }.rect.let { it.centerX() to it.centerY() } }
            touch(kb, MotionEvent.ACTION_DOWN, pts[0].first, pts[0].second)
            for (i in 1 until pts.size) for (q in 1..16) { later(12); val f = q / 16f; touch(kb, MotionEvent.ACTION_MOVE, pts[i - 1].first + (pts[i].first - pts[i - 1].first) * f, pts[i - 1].second + (pts[i].second - pts[i - 1].second) * f + 26f * kotlin.math.sin(f * 3.14f)) }
            save(shot(b.root), "glide_${id}_$shape")
            touch(kb, MotionEvent.ACTION_CANCEL, 0f, 0f)
        }
    }

    @Test fun launcherIcon() {
        val d = app.getDrawable(R.mipmap.ic_launcher) as android.graphics.drawable.AdaptiveIconDrawable
        val b = Bitmap.createBitmap(1560, 440, Bitmap.Config.ARGB_8888); b.eraseColor(0xFFE9ECF2.toInt()); val c = Canvas(b)
        val s = 360f
        fun icon(x: Float, y: Float, s: Float, round: Boolean) {
            c.save(); val clip = android.graphics.Path(); if (round) clip.addOval(x, y, x + s, y + s, android.graphics.Path.Direction.CW) else KeyForm.smooth(clip, RectF(x, y, x + s, y + s), s * 0.3f)
            c.clipPath(clip); val m = s * 0.25f
            for (l in listOf(d.background, d.foreground)) { l.setBounds((x - m).toInt(), (y - m).toInt(), (x + s + m).toInt(), (y + s + m).toInt()); l.draw(c) }
            c.restore()
        }
        icon(40f, 40f, s, false); icon(440f, 40f, s, true); icon(850f, 60f, 144f, false); icon(850f, 250f, 72f, true)
        // themed (one color) variant
        val mono = app.getDrawable(R.drawable.ic_launcher_monochrome)!!
        c.save(); val clip = android.graphics.Path().apply { addOval(1100f, 40f, 1460f, 400f, android.graphics.Path.Direction.CW) }; c.clipPath(clip); c.drawColor(0xFFD5E3F7.toInt())
        mono.setTint(0xFF1B3A63.toInt()); mono.setBounds(1010, -50, 1550, 490); mono.draw(c); c.restore()
        save(b, "icon")
        assertNotNull(d.foreground)
    }

    @Test fun borderlessPhotoAndWindow() {
        for (id in listOf("jerusalem", "sea", "mosaic", "forest", "light", "citrus")) save(shot(board(Themes.ALL.first { it.id == id }) { borderless = true }.root), "bare_$id")
        val photo = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888); val c = Canvas(photo)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 1200f, 900f, 0xFFFF7A3D.toInt(), 0xFF2A5B86.toInt(), android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 1200f, 900f, p); p.shader = null
        for (i in 0..40) { p.color = if (i % 2 == 0) 0xAAFFFFFF.toInt() else 0xAA102030.toInt(); c.drawCircle((i * 197 % 1200).toFloat(), (i * 331 % 900).toFloat(), 30f + i, p) }
        for ((id, sh) in listOf("dark" to "soft", "light" to "round", "dark" to "drop", "light" to "drop")) {
            val b = board(Themes.ALL.first { it.id == id }, sh) { bgImage = photo }; b.bar.bgImage = photo; save(shot(b.root), "photo_${id}_$sh")
        }
    }

    // ---------------- measured rules ----------------

    private val customs = listOf(Triple(0xFF203040, 0xFF35506A, 0xFFFFC857), Triple(0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF), Triple(0xFF000000, 0xFF000000, 0xFF000000),
        Triple(0xFF808080, 0xFF777777, 0xFF7F7F7F), Triple(0xFFFFFF00, 0xFFFF00FF, 0xFF00FFFF), Triple(0xFF8E44AD, 0xFFE67E22, 0xFF2ECC71), Triple(0xFFF6D9E6, 0xFFB08090, 0xFFE5484D))
        .map { (a, b, c) -> Themes.makeCustom(a.toInt(), b.toInt(), c.toInt()) }

    /** Contrast that all but the worst [skip] share of [px] reach against [ink]. */
    private fun contrastOver(px: IntArray, ink: Int, skip: Float): Float = px.map { Tint.contrast(ink, it) }.sorted()[(px.size * skip).toInt()]

    @Test fun labelsAreReadableOnEveryKeyOfEveryTheme() {
        val bad = ArrayList<String>()
        for (t in Themes.ALL + Themes.ALL.filter { it.art != null }.map { it.copy(art = null, name = it.name + " בלי ציור") } + customs) for (shape in listOf("soft", "drop")) {
            val b = board(t, shape); shot(b.root); val img = b.kb.bodiesForTest()!!
            for (kg in b.kb.keys) {
                val r = kg.form!!.top; val x0 = (r.left + r.width() * 0.2f).toInt(); val y0 = (r.top + r.height() * 0.25f).toInt()
                val pw = (r.width() * 0.6f).toInt(); val ph = (r.height() * 0.55f).toInt()
                val px = IntArray(pw * ph); img.getPixels(px, 0, pw, x0, y0, pw, ph)
                val ink = when (kg.key.kind) { KeyKind.ENTER -> t.accentLabel; KeyKind.FUNCTION -> t.fnLabel; KeyKind.SPACE -> t.hint; else -> t.label }
                val want = if (kg.key.kind == KeyKind.SPACE) 3f else 4.5f
                val got = contrastOver(px.filterIndexed { i, _ -> i % 7 == 0 }.toIntArray(), ink, 0.02f)
                if (got < want - 0.005f) bad += "${t.id}/${t.name}/$shape ${kg.key.label}: ${"%.2f".format(got)}"
            }
        }
        assertTrue(bad.groupBy { it.substringBefore(' ') }.map { it.value.size.toString() + "x " + it.value.minByOrNull { v -> v.takeLast(4) } }.joinToString("\n"), bad.isEmpty())
    }

    /** Distance rule on real pixels: letters are drawn red, hints green, everything else black. Returns the keys where they are closer than [gap] px. */
    private fun hintsTooClose(t: KbTheme, shape: String, gap: Int, layout: Layout = Layouts.hebrew(true), setup: KeyboardView.() -> Unit): List<String> {
        val k = 0xFF000000.toInt()
        val b = board(t.copy(art = null, bgTop = k, bgBottom = k, key = k, fnKey = k, keyShadow = 0, keyStroke = 0, label = 0xFFFF0000.toInt(), hint = 0xFF00FF00.toInt()), shape, layout, setup = setup)
        val img = shot(b.kb); val bad = ArrayList<String>()
        for (kg in b.kb.keys) {
            if (kg.key.hint == null) continue
            val r = kg.rect; val kw = r.width().toInt(); val kh = r.height().toInt(); val px = IntArray(kw * kh); img.getPixels(px, 0, kw, r.left.toInt(), r.top.toInt(), kw, kh)
            fun red(p: Int) = (p shr 16 and 255) - (p shr 8 and 255) > 90
            fun green(p: Int) = (p shr 8 and 255) - (p shr 16 and 255) > 60
            val hits = px.indices.any { i -> green(px[i]) && (-gap..gap).any { dy -> val y = i / kw + dy; y in 0 until kh && (max(0, i % kw - gap)..min(kw - 1, i % kw + gap)).any { x -> red(px[y * kw + x]) } } }
            if (hits) bad += kg.key.label
            if (px.none(::green)) bad += kg.key.label + " (no hint)"
            // Nothing is cut off at the key's edge.
            if ((0 until kw).any { x -> red(px[(kh - 1) * kw + x]) || green(px[x]) } || (0 until kh).any { y -> green(px[y * kw]) || red(px[y * kw]) || red(px[y * kw + kw - 1]) }) bad += kg.key.label + " (cut)"
        }
        return bad
    }

    @Test fun hintsKeepClearOfTheLettersInEveryFont() {
        val bad = ArrayList<String>(); val p = Prefs(app)
        // font, height %, letter size
        fun check(name: String, t: KbTheme) {
            for (shape in listOf("soft", "round", "drop")) for ((h, z) in listOf(100 to 1f, 100 to 1.15f, 130 to 1.15f, 75 to 1f)) {
                val l = hintsTooClose(t, shape, 2) { heightPercent = h; labelSize = z }
                if (l.isNotEmpty()) bad += "$name $shape $h% x$z: $l"
            }
        }
        try {
            for (f in KeyFonts.ALL) { p.keyFont = f.id; check(f.id.ifEmpty { "heebo" }, Themes.ALL[0]) }
            p.keyFont = ""; for (t in Themes.ALL.filter { it.hasDecorativeFont }) check(t.id, t)
        } finally { p.keyFont = "" }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun hintsStayBigEnoughOnALowKeyboard() {
        val b = board(Themes.ALL[0].copy(label = 0xFFFF0000.toInt(), hint = 0xFF00FF00.toInt())) { heightPercent = 70 }; val img = shot(b.kb)
        val r = b.kb.keys.first { it.key.label == "ם" }.rect
        val rows = (r.top.toInt()..r.centerY().toInt()).filter { y -> (r.left.toInt()..r.centerX().toInt()).any { x -> img.getPixel(x, y).let { (it shr 8 and 255) - (it shr 16 and 255) > 80 } } }
        assertTrue("the hint is ${rows.size} px high", rows.size >= 13)
    }

    /** How clearly each letter and hint stands out from what is really around it: contrast with the pixels just outside its strokes, 5 worst percent left out. */
    private fun worstAround(b: Board, ink: Int, y0: Float, y1: Float): Pair<Float, String> {
        val img = shot(b.kb)
        return b.kb.keys.filter { it.key.isLetter && it.key.hint != null }.map { kg ->
            val r = kg.rect; val kw = r.width().toInt(); val kh = (r.height() * (y1 - y0)).toInt(); val px = IntArray(kw * kh)
            img.getPixels(px, 0, kw, r.left.toInt(), (r.top + r.height() * y0).toInt(), kw, kh)
            fun isInk(x: Int, y: Int) = x in 0 until kw && y in 0 until kh && px[y * kw + x].let { p -> listOf(0, 8, 16).all { kotlin.math.abs((p shr it and 255) - (ink shr it and 255)) < 14 } }
            val ring = ArrayList<Int>()
            for (y in 0 until kh) for (x in 0 until kw) if (!isInk(x, y)) {
                var near = 9; for (dy in -3..3) for (dx in -3..3) if (isInk(x + dx, y + dy)) near = min(near, max(kotlin.math.abs(dx), kotlin.math.abs(dy)))
                if (near == 3) ring += px[y * kw + x] // (1 and 2 are the smoothed edge of the stroke)
            }
            assertTrue("${kg.key.label}: ink not found", ring.size > 20)
            contrastOver(ring.toIntArray(), ink, 0.05f) to kg.key.label
        }.minByOrNull { it.first }!!
    }

    private fun photo(): Bitmap {
        val photo = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888); val c = Canvas(photo); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        c.drawColor(0xFFB06A50.toInt())
        for (i in 0..40) { p.color = if (i % 2 == 0) 0xAAFFFFFF.toInt() else 0xAA102030.toInt(); c.drawCircle((i * 197 % 1200).toFloat(), (i * 331 % 900).toFloat(), 30f + i, p) }
        return photo
    }

    @Test fun lettersAndHintsWithoutFramesAreReadableOnAnyPicture() {
        val bad = ArrayList<String>()
        for ((name, pic) in listOf("art" to null, "photo" to photo())) for (t in Themes.ALL) {
            if (pic == null && t.art == null) continue
            val b = board(t) { borderless = true; bgImage = pic }
            val l = worstAround(b, t.label, 0.32f, 1f); val h = worstAround(b, Tint.mix(t.hint, t.label, 0.7f), 0f, 0.27f)
            println("TIME bare $name ${t.id} letters=$l hints=$h")
            if (l.first < 3.5f || h.first < 2.2f) bad += "$name ${t.id} letters=$l hints=$h"
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun lettersOnKeysAreReadableOverAPhoto() {
        val bad = ArrayList<String>(); val pic = photo()
        for (t in Themes.ALL) {
            val b = board(t) { bgImage = pic }; shot(b.root); val img = b.kb.bodiesForTest()!!
            for (kg in b.kb.keys) {
                if (kg.key.kind != KeyKind.CHAR) continue
                val r = kg.rect; val pw = (r.width() * 0.6f).toInt(); val ph = (r.height() * 0.55f).toInt(); val px = IntArray(pw * ph)
                img.getPixels(px, 0, pw, (r.left + r.width() * 0.2f).toInt(), (r.top + r.height() * 0.25f).toInt(), pw, ph)
                val got = contrastOver(px, t.label, 0.05f); if (got < 4f) bad += "${t.id} ${kg.key.label} $got"
            }
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun raisedSignsComeTowardsTheMiddleAndLowOnesStayLow() {
        val b = board(Themes.ALL[0], layout = Layouts.symbols2("he")); val img = shot(b.kb)
        /** Middle of the sign's ink, as a share of the key's height. */
        fun middle(label: String): Float {
            val r = b.kb.keys.first { it.key.label == label }.rect
            val ys = (r.top.toInt() + 6..r.bottom.toInt() - 6).filter { y -> (r.left.toInt() + 12..r.right.toInt() - 12).any { x -> Tint.lum(img.getPixel(x, y)) > 0.45f } }
            return ((ys.first() + ys.last()) / 2f - r.top) / r.height()
        }
        for (s in listOf("™", "°", "״", "׳", "`")) assertTrue("$s at ${middle(s)}", middle(s) in 0.39f..0.5f)
        assertTrue("the period is low: ${middle(".")}", middle(".") > 0.58f)
    }

    @Test fun wordsInTheStripAreReadableOnTheArt() {
        val bad = ArrayList<String>()
        for (t in Themes.ALL + customs) {
            val b = board(t, items = emptyList()); val h = b.bar.barHeight(); val img = shot(b.root)
            val ph = h * 5 / 10; val px = IntArray(w * ph); img.getPixels(px, 0, w, 0, h * 25 / 100, w, ph)
            val s = px.filterIndexed { i, _ -> i % 11 == 0 }.map { if (t.keyStyle == null) it else KeyboardView.over(KeyboardView.withAlpha(t.bgTop, t.veil), it) }.toIntArray() // the worlds: every word and icon lies on its veil
            val main = contrastOver(s, t.stripText, 0.03f); val side = contrastOver(s, KeyboardView.blend(t.stripText, t.bgTop, 0.25f), 0.05f)
            println("TIME strip ${t.id} $main $side")
            if (main < 4.5f || side < 3f) bad += "${t.id} main=$main side=$side"
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun customThemeIsReadableWhateverIsPicked() {
        val r = java.util.Random(3)
        repeat(3000) {
            val t = Themes.makeCustom(r.nextInt(), r.nextInt(), r.nextInt())
            val hex = "%08x %08x %08x".format(t.bgTop, t.key, t.accent)
            assertTrue("label $hex", Tint.contrast(t.label, t.key) >= 4.5f)
            assertTrue("fn $hex", Tint.contrast(t.fnLabel, t.fnKey) >= 4.5f)
            assertTrue("hint $hex", Tint.contrast(t.hint, t.key) >= 3f)
            assertTrue("strip $hex", Tint.contrast(t.stripText, t.bgTop) >= 4.5f)
            assertTrue("enter $hex", Tint.contrast(t.accentLabel, t.accent) >= 4.5f && Tint.contrast(t.accentLabel, t.accent2) >= 4.5f)
            assertEquals("opaque", 0xff, t.key ushr 24)
        }
    }

    @Test fun customThemeIsListedOnceSavedAndSurvivesBadText() {
        val p = Prefs(app); p.customTheme = ""
        assertNull(Themes.available(app).firstOrNull { it.id == Themes.CUSTOM_ID })
        p.customTheme = Themes.formatCustom(0xFF203040.toInt(), 0xFF35506A.toInt(), 0xFFFFC857.toInt())
        val t = Themes.byId(app, "custom")
        assertEquals("custom", t.id); assertEquals(0xFF35506A.toInt(), t.key); assertEquals(0xFFFFC857.toInt(), t.accent)
        p.customTheme = "4280299584,4281684074,4294953047" // the same numbers written unsigned
        assertEquals(0xFF35506A.toInt(), Themes.byId(app, "custom").key)
        for (bad in listOf("1,2", "a,b,c", ",,", "1,2,3,4")) { p.customTheme = bad; assertEquals(bad, Themes.ALL[0].id, Themes.byId(app, "custom").id) }
        p.customTheme = ""
    }

    @Test fun chosenAccentKeepsEnterReadable() {
        for (t in listOf(Themes.ALL[0], Themes.ALL[3])) for (col in Themes.ACCENTS.drop(1)) {
            val a = Themes.withAccent(t, col)
            assertEquals(col, a.accent)
            assertTrue("%08x".format(col), Tint.contrast(a.accentLabel, a.accent) >= 4.49f && Tint.contrast(a.accentLabel, a.accent2) >= 4.49f)
        }
    }

    @Test fun keyFontChoiceChangesPlainThemesOnly() {
        val p = Prefs(app); p.keyFont = ""
        val plain = Themes.labelFont(app, Themes.ALL[0]); val rashi = Themes.labelFont(app, Themes.ALL.first { it.id == "rashi" })
        for (f in KeyFonts.ALL.drop(1)) {
            p.keyFont = f.id
            val chosen = Themes.labelFont(app, Themes.ALL[0])
            assertTrue(f.id, chosen !== plain); assertTrue(chosen === KeyFonts.typeface(app, f.id))
            assertTrue("Rashi keeps its script", rashi === Themes.labelFont(app, Themes.ALL.first { it.id == "rashi" }))
            val paint = android.graphics.Paint().apply { typeface = chosen }
            for (ch in "אבגדהוזחטיכךלמםנןסעפףצץקרשתabcxyzABCXYZ0123456789.,?!@#₪") assertTrue("${f.id} $ch", paint.hasGlyph(ch.toString()))
        }
        p.keyFont = "no-such-font"; assertTrue(plain === Themes.labelFont(app, Themes.ALL[0]))
        p.keyFont = ""
    }

    @Test fun artIsTheSameEveryTimeAndContinuesAcrossTheSeam() {
        for (t in artThemes) {
            val a = Bitmap.createBitmap(400, 320, Bitmap.Config.ARGB_8888); val b = Bitmap.createBitmap(400, 320, Bitmap.Config.ARGB_8888)
            ThemeArt.paint(Canvas(a), t, 400f, 320f); ThemeArt.paint(Canvas(b), t, 400f, 320f)
            assertTrue(t.id, a.sameAs(b))
            // Strip and keys drawn separately = the whole picture.
            val whole = Bitmap.createBitmap(400, 320, Bitmap.Config.ARGB_8888); ThemeArt.draw(Canvas(whole), t, 400, 320, 0, 320)
            val parts = Bitmap.createBitmap(400, 320, Bitmap.Config.ARGB_8888); val c = Canvas(parts)
            ThemeArt.draw(c, t, 400, 44, 0, 320); c.translate(0f, 44f); ThemeArt.draw(c, t, 400, 276, 44, 320)
            assertTrue("${t.id} seam", whole.sameAs(parts))
            // The last line meets the navigation bar's color.
            assertTrue("${t.id} bottom", Tint.contrast(whole.getPixel(200, 319), t.bgBottom) < 1.06f)
        }
    }

    // ---------------- motion ----------------

    private class Log : KeyboardListener {
        val keys = ArrayList<String>(); val texts = ArrayList<String>()
        override fun onPress(key: Key) {}
        override fun onKey(key: Key) { keys += key.label }
        override fun onText(text: String) { texts += text }
        override fun onDeleteRepeat(count: Int) {}
        override fun onCursorDrag(steps: Int) {}
        override fun onShiftLongPress() {}
        override fun onShiftChordRelease() {}
        override fun onLangLongPress() {}
        override fun onGlide(points: List<android.graphics.PointF>) {}
    }

    @Test fun animationsNeverHoldBackAKey() {
        val b = board(Themes.ALL[0], "drop"); val log = Log(); b.kb.listener = log; b.kb.glideEnabled = false
        for (ch in "שלוםשלום") {
            val r = b.kb.keys.first { it.key.label == ch.toString() }.rect
            touch(b.kb, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY()); touch(b.kb, MotionEvent.ACTION_UP, r.centerX(), r.centerY())
        }
        assertEquals("all typed with no time passing", "שלוםשלום", log.keys.joinToString(""))
    }

    @Test fun holdingAKeyWithoutSlidingTypesItsFirstSign() {
        // A held finger always trembles a little. Before, the sign that happened to be above it was typed: "/" gave "!" and "." gave ";".
        val layouts = listOf(Layouts.hebrew(true), Layouts.hebrew(false, deleteTop = false), Layouts.english(false), Layouts.english(true, FieldKind.URL), Layouts.symbols("he"), Layouts.symbols2("he"), Layouts.numpad(true), Layouts.numpad(false))
        val act = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        for (l in layouts) for ((w, h) in listOf(1236 to 100, 1013 to 130, 760 to 75)) {
            val b = board(Themes.ALL[0], layout = l, w = w) { heightPercent = h; animations = false }; val log = Log(); b.kb.listener = log
            act.setContentView(b.root, android.view.ViewGroup.LayoutParams(w, -2)); later(50); b.kb.keyWidthPx() // (in a window, so the popup knows where the keys are)
            for (kg in b.kb.keys.toList()) {
                if (kg.key.popup.isEmpty()) continue
                val r = kg.rect; val name = "${l.id} $w $h% ${kg.key.label}"; val y = r.centerY()
                for (dx in listOf(-0.4f, 0f, 0.4f)) {
                    val x = r.centerX() + dx * r.width(); if (b.kb.keyAt(x, y) !== kg) continue
                    log.texts.clear(); touch(b.kb, MotionEvent.ACTION_DOWN, x, y); later(400)
                    touch(b.kb, MotionEvent.ACTION_MOVE, x + 9, y + 6); touch(b.kb, MotionEvent.ACTION_UP, x - 8, y - 9)
                    assertEquals("$name held at $dx", listOf(kg.key.popup[0]), log.texts)
                }
                // The box is all on the screen and does not cover the key; the first sign is right above the finger.
                fun open() { log.texts.clear(); touch(b.kb, MotionEvent.ACTION_DOWN, r.centerX(), y); later(400) }
                open(); val box = RectF(b.ov.popupBoxForTest()); val cells = b.ov.popupCellsForTest().map { RectF(it) }
                assertTrue("$name $box", box.left >= 0 && box.right <= w && box.top >= 0 && (box.bottom <= r.top + b.bar.height + 1 || w < 1000)) // (two rows do not fit above the top row of a 250 dp wide keyboard)
                assertTrue("$name first ${cells[0]}", r.centerX() in cells[0].left..cells[0].right && cells[0].bottom == cells.maxOf { it.bottom })
                touch(b.kb, MotionEvent.ACTION_CANCEL, 0f, 0f); assertTrue("$name cancelled", log.texts.isEmpty())
                // Every sign can be reached by sliding to it.
                for (i in cells.indices) { open(); val x = cells[i].centerX(); val cy = cells[i].centerY() - b.bar.height; touch(b.kb, MotionEvent.ACTION_MOVE, x, cy); touch(b.kb, MotionEvent.ACTION_UP, x, cy); assertEquals("$name slid to $i", listOf(kg.key.popup[i]), log.texts) }
            }
        }
    }

    @Test fun theBubbleOfADigitUsesTheFontOfItsKey() {
        val p = Prefs(app)
        try {
            p.keyFont = "gveret"; val b = board(Themes.ALL[0])
            for (label in listOf("7", "ש")) { val r = b.kb.keys.first { it.key.label == label }.rect
                touch(b.kb, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY()); assertTrue(label, b.ov.previewFontForTest() === KeyFonts.typeface(app, "gveret")); touch(b.kb, MotionEvent.ACTION_CANCEL, 0f, 0f) }
        } finally { p.keyFont = "" }
    }

    @Test fun aReleasedKeyComesBackToExactlyTheRestingLook() {
        for (shape in listOf("soft", "round", "square", "drop")) for (anim in listOf(true, false)) {
            val b = board(Themes.ALL.first { it.id == "sea" }, shape); b.kb.animations = anim
            val rest = shot(b.kb); val r = b.kb.keys.first { it.key.label == "ג" }.rect
            touch(b.kb, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY())
            assertTrue("$shape: the press shows in the very first frame", !rest.sameAs(shot(b.kb)))
            touch(b.kb, MotionEvent.ACTION_UP, r.centerX(), r.centerY()); later(400)
            assertTrue("$shape $anim", rest.sameAs(shot(b.kb)))
        }
    }

    @Test fun changingTheLayoutWhileAKeyStillGlowsLeavesNoOldKeyBehind() {
        // Letters and symbols have the same height, so the old page dissolves into the new one: compare with a change
        // that no key press came before, during the dissolve and after it.
        fun change(press: Boolean): Pair<Bitmap, Bitmap> {
            val b = board(Themes.ALL[0]); shot(b.root)
            val r = b.kb.keys.first { it.key.code == Codes.SYMBOLS }.rect
            if (press) { touch(b.kb, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY()); touch(b.kb, MotionEvent.ACTION_UP, r.centerX(), r.centerY()) }
            b.kb.layout = Layouts.symbols("he"); val during = shot(b.kb); later(400)
            return during to shot(b.kb)
        }
        val pressed = change(true); val plain = change(false)
        assertTrue(pressed.first.sameAs(plain.first)); assertTrue(pressed.second.sameAs(plain.second))
        // Against a fresh board: a rounding step of one color level is not a leftover key.
        val fresh = shot(board(Themes.ALL[0], layout = Layouts.symbols("he")).kb); val got = pressed.second
        fun px(x: Bitmap) = IntArray(x.width * x.height).also { x.getPixels(it, 0, x.width, 0, 0, x.width, x.height) }
        assertEquals(fresh.height, got.height); val f = px(fresh); val g = px(got)
        assertTrue(f.indices.all { i -> listOf(0, 8, 16).all { kotlin.math.abs((f[i] shr it and 255) - (g[i] shr it and 255)) <= 2 } })
    }

    @Test fun drawingIsCheapEnough() {
        for ((id, bare) in listOf("dark" to false, "sea" to false, "almond" to false, "almond" to true)) {
            val b = board(Themes.ALL.first { it.id == id }, "drop") { borderless = bare }; shot(b.root)
            val out = Bitmap.createBitmap(b.kb.width, b.kb.height, Bitmap.Config.ARGB_8888); val c = Canvas(out)
            fun ms(n: Int, f: () -> Unit): Float { repeat(10) { f() }; val t0 = System.nanoTime(); repeat(n) { f() }; return (System.nanoTime() - t0) / 1e6f / n }
            val full = ms(10) { b.kb.dirty(); b.kb.draw(c) }
            var s = 0; val labels = ms(10) { s = 1 - s; b.kb.shiftState = s; b.kb.draw(c) }
            val r = b.kb.keys.first { it.key.label == "ג" }.rect; val idle = ms(20) { b.kb.draw(c) }
            touch(b.kb, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY()); val press = ms(20) { b.kb.draw(c) }; touch(b.kb, MotionEvent.ACTION_CANCEL, 0f, 0f)
            println("TIME $id ${if (bare) "borderless " else ""}full=$full labels=$labels idle=$idle pressed=$press")
            assertTrue("a pressed key costs ${press - idle} ms", press - idle < 8f)
        }
    }

    @Test fun themeChangeDissolvesAndEndsClean() {
        val act = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val kb = KeyboardView(app, null).apply { theme = Themes.ALL[0]; layout = Layouts.hebrew(true) }
        act.setContentView(kb, android.view.ViewGroup.LayoutParams(w, -2)); later(50)
        val old = shot(kb)
        kb.theme = Themes.ALL[3]
        val first = shot(kb); later(80); val mid = shot(kb); later(400); val end = shot(kb)
        val x = kb.width / 2; val y = 4
        assertEquals("starts from the old look", old.getPixel(x, y), first.getPixel(x, y))
        assertTrue("half way", Tint.lum(mid.getPixel(x, y)) in Tint.lum(old.getPixel(x, y)) + 0.05f..Tint.lum(end.getPixel(x, y)) - 0.02f)
        val fresh = KeyboardView(app, null).apply { theme = Themes.ALL[3]; layout = Layouts.hebrew(true) }
        fresh.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), 0); fresh.layout(0, 0, fresh.measuredWidth, fresh.measuredHeight)
        assertTrue(end.sameAs(shot(fresh)))
        // With animations off it switches at once.
        kb.animations = false; kb.theme = Themes.ALL[0]; assertTrue(shot(kb).sameAs(old))
    }

    @Test fun oneHandedArtContinuesIntoTheSideStrip() {
        for ((id, side) in listOf("jerusalem" to 1, "sea" to 2, "dark" to 1)) {
            app.getSharedPreferences("settings", 0).edit().clear().putString("theme", id).putInt("one_hand", side).putInt("tips_shown", 99).commit()
            val svc = org.robolectric.Robolectric.buildService(MyKeyboardService::class.java).create().get()
            val root = svc.onCreateInputView()
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST)); root.layout(0, 0, root.measuredWidth, root.measuredHeight)
            save(shot(root), "onehand_$id")
        }
        app.getSharedPreferences("settings", 0).edit().clear().commit()
    }

    @Test fun artCanBeTurnedOff() {
        app.getSharedPreferences("settings", 0).edit().clear().putString("theme", "sea").putBoolean("theme_art", false).putString("key_shape", "drop").putInt("tips_shown", 99).commit()
        val svc = org.robolectric.Robolectric.buildService(MyKeyboardService::class.java).create().get(); svc.onCreateInputView()
        assertNull(svc.keyboardForTest().theme.art); assertEquals("sea", svc.keyboardForTest().theme.id); assertEquals("drop", svc.keyboardForTest().keyShape)
        app.getSharedPreferences("settings", 0).edit().clear().commit()
    }

    @Test fun landscapeArt() {
        for (t in artThemes) { val b = Bitmap.createBitmap(2745, 700, Bitmap.Config.ARGB_8888); ThemeArt.paint(Canvas(b), t, 2745f, 700f); save(b, "land_${t.id}") }
    }
}
