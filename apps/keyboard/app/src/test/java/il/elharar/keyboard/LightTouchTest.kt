package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PathMeasure
import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.lang.ref.WeakReference
import java.time.Duration

/** The keyboard does no work that nobody sees. Counts of work, not times: the same on a slow machine. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class LightTouchTest {
    private val app get() = RuntimeEnvironment.getApplication()
    @org.junit.Before fun real() { Background.on = true; forget() }
    @org.junit.After fun back() { settle(); Background.on = false; forget() }
    private fun forget() { ThemeArt.clear(); ThemeMini.clear() }
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun f(o: Any, n: String): Any? = o.javaClass.getDeclaredField(n).let { it.isAccessible = true; it.get(o) }
    private fun busy() = synchronized(Background) { (f(Background, "jobs") as List<*>).isNotEmpty() || f(Background, "running") != null }
    /** Until the picture thread has nothing more to do (however long that takes) and its results are on the screen. */
    private fun settle(draw: () -> Unit = {}) { var quiet = 0; val end = System.nanoTime() + 60_000_000_000; while (quiet < 3 && System.nanoTime() < end) { if (busy()) { quiet = 0; Thread.sleep(5) } else quiet++; idle(20); draw() }; idle(400); draw() }

    private inner class Board(theme: String, lang: String = "he", type: Int = InputType.TYPE_CLASS_TEXT) {
        val info = EditorInfo().also { it.inputType = type; it.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION }
        val s: MyKeyboardService; lateinit var root: ViewGroup
        private val act = Robolectric.buildActivity(android.app.Activity::class.java).setup()
        init {
            app.getSharedPreferences("settings", 0).edit().clear().putInt("tips_shown", 99).putString("theme", theme).putString("last_lang", lang).commit()
            s = Robolectric.buildService(MyKeyboardService::class.java).create().get(); s.testIc = ServiceTest.FakeIc(View(app)); s.testInfo = info
            views(); show(); settle(::draw)
        }
        fun views() { root = s.onCreateInputView() as ViewGroup; act.get().setContentView(root, ViewGroup.LayoutParams(-1, -2)) }
        fun draw() { root.measure(View.MeasureSpec.makeMeasureSpec(app.resources.displayMetrics.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST)); root.layout(0, 0, root.measuredWidth, root.measuredHeight); root.draw(Canvas(Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888))) }
        fun show() { s.onStartInputView(info, false); draw() }
        fun hide() { s.onFinishInputView(false); s.onWindowHidden(); idle(300) }
        fun page(name: String) { s.showContentForTest(name); draw(); settle(::draw) }
        fun touch(action: Int, kg: KeyGeom) = SystemClock.uptimeMillis().let { kb.onTouchEvent(MotionEvent.obtain(it, it, action, kg.rect.centerX(), kg.rect.centerY(), 0)) }
        val kb get() = s.keyboardForTest()
        fun close() { s.onFinishInputView(true); s.onDestroy(); act.pause().stop().destroy(); idle(6000) }
    }
    private fun <T> work(b: Board, block: () -> T): Pair<Int, Int> { val d = b.kb.drawn; val p = b.kb.painted; block(); return b.kb.drawn - d to b.kb.painted - p }

    @Test fun openingTheKeyboardAgainDrawsNoKeyAgain() {
        for (t in listOf("dark", "sea", "monsters")) for (l in listOf("he", "en")) {
            val b = Board(t, l, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
            assertEquals("$t $l", 0 to 0, work(b) { repeat(3) { b.hide(); b.show(); settle(b::draw) } })
            // What did change is drawn: another sign on Enter, once, and the keys under it stay.
            b.info.imeOptions = EditorInfo.IME_ACTION_SEARCH
            assertEquals("$t $l", 1 to 0, work(b) { b.hide(); b.show(); settle(b::draw) }); assertEquals("search", b.kb.enterIcon); b.close()
        }
    }

    @Test fun backFromAPanelTheKeysAreThereAtOnce() {
        val b = Board("monsters")
        for (p in listOf("EMOJI", "CLIP", "TOOLS")) assertEquals(p, 0 to 0, work(b) { b.page(p); assertNull(b.kb.parent); b.page("KEYS"); assertNotNull(b.kb.parent) })
        // Their pictures are not kept where the memory is needed, nor when the keyboard is hidden with the panel open.
        b.page("THEMES"); assertNull(b.kb.bodiesForTest()); b.page("KEYS"); assertNotNull(b.kb.bodiesForTest())
        b.page("EMOJI"); assertNotNull(b.kb.bodiesForTest()); b.page("THEMES"); assertNull(b.kb.bodiesForTest()); b.page("KEYS")
        b.page("EMOJI"); b.hide(); assertNull(b.kb.bodiesForTest()); b.show(); settle(b::draw); assertNotNull(b.kb.bodiesForTest()); assertNotNull(b.kb.parent)
        b.close()
    }

    @Test fun anOutlineIsMadeOncePerSizeOfKey() {
        for (t in listOf("dark", "monsters", "castle", "arcade", "wizard")) {
            val b = Board(t); val n = b.kb.formsForTest().size
            assertTrue("$t: $n outlines for ${b.kb.keys.size} keys", n * 3 <= b.kb.keys.size)
            repeat(3) { for (c in listOf(Codes.SYMBOLS, Codes.MORE_SYMBOLS, Codes.ALPHA, Codes.LANG)) b.kb.keys.firstOrNull { it.key.code == c }?.let { b.s.onKey(it.key); b.draw() } }
            assertTrue(b.kb.formsForTest().size <= 40); b.close()
        }
    }

    @Test fun aMovedOutlineIsTheSameOutline() {
        val dp = 3f; val a = RectF(8f, 24f, 116f, 170f); val r = RectF(1010f, 540f, 1118f, 686f)
        for (shape in Themes.ALL.map { KeyMaterials.shape(it.keyStyle, "soft") }.distinct() + listOf("round", "square", "drop")) {
            val like = KeyForm(a, shape, dp); assertTrue(like.fits(r, shape, dp)); assertFalse(like.fits(r, shape, 2f)); assertFalse(like.fits(RectF(0f, 0f, 109f, 146f), shape, dp))
            val x = KeyForm(r, shape, dp, like); val y = KeyForm(r, shape, dp); assertEquals(y.top, x.top); assertEquals(y.depth, x.depth, 0f)
            for ((p, q) in listOf(x.cap to y.cap, x.rim to y.rim, x.wall to y.wall, x.base to y.base)) {
                assertEquals(shape, q.isEmpty, p.isEmpty); val m = PathMeasure(p, false); val n = PathMeasure(q, false); assertEquals(shape, n.length, m.length, 0.5f)
                val u = FloatArray(2); val v = FloatArray(2); for (i in 0..50) { m.getPosTan(m.length * i / 50, u, null); n.getPosTan(n.length * i / 50, v, null); assertEquals(shape, v[0], u[0], 0.3f); assertEquals(shape, v[1], u[1], 0.3f) }
            }
        }
    }

    @Test fun keysThatWereGivenBackArePaintedAgainInTheBackground() {
        val b = Board("monsters"); b.hide(); b.s.onTrimMemory(40); assertEquals(emptyList<Int>(), KeySprites.countsForTest())
        b.show(); settle(b::draw)
        val kg = b.kb.keys.first { it.key.isLetter }; b.touch(MotionEvent.ACTION_DOWN, kg); b.draw(); b.touch(MotionEvent.ACTION_UP, kg); settle(b::draw)
        val look = KeySprites.Look(Themes.byId(app, "monsters"), "soft", false, app.resources.displayMetrics.density)
        for (k in b.kb.keys) assertNotNull("${k.key.label} after one press", KeySprites.find(look, k))
        b.close()
    }

    @Test fun withoutMemoryNoKeyIsPaintedForLater() {
        val b = Board("monsters"); val real = b.kb.bitmaps
        b.kb.bitmaps = { _, _ -> throw OutOfMemoryError() }; b.kb.heightPercent = 90
        repeat(4) { b.draw(); assertEquals(emptyList<Int>(), KeySprites.countsForTest()); idle(20) }
        b.kb.bitmaps = real; b.kb.dirty(); settle(b::draw); assertTrue(KeySprites.countsForTest().single() > 5); b.close()
    }

    @Test fun aHiddenKeyboardKeepsOnlyWhatItNeedsToOpen() {
        val b = Board("monsters"); val own = KeySprites.countsForTest().single()
        app.getSharedPreferences("settings", 0).edit().putString("theme", "castle").commit(); idle(20); settle(b::draw); assertEquals(2, KeySprites.countsForTest().size)
        app.getSharedPreferences("settings", 0).edit().putString("theme", "monsters").commit(); idle(20); settle(b::draw)
        b.page("THEMES"); assertTrue((f(ThemeMini, "cache") as Collection<*>).isNotEmpty())
        b.hide(); assertEquals("one look", 1, KeySprites.countsForTest().size); assertTrue("no previews", (f(ThemeMini, "cache") as Collection<*>).isEmpty())
        assertEquals("one scene", 1, (f(ThemeArt, "cache") as Collection<*>).size)
        // Turned to the side and back: the keys of the other width go after a while, and the own ones never.
        b.show(); settle(b::draw)
        RuntimeEnvironment.setQualifiers("+land"); b.views(); b.show(); settle(b::draw); assertTrue(KeySprites.countsForTest().single() > own)
        RuntimeEnvironment.setQualifiers("+port"); b.views(); b.show(); settle(b::draw)
        assertEquals(0 to 0, work(b) { repeat(4) { b.hide(); b.show(); settle(b::draw) } })
        assertEquals(own, KeySprites.countsForTest().single()); b.close()
        assertEquals("the service is gone", emptyList<Int>(), KeySprites.countsForTest()); assertTrue((f(ThemeArt, "cache") as Collection<*>).isEmpty())
    }

    @Test fun previewsStayWhileTheSettingsShowThem() {
        val b = Board("dark"); val c = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        ThemeMini.draw(Canvas(Bitmap.createBitmap(300, 190, Bitmap.Config.ARGB_8888)), RectF(0f, 0f, 300f, 190f), Themes.byId(app, "sea"), app)
        b.hide(); assertEquals(1, (f(ThemeMini, "cache") as Collection<*>).size)
        c.pause().stop().destroy(); assertFalse(SettingsActivity.open); assertTrue((f(ThemeMini, "cache") as Collection<*>).isEmpty()); b.close()
    }

    @Test fun aFinishedSceneIsNotHeldByTheBrush() {
        for (t in Themes.ALL.filter { it.art != null }.take(40)) ThemeArt.paint(Canvas(Bitmap.createBitmap(412, 300, Bitmap.Config.ARGB_8888)), t, 412f, 300f)
        val pen = f(ThemeWorlds, "g") as Pen; assertEquals("nothing to draw on", 0, pen.c.width); assertNull(pen.p.shader)
        ThemeMini.picture(Themes.byId(app, "monsters"), 330, 220, app)
        val m = ThemeMini.javaClass.getDeclaredField("material\$delegate").let { it.isAccessible = true; (it.get(ThemeMini) as Lazy<*>).value }!!
        assertEquals(0, (f(m, "g") as Pen).c.width)
    }

    @Test fun nothingHoldsAnOldKeyboard() {
        val old = ArrayList<WeakReference<Any>>()
        fun round() { val b = Board("monsters"); for (p in listOf("EMOJI", "THEMES", "TOOLS", "KEYS")) b.page(p); old += WeakReference(b.kb); b.views(); b.show(); b.page("CLIP"); old += WeakReference(b.kb); old += WeakReference(b.s); b.hide(); b.close() }
        repeat(3) { round() }
        // (the test's own stack and the system's stand-ins may hold the last one)
        for (i in 0 until 40) { System.gc(); idle(1000); if (old.count { it.get() != null } <= 3) break; Thread.sleep(50) }
        assertTrue("${old.map { it.get()?.javaClass?.simpleName }}", old.count { it.get() != null } <= 3)
    }
}
