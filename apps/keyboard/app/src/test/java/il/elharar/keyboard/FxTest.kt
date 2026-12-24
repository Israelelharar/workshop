package il.elharar.keyboard

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.BaseInputConnection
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
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

private val app get() = RuntimeEnvironment.getApplication()
private val looper get() = shadowOf(Looper.getMainLooper())
private fun idle(ms: Long) = looper.idleFor(Duration.ofMillis(ms))

/** The real service with a fake field, in a real window. */
private class Rig(settings: android.content.SharedPreferences.Editor.() -> Unit, type: Int = InputType.TYPE_CLASS_TEXT, options: Int = EditorInfo.IME_FLAG_NO_ENTER_ACTION) {
    class Ic(v: View) : BaseInputConnection(v, true) { val e: Editable = Editable.Factory.getInstance().newEditable(""); override fun getEditable() = e }
    val info = EditorInfo().also { it.inputType = type; it.imeOptions = options }
    val ic = Ic(View(app))
    val s: MyKeyboardService
    val root: ViewGroup
    init {
        app.getSharedPreferences("settings", 0).edit().clear().putInt("tips_shown", 99).apply { settings() }.commit()
        CrashLog.clear(app); Selection.setSelection(ic.e, 0)
        s = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        root = s.onCreateInputView() as ViewGroup; s.testIc = ic; s.testInfo = info; s.onStartInputView(info, false)
        s.suggesterForTest().hebrew = lex
        Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(root, ViewGroup.LayoutParams(-1, -2))
        root.measure(View.MeasureSpec.makeMeasureSpec(app.resources.displayMetrics.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST)); root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        idle(200); assertEquals("", CrashLog.read(app))
    }
    val kb get() = s.keyboardForTest().also { it.rowUnitPx() } // (works out where the keys are)
    val fx get() = find(root) { it is FxLayer } as FxLayer
    val buddy get() = find(root) { it is BuddyView } as BuddyView?
    private fun find(v: View, f: (View) -> Boolean): View? = if (f(v)) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it), f) } }
    fun key(k: String) = kb.keys.first { it.key.label == k }
    fun code(c: Int) = kb.keys.first { it.key.code == c }
    fun down(kg: KeyGeom) = kb.onTouchEvent(ev(MotionEvent.ACTION_DOWN, kg))
    fun up(kg: KeyGeom) = kb.onTouchEvent(ev(MotionEvent.ACTION_UP, kg))
    fun tap(kg: KeyGeom) { down(kg); idle(30); up(kg); idle(60) }
    fun type(t: String) = t.forEach { tap(if (it == ' ') code(Codes.SPACE) else key(it.toString())) }
    private fun ev(a: Int, kg: KeyGeom) = SystemClock.uptimeMillis().let { MotionEvent.obtain(it, it, a, kg.rect.centerX(), kg.rect.centerY(), 0) }
    fun close() { s.onFinishInputView(true); s.onDestroy() }
    companion object { val lex by lazy { File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) } } }
}

