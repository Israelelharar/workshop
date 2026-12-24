package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.text.InputType
import android.text.Selection
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

/** Every panel and strip state inside the real keyboard window, in dark and light themes (level: render + JVM behavior). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class PanelRenderTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val out = File("build/screenshots/panels").apply { mkdirs() }
    private lateinit var svc: MyKeyboardService
    private lateinit var root: View
    private lateinit var ic: ServiceTest.FakeIc

    private fun start(theme: String, set: android.content.SharedPreferences.Editor.() -> Unit = {}) {
        app.getSharedPreferences("settings", 0).edit().clear().putString("theme", theme).putInt("tips_shown", 99).apply(set).commit()
        svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        root = svc.onCreateInputView()
        ic = ServiceTest.FakeIc(View(app)); ic.extracted = true
        Selection.setSelection(ic.editable, 0)
        svc.testIc = ic
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT; it.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION }
        svc.testInfo = info
        svc.onStartInputView(info, false)
        idle()
    }
    private fun idle(ms: Long = 60) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun render(name: String, w: Int = 1236) {
        root.layoutParams = android.view.ViewGroup.LayoutParams(-1, -2)
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        idle()
        val b = Bitmap.createBitmap(root.measuredWidth, root.measuredHeight, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(b))
        FileOutputStream(File(out, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun drag(v: View, dy: Float, x: Float = v.width / 2f) {
        val y0 = v.height * 0.6f
        fun ev(a: Int, y: Float, t: Long) = v.dispatchTouchEvent(MotionEvent.obtain(0, t, a, x, y, 0))
        ev(MotionEvent.ACTION_DOWN, y0, 0)
        for (i in 1..10) ev(MotionEvent.ACTION_MOVE, y0 - dy * i / 10, i * 100L)
        ev(MotionEvent.ACTION_MOVE, y0 - dy, 2000); ev(MotionEvent.ACTION_CANCEL, y0 - dy, 2100)
    }

    private val themes = listOf("dark", "light", "jerusalem", "citrus", "mosaic", "sea")

    private fun fakeShots() = object : ShotSource {
        override fun allowed() = true
        override fun recent(maxAgeMs: Long, limit: Int) = (1..6).map { Shot(android.net.Uri.parse("content://media/external/images/media/$it"), System.currentTimeMillis() - it * it * 25 * 60_000L, "image/png") }
        override fun thumbnail(shot: Shot, px: Int): Bitmap {
            val b = Bitmap.createBitmap(180, 390, Bitmap.Config.ARGB_8888); val c = Canvas(b); val n = shot.uri.lastPathSegment!!.toInt()
            c.drawColor(listOf(0xFFF4F6FA, 0xFF17212B, 0xFFFFF3E0, 0xFF0B141A, 0xFFE8F5E9, 0xFF2F6BFF)[n - 1].toInt())
            val p = android.graphics.Paint().apply { color = if (n % 2 == 0) 0x55FFFFFF else 0x33000000 }
            for (i in 0..9) c.drawRoundRect(if (i % 3 == 0) 60f else 14f, 40f + i * 34f, if (i % 3 == 0) 166f else 120f, 64f + i * 34f, 10f, 10f, p)
            return b
        }
        override fun open(uri: android.net.Uri) = null
    }

    private val copied = listOf(
        "https://www.youtube.com/watch?v=dQw4w9WgXcQ", "054-123-4567", "קוד האימות שלך הוא 482913. אין למסור אותו לאיש.",
        "רחוב הרצל 25, דירה 4, קומה 2, רמת גן. הקוד בכניסה בצד ימין, תתקשרו כשאתם מגיעים ונפתח לכם את השער", "dana.levi@example.co.il",
        "חלב, ביצים, לחם, עגבניות, מלפפונים", "ok", "פגישה ביום שלישי ב-10:00", "https://he.wikipedia.org/wiki/מקלדת", "תודה רבה ושבת שלום!",
    )

    @Test fun clipboard() {
        for (t in themes) {
            start(t) { putBoolean("clip_history", true).putBoolean("clip_shots", true) }
            svc.shots = fakeShots(); svc.ioInline = true
            val h = ClipHistory(Prefs(app)); for (c in copied.reversed()) h.add(c); h.togglePin(copied[3])
            svc.showContentForTest("CLIP"); idle(); render("clip_$t")
            drag(svc.panelForTest(), 380f); render("clip_${t}_2")
        }
        start("dark") { putBoolean("clip_history", true).putBoolean("clip_shots", true) }
        svc.showContentForTest("CLIP"); render("clip_empty_dark")
        start("light"); svc.showContentForTest("CLIP"); render("clip_off_light")
        assertTrue(svc.panelForTest().elementsForTest().any { it is PanelEl.Empty })
    }

    @Test fun clipboardSearch() {
        start("light") { putBoolean("clip_history", true) }
        val h = ClipHistory(Prefs(app)); for (c in copied) h.add(c)
        svc.showContentForTest("CLIP"); render("clip_search_before")
        (svc.panelForTest().elementsForTest().first { it is PanelEl.Title } as PanelEl.Title).btn!!.action(); idle()
        svc.onText("ש"); svc.onText("ל"); idle(); render("clip_search_strip")
        assertEquals("nothing is typed in the app", "", ic.editable.toString())
        svc.stripForTest().first { it.style == BarStyle.CHIP_ACCENT }.action!!.invoke(); idle(); render("clip_search_cards")
        val cards = svc.panelForTest().elementsForTest().filterIsInstance<PanelEl.Clip>()
        assertTrue(cards.isNotEmpty() && cards.all { "של" in it.text })
        cards[0].action(); idle()
        assertEquals(cards[0].text, ic.editable.toString())
    }

    @Test fun tools() {
        for (t in themes) {
            start(t) { putBoolean("ai_enabled", true).putString("ai_provider", AiProvider.GEMINI).putBoolean("incognito", t == "dark") }
            svc.aiForTest().testKey = "k"
            ic.commitText("היי מה קורה, אפשר לדבר היום בערב?", 1)
            svc.showContentForTest("TOOLS"); render("tools_$t")
            drag(svc.panelForTest(), 620f); render("tools_${t}_ai")
            svc.injectAiResultForTest(AiAction.FORMAL, "שלום רב, האם יתאפשר לך לשוחח איתי היום בשעות הערב? אשמח לתאם שעה שנוחה לך."); render("tools_${t}_result")
        }
        start("rashi"); svc.showContentForTest("TOOLS"); render("tools_rashi_no_ai"); drag(svc.panelForTest(), 620f); render("tools_rashi_no_ai_2")
        for (t in listOf("dark", "light")) {
            val p = PanelView(app).apply { theme = Themes.byId(app, t); panelHeight = 800 }
            p.setContent(listOf(PanelEl.Title("תקן שגיאות", "fix"), PanelEl.Loading("חושב… (Gemini)"), PanelEl.Body("התוצאה תוצג כאן קודם. הטקסט שלך לא משתנה עד שתאשר.", tone = PanelEl.Tone.NOTE),
                PanelEl.Btn("ביטול", "close", footer = true) {}))
            root = p; render("loading_$t")
            p.setContent(listOf(PanelEl.Title("ניקוד אוטומטי", "niqqud"), PanelEl.Body("⚠ שים לב: הבינה המלאכותית שינתה גם אותיות או מילים. בדוק לפני שמחילים.", tone = PanelEl.Tone.WARN),
                PanelEl.Body("שָׁלוֹם עוֹלָם, מָה שְׁלוֹמְכֶם הַיּוֹם?", boxed = true, tone = PanelEl.Tone.RESULT), PanelEl.Btn("החל על הטקסט", "done", BarStyle.CHIP_ACCENT, footer = true) {},
                PanelEl.Btn("העתק", "copy", footer = true) {}, PanelEl.Btn("סגור", "close", footer = true) {}))
            render("warn_$t")
        }
    }

    @Test fun editingThemesLanguages() {
        for (t in themes) {
            start(t)
            ic.commitText("זה טקסט *חשוב*", 1)
            svc.showContentForTest("EDIT"); idle(); render("edit_$t")
            svc.showContentForTest("THEMES"); idle(); render("themes_$t")
            svc.showContentForTest("LANGS"); render("langs_$t")
        }
    }

    @Test fun emoji() {
        for (t in themes) {
            start(t) { putString("emoji_recent", "😂 ❤️ 🙏 👍 🥳 😍 🔥 👏🏽 😊 🎉"); putString("emoji_counts", "🍕\u000112\n⚽\u00019\n🎵\u00015") }
            svc.showContentForTest("EMOJI"); render("emoji_$t")
            val ep = find(root, EmojiPanel::class.java)!!
            drag(ep, 700f); render("emoji_${t}_2")
            ep.open(EmojiPanel.Tab.FACES); render("emoji_${t}_faces")
            ep.open(EmojiPanel.Tab.PHRASES); render("emoji_${t}_phrases")
        }
        val ep = find(root, EmojiPanel::class.java)!!
        ep.open(EmojiPanel.Tab.EMOJI)
        val (x, y) = ep.centerOf("👋")!!
        ep.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0)); idle(500); render("emoji_tones")
        ep.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, x, y, 0))
    }

    @Test fun oneHandedPanels() {
        start("dark") { putInt("one_hand", 1).putBoolean("clip_history", true) }
        ClipHistory(Prefs(app)).add(copied[3]); ClipHistory(Prefs(app)).add(copied[0])
        for (m in listOf("TOOLS", "EDIT", "EMOJI", "CLIP", "THEMES")) { svc.showContentForTest(m); render("onehand_${m.lowercase()}") }
        assertTrue(svc.panelForTest().width < 1100)
    }

    @Test @Config(qualifiers = "w915dp-h412dp-land-xxhdpi") fun landscapePanels() {
        start("light") { putBoolean("clip_history", true) }
        ClipHistory(Prefs(app)).add(copied[3]); ClipHistory(Prefs(app)).add(copied[0])
        for (m in listOf("TOOLS", "EDIT", "EMOJI", "CLIP", "THEMES")) { svc.showContentForTest(m); render("land_${m.lowercase()}", 2745) }
        // Every editing key is still big enough to hit.
        svc.showContentForTest("EDIT"); render("land_edit", 2745)
        for (b in svc.panelForTest().elementsForTest().filterIsInstance<PanelEl.Btn>()) assertTrue(b.label, svc.panelForTest().rectForTest(b)!!.height() > 24 * 3)
    }

    /** A copied message is shown with who gets it; a key is not shown at all; an answer says what was sent with the question. */
    @Test fun askingAndReplying() {
        for (t in listOf("dark", "light", "aurora")) FakeAiServer().use { srv ->
            start(t) { putBoolean("ai_enabled", true).putString("ai_provider", AiProvider.CLAUDE) }
            srv.reply = """{"candidates":[{"content":{"parts":[{"text":"הודעה חמה ומרגשת. אפשר לקצר קצת."}]}}]}"""
            Prefs(app).aiProvider = AiProvider.GEMINI; svc.aiForTest().testKey = "k"; svc.aiForTest().geminiBase = srv.base
            fun btn(l: String) = svc.panelForTest().elementsForTest().filterIsInstance<PanelEl.Btn>().first { it.label == l }.let { it.action(); idle() }
            val cm = app.getSystemService(android.content.ClipboardManager::class.java)
            cm.setPrimaryClip(android.content.ClipData.newPlainText("t", "היי, מתי אתה מגיע היום? כדאי להביא גם שתייה"))
            svc.openToolsForTest(); if (svc.panelForTest().elementsForTest().none { it is PanelEl.Btn && it.label == "הצע תשובה" }) btn("עוד פעולות"); btn("הצע תשובה"); render("ask_confirm_$t"); btn("ביטול")
            cm.setPrimaryClip(android.content.ClipData.newPlainText("t", "sk-ant-api03-abcdefgh12345")); btn("הצע תשובה"); render("ask_key_$t"); btn("סגור")
            ic.commitText("אני בדרך", 1); btn("שאל AI"); render("ask_box_$t")
            svc.onText("מה דעתך"); svc.onKey(svc.keyboardForTest().layout.rows.flatMap { it.keys }.first { it.code == Codes.ENTER })
            val end = System.currentTimeMillis() + 5000
            while (System.currentTimeMillis() < end && svc.panelForTest().elementsForTest().none { it is PanelEl.Btn && it.label == "העתק" }) { idle(50); Thread.sleep(10) }
            render("ask_answer_$t"); assertTrue(svc.panelForTest().elementsForTest().any { it is PanelEl.Body && it.text == "נשלח עם השאלה: הטקסט שבשדה" })
        }
    }

    @Test fun strips() {
        for (t in listOf("dark", "light", "jerusalem", "citrus", "mosaic", "sea")) {
            val th = Themes.byId(app, t)
            val rows = listOf(
                listOf(BarItem(icon = "grid", style = BarStyle.ICON), BarItem("שלומי", weight = 1f), BarItem("שלום", style = BarStyle.BEST, weight = 1.2f), BarItem("שלוש", weight = 1f)),
                listOf(BarItem(icon = "grid", style = BarStyle.ICON), BarItem("\"להתראות\"", weight = 1f), BarItem("להתראות", style = BarStyle.BEST, weight = 1.2f), BarItem("להתארגנות", weight = 1f), BarItem("👋")),
                listOf("hide", "settings", "palette", "undo", "cursor", "translate", "ai", "mic", "clipboard", "emoji").map { BarItem(if (it == "clipboard") "on" else if (it == "undo") "off" else "", it, BarStyle.ICON) },
                listOf(BarItem(icon = "grid", style = BarStyle.ICON), BarItem("שחזר מה שנמחק", "undo", BarStyle.CHIP_ACCENT), BarItem(icon = "close", style = BarStyle.ICON)),
                listOf(BarItem(icon = "close", style = BarStyle.ICON), BarItem("לאנגלית", style = BarStyle.CHIP_ACCENT), BarItem("שלום, מה שלומך היום", "translate", BarStyle.FIELD, weight = 1f, busy = true)),
                listOf(BarItem(icon = "close", style = BarStyle.ICON), BarItem("לאנגלית", style = BarStyle.CHIP_ACCENT), BarItem("", "translate", BarStyle.FIELD, weight = 1f, hint = "כתבו כאן - התרגום נכנס לשיחה")),
                listOf(BarItem(icon = "close", style = BarStyle.ICON), BarItem("לעברית", style = BarStyle.CHIP_ACCENT), BarItem("⚠ הגעת למכסה, ננסה שוב", "translate", BarStyle.FIELD, weight = 1f)),
                listOf(BarItem("נכתב בשדה…", weight = 1f), BarItem("מקשיב · עצירה", "mic", BarStyle.CHIP_DANGER)),
                listOf(BarItem(icon = "close", style = BarStyle.ICON), BarItem("", "ask", BarStyle.FIELD, weight = 1f, hint = "שאלה · גם מה שכתבת יישלח"), BarItem("שאל", "send", BarStyle.CHIP_ACCENT)),
                listOf(BarItem(icon = "grid", style = BarStyle.ICON), BarItem("הדבק: פגישה ביום שלישי בעשר", "clipboard", BarStyle.CHIP, weight = 1f)),
                listOf(BarItem(icon = "close", style = BarStyle.ICON), BarItem("אוטומטי", "wand", BarStyle.CHIP_ACCENT)) + MyKeyboardService.NIQQUD.map { BarItem(MyKeyboardService.niqqudSample(it.first)) },
            )
            val col = android.widget.LinearLayout(app).apply { orientation = android.widget.LinearLayout.VERTICAL }
            for (r in rows) col.addView(TopBar(app).apply { theme = th; setItems(r) }, android.widget.LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 6 })
            root = col; render("strip_$t")
        }
    }

    private fun <T : View> find(v: View, c: Class<T>): T? {
        if (c.isInstance(v)) return c.cast(v)
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), c)?.let { return it }
        return null
    }
}

