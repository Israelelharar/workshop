package il.elharar.keyboard

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.speech.SpeechRecognizer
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** The service in bad company: faults, slow storage, apps that stop answering, a hidden keyboard (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class RobustTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var svc: MyKeyboardService
    private lateinit var root: View
    private lateinit var ic: Ic
    private lateinit var info: EditorInfo
    private val he by lazy { File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) } }

    private class Ic(view: View) : BaseInputConnection(view, true) {
        val e: Editable = Editable.Factory.getInstance().newEditable("")
        var mute = false; var broken = false
        override fun getEditable(): Editable = e
        var reads = 0
        override fun getTextBeforeCursor(n: Int, f: Int): CharSequence? { reads++; return if (mute) null else super.getTextBeforeCursor(n, f) }
        override fun commitText(t: CharSequence?, p: Int): Boolean { if (broken) throw IllegalStateException("broken"); return super.commitText(t, p) }
    }

    private fun start(prefs: (Prefs) -> Unit = {}) {
        app.getSharedPreferences("settings", 0).edit().clear().putInt("tips_shown", 99).commit()
        File(app.filesDir, "user_words.txt").delete(); CrashLog.clear(app)
        prefs(Prefs(app))
        svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        root = svc.onCreateInputView()
        ic = Ic(View(app)); Selection.setSelection(ic.e, 0)
        info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT; it.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION }
        svc.testIc = ic; svc.testInfo = info; svc.suggesterForTest().hebrew = he
        svc.onStartInputView(info, false)
        // In a real window, so that views come and go as on the phone.
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(root, ViewGroup.LayoutParams(-1, -2))
        idle()
    }
    private fun idle(ms: Long = 60) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun press(code: Int) { svc.onKey(svc.keyboardForTest().layout.rows.flatMap { it.keys }.first { it.code == code }); idle() }
    private fun type(s: String) { for (c in s) press(if (c == ' ') Codes.SPACE else c.code) }
    private fun strip(v: View): TopBar? = v as? TopBar ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { strip(g.getChildAt(it)) } }
    private fun touch(v: View, action: Int, vararg at: Pair<Float, Float>) {
        val t = SystemClock.uptimeMillis()
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, action, at.size, Array(at.size) { i -> MotionEvent.PointerProperties().apply { id = i } },
            Array(at.size) { i -> MotionEvent.PointerCoords().apply { x = at[i].first; y = at[i].second } }, 0, 0, 1f, 1f, 0, 0, 0, 0))
    }

    @Test fun spaceInsideAWordOnlySplitsIt() {
        start(); ic.commitText("תודההאבג", 1); Selection.setSelection(ic.e, 5); svc.onUpdateSelection(8, 8, 5, 5, -1, -1); idle()
        press(Codes.SPACE); assertEquals("תודהה אבג", ic.e.toString())
        assertEquals("a piece of a word is not learned", 0, svc.userDictForTest().size())
        start(); ic.commitText("תודההאבג", 1); Selection.setSelection(ic.e, 5); idle()
        press('.'.code); assertEquals("תודהה.אבג", ic.e.toString())
        // A new word typed right before another one is still corrected.
        start(); ic.commitText("עולם", 1); Selection.setSelection(ic.e, 0); svc.onUpdateSelection(4, 4, 0, 0, -1, -1); idle()
        type("תודהה "); assertEquals("תודה עולם", ic.e.toString())
    }

    @Test fun aSuggestionTappedWhileTheAppDoesNotAnswerDoesNotDoubleTheWord() {
        start(); type("שלו")
        val best = svc.stripForTest().first { it.style == BarStyle.BEST }
        ic.mute = true; best.action!!.invoke(); idle()
        assertEquals("שלו", ic.e.toString())
        ic.mute = false; best.action!!.invoke(); idle()
        assertEquals(best.label + " ", ic.e.toString())
    }

    @Test fun aFaultInAButtonIsLoggedAndTheKeyboardGoesOn() {
        start(); type("שלו")
        val bar = strip(root)!!
        val i = bar.itemsForTest().indexOfFirst { it.style == BarStyle.BEST }; val at = bar.rectsForTest()[i].centerX() to bar.rectsForTest()[i].centerY()
        ic.broken = true
        touch(root, MotionEvent.ACTION_DOWN, at); touch(root, MotionEvent.ACTION_UP, at)
        assertTrue(CrashLog.read(app).contains("error in touch"))
        ic.broken = false; type("ם"); assertTrue(ic.e.toString().endsWith("ם"))
    }

    /** Enter closes the emoji search (the keys give way to the emoji) while the other thumb is already coming down. */
    @Test fun aSecondFingerWhileEnterReplacesTheKeysIsHarmless() {
        start(); svc.onEmojiSearch(); idle()
        val kb = svc.keyboardForTest(); kb.keyAt(1f, 1f) // (the letters just came back: their places)
        val enter = kb.keys.first { it.key.code == Codes.ENTER }.rect.let { it.centerX() to it.centerY() }
        val letter = kb.keys.first { it.key.label == "ש" }.rect.let { it.centerX() to it.centerY() }
        touch(kb, MotionEvent.ACTION_DOWN, enter)
        touch(kb, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), enter, letter)
        touch(kb, MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), enter, letter)
        touch(kb, MotionEvent.ACTION_UP, enter); idle()
        assertEquals("", ic.e.toString()); assertEquals("", CrashLog.read(app))
        assertEquals("the emoji are open", null, kb.parent)
    }

    /** The app reports the cursor after every letter; reading the text again for that would make a slow app twice as slow. */
    @Test fun aLetterAsksTheAppForItsTextOnlyOnce() {
        start(); fun report() { val at = Selection.getSelectionEnd(ic.e); svc.onUpdateSelection(at, at, at, at, -1, -1); idle() }
        report()
        for (c in "שלום") { ic.reads = 0; press(c.code); report(); assertEquals(1, ic.reads) }
        // Anything else is looked at: here the user taps back into the word.
        Selection.setSelection(ic.e, 2); ic.reads = 0; report(); assertEquals(1, ic.reads)
        press('ח'.code); assertEquals("שלחום", ic.e.toString())
        ic.e.replace(0, ic.e.length, "+שלחום"); Selection.setSelection(ic.e, 6); ic.reads = 0; report(); assertEquals("the app changed the text", 1, ic.reads)
    }

    /** One-time code boxes: every digit moves to the next box, often while the other thumb is already on the next digit. */
    @Test fun aDigitPressedWhileTheCodeBoxChangesIsTyped() {
        fun boxes(next: Int, between: () -> Unit = {}): String {
            start()
            fun box(type: Int) { ic = Ic(View(app)); Selection.setSelection(ic.e, 0); info = EditorInfo().also { it.inputType = type }; svc.testIc = ic; svc.testInfo = info; svc.onStartInputView(info, false) }
            svc.onFinishInputView(true); svc.onFinishInput(); box(InputType.TYPE_CLASS_NUMBER); idle()
            val kb = svc.keyboardForTest(); root.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST)); root.layout(0, 0, 1236, root.measuredHeight)
            kb.keyAt(1f, 1f)
            fun at(d: String) = kb.keys.first { it.key.label == d }.rect.let { it.centerX() to it.centerY() }
            val a = at("4"); val b = at("6")
            touch(kb, MotionEvent.ACTION_DOWN, a)
            touch(kb, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), a, b)
            assertEquals("4", ic.e.toString())
            svc.onFinishInputView(true); svc.onFinishInput(); between(); box(next)
            touch(kb, MotionEvent.ACTION_POINTER_UP, a, b)
            val t = SystemClock.uptimeMillis()
            kb.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_UP, 1, arrayOf(MotionEvent.PointerProperties().apply { id = 1 }),
                arrayOf(MotionEvent.PointerCoords().apply { x = b.first; y = b.second }), 0, 0, 1f, 1f, 0, 0, 0, 0)); idle()
            return ic.e.toString()
        }
        assertEquals("6", boxes(InputType.TYPE_CLASS_NUMBER))
        assertEquals("other keys came up: nothing is typed blindly", "", boxes(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertEquals("the keyboard was closed", "", boxes(InputType.TYPE_CLASS_NUMBER) { svc.onWindowHidden() })
    }

    @Test fun aHiddenKeyboardStopsAskingForATranslation() {
        start { it.aiEnabled = true; it.translateDisclosureFor = it.aiProvider }
        svc.aiForTest().testKey = "k"; var asked = 0
        svc.translator = { _, _, done -> asked++; done(null, "הגעת למכסה, נסה שוב מאוחר יותר") }
        svc.toggleTranslateForTest(); type("שלום"); idle(2000)
        assertTrue("asked $asked", asked >= 1)
        idle(20_000); assertTrue("tries again by itself while the box is open", asked >= 3)
        val before = asked
        svc.onFinishInputView(false); idle(60_000)
        assertEquals("nothing is sent while the keyboard is hidden", before, asked)
    }

    @Test fun countingWordsDoesNotRewriteTheSettingsFileOnEveryWord() {
        start(); var writes = 0
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> writes++ }
        Prefs(app).sp.registerOnSharedPreferenceChangeListener(l)
        repeat(10) { type("אני ") }
        assertEquals(0, writes)
        svc.onFinishInputView(true)
        assertEquals(10, Stats(Prefs(app)).words)
        svc.onFinishInputView(true); assertEquals(10, Stats(Prefs(app)).words)
        // Private mode saves nothing, not even counters.
        svc.onStartInputView(info, false); Prefs(app).incognito = true; idle()
        type("אני "); svc.onFinishInputView(true); assertEquals(10, Stats(Prefs(app)).words)
    }

    @Test fun aCopiedApiKeyIsNotKeptInTheHistory() {
        start { it.clipboardHistory = true }
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        for (k in listOf("sk-ant-api03-abcdefgh", " AIzaSyAbcdefgh12345\n", "gsk_abcdefgh12345")) { cm.setPrimaryClip(ClipData.newPlainText("t", k)); idle() }
        assertEquals("", Prefs(app).sp.getString("clips", ""))
        cm.setPrimaryClip(ClipData.newPlainText("t", "שלום")); idle()
        assertEquals(listOf("שלום"), ClipHistory(Prefs(app)).all().map { it.text })
    }

    @Test fun aKeyNeverWaitsForTheLearnedWordsToBeWritten() {
        val f = File(app.filesDir, "slow_words.txt"); val d = UserDictionary(f); d.learn("שלום", null)
        val t = Thread { d.save() }; val pipe = File(f.path + ".tmp." + t.id)
        assertEquals(0, ProcessBuilder("mkfifo", pipe.path).start().waitFor()) // storage that takes as long as we like
        t.start(); Thread.sleep(200); assertTrue(t.isAlive)
        val typing = Thread { d.learn("מחר", "שלום") }.apply { isDaemon = true; start() }; typing.join(3000)
        val waited = typing.isAlive
        pipe.inputStream().use { it.readBytes() }; t.join(5000)
        assertFalse("typing waited for the storage", waited)
        assertTrue("the word learned meanwhile is still to be saved", d.dirty)
        pipe.delete(); f.delete()
    }

    @Test fun oldPicturesOfTextsAreRemovedWhenTheKeyboardStarts() {
        val dir = File(app.cacheDir, "images").apply { mkdirs() }
        val old = File(dir, "text_1.png").apply { writeText("x"); setLastModified(System.currentTimeMillis() - 2 * 3600_000) }
        val new = File(dir, "text_2.png").apply { writeText("x") }
        start()
        val end = System.currentTimeMillis() + 20_000
        while (old.exists() && System.currentTimeMillis() < end) Thread.sleep(50)
        assertFalse(old.exists()); assertTrue(new.exists())
    }

    @Test fun theRecognizerIsReleasedWhenTheKeyboardCloses() {
        var ended = 0
        val v = VoiceInput(app, object : VoiceInput.Callback {
            override fun onPartial(text: String) {}
            override fun onFinal(text: String) {}
            override fun onVoiceError(msg: String, needsOnline: Boolean) {}
            override fun onVoiceEnd() { ended++ }
        })
        start()
        MyKeyboardService::class.java.getDeclaredField("voice").apply { isAccessible = true }.set(svc, v)
        v.start("he"); idle()
        val rec = VoiceInput::class.java.getDeclaredField("rec").apply { isAccessible = true }
        shadowOf(rec.get(v) as SpeechRecognizer).triggerOnResults(android.os.Bundle()); idle()
        assertEquals(1, ended); assertFalse(v.listening)
        svc.onFinishInputView(true)
        assertEquals("released", null, rec.get(v))
    }
}
