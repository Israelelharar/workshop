package il.elharar.keyboard

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.ConsoleMessage
import android.webkit.JsResult
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.widget.EditText
import android.widget.TextView
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

private val app get() = RuntimeEnvironment.getApplication()
private fun idle(ms: Long = 60) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
private fun until(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 8000; while (!ok() && System.currentTimeMillis() < end) { idle(); Thread.sleep(10) }; assertTrue("waited for: $what", ok()) }

/** Small apps: storing, making with a fake server, running behind the walls (level: JVM behavior; the browser itself is a shadow here, see scripts/apps). */
@RunWith(RobolectricTestRunner::class)
class SmallAppsTest {
    private lateinit var srv: FakeAiServer

    private fun page(name: String, body: String = "<button>לחץ</button>", icon: String = "🥤") =
        "<!DOCTYPE html>\n<html lang=\"he\" dir=\"rtl\"><head><title>$name</title><meta name=\"app-icon\" content=\"$icon\"><meta name=\"theme-color\" content=\"#0a7\"></head><body>$body<script>let a=1</script></body></html>"

    /** An answer that comes in pieces, as Claude sends it. */
    private fun stream(text: String, stop: String = "end_turn") = text.chunked(50).joinToString("") {
        "data: " + JSONObject().put("type", "content_block_delta").put("delta", JSONObject().put("type", "text_delta").put("text", it)) + "\n\n" } +
        "data: " + JSONObject().put("type", "message_delta").put("delta", JSONObject().put("stop_reason", stop)) + "\n\n"

    @Before fun setUp() {
        app.getSharedPreferences("settings", 0).edit().clear().commit()
        File(app.filesDir, "apps").deleteRecursively(); Unsent.forget()
        srv = FakeAiServer(); srv.type = "text/event-stream"
        Prefs(app).apply { aiEnabled = true; aiProvider = AiProvider.CLAUDE }
        AppMaker.client = { AiClient(Prefs(it), SecureStore(it)).apply { testKey = "k"; claudeBase = srv.base } }
    }
    @After fun down() { AppMaker.clear(app); AppMaker.client = { AiClient(Prefs(it), SecureStore(it)) }; srv.close() }

    private fun Activity.all() = views(window.decorView)
    private fun Activity.texts() = all().filterIsInstance<TextView>().filter { it.isShown || true }.map { it.text.toString() }
    private fun press(vs: List<View>, label: String) {
        val v = vs.first { (it as? TextView)?.text?.toString() == label || it.contentDescription?.toString() == label }
        generateSequence(v) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick(); idle()
    }
    private fun Activity.tap(label: String) = press(all(), label)
    private fun sheet() = ShadowDialog.getLatestDialog() as Sheet
    private fun sheetTap(label: String) = press(views(sheet().window!!.decorView), label)
    private fun maker(i: Intent = AppsActivity.intent(app)): ActivityController<AppsActivity> = Robolectric.buildActivity(AppsActivity::class.java, i).setup().also { idle() }
    private fun run(id: String): ActivityController<RunActivity> = Robolectric.buildActivity(RunActivity::class.java, RunActivity.intent(app, id)).setup().also { idle() }
    private fun RunActivity.web() = all().filterIsInstance<WebView>().single()
    private fun RunActivity.loadedHtml() = shadowOf(web()).lastLoadDataWithBaseURL

    // ---------- the answer ----------

    @Test fun findsTheFileInWhateverTheModelWrote() {
        val p = page("מים")
        assertEquals(p, AppCode.fromAnswer(p))
        assertEquals(p, AppCode.fromAnswer("הנה האפליקציה:\n```html\n$p\n```\nבהצלחה!"))
        assertEquals("<style>p{}</style><p>שלום לכולם כאן</p>", AppCode.fromAnswer("```html\n<style>p{}</style><p>שלום לכולם כאן</p>```"))
        assertNull("only words", AppCode.fromAnswer("אני לא יכול לבנות את זה, אבל אפשר לנסות משהו אחר לגמרי."))
        assertNull("cut in the script", AppCode.fromAnswer(p.substringBefore("</script>")))
        assertEquals("מים", AppCode.title(p)); assertEquals("🥤", AppCode.icon(p)); assertEquals(0xFF00AA77.toInt(), AppCode.color(p, "x"))
        assertEquals("✨", AppCode.icon(page("x", icon = "abc"))); assertEquals("✨", AppCode.icon("<p>"))
        assertEquals("one emoji, also one of several parts", "👨‍👩‍👧", AppCode.icon(page("x", icon = "👨‍👩‍👧🎉")))
        assertEquals("אפליקציה", AppCode.title("<p>")); assertEquals("א & ב", AppCode.title("<title> א &amp;\n ב </title>"))
    }