/** WhatsApp formatting, lists, cursor jumps, clip kinds, emoji counts: pure text logic (level: unit). */
@RunWith(RobolectricTestRunner::class)
class PanelLogicTest {
    /** Applies an edit the way a text field would; "|" marks the cursor, "[...]" a selection. */
    private fun run(marked: String, f: (String, String, String) -> TextFormat.Edit): String {
        val a = marked.indexOfFirst { it == '|' || it == '[' }; val sel = marked[a] == '['
        val b = if (sel) marked.indexOf(']') else a
        val before = marked.substring(0, a); val mid = if (sel) marked.substring(a + 1, b) else ""; val after = marked.substring(b + 1)
        val e = f(before, mid, after)
        assertEquals("the replaced text is what was there", (before + mid + after).substring(before.length - e.delBefore, before.length + mid.length + e.delAfter), e.old)
        val head = before.dropLast(e.delBefore); val tail = after.drop(e.delAfter)
        return head + e.new.substring(0, e.selStart) + (if (e.selStart == e.selEnd) "|" else "[" + e.new.substring(e.selStart, e.selEnd) + "]") + e.new.substring(e.selEnd) + tail
    }
    private fun wrap(s: String, m: TextFormat.Mark) = run(s) { a, b, c -> TextFormat.wrap(a, b, c, m) }
    private fun line(s: String, k: TextFormat.Line) = run(s) { a, b, c -> TextFormat.line(a, b, c, k) }
    private val B = TextFormat.Mark.BOLD; private val I = TextFormat.Mark.ITALIC; private val S = TextFormat.Mark.STRIKE; private val M = TextFormat.Mark.MONO

