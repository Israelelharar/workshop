package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.text.InputType
import android.text.Selection
import android.view.View
import android.view.inputmethod.EditorInfo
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/** Drawing in the keyboard: from the request to the picture in the chat, with a local server in place of the model (level: render + JVM behavior). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class DrawTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val out = File("build/screenshots/draw").apply { mkdirs() }
    private lateinit var svc: MyKeyboardService
    private lateinit var root: View
    private lateinit var ic: ServiceTest.FakeIc
    private val server = FakeAiServer()

    @Before fun clean() { Works.dir(app).deleteRecursively(); File(app.cacheDir, "images").deleteRecursively() }
    @After fun close() = server.close()

    private fun art(n: String) = javaClass.getResource("/draw/$n.svg")!!.readText()
    private fun save(b: Bitmap, n: String) = FileOutputStream(File(out, "$n.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun stream(text: String, stop: String = "end_turn") = text.chunked(400).joinToString("") { "event: content_block_delta\ndata: " + JSONObject().put("type", "content_block_delta").put("delta", JSONObject().put("type", "text_delta").put("text", it)) + "\n\n" } +
        "data: {\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"$stop\"}}\n\n"

    private fun start(theme: String = "light", type: Int = InputType.TYPE_CLASS_TEXT, mimes: Array<String>? = arrayOf("image/jpeg", "image/png", StickerArt.WA_STICKER), ai: Boolean = true, prefs: (Prefs) -> Unit = {}) {
        app.getSharedPreferences("settings", 0).edit().clear().putString("theme", theme).putInt("tips_shown", 99).commit()
        Prefs(app).apply { aiEnabled = ai; aiProvider = AiProvider.CLAUDE; prefs(this) }
        svc = Robolectric.buildService(MyKeyboardService::class.java).create().get(); root = svc.onCreateInputView()
        svc.aiForTest().claudeBase = server.base; if (ai) svc.aiForTest().testKey = "test"
        server.type = "text/event-stream"
        ic = ServiceTest.FakeIc(View(app)); ic.extracted = true; Selection.setSelection(ic.editable, 0); svc.testIc = ic
        val info = EditorInfo().also { it.inputType = type; it.packageName = "com.example.chat"; it.contentMimeTypes = mimes; it.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION }
        svc.testInfo = info; svc.onStartInputView(info, false); idle()
    }
    private fun idle(ms: Long = 60) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun waitFor(what: String, f: () -> Boolean) { val end = System.currentTimeMillis() + 20_000; while (!f()) { if (System.currentTimeMillis() > end) fail("no $what: " + labels()); Thread.sleep(15); idle(20) } }
    private fun els() = svc.panelForTest().elementsForTest()
    private fun buttons() = els().flatMap { if (it is PanelEl.Btn) listOf(it) else if (it is PanelEl.Picture) it.side else listOfNotNull((it as? PanelEl.Title)?.btn) }
    private fun labels() = els().joinToString(" | ") { when (it) { is PanelEl.Btn -> it.label; is PanelEl.Title -> "#" + it.text; is PanelEl.Body -> it.text; is PanelEl.Loading -> "~" + it.text; is PanelEl.Picture -> "[" + it.desc + ":" + it.side.joinToString { b -> b.label } + "]"; is PanelEl.Empty -> it.title; else -> it.javaClass.simpleName } }
    private fun tap(label: String) { (buttons().firstOrNull { it.label == label && it.enabled } ?: throw AssertionError("no \"$label\" in " + labels())).action(); idle() }
    private fun picture() = els().firstNotNullOfOrNull { it as? PanelEl.Picture }
    private fun tools() { svc.openToolsForTest(); idle() }
    private fun done() = waitFor("drawing") { buttons().any { it.label == "שלח" && it.enabled } }
    private fun render(name: String, w: Int = 1236): Bitmap {
        root.layoutParams = android.view.ViewGroup.LayoutParams(-1, -2)
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST)); root.layout(0, 0, root.measuredWidth, root.measuredHeight); idle()
        return Bitmap.createBitmap(root.measuredWidth, root.measuredHeight, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)); save(it, name) }
    }

    /** "To the chat" in the photo editor: the keyboard comes up with the picture open, once, and never in a private field. */
    @Test fun theEditedPictureIsOpenWhenTheKeyboardComesBack() {
        start(); val b = Svg.parse(javaClass.getResource("/draw/photo.svg")!!.readText())!!.bitmap(1200, 900, cover = true); val f = File(app.cacheDir, "edited.jpg").apply { outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) } }
        val w = Works.add(app, DrawKind.PHOTO, "תמונה ערוכה", b, photo = f)!!
        Works.openNext(w.id); svc.onFinishInputView(false); svc.onStartInputView(svc.testInfo, false); done(); assertNotNull(picture()); render("back_to_chat")
        svc.onFinishInputView(false); svc.onStartInputView(svc.testInfo, false); idle(200); assertTrue("only once", svc.contentForTest() == "KEYS")
        Works.openNext(w.id); start(type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); idle(200); assertEquals("KEYS", svc.contentForTest()); Works.takeNext(); Works.delete(app, w.id)
        // And a keyboard made of it, also from a world.
        for (t in listOf("light", "monsters")) { start(t); assertTrue(BgImage.wear(app, Prefs(app), f, StickerArt.mainColor(b))); idle(200); render("worn_$t"); BgImage.takeOff(app, Prefs(app)); idle(); assertEquals(t, Prefs(app).themeId) }
    }

    /** [PhotoFeature] in the real panel: the choice of a look, and a finished sticker with its four buttons. */
    @Test fun googlePicturesFitThePanel() = FakeAiServer().use { srv ->
        for ((t, w) in listOf("light" to 1236, "arcade" to 960)) {
            start(t) { it.photoAi = true }; svc.aiForTest().geminiBase = srv.base; svc.aiForTest().testKey = "k"
            val out = java.io.ByteArrayOutputStream().also { StickerArt.sticker(Svg.parse(StickerArt.withoutBackdrop(art("robot")))!!, StickerArt.font(app)).compress(Bitmap.CompressFormat.PNG, 100, it) }
            srv.reply = """{"steps":[{"type":"model_output","content":[{"type":"image","data":"${android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)}"}]}]}"""
            fun btns() = svc.panelForTest().elementsForTest().filterIsInstance<PanelEl.Btn>()
            fun tap(l: String) { btns().first { it.label == l }.action(); idle() }
            svc.openToolsForTest(); tap("תמונה כמו צילום"); tap("מדבקה"); render("google_home_$t", w); tap("מה ליצור?")
            svc.onText("רובוט"); svc.onKey(svc.keyboardForTest().layout.rows.flatMap { it.keys }.first { it.code == Codes.ENTER })
            val end = System.currentTimeMillis() + 5000; while (System.currentTimeMillis() < end && btns().none { it.label == "שלח" }) { idle(); Thread.sleep(10) }
            assertTrue(btns().map { it.label }.containsAll(listOf("שלח", "שנה", "עוד אחת", "חדש"))); render("google_done_$t", w)
        }
    }

    // ---------- the art ----------

    @Test fun examplesBecomeStickersAndPictures() {
        val f = StickerArt.font(app)
        for (n in listOf("dragon", "robot", "pixel")) {
            val b = StickerArt.sticker(Svg.parse(StickerArt.withoutBackdrop(art(n)))!!, f)
            assertEquals(512, b.width); assertEquals(512, b.height)
            for ((x, y) in listOf(0 to 0, 511 to 0, 0 to 511, 511 to 511)) assertEquals("see-through corner", 0, b.getPixel(x, y) ushr 24)
            // From every side the first thing that is not see-through is the white edge.
            for (y in listOf(200, 256, 300)) { val x = (0 until 512).first { b.getPixel(it, y) ushr 24 > 250 }; val p = b.getPixel(x + 2, y); assertTrue("white edge at $y: ${Integer.toHexString(p)}", Color.red(p) > 240 && Color.green(p) > 240 && Color.blue(p) > 240) }
            val webp = StickerArt.webp(b); assertTrue("${webp.size} bytes", webp.size in 1000..StickerArt.MAX_BYTES)
            assertEquals("RIFF", String(webp, 0, 4)); assertEquals("WEBP", String(webp, 8, 4))
            val back = android.graphics.BitmapFactory.decodeByteArray(webp, 0, webp.size); assertEquals("still see-through", 0, back.getPixel(1, 1) ushr 24)
            val show = Bitmap.createBitmap(1040, 520, Bitmap.Config.ARGB_8888); Canvas(show).apply { drawColor(0xFFDCF8C6.toInt()); drawBitmap(b, 4f, 4f, null); val p = android.graphics.Paint(); p.color = 0xFF0B141A.toInt(); drawRect(520f, 0f, 1040f, 520f, p); drawBitmap(b, 524f, 4f, null) }
            save(show, "sticker_$n"); save(StickerArt.onCard(b), "card_$n")
        }
        save(StickerArt.finished(app, DrawKind.PICTURE, Svg.parse(art("village"))!!), "village"); save(StickerArt.finished(app, DrawKind.CARD, Svg.parse(art("shabbat"))!!), "shabbat")
    }

    @Test fun aNoisyStickerStillFitsTheLimit() {
        val r = java.util.Random(4); val sb = StringBuilder("<svg viewBox='0 0 512 512'>")
        repeat(4000) { sb.append("<rect x='${r.nextInt(500)}' y='${r.nextInt(500)}' width='9' height='9' fill='#%06x'/>".format(r.nextInt(0xffffff))) }
        assertTrue(StickerArt.webp(StickerArt.sticker(Svg.parse("$sb</svg>")!!, StickerArt.font(app))).size <= StickerArt.MAX_BYTES)
    }

    @Test fun aBackgroundInAStickerIsTakenAway() {
        val s = "<svg viewBox=\"0 0 512 512\"><defs><linearGradient id=\"a\"/></defs><rect width=\"512\" height=\"512\" fill=\"#eee\"/><circle cx=\"9\" cy=\"9\" r=\"5\"/></svg>"
        assertFalse(StickerArt.withoutBackdrop(s).contains("<rect")); assertTrue(StickerArt.withoutBackdrop(s).contains("<circle"))
        assertFalse(StickerArt.withoutBackdrop(s.replace("width=\"512\"", "width=\"100%\"").replace("height=\"512\"", "height='100%'")).contains("<rect"))
        val small = s.replace("width=\"512\"", "width=\"100\""); assertEquals(small, StickerArt.withoutBackdrop(small))
        assertEquals(art("dragon"), StickerArt.withoutBackdrop(art("dragon")))
    }

    @Test fun aCardCarriesTheWords() {
        val ok = art("shabbat"); assertEquals(ok, DrawFeature.withWords(ok, "שבת שלום"))
        assertEquals("written backwards", ok, DrawFeature.withWords(ok.replace("שבת שלום", "שבת שלום".reversed()), "שבת שלום"))
        val added = DrawFeature.withWords(ok.replace("שבת שלום", ""), "חג <שמח>"); assertTrue(Svg.parse(added)!!.words().contains("חג <שמח>"))
        // Too long for the canvas: made to fit.
        val b = Svg.parse("<svg viewBox='0 0 480 600'><text x='240' y='300' text-anchor='middle' font-size='90' font-weight='800'>יום הולדת שמח ומלא באהבה</text></svg>")!!.bitmap(480, font = StickerArt.font(app))
        val r = StickerArt.bounds(b)!!; assertTrue("$r", r.left > 8 && r.right < 472 && r.width() > 380)
    }

    @Test fun aDrawingSentBackDoesNotLookLikeAKey() {
        val d = "<svg viewBox=\"0 0 9 9\"><path fill=\"#b3540a\" d=\"M70-250c30-50-70-20-40-90S20H40v-10V20z\"/></svg>"
        assertTrue(Secrets.inText(d.substringAfter("d=\"").substringBefore('"'))); assertFalse(Secrets.inText(DrawPrompts.change(DrawKind.STICKER, d, "כובע")))
        assertTrue(DrawPrompts.spaced(d).contains("fill=\"#b3540a\""))
        for (n in listOf("dragon", "robot", "village", "shabbat", "pixel")) {
            val s = DrawPrompts.spaced(art(n)); assertFalse(n, Secrets.inText(s)); val f = StickerArt.font(app)
            assertTrue("$n is the same drawing", Svg.parse(s)!!.bitmap(200, font = f).sameAs(Svg.parse(art(n))!!.bitmap(200, font = f)))
        }
    }

    // ---------- in the keyboard ----------

    @Test fun fromAnIdeaToAStickerInTheChat() {
        start(); server.reply = stream(art("dragon")); server.delayMs = 300
        tools(); assertEquals("nothing is sent before a tap", 0, server.requests); render("tools")
        tap("מדבקה"); render("home_sticker"); tap("קומיקס"); assertEquals("comic", Prefs(app).drawStyle)
        val idea = DrawPrompts.IDEAS.getValue(DrawKind.STICKER).first { i -> buttons().any { it.label == i } }
        tap(idea); render("waiting"); done(); render("sticker_ready")
        assertEquals(1, server.requests); val body = JSONObject(server.body)
        assertTrue(body.getString("system").contains("COMIC") && body.getString("system").contains("STICKER")); assertTrue(body.getJSONArray("messages").toString().contains(idea)); assertTrue(body.getBoolean("stream"))
        assertTrue("not sent by itself", ic.images.isEmpty())
        tap("שלח"); waitFor("picture") { ic.images.isNotEmpty() }
        val f = File(File(app.cacheDir, "images"), ic.images[0].lastPathSegment!!); assertEquals("webp", f.extension); assertTrue(f.length() <= StickerArt.MAX_BYTES)
        assertEquals("a sticker, in the field's own words", StickerArt.WA_STICKER, StickerArt.file(app, DrawKind.STICKER, StickerArt.sticker(Svg.parse(art("robot"))!!, StickerArt.font(app)), listOf("image/png", StickerArt.WA_STICKER)).second)
        waitFor("saved") { Works.list(app).size == 1 }; assertEquals(idea, Works.list(app)[0].title)
    }

    /** The picture grows on the screen while the answer is still coming. */
    @Test fun theDrawingIsSeenWhileItIsPainted() {
        java.net.ServerSocket(0).use { slow ->
            Thread { try { slow.accept().use { so ->
                val inp = so.getInputStream(); val buf = ByteArray(65536); Thread.sleep(200); while (inp.available() > 0) inp.read(buf)
                val o = so.getOutputStream(); o.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n".toByteArray())
                for (e in stream(art("village")).split("\n\n")) { o.write((e + "\n\n").toByteArray()); o.flush(); Thread.sleep(250) }
            } } catch (_: Exception) { } }.apply { isDaemon = true }.start()
            start(); svc.aiForTest().claudeBase = "http://127.0.0.1:${slow.localPort}"; tools(); tap("תמונה"); buttons().first { it.label in DrawPrompts.IDEAS.getValue(DrawKind.PICTURE) }.action(); idle()
            waitFor("growing picture") { labels().let { it.contains("%") && it.contains("עד עכשיו") } }; val early = picture()!!.bitmap!!; render("live")
            waitFor("more of it") { picture()?.desc == "הציור עד עכשיו" && !picture()!!.bitmap!!.sameAs(early) }; done(); assertFalse(picture()!!.bitmap!!.sameAs(early))
        }
    }

    @Test fun changeAnotherOneAndBack() {
        start("dark"); server.reply = stream(art("robot")); tools(); tap("מדבקה"); tap("כתוב מה לצייר…")
        fun type(s: String) { for (ch in s) svc.onKey(Key(Codes.TEXT, ch.toString())); idle(); svc.stripForTest().first { it.style == BarStyle.CHIP_ACCENT }.action!!.invoke(); idle() }
        type("רובוט"); assertEquals("nothing in the chat", "", ic.editable.toString()); done(); val first = picture()!!.bitmap
        server.reply = stream(art("dragon")); tap("שנה…"); type("דרקון"); done()
        val sent = JSONObject(server.body).getJSONArray("messages").getJSONObject(0).getString("content"); assertTrue(sent.contains("<svg") && sent.contains("דרקון"))
        val second = picture()!!.bitmap; assertFalse(first!!.sameAs(second)); render("changed_dark")
        tap("הקודמת"); assertTrue(first.sameAs(picture()!!.bitmap)); tap("הבאה"); assertTrue(second!!.sameAs(picture()!!.bitmap))
        tap("עוד אחת"); done(); assertEquals(3, server.requests); assertTrue(server.body.contains("different one"))
    }

    @Test fun picturesAndCards() {
        start("sea", mimes = arrayOf("image/*")); server.reply = stream(art("village")); tools(); tap("תמונה"); render("home_picture")
        buttons().first { b -> b.label in DrawPrompts.IDEAS.getValue(DrawKind.PICTURE) }.action(); idle(); done(); render("picture_ready")
        server.reply = stream(art("shabbat")); tools(); tap("ברכה"); render("home_card"); tap("שבת שלום"); done(); render("card_ready")
        tap("שלח"); waitFor("picture") { ic.images.isNotEmpty() }; assertTrue(ic.images[0].path!!.endsWith(".jpg"))
        waitFor("saved") { Works.list(app).size == 2 }
        tools(); tap("היצירות שלי"); waitFor("thumbs") { els().filterIsInstance<PanelEl.Thumb>().let { l -> l.size == 2 && l.all { it.bitmap != null } } }; render("works_two")
    }

    @Test fun oneMoreTryAndThenAClearMessage() {
        start(); server.reply = stream("Sorry, I can only describe it."); tools(); tap("מדבקה"); buttons().first { it.label in DrawPrompts.IDEAS.getValue(DrawKind.STICKER) }.action(); idle()
        waitFor("message") { labels().contains("הציור לא יצא הפעם") }; assertEquals(2, server.requests); render("failed")
        server.reply = stream(art("robot")); tap("נסה שוב"); done(); assertEquals(3, server.requests)
    }

    @Test fun aDrawingThatWasCutIsStillShown() {
        val long = art("dragon") // (cut near its end)
        start(); server.reply = stream(long.dropLast(200).padEnd(6100, ' '), "max_tokens"); tools(); tap("מדבקה"); buttons().first { it.label in DrawPrompts.IDEAS.getValue(DrawKind.STICKER) }.action(); idle(); done()
        assertEquals(1, server.requests)
    }

    @Test fun cancelMeansNothingComes() {
        start(); server.reply = stream(art("robot")); server.delayMs = 700; tools(); tap("מדבקה"); buttons().first { it.label in DrawPrompts.IDEAS.getValue(DrawKind.STICKER) }.action(); idle()
        tap("ביטול"); val t = System.currentTimeMillis(); while (System.currentTimeMillis() - t < 1200) { Thread.sleep(50); idle() }
        assertTrue(labels(), labels().contains("באיזה סגנון")); assertTrue(Works.list(app).isEmpty())
    }

    @Test fun offAndPrivateFieldsAndPrivateMode() {
        start(ai = false); tools(); tap("מדבקה"); assertTrue(labels().contains("פתח הגדרות")); render("ai_off"); assertEquals(0, server.requests)
        start(type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); tools(); assertTrue(buttons().none { it.label == "מדבקה" || it.label == "היצירות שלי" })
        start(prefs = { it.incognito = true }); server.reply = stream(art("robot")); tools(); tap("מדבקה"); buttons().first { it.label in DrawPrompts.IDEAS.getValue(DrawKind.STICKER) }.action(); idle(); done()
        Thread.sleep(200); idle(); assertTrue(Works.list(app).isEmpty()); assertTrue(labels().contains("במצב פרטי"))
    }

    @Test fun savedWorksOpenAndDelete() {
        start(); val f = StickerArt.font(app)
        for (i in 0 until Works.MAX + 3) { val n = listOf("dragon", "robot", "pixel", "village", "shabbat")[i % 5]; val k = if (n == "village") DrawKind.PICTURE else if (n == "shabbat") DrawKind.CARD else DrawKind.STICKER
            Works.add(app, k, "$n $i", if (k == DrawKind.STICKER) small.getOrPut(n) { StickerArt.sticker(Svg.parse(art(n))!!, f) } else Svg.parse(art(n))!!.bitmap(200, font = f), art(n)) }
        assertEquals(Works.MAX, Works.list(app).size); assertEquals("the files of the oldest are gone", Works.MAX * 2 + 1, Works.dir(app).listFiles()!!.size)
        tools(); tap("היצירות שלי"); fun cells() = els().filterIsInstance<PanelEl.Thumb>()
        waitFor("works") { cells().size == Works.MAX && cells().all { it.bitmap != null } }; render("works")
        val second = cells()[1]; second.action(); done(); render("work_open"); assertTrue(picture()!!.desc.contains("robot 61")); tap("חזרה")
        waitFor("works") { cells().isNotEmpty() }; cells()[0].onLong!!(); idle(); assertEquals("asks first", Works.MAX, Works.list(app).size); render("delete"); tap("מחק"); waitFor("works") { cells().size == Works.MAX - 1 }
        tap2(cells()[0]); done(); tap("שלח"); waitFor("picture") { ic.images.isNotEmpty() }
    }
    @Test fun aKnownPictureOpensInTheEditor() {
        val pic = StickerArt.finished(app, DrawKind.PICTURE, Svg.parse(art("village"))!!)
        start(prefs = { it.clipScreenshots = true })
        svc.shots = object : ShotSource {
            override fun allowed() = true
            override fun recent(maxAgeMs: Long, limit: Int) = (1..4).map { Shot(android.net.Uri.parse("content://x/$it"), System.currentTimeMillis() - it * 60_000L, "image/png") }
            override fun thumbnail(shot: Shot, px: Int) = Bitmap.createScaledBitmap(pic, 200, 200, true)
            override fun open(uri: android.net.Uri) = java.io.ByteArrayOutputStream().also { pic.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray().inputStream()
        }
        svc.onFinishInputView(false); svc.onStartInputView(svc.testInfo!!, false); idle(); Thread.sleep(150); idle()
        tools(); svc.panelForTest().reveal { it is PanelEl.Btn && it.label == "היצירות שלי" }; render("tools_create"); tap("עריכת תמונה")
        waitFor("pictures") { els().filterIsInstance<PanelEl.Thumb>().let { l -> l.size == 4 && l.all { it.bitmap != null } } }; render("photos")
        els().filterIsInstance<PanelEl.Thumb>()[0].action(); var i: android.content.Intent? = null; waitFor("editor") { i = shadowOf(app).nextStartedActivity ?: i; i != null }
        assertEquals(EditActivity::class.java.name, i!!.component!!.className); assertTrue(File(File(app.cacheDir, "images"), i!!.getStringExtra(EditActivity.FILE)!!).length() > 1000); assertEquals(0, server.requests)
        tap("בחר תמונה מהגלריה"); assertNull(shadowOf(app).nextStartedActivity.getStringExtra(EditActivity.FILE))
    }

    /** Every frame, read by the JVM's own reader (it knows nothing of ours). */
    private fun gifFrames(b: ByteArray): List<IntArray> {
        // Not in the Android class list, so by name.
        val io = Class.forName("javax.imageio.ImageIO"); val inp = io.getMethod("createImageInputStream", Any::class.java).invoke(null, b.inputStream())
        val r = (io.getMethod("getImageReadersByFormatName", String::class.java).invoke(null, "gif") as Iterator<*>).next()!!; val rc = Class.forName("javax.imageio.ImageReader")
        rc.getMethod("setInput", Any::class.java).invoke(r, inp); val n = rc.getMethod("getNumImages", Boolean::class.java).invoke(r, true) as Int
        val ic = Class.forName("java.awt.image.BufferedImage")
        return (0 until n).map { i -> val im = rc.getMethod("read", Int::class.java).invoke(r, i); val w = ic.getMethod("getWidth").invoke(im) as Int; val h = ic.getMethod("getHeight").invoke(im) as Int
            ic.getMethod("getRGB", Int::class.java, Int::class.java, Int::class.java, Int::class.java, IntArray::class.java, Int::class.java, Int::class.java).invoke(im, 0, 0, w, h, null, 0, w) as IntArray }
    }

    @Test fun gifFilesAreReadBackAsTheyWere() {
        val w = 97; val h = 61; val r = java.util.Random(4)
        // Noise in few colors: long enough for the code table to start over.
        val cols = IntArray(200) { val a = it * 37 % 32; val b = it * 11 % 32; val c = it * 23 % 32; (255 shl 24) or (a * 255 / 31 shl 16) or (b * 255 / 31 shl 8) or (c * 255 / 31) }
        val a = IntArray(w * h) { cols[r.nextInt(200)] }; val b = Gif.write(listOf(a, a.copyOf(), a), w, h, 70)
        val back = gifFrames(b); assertEquals(3, back.size); assertEquals(w * h, back[0].size)
        for (i in a.indices) for (s in intArrayOf(16, 8, 0)) assertEquals("point $i", (a[i] shr s and 255).toFloat(), (back[0][i] shr s and 255).toFloat(), 2f)
        assertEquals("nothing changed: almost nothing is written", 1, back[1].size)
    }

    @Test fun aStickerThatMoves() {
        val types = arrayOf("image/gif", "image/png", StickerArt.WA_STICKER)
        start(mimes = types); server.reply = stream(art("moving")); tools(); tap("מדבקה זזה"); render("home_moving"); buttons().first { it.label in DrawPrompts.IDEAS.getValue(DrawKind.MOVING) }.action(); idle()
        done(); assertTrue(JSONObject(server.body).getString("system").contains("data-move")); val film = picture()!!.frames!!; assertEquals(StickerArt.FRAMES, film.size); render("moving_ready")
        assertTrue("it moves", film.drop(1).count { !it.sameAs(film[0]) } > 15)
        val strip = Bitmap.createBitmap(5 * 320, 4 * 320, Bitmap.Config.ARGB_8888); val sc = Canvas(strip); sc.drawColor(0xFF6BA58F.toInt()); film.forEachIndexed { i, f -> sc.drawBitmap(f, i % 5 * 320f, i / 5 * 320f, null) }; save(strip, "moving_strip")
        // The horns reach the top of the drawing; hopping must not cut them: the top row of color stays narrow.
        for (f in film) { val y = (0 until 320).first { y -> (0 until 320).any { x -> f.getPixel(x, y).let { it ushr 24 > 200 && (it and 255) < 120 } } }; val n = (0 until 320).count { x -> f.getPixel(x, y + 1).let { it ushr 24 > 200 && (it and 255) < 120 } }; assertTrue("a flat top: $n", n < 24) }
        // The edge of the picture stays empty in every frame: no part is cut off.
        for (f in film) for (i in 0 until 320) assertTrue(f.getPixel(i, 0) ushr 24 < 60 && f.getPixel(0, i) ushr 24 < 60 && f.getPixel(319, i) ushr 24 < 60)
        tap("שלח"); waitFor("picture") { ic.images.isNotEmpty() }; val f = File(File(app.cacheDir, "images"), ic.images[0].lastPathSegment!!); assertEquals("gif", f.extension)
        f.copyTo(File(out, "moving.gif"), true); assertEquals(StickerArt.FRAMES, gifFrames(f.readBytes()).size); assertTrue("${f.length()} bytes", f.length() < 1_500_000)
        // A field without moving pictures gets the still one, and says so before it is sent.
        start(mimes = arrayOf("image/png")); tools(); tap("מדבקה זזה"); buttons().first { it.label in DrawPrompts.IDEAS.getValue(DrawKind.MOVING) }.action(); idle(); done(); assertTrue(labels().contains("לא מקבלת תמונות זזות"))
        tap("שלח"); waitFor("picture") { ic.images.isNotEmpty() }; assertTrue(ic.images[0].path!!.endsWith(".png"))
    }

    private val small = HashMap<String, Bitmap>()
    private fun tap2(t: PanelEl.Thumb) { t.action(); idle() }
}