    // ---------- storage ----------

    @Test fun keepsFiveVersionsAndGoesBack() {
        val a = AppStore.create(app, page("אחת"), "ראשון")
        for (i in 2..4) AppStore.addVersion(app, a.id, page("גרסה $i"), "שינוי $i")
        assertTrue(AppStore.useVersion(app, a.id, 1))
        assertEquals("the page of the old version", page("אחת"), AppStore.html(app, AppStore.find(app, a.id)!!))
        for (i in 5..8) AppStore.addVersion(app, a.id, page("גרסה $i"), "שינוי $i")
        val b = AppStore.find(app, a.id)!!
        assertEquals(8, b.version); assertEquals(listOf(4, 5, 6, 7, 8), b.versions.map { it.n }); assertEquals("גרסה 8", b.name)
        assertEquals("nothing else is left on the phone", 6, File(app.filesDir, "apps/${a.id}").list()!!.size)
        assertFalse(AppStore.useVersion(app, a.id, 2)); assertEquals("שינוי 8", b.versions.last().note)
        // The version that is open is never the one that is dropped.
        AppStore.useVersion(app, a.id, 4); assertTrue(AppStore.addVersion(app, a.id, page("ט"), "9").versions.any { it.n == 4 })
    }

    @Test fun aNameTheUserGaveStays() {
        val a = AppStore.create(app, page("אחת"), "ראשון")
        assertTrue(AppStore.rename(app, a.id, "  השם\u202e שלי \n")); AppStore.addVersion(app, a.id, page("אחר"), "ש")
        assertEquals("השם שלי", AppStore.find(app, a.id)!!.name); assertFalse(AppStore.rename(app, a.id, "  "))
    }

    @Test fun aReadyMadeAppThatIsChangedBecomesTheUsersAndComesBackWhenDeleted() {
        assertEquals(5, AppStore.ready(app).size); assertTrue(AppStore.mine(app).isEmpty())
        val t = AppStore.addVersion(app, "tip", page("טיפ חדש"), "כחול")
        assertEquals("the same id, so the saved data stays", "tip", t.id); assertEquals(listOf(1, 2), t.versions.map { it.n })
        assertEquals(4, AppStore.ready(app).size); assertEquals("tip", AppStore.mine(app).single().id)
        AppStore.useVersion(app, "tip", 1); assertTrue(AppStore.html(app, AppStore.find(app, "tip")!!)!!.contains("כמה יצא החשבון"))
        AppStore.delete(app, "tip"); assertEquals(5, AppStore.ready(app).size); assertTrue(AppStore.find(app, "tip")!!.ready)
        assertEquals("its data still has to go", listOf("tip"), AppStore.takeWipes(app)); assertTrue(AppStore.takeWipes(app).isEmpty())
    }

    @Test fun limitsAndBadIds() {
        repeat(AppStore.MAX_APPS) { AppStore.create(app, page("$it"), "") }
        try { AppStore.create(app, page("עוד"), ""); throw AssertionError("too many") } catch (_: AppStore.Full) { }
        AppStore.delete(app, AppStore.mine(app)[0].id)
        try { AppStore.create(app, "x".repeat(AppStore.MAX_HTML + 1), ""); throw AssertionError("too big") } catch (_: AppStore.TooBig) { }
        for (bad in listOf("../../shared_prefs/secure", "", "a/b", "A", "nothing", "x".repeat(40), null)) assertNull("$bad", AppStore.find(app, bad))
        val a = AppStore.mine(app)[0]; File(app.filesDir, "apps/${a.id}/meta.json").writeText("{broken"); assertNull(AppStore.find(app, a.id)); AppStore.mine(app)
    }

    @Test fun theListOfReadyMadeAppsIsTrue() {
        assertEquals(AppStore.READY.map { "${it.id}.html" }.toSet(), app.assets.list("apps")!!.toSet())
        for (r in AppStore.READY) {
            val h = AppStore.html(app, r)!!
            assertEquals(r.name, AppCode.title(h)); assertEquals(r.icon, AppCode.icon(h)); assertEquals(r.color, AppCode.color(h, r.id)); assertEquals(h.trim(), AppCode.fromAnswer(h))
            assertFalse("${r.id} has an outside address", Regex("https?://|src=|href=|@import|url\\(").containsMatchIn(h))
            assertTrue("${r.id}: ${h.length}", h.length < 14_000)
        }
    }

    // ---------- the whole way ----------