    @Test fun wrapsTheSelectionAndTogglesOff() {
        assertEquals("אמרתי *[שלום]* לכולם", wrap("אמרתי [שלום] לכולם", B))
        assertEquals("אמרתי [שלום] לכולם", wrap("אמרתי *[שלום]* לכולם", B))
        assertEquals("marks inside the selection come off too", "אמרתי [שלום] לכולם", wrap("אמרתי [*שלום*] לכולם", B))
        assertEquals("_[a b]_", wrap("[a b]", I)); assertEquals("~[a b]~", wrap("[a b]", S)); assertEquals("```[a b]```", wrap("[a b]", M))
        assertEquals("[a b]", wrap("```[a b]```", M))
    }

    @Test fun spacesStayOutsideTheMarks() { assertEquals("x  *[מילה]*  y", wrap("x [ מילה ] y", B)) }

    @Test fun worksOnTheWordAtTheCursor() {
        assertEquals("שלום *עולם*|", wrap("שלום עולם|", B))
        assertEquals("שלום עולם|", wrap("שלום *עולם*|", B))
        assertEquals("the cursor stays in the word", "*של|ום* עולם", wrap("של|ום עולם", B))
        assertEquals("של|ום עולם", wrap("*של|ום* עולם", B))
        assertEquals("nothing typed yet: a pair to type in", "שלום *|*", wrap("שלום |", B))
        assertEquals("שלום |", wrap("שלום *|*", B))
        assertEquals("*|*", wrap("|", B))
    }

