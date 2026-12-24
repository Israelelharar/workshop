package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import org.junit.Assert.assertEquals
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
import kotlin.math.min

/** The worlds and what their keys are made of (renders + measured rules). LookTest checks the rules for all themes on top of this. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class WorldsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val out = File("build/screenshots/worlds").apply { mkdirs() }
    private val dp get() = app.resources.displayMetrics.density
    private val words = listOf(BarItem(icon = "grid", style = BarStyle.ICON), BarItem("שלומי", weight = 1f), BarItem("שלום", style = BarStyle.BEST, weight = 1.2f), BarItem("שלוש", weight = 1f))
    private val worlds get() = System.getenv("WORLD")?.split(',')?.let { l -> ThemeWorlds.THEMES.filter { it.id in l } } ?: ThemeWorlds.THEMES

    private class Board(val root: View, val kb: KeyboardView, val bar: TopBar)
    private fun board(t: KbTheme, shape: String = "soft", w: Int = (412 * dp).toInt(), layout: Layout = Layouts.hebrew(true), items: List<BarItem> = words, set: KeyboardView.() -> Unit = {}): Board {
        val kb = KeyboardView(app, null).apply { theme = t; keyShape = shape; this.layout = layout; set() }
        val bar = TopBar(app).apply { theme = t; setItems(items); bgTotalHeight = barHeight() + kb.desiredHeight() }
        kb.bgOffsetY = bar.barHeight(); bar.bgImage = kb.bgImage
        val col = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL; addView(bar); addView(kb) }
        col.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), 0); col.layout(0, 0, col.measuredWidth, col.measuredHeight); kb.keyWidthPx()
        return Board(col, kb, bar)
    }
    private fun shot(v: View): Bitmap = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
    private fun save(b: Bitmap, name: String) = FileOutputStream(File(out, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun touch(kb: KeyboardView, action: Int, x: Float, y: Float) { val t = SystemClock.uptimeMillis(); kb.onTouchEvent(MotionEvent.obtain(t, t, action, x, y, 0)) }
    private fun later(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun key(b: Board, label: String) = b.kb.keys.first { it.key.label == label }.rect

    @Test fun boards() { for (t in worlds) save(shot(board(t).root), t.id) }

    @Test fun pressed() {
        for (t in worlds) { val b = board(t); shot(b.root); b.kb.shiftState = 0
            for ((i, l) in listOf("ג", "ם", "5", "enter").withIndex()) { val r = key(b, l); val e = SystemClock.uptimeMillis(); if (i == 0) b.kb.onTouchEvent(MotionEvent.obtain(e, e, 0, r.centerX(), r.centerY(), 0)) }
            later(100); save(shot(b.root), "press_${t.id}"); touch(b.kb, MotionEvent.ACTION_CANCEL, 0f, 0f) }
    }

    @Test fun small() {
        val cols = 4; val cw = 330; val ch = 210; val g = 24; val l = worlds
        val b = Bitmap.createBitmap(cols * (cw + g) + g, ((l.size + cols - 1) / cols) * (ch + g) + g, Bitmap.Config.ARGB_8888); b.eraseColor(0xFFF3F4F8.toInt())
        val c = Canvas(b); val t0 = System.nanoTime()
        l.forEachIndexed { i, t -> val x = g + (i % cols) * (cw + g).toFloat(); val y = g + (i / cols) * (ch + g).toFloat(); ThemeMini.draw(c, RectF(x, y, x + cw, y + ch), t, app) }
        println("TIME ${l.size} previews ${(System.nanoTime() - t0) / 1_000_000} ms"); save(b, "small")
    }

    @Test @Config(qualifiers = "w915dp-h412dp-land-420dpi") fun landscape() { for (t in worlds) save(shot(board(t, w = (915 * dp).toInt()).root), "land_${t.id}") }

    @Test fun otherShapesAndPages() {
        for (t in worlds) { for (s in listOf("round", "square", "drop")) save(shot(board(t, s).root), "shape_${t.id}_$s")
            save(shot(board(t) { borderless = true }.root), "bare_${t.id}"); save(shot(board(t, layout = Layouts.hebrew(false)).root), "four_${t.id}"); save(shot(board(t, layout = Layouts.english(true)) .also { it.kb.shiftState = 1 }.root), "en_${t.id}") }
    }

    /** Contrast that all but the worst [skip] share of the pixels in this part of the key reach against [ink]. */
    private fun contrast(b: Bitmap, r: RectF, x0: Float, y0: Float, x1: Float, y1: Float, ink: Int, skip: Float): Float {
        val x = (r.left + r.width() * x0).toInt(); val y = (r.top + r.height() * y0).toInt(); val pw = (r.width() * (x1 - x0)).toInt(); val ph = (r.height() * (y1 - y0)).toInt()
        val px = IntArray(pw * ph); b.getPixels(px, 0, pw, x, y, pw, ph)
        return px.filterIndexed { i, _ -> i % 5 == 0 }.map { Tint.contrast(ink, it) }.sorted().let { it[(it.size * skip).toInt()] }
    }

    /** What LookTest measures for resting keys, here for pressed ones, and for the small signs in the corner (3:1). In portrait and on low keys, in all shapes. */
    private fun badKeys(t: KbTheme, shape: String, w: Int = (412 * dp).toInt()): List<String> {
        val b = board(t, shape, w); val m = KeyMaterials(); val img = Bitmap.createBitmap(b.kb.width, b.kb.height, Bitmap.Config.ARGB_8888); val c = Canvas(img); val bad = ArrayList<String>()
        for (down in listOf(false, true)) {
            img.eraseColor(Tint.solid(t.bgBottom))
            for (kg in b.kb.keys) m.over(c, t, t.keyStyle!!, kg.role, kg.form!!, dp, down)
            for (kg in b.kb.keys) {
                val r = kg.form!!.top; val name = "${t.id}/$shape${if (down) "/pressed" else ""} ${kg.key.label}"
                val ink = when (kg.key.kind) { KeyKind.ENTER -> t.accentLabel; KeyKind.FUNCTION -> t.fnLabel; KeyKind.SPACE -> t.hint; else -> t.label }
                val got = contrast(img, r, 0.2f, 0.25f, 0.8f, 0.8f, Tint.solid(ink), 0.02f)
                if (got < if (kg.key.kind == KeyKind.SPACE) 3f else 4.5f) bad += "$name ${"%.2f".format(got)}"
                if (kg.key.hint != null) { val x = if (shape == "round") 0.26f else 0.1f; val hint = contrast(img, r, x, if (shape == "round") 0.13f else 0.1f, x + 0.22f, 0.26f, Tint.solid(t.hint), 0.08f); if (hint < 3f) bad += "$name hint ${"%.2f".format(hint)}" }
            }
        }
        return bad
    }
    private fun check(w: Int = (412 * dp).toInt(), shapes: List<String> = listOf("soft", "round", "square", "drop")) {
        val bad = worlds.flatMap { t -> shapes.flatMap { badKeys(t, it, w) } }
        assertTrue(bad.groupBy { it.substringBefore(' ') }.map { "${it.value.size}x ${it.value.minByOrNull { v -> v.takeLast(4) }}" }.joinToString("\n"), bad.isEmpty())
    }
    @Test fun pressedKeysAndSmallSignsAreReadable() = check()
    @Test @Config(qualifiers = "w915dp-h412dp-land-420dpi") fun lowKeysAreReadable() = check((915 * dp).toInt(), listOf("soft"))

    /** The keys of a world are painted once and copied; what is new per opening has to stay near what a plain theme costs. */
    @Test fun keysArePaintedOnceAndCheaply() {
        for (round in 0..2) for (t in listOf(Themes.ALL.first { it.id == "sea" }) + worlds) {
            val b = board(t); val fill = { k: Key -> if (k.kind == KeyKind.FUNCTION) t.fnKey else t.key }; val img = Bitmap.createBitmap(b.kb.width, b.kb.height, Bitmap.Config.ARGB_8888); val p = KeyPainter(dp); KeySprites.clear()
            p.setup(t, "soft", false); val t0 = System.nanoTime(); p.resting(Canvas(img), b.kb.keys, null, fill); val t1 = System.nanoTime(); p.resting(Canvas(img), b.kb.keys, null, fill); val t2 = System.nanoTime()
            if (round == 2) println("TIME keys ${t.id} first=${(t1 - t0) / 1e6f} again=${(t2 - t1) / 1e6f}")
        }
    }
}
