package il.elharar.keyboard

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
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
import java.io.File
import java.time.Duration

/** The photo editor is closed by the phone in the middle: the work comes back, and only as long as it is wanted (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w412dp-h915dp-xxhdpi")
class EditDraftTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var ctl: ActivityController<EditActivity>

    @Before fun setUp() {
        EditActivity.inline = true; app.getSharedPreferences("settings", 0).edit().clear().commit()
        EditDraft.dir(app).deleteRecursively(); Works.dir(app).deleteRecursively(); File(app.cacheDir, "images").deleteRecursively(); ShadowDialog.reset()
    }
    @After fun down() { EditActivity.inline = false }

    private fun idle(ms: Long = 60) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun has(v: View, t: String) = views(v).any { (it as? TextView)?.text?.toString() == t }
    private fun click(root: View, label: String) { views(root).first { ((it as? TextView)?.text?.toString() == label || it.contentDescription == label) && it.isClickable }.performClick(); idle() }
    private fun sheet(): View? = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView
    private fun box() = views(sheet()!!).filterIsInstance<EditText>().single()

    private fun photo(name: String, w: Int = 600, h: Int = 800, color: Int = Color.rgb(90, 140, 190)) = File(File(app.cacheDir, "images").apply { mkdirs() }, name)
        .also { f -> f.outputStream().use { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color); Canvas(this).drawCircle(w / 3f, h / 3f, w / 5f, android.graphics.Paint().apply { this.color = Color.YELLOW }) }.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
    private fun intent(f: File?) = Intent(app, EditActivity::class.java).apply { if (f != null) putExtra(EditActivity.FILE, f.name) }
    private fun edit(f: File?, b: Bundle? = null): EditActivity { ctl = Robolectric.buildActivity(EditActivity::class.java, intent(f)); if (b == null) ctl.setup() else ctl.setup(b); idle(); return ctl.get() }
    private fun EditActivity.root() = window.decorView
    private fun draw(a: EditActivity) {
        a.toolForTest("PEN"); val v = a.canvasForTest(); fun ev(act: Int, x: Float, y: Float) = v.dispatchTouchEvent(MotionEvent.obtain(0, 0, act, x, y, 0))
        ev(MotionEvent.ACTION_DOWN, 300f, 400f); for (i in 1..9) ev(MotionEvent.ACTION_MOVE, 300f + i * 40, 400f + i * 25); ev(MotionEvent.ACTION_UP, 660f, 625f); idle()
    }
    /** A bit of everything. */
    private fun work(a: EditActivity) {
        draw(a); a.toolForTest("CROP"); click(a.root(), "סיבוב"); a.addForTest(PhotoLook.Words(app, "שלום", "", Color.WHITE, 1), 0.5f)
        a.addForTest(PhotoLook.Art(Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }, "מדבקה"), 0.3f); a.change(a.state!!.copy(filter = "warm", bright = 20), true); idle()
    }
    private fun picture(a: EditActivity) = a.photo!!.render(a.state!!, 300)
    /** The phone takes the process away: no onDestroy, and nothing but the saved state is left. */
    private fun killed(): Bundle = Bundle().also { ctl.pause().stop().saveInstanceState(it) }

    @Test fun editsComeBackAfterThePhoneClosedTheApp() {
        val f = photo("pic_1.jpg"); val a = edit(f); work(a); val was = picture(a); val b = killed(); f.delete()
        val n = edit(f, b); assertNull("no question: he comes back to the same screen", sheet())
        assertTrue("the same picture", was.sameAs(picture(n)))
        for (i in 1..5) click(n.root(), "ביטול הצעד האחרון")
        assertEquals("every step can still be undone", 0, n.state!!.strokes.size + n.state!!.items.size); assertEquals(600f, n.state!!.w); assertEquals("none", n.state!!.filter)
        assertNull("nothing is left to come back to", EditDraft.waiting(app))
    }

    @Test fun aNewOpeningOffersTheUnfinishedPicture() {
        val a = edit(photo("pic_1.jpg")); work(a); val was = picture(a); killed()
        val n = edit(photo("pic_2.jpg", 300, 300)); assertTrue(has(sheet()!!, "יש תמונה שלא סיימת לערוך")); assertNull("nothing happens before he chose", n.photo)
        ctl.recreate(); idle(); val r = ctl.get(); assertTrue("also after turning the phone", has(sheet()!!, "יש תמונה שלא סיימת לערוך"))
        click(sheet()!!, "להמשיך"); assertTrue(was.sameAs(picture(r)))
        killed(); val m = edit(photo("pic_2.jpg", 300, 300)); click(sheet()!!, "לתמונה החדשה"); assertEquals(300f, m.state!!.w); assertNull(EditDraft.waiting(app)); assertFalse(EditDraft.dir(app).exists())
    }

    @Test fun closingTheQuestionDeletesNothing() {
        val a = edit(photo("pic_1.jpg")); draw(a); killed(); val n = edit(photo("pic_2.jpg")); ShadowDialog.getLatestDialog().cancel(); idle()
        assertTrue(n.isFinishing); assertNotNull(EditDraft.waiting(app))
    }

    @Test fun finishedOrDroppedWorkLeavesNothingBehind() {
        var a = edit(photo("pic_1.jpg")); draw(a); assertNotNull(EditDraft.waiting(app)); click(a.root(), "סגירה"); click(sheet()!!, "לצאת"); assertTrue(a.isFinishing); assertFalse(EditDraft.dir(app).exists())
        a = edit(photo("pic_1.jpg")); draw(a); a.finishPhoto(); idle(); assertNotNull("not given anywhere yet", EditDraft.waiting(app)); click(sheet()!!, "למקלדת"); assertTrue(a.isFinishing); assertFalse(EditDraft.dir(app).exists())
        a = edit(photo("pic_1.jpg")); assertNull("a picture that was only looked at is not kept", EditDraft.waiting(app)); assertFalse(EditDraft.dir(app).exists())
    }

    @Test fun privateModeKeepsNothing() {
        Prefs(app).incognito = true; val a = edit(photo("pic_1.jpg")); work(a); assertFalse(EditDraft.dir(app).exists())
        Prefs(app).incognito = false; draw(a); assertFalse("what was done in private mode stays private", EditDraft.dir(app).exists())
    }

    @Test fun aBrokenDraftDoesNotStopTheEditor() {
        draw(edit(photo("pic_1.jpg"))); killed(); File(EditDraft.dir(app), "photo").writeText("x"); val n = edit(photo("pic_2.jpg", 300, 300)); assertEquals(300f, n.state!!.w)
        draw(n); assertEquals(300f, EditDraft.read(app)!!.steps[0].w)
    }

    @Test fun textInASheetOutlivesTurningThePhone() {
        val a = edit(photo("pic_1.jpg")); a.toolForTest("WORDS"); click(a.root(), "הוספת טקסט"); box().setText("מזל טוב")
        ctl.recreate(); idle(); assertEquals("מזל טוב", box().text.toString()); click(sheet()!!, "אישור"); val r = ctl.get(); val i = r.state!!.items.single(); assertEquals("מזל טוב", i.look.desc)
        // The same while words that are already there are changed, and after the phone closed the app.
        r.again(i.id); idle(); box().setText("מזל טוב לכולם"); val b = killed(); val n = edit(null, b); assertEquals("מזל טוב לכולם", box().text.toString())
        click(sheet()!!, "אישור"); assertEquals("changed and not added", "מזל טוב לכולם", n.state!!.items.single().look.desc)
        n.toolForTest("WORDS"); click(n.root(), "הוספת טקסט"); box().setText("עוד משהו"); ShadowDialog.getLatestDialog().cancel(); idle(); click(n.root(), "הוספת טקסט"); assertEquals("a tap beside the sheet", "עוד משהו", box().text.toString())
        click(sheet()!!, "ביטול"); click(n.root(), "הוספת טקסט"); assertEquals("", box().text.toString())
    }

    @Test fun aWishForTheAiStaysUntilItIsDone() {
        Prefs(app).apply { aiEnabled = true; aiProvider = AiProvider.CLAUDE }
        FakeAiServer().use { srv ->
            fun ready(a: EditActivity) { a.ai = AiClient(Prefs(app), SecureStore(app)).apply { claudeBase = srv.base; testKey = "test" }; a.toolForTest("AI") }
            ready(edit(photo("pic_1.jpg"))); click(ctl.get().root(), "מה לעשות בתמונה?"); box().setText("כובע מצחיק"); ctl.recreate(); idle(); assertEquals("כובע מצחיק", box().text.toString())
            val r = ctl.get(); ready(r); srv.status = 500; click(sheet()!!, "שלח את התמונה"); wait { srv.requests > 0 && !has(r.root(), "ביטול") }
            click(r.root(), "מה לעשות בתמונה?"); assertEquals("a request that failed", "כובע מצחיק", box().text.toString())
            srv.status = 200; srv.reply = JSONObject().put("stop_reason", "end_turn").put("content", JSONArray().put(JSONObject().put("type", "text").put("text", "{\"filter\":\"warm\",\"say\":\"בוצע\"}"))).toString()
            click(sheet()!!, "שלח את התמונה"); wait { r.state!!.filter == "warm" }; assertNotNull("what was paid for is kept", EditDraft.waiting(app)); r.toolForTest("AI"); click(r.root(), "עוד בקשה…"); assertEquals("", box().text.toString())
        }
    }
    private fun wait(ok: () -> Boolean) { val end = System.currentTimeMillis() + 15_000; while (!ok() && System.currentTimeMillis() < end) { idle(); Thread.sleep(10) }; assertTrue(ok()) }

    @Test fun theDraftIsWrittenInTheBackgroundAndStaysDeleted() {
        EditActivity.inline = false; val p = Photo(Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)); val d = EditDraft(app)
        for (i in 1..30) d.save(p, null, listOf(p.start, p.start.copy(bright = i)), "ADJUST"); wait { EditDraft.waiting(app) != null }; wait { EditDraft.read(app)?.steps?.last()?.bright == 30 }
        d.save(p, null, listOf(p.start, p.start), "ADJUST"); d.drop(); d.save(p, null, listOf(p.start, p.start), "ADJUST"); Thread.sleep(500); assertNull(EditDraft.waiting(app))
    }
}
