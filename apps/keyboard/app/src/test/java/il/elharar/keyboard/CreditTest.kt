package il.elharar.keyboard

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The meter of the user's Claude credit. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "iw-rIL-w412dp-h915dp-xxhdpi")
class CreditTest : TextFeatureBase() {
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private val out = File("build/screenshots/credit").apply { mkdirs() }
    private fun shot(v: View, n: String) { val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); FileOutputStream(File(out, "$n.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun render(n: String) {
        val dm = app.resources.displayMetrics; root.layoutParams = ViewGroup.LayoutParams(-1, -2)
        root.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST)); root.layout(0, 0, root.measuredWidth, root.measuredHeight); idle(); shot(root, n)
    }
    private fun usage(i: Long, o: Long) = JSONObject().put("input_tokens", i).put("output_tokens", o)
    private val d = Credit.DOLLAR
    private fun reply(text: String, model: String, i: Long, o: Long, stop: String = "end_turn") {
        says(text); srv.reply = JSONObject(srv.reply).put("stop_reason", stop).put("model", model).put("usage", usage(i, o)).toString()
    }

    @Test fun pricesAreThoseOfTheList() {
        val m = 1_000_000L
        assertEquals("$0.10 for a million", d / 10, Credit.cost("claude-haiku-5-5", 100_000, 0, 0, 0)!! * 10); assertEquals(d / 2, Credit.cost("claude-haiku-5-5", 0, 0, 0, m))
        assertEquals("a long prompt costs five times as much", d / 2 * 2, Credit.cost("claude-haiku-5-5", 2 * m, 0, 0, 0))
        assertEquals(2 * d, Credit.cost("claude-sonnet-5-6", m, 0, 0, 0)); assertEquals(20 * d, Credit.cost("claude-opus-5-6", 0, 0, 0, m)); assertEquals("with a date", 5 * d, Credit.cost("claude-haiku-4-5-20251001", 0, 0, 0, m))
        assertEquals(d / 5, Credit.cost("claude-opus-5-6", 0, 0, m, 0)); assertEquals(5 * d, Credit.cost("claude-opus-5-6", 0, m, 0, 0)); assertNull(Credit.cost("claude-sonnet-9", m, 0, 0, 0))
        for (x in AiModels.CLAUDE) assertTrue(x.id, Credit.cost(x.id, 1, 0, 0, 1) != null)
    }

    @Test fun amountsAsPeopleWriteThem() {
        for ((s, n) in listOf("200" to 200 * d, "$187.42" to 187 * d + 42 * d / 100, "187,42" to 187 * d + 42 * d / 100, "1,200" to 1200 * d, " 0.5 " to d / 2, "0" to 0L)) assertEquals(s, n, Credit.amount(s))
        for (s in listOf("", "אין", "1.2.3", "99999999999999999999")) assertNull(s, Credit.amount(s))
        assertEquals("$199.99", Credit.dollars(200 * d - 1)); assertEquals("$0.05", Credit.dollars(d / 20)); assertEquals("פחות מסנט", Credit.price(200)); assertEquals("סנט אחד", Credit.price(d / 100)); assertEquals("37 סנט", Credit.price(37 * d / 100)); assertEquals("$1.20", Credit.price(d * 6 / 5))
    }

    @Test fun everyMonthItFillsAgainAndTheRestIsGone() {
        val sp = app.getSharedPreferences("credit_test", 0); sp.edit().clear().commit()
        var t = LocalDateTime.of(2027, 1, 20, 12, 0); val c = Credit(sp) { t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
        assertFalse(c.on); assertFalse("nothing is counted before it is asked for", c.charge("claude-opus-5-6", usage(1_000_000, 0))); assertFalse(c.on)
        c.set(50 * d, 200 * d, 31); c.charge("claude-opus-5-6", usage(1_000_000, 1_000_000)); assertEquals(26 * d, c.left); assertEquals(24 * d, c.today); assertEquals(1, c.todayCount)
        t = LocalDateTime.of(2027, 1, 30, 23, 0); assertEquals(26 * d, c.left); assertEquals("a new day", 0L, c.today)
        t = LocalDateTime.of(2027, 1, 31, 1, 0); assertEquals(200 * d, c.left); c.charge("claude-opus-5-6", usage(250_000, 0)); assertEquals(199 * d, c.left)
        t = LocalDateTime.of(2027, 2, 27, 12, 0); assertEquals(199 * d, c.left)
        t = LocalDateTime.of(2027, 2, 28, 12, 0); assertEquals("a short month", 200 * d, c.left)
        t = LocalDateTime.of(2027, 6, 5, 12, 0); assertEquals("after a long pause", 200 * d, c.left)
        assertFalse(c.charge("claude-opus-5-6", usage(40_000_000, 0))); assertTrue("told once, under a tenth", c.charge("claude-opus-5-6", usage(6_000_000, 0))); assertFalse(c.charge("claude-opus-5-6", usage(10, 0)))
        c.charge("claude-opus-5-6", usage(90_000_000, 0)); assertEquals("never under nothing", 0L, c.left); assertTrue(c.title().contains("נגמר"))
        c.charge("claude-new-1", usage(5, 5)); assertEquals(1, c.uncounted)
        c.set(20 * d, 0, 0); t = LocalDateTime.of(2028, 6, 5, 12, 0); assertEquals("bought once: no renewal", 20 * d, c.left); assertEquals(0, c.uncounted); c.off(); assertFalse(c.on); assertTrue(sp.all.isEmpty())
    }

    @Test fun everyAnswerGoesOffAtOnceAndIsShown() {
        start("שלום לכולם") { it.numberRow = true }; val c = Credit(Prefs(app).sp)
        svc.openToolsForTest(); idle(); assertTrue(els().none { it is PanelEl.Meter }); val t = els().filterIsInstance<PanelEl.Title>().first { it.btn?.label == "מד קרדיט" }; t.btn!!.action(); idle()
        assertEquals("credit", shadowOf(app).nextStartedActivity.getStringExtra("section"))
        c.set(200 * d, 200 * d, 5)
        reply("טקסט", "claude-haiku-5-5", 1000, 1000); svc.openToolsForTest(); idle(); tap("שפר ניסוח"); until { bodies().any { it.contains("הבקשה האחרונה") } }
        assertEquals(200 * d - 600_000, c.left); assertTrue(bodies().any { it == "הבקשה האחרונה: פחות מסנט · נשארו בערך $199.99" }); tap("סגור")
        val m = els().filterIsInstance<PanelEl.Meter>().single(); assertEquals("נשארו בערך $199.99", m.text); assertEquals("היום: פחות מסנט, בקשה אחת", m.side); render("tools_light")
        // An answer that can't be used was paid for as well.
        reply("", "claude-opus-5-6", 0, 1_000_000, "max_tokens"); tap("שפר ניסוח"); until { bodies().any { it.contains("ארוכה מדי") } }; assertEquals(180 * d - 600_000, c.left); tap("סגור")
        // Claude says that it is over.
        srv.status = 400; srv.reply = "{\"error\":{\"message\":\"Your credit balance is too low to access the Anthropic API.\"}}"; tap("שפר ניסוח"); until { bodies().any { it.contains("אין קרדיט") } }
        assertEquals(0L, c.left); tap("סגור"); assertTrue(els().filterIsInstance<PanelEl.Meter>().single().low); render("tools_empty")
        // Another provider, and a private field: no meter.
        Prefs(app).aiProvider = AiProvider.GEMINI; svc.openToolsForTest(); idle(); assertTrue(els().none { it is PanelEl.Meter })
        start("", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); Credit(Prefs(app).sp).set(d, 0, 0); svc.openToolsForTest(); idle(); assertTrue(els().none { it is PanelEl.Meter })
    }

    @Test fun anAnswerInPiecesIsCountedAlsoWhenItIsCutShort() {
        start(); val c = Credit(Prefs(app).sp); c.set(10 * d, 0, 0); srv.type = "text/event-stream"
        fun ev(o: JSONObject) = "data: $o\n\n"
        val begin = ev(JSONObject().put("type", "message_start").put("message", JSONObject().put("model", "claude-haiku-5-5").put("usage", usage(10_000, 1))))
        val piece = ev(JSONObject().put("type", "content_block_delta").put("delta", JSONObject().put("type", "text_delta").put("text", "x".repeat(3000))))
        var got: String? = null; var bad: String? = null
        fun ask() { got = null; bad = null; svc.aiForTest().make(AiAsk("s", "u", progress = {}), { true }) { o, e -> got = o; bad = e }; until { got != null || bad != null } }
        srv.reply = begin + piece + ev(JSONObject().put("type", "message_delta").put("delta", JSONObject().put("stop_reason", "end_turn")).put("usage", JSONObject().put("output_tokens", 20_000))); ask()
        assertEquals(3000, got!!.length); assertEquals("once, with the thinking", 10 * d - (10_000 * 100 + 20_000 * 500), c.left)
        val was = c.left; srv.reply = begin + piece; ask(); assertTrue(bad != null); assertEquals(was - (10_000 * 100 + 1000 * 500), c.left)
    }

    @Test fun inTheSettings() {
        for (q in listOf("+notnight", "+night")) {
            org.robolectric.RuntimeEnvironment.setQualifiers(q); app.getSharedPreferences("settings", 0).edit().clear().putString("seen_version", "x").commit(); Prefs(app).aiProvider = AiProvider.CLAUDE
            val a = Robolectric.buildActivity(SettingsActivity::class.java, Intent(app, SettingsActivity::class.java).putExtra("section", "credit")).setup().get(); idle(600)
            fun press(v: View, l: String) { views(v).filterIsInstance<TextView>().first { it.text.toString() == l }.let { x -> generateSequence<View>(x) { it.parent as? View }.first { it.hasOnClickListeners() } }.performClick(); idle(400) }
            fun texts() = views(a.screen.view).filterIsInstance<TextView>().map { it.text.toString() }
            press(a.screen.view, "הפעלת המד"); val s = ShadowDialog.getLatestDialog(); val v = s.window!!.decorView; val f = views(v).filterIsInstance<EditText>(); assertEquals(3, f.size)
            press(v, "שמירה"); assertTrue("an amount is needed", s.isShowing); f[0].setText("187.42"); f[1].setText("200"); press(v, "שמירה"); assertTrue("a day is needed", s.isShowing); f[2].setText("${LocalDate.now().dayOfMonth}"); shot(v, "sheet$q"); press(v, "שמירה")
            assertFalse(s.isShowing); assertTrue(texts().contains("נשארו בערך $187.42")); shot(a.window.decorView, "settings$q")
            Credit(Prefs(app).sp).charge("claude-opus-5-6", usage(1_000_000, 0)); a.screen.returned(); idle(); assertTrue(texts().contains("נשארו בערך $183.42"))
            press(a.screen.view, "עדכון"); press(ShadowDialog.getLatestDialog().window!!.decorView, "כיבוי המד"); assertFalse(Credit(Prefs(app).sp).on); assertTrue(texts().contains("הפעלת המד"))
        }
    }
}