    @Test fun fromAWishToAnAppToAChangeAndBack() {
        srv.reply = stream(page("כוסות מים")); srv.delayMs = 500 // time to look at "is being built"
        val c = maker(); val a = c.get()
        assertTrue("nothing is sent before the tap", srv.requests == 0)
        a.all().filterIsInstance<EditText>().single().setText("סופר כוסות מים"); a.tap("לבנות")
        assertTrue(a.texts().contains("האפליקציה שלך נבנית")); assertTrue("can be cancelled", a.texts().contains("ביטול"))
        until("the app") { AppStore.mine(app).isNotEmpty() && AppMaker.job == null }
        val sent = JSONObject(srv.body)
        assertTrue(sent.getBoolean("stream")); assertEquals(32_000, sent.getInt("max_tokens")); assertTrue(sent.getString("system").contains("<!DOCTYPE html>"))
        assertTrue(sent.getJSONArray("messages").getJSONObject(0).getString("content").contains("סופר כוסות מים")); assertEquals(1, srv.requests)
        val m = AppStore.mine(app).single(); assertEquals("כוסות מים", m.name); assertTrue(m.fresh)
        val i = shadowOf(a).nextStartedActivity; assertEquals("it opens by itself", RunActivity::class.java.name, i.component!!.className); assertEquals(m.id, i.data!!.schemeSpecificPart)

        // Open it.
        val r = run(m.id); val run = r.get()
        assertEquals("https://app-${m.id}.invalid/", run.loadedHtml().baseUrl); assertEquals(SafeWeb.wrap(page("כוסות מים")), run.loadedHtml().data)
        run.loaded(); until("used") { !AppStore.find(app, m.id)!!.fresh }

        // Ask for a change.
        run.tap("שנה משהו"); (sheet().findViewById<EditText>(RunActivity.R_CHANGE)).setText("כפתור כחול"); sheetTap("לשנות")
        val w = shadowOf(run).nextStartedActivity; assertEquals(AppsActivity::class.java.name, w.component!!.className)
        srv.reply = stream(page("כוסות מים", "<button style=color:blue>לחץ</button>"))
        val b = maker(w); assertTrue(b.get().texts().contains("משנה את האפליקציה"))
        until("the change") { AppStore.find(app, m.id)!!.version == 2 && AppMaker.job == null }
        assertTrue("the present code goes along", JSONObject(srv.body).getString("system").contains(page("כוסות מים"))); assertTrue(srv.body.contains("כפתור כחול"))
        r.newIntent(shadowOf(b.get()).nextStartedActivity); idle()
        assertTrue("the open app shows the new version", run.loadedHtml().data.contains("color:blue"))

        // And back.
        run.tap("תפריט"); sheetTap("חזרה לגרסה קודמת"); sheetTap("סופר כוסות מים")
        assertFalse(run.loadedHtml().data.contains("color:blue")); assertEquals(1, AppStore.find(app, m.id)!!.version)
        assertEquals("both are kept", 2, AppStore.find(app, m.id)!!.versions.size); assertEquals(2, srv.requests)
    }

    @Test fun theAppIsSavedAlsoWhenTheScreenIsClosed() {
        srv.delayMs = 300; srv.reply = stream(page("ברקע"))
        val c = maker(); c.get().all().filterIsInstance<EditText>().single().setText("משהו נחמד"); c.get().tap("לבנות")
        c.pause().stop().destroy()
        until("saved") { AppStore.mine(app).isNotEmpty() }
        val a = maker().get(); idle()
        assertTrue(a.texts().contains("ברקע")); assertTrue("a mark on the new one", a.texts().contains("חדשה")); assertNull(AppMaker.job); assertNull("it waits in the list", shadowOf(a).nextStartedActivity)
    }

    @Test fun theUserCanLookAroundWhileItIsMadeAndHearsOfAFailure() {
        srv.delayMs = 500; srv.type = "application/json"; srv.status = 529; srv.reply = "{}"
        val a = maker().get(); a.all().filterIsInstance<EditText>().single().setText("שעון חול"); a.tap("לבנות"); @Suppress("DEPRECATION") a.onBackPressed(); idle()
        assertTrue("the list, with a line about the work", a.texts().any { it.startsWith("האפליקציה נבנית") } && a.texts().contains("מוכנות לשימוש"))
        until("the failure") { a.texts().contains("הפעם זה לא הצליח") }
    }

