package il.elharar.keyboard

import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.view.KeyEvent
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
import java.io.File
import java.time.Duration
import kotlin.random.Random

/**
 * Thousands of random actions against the real service and a real text field. Any internal error the keyboard
 * catches is written to the fault log - the test fails if anything was logged (level: JVM behavior).
 */
@RunWith(RobolectricTestRunner::class)
class MonkeyTest {
    private val app get() = RuntimeEnvironment.getApplication()

    /** How an app can misbehave. */
    enum class App { NORMAL, NO_ANSWERS, SHORT_ANSWERS, DIES, FORMATS_NUMBERS, UPPERCASE, NO_POSITIONS }

    class Ic(view: View, private val kind: App = App.NORMAL, private var dieAfter: Int = Int.MAX_VALUE) : BaseInputConnection(view, true) {
        private val e: Editable = Editable.Factory.getInstance().newEditable("")
        override fun getEditable(): Editable = e
        /** The connection of an app that was closed answers null / false, also in the middle of a change. */
        private fun dead() = kind == App.DIES && --dieAfter < 0
        private fun mute() = kind == App.NO_ANSWERS || dead()
        private fun size(n: Int) = if (kind == App.SHORT_ANSWERS) minOf(n, 7) else n
        override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? = if (mute()) null else super.getTextBeforeCursor(size(n), flags)
        override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? = if (mute()) null else super.getTextAfterCursor(size(n), flags)
        override fun getSelectedText(flags: Int): CharSequence? = if (mute()) null else super.getSelectedText(flags)
        override fun getExtractedText(r: android.view.inputmethod.ExtractedTextRequest?, flags: Int) = if (mute() || kind == App.NO_POSITIONS) null else
            android.view.inputmethod.ExtractedText().apply { text = e; selectionStart = Selection.getSelectionStart(e); selectionEnd = Selection.getSelectionEnd(e) }
        override fun commitText(text: CharSequence?, pos: Int): Boolean {
            if (dead()) return false
            val ok = super.commitText(text, pos)
            // Phone and price fields rewrite everything after each key and put the cursor at the end.
            if (kind == App.FORMATS_NUMBERS) { val d = e.filter { it.isLetterOrDigit() }.chunked(3).joinToString("-"); e.replace(0, e.length, d); Selection.setSelection(e, e.length) }
            if (kind == App.UPPERCASE) { val at = Selection.getSelectionEnd(e); e.replace(0, e.length, e.toString().uppercase()); Selection.setSelection(e, at.coerceIn(0, e.length)) }
            return ok
        }
        override fun deleteSurroundingText(b: Int, a: Int) = if (dead()) false else super.deleteSurroundingText(b, a)
        override fun setSelection(a: Int, b: Int) = if (dead()) false else super.setSelection(a, b)
        override fun performEditorAction(actionCode: Int) = true
        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action != KeyEvent.ACTION_DOWN) return true
            val sel = Selection.getSelectionEnd(e).coerceAtLeast(0)
            when (event.keyCode) {
                KeyEvent.KEYCODE_DEL -> if (sel > 0) e.delete(sel - 1, sel)
                KeyEvent.KEYCODE_DPAD_LEFT -> Selection.setSelection(e, (sel - 1).coerceAtLeast(0))
                KeyEvent.KEYCODE_DPAD_RIGHT -> Selection.setSelection(e, (sel + 1).coerceAtMost(e.length))
                KeyEvent.KEYCODE_ENTER -> e.insert(sel, "\n")
            }
            return true
        }
    }

    private val inputTypes = listOf(
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
        InputType.TYPE_CLASS_TEXT, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_CLASS_NUMBER,
        InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
        InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD, InputType.TYPE_CLASS_DATETIME, InputType.TYPE_NULL,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
    )

    /** A change made in Settings (or by a panel button) while the keyboard is open. */
    private fun changeSetting(p: Prefs, r: Random) {
        when (r.nextInt(16)) {
            0 -> p.themeId = Themes.available(app).let { it[r.nextInt(it.size)].id }
            1 -> p.nightThemeId = listOf("", "black", "stam")[r.nextInt(3)]
            2 -> p.keyShape = listOf("soft", "round", "square", "drop")[r.nextInt(4)]
            3 -> p.heightPercent = r.nextInt(70, 140)
            4 -> p.oneHand = r.nextInt(3)
            5 -> p.numberRow = !p.numberRow
            6 -> p.aiProvider = listOf(AiProvider.GEMINI, AiProvider.CLAUDE, AiProvider.OPENAI)[r.nextInt(3)]
            7 -> p.aiEnabled = !p.aiEnabled
            8 -> p.incognito = !p.incognito
            9 -> p.suggestions = r.nextInt(4) > 0
            10 -> p.autocorrect = r.nextInt(4) > 0
            11 -> p.deleteTop = !p.deleteTop
            12 -> p.learnAim = !p.learnAim
            13 -> p.clipboardHistory = !p.clipboardHistory
            14 -> p.saveShortcuts(mapOf("תד" to "תודה רבה", "brb" to "be right back"))
            15 -> { p.borderless = r.nextBoolean(); p.labelSizePct = listOf(90, 100, 115)[r.nextInt(3)]; p.keyHints = r.nextBoolean() }
        }
    }

    /** [wild]: the app misbehaves, and settings, the screen and the AI change under the keyboard. */
    private fun run(seed: Int, steps: Int, theme: String, wild: Boolean = false) {
        app.getSharedPreferences("settings", 0).edit().clear().putString("theme", theme).commit()
        File(app.filesDir, "user_words.txt").delete()
        CrashLog.clear(app)
        val svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        var root = svc.onCreateInputView()
        val prefs = Prefs(app)
        svc.aiForTest().testKey = "k"; svc.aiForTest().geminiBase = NOWHERE; svc.aiForTest().claudeBase = NOWHERE; prefs.openaiBaseUrl = NOWHERE
        svc.suggesterForTest().hebrew = he; svc.suggesterForTest().english = en; svc.suggesterForTest().hebrewNext = heNext
        val r = Random(seed)
        var ic = Ic(View(app))
        fun newField() {
            ic = if (wild) Ic(View(app), App.values()[r.nextInt(App.values().size)], r.nextInt(5, 400)) else Ic(View(app))
            Selection.setSelection(ic.editable, 0)
            svc.testIc = ic
            val info = EditorInfo().also { it.inputType = inputTypes[r.nextInt(inputTypes.size)]; it.imeOptions = if (r.nextBoolean()) EditorInfo.IME_ACTION_SEND else EditorInfo.IME_FLAG_NO_ENTER_ACTION }
            if (wild && r.nextInt(6) == 0) info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            svc.testInfo = info
            svc.onStartInputView(info, false)
        }
        /** What a private field must leave as it was: learned words, saved clips, last emoji. */
        fun kept() = svc.userDictForTest().exportText() + "|" + prefs.sp.getString("clips", "") + "|" + prefs.sp.getString("emoji_recent", "")
        newField()
        fun place(w: Int) {
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST))
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        }
        place(1080)
        val looper = shadowOf(Looper.getMainLooper())
        val late = ArrayList<IntArray>()
        fun glide() = (0..r.nextInt(3, 30)).map { android.graphics.PointF(r.nextFloat() * 1080, r.nextFloat() * 700) }
        var maxLen = 0; var fields = 0; var changes = 0; var last = ""
        repeat(steps) { step ->
            val kb = svc.keyboardForTest()
            val keys = kb.layout.rows.flatMap { it.keys }
            val private = FieldGate.isSensitive(svc.testInfo) || prefs.incognito; val before = if (private) kept() else ""
            val field = ic
            if (wild && r.nextInt(8) == 0) when (r.nextInt(18)) {
                0, 1, 2, 3 -> changeSetting(prefs, r)
                4 -> svc.onGlideProgress(glide())
                5 -> svc.onGlide(glide())
                6 -> { svc.onDeleteSwipe(r.nextInt(4)); if (r.nextBoolean()) svc.onKey(keys[r.nextInt(keys.size)]); svc.onDeleteSwipe(r.nextInt(4)); svc.onDeleteSwipeEnd(r.nextBoolean()) }
                7 -> svc.toggleTranslateForTest()
                8 -> svc.showContentForTest(listOf("LANGS", "DISCLOSURE")[r.nextInt(2)])
                9 -> { root = svc.onCreateInputView(); place(listOf(1080, 2340, 720)[r.nextInt(3)]) } // turned, day / night
                10 -> { svc.onFinishInputView(false); svc.onWindowHidden(); if (r.nextBoolean()) svc.onTrimMemory(80); svc.onStartInputView(svc.testInfo, false) }
                11 -> { svc.onFinishInputView(true); svc.onFinishInput(); newField() }
                12 -> { svc.testIc = null; svc.onKey(keys[r.nextInt(keys.size)]); svc.onText("a"); svc.onDeleteRepeat(30); svc.undoForTest(); looper.idleFor(Duration.ofMillis(30)); svc.testIc = ic } // no field at all
                13 -> { svc.onPartial("אני"); svc.onFinal("אני כאן") }
                14 -> svc.translator = if (r.nextBoolean()) null else { t, _, done -> if (r.nextBoolean()) done("T:$t", null) else done(null, "הגעת למכסה") }
                15 -> { svc.onLangSwipe(); svc.onShiftTapForMonkey(keys) }
                16 -> ic.setComposingRegion(0, r.nextInt(ic.editable.length + 1))
                17 -> repeat(3) { svc.onKey(keys[r.nextInt(keys.size)]) } // faster than the strip refreshes
            } else when (r.nextInt(100)) {
                in 0..54 -> svc.onKey(keys[r.nextInt(keys.size)])
                in 55..62 -> svc.onKey(keys.first { it.code == Codes.SPACE })
                in 63..68 -> keys.firstOrNull { it.code == Codes.DELETE }?.let { svc.onKey(it) }
                69 -> svc.onDeleteRepeat(r.nextInt(1, 40))
                in 70..74 -> svc.stripForTest().filter { it.action != null }.randomOrNull(r)?.action?.invoke()
                75 -> svc.onText(listOf("😀", "👨‍👩‍👧", "צ'", "״", ".com", "🇮🇱")[r.nextInt(6)])
                76 -> svc.onCursorDrag(r.nextInt(-5, 6))
                77 -> svc.undoForTest()
                78 -> svc.showContentForTest(listOf("EMOJI", "TOOLS", "CLIP", "EDIT", "THEMES", "KEYS")[r.nextInt(6)])
                79 -> { val len = ic.editable.length; val a = r.nextInt(len + 1); val b = r.nextInt(len + 1); Selection.setSelection(ic.editable, minOf(a, b), maxOf(a, b)) }
                80 -> newField()
                81 -> svc.onFinishInputView(true)
                82 -> svc.onStartInputView(svc.testInfo, true)
                83 -> { svc.startVoiceSnapshotForTest(); repeat(r.nextInt(3)) { svc.onPartial("שלום".take(it + 2)) }; if (r.nextBoolean()) svc.onVoiceError("x"); if (r.nextBoolean()) svc.onVoiceEnd() }
                84 -> svc.onShiftLongPress()
                85 -> svc.onGlideCancel()
                86 -> svc.onEmoji("👍")
                87 -> svc.onEmojiDelete()
                88 -> svc.onEmojiSearch()
                89 -> ic.commitText(listOf("hello ", "שלום ", "12*3=", "dan@g", "a\n", "")[r.nextInt(6)], 1)
                90 -> { val len = ic.editable.length; if (len > 0) ic.editable.delete(0, r.nextInt(len + 1)) } // the app edits the text itself
                91, 92, 93 -> svc.panelForTest().takeIf { it.parent != null }?.elementsForTest()?.randomOrNull(r)?.let { el -> // the open panel
                    when (el) {
                        is PanelEl.Btn -> if (el.enabled && el.icon != "settings") { el.action(); if (r.nextInt(4) == 0) el.onLong?.invoke() }
                        is PanelEl.Clip -> when (r.nextInt(4)) { 0 -> el.onPin?.invoke(); 1 -> el.onDelete?.invoke(); else -> el.action() }
                        is PanelEl.Pad -> { el.onMove(r.nextInt(-3, 4), r.nextInt(-2, 3)); if (r.nextInt(4) == 0) el.onDouble() }
                        else -> {}
                    }
                }
                94 -> { val l = Phrases.GROUPS[r.nextInt(Phrases.GROUPS.size)].second; svc.onPhrase(l[r.nextInt(l.size)], r.nextBoolean()) }
                else -> svc.onKey(keys[r.nextInt(keys.size)])
            }
            if (wild) {
                // The app reports the cursor late, in the wrong order, or not at all.
                late += intArrayOf(Selection.getSelectionStart(ic.editable), Selection.getSelectionEnd(ic.editable), BaseInputConnection.getComposingSpanStart(ic.editable), BaseInputConnection.getComposingSpanEnd(ic.editable))
                if (r.nextInt(3) > 0) late.removeAt(r.nextInt(late.size)).let { svc.onUpdateSelection(0, 0, it[0], it[1], it[2], it[3]) }
                if (late.size > 5) late.clear()
            }
            looper.idleFor(Duration.ofMillis(r.nextLong(5, 60)))
            if (private && field === ic && (FieldGate.isSensitive(svc.testInfo) || prefs.incognito)) assertEquals("seed $seed step $step: a private field left a trace", before, kept())
            val now = ic.editable.toString(); if (now != last) changes++; last = now
            maxLen = maxOf(maxLen, now.length)
            val log = CrashLog.read(app)
            if (log.isNotEmpty()) throw AssertionError("seed $seed step $step theme $theme text='${ic.editable}':\n$log")
        }
        svc.onFinishInputView(true); svc.onDestroy()
        println("monkey seed=$seed theme=$theme${if (wild) " wild" else ""}: $steps steps, text changed $changes times, longest text $maxLen")
        assertEquals("", CrashLog.read(app))
        org.junit.Assert.assertTrue("the actions must actually edit text", changes > steps / (if (wild) 10 else 4))
    }

    private fun MyKeyboardService.onShiftTapForMonkey(keys: List<Key>) { keys.firstOrNull { it.code == Codes.SHIFT }?.let { onKey(it); onKey(it) } }

    private val he by lazy { File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) } }
    private val en by lazy { File("src/main/assets/dict/en.txt").inputStream().use { Lexicon.load(it) } }
    private val heNext by lazy { File("src/main/assets/dict/he_next.bin").inputStream().use { NextWords.load(it, he) } }

    /** Long run on demand: MONKEY_SEEDS=30 ./gradlew testDebugUnitTest --tests '*MonkeyTest.many*' */
    @Test fun many() {
        val n = System.getenv("MONKEY_SEEDS")?.toIntOrNull() ?: return
        val themes = listOf("dark", "rashi", "light", "glass", "black")
        val from = System.getenv("MONKEY_FROM")?.toIntOrNull() ?: 100
        for (seed in from until from + n) run(seed, 4000, themes[seed % themes.size], wild = seed % 2 == 0)
    }

    @Test fun randomUseDark() = run(1, 1500, "dark")
    @Test fun randomUseRashi() = run(2, 1500, "rashi")
    @Test fun randomUseLight() = run(3, 1500, "light")
    @Test fun misbehavingAppsAndChangingSettings() { for (seed in 4..5) run(seed, 1500, "dark", wild = true) }

    private companion object { /** Nothing listens here: AI requests fail at once. */ const val NOWHERE = "http://127.0.0.1:9" }
}