    @Test fun marksCombine() {
        val both = wrap("*[טקסט]*", I)
        assertEquals("_*[טקסט]*_", both)
        assertEquals("the outer one alone comes off", "_[טקסט]_", wrap(both, B))
        assertEquals("*[טקסט]*", wrap(both, I))
        assertEquals("monospace goes inside, nothing in it is formatted", "*```[טקסט]```*", wrap("*[טקסט]*", M))
        assertTrue(TextFormat.isOn("_*", "טקסט", "*_", B)); assertTrue(!TextFormat.isOn("_", "טקסט", "_", B))
    }

    @Test fun everyLineOfASelectionIsWrappedByItself() {
        // WhatsApp ignores a bold mark that is closed on another line.
        assertEquals("[*אחת*\n\n*שתיים*]", wrap("[אחת\n\nשתיים]", B))
        assertEquals("[אחת\n\nשתיים]", wrap("[*אחת*\n\n*שתיים*]", B))
        assertEquals("a line that lacks it gets it", "[*אחת*\n*שתיים*]", wrap("[*אחת*\nשתיים]", B))
        assertEquals("```[a\nb]```", wrap("[a\nb]", M))
    }

    @Test fun underscoresInsideAWordAreNotItalics() { assertEquals("_snake_case_|", wrap("snake_case|", I)) }

    @Test fun listsAndQuotes() {
        assertEquals("קניות\n- חלב|", line("קניות\nחלב|", TextFormat.Line.BULLET))
        assertEquals("קניות\nחלב|", line("קניות\n- חלב|", TextFormat.Line.BULLET))
        assertEquals("[1. א\n2. ב\n3. ג]", line("[א\nב\nג]", TextFormat.Line.NUMBER))
        assertEquals("one kind replaces the other", "[- א\n- ב]", line("[1. א\n2. ב]", TextFormat.Line.BULLET))
        assertEquals("numbers go on from the line above", "1. א\n2. |", line("1. א\n|", TextFormat.Line.NUMBER))
        assertEquals("> של|ום", line("של|ום", TextFormat.Line.QUOTE))
        assertEquals("- |", line("|", TextFormat.Line.BULLET)); assertEquals("|", line("- |", TextFormat.Line.BULLET))
        assertEquals("text after the lines is untouched", "- א|\nב", line("א|\nב", TextFormat.Line.BULLET))
        assertTrue(TextFormat.isLineOn("- א", "", "", TextFormat.Line.BULLET))
    }

    /** Any text, any selection: taking the mark off again gives back the text (marks were not there before). */
    @Test fun wrapTwiceIsTheOriginal() {
        val r = kotlin.random.Random(7); val abc = "אבג def.,!12 \n"
        repeat(4000) {
            val s = buildString { repeat(r.nextInt(0, 14)) { append(abc[r.nextInt(abc.length)]) } }
            val a = r.nextInt(s.length + 1); val b = r.nextInt(a, s.length + 1)
            for (m in TextFormat.Mark.values()) {
                val e = TextFormat.wrap(s.substring(0, a), s.substring(a, b), s.substring(b), m)
                val t = s.substring(0, a - e.delBefore) + e.new + s.substring(b + e.delAfter)
                val x = a - e.delBefore + e.selStart; val y = a - e.delBefore + e.selEnd
                val e2 = TextFormat.wrap(t.substring(0, x), t.substring(x, y), t.substring(y), m)
                assertEquals("'$s' $a..$b $m -> '$t'", s, t.substring(0, x - e2.delBefore) + e2.new + t.substring(y + e2.delAfter))
            }
        }
    }

    @Test fun undoFindsTheInsertAroundTheSelection() {
        assertEquals(6, TextFind.around("x *שלום*", "", "", "*שלום*")); assertEquals(1, TextFind.around("x *", "שלום", "* y", "*שלום*"))
        assertEquals(-1, TextFind.around("x *שלום*", "abc", "", "*שלום*")); assertEquals(-1, TextFind.around("אחר", "", "", "*שלום*"))
    }

