package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Renders the real views with Android's native graphics to PNG files in build/screenshots,
 * so the look can be reviewed without a device.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class ScreenshotTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val out = File("build/screenshots").apply { mkdirs() }

    private fun save(v: View, w: Int, name: String) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.measuredWidth, v.measuredHeight, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        FileOutputStream(File(out, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun build(theme: KbTheme, layout: Layout, items: List<BarItem>): Triple<FrameLayout, KeyboardView, PreviewOverlay> {
        val ov = PreviewOverlay(app)
        val kb = KeyboardView(app, ov).apply { this.theme = theme; this.layout = layout }
        val bar = TopBar(app).apply { this.theme = theme; setItems(items); bgTotalHeight = barHeight() + kb.desiredHeight() }
        kb.bgOffsetY = bar.barHeight()
        val col = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL; addView(bar); addView(kb) }
        val root = FrameLayout(app).apply { addView(col); addView(ov, FrameLayout.LayoutParams(-1, -1)) }
        return Triple(root, kb, ov)
    }

    private val suggestions = listOf(
        BarItem(icon = "grid", style = BarStyle.ICON), BarItem("שלומי", weight = 1f),
        BarItem("שלום", style = BarStyle.BEST, weight = 1.2f), BarItem("שלוש", weight = 1f),
    )

    @Test fun allThemes() {
        val w = 1236
        for (t in Themes.ALL) {
            val (root, _, _) = build(t, Layouts.hebrew(true), suggestions)
            save(root, w, "theme_${t.id}")
        }
    }

    @Test fun systemThemeAndAccent() {
        Themes.system(app)?.let { save(build(it, Layouts.hebrew(true), suggestions).first, 1236, "theme_system") }
        save(build(Themes.withAccent(Themes.ALL[3], 0xFFFF5FA2.toInt()), Layouts.hebrew(true), suggestions).first, 1236, "theme_light_pink_accent")
    }

    @Test fun borderless() {
        val (root, kb, _) = build(Themes.ALL.first { it.id == "forest" }, Layouts.hebrew(true), suggestions)
        kb.borderless = true
        save(root, 1236, "borderless_forest")
    }

    @Test fun layoutsAndToolbar() {
        val w = 1236
        val t = Themes.ALL.first { it.id == "sand_sea" }
        val toolbar = listOf("emoji", "clipboard", "undo", "mic", "ai", "palette", "settings", "hide").map { BarItem(icon = it, style = BarStyle.ICON) }
        save(build(t, Layouts.english(false), toolbar).first, w, "layout_english")
        save(build(Themes.ALL[0], Layouts.symbols("he"), toolbar).first, w, "layout_symbols")
        save(build(Themes.ALL[0], Layouts.symbols2("he"), toolbar).first, w, "layout_symbols2")
        save(build(Themes.ALL[0], Layouts.numpad(false), toolbar).first, w, "layout_numpad")
        save(build(Themes.ALL[0], Layouts.hebrew(false), listOf(
            BarItem("🔴 מקשיב… (הפסקה)", style = BarStyle.CHIP_DANGER), BarItem("מה קורה", weight = 1f))).first, w, "voice_chip")
    }

    @Test fun pressedKeyPreviewGlass() = pressAndShoot(Themes.ALL.first { it.id == "glass" }, "press_glass")

    @Test fun pressedKeyPreviewAndPopup() = pressAndShoot(Themes.ALL[0], "press")

    private fun pressAndShoot(theme: KbTheme, name: String) {
        val w = 1236
        val (root, kb, _) = build(theme, Layouts.hebrew(true), suggestions)
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        kb.keyWidthPx() // computes key positions
        val k = kb.keys.first { it.key.label == "ג" }
        val t = SystemClock.uptimeMillis()
        kb.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, k.rect.centerX(), k.rect.centerY(), 0))
        save(root, w, "${name}_preview")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
        save(root, w, "${name}_popup")
    }

    @Test fun panels() {
        val w = 1236
        val t = Themes.ALL.first { it.id == "coffee" }
        val p = PanelView(app).apply { theme = t; panelHeight = 800 }
        p.setContent(listOf(
            PanelEl.Title("כלים"),
            PanelEl.Btn("אותיות מיוחדות (ניסיוני)", "wand") {},
            PanelEl.Btn("שלח כתמונה", "image") {},
            PanelEl.Title("בינה מלאכותית"),
            PanelEl.Btn("תרגום חי", "translate") {},
        ) + AiAction.values().map { PanelEl.Btn(it.label) {} } + PanelEl.Body("נשלח רק כשלוחצים על פעולה. התוצאה מוצגת כאן קודם."))
        save(p, w, "panel_tools")
        val e = EmojiPanel(app, EmojiData.load(app), Prefs(app)).apply { theme = Themes.ALL[0]; panelHeight = 800 }
        save(e, w, "panel_emoji")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class SettingsScreenshotTest {
    @Test fun checklistReportContainsMarksNotesAndFaults() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences("settings", 0).edit().clear().putInt("chk_glide", 2).putString("chkn_glide", "בוואטסאפ לא עובד")
            .putInt("chk_height", 1).commit()
        CrashLog.clear(app); CrashLog.record(app, IllegalStateException("x"), "key")
        val a = org.robolectric.Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val r = SettingsActivity::class.java.getDeclaredMethod("report").apply { isAccessible = true }.invoke(a) as String
        org.junit.Assert.assertTrue(r.contains("✓ המקלדת בגובה רגיל"))
        org.junit.Assert.assertTrue(r.contains("✗ החלקה — בוואטסאפ לא עובד"))
        org.junit.Assert.assertTrue(r.contains("IllegalStateException"))
    }
}

/** The strip's layout math (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class TopBarTest {
    @Test fun aTextChipIsWideEnoughForItsWholeLabel() {
        // Before: chips without an icon were measured 2dp short of what drawing needs, so "לאנגלית" showed as "…נגלית".
        val app = RuntimeEnvironment.getApplication()
        val bar = TopBar(app)
        bar.setItems(listOf(BarItem(icon = "close", style = BarStyle.ICON), BarItem("לאנגלית", style = BarStyle.CHIP_ACCENT),
            BarItem("טקסט", "translate", BarStyle.FIELD, weight = 1f)))
        bar.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        bar.layout(0, 0, bar.measuredWidth, bar.measuredHeight)
        val dp = app.resources.displayMetrics.density
        val p = android.graphics.Paint().apply { typeface = Themes.uiFont(app); textSize = 14f * dp }
        val chip = bar.rectsForTest()[1]
        // Drawing: 4dp inset per side and 20dp of text margin.
        org.junit.Assert.assertTrue("chip ${chip.width()} for text ${p.measureText("לאנגלית")}", chip.width() - 28 * dp >= p.measureText("לאנגלית"))
    }
}
