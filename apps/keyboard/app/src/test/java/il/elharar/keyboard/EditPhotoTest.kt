package il.elharar.keyboard

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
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
import java.io.FileOutputStream
import java.time.Duration

/** The photo editor: what it does to a picture, what is in the file, and what is sent (level: render + JVM behavior). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w412dp-h915dp-xxhdpi")
class EditPhotoTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val out = File("build/screenshots/photo").apply { mkdirs() }
    private val server = FakeAiServer()
    @Before fun setUp() { EditActivity.inline = true; app.getSharedPreferences("settings", 0).edit().clear().commit(); Works.dir(app).deleteRecursively() }
    @After fun tearDown() { EditActivity.inline = false; server.close() }

    private fun idle(ms: Long = 60) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun save(b: Bitmap, n: String) = FileOutputStream(File(out, "$n.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun art(n: String) = Svg.parse(javaClass.getResource("/draw/$n.svg")!!.readText())!!
    /** Stands in for a photo: people at a table, painted here, with grain and a soft light. */
    private fun scene(w: Int = 1200, h: Int = 1500) = Svg.parse(javaClass.getResource("/draw/photo.svg")!!.readText())!!.bitmap(w, h, cover = true).also { b ->
        val r = java.util.Random(1); val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) { val n = r.nextInt(15) - 7; val v = px[i]; px[i] = Color.rgb((Color.red(v) + n).coerceIn(0, 255), (Color.green(v) + n).coerceIn(0, 255), (Color.blue(v) + n).coerceIn(0, 255)) }
        b.setPixels(px, 0, w, 0, 0, w, h)
    }
    private lateinit var ctl: ActivityController<EditActivity>
    private fun open(b: Bitmap = scene()): EditActivity {
        val f = File(File(app.cacheDir, "images").apply { mkdirs() }, "pic_1.jpg"); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ctl = Robolectric.buildActivity(EditActivity::class.java, Intent(app, EditActivity::class.java).putExtra(EditActivity.FILE, f.name)).setup(); idle(); return ctl.get()
    }
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun shot(a: EditActivity, n: String) { idle(); val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); save(b, n) }
    private fun click(root: View, label: String) { views(root).first { ((it as? TextView)?.text?.toString() == label || it.contentDescription == label) && it.isClickable }.performClick(); idle() }
    private fun drag(v: View, vararg p: Pair<Float, Float>) {
        fun ev(a: Int, q: Pair<Float, Float>, t: Long) = v.dispatchTouchEvent(MotionEvent.obtain(0, t, a, q.first * v.width, q.second * v.height, 0))
        ev(MotionEvent.ACTION_DOWN, p[0], 0)
        for (i in 1 until p.size) for (k in 1..8) ev(MotionEvent.ACTION_MOVE, (p[i - 1].first + (p[i].first - p[i - 1].first) * k / 8) to (p[i - 1].second + (p[i].second - p[i - 1].second) * k / 8), i * 100L + k * 10)
        ev(MotionEvent.ACTION_UP, p.last(), 2000); idle()
    }

    @Test fun filters() {
        val ph = Photo(scene(600, 750)); val sheet = Bitmap.createBitmap(5 * 310, 3 * 395, Bitmap.Config.ARGB_8888); val c = Canvas(sheet); val seen = HashSet<Int>()
        PhotoFilter.ALL.forEachIndexed { i, f -> val b = ph.render(ph.start.copy(filter = f.id), 380); c.drawBitmap(b, i % 5 * 310f, i / 5 * 395f, null); assertTrue("${f.id} is different", seen.add(b.getPixel(150, 190))) }
        save(sheet, "filters"); assertTrue(PhotoFilter.ALL.size > 12)
        val plain = ph.render(ph.start); val bright = ph.render(ph.start.copy(bright = 60)); val dark = ph.render(ph.start.copy(bright = -60)); fun lum(b: Bitmap) = b.getPixel(300, 300).let { Color.red(it) + Color.green(it) + Color.blue(it) }
        assertTrue(lum(bright) > lum(plain) && lum(plain) > lum(dark)); val warm = ph.render(ph.start.copy(warmth = 80)).getPixel(300, 300); val cold = ph.render(ph.start.copy(warmth = -80)).getPixel(300, 300); assertTrue(Color.red(warm) - Color.blue(warm) > Color.red(cold) - Color.blue(cold))
    }

    /** What is hidden is not in the file: only flat squares are left of it, far wider than the strokes of the letters. */
    @Test fun hiddenIsGone() {
        fun with(text: String) = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); c.drawColor(Color.WHITE); c.drawText(text, 200f, 420f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 60f; color = Color.BLACK }) }
        fun hidden(text: String): Pair<Bitmap, Photo> { val ph = Photo(with(text)); val pts = (150..900 step 30).flatMap { listOf(it.toFloat(), 400f) }.toFloatArray(); return ph.render(ph.start.copy(strokes = listOf(PhotoStroke(pts, ph.hideWidth, 0, hide = true)))) to ph }
        val (a, ph) = hidden("1234 5678 9012"); save(a, "hidden")
        val block = 1200 / 42
        // Inside the stroke there are only flat squares: no edge that isn't on the grid.
        for (y in listOf(390, 400, 410)) for (x in 210..880) if (x % block != 0) assertEquals("at $x,$y", a.getPixel(x - 1, y), a.getPixel(x, y))
        assertTrue("squares hold more than a letter stroke", block > 20); assertTrue("wide enough for a line of text", ph.hideWidth > 60); assertEquals(Color.WHITE, a.getPixel(1100, 700))
    }

    @Test fun turningAndMirroringCarryEverythingAlong() {
        val b = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE); setPixels(IntArray(400) { Color.RED }, 0, 20, 0, 0, 20, 20) } // red: top left
        val ph = Photo(b); val s = ph.start.copy(items = listOf(PhotoItem(PhotoLook.Art(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888), ""), 10f, 10f, 1f)))
        val t = s.turned(); assertEquals(100f, t.w); assertEquals(200f, t.h); assertEquals(90f, t.items[0].x, .01f); assertEquals(10f, t.items[0].y, .01f)
        val r = ph.render(t.copy(items = emptyList())); assertEquals(Color.RED, r.getPixel(90, 10)); assertEquals(Color.WHITE, r.getPixel(10, 10))
        val f = ph.render(t.flipped().copy(items = emptyList())); assertEquals(Color.RED, f.getPixel(10, 10))
        val four = s.turned().turned().turned().turned(); assertTrue(ph.render(four.copy(items = emptyList())).sameAs(ph.render(s.copy(items = emptyList()))))
        val sq = ph.start.shaped(1f); assertEquals(100f, sq.crop.width(), .1f); assertEquals(100, ph.render(sq).width)
    }

    @Test fun theWholeEditor() {
        val a = open(); val v = a.canvasForTest(); assertNotNull(a.photo); shot(a, "1_filters")
        click(a.window.decorView, "מסנן שקיעה"); assertEquals("sunset", a.state!!.filter)
        a.toolForTest("ADJUST"); shot(a, "2_adjust")
        a.toolForTest("HIDE"); drag(v, .3f to .3f, .6f to .3f); assertEquals(1, a.state!!.strokes.size); shot(a, "4_hide")
        a.toolForTest("PEN"); click(a.window.decorView, "ניאון"); drag(v, .25f to .75f, .5f to .85f, .75f to .72f); assertEquals(2, a.state!!.strokes.size); shot(a, "5_pen")
        a.toolForTest("WORDS"); click(a.window.decorView, "הוספת טקסט"); val d = ShadowDialog.getLatestDialog(); views(d.window!!.decorView).filterIsInstance<EditText>().first().setText("איזה ערב יפה"); click(d.window!!.decorView, "אישור")
        val id = v.selected!!; val i0 = a.state!!.item(id)!!; drag(v, .5f to .5f, .5f to .25f); val i1 = a.state!!.item(id)!!; assertTrue("moved up", i1.y < i0.y - 200); assertEquals("stays in the middle", i0.x, i1.x, 1f); shot(a, "6_text")
        // Two fingers: twice as wide apart and a quarter turn.
        fun two(act: Int, x0: Float, y0: Float, x1: Float, y1: Float) { val pp = Array(2) { k -> MotionEvent.PointerProperties().apply { this.id = k } }; val pc = arrayOf(MotionEvent.PointerCoords().apply { x = x0; y = y0 }, MotionEvent.PointerCoords().apply { x = x1; y = y1 }); v.dispatchTouchEvent(MotionEvent.obtain(0, 0, act, if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_UP) 1 else 2, pp, pc, 0, 0, 1f, 1f, 0, 0, 0, 0)) }
        val cx = v.width / 2f; val cy = v.height / 2f
        two(MotionEvent.ACTION_DOWN, cx, cy, 0f, 0f); v.selected = id; two(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), cx, cy, cx + 200, cy); two(MotionEvent.ACTION_MOVE, cx, cy, cx, cy + 280); two(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), cx, cy, cx, cy + 280); two(MotionEvent.ACTION_UP, cx, cy, 0f, 0f); idle()
        val i2 = a.state!!.item(id)!!; assertEquals(1.4f, i2.s / i1.s, .02f); assertEquals(90f, i2.deg, .5f); click(a.window.decorView, "ביטול הצעד האחרון"); assertEquals(0f, a.state!!.item(id)!!.deg)
        a.toolForTest("STICKERS"); a.addForTest(PhotoLook.Art(StickerArt.sticker(art("dragon"), StickerArt.font(app)), "דרקון"), .42f); drag(v, .5f to .56f, .78f to .66f); shot(a, "7_sticker")
        a.toolForTest("CROP"); click(a.window.decorView, "4:5"); val m = 60f / v.width; val top = .5f - (v.width - 120) * 1.25f / 2 / v.height; drag(v, m + .01f to top + .01f, m + .16f to top + .16f); shot(a, "8_crop"); val s = a.state!!; assertEquals(.8f, s.crop.width() / s.crop.height(), .01f); assertTrue(s.crop.width() < s.w * .95f)
        a.finishPhoto(); idle(); val f = File(app.cacheDir, "images").listFiles()!!.first { it.name.startsWith("edit_") }; val done = android.graphics.BitmapFactory.decodeFile(f.path)
        assertEquals(s.crop.width().toInt(), done.width); save(done, "9_result"); val sheet = ShadowDialog.getLatestDialog(); val dv = sheet.window!!.decorView; assertTrue(views(dv).any { (it as? TextView)?.text == "שלח" })
        click(dv, "לצ'אט"); val w = Works.list(app)[0]; assertEquals(DrawKind.PHOTO, w.kind); assertTrue(Works.photo(app, w.id)!!.length() > 10_000); assertTrue(a.isFinishing)
        assertTrue("the photo's own data is not carried on", android.media.ExifInterface(f.path).getAttribute(android.media.ExifInterface.TAG_DATETIME) == null)
    }

    @Test fun undoGoesBackToTheStartAndTurningThePhoneKeepsTheWork() {
        val a = open(); a.toolForTest("CROP"); click(a.window.decorView, "סיבוב"); click(a.window.decorView, "היפוך"); assertEquals(1500f, a.state!!.w)
        ctl.recreate(); idle(); val n = ctl.get(); assertEquals(1500f, n.state!!.w)
        repeat(5) { views(n.window.decorView).first { it.contentDescription == "ביטול הצעד האחרון" }.let { b -> if (b.isEnabled) b.performClick() } }; assertEquals(n.photo!!.start.crop, n.state!!.crop); assertTrue(n.state!!.turn.isIdentity)
    }

    @Test fun aBrokenFileSaysSo() {
        val f = File(File(app.cacheDir, "images").apply { mkdirs() }, "pic_2.jpg").apply { writeText("no picture") }
        val a = Robolectric.buildActivity(EditActivity::class.java, Intent(app, EditActivity::class.java).putExtra(EditActivity.FILE, f.name)).setup().get(); idle()
        assertNull(a.photo); assertTrue(org.robolectric.shadows.ShadowToast.getTextOfLatestToast().contains("לא הצלחתי")); shot(a, "empty")
    }

    @Test fun inPrivateModeNothingIsKept() {
        Prefs(app).incognito = true; val a = open(); a.finishPhoto(); idle(); val dv = ShadowDialog.getLatestDialog().window!!.decorView
        assertTrue(views(dv).any { (it as? TextView)?.text == "שלח" }); assertTrue(views(dv).none { (it as? TextView)?.text == "לצ'אט" })
        click(dv, "שלח"); val i = shadowOf(app).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!; assertEquals("image/jpeg", i.type); assertTrue(i.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0); assertTrue(Works.list(app).isEmpty())
    }

    @Test fun withoutAiNothingIsAskedOfTheNetwork() {
        val a = open(); a.toolForTest("AI"); assertTrue(views(a.window.decorView).any { (it as? TextView)?.text?.contains("כבויה") == true }); assertTrue(views(a.window.decorView).none { (it as? TextView)?.text == "מה לעשות בתמונה?" }); assertEquals(0, server.requests)
    }

    // ---------- with AI ----------

    private val plan = "{\"filter\":\"warm\",\"brightness\":8,\"captions\":[{\"text\":\"מזל טוב!\",\"x\":500,\"y\":905,\"width\":720,\"color\":\"#ffe14d\",\"style\":\"outline\"}],\"say\":\"הוספתי כובעי מסיבה וקונפטי.\"}\n"
    private fun answer() = plan + javaClass.getResource("/draw/party.svg")!!.readText()

    @Test fun aiPutsThingsOnThePhotoThatCanBeMoved() {
        Prefs(app).apply { aiEnabled = true; aiProvider = AiProvider.CLAUDE }
        val a = open(); a.ai = AiClient(Prefs(app), SecureStore(app)).apply { claudeBase = server.base; testKey = "test" }
        a.toolForTest("AI"); shot(a, "a1_ai"); click(a.window.decorView, "מה לעשות בתמונה?"); val d = ShadowDialog.getLatestDialog(); val dv = d.window!!.decorView
        assertTrue("says that the picture is sent", views(dv).any { (it as? TextView)?.text?.contains("יישלח אל Claude") == true }); assertEquals(0, server.requests)
        run { dv.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.AT_MOST)); dv.layout(0, 0, dv.measuredWidth, dv.measuredHeight); val b = Bitmap.createBitmap(dv.width, dv.height, Bitmap.Config.ARGB_8888); dv.draw(Canvas(b)); save(b, "a2_ask") }
        server.reply = JSONObject().put("stop_reason", "end_turn").put("content", org.json.JSONArray().put(JSONObject().put("type", "text").put("text", answer()))).toString()
        views(dv).filterIsInstance<EditText>().first().setText("תקשט ליום הולדת"); click(dv, "שלח את התמונה")
        val end = System.currentTimeMillis() + 10_000; while (a.state!!.items.isEmpty() && System.currentTimeMillis() < end) { Thread.sleep(20); idle(20) }
        val s = a.state!!; assertEquals("warm", s.filter); assertEquals(8, s.bright); assertEquals("two hats, confetti and the words", 4, s.items.size); shot(a, "a3_done")
        val img = JSONObject(server.body).getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0).getJSONObject("source"); val sent = android.util.Base64.decode(img.getString("data"), 0); val b = android.graphics.BitmapFactory.decodeByteArray(sent, 0, sent.size)
        assertEquals(1024, maxOf(b.width, b.height)); save(a.photo!!.render(s, 1000), "a4_result")
        click(a.window.decorView, "ביטול הצעד האחרון"); assertTrue("one undo takes all of it back", a.state!!.items.isEmpty() && a.state!!.filter == "none")
    }

    private fun newSticker(a: EditActivity, t: String): View { a.canvasForTest().selected = null; a.toolForTest("STICKERS"); click(a.window.decorView, "מדבקה חדשה"); val dv = ShadowDialog.getLatestDialog().window!!.decorView; views(dv).filterIsInstance<EditText>().first().setText(t); return dv }

    /** Reported from a phone: the emoji looked gray, and the line below them looked like a field but nothing could be written there. */
    @Test @Config(qualifiers = "+night") fun emojiAreInFullColorAndAnythingCanBeWritten() {
        val a = open(); a.toolForTest("STICKERS"); shot(a, "s1_stickers")
        val l = views(a.window.decorView).filterIsInstance<TextView>().filter { it.contentDescription?.startsWith("הוספת ") == true }; assertTrue(l.size > 20)
        for (t in l) assertEquals("${t.text} is see-through", 255, Color.alpha(t.currentTextColor))
        click(newSticker(a, "🦔"), "הוספה"); assertTrue((a.state!!.items.last().look as PhotoLook.Words).emoji)
        click(newSticker(a, "שלום 😀"), "הוספה"); val w = a.state!!.items.last().look as PhotoLook.Words; assertFalse("words without the AI are written", w.emoji); assertEquals("שלום 😀", w.text)
        assertEquals("nothing went out", 0, server.requests)
        a.canvasForTest().selected = null; a.toolForTest("STICKERS"); assertTrue(views(a.window.decorView).none { (it as? TextView)?.text?.contains("יופיעו כאן") == true })
    }

    @Test @Config(qualifiers = "+night") fun wordsBecomeAStickerOnThePhoto() {
        Prefs(app).apply { aiEnabled = true; aiProvider = AiProvider.CLAUDE }
        val a = open(); a.ai = AiClient(Prefs(app), SecureStore(app)).apply { claudeBase = server.base; testKey = "test" }
        server.reply = JSONObject().put("stop_reason", "end_turn").put("content", org.json.JSONArray().put(JSONObject().put("type", "text").put("text", "<svg viewBox=\"0 0 512 512\"><circle cx=\"256\" cy=\"256\" r=\"180\" fill=\"#ff9900\"/></svg>"))).toString()
        val dv = newSticker(a, "כדור כתום"); assertEquals(0, server.requests); click(dv, "הוספה")
        val end = System.currentTimeMillis() + 10_000; while (a.state!!.items.isEmpty() && System.currentTimeMillis() < end) { Thread.sleep(20); idle(20) }
        assertTrue(a.state!!.items.single().look is PhotoLook.Art); assertEquals(1, server.requests); assertFalse("the photo stays here", server.body.contains("\"image\"")); assertTrue(server.body.contains("כדור כתום"))
        val k = Works.list(app); assertEquals("כדור כתום", k.first().title); a.canvasForTest().selected = null; a.toolForTest("STICKERS"); idle(200); a.toolForTest("STICKERS"); shot(a, "s2_own")
        val rows = views(a.window.decorView).filterIsInstance<ViewGroup>().first { it.contentDescription == "מדבקה חדשה" }; val r = android.graphics.Rect(); assertTrue(rows.getGlobalVisibleRect(r)); assertEquals("whole", rows.height, r.height())
        for (i in Works.list(app)) Works.delete(app, i.id)
    }

    /** Reported from a phone: "to the keyboard" only said where the picture is. */
    @Test fun aKeyboardIsMadeOfThePictureAndCanBeTakenBack() {
        val p = Prefs(app); p.themeId = Themes.available(app).first { it.art != null }.id; val world = p.themeId; p.accentColor = 0
        val a = open(); a.finishPhoto(); idle(); var dv = ShadowDialog.getLatestDialog().window!!.decorView
        fun pic(v: View, n: String) { val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); save(b, n) }
        pic(dv, "w1_finish"); click(dv, "לעשות ממנה מקלדת"); idle(200)
        assertTrue(p.bgImageOn); assertTrue(BgImage.exists(app)); assertEquals("plain keys over the photo", Themes.DEFAULT_ID, p.themeId); assertNotEquals("a color of the picture", 0, p.accentColor)
        val d = ShadowDialog.getLatestDialog(); dv = d.window!!.decorView; assertTrue(views(dv).any { (it as? TextView)?.text == "זאת המקלדת החדשה שלך" }); assertTrue("ready to type", views(dv).filterIsInstance<EditText>().single().isFocused)
        assertFalse("the editor is still there", a.isFinishing); pic(dv, "w2_worn")
        click(dv, "להחזיר את הקודמת"); assertFalse(p.bgImageOn); assertFalse(BgImage.exists(app)); assertEquals(world, p.themeId); assertEquals(0, p.accentColor)
        // Over an older photo: that one comes back.
        BgImage.file(app).writeBytes(byteArrayOf(1, 2, 3)); p.bgImageOn = true
        a.finishPhoto(); idle(); click(ShadowDialog.getLatestDialog().window!!.decorView, "לעשות ממנה מקלדת"); idle(200); assertTrue(BgImage.file(app).length() > 1000)
        click(ShadowDialog.getLatestDialog().window!!.decorView, "להחזיר את הקודמת"); assertEquals(3L, BgImage.file(app).length()); assertTrue(p.bgImageOn)
        a.finishPhoto(); idle(); click(ShadowDialog.getLatestDialog().window!!.decorView, "לעשות ממנה מקלדת"); idle(200); click(ShadowDialog.getLatestDialog().window!!.decorView, "מעולה"); assertTrue(a.isFinishing); assertTrue(p.bgImageOn)
        assertTrue("a world is not hidden behind the photo", BgImage.giveWay(app, p, world)); assertFalse(p.bgImageOn); assertTrue("and the photo is kept", BgImage.exists(app)); BgImage.clear(app)
    }

    @Test fun plansFromOutsideAreChecked() {
        assertNull(PhotoPlan.parse("sorry")); assertNull(PhotoPlan.parse("{}")); assertNull(PhotoPlan.parse("{\"filter\":\"evil\",\"crop\":[1,2]}"))
        val p = PhotoPlan.parse("```json\n{\"filter\":\"bw\",\"brightness\":9000,\"warmth\":\"x\",\"crop\":[-50,0,700,5000],\"captions\":[{\"text\":\"\"},{\"text\":\"היי\",\"x\":5000,\"color\":\"nope\"}]}\n```")!!
        assertEquals(100, p.bright); assertNull(p.warmth); assertEquals(RectF(0f, 0f, 700f, 1000f), p.crop); assertEquals(1, p.captions.size); assertEquals(1000f, p.captions[0].x)
        val s = Photo(scene(300, 400)).start; val n = p.apply(app, s); val i = n.items[0]; assertTrue("the words stay inside", i.x + i.look.w * i.s / 2 <= 300.5f); assertEquals(210f, n.crop.width(), .5f)
    }

    @Test @Config(qualifiers = "+night") fun dark() { val a = open(); shot(a, "dark"); a.toolForTest("STICKERS"); shot(a, "dark_stickers") }
    @Test @Config(qualifiers = "w915dp-h412dp-land") fun lying() { val a = open(); shot(a, "land"); a.toolForTest("CROP"); shot(a, "land_crop") }
}
