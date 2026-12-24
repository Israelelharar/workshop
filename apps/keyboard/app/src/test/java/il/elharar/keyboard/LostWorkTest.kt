package il.elharar.keyboard

import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.EditText
import android.widget.TextView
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
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.time.Duration

/** Work that must not be lost, and answers that must not land in the wrong place: drawing, the photo editor and small apps (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w412dp-h915dp-xxhdpi")
class LostWorkTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val srv = FakeAiServer()
    private val svg = "<svg viewBox='0 0 512 512'><circle cx='256' cy='256' r='200' fill='#c33'/><rect x='200' y='200' width='90' height='90' fill='#38f'/></svg>"

    @Before fun setUp() {
        EditActivity.inline = true; EditDraft.dir(app).deleteRecursively(); app.getSharedPreferences("settings", 0).edit().clear().commit(); Works.dir(app).deleteRecursively()
        File(app.filesDir, "apps").deleteRecursively(); Unsent.forget(); File(app.cacheDir, "images").deleteRecursively()
        Prefs(app).apply { aiEnabled = true; aiProvider = AiProvider.CLAUDE }
        AppMaker.client = { AiClient(Prefs(it), SecureStore(it)).apply { testKey = "k"; claudeBase = srv.base } }
    }
    @After fun down() { EditActivity.inline = false; AppMaker.clear(app); AppMaker.client = { AiClient(Prefs(it), SecureStore(it)) }; srv.close() }

    private fun idle(ms: Long = 60) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun until(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 15_000; while (!ok() && System.currentTimeMillis() < end) { idle(); Thread.sleep(10) }; assertTrue("waited for: $what", ok()) }
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun has(v: View, t: String) = views(v).any { (it as? TextView)?.text?.toString() == t }
    private fun click(root: View, label: String) { views(root).first { ((it as? TextView)?.text?.toString() == label || it.contentDescription == label) && it.isClickable }.performClick(); idle() }
    private fun reply(text: String) = JSONObject().put("stop_reason", "end_turn").put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text))).toString()
    private fun page(name: String) = "<!DOCTYPE html><html><head><title>$name</title></head><body><button>לחץ</button><script>let a=1</script></body></html>"

    // ---------- the photo editor ----------

    private lateinit var ctl: ActivityController<EditActivity>
    private fun photo(name: String, w: Int = 600, h: Int = 800) = File(File(app.cacheDir, "images").apply { mkdirs() }, name)
        .also { f -> f.outputStream().use { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
    private fun intent(f: File?) = Intent(app, EditActivity::class.java).apply { if (f != null) putExtra(EditActivity.FILE, f.name) }
    private fun edit(f: File): EditActivity { ctl = Robolectric.buildActivity(EditActivity::class.java, intent(f)).setup(); idle(); return ctl.get() }

    @Test fun aLongNarrowPictureCanBeCropped() {
        val a = edit(photo("pic_1.jpg", 150, 2000)); a.toolForTest("CROP"); val v = a.canvasForTest()
        val pad = 120f; val k = minOf((v.width - pad) / 150, (v.height - pad) / 2000)
        for (side in listOf(-1, 1)) {
            fun ev(act: Int, x: Float) = v.dispatchTouchEvent(MotionEvent.obtain(0, 0, act, x, v.height / 2f, 0))
            val x = v.width / 2f + side * 75 * k; ev(MotionEvent.ACTION_DOWN, x); for (i in 1..6) ev(MotionEvent.ACTION_MOVE, x - side * i * 8); ev(MotionEvent.ACTION_UP, x - side * 48)
        }
        assertTrue(a.state!!.crop.width() in 1f..150f)
        // The same with a tall frame out of a small one.
        val s = a.state!!; val small = s.copy(w = 2000f, h = 1000f, crop = android.graphics.RectF(0f, 0f, 170f, 170f)).shaped(9f / 16); assertTrue(small.crop.width() < 160)
    }

    @Test fun anotherPictureFromTheKeyboardDoesNotThrowTheEditsAway() {
        val a = edit(photo("pic_1.jpg")); a.toolForTest("CROP"); click(a.window.decorView, "סיבוב"); val s = a.state
        val two = photo("pic_2.jpg", 300, 300); ctl.newIntent(intent(two)); idle()
        assertSame("still the first one", s, a.state); val d = ShadowDialog.getLatestDialog().window!!.decorView
        assertTrue(has(d, "להמשיך לערוך")); click(d, "תמונה אחרת"); assertEquals(300f, a.state!!.w)
        val three = photo("pic_3.jpg", 200, 100); ctl.newIntent(intent(three)); idle(); assertEquals("nothing was changed: no question", 200f, a.state!!.w)
    }

    @Test fun theKeyboardGoesBackToTheOpenEditor() {
        val h = Host(); val f = DrawFeature(h); f.tiles().first { it.label == "עריכת תמונה" }.action(); h.tap("בחר תמונה מהגלריה")
        val i = shadowOf(app).nextStartedActivity; assertTrue("the editor is not made anew", i.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)
        val info = app.packageManager.getActivityInfo(android.content.ComponentName(app, EditActivity::class.java), 0)
        assertEquals("it can be found among the recent apps", 0, info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS)
    }

    @Test fun afterThePhoneClosedTheEditorThePickedPictureIsOpenedAgain() {
        val picked = Uri.fromFile(photo("pic_9.jpg", 500, 400)); val c = Robolectric.buildActivity(EditActivity::class.java, intent(null)).setup(); val a = c.get(); idle()
        Prefs(app).incognito = true // else there is a draft: EditDraftTest
        a.load(picked); idle(); a.toolForTest("CROP"); click(a.window.decorView, "היפוך"); val b = Bundle(); c.saveInstanceState(b)
        val n = Robolectric.buildActivity(EditActivity::class.java, intent(null)).setup(b).get(); idle()
        assertEquals(500f, n.state!!.w); assertTrue("says what was lost", ShadowToast.getTextOfLatestToast().contains("לא נשמרו"))
    }

    @Test fun cancelAtTheLastMomentLeavesThePhotoAlone() {
        val a = edit(photo("pic_1.jpg")); a.ai = AiClient(Prefs(app), SecureStore(app)).apply { claudeBase = srv.base; testKey = "test" }
        srv.reply = reply("{\"filter\":\"warm\",\"say\":\"בוצע\"}"); a.sendAi("חם")
        val root = a.window.decorView; val end = System.currentTimeMillis() + 10_000
        while (!has(root, "מניח על התמונה…") && System.currentTimeMillis() < end) if (!shadowOf(Looper.getMainLooper()).isIdle) shadowOf(Looper.getMainLooper()).runOneTask() else Thread.sleep(5)
        assertTrue("caught in the middle", has(root, "ביטול")); views(root).first { (it as? TextView)?.text == "ביטול" }.performClick(); idle()
        assertEquals("none", a.state!!.filter)
    }

    @Test fun aiThatWasTurnedOnInTheSettingsIsThereOnComingBack() {
        Prefs(app).aiEnabled = false; val a = edit(photo("pic_1.jpg")); a.ai = AiClient(Prefs(app), SecureStore(app)).apply { testKey = "test" }; a.toolForTest("AI")
        click(a.window.decorView, "הגדרות"); ctl.pause(); Prefs(app).aiEnabled = true; ctl.resume(); idle(); assertTrue(has(a.window.decorView, "מה לעשות בתמונה?"))
    }

    // ---------- drawing ----------

    private inner class Host : FakeHost(app) {
        var opens = 0; var said = ""; var elsewhere = false
        init { ai.testKey = "test"; ai.claudeBase = srv.base }
        override fun open(f: Feature) { opens++; super.open(f) }
        override fun toast(s: String) { said = s }
        override fun field() = MyKeyboardService.Snapshot(1, "", "", "")
        override fun here(s: MyKeyboardService.Snapshot) = !elsewhere
        fun pic() = shown.firstNotNullOfOrNull { it as? PanelEl.Picture }
        fun draws(f: DrawFeature, kind: String, what: String) { f.tiles().first { it.label == kind }.action(); if (kind == "ברכה") tap(what) else { tap("כתוב מה לצייר…"); prompt!!.onDone(what) } }
        fun canSend() = shown.any { it is PanelEl.Btn && it.label == "שלח" && it.enabled }
    }

    @Test fun lookingAtSavedWorksDoesNotStopThePaidDrawing() {
        val old = Works.add(app, DrawKind.CARD, "ישנה", Bitmap.createBitmap(80, 100, Bitmap.Config.ARGB_8888), svg)!!
        srv.reply = reply(svg); srv.delayMs = 700; val h = Host(); val f = DrawFeature(h); h.draws(f, "מדבקה", "כדור אדום")
        f.tiles().first { it.label == "היצירות שלי" }.action(); until("the list") { h.shown.any { it is PanelEl.Thumb } }
        (h.shown.first { it is PanelEl.Thumb } as PanelEl.Thumb).action(); until("the old card") { h.pic()?.desc == "ברכה: ישנה" }
        until("the new sticker") { h.pic()?.desc == "מדבקה: כדור אדום" }
        assertTrue("as a sticker, not as a card", h.pic()!!.checker); assertEquals(1, srv.requests); assertFalse("the old card is not a version of it", h.pic()!!.side.any { it.label == "הקודמת" })
        until("saved") { Works.list(app).size == 2 }; assertEquals(old.id, Works.list(app)[1].id)
    }

    @Test fun anotherKindWhileOneIsPaintedShowsTheOneOnItsWay() {
        srv.reply = reply(svg); srv.delayMs = 500; val h = Host(); val f = DrawFeature(h); h.draws(f, "מדבקה", "כדור")
        f.tiles().first { it.label == "היצירות שלי" }.action(); f.tiles().first { it.label == "ברכה" }.action()
        assertTrue("it can be cancelled there", h.has("ביטול")); until("the sticker") { h.pic()?.desc == "מדבקה: כדור" }
    }

    @Test fun theSecondTryDoesNotTakeTheKeysAway() {
        srv.reply = reply("no drawing"); val h = Host(); val f = DrawFeature(h); h.draws(f, "מדבקה", "כדור"); val n = h.opens
        until("both tries") { srv.requests == 2 }; until("the end") { h.shown.any { it is PanelEl.Body && it.text.contains("ניסיון שני") } }; assertEquals("the panel was not opened by itself", n, h.opens)
    }

    @Test fun aPictureDoesNotGoToAnotherChat() {
        srv.reply = reply(svg); val h = Host(); val f = DrawFeature(h); h.draws(f, "מדבקה", "כדור"); until("the sticker") { h.canSend() }
        h.tap("שלח"); h.elsewhere = true; until("an answer") { h.canSend() }; assertNull(h.sent); assertTrue(h.said.contains("לא נשלחה"))
        h.elsewhere = false; h.tap("שלח"); until("sent") { h.sent != null }
    }

    @Test fun savedWorksOutliveABrokenListAndAFullPhone() {
        val b = Bitmap.createBitmap(50, 50, Bitmap.Config.ARGB_8888); val one = Works.add(app, DrawKind.STICKER, "אחת", b, svg)!!; val dir = Works.dir(app)
        File(dir, "index.json").writeText(""); val two = Works.add(app, DrawKind.STICKER, "שתיים", b, svg)!!
        assertEquals("the first is still there", listOf(two.id, one.id), Works.list(app).map { it.id })
        val before = dir.list()!!.size; assertNull("no such file", Works.add(app, DrawKind.PHOTO, "x", b, photo = File(dir, "nothing"))); assertEquals("nothing half done stays", before, dir.list()!!.size)
        // No room even for the new list: deleting must still make room.
        File(dir, "index.tmp").mkdirs(); File(dir, "index.tmp/x").writeText(""); Works.delete(app, one.id); assertEquals(listOf(two.id), Works.list(app).map { it.id }); assertNull(Works.svg(app, one.id))
    }

    @Test(timeout = 40_000) fun aDrawingThatRepeatsItselfWithoutEndIsStillDrawn() {
        val sb = StringBuilder("<svg viewBox='0 0 512 512'><defs><g id='a0'><circle cx='90' cy='90' r='30' fill='#c33'/></g>")
        for (i in 1..3) sb.append("<g id='a$i'>").append("<use href='#a${i - 1}'/>".repeat(1500)).append("</g>")
        val s = Svg.parse("$sb</defs><g data-move='wave'><use href='#a3'/></g><circle cx='256' cy='256' r='100'/></svg>")!!
        s.draw(android.graphics.Canvas(Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)), android.graphics.RectF(0f, 0f, 64f, 64f), time = 0.2f)
    }

    // ---------- small apps ----------

    private fun run(id: String) = Robolectric.buildActivity(RunActivity::class.java, RunActivity.intent(app, id)).setup().also { idle() }
    private fun RunActivity.web() = views(window.decorView).filterIsInstance<WebView>().singleOrNull()

    @Test fun anAppThatIsOpenedAgainComesBackAsItWas() {
        val c = run("list"); val w = c.get().web()!!; c.pause(); c.newIntent(RunActivity.intent(app, "list")); c.resume(); idle()
        assertSame("the same page, on the screen", w, c.get().web())
    }

    @Test fun whatADeletedAppHadSavedGoesBeforeTheAppIsUsedAgain() {
        AppStore.addVersion(app, "tip", page("שלי"), "x"); val c = run("tip"); AppStore.delete(app, "tip")
        c.newIntent(RunActivity.intent(app, "tip")); idle()
        assertTrue("first emptied", shadowOf(c.get().web()).lastLoadDataWithBaseURL.data.contains("localStorage.clear()")); assertTrue("and not once more later", AppStore.takeWipes(app).isEmpty())
        c.get().loaded(); idle(); assertTrue(shadowOf(c.get().web()).lastLoadDataWithBaseURL.data.contains("חלוקת חשבון"))
    }

    @Test fun whatIsWrittenWhileAnAppIsMadeStays() {
        for (ok in listOf(true, false)) {
            srv.delayMs = 400; srv.reply = reply(if (ok) page("ראשונה") else "לא הצלחתי")
            val a = Robolectric.buildActivity(AppsActivity::class.java, AppsActivity.intent(app)).setup().get(); idle(); fun box() = views(a.window.decorView).filterIsInstance<EditText>().single()
            box().setText("שעון חול"); click(a.window.decorView, "לבנות"); @Suppress("DEPRECATION") a.onBackPressed(); idle()
            box().setText("הרעיון הבא שלי"); until("the end") { AppMaker.job?.running != true }; idle()
            if (!ok) click(a.window.decorView, "לשנות את הטקסט")
            assertTrue(box().text.toString(), box().text.contains("הרעיון הבא שלי")); assertEquals("a wish that failed comes back too", !ok, box().text.contains("שעון חול")); a.finish(); AppMaker.clear(app); idle()
        }
    }

    @Test fun foldersOfSavesThatFailedDoNotFillTheList() {
        repeat(AppStore.MAX_APPS) { File(app.filesDir, "apps/aleft$it").mkdirs() }
        assertTrue(AppStore.mine(app).isEmpty()); assertFalse("nothing to delete, so it can't be full", AppStore.full(app)); AppStore.create(app, page("חדשה"), "")
    }
}