    @Test fun jumps() {
        val s = "שלום, עולם יפה\nhello big world"
        assertEquals(4, TextNav.word(s, 0, true)); assertEquals(10, TextNav.word(s, 4, true)); assertEquals(6, TextNav.word(s, 10, false)); assertEquals(0, TextNav.word(s, 3, false))
        assertEquals(14, TextNav.line(s, 3, true)); assertEquals(0, TextNav.line(s, 3, false)); assertEquals(15, TextNav.line(s, 20, false)); assertEquals(s.length, TextNav.line(s, 20, true))
        assertEquals(15, TextNav.line(s, 15, false)); assertEquals(14, TextNav.line(s, 14, true))
        assertTrue(TextNav.rtl(s, 3)); assertTrue(!TextNav.rtl(s, 20)); assertTrue(TextNav.rtl("12 שלום", 0))
        assertEquals(6 until 10, TextNav.wordAt(s, 8)); assertEquals(null, TextNav.wordAt("a  b", 2))
    }

    @Test fun clipKinds() {
        fun k(s: String) = ClipKind.of(s)
        for (s in listOf("https://a.co/x?y=1", "www.ynet.co.il", "example.com/path", "maccabi4u.co.il")) assertEquals(s, ClipKind.LINK, k(s))
        assertEquals(ClipKind.MAIL, k("dana.levi+1@example.co.il"))
        for (s in listOf("054-1234567", "+972 54 123 4567", "03-6123456", "*2700", "1-800-123-456", "(02) 5001234")) assertEquals(s, if (s.startsWith("(")) ClipKind.TEXT else ClipKind.PHONE, k(s))
        for (s in listOf("482913", "4829", "123-456", "קוד האימות שלך הוא 482913", "Your code is 5521")) assertEquals(s, ClipKind.CODE, k(s))
        for (s in listOf("שלום", "12.3.2026", "מחיר 1200 ש\"ח", "פגישה ב-10:00", "https://a.co ועוד טקסט", "ok.", "123")) assertEquals(s, ClipKind.TEXT, k(s))
        assertEquals("קוד 482913", ClipKind.CODE.note("קוד האימות שלך הוא 482913. בתוקף ל-10 דקות"))
        assertEquals("youtube.com", ClipKind.LINK.note("https://www.youtube.com/watch?v=1")); assertEquals("youtube.com/watch?v=1", ClipKind.LINK.shown("https://www.youtube.com/watch?v=1"))
    }

    @Test fun mostUsedEmoji() {
        var raw = ""
        repeat(5) { raw = EmojiCounts.add(raw, "😂") }; repeat(3) { raw = EmojiCounts.add(raw, "👍") }; raw = EmojiCounts.add(raw, "🍕")
        assertEquals(listOf("😂", "👍"), EmojiCounts.top(raw, 8)); assertEquals(listOf("👍"), EmojiCounts.top(raw, 8, except = setOf("😂")))
        for (i in 0..200) raw = EmojiCounts.add(raw, "e$i")
        val m = EmojiCounts.parse(raw); assertTrue(m.size <= 80); assertTrue("e200" in m); assertEquals(5, m["😂"])
        repeat(400) { raw = EmojiCounts.add(raw, "😂") }; assertTrue(EmojiCounts.parse(raw)["😂"]!! <= 200)
    }

    @Test fun textFacesKeepTheirShapeInHebrew() {
        assertEquals("(╯°□°)╯", Kaomoji.forField("(╯°□°)╯", false)); assertEquals("\u200E(╯°□°)╯\u200E", Kaomoji.forField("(╯°□°)╯", true))
        assertTrue(Phrases.GROUPS.flatMap { it.second }.let { l -> l.size == l.toSet().size && listOf("מזל טוב", "שבת שלום", "חג שמח", "רפואה שלמה", "בהצלחה").all { w -> l.any { it.startsWith(w) } } })
    }

    /** Every theme, every text color used on panels: at least 4.5:1 on whatever is behind it. */
    @Test fun panelTextIsReadableInEveryTheme() {
        for (t in Themes.ALL) {
            val u = UiColors(t)
            for ((name, c) in listOf("soft" to u.soft, "accentInk" to u.accentInk)) for (bg in listOf(t.bgTop, t.bgBottom, u.tile))
                assertTrue("${t.id} $name", UiColors.contrast(c, bg) >= 4.5 || c == (t.label or (0xFF shl 24)))
            assertTrue("${t.id} accent", UiColors.contrast(u.onAccent, u.accent) >= 4.45 && UiColors.contrast(u.onAccent, u.accent2) >= 4.45)
            assertTrue("${t.id} ai", UiColors.contrast(u.aiInk, u.aiTile) >= 4.5); assertTrue("${t.id} on", UiColors.contrast(u.onInk, u.onTile) >= 4.5)
        }
    }
}

