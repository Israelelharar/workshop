package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.util.Random

/** Themes from a description: what comes back from the AI, whether it can always be read, and keeping, naming and deleting them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ThemeMakerTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = Prefs(app)
    private val out = File("build/screenshots/maker").apply { mkdirs() }
    private val dp get() = app.resources.displayMetrics.density
    private fun save(b: Bitmap, name: String) = FileOutputStream(File(out, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun penguin(x: Int, y: Int, s: Float) = """<g transform="translate($x $y) scale($s)"><ellipse cx="0" cy="0" rx="11" ry="14" fill="#26304F"/><ellipse cx="0" cy="3" rx="7.5" ry="10" fill="#F4F1FF"/><circle cx="-3.4" cy="-6" r="2.6" fill="#fff"/><circle cx="3.4" cy="-6" r="2.6" fill="#fff"/><circle cx="-3" cy="-6" r="1.3" fill="#111"/><circle cx="3.8" cy="-6" r="1.3" fill="#111"/><path d="M-2.4 -3 L2.4 -3 L0 0.6 Z" fill="#FF9F43"/><path d="M-11 0 Q-18 4 -15 9 L-9 5 Z M11 0 Q18 -8 16 -12 L9 -4 Z" fill="#26304F"/><path d="M-12 -8 A12 12 0 0 1 12 -8" fill="none" stroke="#8CE3FF" stroke-width="2"/><ellipse cx="-5" cy="14" rx="4" ry="2" fill="#FF9F43"/><ellipse cx="5" cy="14" rx="4" ry="2" fill="#FF9F43"/></g>"""
    private val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 412 300"><defs><linearGradient id="g" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#1A1F4D"/><stop offset="1" stop-color="#141033"/></linearGradient></defs><rect width="412" height="300" fill="url(#g)"/>""" +
        (0..60).joinToString("") { """<circle cx="${it * 71 % 412}" cy="${it * 37 % 300}" r="${0.6 + it % 3 * 0.5}" fill="#C9D4FF" opacity="0.6"/>""" } +
        """<rect x="0" y="40" width="412" height="12" fill="#3A4684"/><path d="M0 40 H412" stroke="#7FD8FF" stroke-width="1.5"/>""" + penguin(60, 24, 1f) + penguin(150, 25, 1.05f) + penguin(309, 23, 1f) + penguin(394, 25, 0.9f) + penguin(10, 124, 0.8f) + penguin(10, 226, 0.8f) + penguin(402, 226, 0.8f) + "</svg>"
    private fun spec(keys: String = "moon", dark: Boolean = true) = """{"name":"חללית הפינגווינים","dark":$dark,"top":"#1A1F4D","bottom":"#141033","key":"#3D4A8C","fn":"#262C5E","accent":"#FF9F43","accent2":"#FF7A59","trim":"#8CE3FF","keys":"$keys","tones":["#3D4A8C","#4A3F8C","#2F5C86"]}"""
    private fun answer(keys: String = "moon") = "הנה העיצוב:\n```json\n${spec(keys)}\n```\n```svg\n$svg\n```"

    private fun board(t: KbTheme, w: Int = (412 * dp).toInt(), items: List<BarItem> = listOf(BarItem(icon = "grid", style = BarStyle.ICON), BarItem("שלומי", weight = 1f), BarItem("שלום", style = BarStyle.BEST, weight = 1.2f), BarItem("שלוש", weight = 1f))): Bitmap {
        val kb = KeyboardView(app, null).apply { theme = t; layout = Layouts.hebrew(true) }
        val bar = TopBar(app).apply { theme = t; setItems(items); bgTotalHeight = barHeight() + kb.desiredHeight() }; kb.bgOffsetY = bar.barHeight()
        val col = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL; addView(bar); addView(kb) }
        col.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), 0); col.layout(0, 0, col.measuredWidth, col.measuredHeight); kb.keyWidthPx()
        return Bitmap.createBitmap(col.width, col.height, Bitmap.Config.ARGB_8888).also { col.draw(Canvas(it)) }
    }

    @Test fun anAnswerBecomesATheme() {
        for ((name, a) in listOf("fences" to answer(), "bare" to spec() + svg, "inside" to JSONObject(spec()).put("svg", svg).toString(), "cut" to spec() + svg.substring(0, svg.length * 2 / 3))) {
            val d = AiDesign.parse(a); assertNotNull(name, d); assertEquals(name, "חללית הפינגווינים", d!!.name)
        }
        for (a in listOf("", "מצטער, אי אפשר", spec(), svg, "{\"name\":", "{}<svg></svg>")) assertNull(a.take(20), AiDesign.parse(a))
        val t = AiThemes.draft(AiDesign.parse(answer())!!, "draftA")
        assertEquals("moon", t.keyStyle); assertFalse(t.light); assertEquals(3, t.tones.size)
        assertEquals("an unknown kind of keys", "glass", AiDesign.parse(answer("lava"))!!.theme("x").keyStyle)
        save(board(t), "penguins"); save(ThemeMini.picture(t, 720, 460, app)!!, "preview")
        for (k in listOf("glass", "bubble", "metal", "candy")) save(board(AiThemes.draft(AiDesign.parse(answer(k))!!, "draft_$k")), "penguins_$k")
    }

    @Test @Config(qualifiers = "w915dp-h412dp-land-420dpi") fun wideKeyboard() { save(board(AiThemes.draft(AiDesign.parse(answer())!!, "draftB"), (915 * dp).toInt()), "land") }

    /** Whatever colors come back, every letter, sign and word can be read; also words in the strip over the loudest picture. */
    @Test fun everyDesignIsReadable() {
        val r = Random(5); val bad = ArrayList<String>(); val styles = KeyMaterials.STYLES.keys.toList()
        fun hex() = "#%06X".format(r.nextInt(0x1000000))
        repeat(3000) { n ->
            val o = JSONObject().put("name", "x").put("keys", styles[n % styles.size])
            if (n % 5 > 0) o.put("dark", n % 2 == 0)
            for (k in listOf("top", "bottom", "key", "fn", "accent", "accent2", "trim")) if (r.nextInt(12) > 0) o.put(k, if (r.nextInt(20) == 0) "red" else hex())
            o.put("tones", org.json.JSONArray(List(4) { hex() }))
            val t = AiDesign(o, "").theme("t"); val style = t.keyStyle!!
            fun need(what: String, ink: Int, on: Int, want: Float) { val c = Tint.contrast(Tint.solid(ink), Tint.solid(on)); if (c < want - 0.01f) bad += "$what ${"%.2f".format(c)} $o" }
            need("label", t.label, t.key, 4.5f); need("pressed", t.label, t.keyPressed, 4.5f); need("hint", t.hint, t.key, 3f); need("fn", t.fnLabel, t.fnKey, 4.5f); need("enter", t.accentLabel, t.accent, 4.5f); need("enter2", t.accentLabel, t.accent2, 4.5f)
            for (i in t.tones.indices) { need("tone", t.label, KeyMaterials.tone(t, i), 4.5f); need("tone hint", t.hint, KeyMaterials.tone(t, i), 3f) }
            need("panel", t.label, t.bgTop, 4.5f); need("panel", t.label, t.bgBottom, 4.5f)
            for (dot in listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt())) {
                need("strip", t.stripText, KeyboardView.over(KeyboardView.withAlpha(t.bgTop, t.veil), dot), 4.5f)
                if (KeyMaterials.clear(style)) need("glass", t.label, KeyboardView.over(t.key, dot), 4.5f)
            }
        }
        assertTrue("${bad.size}\n" + bad.take(12).joinToString("\n"), bad.isEmpty())
    }

    /** The same on real keys, with a picture in which nothing is calm. */
    @Test fun lettersAreReadableOnEveryKindOfKey() {
        val wild = """<svg viewBox="0 0 412 300">""" + (0 until 400).joinToString("") { """<rect x="${it * 53 % 412}" y="${it * 29 % 300}" width="14" height="14" fill="${if (it % 2 == 0) "#fff" else "#000"}"/>""" } + "</svg>"
        val bad = ArrayList<String>()
        for (dark in listOf(true, false)) for (s in KeyMaterials.STYLES.keys) {
            val t = AiThemes.draft(AiDesign(JSONObject(spec(s, dark)).put("tones", org.json.JSONArray()), wild), "wild_${s}_$dark"); val kb = KeyboardView(app, null).apply { theme = t; layout = Layouts.hebrew(true) }
            val w = (412 * dp).toInt(); kb.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), 0); kb.layout(0, 0, kb.measuredWidth, kb.measuredHeight); kb.keyWidthPx(); kb.draw(Canvas(Bitmap.createBitmap(w, kb.height, Bitmap.Config.ARGB_8888)))
            val img = kb.bodiesForTest()!!
            for (kg in kb.keys) {
                val f = kg.form!!.top; val pw = (f.width() * 0.6f).toInt(); val ph = (f.height() * 0.55f).toInt(); val px = IntArray(pw * ph); img.getPixels(px, 0, pw, (f.left + f.width() * 0.2f).toInt(), (f.top + f.height() * 0.25f).toInt(), pw, ph)
                val ink = when (kg.key.kind) { KeyKind.ENTER -> t.accentLabel; KeyKind.FUNCTION -> t.fnLabel; KeyKind.SPACE -> t.hint; else -> t.label }
                val got = px.map { Tint.contrast(ink, it) }.sorted()[px.size / 50]; if (got < if (kg.key.kind == KeyKind.SPACE) 3f else 4.5f) bad += "$s/$dark ${kg.key.label} ${"%.2f".format(got)}"
            }
        }
        assertTrue(bad.groupBy { it.substringBefore(' ') }.map { "${it.value.size}x ${it.value.minByOrNull { v -> v.takeLast(4) }}" }.joinToString("\n"), bad.isEmpty())
    }

    @Test fun savedThemesAreKeptNamedAndDeleted() {
        val d = AiDesign.parse(answer())!!; assertTrue(AiThemes.all(app).isEmpty())
        val id = AiThemes.save(app, d)!!; assertTrue(Themes.available(app).any { it.id == id }); assertEquals("עולמות" to "שלי", ThemeGroups.of(Themes.ALL.first { it.id == "blocks" }) to ThemeGroups.of(Themes.byId(app, id)))
        save(board(Themes.byId(app, id)), "saved")
        AiThemes.rename(app, id, "  שם   חדש\n"); assertEquals("שם חדש", Themes.byId(app, id).name)
        AiThemes.rename(app, id, " "); assertEquals("שם חדש", Themes.byId(app, id).name)
        prefs.themeId = id; prefs.nightThemeId = id; AiThemes.delete(app, id)
        assertEquals(Themes.DEFAULT_ID, prefs.themeId); assertEquals("", prefs.nightThemeId); assertTrue(File(app.filesDir, "themes").listFiles()!!.isEmpty()); assertTrue(AiThemes.all(app).isEmpty())
        repeat(AiThemes.MAX) { assertNotNull(AiThemes.save(app, d)); Thread.sleep(3) }
        assertNull("no thirteenth", AiThemes.save(app, d)); assertEquals(AiThemes.MAX, AiThemes.all(app).size)
        prefs.aiThemes = "broken"; assertTrue("a broken list is an empty one", AiThemes.all(app).isEmpty())
    }

    private fun idle(until: () -> Boolean) { val end = System.currentTimeMillis() + 8000; while (!until() && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }; shadowOf(Looper.getMainLooper()).idle() }

    @Test fun fromTheWishToTheKeyboard(): Unit = FakeAiServer().use { srv ->
        prefs.aiEnabled = true; prefs.aiProvider = AiProvider.GEMINI
        var may = true; var changes = 0
        val ai = AiClient(prefs, SecureStore(app)).apply { geminiBase = srv.base; testKey = "test" }; val m = ThemeMaker(app, ai, { may }) { changes++ }
        fun reply(s: String) { srv.reply = JSONObject().put("candidates", org.json.JSONArray().put(JSONObject().put("content", JSONObject().put("parts", org.json.JSONArray().put(JSONObject().put("text", s)))).put("finishReason", "STOP"))).toString() }
        m.make("   "); assertTrue(m.state is ThemeMaker.State.Idle); assertEquals(0, srv.requests)
        reply(answer()); m.make("פינגווינים בחלל"); assertTrue(m.state is ThemeMaker.State.Busy)
        idle { m.state !is ThemeMaker.State.Busy }
        val ready = m.state as ThemeMaker.State.Ready; assertNotNull(ready.picture); assertTrue("shown first, not saved", AiThemes.all(app).isEmpty()); assertTrue(srv.body.contains("פינגווינים בחלל"))
        m.change("בכחול"); idle { m.state !is ThemeMaker.State.Busy }; assertTrue(srv.body.contains("בכחול") && srv.body.contains("viewBox"))
        reply("לא הצלחתי"); m.again(); idle { m.state !is ThemeMaker.State.Busy }; assertTrue(m.state is ThemeMaker.State.Failed)
        reply(answer()); m.again(); idle { m.state !is ThemeMaker.State.Busy }
        val id = m.save()!!; assertEquals(id, AiThemes.all(app).single().id); assertTrue(m.state is ThemeMaker.State.Idle)
        // cancelled: a late answer changes nothing
        srv.delayMs = 300; m.make("עוד"); m.cancel(); Thread.sleep(500); shadowOf(Looper.getMainLooper()).idle(); assertTrue(m.state is ThemeMaker.State.Idle)
        may = false; val n = srv.requests; m.make("סוד"); idle { m.state !is ThemeMaker.State.Busy }; assertEquals("not allowed: nothing is sent", n, srv.requests); assertTrue(m.state is ThemeMaker.State.Failed)
    }

    // ---- on the screen ----

    private lateinit var svc: MyKeyboardService
    private lateinit var root: View
    private fun start(type: Int = android.text.InputType.TYPE_CLASS_TEXT) {
        svc = org.robolectric.Robolectric.buildService(MyKeyboardService::class.java).create().get(); root = svc.onCreateInputView()
        svc.testIc = ServiceTest.FakeIc(View(app)).also { it.extracted = true; android.text.Selection.setSelection(it.editable, 0) }
        val info = android.view.inputmethod.EditorInfo().also { it.inputType = type }; svc.testInfo = info; svc.onStartInputView(info, false); shadowOf(Looper.getMainLooper()).idle()
    }
    private fun render(name: String) {
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400)); root.layoutParams = android.view.ViewGroup.LayoutParams(-1, -2)
        root.measure(View.MeasureSpec.makeMeasureSpec((412 * dp).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.AT_MOST)); root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
        save(Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) }, name)
    }
    private fun els() = svc.panelForTest().elementsForTest()
    private fun tap(label: String) { els().filterIsInstance<PanelEl.Btn>().first { it.label == label }.action(); shadowOf(Looper.getMainLooper()).idle() }

    @Test fun inTheKeyboard(): Unit = FakeAiServer().use { srv ->
        srv.reply = JSONObject().put("candidates", org.json.JSONArray().put(JSONObject().put("content", JSONObject().put("parts", org.json.JSONArray().put(JSONObject().put("text", answer())))).put("finishReason", "STOP"))).toString()
        prefs.themeId = "spacecat"; start(); svc.showContentForTest("THEMES"); render("gallery_no_ai")
        assertTrue("without AI there is no button for it", els().none { it is PanelEl.Btn && it.label == "עיצוב לפי תיאור" }); assertEquals(Themes.available(app).size, els().count { it is PanelEl.ThemeCard })
        assertEquals(listOf("עולמות", "ישראל", "נקי", "כתב מיוחד"), els().filterIsInstance<PanelEl.Title>().map { it.text }.drop(1))
        tap("ישראל"); assertTrue(els().filterIsInstance<PanelEl.ThemeCard>().all { ThemeGroups.of(it.theme) == "ישראל" }); render("gallery_israel")
        els().filterIsInstance<PanelEl.ThemeCard>().first { it.theme.id == "sea" }.action(); assertEquals("sea", prefs.themeId)
        prefs.aiEnabled = true; prefs.aiProvider = AiProvider.GEMINI; svc.aiForTest().apply { testKey = "test"; geminiBase = srv.base }
        svc.showContentForTest("THEMES"); render("gallery"); tap("עיצוב לפי תיאור"); render("maker_start"); assertEquals("opening sends nothing", 0, srv.requests)
        srv.delayMs = 400; tap("חללית של פינגווינים"); render("maker_busy"); idle { els().any { it is PanelEl.Picture && it.bitmap != null } }; render("maker_ready")
        tap("השתמש"); val id = prefs.themeId; assertTrue(AiThemes.isAi(id)); render("maker_used")
        svc.showContentForTest("THEMES"); render("gallery_mine"); tap("מחיקה"); render("gallery_delete"); tap("כן, למחוק"); assertEquals(Themes.DEFAULT_ID, prefs.themeId); assertTrue(AiThemes.all(app).isEmpty())
        // a password field: nothing of it
        start(android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD); svc.aiForTest().testKey = "test"; svc.showContentForTest("THEMES"); assertTrue(els().none { it is PanelEl.Btn && it.label == "עיצוב לפי תיאור" })
    }

    private fun views(v: View): List<View> = if (v is android.view.ViewGroup) listOf(v) + (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else listOf(v)
    private fun shot(v: View, name: String) = save(Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }, name)
    @Test @Config(qualifiers = "iw-rIL-w412dp-h915dp-420dpi") fun inTheLookScreen(): Unit = FakeAiServer().use { srv ->
        srv.reply = JSONObject().put("candidates", org.json.JSONArray().put(JSONObject().put("content", JSONObject().put("parts", org.json.JSONArray().put(JSONObject().put("text", answer())))).put("finishReason", "STOP"))).toString()
        app.getSharedPreferences("settings", 0).edit().putString("seen_version", "x").commit(); prefs.themeId = "monsters"
        val a = org.robolectric.Robolectric.buildActivity(SettingsActivity::class.java, android.content.Intent().putExtra("section", "theme")).setup().get(); shadowOf(Looper.getMainLooper()).idle()
        val s = a.screen as LookScreen; shot(a.window.decorView, "look")
        s.view.measure(View.MeasureSpec.makeMeasureSpec(s.view.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(s.view.height + maxOf(0, s.body.height - s.scroll.height), View.MeasureSpec.EXACTLY)); s.view.layout(0, 0, s.view.measuredWidth, s.view.measuredHeight); shot(s.view, "look_all")
        fun press(v: View, text: String) { val t = views(v).first { (it as? android.widget.TextView)?.text?.toString() == text || it.contentDescription?.toString() == text }; generateSequence(t) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick(); shadowOf(Looper.getMainLooper()).idle() }
        s.prepareClient = { it.testKey = "test"; it.geminiBase = srv.base }
        press(s.view, "עיצוב לפי תיאור, עם בינה מלאכותית"); org.robolectric.shadows.ShadowDialog.getLatestDialog().let { d -> assertTrue("AI is off: explained", views(d.window!!.decorView).any { (it as? android.widget.TextView)?.text == "להפעלה" }); d.dismiss() }
        prefs.aiEnabled = true; prefs.aiProvider = AiProvider.GEMINI
        press(s.view, "עיצוב לפי תיאור, עם בינה מלאכותית"); val d = org.robolectric.shadows.ShadowDialog.getLatestDialog(); val box = d.window!!.decorView
        fun lay(name: String) { shadowOf(Looper.getMainLooper()).idle(); box.measure(View.MeasureSpec.makeMeasureSpec((412 * dp).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((800 * dp).toInt(), View.MeasureSpec.AT_MOST)); box.layout(0, 0, box.measuredWidth, box.measuredHeight); shot(box, name) }
        lay("sheet_start"); assertEquals(0, srv.requests); press(box, "חללית של פינגווינים"); srv.delayMs = 300; press(box, "עיצוב"); lay("sheet_busy")
        idle { views(box).any { it is android.widget.ImageView && it.drawable != null && it.contentDescription != null } }; lay("sheet_ready"); press(box, "השתמש")
        assertFalse(d.isShowing); assertTrue(AiThemes.isAi(prefs.themeId)); shadowOf(Looper.getMainLooper()).idle(); shot(a.window.decorView, "look_mine")
        press(s.view, "שינוי שם או מחיקה של עיצובים"); org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView.let { press(it, "מחיקת חללית הפינגווינים") }
        org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView.let { press(it, "מחיקה") }; assertTrue(AiThemes.all(app).isEmpty())
    }
}
