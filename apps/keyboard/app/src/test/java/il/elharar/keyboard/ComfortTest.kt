package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.text.InputType
import android.text.Selection
import android.view.View
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/** The user's own toolbar, the order of the tools panel, and the "large and clear" settings (levels: JVM behavior, render). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class ComfortTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = Prefs(app)
    private val out = File("build/screenshots/comfort").apply { mkdirs() }
    private lateinit var svc: MyKeyboardService
    private lateinit var root: View
    private lateinit var ic: ServiceTest.FakeIc

    private fun start(type: Int = InputType.TYPE_CLASS_TEXT, set: (Prefs) -> Unit = {}) {
        app.getSharedPreferences("settings", 0).edit().clear().putInt("tips_shown", 99).commit(); set(prefs)
        svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        root = svc.onCreateInputView()
        ic = ServiceTest.FakeIc(View(app)); Selection.setSelection(ic.editable, 0); svc.testIc = ic
        val info = EditorInfo().also { it.inputType = type; it.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION }
        svc.testInfo = info; svc.onStartInputView(info, false); idle()
    }
    private fun idle(ms: Long = 60) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun strip() = svc.stripForTest()
    private fun icons() = strip().map { it.icon }.asReversed()
    private fun els() = svc.panelForTest().elementsForTest()
    private fun tiles() = els().filterIsInstance<PanelEl.Btn>().map { it.label }
    private fun titles() = els().filterIsInstance<PanelEl.Title>().map { it.text }
    private fun type(s: String) { for (c in s) svc.onKey(svc.keyboardForTest().layout.rows.flatMap { it.keys }.first { it.code == c.code }); idle() }

    private fun render(name: String, w: Int = 1236) {
        root.layoutParams = android.view.ViewGroup.LayoutParams(-1, -2)
        repeat(2) {
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST))
            root.layout(0, 0, root.measuredWidth, root.measuredHeight); idle()
        }
        val b = Bitmap.createBitmap(root.measuredWidth, root.measuredHeight, Bitmap.Config.ARGB_8888); root.draw(Canvas(b))
        FileOutputStream(File(out, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // ---------- toolbar ----------

    @Test fun theToolbarHasTheUsersButtonsInTheUsersOrder() {
        start(); assertEquals(listOf("emoji", "clipboard", "mic", "ai", "cursor", "undo", "palette", "settings", "hide"), icons())
        prefs.toolbar = Toolbar.save(listOf("mic", "ai", "emoji")); idle()
        assertEquals(listOf("mic", "ai", "emoji", "hide"), icons())
        svc.openToolsForTest(); idle()
        assertEquals("the way back is always there", "keyboard", icons().last())
        for (id in listOf("clipboard", "cursor", "undo", "palette", "settings")) assertTrue(id, Toolbar.name(id) in tiles())
        assertFalse(Toolbar.name("emoji") in tiles())
        els().filterIsInstance<PanelEl.Btn>().first { it.label == Toolbar.name("palette") }.action(); idle()
        assertTrue("a hidden button works from the panel", els().any { it is PanelEl.ThemeCard })
        render("toolbar_short")
    }

    @Test fun aSavedToolbarIsAlwaysUsable() {
        assertEquals(Toolbar.ALL.map { it.id }, Toolbar.shown(""))
        assertEquals(listOf("mic", "ai"), Toolbar.shown("mic,nonsense,mic,,"))
        assertEquals("", Toolbar.save(Toolbar.ALL.map { it.id }))
        assertTrue(Toolbar.hidden("ai").size == Toolbar.ALL.size - 1)
    }

    @Test fun aPrivateFieldOffersOnlyToolsThatTouchNothing() {
        start(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD) { it.toolbar = "ai"; it.aiEnabled = true }
        assertTrue("no microphone by the strip", strip().none { it.icon == "mic" })
        svc.openToolsForTest(); idle()
        assertEquals(setOf("emoji", "cursor", "palette", "settings").map { Toolbar.name(it) }.toSet(), tiles().toSet())
    }

    @Test fun theMicrophoneIsBesideTheSuggestionsBetweenWords() {
        start(); val end = System.currentTimeMillis() + 20_000
        do { ic.editable.clear(); type("תוד"); Thread.sleep(30) } while (strip().none { it.label == "תודה" } && System.currentTimeMillis() < end) // the dictionary is loaded
        ic.editable.clear(); type("מה ")
        assertEquals("grid", strip().first().icon); assertEquals("mic", strip().last().icon); render("mic_strip")
        type("של"); assertTrue("the words get the room", strip().none { it.icon == "mic" })
        prefs.micStrip = false; type(" "); assertTrue(strip().none { it.icon == "mic" })
    }

    // ---------- tools panel ----------

    @Test fun theAiIsFirstWhenItIsReady() {
        start(); svc.openToolsForTest(); idle(); assertEquals("כלים", titles().first())
        start { it.aiEnabled = true; it.aiProvider = AiProvider.GEMINI }; svc.aiForTest().testKey = "k"; svc.openToolsForTest(); idle()
        assertEquals(listOf("בינה מלאכותית", "יצירה", "כלים"), titles())
        assertFalse("טון רשמי" in tiles()); render("ai_first"); svc.panelForTest().elementsForTest().filterIsInstance<PanelEl.Btn>().first { it.label.startsWith("יצירה") }.action(); render("ai_make")
        els().filterIsInstance<PanelEl.Btn>().first { it.label == "עוד פעולות" }.action(); idle()
        for (a in AiAction.values()) assertTrue(a.label, a.label in tiles())
        start { it.aiEnabled = true; it.aiProvider = AiProvider.GEMINI; it.themeId = "rashi" }; svc.aiForTest().testKey = "k"; svc.openToolsForTest(); idle()
        assertEquals("the script's own send stays on top", "כלים", titles().first())
    }

    // ---------- large and clear ----------

    @Test fun largeAndClearGoesOnAndBackToWhatWas() {
        app.getSharedPreferences("settings", 0).edit().clear().putInt("height_pct", 90).putBoolean("popup_preview", false).commit()
        val before = prefs.sp.all.toMap(); val p = prefs
        p.easy = true
        assertTrue(p.easy); assertEquals(130, p.labelSizePct); assertEquals(120, p.heightPercent); assertTrue(p.contrast && p.boldLabels && p.bigStrip && p.popupPreview)
        p.easy = true // twice does not forget what was before
        p.easy = false; assertEquals(before, p.sp.all)
        p.easy = true; p.heightPercent = 110; p.easy = false
        assertEquals("what was changed by hand stays", 110, p.heightPercent); assertEquals(100, p.labelSizePct)
    }

    @Test fun strongColorsAreReadableInEveryTheme() {
        for (t in Themes.ALL) {
            val s = Themes.strong(t)
            for ((fg, bg) in listOf(s.label to s.key, s.fnLabel to s.fnKey, s.stripText to s.bgTop, s.label to s.keyPressed)) assertTrue("${t.id} ${Tint.contrast(fg, bg)}", Tint.contrast(fg, bg) >= 7f)
            assertTrue(t.id, Tint.contrast(s.hint, s.key) >= 7f); assertTrue(t.id, Tint.contrast(s.accentLabel, s.accent) >= 4.5f)
            assertTrue("${t.id}: a border one can see", Tint.contrast(s.keyStroke, s.key) >= 3f)
            assertEquals(t.fontAsset, s.fontAsset); assertNull(s.art)
        }
    }

    @Test fun aLongWordIsMadeSmallerBeforeItIsCut() {
        val bar = TopBar(app).apply { setItems(listOf(BarItem(icon = "grid", style = BarStyle.ICON), BarItem("השתמשנו", weight = 1f), BarItem("והתפתחויות", style = BarStyle.BEST, weight = 1.2f), BarItem("להתראות", weight = 1f), BarItem(icon = "mic", style = BarStyle.ICON))) }
        bar.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), 0); bar.layout(0, 0, 1080, bar.measuredHeight)
        assertTrue(bar.fittedForTest().toString(), bar.fittedForTest().none { it.contains("…") })
    }

    @Test fun renders() {
        for (t in listOf("dark", "light", "jerusalem", "rashi")) {
            start { it.themeId = t; it.easy = true; it.aiEnabled = true; it.aiProvider = AiProvider.GEMINI }; svc.aiForTest().testKey = "k"
            val h = svc.stripViewForTest().barHeight(); assertTrue("a higher strip: $h", h > 50 * 3)
            render("easy_${t}_bar"); val end = System.currentTimeMillis() + 5000
            do { ic.editable.clear(); type("תוד"); Thread.sleep(30) } while (strip().none { it.style == BarStyle.BEST } && System.currentTimeMillis() < end)
            render("easy_$t")
            for (m in listOf("TOOLS", "EDIT", "CLIP", "THEMES", "EMOJI")) { svc.showContentForTest(m); render("easy_${t}_${m.lowercase()}") }
        }
        for (f in listOf("", "rubik", "gveret", "frank")) { start { it.keyFont = f; it.boldLabels = true }; render("bold_${f.ifEmpty { "heebo" }}") }
        start { it.easy = true }; render("easy_narrow", 1080)
    }
}
