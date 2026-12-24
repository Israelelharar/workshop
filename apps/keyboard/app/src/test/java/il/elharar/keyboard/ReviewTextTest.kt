package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.util.Base64
import android.view.View
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket
import java.time.Duration

/** Faults found in review: each of these failed before its fix (level: JVM behavior with a fake server and field). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReviewTextTest : TextFeatureBase() {
    private val key = "sk-ant-api03-abcdefgh1234"
    private fun close() { svc.onFinishInputView(false) }
    private fun reopen() { svc.onStartInputView(info, false); idle() }
    private fun came(n: Int) { until { srv.requests == n }; Thread.sleep(srv.delayMs + 250); idle(100) }

    // ---------- keys never leave ----------

    @Test fun aKeyWrittenInTheWishForAChangeIsNotSent() {
        start("ברכה"); open(); says("ארוך"); tap("תודה"); answered(); assertEquals(1, srv.requests)
        tap("לשנות משהו…"); write("תוסיף $key"); Thread.sleep(200); idle(200)
        assertEquals("the wish goes in the instructions, and is checked as well", 1, srv.requests)
        assertTrue(bodies().toString(), bodies().any { it.contains("מפתח") }); assertNull("it would only be stopped again", btn("נסה שוב"))
    }

    @Test fun aKeyInTheWritingStyleIsNotSent() {
        start("שלום") { it.styleProfile = "קצר $key" }; svc.openToolsForTest(); idle(); tap(AiAction.IMPROVE.label); answered()
        assertTrue(bodies().any { it.contains("מפתח") }); silent()
    }

    // ---------- answers are not lost ----------

    @Test fun anAnswerThatCameWhileTheKeyboardWasClosedComesFirst() {
        start("שלום"); open(); says("אהוי"); srv.delayMs = 200; tap("כמו שודד ים"); close(); came(1); reopen()
        open(); assertNotNull("nobody saw it yet", btn("החל על הטקסט")); tap("החל על הטקסט"); assertEquals("אהוי", text())
    }

    @Test fun aFailureThatCameWhileTheKeyboardWasClosedIsTold() {
        start("שלום"); open(); srv.status = 529; srv.reply = "{}"; srv.delayMs = 200; tap("כמו שודד ים"); close(); came(1); reopen()
        open(); assertTrue(bodies().toString(), bodies().any { it.contains("השרת עמוס") })
        close(); reopen(); open(); assertNotNull("told once", btn("כמו שודד ים"))
    }

    @Test fun anAnswerOnItsWayIsKeptWhenRepliesAreOpened() {
        start("שלום"); clip("מתי נפגשים?"); open(); says("אהוי"); srv.delayMs = 200; tap("כמו שודד ים")
        svc.openToolsForTest(); idle(); tap("3 תשובות"); assertNotNull(btn("כן, 3 תשובות")); came(1)
        assertNotNull("not pushed aside", btn("כן, 3 תשובות")); tap("ביטול")
        assertNotNull("paid for, so it is kept", btn("התשובה האחרונה")); tap("התשובה האחרונה"); tap("החל על הטקסט"); assertEquals("אהוי", text())
    }

    @Test fun codeWithNothingToFixIsNotReplacedByTheExplanation() {
        start("print(1)"); open(); says("הקוד תקין, אין מה לתקן."); tap("תקן קוד"); answered()
        assertNull(btn("החל על הטקסט")); assertNull(btn("הכנס")); assertNotNull(btn("העתק")); assertEquals("print(1)", text())
        tap("סגור"); says("```python\nprint(2)\n```\nתוקן"); tap("תקן קוד"); answered(); tap("החל על הטקסט"); assertEquals("print(2)", text())
    }

    @Test fun aScreenReaderIsToldThatTheAnswerCame() {
        val said = ArrayList<String>(); start("שלום")
        shadowOf(app.getSystemService(android.view.accessibility.AccessibilityManager::class.java)).setEnabled(true)
        object : android.widget.FrameLayout(app) { override fun requestSendAccessibilityEvent(c: View, e: android.view.accessibility.AccessibilityEvent): Boolean {
            if (e.eventType == android.view.accessibility.AccessibilityEvent.TYPE_ANNOUNCEMENT) said += e.text.joinToString(); return true } }.addView(root)
        svc.panelForTest().accessibilityNodeProvider
        open(); says("אהוי"); tap("כמו שודד ים"); assertTrue("not while waiting", said.isEmpty()); answered(); assertEquals(listOf("התשובה מוכנה: אהוי"), said)
        said.clear(); tap("סגור"); srv.status = 529; tap("כמו שודד ים"); answered(); assertTrue(said.toString(), said.single().contains("השרת עמוס"))
        said.clear(); tap("נסה שוב"); tap("ביטול"); assertTrue(said.toString(), said.isEmpty())
    }

    // ---------- what is written on the strip stays there ----------

    private fun line() = svc.stripForTest().first { it.style == BarStyle.FIELD }.label
    private fun ask() { start("טקסט בשיחה"); open(); tap("כפתור חדש"); svc.onText("קצר עם חיוך"); idle() }

    @Test fun anEmojiForTheStripDoesNotLandInTheChat() {
        ask(); svc.showContentForTest("EMOJI"); idle(); svc.onEmoji("😊"); idle()
        assertEquals("טקסט בשיחה", text()); assertEquals("קצר עם חיוך😊", line())
        svc.onEmojiDelete(); idle(); assertEquals("a whole emoji", "קצר עם חיוך", line()); assertEquals("טקסט בשיחה", text())
        svc.onPhrase("(^_^)", true); idle(); assertEquals("טקסט בשיחה", text()); assertTrue(line().contains("^_^"))
    }

    @Test fun aSlideFromDeleteWorksOnTheStripAndNotOnTheChat() {
        ask(); svc.onDeleteSwipe(1); svc.onDeleteSwipe(2); svc.onDeleteSwipeEnd(true); idle()
        assertEquals("טקסט בשיחה", text()); assertEquals("קצר", line().trim())
        svc.onDeleteSwipe(1); svc.onDeleteSwipeEnd(false); idle(); assertEquals("slid back", "קצר", line().trim()); assertEquals("טקסט בשיחה", text())
        svc.onCursorDrag(3); idle(); assertTrue("the cursor in the chat stays", ic.keys.isEmpty())
    }

    @Test fun aWordCanBeSlidOnTheStrip() {
        ask(); svc.suggesterForTest().hebrew = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST)); root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        svc.keyboardForTest().keyWidthPx()
        val at = "שלום".map { c -> svc.keyboardForTest().keys.firstOrNull { it.key.label == c.toString() }?.rect ?: throw AssertionError("$c in " + svc.keyboardForTest().keys.map { it.key.label }) }
        svc.onGlide(at.zipWithNext().flatMap { (a, b) -> (0..12).map { i -> android.graphics.PointF(a.centerX() + (b.centerX() - a.centerX()) * i / 12, a.centerY() + (b.centerY() - a.centerY()) * i / 12) } })
        until { line() != "קצר עם חיוך" }; assertEquals("קצר עם חיוך שלום", line()); assertEquals("טקסט בשיחה", text())
    }

    // ---------- the request itself ----------

    private fun wait(ok: () -> Boolean) { val end = System.currentTimeMillis() + 6000; while (!ok() && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); Thread.sleep(5) }; assertTrue("in time", ok()) }
    private fun client(base: String) = AiClient(Prefs(app).apply { aiEnabled = true; aiProvider = AiProvider.CLAUDE; photoAi = true }, SecureStore(app)).apply { testKey = "k"; claudeBase = base; geminiBase = base }

    @Test fun aRequestIsNotSentAgainBySilentRetries() = ServerSocket(0).use { s ->
        // The line drops after the provider got the request: sending it again would be paid twice.
        var got = 0
        Thread { while (!s.isClosed) try { s.accept().use { so -> so.soTimeout = 300; val i = so.getInputStream(); val b = ByteArray(9000); var n = 0; try { while (true) { val r = i.read(b); if (r < 0) break; n += r } } catch (_: Exception) { }; if (n > 0) got++ } } catch (_: Exception) { } }.apply { isDaemon = true }.start()
        var err: String? = null; client("http://127.0.0.1:${s.localPort}").photo("חתול", null, "1:1", false, { true }) { _, e -> err = e }
        wait { err != null }; Thread.sleep(500); assertEquals(1, got); assertTrue(err!!, err!!.contains("החיבור לשרת נכשל"))
    }

    @Test fun shortMemoryDuringARequestIsToldAndNotACrash() {
        val before = Thread.getDefaultUncaughtExceptionHandler(); var crash: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, e -> crash = e }
        try {
            srv.type = "text/event-stream"; srv.reply = "event: x\ndata: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"a\"}}\n\n"
            var err: String? = null
            client(srv.base).make(AiAsk("s", "u", progress = { }, partial = { throw OutOfMemoryError("test") }), { true }) { _, e -> err = e }
            wait { err != null || crash != null }; assertNull("the whole keyboard would close", crash); assertTrue(err!!, err!!.contains("זיכרון"))
        } finally { Thread.setDefaultUncaughtExceptionHandler(before) }
    }
}

/** The same for pictures by Google (against a fake server; Google itself was not asked). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = TestApp::class)
class ReviewPhotoTest {
    private val app = org.robolectric.RuntimeEnvironment.getApplication()
    private fun idle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); Thread.sleep(5) }
    private fun until(ok: () -> Boolean) { val end = System.currentTimeMillis() + 6000; while (!ok() && System.currentTimeMillis() < end) idle(); assertTrue("in time", ok()) }
    private fun picture(): String { val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888); Canvas(b).drawColor(0xFF3355AA.toInt()); val o = ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.PNG, 100, o)
        return """{"steps":[{"type":"model_output","content":[{"type":"image","data":"${Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)}"}]}]}""" }
    /** Slow work waits here until the test lets it go, as if on another thread. */
    private class Host(c: android.content.Context) : FakeHost(c) {
        val slow = ArrayList<() -> Unit>(); var hold = false; val said = ArrayList<String>()
        override fun <T> work(slow: () -> T?, done: (T?) -> Unit) { val job = { done(slow()) }; if (hold) this.slow += job else job() }
        override fun toast(s: String) { said += s }
        override fun refresh(f: Feature) { shown = f.panel() }
        fun go() { val l = ArrayList(slow); slow.clear(); l.forEach { it() } }
        fun says() = shown.filterIsInstance<PanelEl.Body>().joinToString { it.text }
        val busy get() = shown.any { it is PanelEl.Loading }
    }
    private fun host(srv: FakeAiServer) = Host(app).apply { prefs.sp.edit().clear().commit(); prefs.aiEnabled = true; prefs.photoAi = true; ai.testKey = "k"; ai.geminiBase = srv.base; srv.reply = picture() }
    private fun Host.want(s: String) { tap("מה ליצור?"); prompt!!.onDone(s) }

    @Test fun aPictureIsOpenedAndSavedOffTheMainThread() = FakeAiServer().use { srv ->
        val h = host(srv); val f = PhotoFeature(h); h.open(f); h.want("חתול"); until { srv.requests == 1 && h.has("שלח") }
        h.hold = true; h.tap("עוד אחת"); h.go(); until { h.slow.isNotEmpty() }; assertTrue("still waiting while it is being opened", h.busy); h.go(); assertTrue(h.has("שלח"))
        // Making it small enough to send for a change is slow as well.
        h.tap("שנה"); h.prompt!!.onDone("עם כובע"); assertEquals(1, h.slow.size); assertEquals(2, srv.requests); assertTrue(h.busy)
        h.go(); until { srv.requests == 3 && h.slow.isNotEmpty() }; h.go(); assertTrue(h.has("שלח"))
    }

    @Test fun cancellingAtAnyMomentKeepsThePictureThatWasThere() = FakeAiServer().use { srv ->
        val h = host(srv); val f = PhotoFeature(h); h.open(f); h.want("חתול"); until { h.has("שלח") }
        h.hold = true; h.tap("שנה"); h.prompt!!.onDone("עם כובע"); h.tap("ביטול"); h.go(); repeat(20) { idle() }
        assertEquals("cancelled before it was sent", 1, srv.requests); assertTrue(h.has("שלח"))
        srv.delayMs = 200; h.hold = false; h.tap("עוד אחת"); h.tap("ביטול"); assertTrue(h.has("שלח")); repeat(60) { idle() }; assertTrue(h.has("שלח")); assertFalse(h.busy)
    }

    @Test fun aPictureWhoseFileWasClearedIsStillSent() = FakeAiServer().use { srv ->
        val h = host(srv); val f = PhotoFeature(h); h.open(f); h.want("חתול"); until { h.has("שלח") }
        File(app.cacheDir, "images").listFiles()!!.forEach { it.delete() } // Android, or our own cleaning after an hour
        h.tap("שלח"); assertTrue("the chat would get a broken picture", h.sent!!.isFile && h.sent!!.length() > 0)
    }

    @Test fun aRefusedRequestDoesNotSendTheUserToASettingThatIsNotThere() = FakeAiServer().use { srv ->
        val h = host(srv); val f = PhotoFeature(h); h.open(f); srv.reply = "{}"
        srv.status = 400; h.want("חתול"); until { h.has("נסה שוב") }; assertTrue(h.says(), h.says().contains("לנסח אחרת")); assertFalse(h.says(), h.says().contains("מודל"))
        srv.status = 404; h.tap("נסה שוב"); until { srv.requests == 2 && h.has("נסה שוב") }; assertFalse(h.says(), h.says().contains("בהגדרות"))
    }

    @Test fun aPictureThatDoesNotOpenIsTold() = FakeAiServer().use { srv ->
        val h = host(srv); val f = PhotoFeature(h); h.open(f); srv.reply = """{"steps":[{"type":"model_output","content":[{"type":"image","data":"AAAA"}]}]}"""
        h.want("חתול"); until { h.has("נסה שוב") }; assertTrue(h.says(), h.says().contains("לא נפתחה"))
        srv.reply = """{"steps":[{"type":"model_output","content":[{"type":"image","data":"%%%A"}]}]}"""; h.tap("נסה שוב"); until { srv.requests == 2 && h.has("נסה שוב") }; assertFalse(h.says(), h.says().contains("Exception"))
    }

    @Test fun theChosenStyleIsReadAloud() = FakeAiServer().use { srv ->
        val h = host(srv); h.open(PhotoFeature(h)); h.tap("ציור שמן")
        val on = h.shown.filterIsInstance<PanelEl.Btn>().filter { it.on != null }; assertEquals(5, on.size); assertEquals(listOf("ציור שמן"), on.filter { it.on == true }.map { it.label })
        assertNotNull(JSONObject(srv.reply))
    }
}