    @Test fun aFailureKeepsTheWordsAndTriesAgain() {
        srv.type = "application/json"; srv.status = 529; srv.reply = "{}"
        val a = maker().get(); a.all().filterIsInstance<EditText>().single().setText("טיימר לביצים"); a.tap("לבנות")
        until("the error") { AppMaker.job?.error != null }; idle()
        assertTrue(a.texts().toString(), a.texts().any { it.contains("השרת עמוס") }); assertTrue(a.texts().contains("טיימר לביצים"))
        srv.type = "text/event-stream"; srv.status = 200; srv.reply = stream("סליחה, זה לא אפשרי."); a.tap("נסה שוב")
        until("no app in the answer") { AppMaker.job?.error?.contains("לא יצאה אפליקציה") == true }; idle()
        srv.reply = stream(page("ביצים")); a.tap("נסה שוב")
        until("the app") { AppStore.mine(app).singleOrNull()?.name == "ביצים" }
        assertTrue(srv.body.contains("טיימר לביצים"))
    }

    @Test fun aRequestThatWasCutByThePhoneWaitsForATap() {
        AppStore.savePending(app, "NEW", "שעון יפה", null)
        val a = maker().get()
        assertTrue(a.texts().any { it.contains("נקטעה") }); assertTrue(a.texts().contains("שעון יפה")); idle(500); assertEquals("nothing goes by itself", 0, srv.requests)
        a.tap("לשנות את הטקסט"); assertEquals("שעון יפה", a.all().filterIsInstance<EditText>().single().text.toString()); assertNull(AppStore.pending(app))
    }

    @Test fun cancelSavesNothingAndGivesTheTextBack() {
        srv.delayMs = 400; srv.reply = stream(page("מאוחר"))
        val a = maker().get(); a.all().filterIsInstance<EditText>().single().setText("לא צריך"); a.tap("לבנות"); a.tap("ביטול")
        repeat(60) { idle(20); Thread.sleep(10) }
        assertTrue(AppStore.mine(app).isEmpty()); assertEquals("לא צריך", a.all().filterIsInstance<EditText>().single().text.toString()); assertNull(shadowOf(a).nextStartedActivity)
    }

    @Test fun nothingIsSentWithoutAiOrWithAKeyInTheText() {
        val a = maker().get(); val box = a.all().filterIsInstance<EditText>().single()
        a.tap("רעיון: טיימר"); assertTrue("an idea only fills the box", box.text.contains("טיימר")); assertNull(AppMaker.job)
        Prefs(app).aiEnabled = false; a.tap("לבנות"); assertTrue(ShadowDialog.getLatestDialog() is Sheet); assertNull(AppMaker.job)
        Prefs(app).aiEnabled = true; box.setText("מחשבון עם " + "sk-" + "ant-abcdefgh12345678"); a.tap("לבנות"); idle()
        assertTrue(AppMaker.job!!.error!!.contains("מפתח")); assertEquals(0, srv.requests)
        AppMaker.clear(app)
        val leaky = AppStore.create(app, page("סוד", "<p>" + "sk-" + "ant-abcdefgh12345678</p>"), ""); AppMaker.start(app, AppMaker.Kind.CHANGE, "שנה", leaky.id); idle()
        assertTrue(AppMaker.job!!.error!!.contains("מפתח")); assertEquals(0, srv.requests)
    }

    // ---------- the walls ----------