/** Behavior of the effects, the companion and the sounds in the real service (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class FxTest {
    private val now get() = SystemClock.uptimeMillis()

    @Test fun plainThemeHasNothingAndThemesNameTheirOwn() {
        val r = Rig({ putString("theme", "dark") })
        assertEquals(View.GONE, r.fx.visibility); assertNull(r.buddy); assertEquals(0, r.s.stripViewForTest().inset)
        r.type("שלום"); assertEquals("שלום", r.ic.e.toString()); assertFalse(r.fx.fx.alive(now)); r.close()
        assertEquals("block", Fx.forTheme("blocks")); assertEquals("bubble", Fx.forTheme("undersea")); assertEquals("fire", Fx.forTheme("dragon_cave")); assertEquals("", Fx.forTheme("pastel")); assertEquals("", Fx.forTheme("something"))
        // every effect a theme names exists
        for (st in KeyMaterials.STYLES.keys) Fx.forTheme(Themes.ALL[0].copy(id = "ai_ink1", keyStyle = st)).let { id -> assertTrue(st, if (st == "glass") id.isEmpty() else Fx.ALL.any { it.id == id }) }
        for (t in Themes.ALL.filter { it.keyStyle != null }) assertTrue("a world has an effect: ${t.id}", Fx.forTheme(t).isNotEmpty())
        for (t in Themes.ALL) Fx.forTheme(t.id).let { id -> assertTrue(t.id, id.isEmpty() || Fx.ALL.any { it.id == id }) }
    }

    @Test fun aPressPlaysAndThenAllIsQuiet() {
        for (e in Fx.ALL) {
            val r = Rig({ putString("key_fx", e.id) })
            r.down(r.key("ש")); assertTrue(e.id, r.fx.fx.alive(now)); assertTrue(e.id, r.fx.fx.countForTest(now) in 1..KeyFx.N)
            idle(20); r.up(r.key("ש")); r.type("לוםשלום"); assertTrue(r.fx.fx.countForTest(now) <= KeyFx.N)
            idle(1500); assertFalse("${e.id} ends", r.fx.fx.alive(now)); assertEquals(0, r.fx.fx.countForTest(now)); r.close()
        }
    }

    /** After the last effect no frame is asked for: the layer draws no more, and the main thread has nothing planned. */
    @Test fun nothingRunsWhenIdle() {
        val r = Rig({ putString("key_fx", "fire"); putString("buddy", "octopus") })
        val c = Canvas(Bitmap.createBitmap(r.root.width, r.root.height, Bitmap.Config.ARGB_8888))
        r.type("שלום "); r.tap(r.code(Codes.ENTER))
        repeat(100) { r.root.draw(c); idle(16) }
        assertFalse(r.fx.fx.alive(now))
        // The companion blinks twice and falls asleep.
        repeat(220) { r.buddy!!.draw(c); idle(50) }
        assertEquals(BuddyView.Act.SLEEP, r.buddy!!.act)
        idle(5000)
        val frames = r.fx.frames; val steps = r.buddy!!.frames; val runs = looper.nextScheduledTaskTime
        assertEquals("nothing is planned on the main thread", Duration.ZERO, runs)
        idle(60_000); r.root.draw(c); assertEquals(frames, r.fx.frames); assertEquals(steps, r.buddy!!.frames)
        // and it wakes up with the next key
        r.tap(r.key("ש")); assertEquals(BuddyView.Act.REST, r.buddy!!.act)
        // hidden in the middle of it all
        r.down(r.code(Codes.ENTER)); r.s.onFinishInputView(false); assertFalse(r.fx.fx.alive(now)); idle(400); assertEquals(Duration.ZERO, looper.nextScheduledTaskTime); r.s.onDestroy()
    }

    @Test fun privateFieldsShowNothing() {
        val r = Rig({ putString("key_fx", "star"); putString("buddy", "cat"); putBoolean("sound", true); putString("sound_pack", "piano") }, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        for (l in listOf("q", "p")) r.tap(r.key(l)); r.tap(r.code(Codes.ENTER))
        assertFalse(r.fx.fx.alive(now)); assertEquals(View.GONE, r.fx.visibility)
        assertEquals("it covers its eyes", BuddyView.Act.SHY, r.buddy!!.act)
        r.buddy!!.performClick(); assertEquals(BuddyView.Act.SHY, r.buddy!!.act); r.close()
    }

    @Test fun offWithoutAnimationsAndInBatterySaver() {
        var r = Rig({ putString("key_fx", "star"); putString("buddy", "cat"); putBoolean("animations", false) })
        r.tap(r.code(Codes.ENTER)); assertFalse(r.fx.fx.alive(now)); assertNotNull(r.buddy); assertFalse(r.buddy!!.moves); r.close()
        val pm = shadowOf(app.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager)
        pm.setIsPowerSaveMode(true)
        r = Rig({ putString("key_fx", "star") }); r.type("ש"); assertFalse(r.fx.fx.alive(now)); pm.setIsPowerSaveMode(false)
        r.s.onStartInputView(r.info, false); r.type("ש"); r.down(r.key("ש")); assertTrue("back when the battery is full again", r.fx.fx.alive(now)); r.close()
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.java).let { set ->
            try { set.invoke(null, 0f); r = Rig({ putString("key_fx", "star") }); r.down(r.key("ש")); assertFalse("the phone's own switch", r.fx.fx.alive(now)); r.close() } finally { set.invoke(null, 1f) }
        }
    }

    @Test fun theCompanionReacts() {
        val r = Rig({ putString("buddy", "robot") }, options = EditorInfo.IME_ACTION_SEND); val b = r.buddy!!; val c = Canvas(Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888))
        fun fast(n: Int) = repeat(n) { r.down(r.key("ש")); idle(20); r.up(r.key("ש")); idle(60) }
        fast(25); assertEquals("happy with fast typing", BuddyView.Act.HAPPY, b.act)
        r.down(r.code(Codes.DELETE)); idle(1200); assertEquals("startled by a long delete", BuddyView.Act.FRIGHT, b.act); r.up(r.code(Codes.DELETE)); idle(1000); b.draw(c)
        fast(2); r.tap(r.code(Codes.ENTER)); assertEquals("a message was sent", BuddyView.Act.PARTY, b.act); idle(1600); b.draw(c); assertEquals(BuddyView.Act.REST, b.act)
        // sent with the app's own button: the field is suddenly empty
        fast(2); idle(700); r.ic.e.clear(); Selection.setSelection(r.ic.e, 0); r.s.onUpdateSelection(2, 2, 0, 0, -1, -1); assertEquals(BuddyView.Act.PARTY, b.act); idle(1600); b.draw(c)
        // deleted by the user: no party
        fast(2); r.tap(r.code(Codes.DELETE)); r.ic.e.clear(); Selection.setSelection(r.ic.e, 0); r.s.onUpdateSelection(1, 1, 0, 0, -1, -1); assertFalse(b.act == BuddyView.Act.PARTY)
        // the cursor put at the start of a text: no party
        r.ic.e.append("שלום"); Selection.setSelection(r.ic.e, 0); idle(700); r.s.onUpdateSelection(4, 4, 0, 0, -1, -1); assertFalse(b.act == BuddyView.Act.PARTY)
        b.performClick(); assertEquals(BuddyView.Act.TRICK, b.act); assertTrue(b.contentDescription.contains("רובוט"))
        val dp = app.resources.displayMetrics.density; assertTrue(b.width >= 44 * dp - 1 && b.height >= 44 * dp - 1); r.close()
    }

    @Test fun nothingOnTheStripLiesUnderTheCompanion() {
        val r = Rig({ putString("buddy", "cat") }); val bar = r.s.stripViewForTest(); val b = r.buddy!!
        for (step in listOf("", "של", "ום", " ")) { r.type(step); idle(100); for (q in bar.rectsForTest()) assertTrue("$step: ${q.right} > ${b.left}", q.right <= b.left + 1) }
        assertTrue(bar.itemsForTest().isNotEmpty()); assertEquals("the strip keeps its height", bar.height, b.height); assertEquals(bar.height + r.kb.height, r.root.height)
        // its place is not on the keys, and the strip's last button still works
        assertTrue(b.bottom <= bar.bottom); app.getSharedPreferences("settings", 0).edit().putString("buddy", "").commit(); idle(200)
        assertNull(r.buddy); assertEquals(0, bar.inset); r.close()
    }

    @Test fun momentsOfAWordAndOfADay() {
        val r = Rig({ putString("key_fx", "heart"); putInt("st_day_words", 98); putLong("st_day", (System.currentTimeMillis() + java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis())) / 86_400_000L) })
        r.type("שלום "); idle(900); assertFalse(r.fx.fx.alive(now))
        r.type("מה "); assertTrue("100 words", r.fx.fx.alive(now + 900)); idle(3000)
        r.type("פיצה"); idle(900); assertFalse(r.fx.fx.alive(now)); r.down(r.code(Codes.SPACE)); r.up(r.code(Codes.SPACE)); assertTrue("the emoji of the word", r.fx.fx.alive(now + 550)); idle(1500)
        r.s.onFinishInputView(true); assertEquals(101, app.getSharedPreferences("settings", 0).getInt("st_day_words", 0)); r.s.onDestroy()
        var day = 5L; val d = DayWords(Prefs(app)) { day }; assertEquals(listOf(100), (1..250).filter { d.count() }); day = 6L; assertEquals(listOf(100), (1..120).filter { d.count() })
        Prefs(app).incognito = true; day = 7L; assertEquals(0, (1..250).count { d.count() }); Prefs(app).incognito = false
    }

    /** The same random touches, once with everything on and once without: the same text comes out. */
    @Test fun noTouchIsLost() {
        fun run(seed: Int, on: Boolean): String {
            val r = Rig({ putBoolean("autocorrect", false); if (on) { putString("key_fx", Fx.ALL[seed % Fx.ALL.size].id); putString("buddy", "dragon"); putBoolean("sound", true); putString("sound_pack", "piano") } })
            val rnd = kotlin.random.Random(seed); val bmp = Canvas(Bitmap.createBitmap(r.root.width, r.root.height, Bitmap.Config.ARGB_8888)); val held = LinkedHashMap<Int, Pair<Float, Float>>(); var id = 0
            fun send(action: Int, index: Int = 0) {
                val ids = held.keys.toList(); val top = r.fx.offsetY(r.kb); val t = now
                val p = Array(ids.size) { i -> MotionEvent.PointerProperties().apply { this.id = ids[i]; toolType = MotionEvent.TOOL_TYPE_FINGER } }
                val q = Array(ids.size) { i -> MotionEvent.PointerCoords().apply { x = held[ids[i]]!!.first; y = held[ids[i]]!!.second + top; pressure = 1f; size = 1f } }
                r.root.dispatchTouchEvent(MotionEvent.obtain(t, t, action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), ids.size, p, q, 0, 0, 1f, 1f, 0, 0, 0, 0))
            }
            repeat(300) {
                if (held.isEmpty() || held.size < 2 && rnd.nextInt(3) == 0) { val kg = r.kb.keys.filter { it.key.isLetter || it.key.code == Codes.SPACE }.random(rnd); held[id] = kg.rect.centerX() to kg.rect.centerY(); if (held.size == 1) send(MotionEvent.ACTION_DOWN) else send(MotionEvent.ACTION_POINTER_DOWN, 1); id++ }
                else { val i = rnd.nextInt(held.size); if (held.size == 1) send(MotionEvent.ACTION_UP) else send(MotionEvent.ACTION_POINTER_UP, i); held.remove(held.keys.toList()[i]) }
                if (on && it % 5 == 0) r.root.draw(bmp); idle(rnd.nextLong(8, 60))
            }
            assertEquals("", CrashLog.read(app)); val out = r.ic.e.toString(); r.close(); return out
        }
        for (seed in 1..3) { val a = run(seed, false); assertTrue(a.length > 100); assertEquals("seed $seed", a, run(seed, true)) }
    }

    /** Random touches anywhere, companion and layer included, never bring the keyboard down. */
    @Test fun monkeyWithEverythingOn() {
        for (seed in 1..4) {
            val r = Rig({ putString("key_fx", Fx.ALL[seed * 3 % Fx.ALL.size].id); putString("buddy", Buddies.ALL[seed].id); putInt("one_hand", seed % 3); putString("vibrate_feel", "type"); putBoolean("sound", true); putString("sound_pack", "bit") })
            val rnd = kotlin.random.Random(seed); val c = Canvas(Bitmap.createBitmap(r.root.width, r.root.height, Bitmap.Config.ARGB_8888)); var x = 0f; var y = 0f; var isDown = false
            repeat(300) {
                val t = now
                if (!isDown) { x = rnd.nextFloat() * r.root.width; y = rnd.nextFloat() * r.root.height; r.root.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0)); isDown = true }
                else if (rnd.nextInt(3) == 0) { x += rnd.nextFloat() * 160 - 80; y += rnd.nextFloat() * 90 - 45; r.root.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_MOVE, x, y, 0)) }
                else { r.root.dispatchTouchEvent(MotionEvent.obtain(t, t, if (rnd.nextInt(20) == 0) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, x, y, 0)); isDown = false }
                if (it % 7 == 0) r.root.draw(c)
                if (rnd.nextInt(120) == 0) { r.s.onFinishInputView(false); r.s.onStartInputView(r.info, false) }
                if (rnd.nextInt(60) == 0) r.s.showContentForTest("KEYS")
                idle(if (rnd.nextInt(15) == 0) 700 else rnd.nextLong(5, 60)); assertEquals("seed $seed", "", CrashLog.read(app))
            }
            r.close()
        }
    }

    @Test fun soundPacksAreShortAndEquallyLoud() {
        val want = SoundPacks.loudness(SoundPacks.make("click")[0])
        for (p in SoundPacks.ALL) {
            val all = SoundPacks.make(p.id); assertEquals(p.id, p.count, all.size)
            for ((i, pcm) in all.withIndex()) {
                val top = pcm.maxOf { kotlin.math.abs(it.toInt()) }; val db = 20 * kotlin.math.log10(SoundPacks.loudness(pcm) / want)
                // heard for as long as it is within 30 dB of its strongest 5 ms
                val w = KeySound.RATE / 200; val e = (0 until pcm.size / w).map { k -> (k * w until (k + 1) * w).sumOf { q -> pcm[q] / 32768.0 * pcm[q] / 32768.0 } }; val m = e.max(); val heard = (e.indexOfLast { it > m / 1000 } + 1) * 5
                println("SOUND ${p.id} $i: ${"%.1f".format(db)} dB, peak ${top * 100 / 32768}%, heard $heard ms of ${pcm.size * 1000 / KeySound.RATE}")
                assertTrue("${p.id} $i is not cut hard", top < 32700 && kotlin.math.abs(pcm.last().toInt()) < 400)
                if (p.id != "click") { assertTrue("${p.id} $i: $db dB", kotlin.math.abs(db) < 2.0); assertTrue("${p.id} $i: $heard ms", heard <= if (p.id == "piano") 560 else if (i == p.count - 1) 130 else 85) }
            }
            File("build/sounds").apply { mkdirs() }.let { d -> all.forEachIndexed { i, pcm -> File(d, "${p.id}_$i.wav").writeBytes(KeySound.wav(pcm)) } }
        }
        val s = KeySound(app); s.use("piano"); Thread.sleep(1500); idle(50); for (k in listOf(0, 0, 2, 2, 2, 1, 3)) s.play(k, 0.5f); s.use("wood", true); Thread.sleep(800); idle(50); s.play(0, 0.5f, secret = true); s.release(); s.play(0, 0.5f)
        assertTrue(File(app.cacheDir, "sounds").list()!!.none { it.endsWith(".tmp") })
    }

    @Test fun vibrationsForEveryKindOfPhone() {
        val v = app.getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator
        for (amp in listOf(true, false)) { shadowOf(v).setHasAmplitudeControl(amp); for ((id, _) in KeyVibe.ALL) for (l in 1..3) { val e = KeyVibe.effects(v, id, l); assertEquals(4, e.size); for (x in e) KeyVibe.play(v, x, true) } }
        assertEquals("the usual one is what it was", android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_TICK), KeyVibe.effects(v, "", 1)[0])
    }
}

