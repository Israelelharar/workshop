package il.elharar.keyboard

import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.text.Selection
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** Touches around the edges of the space bar, on the real keys through the real service (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class SpaceBarTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var svc: MyKeyboardService
    private lateinit var ic: ServiceTest.FakeIc
    private val kb get() = svc.keyboardForTest()
    private val looper get() = shadowOf(Looper.getMainLooper())

    @Before fun start() {
        File(app.filesDir, "touch_aim.txt").delete(); File(app.filesDir, "user_words.txt").delete()
        app.getSharedPreferences("settings", 0).edit().clear().putInt("tips_shown", 99).putBoolean("number_row", true).commit()
        svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        val root = svc.onCreateInputView()
        ic = ServiceTest.FakeIc(View(app)); Selection.setSelection(ic.editable, 0); svc.testIc = ic
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }
        svc.testInfo = info
        val end = System.nanoTime() + 20_000_000_000L
        while (svc.suggesterForTest().hebrewNext.size == 0 && System.nanoTime() < end) { Thread.sleep(20); looper.idle() }
        svc.onStartInputView(info, false)
        root.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
    }

    /** Taps the key labelled [c], [dx] key widths and [dy] rows off its middle, [pause] ms after the previous key. */
    private fun tap(c: Char, dx: Float = 0f, dy: Float = 0f, pause: Long = 250) {
        looper.idleFor(Duration.ofMillis(pause))
        kb.keyWidthPx() // (works out where the keys are)
        val r = kb.keys.first { if (c == ' ') it.key.code == Codes.SPACE else it.key.label == c.toString() }.rect
        val x = r.centerX() + dx * kb.keyWidthPx(); val y = r.centerY() + dy * kb.rowUnitPx()
        val t = SystemClock.uptimeMillis()
        kb.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        looper.idleFor(Duration.ofMillis(40))
        kb.onTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0))
    }
    private fun type(s: String) = s.forEach { tap(it) }
    private fun text(): String { looper.idleFor(Duration.ofMillis(60)); return ic.editable.toString() }
    private fun clear() { ic.editable.clear(); Selection.setSelection(ic.editable, 0); svc.onStartInputView(svc.testInfo, false); looper.idle() }

    @Test fun slashAndPeriodAreAsWideAsTheyLookAfterADigitOrOneLetter() {
        type("24"); tap('/', dx = .25f); type("7"); assertEquals("24/7", text()); clear()
        type("3"); tap('.', dx = -.25f); type("14"); assertEquals("3.14", text()); clear()
        type("ו"); tap('/', dx = .25f); type("או"); assertEquals("ו/או", text()); clear()
        svc.onKey(kb.layout.rows.flatMap { it.keys }.first { it.code == Codes.LANG }); kb.keyWidthPx()
        val edge = kb.keys.first { it.key.code == Codes.SPACE }.let { (it.rect.left - it.rect.centerX()) / kb.keyWidthPx() - .25f }
        type("a"); tap(' ', dx = edge); assertEquals("in English one letter is a word", "a ", text().lowercase())
    }

    @Test fun halfAWordCallsForALetterAndAWholeWordForASpace() {
        kb.keyWidthPx()
        val low = kb.keys.first { it.key.code == Codes.SPACE }.rect.centerY() / kb.rowUnitPx() - kb.keys.first { it.key.label == "ה" }.rect.centerY() / kb.rowUnitPx()
        type("בבקש"); tap('ה', dy = low - .4f); assertEquals("ה hit low, on the space bar", "בבקשה", text()); clear()
        type("תודה"); tap(' ', dy = -.55f); assertEquals("the space bar hit high, on the letters", "תודה ", text()); clear()
        type("בבקש"); tap(' '); assertEquals("a space in the middle of the bar is a space", true, text().endsWith(" ")); clear()
        type("כן"); tap(' ', dy = -.4f); tap(' ', dy = -.4f, pause = 100); assertEquals("two quick spaces", "כן. ", text())
    }

    @Test fun aSlashHitNextToTheSpaceBarIsRepairedWhenTheTwoWordsGoTogether() {
        type("מה"); tap('/', dx = .1f); type("קורה "); assertEquals("מה קורה ", text()); clear()
        type("מה"); tap('/', dx = -.1f); type("קורה "); assertEquals("a slash hit on its far side is meant", "מה/קורה ", text()); clear()
        type("הוא"); tap('/', dx = .1f); type("היא "); assertEquals("הוא/היא ", text()); clear()
        type("לקוח"); tap('/', dx = .1f); type("ות "); assertEquals("לקוח/ות ", text())
    }
}