    private fun request(url: String, tap: Boolean = true) = object : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(url); override fun isForMainFrame() = true; override fun isRedirect() = false
        override fun hasGesture() = tap; override fun getMethod() = "GET"; override fun getRequestHeaders() = emptyMap<String, String>()
    }

    @Test fun thePageCanReachNothing() {
        val m = AppStore.create(app, page("מוגן"), ""); val a = run(m.id).get(); val w = a.web(); val s = w.settings
        assertTrue(s.javaScriptEnabled && s.domStorageEnabled); assertTrue(s.blockNetworkLoads)
        assertFalse(s.allowFileAccess || s.allowContentAccess || s.allowFileAccessFromFileURLs || s.allowUniversalAccessFromFileURLs || s.supportMultipleWindows() || s.javaScriptCanOpenWindowsAutomatically)
        assertTrue(s.mediaPlaybackRequiresUserGesture)
        val c = shadowOf(w).webViewClient; val ch = shadowOf(w).webChromeClient!!
        for (u in listOf("https://example.com/x.js", "http://192.168.1.1/", "https://app-${m.id}.invalid/favicon.ico", "file:///data/data/x", "content://media/external", "ftp://x/y", "wss://example.com")) {
            val r = c.shouldInterceptRequest(w, request(u)); assertNotNull(u, r); assertEquals(u, 0, r!!.data.readBytes().size); assertEquals(403, r.statusCode)
            assertTrue("no way out to $u", c.shouldOverrideUrlLoading(w, request(u)))
        }
        val again = c.shouldInterceptRequest(w, request("https://app-${m.id}.invalid/"))!!
        assertEquals("the page may load itself again", a.loadedHtml().data, String(again.data.readBytes())); assertEquals(SafeWeb.POLICY, again.responseHeaders["Content-Security-Policy"])
        for (u in listOf("intent://x#Intent;end", "tel:123", "market://details?id=x", "data:text/html,hi")) assertTrue(u, c.shouldOverrideUrlLoading(w, request(u)))
        assertNull("the page's own pictures", c.shouldInterceptRequest(w, request("data:image/png;base64,AA")))
        assertNull(shadowOf(a).nextStartedActivity)
        var denied = false
        ch.onPermissionRequest(object : android.webkit.PermissionRequest() { override fun getOrigin() = Uri.EMPTY; override fun getResources() = arrayOf(RESOURCE_AUDIO_CAPTURE); override fun grant(r: Array<out String>?) = throw AssertionError("granted"); override fun deny() { denied = true } }); assertTrue(denied)
        ch.onGeolocationPermissionsShowPrompt("x") { _, allow, _ -> assertFalse(allow) }; assertFalse(ch.onCreateWindow(w, false, true, null))
        var files: Array<Uri>? = arrayOf(); ch.onShowFileChooser(w, { files = it }, null); assertNull(files)
        // Every program that could look inside has nothing to hold on to.
        val policy = a.loadedHtml().data; assertTrue(policy.indexOf("Content-Security-Policy") in 0..80); assertTrue(policy.indexOf("Content-Security-Policy") < policy.indexOf("<html"))
    }

    @Test fun nothingOfTheAppStandsBeforeThePolicy() {
        val evil = "<script>first()</script><html><head><meta http-equiv=\"Content-Security-Policy\" content=\"default-src *\">"
        val w = SafeWeb.wrap(evil); assertTrue(w.indexOf("default-src 'none'") < w.indexOf("first()")); assertEquals("line numbers stay", 0, w.substringBefore(evil).count { it == '\n' })
    }

    /** The framework's own result object; its constructor is hidden. [heard] counts the answers the page got. */
    private fun <T : JsResult> answer(cls: Class<T>, heard: () -> Unit): T {
        val rc = Class.forName("android.webkit.JsResult\$ResultReceiver")
        val p = java.lang.reflect.Proxy.newProxyInstance(rc.classLoader, arrayOf(rc)) { _, _, _ -> heard(); null }
        return cls.getConstructor(rc).newInstance(p)
    }

    @Test fun questionsOfThePageAreHebrewSheetsAndAlwaysGetAnAnswer() {
        val a = run("list").get(); val w = a.web(); val ch = shadowOf(w).webChromeClient!!; var heard = 0; val said = JsResult::class.java.getMethod("getResult")
        val c1 = answer(JsResult::class.java) { heard++ }; assertTrue(ch.onJsConfirm(w, "", "לנקות הכול?", c1)); idle()
        assertTrue(views(sheet().window!!.decorView).any { (it as? TextView)?.text?.toString() == "לנקות הכול?" }); sheetTap("כן"); assertEquals(1, heard); assertEquals(true, said.invoke(c1))
        val c2 = answer(JsResult::class.java) { heard++ }; ch.onJsConfirm(w, "", "?", c2); idle(); sheet().cancel(); idle(400); assertTrue("closed without a choice = no", shadowOf(c2).wasCancelled())
        val p = answer(android.webkit.JsPromptResult::class.java) { heard++ }; ch.onJsPrompt(w, "", "איך קוראים לך?", "אורח", p); idle()
        views(sheet().window!!.decorView).filterIsInstance<EditText>().single().setText("חבר"); sheetTap("אישור"); assertEquals("חבר", android.webkit.JsPromptResult::class.java.getMethod("getStringResult").invoke(p))
        repeat(4) { ch.onJsAlert(w, "", "עוד פעם", answer(JsResult::class.java) { heard++ }); idle(); if (it < 3) sheetTap("הבנתי") }
        sheetTap("עצירה"); assertTrue("a page that never stops asking can be stopped", a.isFinishing); assertEquals("two answers and three alerts", 5, heard)
    }

    @Test fun faultsAreShownAndTheRepairIsAskedFor() {
        val m = AppStore.create(app, page("שבור"), ""); val a = run(m.id).get(); val ch = shadowOf(a.web()).webChromeClient!!
        fun strip() = a.all().filterIsInstance<TextView>().any { it.text.toString() == "יש תקלה באפליקציה" && it.isShown }
        ch.onConsoleMessage(ConsoleMessage("just a note", "x", 3, ConsoleMessage.MessageLevel.LOG)); assertFalse(strip())
        ch.onConsoleMessage(ConsoleMessage("Uncaught TypeError: x is null", "x", 12, ConsoleMessage.MessageLevel.ERROR)); idle(); assertTrue(strip())
        assertEquals("nothing is sent by itself", 0, srv.requests)
        a.tap("תקן אוטומטית"); val i = shadowOf(a).nextStartedActivity
        assertEquals("FIX", i.getStringExtra("kind")); assertTrue(i.getStringExtra("text")!!.contains("x is null (line 12)"))
        srv.reply = stream(page("תקין")); maker(i); until("repaired") { AppStore.find(app, m.id)!!.version == 2 }; assertTrue(srv.body.contains("x is null"))
        assertEquals("תיקון תקלה", AppStore.find(app, m.id)!!.versions.last().note)
        // An empty page is a fault too; a full one is not.
        val b = run(m.id).get(); b.checked("37"); assertFalse(b.texts().contains("יש תקלה באפליקציה")); b.checked("0"); assertTrue(b.texts().contains("יש תקלה באפליקציה"))
    }

    @Test fun aCrashedPageDoesNotTakeTheScreenWithIt() {
        val a = run("train").get(); val w = a.web()
        assertTrue(shadowOf(w).webViewClient.onRenderProcessGone(w, object : android.webkit.RenderProcessGoneDetail() { override fun didCrash() = true; override fun rendererPriorityAtExit() = 0 })); idle()
        assertTrue(a.texts().contains("האפליקציה נעצרה")); assertTrue(a.all().none { it is WebView }); assertTrue(shadowOf(w).wasDestroyCalled())
        a.tap("פתיחה מחדש"); assertTrue(a.loadedHtml().data.contains("רכבת הנוסעים"))
    }

    @Test fun timersStopWhenTheUserLeaves() {
        val c = run("train"); val w = c.get().web(); assertFalse(shadowOf(w).wasOnPauseCalled())
        c.pause(); assertTrue("silenced first", shadowOf(w).lastEvaluatedJavascript.contains("__rest")); idle(400); assertTrue(shadowOf(w).wasOnPauseCalled())
        c.resume(); assertTrue(shadowOf(w).wasOnResumeCalled())
    }

    @Test fun strangersAndDeletedAppsDoNotOpen() {
        for (u in listOf("miniapp:nothing", "miniapp:../x", "https://example.com", "file:///x")) {
            val a = Robolectric.buildActivity(RunActivity::class.java, Intent(app, RunActivity::class.java).setData(Uri.parse(u))).setup().get()
            assertTrue(u, a.isFinishing); assertTrue(a.all().none { it is WebView })
        }
        val pm = app.packageManager
        for (n in listOf("AppsActivity", "RunActivity")) assertFalse(n, pm.getActivityInfo(android.content.ComponentName(app, "il.elharar.keyboard.$n"), 0).exported)
        assertEquals("il.elharar.keyboard:apps", pm.getActivityInfo(android.content.ComponentName(app, "il.elharar.keyboard.RunActivity"), 0).processName)
    }

    // ---------- the menu ----------

    @Test fun menuRenamesPinsSharesCopiesAndDeletes() {
        val m = AppStore.create(app, page("שם ישן"), ""); val c = run(m.id); val a = c.get()
        fun open(row: String) { a.tap("תפריט"); sheetTap(row) }
        open("שינוי השם"); views(sheet().window!!.decorView).filterIsInstance<EditText>().single().setText("שם חדש"); sheetTap("שמירה"); assertTrue(a.texts().contains("שם חדש"))
        assertNotNull("the page goes on running", a.web())
        val sm = app.getSystemService(android.content.pm.ShortcutManager::class.java); shadowOf(sm).setIsRequestPinShortcutSupported(true)
        open("הוספה למסך הבית"); val p = sm.pinnedShortcuts.single(); assertEquals(m.id, p.id); assertEquals("שם חדש", p.shortLabel.toString()); assertEquals("miniapp:${m.id}", p.intent!!.dataString)
        open("שיתוף כקובץ"); val send = shadowOf(a).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!; @Suppress("DEPRECATION") val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        val pr = Robolectric.setupContentProvider(AppFiles::class.java, AppFiles.AUTHORITY)
        pr.query(uri, null, null, null, null)!!.use { it.moveToFirst(); assertEquals("שם חדש.html", it.getString(0)) }
        assertTrue(String(android.os.ParcelFileDescriptor.AutoCloseInputStream(pr.openFile(uri, "r")).readBytes()).contains("default-src 'none'"))
        assertNull(pr.openFile(uri, "w")); assertNull(pr.openFile(Uri.parse("content://${AppFiles.AUTHORITY}/..%2F..%2Ffiles%2Fuser_words.txt"), "r"))
        open("שכפול לאפליקציה חדשה"); assertEquals(2, AppStore.mine(app).size)
        open("מחיקה"); assertEquals("asks first", 2, AppStore.mine(app).size); sheetTap("למחוק"); assertTrue(a.isFinishing); assertEquals(1, AppStore.mine(app).size)
        // The next app to open empties the deleted one's data first.
        val n = run("tip").get(); assertTrue(n.loadedHtml().baseUrl.contains(m.id)); assertTrue(n.loadedHtml().data.contains("localStorage.clear")); n.loaded(); idle(); assertTrue(n.loadedHtml().baseUrl.contains("app-tip"))
    }

    // ---------- in the keyboard ----------

    private fun keyboard(type: Int = InputType.TYPE_CLASS_TEXT): MyKeyboardService {
        val svc = Robolectric.buildService(MyKeyboardService::class.java).create().get(); svc.onCreateInputView()
        val info = EditorInfo().also { it.inputType = type; it.packageName = "com.example.chat" }
        svc.testIc = ServiceTest.FakeIc(View(app)); svc.testInfo = info; svc.onStartInputView(info, false); idle(); return svc
    }

    @Test fun opensFromTheKeyboard() {
        AppStore.create(app, page("שלי"), ""); val svc = keyboard(); svc.openToolsForTest(); idle()
        (svc.panelForTest().elementsForTest().first { it is PanelEl.Btn && it.label == "אפליקציה קטנה" } as PanelEl.Btn).action()
        until("the list") { svc.panelForTest().elementsForTest().any { it is PanelEl.Thumb } }
        val l = svc.panelForTest().elementsForTest(); assertEquals(6, l.count { it is PanelEl.Thumb }); assertEquals(0, srv.requests)
        (l.first { it is PanelEl.Thumb } as PanelEl.Thumb).action(); val i = shadowOf(svc).nextStartedActivity
        assertEquals(RunActivity::class.java.name, i.component!!.className); assertTrue(i.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        (l.first { it is PanelEl.Btn && it.label == "בנה חדשה" } as PanelEl.Btn).action(); assertEquals(AppsActivity::class.java.name, shadowOf(svc).nextStartedActivity.component!!.className)
        val secret = keyboard(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); secret.openToolsForTest(); idle()
        assertTrue("not in a password field", secret.panelForTest().elementsForTest().none { it is PanelEl.Btn && it.label == "אפליקציה קטנה" })
    }

    /** The oldest Android this app installs on. */
    @Test @Config(sdk = [26]) fun worksOnAndroid8() {
        srv.reply = stream(page("ישן")); val a = maker().get(); a.all().filterIsInstance<EditText>().single().setText("משהו נחמד"); a.tap("לבנות")
        until("the app") { AppStore.mine(app).isNotEmpty() && AppMaker.job == null }
        val r = run(AppStore.mine(app).single().id).get(); assertTrue(r.loadedHtml().data.contains("ישן")); r.tap("תפריט"); sheet().dismiss()
    }

    /** The exact pages that the phone gets, for the test in a real browser (scripts/apps/walls.js). */
    @Test fun writesThePagesForTheBrowserTest() {
        val d = File("build/apps").apply { mkdirs() }
        for (r in AppStore.READY) File(d, "${r.id}.html").writeText(SafeWeb.wrap(AppStore.html(app, r)!!))
        File(d, "empty_wrap.txt").writeText(SafeWeb.wrap(""))
    }
}

