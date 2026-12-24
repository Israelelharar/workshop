package il.elharar.keyboard

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Looper
import android.speech.SpeechRecognizer
import android.text.InputType
import android.text.Selection
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import org.json.JSONObject
import org.junit.Assert.assertEquals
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
import org.robolectric.shadows.ShadowSpeechRecognizer
import java.time.Duration

/** Dictation into the field, what "ask AI" knows of the chat, and keys that must not leave the phone (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
class VoiceAndChatTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var svc: MyKeyboardService
    private lateinit var ic: ServiceTest.FakeIc
    private lateinit var info: EditorInfo

    @Before fun setUp() {
        app.getSharedPreferences("settings", 0).edit().clear().commit()
        ShadowSpeechRecognizer.reset()
    }

    private fun start(type: Int = InputType.TYPE_CLASS_TEXT, prefs: (Prefs) -> Unit = {}) {
        prefs(Prefs(app))
        svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        svc.onCreateInputView()
        ic = ServiceTest.FakeIc(View(app)); Selection.setSelection(ic.editable, 0); svc.testIc = ic
        info = EditorInfo().also { it.inputType = type; it.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION; it.packageName = "com.example.chat" }
        svc.testInfo = info; svc.onStartInputView(info, false); idle()
    }

    private fun idle(ms: Long = 60) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun text() = ic.editable.toString()
    private fun strip() = svc.stripForTest()
    /** The app tells the keyboard where the cursor and the unfinished text are, as a real field does. */
    private fun report() {
        val e = ic.editable
        svc.onUpdateSelection(0, 0, Selection.getSelectionStart(e), Selection.getSelectionEnd(e), BaseInputConnection.getComposingSpanStart(e), BaseInputConnection.getComposingSpanEnd(e)); idle()
    }
    private fun key(code: Int) = svc.keyboardForTest().layout.rows.flatMap { it.keys }.first { it.code == code }

    // ---------- dictation ----------

    private fun heard(s: String) = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(s)) }
    private fun recognizer() = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
    private fun speechService() {
        val name = android.content.ComponentName("com.example.speech", "Rec")
        shadowOf(app.packageManager).addServiceIfNotPresent(name)
        shadowOf(app.packageManager).addIntentFilterForService(name, IntentFilter("android.speech.RecognitionService"))
    }
    private fun allowMic() = shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
    private fun tapMic() { svc.openToolsForTest(); idle(); strip().first { it.icon == "mic" }.action!!.invoke(); idle() }

    @Test fun oneTapListensAndTheWordsAppearInTheField() {
        speechService(); allowMic(); start { it.voiceLong = false }; ic.commitText("אז", 1)
        tapMic()
        assertTrue("listening after one tap", strip().any { it.label.contains("מקשיב") })
        for (p in listOf("היי", "היי מה", "היי מה קורה")) {
            recognizer().triggerOnPartialResults(heard(p)); idle(); report()
            assertEquals("אז $p", text())
            assertTrue("not beside the keys", strip().none { it.label.contains("היי") })
        }
        recognizer().triggerOnResults(heard("היי, מה קורה?")); idle()
        assertEquals("אז היי, מה קורה?", text())
        assertTrue(strip().none { it.label.contains("מקשיב") })
        svc.undoForTest(); idle(); assertEquals("אז", text())
    }

    @Test fun aPhoneWithoutHebrewGoesOnWithTheRegularRecognizerByItself() {
        speechService(); allowMic(); ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true); start()
        tapMic(); val own = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
        recognizer().triggerOnError(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED); idle()
        assertTrue("another recognizer", ShadowSpeechRecognizer.getLatestSpeechRecognizer() !== own)
        assertTrue(strip().any { it.label.contains("מקשיב") })
        recognizer().triggerOnPartialResults(heard("שלום")); recognizer().triggerOnResults(heard("שלום")); idle()
        assertEquals("שלום", text())
        assertEquals("he", Prefs(app).voiceOnline) // known from now on, also after a restart
    }

    @Test fun theMicrophoneGoesOnUntilItIsQuiet() {
        speechService(); allowMic(); start(); tapMic()
        val own = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
        recognizer().triggerOnPartialResults(heard("שלום")); idle(); report()
        recognizer().triggerOnResults(heard("שלום לכולם")); idle(); report()
        assertTrue("still listening", strip().any { it.label.contains("מקשיב") })
        recognizer().triggerOnPartialResults(heard("מה")); idle(); report(); assertEquals("שלום לכולם מה", text())
        recognizer().triggerOnResults(heard("מה שלומכם")); idle(); report()
        assertEquals("שלום לכולם מה שלומכם", text())
        recognizer().triggerOnError(SpeechRecognizer.ERROR_NO_MATCH); idle()
        assertTrue("silence ends it", strip().none { it.label.contains("מקשיב") }); assertTrue(ShadowSpeechRecognizer.getLatestSpeechRecognizer() === own)
        assertNull("without a complaint", org.robolectric.shadows.ShadowToast.getTextOfLatestToast()?.takeIf { it.contains("לא נקלט") })
        svc.undoForTest(); idle(); assertEquals("one sentence at a time", "שלום לכולם", text())
    }

    @Test fun stopMeansTheSentenceUnderWayIsTheLast() {
        speechService(); allowMic(); start(); tapMic()
        recognizer().triggerOnResults(heard("אחת")); idle(); report()
        strip().first { it.label.contains("עצירה") }.action!!.invoke(); idle()
        recognizer().triggerOnResults(heard("שתיים")); idle()
        assertEquals("אחת שתיים", text()); assertTrue(strip().none { it.label.contains("מקשיב") })
    }

    @Test fun typingStopsLongDictation() {
        speechService(); allowMic(); start(); tapMic()
        recognizer().triggerOnResults(heard("אחת")); idle(); report()
        svc.onKey(key(Codes.SPACE)); idle(); report()
        assertTrue(strip().none { it.label.contains("מקשיב") }); assertEquals("אחת ", text())
    }

    @Test fun aRecognizerThatIsBusyBetweenSentencesGetsAMoment() {
        speechService(); allowMic(); start(); tapMic()
        recognizer().triggerOnResults(heard("אחת")); idle(); report()
        recognizer().triggerOnError(SpeechRecognizer.ERROR_RECOGNIZER_BUSY); idle(400)
        assertTrue(strip().any { it.label.contains("מקשיב") })
        recognizer().triggerOnError(SpeechRecognizer.ERROR_RECOGNIZER_BUSY); idle(400)
        assertTrue("but not forever", strip().none { it.label.contains("מקשיב") })
    }

    @Test fun silenceDoesNotStartAnotherRecognizer() {
        speechService(); allowMic(); ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true); start()
        tapMic(); val own = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
        recognizer().triggerOnError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT); idle()
        assertTrue(ShadowSpeechRecognizer.getLatestSpeechRecognizer() === own)
        assertTrue(strip().none { it.label.contains("מקשיב") })
    }

    @Test fun listeningStartsAfterTheMicrophoneIsAllowed() {
        speechService(); start(); tapMic()
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        allowMic(); svc.onStartInputView(info, false); idle()
        assertTrue(strip().any { it.label.contains("מקשיב") })
        svc.onStartInputView(info, false); idle() // only once
        assertTrue(strip().none { it.label.contains("מקשיב") })
    }

    @Test fun allowingTheMicrophoneReturnsToTheChat() {
        val a = Robolectric.buildActivity(SettingsActivity::class.java, Intent(app, SettingsActivity::class.java).putExtra("section", "mic")).setup().get(); idle()
        val rq = shadowOf(a).lastRequestedPermission.requestCode
        a.onRequestPermissionsResult(rq, arrayOf(Manifest.permission.RECORD_AUDIO), intArrayOf(android.content.pm.PackageManager.PERMISSION_GRANTED))
        assertTrue(a.isFinishing)
    }

    @Test fun typingKeepsWhatWasHeardAndStopsListening() {
        start(); svc.startVoiceSnapshotForTest(); svc.onPartial("שלום"); idle()
        svc.onKey(key(Codes.SPACE)); idle()
        svc.onFinal("שלום לך"); idle()
        assertEquals("שלום ", text())
    }

    @Test fun aSentMessageIsNotWrittenAgain() {
        start(); svc.startVoiceSnapshotForTest(); svc.onPartial("שלום"); idle(); report()
        BaseInputConnection.removeComposingSpans(ic.editable); ic.editable.clear(); report() // sent with the app's own button
        svc.onPartial("שלום לך"); svc.onFinal("שלום לכולם"); idle()
        assertEquals("", text())
    }

    @Test fun anAppThatFinishesTheTextItselfGetsItOnce() {
        start(); ic.commitText("אז", 1); svc.startVoiceSnapshotForTest()
        svc.onPartial("היי"); idle(); ic.finishComposingText(); report()
        svc.onPartial("היי מה"); assertEquals("אז היי מה", text())
        ic.finishComposingText(); svc.onStartInputView(info, true); idle() // some apps restart the input after every change
        svc.onFinal("היי מה קורה"); idle()
        assertEquals("אז היי מה קורה", text())
        // A late report from before our words: they are still unfinished, and the text before them must stay.
        svc.startVoiceSnapshotForTest(); svc.onPartial("טוב"); svc.onUpdateSelection(0, 0, 14, 14, -1, -1)
        svc.onPartial("טוב מאוד"); svc.onVoiceEnd(); idle()
        assertEquals("אז היי מה קורה טוב מאוד", text())
    }

    @Test fun aSelectionIsReplacedAndTheRestStays() {
        start(); ic.commitText("אני אוהב גשם מאוד", 1); ic.setSelection(9, 12); svc.startVoiceSnapshotForTest()
        svc.onPartial("ש"); svc.onPartial("שמש"); svc.onFinal("שמש"); idle()
        assertEquals("אני אוהב שמש מאוד", text())
        svc.undoForTest(); idle(); assertEquals("אני אוהב גשם מאוד", text())
    }

    @Test fun closingTheKeyboardKeepsWhatWasHeard() {
        start(); svc.startVoiceSnapshotForTest(); svc.onPartial("שלום לך"); svc.onFinishInputView(true); idle()
        assertEquals("שלום לך", text()); assertEquals(-1, BaseInputConnection.getComposingSpanStart(ic.editable))
    }

    // ---------- the AI and the chat ----------

    private val aiOn: (Prefs) -> Unit = { it.aiEnabled = true; it.aiProvider = AiProvider.GEMINI }
    private fun els() = svc.panelForTest().elementsForTest()
    private fun tap(label: String) { els().filterIsInstance<PanelEl.Btn>().first { it.label == label }.action(); idle() }
    private fun wire(srv: FakeAiServer) {
        srv.reply = """{"candidates":[{"content":{"parts":[{"text":"יפה מאוד"}]}}]}"""
        svc.aiForTest().testKey = "k"; svc.aiForTest().geminiBase = srv.base
    }
    private fun until(ok: () -> Boolean) { val end = System.currentTimeMillis() + 5000; while (!ok() && System.currentTimeMillis() < end) { idle(50); Thread.sleep(10) }; assertTrue(ok()) }
    /** Writes in the field, waits like a person before "send", and the app takes the message. */
    private fun send(s: String, restart: Boolean) {
        svc.onText(s); idle(400); ic.editable.clear()
        if (restart) { svc.onStartInputView(info, true); idle() } else report()
        idle(1000)
    }
    private fun ask(srv: FakeAiServer, q: String): String {
        svc.openToolsForTest(); tap("שאל AI"); svc.onText(q); svc.onKey(key(Codes.ENTER)); idle()
        until { els().any { it is PanelEl.Btn && it.label == "העתק" } }
        return JSONObject(srv.body).toString()
    }
    private fun note() = els().filterIsInstance<PanelEl.Body>().map { it.text }.firstOrNull { it.startsWith("נשלח עם השאלה") }

    @Test fun askingSeesWhatWasWrittenAndSentInThisChat() = FakeAiServer().use { srv ->
        start(prefs = aiOn); wire(srv)
        send("ראית את הסרט", restart = false); send("קניתי לחם", restart = true)
        svc.onText("אני בדרך"); idle(400)
        val body = ask(srv, "מה דעתך על מה שכתבתי")
        for (s in listOf("ראית את הסרט", "קניתי לחם", "אני בדרך", "מה דעתך על מה שכתבתי")) assertTrue(s, body.contains(s))
        assertEquals("נשלח עם השאלה: הטקסט שבשדה, 2 הודעות ששלחת", note())
        // Another chat: nothing from the first one.
        svc.onFinishInputView(true); svc.onFinishInput(); ic.editable.clear(); svc.onStartInputView(info, false); idle()
        val other = ask(srv, "מה השעה"); assertFalse(other.contains("הסרט")); assertFalse(other.contains("בדרך")); assertNull(note())
    }

    @Test fun deletedTextAndPrivateModeAreNotRemembered() = FakeAiServer().use { srv ->
        start(prefs = aiOn); wire(srv)
        svc.onText("סוד"); idle(400); repeat(3) { svc.onKey(key(Codes.DELETE)); idle() }; report(); idle(1000)
        Prefs(app).incognito = true; idle(); send("פרטי", restart = false); Prefs(app).incognito = false; idle()
        val body = ask(srv, "מה כתבתי"); assertFalse(body.contains("סוד")); assertFalse(body.contains("פרטי"))
    }

    private fun copy(s: String) { app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("t", s)); idle() }

    /** Regression: an empty field and a copied API key sent the key to the AI. */
    @Test fun aCopiedKeyIsNeverSentToTheAi() = FakeAiServer().use { srv ->
        start(prefs = aiOn); wire(srv)
        for (k in listOf("sk-ant-api03-abcdefgh1234", "המפתח: gsk_abcdefgh12345", "Zk3vQ9xLm2Pt7RwB5nYc8HdE")) {
            copy(k); svc.openToolsForTest(); if (els().none { it is PanelEl.Btn && it.label == "הצע תשובה" }) tap("עוד פעולות"); tap("הצע תשובה"); idle(300); Thread.sleep(50)
            assertTrue(els().any { it is PanelEl.Body && it.text.contains("נראה כמו מפתח") })
            assertTrue(els().none { it is PanelEl.Body && it.text.contains(k) }); tap("סגור")
            assertTrue(strip().none { it.label.contains(k.take(8)) })
        }
        // Whatever the way: also a key in the field itself.
        ic.commitText("sk-ant-api03-abcdefgh1234", 1); svc.openToolsForTest(); tap("תקן שגיאות"); idle(300); Thread.sleep(50)
        assertTrue(els().any { it is PanelEl.Body && it.text.contains("לא נשלח") })
        assertEquals(0, srv.requests)
    }

    @Test fun aCopiedMessageIsShownBeforeItIsSent() = FakeAiServer().use { srv ->
        start(prefs = aiOn); wire(srv); copy("מתי אתה מגיע?")
        svc.openToolsForTest(); if (els().none { it is PanelEl.Btn && it.label == "הצע תשובה" }) tap("עוד פעולות"); tap("הצע תשובה"); idle(300); Thread.sleep(50)
        assertEquals(0, srv.requests); assertTrue(els().any { it is PanelEl.Body && it.text == "מתי אתה מגיע?" })
        tap("כן, הצע תשובה"); until { els().any { it is PanelEl.Btn && it.label == "העתק" } }
        assertTrue(JSONObject(srv.body).toString().contains("מתי אתה מגיע?"))
        tap("החל על הטקסט"); assertEquals("יפה מאוד", text())
    }

    @Test fun ordinaryTextIsNotTakenForAKey() {
        for (s in listOf("שלום עולם", "https://pages.example.com/x/AbC123dEf456GhI789jKl012", "task-management12 for you", "0501234567", "supercalifragilisticexpialidocious", "IL620108000000099999999",
            "a@b.com", "12345678901234567890123456")) assertFalse(s, Secrets.inText(s))
        for (s in listOf("AIzaSyAbcdefgh12345", "AQ.Ab8RN6abcdefgh12", "ghp_abcdefghij0123456789", "-----BEGIN PRIVATE KEY-----")) assertTrue(s, Secrets.inText(s))
    }

    // ---------- putting an answer in the field ----------

    private fun answer(text: String, action: AiAction = AiAction.IMPROVE) { svc.injectAiResultForTest(action, text); idle() }
    private fun apply() = tap("החל על הטקסט")

    @Test fun anAnswerIsAppliedAlsoAfterTheCursorMoved() {
        start(); ic.commitText("טקסט ארוך עם טעויות\n", 1); answer("טקסט ארוך בלי טעויות")
        ic.setSelection(4, 4); report(); apply(); assertEquals("טקסט ארוך בלי טעויות", text())
        svc.undoForTest(); idle(); assertEquals("טקסט ארוך עם טעויות\n", text())
        answer("אחר"); ic.setSelection(0, 5); apply(); assertEquals("also over a new marking", "אחר", text())
    }

    @Test fun aMarkedPartIsReplacedAlsoAfterTheMarkingIsGone() {
        start(); ic.commitText("אני אוהב גשם מאוד", 1); ic.setSelection(9, 12); answer("שמש"); ic.setSelection(2, 2); report()
        apply(); assertEquals("אני אוהב שמש מאוד", text())
    }

    @Test fun aVeryLongTextIsReplacedAsAWhole() {
        start(); ic.commitText("מילה ".repeat(2500), 1); answer("קצר"); apply(); assertEquals("קצר", text())
    }

    @Test fun aChangedFieldAsksWhatToDo() {
        start(); ic.commitText("שלום", 1); answer("שלום רב"); ic.commitText(" לך", 1); report()
        apply(); assertEquals("שלום לך", text())
        assertTrue(els().any { it is PanelEl.Body && it.text.contains("השתנה") }); tap("הוסף"); assertEquals("שלום לך שלום רב", text())
        answer("אחר"); ic.commitText("!", 1); apply(); tap("החלף הכל"); assertEquals("אחר", text())
    }

    /** An app that ignores deletions around the cursor. */
    @Test fun anAppThatIgnoresTheDeletionStillGetsTheAnswer() {
        start(); ic.commitText("טעות", 1)
        val own = ic; var all = false; var stubborn = true
        svc.testIc = object : android.view.inputmethod.InputConnectionWrapper(own, false) {
            override fun deleteSurroundingText(a: Int, b: Int) = true
            override fun commitText(t: CharSequence?, n: Int): Boolean { if (stubborn && !all) return true; return super.commitText(t, n) }
            override fun performContextMenuAction(id: Int): Boolean { if (id == android.R.id.selectAll) { all = true; own.setSelection(0, own.editable.length) }; return true }
        }
        answer("תיקון"); apply(); idle(700); assertEquals("תיקון", text())
        all = false; answer("עוד"); ic.setSelection(0, 0)
        svc.testIc = object : android.view.inputmethod.InputConnectionWrapper(own, false) { override fun commitText(t: CharSequence?, n: Int) = true; override fun deleteSurroundingText(a: Int, b: Int) = true }
        apply(); idle(900)
        assertTrue("it says so instead of doing nothing", els().any { it is PanelEl.Body && it.text.contains("לא נתנה להחליף") })
    }

    @Test fun messagesAreSeenAlsoWithoutPermissionForNotifications() {
        start(); org.robolectric.shadows.ShadowToast.reset()
        shadowOf(app.getSystemService(android.app.NotificationManager::class.java)).setNotificationsEnabled(false)
        svc.openToolsForTest(); idle(); tap("מצב פרטי")
        assertTrue(strip().toString(), strip().any { it.label.contains("מצב פרטי") }); assertNull(org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        idle(8000); assertTrue(strip().none { it.label.contains("מצב פרטי") })
    }
}
