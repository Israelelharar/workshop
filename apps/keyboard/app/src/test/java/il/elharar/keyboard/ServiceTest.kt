package il.elharar.keyboard

import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.time.Duration

/** Drives the real keyboard service against a real Android Editable (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
class ServiceTest {
    private lateinit var svc: MyKeyboardService
    private lateinit var ic: FakeIc
    private val app get() = RuntimeEnvironment.getApplication()

    class FakeIc(view: View) : BaseInputConnection(view, true) {
        private val e: Editable = Editable.Factory.getInstance().newEditable("")
        val actions = ArrayList<Int>()
        val images = ArrayList<android.net.Uri>()
        override fun commitContent(info: android.view.inputmethod.InputContentInfo, flags: Int, opts: android.os.Bundle?): Boolean {
            images += info.contentUri; return true
        }
        val keys = ArrayList<Int>()
        override fun getEditable(): Editable = e
        override fun performEditorAction(actionCode: Int): Boolean { actions += actionCode; return true }
        override fun sendKeyEvent(event: KeyEvent): Boolean { if (event.action == KeyEvent.ACTION_DOWN) keys += event.keyCode; return true }
        /** Like a real EditText: report the text and cursor position (BaseInputConnection reports nothing). */
        var extracted = false
        override fun getExtractedText(request: android.view.inputmethod.ExtractedTextRequest?, flags: Int): android.view.inputmethod.ExtractedText? =
            if (!extracted) null else android.view.inputmethod.ExtractedText().apply {
                text = e; startOffset = 0; selectionStart = Selection.getSelectionStart(e); selectionEnd = Selection.getSelectionEnd(e)
            }
    }

    private val heLex by lazy { File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) } }
    private val heNext by lazy { File("src/main/assets/dict/he_next.bin").inputStream().use { NextWords.load(it, heLex) } }
    private val enLex by lazy { File("src/main/assets/dict/en.txt").inputStream().use { Lexicon.load(it) } }

    @Before fun setUp() {
        app.getSharedPreferences("settings", 0).edit().clear().commit()
        File(app.filesDir, "user_words.txt").delete()
    }

    private fun start(
        inputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
        imeOptions: Int = EditorInfo.IME_FLAG_NO_ENTER_ACTION,
        prefs: (Prefs) -> Unit = {},
        mimes: Array<String>? = null,
    ) {
        prefs(Prefs(app))
        svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        svc.onCreateInputView()
        ic = FakeIc(View(app))
        Selection.setSelection(ic.editable, 0)
        svc.testIc = ic
        val info = EditorInfo().also { it.inputType = inputType; it.imeOptions = imeOptions; it.contentMimeTypes = mimes; it.packageName = "com.example.chat" }
        svc.testInfo = info
        svc.suggesterForTest().hebrew = heLex
        svc.suggesterForTest().english = enLex
        svc.suggesterForTest().hebrewNext = heNext
        svc.onStartInputView(info, false)
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60))
    private fun text() = ic.editable.toString()
    private val kb get() = svc.keyboardForTest()

    private fun key(code: Int): Key = kb.layout.rows.flatMap { it.keys }.first { it.code == code }
    private fun press(code: Int) { svc.onKey(key(code)); idle() }

    private fun type(s: String) {
        for (c in s) {
            val k = when (c) {
                ' ' -> key(Codes.SPACE)
                else -> kb.layout.rows.flatMap { it.keys }.firstOrNull { it.kind == KeyKind.CHAR && it.label == c.lowercase() }
            }
            if (k != null) svc.onKey(k) else svc.onText(c.toString())
            idle()
        }
    }

    private fun strip() = svc.stripForTest()
    private fun best() = strip().firstOrNull { it.style == BarStyle.BEST }

    /** Regression (seen on a real phone): the keyboard filled the whole screen. Measure like the IME window does. */
    @Test fun keyboardTakesOnlyItsOwnHeight() {
        prefsReset()
        val s = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        val root = s.onCreateInputView()
        val screenH = 3000
        root.layoutParams = android.view.ViewGroup.LayoutParams(-1, -2)
        root.measure(View.MeasureSpec.makeMeasureSpec(1440, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST))
        val expected = s.keyboardForTest().desiredHeight() + (44 * app.resources.displayMetrics.density).toInt()
        assertTrue("height ${root.measuredHeight} should be about $expected", kotlin.math.abs(root.measuredHeight - expected) <= 2)
        assertTrue(root.measuredHeight < screenH / 2)
    }

    @Test fun gluedWordsAreSplitAndBackspaceBringsThemBack() {
        start(); type("אנירוצה ")
        assertEquals("אני רוצה ", text())
        press(Codes.DELETE); assertEquals("אנירוצה", text())
        type(" "); assertEquals("אנירוצה ", text()) // the user meant it
    }

    @Test fun aSlipThatShowsOnlyWithTheNextWordIsFixedAndUndone() {
        start(); type("על תדאג ")
        assertEquals("אל תדאג ", text())
        press(Codes.DELETE); assertEquals("על תדאג", text())
        type(" "); assertEquals("על תדאג ", text())
    }

    @Test fun commaAndQuestionMarkEndAWordToo() {
        start(); type("דלום,")
        assertEquals("שלום,", text())
        press(Codes.DELETE); assertEquals("דלום,", text())
        start(); type("דלום?"); assertEquals("שלום?", text())
        start(); type("שלום, מה"); assertEquals("שלום, מה", text())
    }

    @Test fun addressesAndNumbersAreNeverCorrected() {
        for (t in listOf("name@gmial ", "www.gogle ", "#recieve ", "x/recieve ", "5recieve ", "https://recieve ")) {
            start(prefs = { it.lastLang = "en"; it.autoCap = false }, inputType = InputType.TYPE_CLASS_TEXT); type(t); assertEquals(t, text())
        }
        start(prefs = { it.lastLang = "en"; it.autoCap = false }, inputType = InputType.TYPE_CLASS_TEXT); type("recieve "); assertEquals("receive ", text())
        start(prefs = { it.lastLang = "he" }); type("050-1234567 "); assertEquals("050-1234567 ", text())
        start(); type("12.5.26 10:30 "); assertEquals("12.5.26 10:30 ", text())
    }

    @Test fun pickedSuggestionThenPunctuationKeepsOneSpaceAfterIt() {
        start(); type("תוד"); best()!!.action!!.invoke(); idle(); type(",")
        assertEquals("תודה, ", text()); type("אני"); assertEquals("תודה, אני", text())
    }

    private fun prefsReset() = app.getSharedPreferences("settings", 0).edit().clear().commit()

    @Test fun passwordAndEmailFieldsOpenInEnglishWithoutChangingTheDefault() {
        start(inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        assertEquals("en", kb.layout.lang)
        start(inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        assertEquals("en", kb.layout.lang)
        press(Codes.LANG) // switching here is not remembered
        svc.testInfo = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }
        svc.onStartInputView(svc.testInfo, false); idle()
        assertEquals("he", kb.layout.lang)
    }

    @Test fun rashiModeShowsLivePreviewAndSendsAsImage() {
        start(prefs = { it.themeId = "rashi" }, mimes = arrayOf("image/*"))
        assertTrue(svc.fontSendOnForTest())
        type("שלום עולם")
        val preview = strip().first { it.font != null }
        assertEquals("שלום עולם", preview.label)
        strip().first { it.label == "שלח" }.action!!.invoke(); idle()
        assertEquals(1, ic.images.size)
        assertEquals("", text()) // the picture replaced the plain text
        svc.undoForTest(); idle()
        assertEquals("שלום עולם", text())
    }

    @Test fun rashiModeKeepsSuggestionsAndAutocorrect() {
        start(prefs = { it.themeId = "rashi" }, mimes = arrayOf("image/png"))
        type("תוד")
        assertTrue(strip().any { it.label == "תודה" })
        start(prefs = { it.themeId = "rashi" }, mimes = arrayOf("image/png"))
        type("דלום ")
        assertEquals("שלום ", text())
    }

    @Test fun rashiModeFallsBackToShareWhenAppTakesNoImages() {
        start(prefs = { it.themeId = "rashi" })
        type("שלום")
        strip().first { it.label == "שלח" }.action!!.invoke(); idle()
        val started = shadowOf(app).nextStartedActivity
        val inner = if (started.action == android.content.Intent.ACTION_CHOOSER)
            started.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)!! else started
        assertEquals(android.content.Intent.ACTION_SEND, inner.action)
        assertEquals("image/png", inner.type)
        assertEquals("שלום", text()) // nothing removed when we could not send directly
    }

    @Test fun rashiModeOffInOtherThemesAndPasswords() {
        start()
        assertFalse(svc.fontSendOnForTest())
        start(prefs = { it.themeId = "rashi" }, inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        assertFalse(svc.fontSendOnForTest())
    }

    @Test @org.robolectric.annotation.Config(qualifiers = "night")
    fun nightThemeUsedInDarkMode() {
        start(prefs = { it.themeId = "light"; it.nightThemeId = "amoled_mint" })
        assertEquals("amoled_mint", kb.theme.id)
    }

    @Test @org.robolectric.annotation.Config(qualifiers = "notnight")
    fun dayThemeUsedInLightMode() {
        start(prefs = { it.themeId = "light"; it.nightThemeId = "amoled_mint" })
        assertEquals("light", kb.theme.id)
    }

    @Test fun predictsCommonNextWordFromTheStart() {
        start()
        type("מה ")
        assertEquals("קורה", best()?.label)
        best()!!.action!!.invoke(); idle()
        assertEquals("מה קורה ", text())
    }

    @Test fun bigDeletionOffersOneTapUndo() {
        start()
        type("אחת שתיים שלוש")
        svc.onDeleteRepeat(KeyboardView.WORD_DELETE_AFTER + 1); idle()
        val chip = strip().first { it.label == "שחזר מה שנמחק" }
        chip.action!!.invoke(); idle()
        assertEquals("אחת שתיים שלוש", text())
        type("x")
        assertTrue(strip().none { it.label == "שחזר מה שנמחק" })
    }

    @Test fun mostOpeningsShowTheToolbarNotATip() {
        start()
        assertTrue(strip().none { it.label.startsWith("💡") })
        assertTrue(strip().any { it.icon == "emoji" })
    }

    @Test fun translateBarTypesTheTranslationIntoTheChatAndEnterSendsIt() {
        // Like Gboard's: type in the bar, the translation goes straight into the app (end to end over HTTP).
        FakeAiServer().use { srv ->
            srv.reply = """{"choices":[{"message":{"content":"Hello world"}}]}"""
            start(prefs = { it.aiEnabled = true; it.aiProvider = AiProvider.OPENAI; it.translateDisclosureFor = AiProvider.OPENAI })
            Prefs(app).openaiBaseUrl = srv.base + "/v1"
            svc.aiForTest().testKey = "k"
            svc.toggleTranslateForTest(); idle()
            type("שלום עולם")
            assertEquals("the box holds what is typed", "שלום עולם", svc.translateBoxForTest())
            fun waitFor(cond: () -> Boolean) {
                val end = System.currentTimeMillis() + 5000
                while (!cond() && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); Thread.sleep(20) }
            }
            waitFor { text() == "Hello world" }
            assertEquals("Hello world", text())
            assertTrue(srv.body.contains("שלום עולם"))
            srv.reply = """{"choices":[{"message":{"content":"Hello world, how are you"}}]}"""
            type(" מה שלומך")
            waitFor { text() == "Hello world, how are you" }
            assertEquals("replaced, not added", "Hello world, how are you", text())
            press(Codes.ENTER)
            assertTrue("Enter reached the app", ic.keys.contains(KeyEvent.KEYCODE_ENTER) || ic.actions.isNotEmpty())
            assertEquals("", svc.translateBoxForTest())
            assertEquals("Hello world, how are you", text())
        }
    }

    private fun niqqudRun(reply: String) {
        FakeAiServer().use { srv ->
            srv.reply = """{"candidates":[{"content":{"parts":[{"text":"$reply"}]}}]}"""
            start(prefs = { it.aiEnabled = true; it.aiProvider = AiProvider.GEMINI })
            svc.aiForTest().testKey = "k"; svc.aiForTest().geminiBase = srv.base
            type("שלום עולם")
            svc.openToolsForTest()
            tapPanel("ניקוד")
            strip().first { it.label == "אוטומטי" }.action!!.invoke(); idle()
            val end = System.currentTimeMillis() + 5000
            while (panelEls().none { it is PanelEl.Btn && it.label == "החל על הטקסט" } && System.currentTimeMillis() < end) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); Thread.sleep(10)
            }
            assertTrue(srv.body.contains("niqqud"))
        }
    }

    @Test fun automaticNiqqudPreviewsThenReplacesTheText() {
        niqqudRun("שָׁלוֹם עוֹלָם")
        assertTrue(panelEls().none { it is PanelEl.Body && it.text.startsWith("⚠") })
        tapPanel("החל על הטקסט")
        assertEquals("שָׁלוֹם עוֹלָם", text())
        svc.undoForTest(); idle()
        assertEquals("שלום עולם", text())
    }

    @Test fun automaticNiqqudWarnsIfTheModelChangedLetters() {
        niqqudRun("שָׁלוֹם עוֹלָמוֹת")
        assertTrue(panelEls().any { it is PanelEl.Body && it.text.startsWith("⚠") })
        assertEquals("nothing changes before apply", "שלום עולם", text())
    }

    @Test fun aiActionEndToEnd() {
        FakeAiServer().use { srv ->
            srv.reply = """{"candidates":[{"content":{"parts":[{"text":"שלום עולם"}]}}]}"""
            start(prefs = { it.aiEnabled = true; it.aiProvider = AiProvider.GEMINI })
            svc.aiForTest().testKey = "k"; svc.aiForTest().geminiBase = srv.base
            type("שלם עולם")
            svc.openToolsForTest()
            tapPanel("תקן שגיאות")
            val end = System.currentTimeMillis() + 5000
            while (panelEls().none { it is PanelEl.Btn && it.label == "החל על הטקסט" } && System.currentTimeMillis() < end) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); Thread.sleep(20)
            }
            assertTrue(panelEls().any { it is PanelEl.Body && it.text == "שלום עולם" }) // preview first
            assertEquals("שלם עולם", text())                                          // nothing changed yet
            assertTrue(srv.body.contains("שלם עולם"))
            tapPanel("החל על הטקסט")
            assertEquals("שלום עולם", text())
        }
    }

    /** Starts [label] from the tools panel with an AI that answers [reply] and waits for the preview, or returns before it if [wait] is false. */
    private fun aiRun(srv: FakeAiServer, label: String, reply: String, wait: Boolean = true) {
        srv.reply = JSONObject("""{"candidates":[{"content":{"parts":[{}]}}]}""").also { it.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).put("text", reply) }.toString()
        svc.aiForTest().testKey = "k"; svc.aiForTest().geminiBase = srv.base
        svc.openToolsForTest(); tapPanel(label)
        val n = srv.requests; val end = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < end && if (wait) panelEls().none { it is PanelEl.Btn && it.label == "העתק" } else srv.requests == n) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); Thread.sleep(10) }
    }
    private val aiOn: (Prefs) -> Unit = { it.aiEnabled = true; it.aiProvider = AiProvider.GEMINI }

    @Test fun aFixedSelectionKeepsTheSpacesAroundIt() {
        FakeAiServer().use { srv ->
            start(prefs = aiOn); ic.commitText("אני שלם עולם טוב", 1)
            ic.setSelection(3, 8) // a drag often takes the spaces along
            assertEquals(" שלם ", ic.getSelectedText(0).toString())
            aiRun(srv, "תקן שגיאות", "שלום"); tapPanel("החל על הטקסט")
            assertEquals("אני שלום עולם טוב", text())
        }
    }

    @Test fun anAnswerForTheLastChatIsNotShownInTheNextOne() {
        FakeAiServer().use { srv ->
            srv.delayMs = 400
            start(prefs = aiOn); type("סוד קטן")
            aiRun(srv, "תקן שגיאות", "הסוד שלי", wait = false)
            svc.onFinishInputView(true); svc.onFinishInput(); ic.editable.clear(); svc.onStartInput(svc.testInfo, false); svc.onStartInputView(svc.testInfo, false); idle()
            repeat(80) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); Thread.sleep(10) }
            svc.openToolsForTest(); idle()
            assertTrue(srv.requests == 1 && panelEls().none { it is PanelEl.Body && it.text.contains("הסוד") })
        }
    }

    @Test fun followsTheLanguageTheAppAsksFor() {
        start()
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT; it.hintLocales = android.os.LocaleList.forLanguageTags("en-US") }
        svc.testInfo = info; svc.onStartInputView(info, false); idle()
        assertEquals("en", kb.layout.lang)
        val plain = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }
        svc.testInfo = plain; svc.onStartInputView(plain, false); idle()
        assertEquals("he", kb.layout.lang) // the remembered language is unchanged
    }

    @Test fun learnedWordsAreSavedWhileTyping() {
        start()
        val f = File(app.filesDir, "user_words.txt"); f.delete()
        repeat(16) { type("מילה ") }
        val end = System.currentTimeMillis() + 3000
        while (!f.isFile && System.currentTimeMillis() < end) Thread.sleep(20)
        assertTrue(f.isFile && f.readText().contains("מילה"))
    }

    @Test fun typesHebrew() {
        start()
        type("שלום עולם")
        assertEquals("שלום עולם", text())
    }

    @Test fun showsAndPicksSuggestion() {
        start()
        type("תוד")
        assertEquals("תודה", best()?.label)
        best()!!.action!!.invoke(); idle()
        assertEquals("תודה ", text())
        // Punctuation right after a picked word pulls the space in: "תודה. "
        type(".")
        assertEquals("תודה. ", text())
    }

    @Test fun autocorrectOnSpaceAndBackspaceReverts() {
        start()
        type("דלום")
        assertEquals("שלום", best()?.label)
        type(" ")
        assertEquals("שלום ", text())
        press(Codes.DELETE)
        assertEquals("דלום", text())
        // After reverting, the same word is left alone - and it is now the user's word, trusted at once.
        type(" ")
        assertEquals("דלום ", text())
        assertTrue(svc.suggesterForTest().isKnown("דלום", "he"))
    }

    @Test fun undoingACorrectionMadeByACommaTeachesTheWord() {
        start(); type("דלום,"); assertEquals("שלום,", text())
        press(Codes.DELETE); assertEquals("דלום,", text())
        assertTrue(svc.suggesterForTest().isKnown("דלום", "he"))
        press(Codes.DELETE); type(" ") // without the comma it is still the user's word
        assertEquals("דלום ", text())
    }

    @Test fun autocorrectWorksWhenSpaceComesBeforeTheStripRefreshed() {
        // Fast two-thumb typing: the space can arrive before the (debounced) strip refresh ran for the last letter.
        start()
        for (c in "דלום") svc.onKey(kb.layout.rows.flatMap { it.keys }.first { it.kind == KeyKind.CHAR && it.label == c.toString() })
        svc.onKey(key(Codes.SPACE)) // no idle in between
        idle()
        assertEquals("שלום ", text())
        press(Codes.DELETE)
        assertEquals("דלום", text())
    }

    private fun measuredKeyboard(): KeyboardView {
        kb.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        kb.layout(0, 0, kb.measuredWidth, kb.measuredHeight)
        kb.keyWidthPx()
        return kb
    }
    private var touchT = 10_000L
    private fun touch(action: Int, x: Float, y: Float) {
        touchT += 40
        kb.onTouchEvent(android.view.MotionEvent.obtain(10_000L, touchT, action, x, y, 0))
    }

    @Test fun slideLeftFromDeleteDeletesWholeWordsAtOnce() {
        start(); ic.extracted = true
        type("שלום מה נשמע")
        val k = measuredKeyboard()
        val del = k.keys.first { it.key.code == Codes.DELETE }.rect
        val kw = k.keyWidthPx(); val dp = app.resources.displayMetrics.density
        touch(android.view.MotionEvent.ACTION_DOWN, del.centerX(), del.centerY())
        assertEquals("שלום מה נשמ", text()) // a tap deletes at once, as always
        touch(android.view.MotionEvent.ACTION_MOVE, del.centerX() - (KeyboardView.DELETE_SWIPE_DP * dp + kw * KeyboardView.DELETE_SWIPE_STEP + 4), del.centerY())
        // Two words are highlighted in the app, nothing is gone yet.
        assertEquals("שלום מה נשמ", text())
        assertEquals("שלום ".length, Selection.getSelectionStart(ic.editable))
        assertEquals("שלום מה נשמ".length, Selection.getSelectionEnd(ic.editable))
        touch(android.view.MotionEvent.ACTION_UP, del.centerX() - (KeyboardView.DELETE_SWIPE_DP * dp + kw * KeyboardView.DELETE_SWIPE_STEP + 4), del.centerY())
        idle()
        assertEquals("שלום ", text())
        svc.undoForTest(); idle()
        assertEquals("שלום מה נשמע", text()) // one undo brings all of it back
    }

    @Test fun slidingBackToDeleteKeepsEverything() {
        start(); ic.extracted = true
        type("שלום מה")
        val k = measuredKeyboard()
        val del = k.keys.first { it.key.code == Codes.DELETE }.rect
        touch(android.view.MotionEvent.ACTION_DOWN, del.centerX(), del.centerY())
        touch(android.view.MotionEvent.ACTION_MOVE, del.centerX() - k.keyWidthPx(), del.centerY())
        touch(android.view.MotionEvent.ACTION_MOVE, del.centerX() - 2, del.centerY()) // changed my mind
        touch(android.view.MotionEvent.ACTION_UP, del.centerX() - 2, del.centerY())
        idle()
        assertEquals("שלום מה", text())
        assertEquals(text().length, Selection.getSelectionStart(ic.editable))
        assertEquals(text().length, Selection.getSelectionEnd(ic.editable))
        svc.undoForTest(); idle()
        assertEquals("nothing left to undo from the slide", "שלום מה", text())
    }

    @Test fun slideFromDeleteWorksWithoutCursorPositionToo() {
        // Some apps don't report where the cursor is: no highlight, but the words are still deleted - relative to it.
        start()
        type("אחת שתיים שלוש")
        val k = measuredKeyboard()
        val del = k.keys.first { it.key.code == Codes.DELETE }.rect
        touch(android.view.MotionEvent.ACTION_DOWN, del.centerX(), del.centerY())
        touch(android.view.MotionEvent.ACTION_MOVE, del.centerX() - k.keyWidthPx() * 0.5f, del.centerY())
        touch(android.view.MotionEvent.ACTION_UP, del.centerX() - k.keyWidthPx() * 0.5f, del.centerY())
        idle()
        assertEquals("אחת שתיים ", text())
    }

    @Test fun autocorrectCanBeTurnedOff() {
        start(prefs = { it.autocorrect = false })
        type("דלום ")
        assertEquals("דלום ", text())
    }

    @Test fun learnsWordsAndPredictsNext() {
        start()
        type("מקלדתי מדהימה ")
        assertTrue(svc.userDictForTest().contains("מקלדתי"))
        type("מקלדתי ")
        assertEquals("מדהימה", best()?.label)
    }

    @Test fun sensitiveFieldLearnsNothingAndShowsNoSuggestions() {
        start(inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        type("סודיסוד")
        assertTrue(strip().none { it.style == BarStyle.BEST })
        type(" ")
        assertFalse(svc.userDictForTest().contains("סודיסוד"))
        press(Codes.DELETE); press(Codes.DELETE)
        svc.undoForTest(); idle()
        assertEquals("סודיסו", text()) // no undo in sensitive fields
        svc.openToolsForTest()
        assertTrue(panelEls().any { it is PanelEl.Body && it.text.contains("כבויים") })
        assertTrue(panelEls().none { it is PanelEl.Btn })
    }

    @Test fun deleteRemovesWholeEmojiAndSelection() {
        start()
        ic.commitText("hi 👍🏽", 1)
        press(Codes.DELETE)
        assertEquals("hi ", text())
        ic.commitText("abc", 1)
        ic.setSelection(1, 4) // "i a"
        press(Codes.DELETE)
        assertEquals("hbc", text())
    }

    @Test fun undoRestoresDeletedText() {
        start()
        type("שלום")
        press(Codes.DELETE); press(Codes.DELETE)
        assertEquals("של", text())
        svc.undoForTest(); idle()
        assertEquals("שלום", text())
    }

    @Test fun doubleSpaceMakesPeriodAndEnglishAutoCaps() {
        start()
        press(Codes.LANG)
        assertEquals("en", kb.layout.lang)
        assertEquals(1, kb.shiftState) // sentence start
        type("hi")
        assertEquals("Hi", text())
        type("  ")
        assertEquals("Hi. ", text())
        assertEquals(1, kb.shiftState)
    }

    @Test fun shiftDoubleTapLocks() {
        start(inputType = InputType.TYPE_CLASS_TEXT)
        press(Codes.LANG)
        press(Codes.SHIFT); press(Codes.SHIFT)
        assertEquals(2, kb.shiftState)
        type("ok")
        assertEquals("OK", text())
    }

    @Test fun enterRunsEditorActionOrNewline() {
        start(imeOptions = EditorInfo.IME_ACTION_SEND)
        assertEquals("send", kb.enterIcon)
        type("היי")
        press(Codes.ENTER)
        assertEquals(listOf(EditorInfo.IME_ACTION_SEND), ic.actions)

        start(inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        type("א")
        press(Codes.ENTER)
        assertEquals(listOf(KeyEvent.KEYCODE_ENTER), ic.keys) // a real Enter key, so "Enter is send" works
    }

    @Test fun numberFieldGetsNumpad() {
        start(inputType = InputType.TYPE_CLASS_NUMBER)
        assertEquals("num", kb.layout.id)
        start(inputType = InputType.TYPE_CLASS_PHONE)
        assertEquals("phone", kb.layout.id)
    }

    @Test fun shortcutExpands() {
        start(prefs = { it.saveShortcuts(mapOf("כת" to "רחוב הרצל 1")) })
        type("כת ")
        assertEquals("רחוב הרצל 1 ", text())
    }

    /** Asked for from a phone: from the signs the globe goes to the Hebrew letters, and then back and forth. */
    @Test fun fromTheSignsTheGlobeGoesToHebrewAndThenBackAndForth() {
        start()
        fun ids(n: Int) = (1..n).map { press(Codes.LANG); kb.layout.id }
        val he = kb.layout.id; val en = ids(1).single(); assertNotEquals(he, en); press(Codes.LANG)
        for (from in listOf(he, en)) for (more in listOf(false, true)) {
            if (kb.layout.id != from) press(Codes.LANG)
            press(Codes.SYMBOLS); if (more) press(Codes.MORE_SYMBOLS)
            assertEquals("from $from", listOf(he, en, he, en), ids(4))
        }
        assertEquals("nothing is written", "", ic.editable.toString())
    }

    /** Asked for from a phone: a comma from the page of signs and a space, and the letters are back. */
    @Test fun aSpaceAfterASignGoesBackToTheLetters() {
        for (l in listOf("he", "en")) for (more in listOf(false, true)) {
            start(prefs = { it.lastLang = l; it.autoCap = false }); val letters = kb.layout.id; assertEquals(l, kb.layout.lang)
            press(Codes.SYMBOLS); if (more) press(Codes.MORE_SYMBOLS); val signs = kb.layout.id
            press(Codes.SPACE); assertEquals("a space before the sign stays", signs, kb.layout.id)
            val sign = if (more) "★" else ","
            type(sign); assertEquals("more signs can follow", signs, kb.layout.id)
            press(Codes.SPACE); assertEquals("$l more=$more", letters, kb.layout.id); assertEquals(" $sign ", text())
            press(Codes.SYMBOLS); press(Codes.SPACE); assertEquals("every opening begins anew", "sym1", kb.layout.id)
        }
    }

    /** After a picked word the keyboard writes the space behind the comma itself: words follow there too. */
    @Test fun theSpaceTheKeyboardWritesItselfGoesBackToTheLettersToo() {
        start(); type("תוד"); best()!!.action!!.invoke(); idle(); press(Codes.SYMBOLS); type(",")
        assertEquals("תודה, ", text()); assertEquals("he", kb.layout.id)
    }

    @Test fun aSpaceStaysInNumberFields() {
        start(inputType = android.text.InputType.TYPE_CLASS_PHONE)
        val id = kb.layout.id; type("5"); press(Codes.SPACE); assertEquals(id, kb.layout.id)
    }

    @Test fun symbolsPagesAndBack() {
        start()
        press(Codes.SYMBOLS); assertEquals("sym1", kb.layout.id)
        press(Codes.MORE_SYMBOLS); assertEquals("sym2", kb.layout.id)
        press(Codes.ALPHA); assertEquals("he", kb.layout.id)
    }

    @Test fun lateVoiceResultIsDroppedIfFieldChanged() {
        start()
        type("שלום")
        svc.startVoiceSnapshotForTest()
        type("!")
        svc.onFinal("עולם"); idle()
        assertEquals("שלום!", text())
        svc.startVoiceSnapshotForTest()
        svc.onFinal("עולם"); idle()
        assertEquals("שלום! עולם", text())
    }

    @Test fun aiResultAppliesOnlyIfFieldUnchangedAndCanBeUndone() {
        start()
        type("שלם")
        svc.injectAiResultForTest(AiAction.FIX, "שלום")
        type("x")
        tapPanel("החל על הטקסט")
        assertEquals("שלםx", text()) // changed meanwhile -> not applied
        svc.injectAiResultForTest(AiAction.FIX, "שלום")
        tapPanel("החל על הטקסט")
        assertEquals("שלום", text())
        svc.undoForTest(); idle()
        assertEquals("שלםx", text())
    }

    @Test fun aiIsOffByDefaultAndNothingIsSent() {
        start()
        val prefs = Prefs(app)
        val client = AiClient(prefs, SecureStore(app))
        assertFalse(client.isReady())
        var err: String? = null; var res: String? = "unset"
        client.run("s", "u", { true }) { r, e -> res = r; err = e }
        assertNull(res); assertEquals("בינה מלאכותית כבויה", err)
        // Toolbar has no live-translate button while AI is off.
        assertTrue(strip().none { it.icon == "translate" })
    }

    @Test fun touchBetweenKeysPicksTheOneThatMakesAWord() {
        start()
        type("תוד")
        fun g(l: String) = KeyGeom(key(l[0].code), android.graphics.RectF(), 0f, 0f, 0)
        // Finger slightly closer to ץ, but only ה continues a word.
        assertEquals("ה", svc.resolveTouch(listOf(g("ץ") to 0.40f, g("ה") to 0.55f)).key.label)
        // Clearly on a key: that key wins even if the neighbor would make a more common word.
        start(); type("של")
        assertEquals("ו", svc.resolveTouch(listOf(g("ו") to 0.05f, g("ט") to 0.95f)).key.label)
    }

    @Test fun calculatorChip() {
        start()
        svc.onText("12*3="); idle()
        val chip = best()!!
        assertEquals("= 36", chip.label)
        chip.action!!.invoke(); idle()
        assertEquals("12*3=36", text())
    }

    @Test fun emailDomainChip() {
        start(inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        assertEquals("en", kb.layout.lang) // opens in English by itself
        type("dan"); svc.onText("@"); idle(); type("g")
        strip().first { it.label == "@gmail.com" }.action!!.invoke(); idle()
        assertEquals("dan@gmail.com", text())
    }

    @Test fun emojiChipAfterWord() {
        start()
        type("פיצה")
        strip().first { it.label == "🍕" }.action!!.invoke(); idle()
        assertEquals("פיצה 🍕", text())
    }

    @Test fun recentlyCopiedTextChip() {
        start()
        val cm = app.getSystemService(android.content.ClipboardManager::class.java)
        cm.setPrimaryClip(android.content.ClipData.newPlainText("t", "הכתובת שלי"))
        type("x"); press(Codes.DELETE)
        val chip = strip().first { it.label.startsWith("הדבק:") }
        chip.action!!.invoke(); idle()
        assertEquals("הכתובת שלי", text())
        assertTrue(strip().none { it.label.startsWith("הדבק:") }) // offered once
    }

    @Test fun noClipChipInPasswordField() {
        start(inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        app.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("t", "secret"))
        type("x"); press(Codes.DELETE)
        assertTrue(strip().none { it.label.startsWith("הדבק:") })
    }

    @Test fun privateModeLearnsNothing() {
        start(prefs = { it.incognito = true })
        type("סודסוד ")
        assertFalse(svc.userDictForTest().contains("סודסוד"))
    }

    @Test fun niqqudBarAddsMarks() {
        start()
        type("ב")
        svc.openToolsForTest()
        tapPanel("ניקוד")
        strip().first { it.label == "א\u05B7" }.action!!.invoke(); idle()
        assertEquals("בַ", text())
    }

    @Test fun brokenAppFieldNeverCrashesTheKeyboard() {
        start()
        CrashLog.clear(app)
        svc.testIc = object : BaseInputConnection(View(app), true) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean = throw IllegalStateException("app bug")
        }
        type("א") // must not throw
        assertTrue(CrashLog.read(app).contains("error in key"))
        assertTrue(CrashLog.read(app).contains("IllegalStateException"))
        assertFalse(CrashLog.read(app).contains("א"))
    }

    @Test fun backupRoundTripAndLiveReload() {
        start()
        type("מקלדתון ")
        svc.onFinishInputView(true); shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(200)
        val prefs = Prefs(app)
        prefs.saveShortcuts(mapOf("כת" to "הרצל 1"))
        val backup = Backup.export(app, prefs)
        assertTrue(backup.startsWith(Backup.HEADER))
        // wipe, as after a reinstall
        UserDictionary(Backup.dictFile(app)).clear(); Backup.dictChanged(prefs); idle()
        prefs.saveShortcuts(emptyMap())
        assertFalse(svc.userDictForTest().contains("מקלדתון")) // running keyboard reloaded
        val r = Backup.import(app, prefs, backup)!!
        assertEquals(1, r.second)
        idle()
        assertTrue(svc.userDictForTest().contains("מקלדתון"))
        assertEquals("הרצל 1", prefs.shortcuts()["כת"])
        assertNull(Backup.import(app, prefs, "random text"))
    }

    @Test fun tipShownOnFirstUsesAndHiddenWhenTyping() {
        start(prefs = { it.tipsShown = 2 }) // the third opening shows a tip
        assertTrue(strip().any { it.label.startsWith("💡") })
        assertTrue(strip().any { it.icon == "grid" }) // the toolbar stays one tap away
        type("א")
        type("\u0000".take(0))
        press(Codes.DELETE)
        assertTrue(strip().none { it.label.startsWith("💡") })
    }

    @Test fun hebrewDate() {
        assertEquals("א׳", HebrewDate.gematria(1)); assertEquals("ט״ו", HebrewDate.gematria(15)); assertEquals("ט״ז", HebrewDate.gematria(16))
        assertEquals("כ״ו", HebrewDate.gematria(26)); assertEquals("תשפ״ז", HebrewDate.gematria(787)); assertEquals("י׳", HebrewDate.gematria(10))
        // Rosh Hashana 5787 = 12 Sep 2026
        val c = java.util.Calendar.getInstance(); c.set(2026, 8, 12, 12, 0)
        assertEquals("א׳ בתשרי תשפ״ז", HebrewDate.of(c.timeInMillis))
        c.set(2027, 2, 15, 12, 0) // 15 Mar 2027 is in Adar II 5787 (a leap year)
        assertTrue(HebrewDate.of(c.timeInMillis).contains("אדר ב׳"))
    }

    @Test fun shiftCyclesCaseOfSelection() {
        start(inputType = InputType.TYPE_CLASS_TEXT)
        press(Codes.LANG)
        ic.commitText("say hello world", 1)
        ic.setSelection(4, 15)
        press(Codes.SHIFT); assertEquals("say Hello World", text())
        press(Codes.SHIFT); assertEquals("say HELLO WORLD", text())
        press(Codes.SHIFT); assertEquals("say hello world", text())
        assertEquals("hello world", ic.getSelectedText(0).toString())
    }

    @Test fun emptyOrBlockedAiRepliesNeverInsertNull() {
        try { AiClient.parseOpenAi("""{"choices":[{"message":{"content":null}}]}"""); org.junit.Assert.fail() } catch (e: AiClient.EmptyReply) { assertFalse(e.blocked) }
        try { AiClient.parseGemini("""{"candidates":[{"finishReason":"SAFETY"}]}"""); org.junit.Assert.fail() } catch (e: AiClient.EmptyReply) { assertTrue(e.blocked) }
    }

    @Test fun longRashiTextMakesABoundedImage() {
        val b = TextImage.bitmap(app, "שלום עולם ".repeat(2000), Themes.ALL.first { it.id == "rashi" })
        assertTrue("${b.width}x${b.height}", b.height < 8000)
    }

    @Test @org.robolectric.annotation.Config(sdk = [30])
    fun copiedPasswordIsNeverOfferedOnOlderAndroid() {
        start()
        val desc = android.content.ClipDescription("pw", arrayOf("text/plain"))
        desc.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        app.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData(desc, android.content.ClipData.Item("hunter2")))
        type("x"); press(Codes.DELETE)
        assertTrue(strip().none { it.label.startsWith("הדבק:") })
    }

    @Test fun parsesProviderResponses() {
        val g = """{"candidates":[{"content":{"parts":[{"text":"שלום "},{"text":"עולם"}]}}]}"""
        assertEquals("שלום עולם", AiClient.parseGemini(g))
        val o = """{"choices":[{"message":{"role":"assistant","content":"Hello"}}]}"""
        assertEquals("Hello", AiClient.parseOpenAi(o))
    }

    @Test fun keyHeldDeleteRemovesWholeWords() {
        start()
        type("אחת שתיים שלוש")
        svc.onDeleteRepeat(KeyboardView.WORD_DELETE_AFTER + 1); idle()
        assertEquals("אחת שתיים ", text())
        svc.undoForTest(); idle()
        assertEquals("אחת שתיים שלוש", text())
    }

    @Test fun cursorDragSendsArrowKeys() {
        start()
        svc.onCursorDrag(3); svc.onCursorDrag(-1)
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT), ic.keys)
    }

    @Suppress("UNCHECKED_CAST")
    private fun panelEls(): List<PanelEl> =
        PanelView::class.java.getDeclaredField("els").apply { isAccessible = true }.get(svc.panelForTest()) as List<PanelEl>

    private fun tapPanel(label: String) {
        val els = panelEls()
        (els.first { it is PanelEl.Btn && it.label == label } as PanelEl.Btn).action()
        idle()
    }
}

