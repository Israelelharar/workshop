package il.elharar.keyboard

import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.Selection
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
import java.io.File
import java.time.Duration
import kotlin.random.Random

/** Random multi-finger touch streams on the real key view inside the real service (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class TouchMonkeyTest {
    private val app get() = RuntimeEnvironment.getApplication()

    /** [whole]: anywhere on the keyboard (strip, panels, emoji, one-handed rail), in a real window; else on the keys. */
    private fun run(seed: Int, events: Int, whole: Boolean = false) {
        app.getSharedPreferences("settings", 0).edit().clear().putInt("tips_shown", 99).putBoolean("clip_history", true).putInt("one_hand", if (whole) seed % 3 else 0).commit()
        CrashLog.clear(app)
        val svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        val root = svc.onCreateInputView()
        val ic = object : BaseInputConnection(View(app), true) {
            val e: Editable = Editable.Factory.getInstance().newEditable("")
            override fun getEditable() = e
        }
        Selection.setSelection(ic.editable, 0)
        svc.testIc = ic
        svc.suggesterForTest().hebrew = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }
        svc.testInfo = info
        svc.onStartInputView(info, false)
        root.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val r = Random(seed)
        val looper = shadowOf(Looper.getMainLooper())
        if (whole) {
            Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(root, android.view.ViewGroup.LayoutParams(-1, -2))
            looper.idleFor(Duration.ofMillis(100))
        }
        val kb: View = if (whole) root else svc.keyboardForTest()
        val shown = HashSet<String>()
        val active = LinkedHashMap<Int, Pair<Float, Float>>()
        var nextId = 0
        var t = SystemClock.uptimeMillis()
        fun rnd() = r.nextFloat() * kb.width to r.nextFloat() * kb.height
        fun send(action: Int, index: Int = 0) {
            val ids = active.keys.toList()
            val props = Array(ids.size) { i -> MotionEvent.PointerProperties().apply { id = ids[i]; toolType = MotionEvent.TOOL_TYPE_FINGER } }
            val coords = Array(ids.size) { i -> MotionEvent.PointerCoords().apply { x = active[ids[i]]!!.first; y = active[ids[i]]!!.second; pressure = 1f; size = 1f } }
            val a = if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP) action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT) else action
            (if (whole) kb::dispatchTouchEvent else kb::onTouchEvent)(MotionEvent.obtain(t, t, a, ids.size, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0))
        }
        repeat(events) {
            t += r.nextLong(5, 80)
            when {
                active.isEmpty() -> { active[nextId++] = rnd(); send(MotionEvent.ACTION_DOWN) }
                active.size < 3 && r.nextInt(5) == 0 -> { val id = nextId++; active[id] = rnd(); send(MotionEvent.ACTION_POINTER_DOWN, active.keys.indexOf(id)) }
                r.nextInt(3) == 0 -> {
                    val id = active.keys.random(r)
                    if (active.size == 1) { send(MotionEvent.ACTION_UP); active.clear() }
                    else { send(MotionEvent.ACTION_POINTER_UP, active.keys.indexOf(id)); active.remove(id) }
                }
                r.nextInt(40) == 0 -> { send(MotionEvent.ACTION_CANCEL); active.clear() }
                else -> {
                    for (id in active.keys.toList()) { val (x, y) = active[id]!!; active[id] = (x + r.nextFloat() * 120 - 60).coerceIn(-20f, kb.width + 20f) to (y + r.nextFloat() * 80 - 40).coerceIn(-20f, kb.height + 20f) }
                    send(MotionEvent.ACTION_MOVE)
                }
            }
            // sometimes wait long enough for long-press popups and delete repeat
            looper.idleFor(Duration.ofMillis(if (r.nextInt(15) == 0) 600 else r.nextLong(5, 60)))
            Thread.sleep(0)
            if (whole) svc.panelForTest().let { p -> shown += if (p.parent != null) (p.elementsForTest().firstOrNull() as? PanelEl.Title)?.text ?: "edit" else svc.keyboardForTest().layout.id }
            // Back to the keys now and then, or a panel without a way out would take the whole run.
            if (whole && r.nextInt(150) == 0) svc.showContentForTest(listOf("KEYS", "EMOJI", "TOOLS", "CLIP", "EDIT", "THEMES")[r.nextInt(6)])
            val log = CrashLog.read(app)
            if (log.isNotEmpty()) throw AssertionError("seed $seed: $log")
        }
        if (active.isNotEmpty()) { send(MotionEvent.ACTION_CANCEL) }
        Thread.sleep(300); looper.idleFor(Duration.ofMillis(200)) // let glide decoding threads finish
        println("touch monkey seed=$seed: $events events, text length ${ic.editable.length}${if (whole) ", seen: $shown" else ""}")
        assertEquals("", CrashLog.read(app))
        svc.onFinishInputView(true); svc.onDestroy()
    }

    @Test fun randomTouches() { for (seed in 1..3) run(seed, 1500) }
    @Test fun randomTouchesOnEverything() { for (seed in 4..6) run(seed, 1000, whole = true) }

    /** Long run on demand: MONKEY_SEEDS=30 MONKEY_FROM=500 */
    @Test fun many() {
        val n = System.getenv("MONKEY_SEEDS")?.toIntOrNull() ?: return
        val from = System.getenv("MONKEY_FROM")?.toIntOrNull() ?: 100
        for (seed in from until from + n) run(seed, 3000, whole = seed % 2 == 0)
    }
}