/** How it looks, light and dark (build/screenshots/apps/). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "iw-rIL-w412dp-h915dp-xxhdpi")
class SmallAppsPicturesTest {
    private val out = File("build/screenshots/apps").apply { mkdirs() }
    private fun png(b: Bitmap, name: String) = FileOutputStream(File(out, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun shot(root: View, name: String, over: View? = null) {
        val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888); val c = Canvas(b); root.draw(c)
        if (over != null) { c.drawColor(0x99000000.toInt()); c.translate((root.width - over.width) / 2f, root.height - over.height.toFloat()); over.draw(c) }
        png(b, name)
    }
    @Before fun setUp() {
        app.getSharedPreferences("settings", 0).edit().clear().putString("seen_version", "x").commit(); File(app.filesDir, "apps").deleteRecursively(); AppMaker.clear(app)
        fun page(n: String, i: String, c: String) = "<!DOCTYPE html><html><head><title>$n</title><meta name=app-icon content=\"$i\"><meta name=theme-color content=\"$c\"></head><body><script></script></body></html>"
        for ((n, i, c) in listOf(Triple("ספירה לחנוכה", "🕎", "#1c4e9c"), Triple("כוסות מים", "💧", "#0e7fae"), Triple("לוח הכפל", "🔢", "#8a4b08"), Triple("אימון בוקר", "🏋️", "#9b2c4a"))) { AppStore.create(app, page(n, i, c), n).also { if (i != "💧") AppStore.used(app, it.id) }; Thread.sleep(3) }
    }

    private fun screens(mode: String) {
        val ctl = Robolectric.buildActivity(AppsActivity::class.java, AppsActivity.intent(app)).setup(); val a = ctl.get(); idle(300); shot(a.window.decorView, "home_$mode")
        AppMenu(a, Ui(a), AppStore.addVersion(app, AppStore.mine(app).first().id, "<!DOCTYPE html><html><title>אימון בוקר</title><meta name=app-icon content=🏋️><body><p>שלום</p></body></html>", "להוסיף מנוחה של 20 שניות")).show(); idle(300)
        shot(a.window.decorView, "menu_$mode", ShadowDialog.getLatestDialog().window!!.decorView); ShadowDialog.getLatestDialog().dismiss()
        // The waiting screen with numbers as they come.
        FakeAiServer().use { srv ->
            srv.delayMs = 60_000; Prefs(app).apply { aiEnabled = true; aiProvider = AiProvider.CLAUDE }; AppMaker.client = { AiClient(Prefs(it), SecureStore(it)).apply { testKey = "k"; claudeBase = srv.base } }
            views(a.window.decorView).filterIsInstance<EditText>().single().setText("ספירה לאחור לחג הבא, עם התאריך העברי")
            views(a.window.decorView).filterIsInstance<TextView>().first { it.text.toString() == "לבנות" }.performClick(); idle(300)
            for ((i, n) in listOf(0, 1400, 6800).withIndex()) { AppMaker.job!!.chars = n; repeat(if (i == 0) 6 else 26) { idle(200); a.window.decorView.draw(Canvas(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888))) }; shot(a.window.decorView, "wait${i}_$mode") }
            AppMaker.job!!.error = "השרת עמוס כרגע, נסה שוב בעוד רגע"; AppMaker.watchers.forEach { it() }; idle(300); shot(a.window.decorView, "failed_$mode")
            AppMaker.clear(app); AppMaker.client = { AiClient(Prefs(it), SecureStore(it)) }
        }
        ctl.pause().stop().destroy(); idle()
        val r = Robolectric.buildActivity(RunActivity::class.java, RunActivity.intent(app, AppStore.mine(app)[0].id)).setup().get(); idle()
        r.problem("Uncaught x", true); idle(300); shot(r.window.decorView, "run_$mode")
        views(r.window.decorView).first { (it as? TextView)?.text?.toString() == "שנה משהו" || it.contentDescription?.toString() == "שנה משהו" }.performClick(); idle(300); shot(r.window.decorView, "change_$mode", ShadowDialog.getLatestDialog().window!!.decorView)
        val s = Robolectric.buildActivity(SettingsActivity::class.java).setup().get(); idle(300); shot(s.window.decorView, "settings_$mode")
    }
    @Test fun light() = screens("light")
    @Test @Config(qualifiers = "iw-rIL-w412dp-h915dp-night-xxhdpi") fun dark() = screens("dark")
    @Test @Config(qualifiers = "iw-rIL-w320dp-h560dp-xhdpi") fun small() { RuntimeEnvironment.setFontScale(1.5f); screens("small") }

    @Test fun panel() = keyboardPanel("jerusalem"); @Test fun panelDark() = keyboardPanel("dark")
    private fun keyboardPanel(theme: String) {
        Prefs(app).themeId = theme
        val svc = Robolectric.buildService(MyKeyboardService::class.java).create().get(); val v = svc.onCreateInputView()!!
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT; it.packageName = "com.example.chat" }; svc.testIc = ServiceTest.FakeIc(View(app)); svc.testInfo = info; svc.onStartInputView(info, false); idle()
        fun shoot(n: String) { v.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)); v.layout(0, 0, 1236, v.measuredHeight); idle(500); shot(v, n) }
        svc.openToolsForTest(); idle(); shoot("tools_$theme")
        (svc.panelForTest().elementsForTest().first { it is PanelEl.Btn && it.label == "אפליקציה קטנה" } as PanelEl.Btn).action()
        until("list") { svc.panelForTest().elementsForTest().any { it is PanelEl.Thumb } }; shoot("panel_$theme")
    }
}
