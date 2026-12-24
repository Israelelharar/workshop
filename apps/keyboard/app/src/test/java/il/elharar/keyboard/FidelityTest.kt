package il.elharar.keyboard

import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import kotlin.random.Random

/** What ends up in the field is exactly what was typed (corrections off): random typing against a simple model (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class FidelityTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var svc: MyKeyboardService
    private lateinit var ic: Ic
    private val looper get() = shadowOf(Looper.getMainLooper())

    private class Ic(view: View) : BaseInputConnection(view, true) {
        val e: Editable = Editable.Factory.getInstance().newEditable("")
        override fun getEditable(): Editable = e
        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_ENTER) commitText("\n", 1)
            return true
        }
    }

    private fun start(prefs: (Prefs) -> Unit = {}) {
        app.getSharedPreferences("settings", 0).edit().clear().putInt("tips_shown", 99).commit()
        Prefs(app).apply { autocorrect = false; suggestions = false; doubleSpacePeriod = false; autoCap = false; prefs(this) }
        CrashLog.clear(app)
        svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        val root = svc.onCreateInputView()
        ic = Ic(View(app)); Selection.setSelection(ic.e, 0)
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE; it.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION }
        svc.testIc = ic; svc.testInfo = info
        svc.onStartInputView(info, false)
        root.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
    }

    /** Fingers on the real keys. */
    private inner class Hands {
        private val at = LinkedHashMap<Int, Pair<Float, Float>>()
        val down get() = at.keys.toList()
        private fun send(action: Int, id: Int) {
            val ids = at.keys.sorted(); val t = SystemClock.uptimeMillis()
            val props = Array(ids.size) { i -> MotionEvent.PointerProperties().apply { this.id = ids[i]; toolType = MotionEvent.TOOL_TYPE_FINGER } }
            val co = Array(ids.size) { i -> MotionEvent.PointerCoords().apply { x = at[ids[i]]!!.first; y = at[ids[i]]!!.second } }
            val a = if (ids.size == 1) (if (action == 0) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_UP)
                else (if (action == 0) MotionEvent.ACTION_POINTER_DOWN else MotionEvent.ACTION_POINTER_UP) or (ids.indexOf(id) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
            val e = MotionEvent.obtain(t, t, a, ids.size, props, co, 0, 0, 1f, 1f, 0, 0, 0, 0)
            svc.keyboardForTest().onTouchEvent(e); e.recycle()
        }
        /** The key as it is on the screen now. */
        fun press(code: Int): Int {
            val kb = svc.keyboardForTest()
            kb.keyAt(1f, 1f) // (the geometry of a page that just came up)
            val r = kb.keys.first { it.key.code == code }.rect
            return pressAt(r.centerX(), r.centerY())
        }
        fun pressAt(x: Float, y: Float): Int { val id = (0..9).first { it !in at }; at[id] = x to y; send(0, id); return id }
        fun lift(id: Int) { send(1, id); at.remove(id) }
    }

    /** Two or three fingers at once, lifted in any order: every key counts, in the order the keys were pressed. */
    @Test fun overlappingFingersTypeInTheOrderTheyLanded() {
        for (seed in 1..(System.getenv("MONKEY_SEEDS")?.toIntOrNull() ?: 12)) {
            start()
            val r = Random(seed); val hands = Hands(); val want = StringBuilder(); val log = StringBuilder()
            repeat(150) {
                val letters = svc.keyboardForTest().layout.rows.flatMap { it.keys }.filter { it.kind == KeyKind.CHAR }
                val delete = Codes.DELETE !in svc.keyboardForTest().layout.rows.flatMap { it.keys }.map { it.code }
                when (r.nextInt(20)) {
                    in 0..13 -> letters[r.nextInt(letters.size)].let { log.append(it.label); hands.press(it.code); want.append(it.output) }
                    // After a sign the space brings the letters: it is lifted before the next key is chosen from what is on the screen.
                    14, 15 -> { log.append('_'); val signs = !svc.keyboardForTest().layout.isAlpha; val id = hands.press(Codes.SPACE); want.append(' '); if (signs) hands.lift(id) }
                    16 -> { log.append("[enter]"); hands.press(Codes.ENTER); want.append('\n') }
                    17 -> if (!delete) { log.append("[del]"); val id = hands.press(Codes.DELETE); if (want.isNotEmpty()) want.setLength(want.length - 1); hands.lift(id) }
                    else -> { val c = if (svc.keyboardForTest().layout.isAlpha) Codes.SYMBOLS else Codes.ALPHA; log.append("[page]"); hands.lift(hands.press(c)) }
                }
                looper.idleFor(Duration.ofMillis(r.nextLong(10, 70)))
                while (hands.down.size > r.nextInt(3)) hands.lift(hands.down.random(r))
                looper.idleFor(Duration.ofMillis(r.nextLong(1, 30)))
                if (hands.down.isEmpty()) assertEquals("seed $seed after $log", want.toString(), ic.e.toString())
            }
            while (hands.down.isNotEmpty()) hands.lift(hands.down.first())
            assertEquals("seed $seed", want.toString(), ic.e.toString())
            assertEquals("", CrashLog.read(app)); svc.onDestroy()
        }
    }

    private val pieces = listOf("א", "ש", "a", "Z", "7", " ", "\n", "😀", "👍🏽", "❤️", "👨‍👩‍👧‍👦", "🇮🇱", "🇺🇸", "1️⃣", "🏴󠁧󠁢󠁥󠁮󠁧󠁿", "שָׁ", "בּ", "é", "e\u0301", "𝒜", "👩🏾‍❤️‍💋‍👨🏼", "״", "'")

    /** Backspace takes one whole sign at a time, whatever stands before it, and undo puts everything back. */
    @Test fun backspaceTakesOneSignAndUndoBringsItBack() {
        for (seed in 1..(System.getenv("MONKEY_SEEDS")?.toIntOrNull() ?: 25)) {
            start(); val r = Random(seed); var want = ArrayList<String>()
            val del = svc.keyboardForTest().layout.rows.flatMap { it.keys }.first { it.code == Codes.DELETE }
            var beforeDeleting: ArrayList<String>? = null
            fun check(what: String) = assertEquals("seed $seed: $what", want.joinToString(""), ic.e.toString())
            repeat(150) {
                val all = beforeDeleting
                when {
                    r.nextInt(3) > 0 -> pieces[r.nextInt(pieces.size)].let { svc.onText(it); want += it; beforeDeleting = null; check("typing") }
                    all != null && r.nextInt(3) == 0 -> { svc.undoForTest(); want = all; beforeDeleting = null; check("undo") }
                    else -> repeat(minOf(r.nextInt(1, 6), want.size)) {
                        if (beforeDeleting == null) beforeDeleting = ArrayList(want)
                        svc.onKey(del); want.removeAt(want.size - 1); if (r.nextBoolean()) looper.idleFor(Duration.ofMillis(20)); check("backspace")
                    }
                }
            }
            svc.onDestroy()
        }
    }

    /** ", " from the page of signs and at once the next word, with the finger still on the space: it means the letter that comes back there. */
    @Test fun aLetterRightAfterTheSpaceBehindASignIsReadOnTheLetters() {
        start(); val hands = Hands(); val kb = svc.keyboardForTest(); kb.keyAt(1f, 1f)
        val shin = kb.keys.first { it.key.label == "ש" }.rect.let { it.centerX() to it.centerY() }
        hands.lift(hands.press(Codes.SYMBOLS)); looper.idleFor(Duration.ofMillis(300))
        hands.lift(hands.press(kb.layout.rows.flatMap { it.keys }.first { it.label == "," }.code)); looper.idleFor(Duration.ofMillis(80))
        val space = hands.press(Codes.SPACE); looper.idleFor(Duration.ofMillis(40))
        val letter = hands.pressAt(shin.first, shin.second); hands.lift(space); hands.lift(letter)
        assertEquals(", ש", ic.e.toString())
    }

    /** "!#1" and at once a key: the finger means the key of the page it just asked for. */
    @Test fun aKeyRightAfterThePageKeyIsReadOnTheNewPage() {
        start(); val hands = Hands()
        val place = Layouts.symbols("he") // where "@" will be
        val page = hands.press(Codes.SYMBOLS)
        val kb = svc.keyboardForTest()
        val at = place.rows.indexOfFirst { row -> row.keys.any { it.label == "@" } }
        assertEquals(2, at)
        val id = hands.pressAt(kb.width * 1.5f / place.units, kb.height * 0.5f)
        hands.lift(page); hands.lift(id)
        assertEquals("@", ic.e.toString())
    }

    /** Deleting in one place, tapping elsewhere in the text and deleting there: two separate deletions. */
    @Test fun undoAfterTheCursorMovedBringsBackOnlyWhatWasDeletedThere() {
        start()
        val del = svc.keyboardForTest().layout.rows.flatMap { it.keys }.first { it.code == Codes.DELETE }
        ic.commitText("אבג דהו", 1)
        svc.onKey(del); svc.onKey(del); assertEquals("אבג ד", ic.e.toString())
        Selection.setSelection(ic.e, 3); svc.onUpdateSelection(5, 5, 3, 3, -1, -1); looper.idleFor(Duration.ofMillis(50))
        svc.onKey(del); assertEquals("אב ד", ic.e.toString())
        svc.undoForTest(); assertEquals("אבג ד", ic.e.toString())
    }
}
