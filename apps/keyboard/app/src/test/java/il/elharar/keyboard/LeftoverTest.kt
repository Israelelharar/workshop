package il.elharar.keyboard

import android.text.InputType
import android.text.Selection
import android.view.View
import android.view.inputmethod.EditorInfo
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import android.os.Looper
import java.time.Duration

/** The keyboard closes in the middle: a half-written line and an answer on its way wait for the same field, and for no other (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
class LeftoverTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val srv = FakeAiServer()
    private lateinit var svc: MyKeyboardService
    private lateinit var ic: ServiceTest.FakeIc
    private val chat = info("com.example.chat")
    private fun info(pkg: String, type: Int = InputType.TYPE_CLASS_TEXT, id: Int = 7) = EditorInfo().also { it.inputType = type; it.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION; it.packageName = pkg; it.fieldId = id }

    @Before fun setUp() {
        app.getSharedPreferences("settings", 0).edit().clear().putInt("tips_shown", 99).commit(); Prefs(app).apply { aiEnabled = true; aiProvider = AiProvider.CLAUDE }
        svc = Robolectric.buildService(MyKeyboardService::class.java).create().get(); svc.onCreateInputView(); svc.aiForTest().testKey = "k"; svc.aiForTest().claudeBase = srv.base
        enter(chat, "")
    }
    @After fun down() = srv.close()

    private fun idle(ms: Long = 60) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun until(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 15_000; while (!ok() && System.currentTimeMillis() < end) { idle(); Thread.sleep(10) }; assertTrue("waited for: $what", ok()) }
    /** The app gives the keyboard a field. */
    private fun enter(i: EditorInfo, text: String) { ic = ServiceTest.FakeIc(View(app)); ic.editable.append(text); Selection.setSelection(ic.editable, text.length); svc.testIc = ic; svc.testInfo = i; svc.onStartInput(i, false); svc.onStartInputView(i, false); idle() }
    private fun leave() { svc.onFinishInputView(true); svc.onFinishInput(); idle() }
    private fun close() { svc.onFinishInputView(false); idle() }
    private fun reopen() { svc.onStartInputView(svc.testInfo, false); idle() }
    private fun strip() = svc.stripForTest()
    private fun chip(part: String) = strip().firstOrNull { it.label.contains(part) }
    private fun tapChip(part: String) { chip(part)!!.action!!.invoke(); idle() }
    private fun box() = strip().firstOrNull { it.style == BarStyle.FIELD }?.label
    private fun type(s: String) { for (c in s) { svc.onText(c.toString()); idle(20) } }
    private fun els() = svc.panelForTest().elementsForTest()
    private fun says(t: String) = els().any { it is PanelEl.Body && it.text.contains(t) }
    private fun tap(l: String) { els().filterIsInstance<PanelEl.Btn>().first { it.label == l }.action(); idle() }
    private fun tools() { svc.openToolsForTest(); idle() }
    private fun reply(t: String) { srv.reply = JSONObject().put("stop_reason", "end_turn").put("content", JSONArray().put(JSONObject().put("type", "text").put("text", t))).toString() }
    private fun question(s: String) { tools(); tap("שאל AI"); type(s); assertEquals(s, box()) }
    private fun wish(s: String) { tools(); tap("מדבקה"); tap("כתוב מה לצייר…"); type(s); assertEquals(s, box()) }
    private fun nothingWaits() { assertNull(chip("להמשיך")); assertNull(chip("התשובה מוכנה")) }

    // ---------- a line ----------

    @Test fun aHalfWrittenLineWaitsForTheSameField() {
        question("מה בירת צרפ"); close(); reopen()
        assertNull("what is typed goes to the chat as always", box()); assertEquals("להמשיך: מה בירת צרפ", chip("להמשיך")!!.label)
        tapChip("להמשיך"); assertEquals("מה בירת צרפ", box()); type("ת"); reply("פריז"); strip().first { it.label == "שאל" }.action!!.invoke(); until("the answer") { says("פריז") }
        assertTrue(srv.body.contains("מה בירת צרפת")); close(); reopen(); assertNull("it was used", chip("להמשיך"))
    }

    @Test fun aWishForADrawingGoesOnWhereItWas() {
        reply("<svg viewBox='0 0 512 512'><circle cx='256' cy='256' r='200' fill='#c33'/></svg>"); wish("כדור"); close(); reopen(); tapChip("להמשיך"); type(" אדום"); assertEquals("כדור אדום", box())
        assertEquals(0, srv.requests); strip().last { it.style == BarStyle.CHIP_ACCENT }.action!!.invoke(); until("the request") { srv.requests == 1 }; assertTrue(srv.body.contains("כדור אדום"))
    }

    @Test fun aLineIsNotShownInAnotherChatOrApp() {
        question("שאלה סודית"); leave(); enter(info("com.example.mail"), ""); nothingWaits(); leave()
        enter(info("com.example.chat", id = 8), ""); nothingWaits(); leave()
        enter(chat, "טקסט של שיחה אחרת"); nothingWaits(); leave()
        enter(info("com.example.chat", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD), ""); nothingWaits(); leave()
        // An empty field of the same app: maybe the same chat, maybe not. It is asked, without a word of the text.
        enter(chat, ""); assertNotNull(chip("להמשיך")); assertTrue(strip().none { it.label.contains("סודית") || it.say?.contains("סודית") == true })
        tapChip("להמשיך"); assertEquals("שאלה סודית", box())
    }

    @Test fun theSameTextInTheFieldMeansTheSameChat() { ic.commitText("היי מה", 1); question("איך כותבים"); leave(); enter(chat, "היי מה"); assertEquals("להמשיך: איך כותבים", chip("להמשיך")!!.label) }

    @Test fun aLineCanBeThrownAwayAndDoesNotDisturbTyping() {
        question("משהו"); close(); reopen(); type("ש"); assertNull("the words have the strip while typing", chip("להמשיך")); type("לום "); assertNull(chip("להמשיך")); assertEquals("שלום ", ic.editable.toString())
        ic.editable.clear(); close(); reopen(); strip().first { it.say == "מחיקת השורה שהתחלת" }.action!!.invoke(); idle(); nothingWaits(); close(); reopen(); nothingWaits()
        question("עוד"); strip().first { it.icon == "close" }.action!!.invoke(); idle(); close(); reopen(); nothingWaits()
    }

    @Test fun privateModeKeepsNoLine() {
        Prefs(app).incognito = true; idle(); question("פרטי"); close(); reopen(); nothingWaits(); Prefs(app).incognito = false; idle(); close(); reopen(); nothingWaits()
        question("רגיל"); close(); Prefs(app).incognito = true; idle(); reopen(); nothingWaits()
    }

    @Test fun aQuestionStaysWhenTheAppDoesNotAnswer() {
        question("מה השעה"); val own = ic; svc.testIc = object : android.view.inputmethod.InputConnectionWrapper(own, false) { override fun getTextBeforeCursor(n: Int, f: Int): CharSequence? = null }
        strip().first { it.label == "שאל" }.action!!.invoke(); idle(); assertEquals("מה השעה", box()); svc.testIc = own
    }

    // ---------- an answer ----------

    private fun fix(text: String, answer: String) { ic.commitText(text, 1); reply(answer); tools(); tap("תקן שגיאות") }

    @Test fun anAnswerThatCameWhileTheKeyboardWasClosedIsThere() {
        srv.delayMs = 300; fix("שלם עולם", "שלום עולם"); close(); until("the request") { srv.requests == 1 }; Thread.sleep(500); idle()
        reopen(); assertEquals("התשובה מוכנה: תקן שגיאות", chip("התשובה מוכנה")!!.label); tapChip("התשובה מוכנה"); assertTrue(says("שלום עולם")); tap("החל על הטקסט")
        assertEquals("שלום עולם", ic.editable.toString()); assertEquals(1, srv.requests); close(); reopen(); nothingWaits()
    }

    @Test fun anAnswerThatComesAfterTheKeyboardIsBackIsSaidOnTheStrip() {
        srv.delayMs = 500; fix("שלם עולם", "שלום עולם"); close(); reopen(); nothingWaits(); tools(); assertTrue("still working", els().any { it is PanelEl.Loading }); svc.showContentForTest("KEYS"); idle()
        until("the answer") { chip("התשובה מוכנה") != null }; assertEquals(1, srv.requests)
        type("ה"); assertNull("not over the word being typed", chip("התשובה מוכנה")); strip(); type(" "); strip().first { it.say == "לא עכשיו" }.action!!.invoke(); idle(); nothingWaits()
    }

    @Test fun anAnswerThatWasOnTheScreenIsThereToo() { fix("שלם", "שלום"); until("the answer") { says("שלום") }; close(); reopen(); assertNotNull(chip("התשובה מוכנה")); tools(); assertTrue(says("שלום")); tap("סגור"); close(); reopen(); nothingWaits() }

    @Test fun aFaultIsSaidToo() { srv.status = 500; fix("שלם", ""); close(); until("the request") { srv.requests > 0 }; Thread.sleep(300); idle(); reopen(); tapChip("לא הצליחה"); assertTrue(els().any { it is PanelEl.Btn && it.label == "נסה שוב" }); close(); reopen(); assertNull("read once", chip("לא הצליחה")) }

    @Test fun anAnswerIsNotShownInAnotherChatOrApp() {
        srv.delayMs = 300; fix("סוד קטן", "הסוד שלי"); leave(); fun clean() { nothingWaits(); tools(); assertFalse(says("הסוד")); assertTrue(els().none { it is PanelEl.Loading }) }
        enter(info("com.example.mail"), ""); clean(); until("the request") { srv.requests == 1 }; Thread.sleep(500); idle(); clean(); leave()
        enter(chat, ""); clean(); leave(); enter(chat, "משהו אחר"); clean(); leave(); enter(info("com.example.chat", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD), "סוד קטן"); clean(); leave()
        enter(chat, "סוד קטן"); tapChip("התשובה מוכנה"); tap("החל על הטקסט"); assertEquals("הסוד שלי", ic.editable.toString())
    }

    @Test fun anAnswerToAQuestionInAnEmptyFieldIsOfferedWithoutWords() {
        srv.delayMs = 200; reply("פריז"); question("מה הבירה"); strip().first { it.label == "שאל" }.action!!.invoke(); leave(); until("the request") { srv.requests == 1 }; Thread.sleep(400); idle()
        enter(chat, ""); assertEquals("התשובה מוכנה", chip("התשובה מוכנה")!!.label); tools(); assertFalse("only after a tap on it", says("פריז")); svc.showContentForTest("KEYS"); idle(); tapChip("התשובה מוכנה"); assertTrue(says("פריז")); tap("הכנס"); assertEquals("פריז", ic.editable.toString())
    }

    @Test fun privateModeKeepsNoAnswer() {
        srv.delayMs = 200; Prefs(app).incognito = true; idle(); fix("שלם", "שלום"); until("the request") { srv.requests == 1 }; close(); Thread.sleep(400); idle(); reopen(); nothingWaits(); tools(); assertFalse(says("שלום"))
    }

    @Test fun cancelStopsTheRequestItself() {
        // A server that says when the line is cut.
        val s = java.net.ServerSocket(0); val cut = java.util.concurrent.CountDownLatch(1); val asked = java.util.concurrent.CountDownLatch(1)
        Thread { try { s.accept().use { c -> val i = c.getInputStream(); val b = ByteArray(8192); i.read(b); asked.countDown(); while (i.read(b) >= 0) { }; cut.countDown() } } catch (_: Exception) { cut.countDown() } }.apply { isDaemon = true }.start()
        svc.aiForTest().claudeBase = "http://127.0.0.1:${s.localPort}"; fix("שלם", ""); until("the request") { asked.count == 0L }; Thread.sleep(100); assertEquals("still open", 1L, cut.count)
        tap("ביטול"); assertTrue("the line to the server is closed", cut.await(5, java.util.concurrent.TimeUnit.SECONDS)); idle(500); assertTrue(els().none { it is PanelEl.Loading || it is PanelEl.Btn && it.label == "נסה שוב" }); s.close()
    }
}