/** The panels driven through the real service with real touches and as TalkBack does it (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class PanelBehaviorTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var svc: MyKeyboardService
    private lateinit var ic: ServiceTest.FakeIc
    private lateinit var root: View

    private fun start(type: Int = InputType.TYPE_CLASS_TEXT, extracted: Boolean = true, set: android.content.SharedPreferences.Editor.() -> Unit = {}) {
        app.getSharedPreferences("settings", 0).edit().clear().putInt("tips_shown", 99).apply(set).commit()
        svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        root = svc.onCreateInputView()
        ic = ServiceTest.FakeIc(View(app)); ic.extracted = extracted
        Selection.setSelection(ic.editable, 0)
        svc.testIc = ic
        val info = EditorInfo().also { it.inputType = type; it.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION }
        svc.testInfo = info; svc.onStartInputView(info, false); idle()
    }
    private fun idle(ms: Long = 60) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun layout() {
        root.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight); idle()
    }
    private fun open(c: String) { svc.showContentForTest(c); layout() }
    private val panel get() = svc.panelForTest()
    private fun btn(label: String) = panel.elementsForTest().filterIsInstance<PanelEl.Btn>().first { it.label == label }
    private fun text() = ic.editable.toString()
    private fun sel() = Selection.getSelectionStart(ic.editable) to Selection.getSelectionEnd(ic.editable)
    private fun ev(v: View, a: Int, x: Float, y: Float) { v.dispatchTouchEvent(MotionEvent.obtain(0, android.os.SystemClock.uptimeMillis(), a, x, y, 0)) }
    private fun tap(label: String) { val r = panel.rectForTest(btn(label))!!; ev(panel, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY()); ev(panel, MotionEvent.ACTION_UP, r.centerX(), r.centerY()); idle() }

    @Test fun boldFromTheEditingPanelTogglesAndUndoes() {
        start(); ic.commitText("שלום עולם", 1); ic.setSelection(5, 9); open("EDIT")
        tap("מודגש")
        assertEquals("שלום *עולם*", text()); assertEquals("the word stays selected", 6 to 10, sel()); assertEquals(true, btn("מודגש").on)
        tap("נטוי"); assertEquals("שלום _*עולם*_", text())
        tap("מודגש"); assertEquals("שלום _עולם_", text()); assertEquals(false, btn("מודגש").on)
        repeat(3) { svc.undoForTest(); idle() }
        assertEquals("שלום עולם", text())
    }

    @Test fun formattingWorksInAppsThatDontReportTheCursor() {
        start(extracted = false); ic.commitText("שלום ", 1); open("EDIT")
        tap("מודגש"); assertEquals("שלום **", text()); assertEquals("between the marks", 6 to 6, sel())
        ic.commitText("כן", 1); idle(); tap("רשימה")
        assertEquals("- שלום *כן*", text()); assertEquals("the cursor stays after the word", 10 to 10, sel())
    }

    @Test fun formattingIsOffInPasswordFields() {
        start(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); ic.commitText("abc", 1); open("EDIT")
        assertTrue(!btn("מודגש").enabled); tap("מודגש"); assertEquals("abc", text())
    }

    @Test fun jumpsGoWhereTheyPoint() {
        start(); ic.commitText("שלום עולם יפה", 1); open("EDIT")
        tap("מילה ימינה"); assertEquals("in Hebrew right is back", 10 to 10, sel())
        tap("לקצה הימני של השורה"); assertEquals(0 to 0, sel()); tap("מילה שמאלה"); assertEquals(4 to 4, sel())
        tap("סימון"); tap("מילה שמאלה"); assertEquals("selecting extends", 4 to 9, sel())
        svc.showContentForTest("KEYS"); ic.editable.clear(); ic.commitText("one two", 1); open("EDIT")
        assertEquals("selecting is off again", false, btn("סימון").on)
        tap("מילה שמאלה"); assertEquals(4 to 4, sel()); tap("לקצה הימני של השורה"); assertEquals(7 to 7, sel())
    }

    @Test fun aHeldArrowKeepsGoingAndStops() {
        start(); ic.commitText("abc", 1); open("EDIT"); ic.keys.clear()
        val r = panel.rectForTest(btn("שמאלה"))!!
        ev(panel, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY()); assertEquals("moves on touch", 1, ic.keys.size)
        idle(800); val n = ic.keys.size; assertTrue("repeats: $n", n in 6..12)
        ev(panel, MotionEvent.ACTION_UP, r.centerX(), r.centerY()); idle(500); assertEquals("stops on lift", n, ic.keys.size)
    }

    @Test fun trackpadMovesTheCursor() {
        start(); ic.commitText("abc", 1); open("EDIT"); ic.keys.clear()
        val r = panel.rectForTest(panel.elementsForTest().first { it is PanelEl.Pad })!!; val dp = app.resources.displayMetrics.density
        ev(panel, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY())
        for (i in 1..12) ev(panel, MotionEvent.ACTION_MOVE, r.centerX() - i * 3 * dp, r.centerY())
        ev(panel, MotionEvent.ACTION_UP, r.centerX() - 36 * dp, r.centerY())
        assertEquals(List(3) { android.view.KeyEvent.KEYCODE_DPAD_LEFT }, ic.keys)
        idle(500)
        ic.setSelection(1, 1)
        repeat(2) { ev(panel, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY()); ev(panel, MotionEvent.ACTION_UP, r.centerX(), r.centerY()) }
        assertEquals("a double tap selects the word", 0 to 3, sel())
    }

    @Test fun pinnedClipsCannotBeDeletedBySlip() {
        start { putBoolean("clip_history", true) }
        val h = ClipHistory(Prefs(app)); h.add("א"); h.add("ב"); open("CLIP")
        fun card(t: String) = panel.elementsForTest().filterIsInstance<PanelEl.Clip>().first { it.text == t }
        val r = panel.rectForTest(card("א"))!!; val dp = app.resources.displayMetrics.density
        fun at(x: Float) { ev(panel, MotionEvent.ACTION_DOWN, x, r.bottom - 19 * dp); ev(panel, MotionEvent.ACTION_UP, x, r.bottom - 19 * dp); idle() }
        at(r.left + 23 * dp)
        assertTrue(ClipHistory(Prefs(app)).all().first { it.text == "א" }.pinned)
        val r2 = panel.rectForTest(card("א"))!!
        ev(panel, MotionEvent.ACTION_DOWN, r2.left + 61 * dp, r2.bottom - 19 * dp); ev(panel, MotionEvent.ACTION_UP, r2.left + 61 * dp, r2.bottom - 19 * dp); idle()
        assertEquals("where delete was is now part of the card: it pastes", "א", text()); assertEquals(2, ClipHistory(Prefs(app)).all().size)
        open("CLIP"); card("ב").onDelete!!(); idle(); assertEquals(listOf("א"), ClipHistory(Prefs(app)).all().map { it.text })
    }

    @Test fun greetingsAndFacesAreTyped() {
        start(); ic.commitText("היי", 1)
        svc.onPhrase("שבת שלום 🕯️🕯️", false); idle(); assertEquals("היי שבת שלום 🕯️🕯️", text())
        ic.editable.clear(); svc.onPhrase("¯\\_(ツ)_/¯", true); idle(); assertEquals("\u200E¯\\_(ツ)_/¯\u200E", text())
    }

    @Test fun privateModeRemembersNoEmoji() {
        start { putBoolean("incognito", true) }; open("EMOJI")
        svc.onEmoji("🍕"); idle(); assertEquals("🍕", text()); assertEquals("", Prefs(app).sp.getString("emoji_recent", ""))
        Prefs(app).incognito = false; svc.onEmoji("🍕"); idle(); assertEquals("🍕", Prefs(app).sp.getString("emoji_recent", ""))
    }

    @Test fun aFingerOnASuggestionKeepsItsTapWhenTheStripRefreshes() {
        val bar = TopBar(app); var hit = 0
        fun items() = listOf(BarItem("אחת", weight = 1f) { hit++ }, BarItem("שתיים", style = BarStyle.BEST, weight = 1f) { hit += 10 })
        bar.setItems(items())
        bar.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), 0); bar.layout(0, 0, 1000, bar.measuredHeight)
        ev(bar, MotionEvent.ACTION_DOWN, 700f, 50f); bar.setItems(items()); ev(bar, MotionEvent.ACTION_UP, 700f, 50f)
        assertEquals(10, hit)
        ev(bar, MotionEvent.ACTION_DOWN, 700f, 50f); bar.setItems(listOf(BarItem("אחת", weight = 1f) { hit++ }, BarItem("אחר", weight = 1f) { hit += 100 })); ev(bar, MotionEvent.ACTION_UP, 700f, 50f)
        assertEquals("a different word there now: nothing", 10, hit)
    }

    /** On screen, with animations: the first frame is a fade, and a tap in the middle of it works at once. */
    @Test fun aPanelCanBeUsedWhileItIsStillFadingIn() {
        start(); ic.commitText("שלום", 1)
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        act.setContentView(root, android.view.ViewGroup.LayoutParams(-1, -2)); idle(200)
        fun draw() = root.draw(Canvas(Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)))
        svc.showContentForTest("EDIT"); shadowOf(Looper.getMainLooper()).idle(); layout(); draw()
        tap("מודגש"); assertEquals("*שלום*", text())
        for (m in listOf("TOOLS", "EMOJI", "CLIP", "KEYS", "THEMES", "KEYS")) { svc.showContentForTest(m); shadowOf(Looper.getMainLooper()).idle(); layout(); draw() } // interrupted every time
        assertTrue(svc.keyboardForTest().isShown); idle(300); assertEquals(1f, svc.keyboardForTest().alpha, 0.01f)
        assertEquals("", CrashLog.read(app))
    }

    @Test fun theChosenThemeIsInView() {
        start { putString("theme", "glass") }; open("THEMES")
        val r = panel.rectForTest(panel.elementsForTest().first { it is PanelEl.ThemeCard && it.selected })!!
        assertTrue("$r", r.top >= 0 && r.bottom <= panel.height)
    }

    // ---- TalkBack ----
    private fun nodes(v: View): List<android.view.accessibility.AccessibilityNodeInfo> {
        val p = v.accessibilityNodeProvider!!; val n = p.createAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeProvider.HOST_VIEW_ID)!!
        return (0 until n.childCount).map { p.createAccessibilityNodeInfo(it)!! }
    }
    private fun press(v: View, label: String, action: Int = android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK): Boolean {
        val i = nodes(v).indexOfFirst { it.text?.startsWith(label) == true }; assertTrue("$label is readable", i >= 0)
        return v.accessibilityNodeProvider!!.performAction(i, action, null).also { idle() }
    }

    @Test fun talkBackReadsAndPressesThePanels() {
        start { putBoolean("clip_history", true) }; ClipHistory(Prefs(app)).add("שלום"); open("TOOLS")
        val priv = nodes(panel).first { it.text == "מצב פרטי" }
        assertTrue(priv.isClickable && !priv.isSelected); assertTrue(press(panel, "מצב פרטי")); assertTrue(Prefs(app).incognito)
        assertTrue(nodes(panel).first { it.text == "מצב פרטי" }.isSelected)
        val b = android.graphics.Rect(); priv.getBoundsInScreen(b); assertTrue("$b", b.width() > 100 && b.height() > 100)
        Prefs(app).incognito = false
        open("CLIP"); assertTrue(press(panel, "שלום", android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK)); assertTrue(ClipHistory(Prefs(app)).all()[0].pinned)
        assertTrue(press(panel, "שלום")); assertEquals("שלום", text())
    }

    @Test fun talkBackScrollsAndPicksEmoji() {
        start(); open("EMOJI")
        fun find(v: View): EmojiPanel? = v as? EmojiPanel ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val ep = find(root)!!; val p = ep.accessibilityNodeProvider!!
        val before = nodes(ep).map { it.text.toString() }
        assertTrue(before.containsAll(listOf("חיפוש אימוג'י", "ברכות", "מחיקה", "דגלים"))); assertTrue(before.size < 120)
        assertTrue(p.performAction(-1, android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null)); assertTrue(nodes(ep).map { it.text.toString() } != before)
        press(ep, "דגלים"); press(ep, "🏁"); assertEquals("🏁", text())
        press(ep, "ברכות"); press(ep, "מזל טוב"); assertEquals("🏁 מזל טוב! 🎉", text())
        press(ep, "אימוג'י"); press(ep, "אנשים"); press(ep, "👋", android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK); assertTrue(ep.pickerOpen())
        assertEquals(6, nodes(ep).size)
    }

    private fun strip() = svc.stripForTest().map { it.label }

    @Test fun emojiSearchSaysWhenNothingIsFound() {
        start(); svc.onEmojiSearch(); idle()
        assertEquals("חיפוש אימוג'י…", svc.stripForTest().first { it.style == BarStyle.FIELD }.hint); assertFalse("אין תוצאות" in strip())
        for (c in "קזבגד") svc.onText(c.toString()); idle(); assertTrue("${strip()}", "אין תוצאות" in strip())
    }

    /** Words people really search for. Each must find something, and the obvious emoji must come among the first. */
    @Test fun emojiSearchKnowsEverydayHebrew() {
        val d = EmojiData.load(app)
        val want = mapOf("לב" to "❤️", "צוחק" to "😂", "בוכה" to "😭", "כועס" to "😡", "כלב" to "🐶", "חתונה" to "💒", "תפוח" to "🍎", "דבש" to "🍯", "עץ" to "🌳", "ציפור" to "🐦",
            "ספר" to "📖", "חולה" to "🤒", "משפחה" to "👪", "לחיים" to "🥂", "קשת" to "🌈", "ענן" to "☁️", "יד" to "👋", "ישראל" to "🇮🇱", "מגן דוד" to "✡️", "אוקיי" to "👌", "אישה" to "👩", "גבר" to "👨",
            "רכב" to "🚗", "חתול" to "🐱", "עוגה" to "🎂", "שבת" to "🕯️", "פלאפל" to "🧆", "רכבת" to "🚆", "israel" to "🇮🇱", "ok hand" to "👌", "t-shirt" to "👕", "zzz" to "💤", "100" to "💯")
        val bad = want.filter { (q, e) -> e !in d.search(q).take(12) }.map { (q, e) -> "$q: no $e in ${d.search(q).take(12)}" }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
        assertFalse("a car is not a carrot", "🥕" in d.search("רכב")); assertFalse("🎴" in d.search("רכב")); assertFalse("🧔" in d.search("דוב"))
        val all = EmojiData(listOf("" to app.assets.open("emoji.txt").bufferedReader().readLines().map { it.split('\t') }.map { it[1] to it[2] })) // also what this font can't draw
        for ((k, terms) in EmojiData.HE_KEYWORDS) for (t in terms) assertTrue("$k: \"$t\" finds nothing", all.search(t.trimEnd('.')).isNotEmpty())
        assertTrue(d.search("קזבגד").isEmpty() && d.search(".").isEmpty())
    }

    @Test fun moreLookSettingsOpensTheLookScreen() {
        start(); open("THEMES")
        while (shadowOf(app).nextStartedActivity != null) Unit
        panel.elementsForTest().filterIsInstance<PanelEl.Title>().first().btn!!.action()
        assertEquals("theme", shadowOf(app).nextStartedActivity.getStringExtra("section"))
    }

    @Test fun thePrivateModeIsExplainedInTheClipboardPanel() {
        fun words() = panel.elementsForTest().mapNotNull { (it as? PanelEl.Empty)?.let { e -> e.title + e.text } ?: (it as? PanelEl.Body)?.text }.joinToString(" ")
        start { putBoolean("clip_history", true).putBoolean("incognito", true) }
        open("CLIP"); assertTrue(words(), "מצב פרטי דולק" in words() && "יופיע כאן" !in words())
        ClipHistory(Prefs(app)).add("ישן"); open("KEYS"); open("CLIP"); assertTrue(words(), "מצב פרטי דולק" in words())
        Prefs(app).incognito = false; open("KEYS"); open("CLIP"); assertFalse(words(), "מצב פרטי" in words())
    }

    @Test fun copyWithNothingSelectedSaysWhatIsMissing() {
        start(); ic.commitText("שלום", 1); open("EDIT")
        for (b in listOf("העתק", "גזור")) { org.robolectric.shadows.ShadowToast.reset(); tap(b); assertTrue(b, org.robolectric.shadows.ShadowToast.getTextOfLatestToast().orEmpty().startsWith("קודם מסמנים")) }
        assertEquals("שלום", text())
        ic.setSelection(0, 4); org.robolectric.shadows.ShadowToast.reset(); tap("העתק"); assertNull(org.robolectric.shadows.ShadowToast.getLatestToast())
    }

    @Test fun smallHeaderButtonsCanBeTappedAroundTheirPicture() {
        val dp = app.resources.displayMetrics.density
        start(); open("THEMES")
        val link = panel.elementsForTest().filterIsInstance<PanelEl.Title>().first().btn!!; val r = panel.rectForTest(link)!!
        while (shadowOf(app).nextStartedActivity != null) Unit
        ev(panel, MotionEvent.ACTION_DOWN, r.centerX(), r.bottom + 2 * dp); ev(panel, MotionEvent.ACTION_UP, r.centerX(), r.bottom + 2 * dp); idle()
        assertTrue(shadowOf(app).nextStartedActivity != null)
        open("EMOJI")
        fun find(v: View): EmojiPanel? = v as? EmojiPanel ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val ep = find(root)!!; val (x, _) = ep.spotCenter("tab:PHRASES")
        ev(ep, MotionEvent.ACTION_DOWN, x, dp); ev(ep, MotionEvent.ACTION_UP, x, dp); idle(); assertEquals(EmojiPanel.Tab.PHRASES, ep.tab)
    }

    @Test fun talkBackReadsTheStrip() {
        start(); layout()
        fun find(v: View): TopBar? = v as? TopBar ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val bar = find(root)!!; val l = nodes(bar).map { it.text.toString() }
        assertTrue("$l", l.containsAll(listOf("אימוג'י", "לוח הדבקה", "הקלדה קולית", "עריכת טקסט", "הגדרות")) && l.none { it.matches(Regex("[a-z]+")) })
        assertTrue(press(bar, "ערכת נושא")); layout(); assertTrue(panel.elementsForTest().any { it is PanelEl.ThemeCard })
        assertTrue(press(panel, "ערכת נושא בהיר")); assertEquals("light", Prefs(app).themeId)
    }
}