/** Real touch events on the real key view (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(qualifiers = "w412dp-h915dp-xxhdpi")
class TouchTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val out = ArrayList<String>()
    private var shift = 0

    private fun view(layout: Layout): KeyboardView {
        val kb = KeyboardView(app, null)
        kb.layout = layout
        kb.listener = object : KeyboardListener {
            override fun onPress(key: Key) {}
            override fun onKey(key: Key) {
                when (key.code) {
                    Codes.SHIFT -> { shift = if (shift == 0) 1 else 0; kb.shiftState = shift }
                    else -> { out += if (shift > 0) key.label.uppercase() else key.label; if (shift == 1 && !kb.isShiftHeld) { shift = 0; kb.shiftState = 0 } }
                }
            }
            override fun onText(text: String) { out += text }
            override fun onDeleteRepeat(count: Int) {}
            override fun onCursorDrag(steps: Int) { out += "drag$steps" }
            override fun onShiftLongPress() {}
            override fun onShiftChordRelease() { shift = 0; kb.shiftState = 0 }
            override fun onLangLongPress() {}
            override fun onGlide(points: List<android.graphics.PointF>) { out += "glide" }
            override fun onLangSwipe() { out += "lang" }
        }
        kb.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        kb.layout(0, 0, kb.measuredWidth, kb.measuredHeight)
        kb.keyWidthPx()
        return kb
    }

    private fun center(kb: KeyboardView, label: String) = kb.keys.first { it.key.label == label }.rect.let { it.centerX() to it.centerY() }
    private var t = 1000L
    private fun ev(kb: KeyboardView, action: Int, vararg pts: Pair<Float, Float>, index: Int = 0, ids: IntArray? = null) {
        t += 30
        val props = Array(pts.size) { i -> android.view.MotionEvent.PointerProperties().apply { id = ids?.get(i) ?: i; toolType = android.view.MotionEvent.TOOL_TYPE_FINGER } }
        val coords = Array(pts.size) { i -> android.view.MotionEvent.PointerCoords().apply { x = pts[i].first; y = pts[i].second; pressure = 1f; size = 1f } }
        val a = if (action == android.view.MotionEvent.ACTION_POINTER_DOWN || action == android.view.MotionEvent.ACTION_POINTER_UP) action or (index shl android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT) else action
        kb.onTouchEvent(android.view.MotionEvent.obtain(1000, t, a, pts.size, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0))
    }
    private fun tap(kb: KeyboardView, label: String) { val p = center(kb, label); ev(kb, android.view.MotionEvent.ACTION_DOWN, p); ev(kb, android.view.MotionEvent.ACTION_UP, p) }

    @Test fun tapsTypeLetters() {
        val kb = view(Layouts.hebrew(true))
        tap(kb, "ש"); tap(kb, "ל"); tap(kb, "ו"); tap(kb, "ם")
        assertEquals(listOf("ש", "ל", "ו", "ם"), out)
    }

    @Test fun sloppySpaceTapNearLanguageKeyStillTypesSpace() {
        // E2E typing found sloppy space taps landing on 🌐 and switching the language mid-sentence (27% words right).
        val kb = view(Layouts.hebrew(true))
        val space = kb.keys.first { it.key.code == Codes.SPACE }
        val lang = kb.keys.first { it.key.code == '/'.code } // its neighbor now; 🌐 moved one key away
        val unit = kb.keyWidthPx()
        val y = space.rect.centerY()
        val border = (lang.rect.right + space.rect.left) / 2
        val nearSpace = border - 0.25f * unit
        assertTrue("the tap is drawn on the neighbor", nearSpace < lang.rect.right && nearSpace > lang.rect.left)
        assertEquals(Codes.SPACE, kb.keyAt(nearSpace, y)?.key?.code)
        assertEquals('/'.code, kb.keyAt(lang.rect.centerX(), y)?.key?.code) // a deliberate tap still works
        ev(kb, android.view.MotionEvent.ACTION_DOWN, nearSpace to y); ev(kb, android.view.MotionEvent.ACTION_UP, nearSpace to y)
        assertEquals(listOf(space.key.label), out)
    }

    @Test fun rolloverKeepsOrderWithOverlappingFingers() {
        val kb = view(Layouts.hebrew(true))
        val a = center(kb, "ש"); val b = center(kb, "ל")
        ev(kb, android.view.MotionEvent.ACTION_DOWN, a)
        ev(kb, android.view.MotionEvent.ACTION_POINTER_DOWN, a, b, index = 1) // second thumb lands before first lifts
        ev(kb, android.view.MotionEvent.ACTION_POINTER_UP, a, b, index = 0)
        ev(kb, android.view.MotionEvent.ACTION_UP, b, ids = intArrayOf(1))
        assertEquals(listOf("ש", "ל"), out)
    }

    @Test fun holdingShiftWhileTypingGivesCapital() {
        val kb = view(Layouts.english(false))
        val s = kb.keys.first { it.key.code == Codes.SHIFT }.rect.let { it.centerX() to it.centerY() }
        val h = center(kb, "h")
        ev(kb, android.view.MotionEvent.ACTION_DOWN, s)
        ev(kb, android.view.MotionEvent.ACTION_POINTER_DOWN, s, h, index = 1)
        ev(kb, android.view.MotionEvent.ACTION_POINTER_UP, s, h, index = 1)
        ev(kb, android.view.MotionEvent.ACTION_UP, s)
        tap(kb, "i")
        assertEquals(listOf("H", "i"), out)
    }

    @Test fun holdingShiftForAWhileWhileTypingIsNotCapsLock() {
        val kb = view(Layouts.english(false))
        val sft = kb.keys.first { it.key.code == Codes.SHIFT }.rect.let { it.centerX() to it.centerY() }
        val h = center(kb, "h")
        ev(kb, android.view.MotionEvent.ACTION_DOWN, sft)
        ev(kb, android.view.MotionEvent.ACTION_POINTER_DOWN, sft, h, index = 1)
        ev(kb, android.view.MotionEvent.ACTION_POINTER_UP, sft, h, index = 1)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))   // shift still held well past the long-press time
        ev(kb, android.view.MotionEvent.ACTION_UP, sft)
        tap(kb, "i")
        assertEquals(listOf("H", "i"), out)
    }

    @Test fun sloppySpaceTapTypesSpaceEvenWithLanguageSwipe() {
        val kb = view(Layouts.hebrew(true)); kb.spaceSwipeLang = true
        val sp = kb.keys.first { it.key.code == Codes.SPACE }.rect
        ev(kb, android.view.MotionEvent.ACTION_DOWN, sp.centerX() to sp.centerY())
        ev(kb, android.view.MotionEvent.ACTION_MOVE, sp.centerX() + 90 to sp.centerY())   // past the drag threshold, short of a swipe
        ev(kb, android.view.MotionEvent.ACTION_UP, sp.centerX() + 90 to sp.centerY())
        assertEquals(listOf("עברית"), out)
    }

    @Test fun popupOnAVeryNarrowScreenDoesNotCrash() {
        val ov = PreviewOverlay(app)
        ov.measure(View.MeasureSpec.makeMeasureSpec(940, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
        ov.layout(0, 0, 940, 900)
        ov.showPopup(android.graphics.RectF(400f, 500f, 515f, 650f), listOf("a", "à", "á", "â", "ä", "ã", "å", "æ"), Themes.ALL[0], android.graphics.Typeface.DEFAULT)
        ov.showPreview(android.graphics.RectF(0f, 500f, 1200f, 650f), "x", Themes.ALL[0], android.graphics.Typeface.DEFAULT)
    }

    @Test fun spaceDragMovesCursorOrSwitchesLanguage() {
        val kb = view(Layouts.hebrew(true))
        val sp = kb.keys.first { it.key.code == Codes.SPACE }.rect
        ev(kb, android.view.MotionEvent.ACTION_DOWN, sp.centerX() to sp.centerY())
        ev(kb, android.view.MotionEvent.ACTION_MOVE, sp.centerX() + 200 to sp.centerY())
        ev(kb, android.view.MotionEvent.ACTION_UP, sp.centerX() + 200 to sp.centerY())
        assertTrue(out.any { it.startsWith("drag") }); assertTrue(out.none { it == " " || it == "עברית" })
        out.clear(); kb.spaceSwipeLang = true
        ev(kb, android.view.MotionEvent.ACTION_DOWN, sp.centerX() to sp.centerY())
        ev(kb, android.view.MotionEvent.ACTION_MOVE, sp.centerX() + 250 to sp.centerY())
        ev(kb, android.view.MotionEvent.ACTION_UP, sp.centerX() + 250 to sp.centerY())
        assertEquals(listOf("lang"), out)
    }

    @Test fun sloppySpaceTapStillTypesSpace() {
        val kb = view(Layouts.hebrew(true))
        val sp = kb.keys.first { it.key.code == Codes.SPACE }.rect
        ev(kb, android.view.MotionEvent.ACTION_DOWN, sp.centerX() to sp.centerY())
        ev(kb, android.view.MotionEvent.ACTION_MOVE, sp.centerX() + 50 to sp.centerY() + 20) // ~6dp slide
        ev(kb, android.view.MotionEvent.ACTION_UP, sp.centerX() + 50 to sp.centerY() + 20)
        assertEquals(listOf("עברית"), out) // the space key fired (its label is what this test listener records)
    }

    @Test fun slightlySlidingTapIsNotAGlide() {
        val kb = view(Layouts.hebrew(true))
        val r = kb.keys.first { it.key.label == "ל" }.rect
        ev(kb, android.view.MotionEvent.ACTION_DOWN, r.centerX() to r.centerY())
        ev(kb, android.view.MotionEvent.ACTION_MOVE, r.centerX() + r.width() * 0.4f to r.centerY())
        ev(kb, android.view.MotionEvent.ACTION_UP, r.centerX() + r.width() * 0.4f to r.centerY())
        assertEquals(listOf("ל"), out)
    }

    private fun a11yOn() {
        val am = app.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
        shadowOf(am).setTouchExplorationEnabled(true)
    }
    private fun hover(kb: KeyboardView, action: Int, p: Pair<Float, Float>, time: Long = 0) =
        kb.onHoverEvent(android.view.MotionEvent.obtain(0, time, action, p.first, p.second, 0))
    private fun idleA11y() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150))

    @Test fun screenReaderLiftToType() {
        a11yOn()
        val kb = view(Layouts.hebrew(true))
        val a = center(kb, "ש"); val b = center(kb, "ל")
        hover(kb, android.view.MotionEvent.ACTION_HOVER_ENTER, a)
        hover(kb, android.view.MotionEvent.ACTION_HOVER_MOVE, b, 100)   // exploring: nothing typed yet
        assertTrue(out.isEmpty())
        hover(kb, android.view.MotionEvent.ACTION_HOVER_EXIT, b, 200)   // lift: type the key under the finger
        idleA11y()
        assertEquals(listOf("ל"), out)
        assertEquals("מחיקה", kb.spokenName(kb.keys.first { it.key.code == Codes.DELETE }.key))
    }

    @Test fun screenReaderSecondFingerDoesNotType() {
        a11yOn()
        val kb = view(Layouts.hebrew(true))
        val a = center(kb, "ש")
        hover(kb, android.view.MotionEvent.ACTION_HOVER_ENTER, a)
        hover(kb, android.view.MotionEvent.ACTION_HOVER_EXIT, a, 100)
        ev(kb, android.view.MotionEvent.ACTION_DOWN, a)                 // TalkBack passes a 2-finger scroll through
        idleA11y()
        assertTrue(out.isEmpty())
    }

    @Test fun screenReaderHoldTypesExtraSymbol() {
        a11yOn()
        val kb = view(Layouts.hebrew(true))
        val a = center(kb, "ש")                                         // its extra sign is the sin dot
        hover(kb, android.view.MotionEvent.ACTION_HOVER_ENTER, a, 0)
        hover(kb, android.view.MotionEvent.ACTION_HOVER_EXIT, a, 1200)
        idleA11y()
        assertEquals(listOf("ש\u05C2"), out)
    }

    @Test fun slidingAcrossLettersIsAGlide() {
        val kb = view(Layouts.hebrew(true))
        val a = center(kb, "ש"); val b = center(kb, "ל")
        ev(kb, android.view.MotionEvent.ACTION_DOWN, a)
        for (i in 1..10) ev(kb, android.view.MotionEvent.ACTION_MOVE, a.first + (b.first - a.first) * i / 10 to a.second)
        ev(kb, android.view.MotionEvent.ACTION_UP, b)
        assertEquals(listOf("glide"), out)
    }
}

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(qualifiers = "w412dp-h915dp-xxhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class EmojiToneTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun longPressPicksSkinToneAndRemembersIt() {
        app.getSharedPreferences("settings", 0).edit().clear().commit()
        val data = EmojiData.load(app)
        assertEquals(5, data.tones["👋"]?.size)
        val p = EmojiPanel(app, data, Prefs(app)).apply { panelHeight = 900 }
        val typed = ArrayList<String>()
        p.listener = object : EmojiListener {
            override fun onEmoji(e: String) { typed += e }
            override fun onEmojiDelete() {}; override fun onEmojiClose() {}; override fun onEmojiSearch() {}
        }
        p.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
        p.layout(0, 0, 1236, 900)
        val (x, y) = p.centerOf("👋")!!
        fun ev(a: Int, x: Float, y: Float) = p.onTouchEvent(android.view.MotionEvent.obtain(0, 0, a, x, y, 0))
        ev(android.view.MotionEvent.ACTION_DOWN, x, y)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        assertTrue(p.pickerOpen())
        ev(android.view.MotionEvent.ACTION_UP, x, y) // lifting without sliding keeps the row open
        assertTrue(p.pickerOpen())
        val (tx, ty) = p.pickerCellCenter(3) // medium skin tone
        ev(android.view.MotionEvent.ACTION_DOWN, tx, ty); ev(android.view.MotionEvent.ACTION_UP, tx, ty)
        assertEquals(listOf(data.tones["👋"]!![2]), typed)
        // A normal tap now types the remembered tone.
        val (x2, y2) = p.centerOf("👋")!!
        ev(android.view.MotionEvent.ACTION_DOWN, x2, y2); ev(android.view.MotionEvent.ACTION_UP, x2, y2)
        assertEquals(data.tones["👋"]!![2], typed.last())
    }
}

/** A gallery for tests: pictures are made up here, nothing is read from a phone. */
class FakeShots(var allowedFlag: Boolean = true) : ShotSource {
    val shots = ArrayList<Shot>()
    val data = HashMap<android.net.Uri, ByteArray>()
    var queries = 0
    override fun allowed() = allowedFlag
    override fun recent(maxAgeMs: Long, limit: Int): List<Shot> {
        queries++
        val now = System.currentTimeMillis()
        return shots.filter { now - it.takenMs <= maxAgeMs }.take(limit)
    }
    override fun thumbnail(shot: Shot, px: Int): android.graphics.Bitmap? = android.graphics.Bitmap.createBitmap(10, 20, android.graphics.Bitmap.Config.ARGB_8888)
    override fun open(uri: android.net.Uri) = data[uri]?.inputStream()
}