/** What a press costs with everything on, compared to nothing on; and pictures of the whole (level: render, build machine). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "iw-rIL-w412dp-h915dp-xxhdpi")
class FxCostTest {
    private val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
    private val bytes = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.java)
    private fun allocated() = bytes.invoke(bean, Thread.currentThread().id) as Long
    private fun save(b: Bitmap, name: String) = FileOutputStream(File(File("build/screenshots/fx").apply { mkdirs() }, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    /** The press alone: numbers into arrays. Nothing may be allocated, with any effect, with the wave, with the companion. */
    @Test fun aPressAllocatesNothing() {
        val r = Rig({ putString("key_fx", "spark"); putString("buddy", "cat"); putBoolean("sound", false); putBoolean("vibrate", false) })
        val layer = r.fx; val feel = r.kb.touchFx!!; val keys = listOf(r.key("ש"), r.key("ל"), r.code(Codes.ENTER)); val t = Themes.ALL[0]; allocated(); allocated()
        val own = allocated().let { a -> allocated() - a } // what the measuring itself allocates
        for (e in Fx.ALL.indices) {
            layer.fx.setup(e, t)
            fun go(n: Int) { for (i in 0 until n) { val kg = keys[i % 3]; layer.fx.press(kg.rect.centerX(), kg.rect.centerY(), 60f, 1000L + i, 1f); if (i % 3 == 2) layer.fx.wave(r.kb.keys, 0f, 0f, 5f, 5f, 900f, 1000L + i) } }
            go(20_000); val a = allocated(); val n0 = System.nanoTime(); go(20_000); val ns = (System.nanoTime() - n0) / 20_000; val used = allocated() - a - own
            println("PERF press ${Fx.ALL[e].id}: $ns ns, ${used / 20_000.0} bytes"); assertTrue("${Fx.ALL[e].id}: $used bytes", used < 20_000)
        }
        // the whole hook, as the keyboard calls it (views and the companion's timer included)
        layer.fx.setup(0, t); fun hook(n: Int) { for (i in 0 until n) { val kg = keys[i % 2]; feel.touch(r.kb, kg, kg.rect.centerX(), kg.rect.centerY()) } }
        hook(5000); idle(10); val a = allocated(); val n0 = System.nanoTime(); hook(5000); println("PERF hook: ${(System.nanoTime() - n0) / 5000} ns, ${(allocated() - a) / 5000} bytes (with the test's own Handler)"); r.close()
    }

    /** Thousands of presses through the real touch path, everything on and everything off in turns. */
    @Test fun typingCostsTheSame() {
        val rounds = 5; val n = 250; val on = ArrayList<Long>(); val off = ArrayList<Long>(); val drawOn = ArrayList<Long>(); val drawOff = ArrayList<Long>(); var memOn = 0L; var memOff = 0L
        for (round in 0 until rounds * 2) {
            val live = round % 2 == 0; val r = Rig({ putString("theme", "dark"); putBoolean("vibrate", false); if (live) { putString("key_fx", listOf("spark", "fire", "bolt")[round / 2 % 3]); putString("buddy", "dragon") } })
            val c = Canvas(Bitmap.createBitmap(r.root.width, r.root.height, Bitmap.Config.ARGB_8888)); val letters = "אבגדהוזחטיכלמנ".map { r.key(it.toString()) }
            for (i in 0 until n) {
                val kg = letters[i % letters.size]; val t = SystemClock.uptimeMillis(); val d = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, kg.rect.centerX(), kg.rect.centerY(), 0)
                val a = allocated(); val n0 = System.nanoTime(); r.kb.onTouchEvent(d); val n1 = System.nanoTime(); val used = allocated() - a
                if (r.fx.visibility == View.VISIBLE) r.fx.draw(c); val n2 = System.nanoTime()
                if (round >= 2) { (if (live) on else off).add(n1 - n0); if (live) { memOn += used; drawOn += n2 - n1 } else memOff += used }
                idle(30); r.up(kg); if (i % 6 == 5) r.tap(r.code(Codes.SPACE)); idle(50); if (i % 100 == 99) { r.ic.e.clear(); Selection.setSelection(r.ic.e, 0) }
            }
            r.close()
        }
        fun med(l: List<Long>) = l.sorted()[l.size / 2] / 1000.0
        fun p95(l: List<Long>) = l.sorted()[l.size * 95 / 100] / 1000.0
        println("PERF finger down, all off: median ${med(off)} us, p95 ${p95(off)}, ${memOff / off.size} bytes; all on: median ${med(on)} us, p95 ${p95(on)}, ${memOn / on.size} bytes; a frame of the effect, drawn in software: median ${med(drawOn)} us, p95 ${p95(drawOn)}")
        assertTrue("on ${med(on)} us, off ${med(off)} us", med(on) < med(off) + 150)
    }

    @Test fun pictures() {
        for ((i, q) in listOf(listOf("dark", "spark", "cat"), listOf("sea", "theme", "octopus"), listOf("almond", "theme", "ghost"), listOf("black", "fire", "dragon")).withIndex()) {
            val r = Rig({ putString("theme", q[0]); putString("key_fx", q[1]); putString("buddy", q[2]); putBoolean("popup_preview", i % 2 == 0) }); r.type("שלו"); idle(200)
            val sheet = Bitmap.createBitmap(r.root.width * 2, r.root.height * 2, Bitmap.Config.ARGB_8888); val c = Canvas(sheet); r.root.draw(c)
            val kg = r.key(if (i == 1) "ם" else "ח"); r.down(kg)
            for ((k, ms) in listOf(70L, 70L, 110L, 120L).withIndex()) { repeat((ms / 10).toInt()) { idle(10); r.buddy!!.step(SystemClock.uptimeMillis()) }; if (k == 1) r.up(kg); c.save(); c.translate((k % 2 * r.root.width).toFloat(), (k / 2 * r.root.height).toFloat()); r.root.draw(c); c.restore() }
            save(sheet, "live_$i"); r.close()
        }
        val r = Rig({ putString("theme", "dark"); putString("buddy", "cube"); putInt("one_hand", 1); putString("key_fx", "bubble") }, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        idle(300); repeat(30) { idle(16); r.buddy!!.step(SystemClock.uptimeMillis()) }; save(Bitmap.createBitmap(r.root.width, r.root.height, Bitmap.Config.ARGB_8888).also { r.root.draw(Canvas(it)) }, "private"); r.close()
    }

    @Test fun screen() {
        for (mode in listOf("light", "dark")) {
            RuntimeEnvironment.setQualifiers(if (mode == "dark") "+night" else "+notnight")
            app.getSharedPreferences("settings", 0).edit().clear().putString("theme", if (mode == "dark") "negev" else "sea").putString("buddy", "dragon").putBoolean("sound", true).putString("sound_pack", "wood").commit()
            val a = Robolectric.buildActivity(SettingsActivity::class.java, Intent(app, SettingsActivity::class.java).putExtra("section", "fx")).setup().get(); idle(400)
            assertEquals(Cat.FX, a.screen.cat); val s = a.screen; val h = s.view.height + maxOf(0, s.body.height - s.scroll.height)
            fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
            val tiles = views(s.view).filterIsInstance<FxTile>(); assertEquals(2 + Fx.ALL.size + 1 + Buddies.ALL.size + 1 + SoundPacks.ALL.size, tiles.size)
            tiles.first { it.contentDescription == "כוכבים" }.performClick(); assertEquals("star", Prefs(app).keyFx); idle(250)
            val board = views(s.view).filterIsInstance<FxBoard>().single(); assertTrue("the board shows it", (board.feel.layerForTest()!!).fx.alive(SystemClock.uptimeMillis()))
            s.view.measure(View.MeasureSpec.makeMeasureSpec(s.view.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); s.view.layout(0, 0, s.view.width, h)
            save(Bitmap.createBitmap(s.view.width, h, Bitmap.Config.ARGB_8888).also { s.view.draw(Canvas(it)) }, "screen_$mode")
            tiles.first { it.contentDescription == "שקט" }.performClick(); assertFalse(Prefs(app).sound); tiles.first { it.contentDescription == "פסנתר" }.performClick(); assertTrue(Prefs(app).sound); assertEquals("piano", Prefs(app).soundPack)
            views(s.view).filterIsInstance<FxTile>().last { it.contentDescription == "חתול" }.performClick(); assertEquals("cat", board.feel.buddy!!.who); idle(3000)
            a.back(); idle(500)
        }
    }
}
