package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Where the time goes while typing, on the build machine (on demand: PERF=1). Only for comparing before and after. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class PerfTest {
    private val app get() = RuntimeEnvironment.getApplication()
    // (not in android.jar, so by name)
    private val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
    private val bytes = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.java)
    private fun allocated() = bytes.invoke(bean, Thread.currentThread().id) as Long
    private fun ms(ns: Long, n: Int) = "%.3f".format(ns / 1e6 / n)

    private class Ic(v: View) : BaseInputConnection(v, true) {
        val e: Editable = Editable.Factory.getInstance().newEditable("")
        /** Calls that wait for the app's answer (each is a round trip to another process on a phone). */
        var reads = 0
        override fun getEditable() = e
        override fun getTextBeforeCursor(n: Int, f: Int): CharSequence? { reads++; return super.getTextBeforeCursor(n, f) }
        override fun getTextAfterCursor(n: Int, f: Int): CharSequence? { reads++; return super.getTextAfterCursor(n, f) }
        override fun getSelectedText(f: Int): CharSequence? { reads++; return super.getSelectedText(f) }
        override fun getCursorCapsMode(m: Int): Int { reads++; return super.getCursorCapsMode(m) }
    }

    @Test fun typing() {
        if (System.getenv("PERF") == null) return
        val lex = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }
        // A user who has been typing for a year: the list is full.
        val r = java.util.Random(5)
        val words = lex.buckets.let { File("src/main/assets/dict/he.txt").readLines().map { l -> l.split(' ', '\t')[0] }.filter { w -> w.length in 2..9 && w.all { c -> c in 'א'..'ת' } } }
        File(app.filesDir, "user_words.txt").writeText((0 until 2300).joinToString("\n") { "w\t${words[r.nextInt(words.size)]}\t${1 + r.nextInt(30)}" } + "\n" +
            (0 until 4000).joinToString("\n") { "p\t${words[r.nextInt(words.size)]}\t${words[r.nextInt(words.size)]}\t${1 + r.nextInt(5)}" } + "\n")
        app.getSharedPreferences("settings", 0).edit().clear().putInt("tips_shown", 99).putString("theme", System.getenv("PERF_THEME") ?: "dark").commit()
        val read = ArrayList<Long>()
        repeat(20) { val t = System.nanoTime(); UserDictionary(File(app.filesDir, "user_words.txt")); read += System.nanoTime() - t }
        val open = ArrayList<Long>(); val create = ArrayList<Long>()
        var svc: MyKeyboardService? = null; var root: View? = null
        val ic = Ic(View(app)); Selection.setSelection(ic.e, 0)
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT; it.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION }
        repeat(8) {
            val c = Robolectric.buildService(MyKeyboardService::class.java)
            val t0 = System.nanoTime(); svc = c.create().get(); val t1 = System.nanoTime()
            Thread.sleep(2500); val t2 = System.nanoTime() // (its dictionaries are read in the background meanwhile)
            root = svc!!.onCreateInputView(); svc!!.testIc = ic; svc!!.testInfo = info; svc!!.onStartInputView(info, false)
            create += t1 - t0; open += System.nanoTime() - t2
        }
        val s = svc!!; val rt = root!!
        s.suggesterForTest().hebrew = lex
        s.suggesterForTest().hebrewNext = File("src/main/assets/dict/he_next.bin").inputStream().use { NextWords.load(it, lex) }
        rt.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST))
        rt.layout(0, 0, rt.measuredWidth, rt.measuredHeight)
        val kb = s.keyboardForTest(); val looper = shadowOf(Looper.getMainLooper())
        val pic = Bitmap.createBitmap(rt.measuredWidth, rt.measuredHeight, Bitmap.Config.ARGB_8888); val canvas = Canvas(pic)
        rt.draw(canvas)
        val reopen = ArrayList<Long>()
        repeat(30) { val t = System.nanoTime(); s.onFinishInputView(false); s.onStartInputView(info, false); reopen += System.nanoTime() - t; looper.idleFor(Duration.ofMillis(100)) }
        val text = "שלום מה קורה אני רוצה לדבר איתך על העבודה מחר בבוקר ואז נלך יחד לאכול משהו טוב במסעדה החדשה ליד הבית שלי "
        val down = ArrayList<Long>(); val up = ArrayList<Long>(); val strip = ArrayList<Long>(); val frame = ArrayList<Long>(); val space = ArrayList<Long>()
        var writes = 0
        val counter = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> writes++ }
        app.getSharedPreferences("settings", 0).registerOnSharedPreferenceChangeListener(counter)
        var allocKey = 0L; var allocStrip = 0L; var readsDown = 0; var readsUp = 0; var readsStrip = 0; var n = 0
        repeat(14) { round ->
            if (round == 4) { down.clear(); up.clear(); strip.clear(); frame.clear(); space.clear(); allocKey = 0; allocStrip = 0; readsDown = 0; readsUp = 0; readsStrip = 0; n = 0; writes = 0 }
            for (ch in text) {
                val kg = kb.keys.first { if (ch == ' ') it.key.code == Codes.SPACE else it.key.label == ch.toString() }
                val x = kg.rect.centerX() + r.nextInt(21) - 10; val y = kg.rect.centerY() + r.nextInt(21) - 10
                val t = SystemClock.uptimeMillis()
                val a0 = allocated(); var q = ic.reads; val n0 = System.nanoTime()
                kb.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0)); val n1 = System.nanoTime()
                readsDown += ic.reads - q
                kb.draw(canvas); val n2 = System.nanoTime(); q = ic.reads
                kb.onTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0)); val n3 = System.nanoTime()
                val a1 = allocated(); readsUp += ic.reads - q; q = ic.reads
                val n4 = System.nanoTime(); looper.idleFor(Duration.ofMillis(20)); val n5 = System.nanoTime()
                // the app reports the new cursor position
                s.onUpdateSelection(0, 0, ic.e.length, ic.e.length, -1, -1); looper.idleFor(Duration.ofMillis(60))
                readsStrip += ic.reads - q; allocStrip += allocated() - a1; allocKey += a1 - a0
                down += n1 - n0; frame += n2 - n1; (if (ch == ' ') space else up) += n3 - n2; strip += n5 - n4; n++
            }
            ic.e.clear(); Selection.setSelection(ic.e, 0)
        }
        fun stat(l: List<Long>) = l.sorted().let { "median ${ms(it[it.size / 2], 1)} p95 ${ms(it[it.size * 95 / 100], 1)} max ${ms(it.last(), 1)}" }
        println("PERF reading the learned words ms: ${stat(read)}")
        println("PERF onCreate ms: ${stat(create)}")
        println("PERF first open ms: ${stat(open)}")
        println("PERF hide+show ms: ${stat(reopen)}")
        println("PERF finger down ms: ${stat(down)}; app round trips/key ${"%.2f".format(readsDown.toFloat() / n)}")
        println("PERF first frame ms: ${stat(frame)}")
        println("PERF letter up -> text ms: ${stat(up)}; space ms: ${stat(space)}; round trips/key ${"%.2f".format(readsUp.toFloat() / n)}")
        println("PERF strip after key ms: ${stat(strip)}; round trips/key ${"%.2f".format(readsStrip.toFloat() / n)}")
        println("PERF allocated/key: touch+draw ${allocKey / n / 1024} KB, strip ${allocStrip / n / 1024} KB; settings-file writes/100 words: ${writes * 100 / space.size}")
        // How long a key can be held up by saving the learned words in the background.
        val ud = s.userDictForTest(); val waits = ArrayList<Long>()
        repeat(20) {
            ud.learn("בדיקה", "עוד"); val th = Thread { ud.save() }; th.start()
            var worst = 0L
            while (th.isAlive) { val t = System.nanoTime(); ud.count("שלום"); worst = maxOf(worst, System.nanoTime() - t) }
            waits += worst
        }
        println("PERF longest wait for the learned words while they are saved ms: ${stat(waits)}")
        s.onDestroy()
    }
}