/** Screenshots and copied pictures in the clipboard (level: JVM behavior with a fake gallery). */
@RunWith(RobolectricTestRunner::class)
class PicturesTest {
    private lateinit var svc: MyKeyboardService
    private lateinit var ic: ServiceTest.FakeIc
    private val app get() = RuntimeEnvironment.getApplication()
    private val fake = FakeShots()
    private val shotUri = android.net.Uri.parse("content://media/external/images/media/42")

    private fun start(shotsOn: Boolean, inputType: Int = InputType.TYPE_CLASS_TEXT) {
        app.getSharedPreferences("settings", 0).edit().clear().putInt("tips_shown", 99).putBoolean("clip_shots", shotsOn).commit()
        svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        svc.shots = fake; svc.ioInline = true
        svc.onCreateInputView()
        ic = ServiceTest.FakeIc(View(app))
        Selection.setSelection(ic.editable, 0)
        svc.testIc = ic
        val info = EditorInfo().also { it.inputType = inputType; it.contentMimeTypes = arrayOf("image/*"); it.packageName = "com.example.chat" }
        svc.testInfo = info
        svc.onStartInputView(info, false)
        idle()
    }
    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60))
    private fun thumbs() = svc.panelForTest().elementsForTest().filterIsInstance<PanelEl.Thumb>()
    private fun addShot(agoMs: Long, mime: String = "image/jpeg") {
        fake.shots += Shot(shotUri, System.currentTimeMillis() - agoMs, mime); fake.data[shotUri] = byteArrayOf(9, 8, 7, 6)
    }

    @Test fun recentScreenshotsAreOfferedInTheClipboardPanelAndPasteAsPictures() {
        addShot(3600_000)
        start(shotsOn = true)
        svc.showContentForTest("CLIP"); idle()
        assertEquals(1, thumbs().size)
        thumbs()[0].action(); idle()
        assertEquals(1, ic.images.size)
        val sent = ic.images[0].toString()
        assertTrue(sent, sent.startsWith("content://il.elharar.keyboard.images/pic_") && sent.endsWith(".jpg"))
        val f = File(File(app.cacheDir, "images"), sent.substringAfterLast('/'))
        assertTrue(f.readBytes().contentEquals(byteArrayOf(9, 8, 7, 6))) // the app gets our copy, never the gallery itself
    }

    @Test fun aScreenshotJustTakenShowsUpInTheStrip() {
        addShot(10_000)
        start(shotsOn = true)
        val chip = svc.stripForTest().first { it.label == "שלח את צילום המסך" }
        chip.action!!.invoke(); idle()
        assertEquals(1, ic.images.size)
        svc.refreshStrip()
        assertTrue("offered once", svc.stripForTest().none { it.label == "שלח את צילום המסך" })
    }

    @Test fun nothingIsReadWhenOffOrInPasswordFields() {
        addShot(10_000)
        start(shotsOn = false)
        svc.showContentForTest("CLIP"); idle()
        assertTrue(thumbs().isEmpty())
        assertTrue(svc.panelForTest().elementsForTest().filterIsInstance<PanelEl.Btn>().any { it.label == "הצג גם צילומי מסך" })
        assertTrue(svc.stripForTest().none { it.label == "שלח את צילום המסך" })
        start(shotsOn = true, inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        svc.showContentForTest("CLIP"); idle()
        assertTrue(thumbs().isEmpty())
        assertTrue(svc.stripForTest().none { it.label == "שלח את צילום המסך" })
        assertEquals("the gallery was never asked", 0, fake.queries)
    }

    @Test fun withoutPhotoAccessThePanelSaysHowToAllowIt() {
        fake.allowedFlag = false
        addShot(10_000)
        start(shotsOn = true)
        svc.showContentForTest("CLIP"); idle()
        assertTrue(thumbs().isEmpty())
        assertTrue(svc.panelForTest().elementsForTest().filterIsInstance<PanelEl.Btn>().any { it.label == "אשר גישה לתמונות" })
        assertEquals(0, fake.queries)
    }

    @Test fun aCopiedPictureIsOfferedAsAPictureNotAsItsAddress() {
        // Before: the panel and the strip offered to paste the text "content://...".
        start(shotsOn = false)
        val cm = app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData(android.content.ClipDescription("pic", arrayOf("image/png")), android.content.ClipData.Item(shotUri)))
        fake.data[shotUri] = byteArrayOf(1, 2, 3)
        svc.refreshStrip()
        assertTrue(svc.stripForTest().none { it.label.contains("content://") })
        svc.showContentForTest("CLIP"); idle()
        assertTrue(svc.panelForTest().elementsForTest().filterIsInstance<PanelEl.Btn>().none { it.label.contains("content://") })
        assertTrue(svc.panelForTest().elementsForTest().filterIsInstance<PanelEl.Clip>().none { it.text.contains("content://") })
        assertEquals(1, thumbs().size)
        thumbs()[0].action(); idle()
        assertTrue(ic.images.single().toString().endsWith(".png"))
    }

    @Test fun screenshotFoldersAndPictureTypes() {
        assertTrue(Screenshots.isScreenshot("DCIM/Screenshots/", "Screenshot_20261120_141700_WhatsApp.jpg"))
        assertTrue(Screenshots.isScreenshot("Pictures/Screenshots/", "x.png"))
        assertTrue(Screenshots.isScreenshot("", "Screenshot_2026.png"))
        assertFalse(Screenshots.isScreenshot("DCIM/Camera/", "IMG_20261120.jpg"))
        assertEquals("image/jpeg", ImageProvider.mimeOf("pic_1.jpg"))
        assertEquals("image/png", ImageProvider.mimeOf("text_1.png"))
        assertNull(Screenshots.extFor("image/heic"))
    }
}

/** The translate bar with an instant fake translator (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
class TranslateBarTest {
    private lateinit var svc: MyKeyboardService
    private lateinit var ic: ServiceTest.FakeIc
    private val app get() = RuntimeEnvironment.getApplication()
    private val asked = ArrayList<Pair<String, String>>()
    private var answer: (String, String) -> Pair<String?, String?> = { t, lang -> "EN($t→$lang)" to null }

    private fun start(inputType: Int = InputType.TYPE_CLASS_TEXT) {
        app.getSharedPreferences("settings", 0).edit().clear().putInt("tips_shown", 99).putBoolean("ai_enabled", true)
            .putString("ai_provider", AiProvider.GEMINI).putString("translate_ok_for", AiProvider.GEMINI).commit()
        svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        svc.onCreateInputView()
        svc.aiForTest().testKey = "k"
        svc.translator = { t, lang, done -> asked += t to lang; val (r, e) = answer(t, lang); done(r, e) }
        ic = ServiceTest.FakeIc(View(app))
        Selection.setSelection(ic.editable, 0)
        svc.testIc = ic
        val info = EditorInfo().also { it.inputType = inputType; it.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION }
        svc.testInfo = info
        svc.onStartInputView(info, false)
        idle()
    }
    private fun idle(ms: Long = 60) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun key(code: Int) = svc.keyboardForTest().layout.rows.flatMap { it.keys }.first { it.code == code }
    private fun type(s: String) {
        for (c in s) {
            val k = if (c == ' ') key(Codes.SPACE) else svc.keyboardForTest().layout.rows.flatMap { it.keys }.first { it.kind == KeyKind.CHAR && it.label == c.toString() }
            svc.onKey(k); idle(20)
        }
    }
    private fun text() = ic.editable.toString()
    private fun bar() = svc.stripForTest()

    @Test fun typingInTheBoxPutsTheTranslationInTheField() {
        start()
        svc.toggleTranslateForTest(); idle()
        type("שלום")
        assertEquals("nothing in the chat while typing", "", text())
        idle(1500)
        assertEquals("EN(שלום→en)", text())
        assertEquals(listOf("שלום" to "en"), asked)
        // Deleting everything in the box takes the translation back out.
        repeat(4) { svc.onKey(key(Codes.DELETE)); idle(20) }
        assertEquals("", text())
    }

    @Test fun enterRightAfterTypingWaitsForTheTranslationThenSends() {
        start()
        svc.toggleTranslateForTest(); idle()
        type("תודה")
        svc.onKey(key(Codes.ENTER)); idle(2000)
        assertEquals("EN(תודה→en)", text())
        assertTrue(ic.keys.contains(KeyEvent.KEYCODE_ENTER))
        assertEquals("", svc.translateBoxForTest())
    }

    @Test fun errorsShowInTheBarAndTheChatIsUntouched() {
        start()
        answer = { _, _ -> null to "המפתח לא התקבל - בדוק אותו בהגדרות" }
        svc.toggleTranslateForTest(); idle()
        type("שלום"); idle(1500)
        assertEquals("", text())
        assertTrue(bar().any { it.label.startsWith("⚠") && it.label.contains("המפתח") })
    }

    @Test fun choosingAnotherLanguageTranslatesAgain() {
        start()
        svc.toggleTranslateForTest(); idle()
        type("שלום"); idle(1500)
        bar().first { it.label == "לאנגלית" }.action!!.invoke(); idle()
        val langs = svc.panelForTest().elementsForTest().filterIsInstance<PanelEl.Btn>()
        langs.first { it.label == "ערבית" }.action(); idle(1500)
        assertEquals("EN(שלום→ar)", text())
        assertTrue(bar().any { it.label == "לערבית" })
    }

    @Test fun closingKeepsTheTranslationAndTypingGoesBackToTheChat() {
        start()
        svc.toggleTranslateForTest(); idle()
        type("שלום"); idle(1500)
        svc.toggleTranslateForTest(); idle()
        type(" אבא")
        assertEquals("EN(שלום→en) אבא", text())
    }

    /** Types [s] at a person's pace: quick inside a word, slower between words, a thought now and then. Answers take [latency] ms. */
    private fun typeLikeAPerson(s: String, latency: Long, seed: Int): Triple<Int, Int, Long> {
        start(); asked.clear()
        val h = android.os.Handler(Looper.getMainLooper()); var flying = 0; var most = 0
        svc.translator = { t, lang, done -> asked += t to lang; flying++; most = maxOf(most, flying); h.postDelayed({ flying--; done("EN($t)", null) }, latency) }
        svc.toggleTranslateForTest(); idle()
        val r = java.util.Random(seed.toLong()); var words = 0
        for (c in s) {
            type(c.toString())
            idle(if (c != ' ') 80L + r.nextInt(170) else if (++words % 5 == 0) 1300 else 180L + r.nextInt(420))
        }
        var wait = 0L
        while (text() != "EN($s)" && wait < 60_000) { idle(50); wait += 50 }
        return Triple(asked.size, most, wait)
    }

    @Test fun aTypedSentenceCostsFewRequests() {
        val s = "היי אני אצא מהעבודה בעוד חצי שעה ואגיע אליך בערך בשמונה בערב"
        for (latency in listOf(400L, 1500L, 6000L)) {
            val runs = (1..5).map { typeLikeAPerson(s, latency, it) }
            println("translate latency=$latency requests=${runs.map { it.first }} inFlight=${runs.map { it.second }} wait=${runs.map { it.third }}")
            // Free plans allow about ten requests a minute; it was 4-9 for this one sentence, up to 5 at the same time.
            assertTrue(runs.toString(), runs.all { it.first <= 4 && it.second <= 2 && it.third <= latency + 2500 })
        }
    }

    /** Answers are given by hand: (text, language, callback) in the order asked. */
    private val open = ArrayList<Triple<String, String, (String?, String?) -> Unit>>()
    private fun startByHand() { start(); svc.translator = { t, l, d -> open += Triple(t, l, d) }; svc.toggleTranslateForTest(); idle() }

    @Test fun anAnswerInTheOldLanguageIsDropped() {
        startByHand(); type("שלום"); idle(3000)
        bar().first { it.label == "לאנגלית" }.action!!.invoke(); idle()
        svc.panelForTest().elementsForTest().filterIsInstance<PanelEl.Btn>().first { it.label == "ערבית" }.action(); idle()
        open[0].third("Hello", null); idle(3000)
        assertEquals("English must not go into the chat now", "", text())
        assertEquals("and the new language is asked for", "ar", open.last().second)
        open.last().third("مرحبا", null); idle()
        assertEquals("مرحبا", text())
    }

    @Test fun anAnswerAfterTheKeyboardClosedIsDropped() {
        startByHand(); type("שלום"); idle(3000); open[0].third("Hello", null); idle()
        type(" אבא"); idle(3000)
        assertEquals(2, open.size)
        svc.onFinishInputView(false); ic.finishComposingText()
        open[1].third("Hello dad", null); idle(3000)
        assertEquals("not a second copy", "Hello", text())
    }

    @Test fun nothingIsSentAfterTheKeyboardClosed() {
        startByHand(); type("שלום"); svc.onFinishInputView(false); idle(5000)
        assertEquals(0, open.size)
    }

    @Test fun enterDoesNotWaitForAnAnswerToOlderText() {
        startByHand(); type("שלום"); idle(3000); type(" אבא")
        svc.onKey(key(Codes.ENTER)); idle(20)
        assertEquals(listOf("שלום", "שלום אבא"), open.map { it.first })
        open[1].third("Hello dad", null); idle()
        open[0].third("Hello", null); idle()
        assertEquals("the late old answer changes nothing", "Hello dad", text())
        assertTrue(ic.keys.contains(KeyEvent.KEYCODE_ENTER))
    }

    @Test fun theErrorLeavesTheBarWhenTheRetryWorks() {
        start(); answer = { _, _ -> null to "הגעת למכסה, נסה שוב מאוחר יותר" }
        svc.toggleTranslateForTest(); idle(); type("שלום"); idle(1500)
        assertTrue(bar().any { it.label.startsWith("⚠") })
        answer = { t, _ -> "EN($t)" to null }; idle(8000)
        assertEquals("EN(שלום)", text())
        assertTrue(bar().none { it.label.startsWith("⚠") })
    }

    @Test fun aSpentQuotaIsNotHammered() {
        start(); answer = { _, _ -> null to "הגעת למכסה, נסה שוב מאוחר יותר" }
        svc.toggleTranslateForTest(); idle()
        type("שלום"); idle(10 * 60_000)
        assertTrue("asked ${asked.size} times in ten minutes", asked.size in 2..4)
        val n = asked.size
        for (w in listOf(" אבא", " אמא", " דוד")) { type(w); idle(3000) }
        assertTrue("typing on does not ask at every pause: ${asked.size - n}", asked.size - n <= 1)
        // It works again by itself once the provider answers.
        answer = { t, _ -> "EN($t)" to null }; idle(120_000)
        type(" גם"); idle(70_000)
        assertEquals("EN(שלום אבא אמא דוד גם)", text())
    }

    @Test fun neverInPasswordFields() {
        start(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        svc.toggleTranslateForTest(); idle()
        type("abc")
        assertTrue(asked.isEmpty())
        assertEquals("abc", text())
    }
}
