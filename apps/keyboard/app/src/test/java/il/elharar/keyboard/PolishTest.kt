package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.InputType
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** The parts together, measured: nothing is cut, covers something else or is too faint to see; and what is new can be found. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w360dp-h780dp-xhdpi")
class PolishTest : TextFeatureBase() {
    private val out = File("build/screenshots/polish").apply { mkdirs() }
    private val dp get() = app.resources.displayMetrics.density
    private val worlds = ThemeWorlds.THEMES.map { it.id }

    /** Remembers the words and the rounded boxes that are drawn, in the coordinates of the view. */
    private class Seen(b: Bitmap) : Canvas(b) {
        class Word(val s: String, val x: Float, val w: Float, val align: Paint.Align)
        val words = ArrayList<Word>(); val boxes = ArrayList<RectF>()
        override fun drawText(text: String, x: Float, y: Float, paint: Paint) { words += Word(text, x, paint.measureText(text), paint.textAlign); super.drawText(text, x, y, paint) }
        override fun drawRoundRect(r: RectF, rx: Float, ry: Float, p: Paint) { boxes += RectF(r); super.drawRoundRect(r, rx, ry, p) }
    }
    private fun lay() { root.layoutParams = android.view.ViewGroup.LayoutParams(-1, -2)
        root.measure(View.MeasureSpec.makeMeasureSpec(app.resources.displayMetrics.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST)); root.layout(0, 0, root.measuredWidth, root.measuredHeight); idle(300); root.draw(Canvas(Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888))) }
    private fun look(v: View): Seen { lay(); return Seen(Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)).also { v.draw(it) } }
    private fun render(name: String) { lay(); val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888); root.draw(Canvas(b)); FileOutputStream(File(out, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private val strip get() = svc.stripViewForTest()
    private val g = BarItem(icon = "grid", style = BarStyle.ICON); private val x = BarItem(icon = "close", style = BarStyle.ICON)

    // ---------------- the strip ----------------

    @Test fun tipsAndHintsAreWholeSentences() {
        start { it.themeId = "robot"; it.buddy = "cat" }; lay()
        for (t in MyKeyboardService.TIPS.map { it to null } + Discover.values().map { it.text to it.icon }) {
            strip.setItems(listOf(g, BarItem(t.first, t.second, BarStyle.CHIP, weight = 1f), x)); val s = strip.fittedForTest()[1]
            assertEquals("every word is there", t.first, s.replace('\n', ' ')); assertTrue("two lines at most: $s", s.count { it == '\n' } <= 1)
        }
        for (h in listOf("כתבו כאן - התרגום נכנס לשיחה", "מה לצייר? למשל: דרקון עם כובע", "שאלה · גם מה שכתבת יישלח", "למשל: כלב גולש על הגלים")) {
            strip.setItems(listOf(x, BarItem("", "brush", BarStyle.FIELD, weight = 1f, hint = h), BarItem(if ('·' in h) "שאל" else "צייר", "send", BarStyle.CHIP_ACCENT))); val s = strip.fittedForTest()[1]
            assertFalse("no half words: $s", '…' in s); assertTrue(h.startsWith(s.replace('\n', ' ')))
            if ('·' in h) assertEquals("what is sent is always said", h, s.replace('\n', ' '))
        }
    }

    @Test @Config(qualifiers = "w320dp-h640dp") fun manyIconsStayInTheirPlaces() {
        for (b in listOf("", "robot")) {
            start { it.themeId = "candy"; it.bigStrip = true; it.buddy = b }
            for (c in listOf("EMOJI", "TOOLS", "THEMES")) {
                svc.showContentForTest(c); val seen = look(strip); val r = strip.rectsForTest(); val end = strip.width - strip.inset
                assertTrue("all icons", r.size >= 9); assertTrue(r.last().right <= end)
                val pill = seen.boxes.filter { it.width() < strip.width / 3f }; assertEquals("the open panel is marked", 1, pill.size)
                assertTrue("$c: inside its own place", r.any { it.left <= pill[0].left && it.right >= pill[0].right })
            }
        }
    }

    @Test fun theBestWordCoversOnlyWhatItNeedsOnAScene() {
        start { it.themeId = "monsters" }; lay()
        fun best(): RectF { strip.setItems(listOf(g, BarItem("שלנו", style = BarStyle.WORD, weight = 1f), BarItem("שלום", style = BarStyle.BEST, weight = 1f), BarItem("שלי", style = BarStyle.WORD, weight = 1f)))
            val s = look(strip); val slot = strip.rectsForTest()[2]; val w = s.words.first { it.s == "שלום" }
            return s.boxes.filter { it.left >= slot.left && it.right <= slot.right }.maxByOrNull { it.width() }!!.also { assertTrue("around the word", it.width() >= w.w + 16 * dp); assertEquals(slot.centerX(), it.centerX(), 1f) } }
        val slot = { strip.rectsForTest()[2].width() }
        assertTrue("on a scene", best().width() < slot() * 0.9f)
        start { it.themeId = "dark" }; assertTrue("on a plain strip the place is filled as before", best().width() > slot() - 8 * dp)
    }

    // ---------------- panels ----------------

    /** Every label of every panel fits, on each kind of keyboard. */
    private fun wholeLabels(n: String, set: (Prefs) -> Unit) {
        start("אני רוצה לכתוב", prefs = { it.photoAi = true; it.clipboardHistory = true; set(it) }); gallery()
        fun check(where: String) {
            if (svc.panelForTest().parent == null) return
            val s = look(svc.panelForTest()); val known = els().flatMap { listOfNotNull((it as? PanelEl.Btn)?.label, (it as? PanelEl.Title)?.btn?.label) }
            // The user's own words may be longer than any place for them.
            val cut = s.words.map { it.s }.filter { it.endsWith("…") && it !in known } + svc.panelForTest().cutForTest()
            assertTrue("$n, $where: cut $cut", cut.isEmpty())
        }
        for (c in listOf("TOOLS", "THEMES", "EDIT")) { svc.showContentForTest(c); check(c) }
        for (t in listOf("קסמים", "3 תשובות", "קרא מצילום מסך", "מדבקה", "ברכה", "עריכת תמונה", "היצירות שלי", "עיצוב לפי תיאור", "תמונה כמו צילום")) { open(t); idle(200); check(t) }
        open("אפליקציה קטנה"); until { els().any { it is PanelEl.Thumb } }; check("small apps")
    }
    @Test fun labelsAreWhole() = wholeLabels("360dp") { it.themeId = "wizard" }
    @Test fun labelsAreWholeWithOneHand() = wholeLabels("one hand") { it.themeId = "blocks"; it.oneHand = 1; it.buddy = "cat" }
    @Test fun labelsAreWholeWhenLarge() = wholeLabels("large and clear") { it.themeId = "castle"; it.easy = true }
    @Test @Config(qualifiers = "w320dp-h640dp") fun labelsAreWholeOnANarrowPhone() = wholeLabels("320dp") { it.themeId = "candy"; it.bigStrip = true; it.labelSizePct = 130 }

    @Test @Config(qualifiers = "w780dp-h360dp-land") fun onALowKeyboardWordsComeBeforeDrawings() {
        start { it.themeId = "monsters" }; open("אפליקציה קטנה"); until { els().any { it is PanelEl.Thumb } }; lay()
        val p = svc.panelForTest(); val foot = p.rectForTest(els().last { it is PanelEl.Btn && it.footer })!!
        assertTrue("the names are above the buttons", p.rectForTest(els().first { it is PanelEl.Thumb })!!.bottom <= foot.top)
        gallery(allowed = false); open("קרא מצילום מסך"); lay()
        assertTrue("the explanation too", p.rectForTest(els().first { it is PanelEl.Empty })!!.bottom <= p.rectForTest(els().last { it is PanelEl.Btn && it.footer })!!.top)
    }

    @Test fun theEmojiTitleKeepsClearOfTheTabs() {
        for (hand in 0..1) {
            start { it.themeId = "blocks"; it.oneHand = hand }; svc.showContentForTest("EMOJI"); lay()
            val p = (0 until 9).firstNotNullOfOrNull { find(root) } ?: throw AssertionError("no emoji panel")
            val w = look(p).words.first { p.titleForTest()!!.startsWith(it.s) && it.s.isNotEmpty() }
            assertTrue("hand $hand: \"${w.s}\"", w.w <= p.titleRoom()); if (hand == 0) assertEquals(p.titleForTest(), w.s)
        }
    }
    private fun find(v: View): EmojiPanel? = v as? EmojiPanel ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }

    @Test fun tilesCanBeToldFromTheBackground() {
        for (t in Themes.ALL) {
            val bg = KeyboardView.blend(t.bgTop, t.bgBottom, 0.5f); val tile = KeyboardView.over(t.key, bg); val edge = UiColors.edge(t)
            val c = maxOf(UiColors.contrast(tile, bg), if (edge == 0) 1.0 else UiColors.contrast(KeyboardView.over(edge, tile), bg))
            assertTrue("${t.id}: $c", c >= 1.2)
        }
    }

    @Test fun differentToolsHaveDifferentIcons() {
        start("טקסט") { it.photoAi = true }; svc.openToolsForTest(); idle(); tap("עוד פעולות")
        val tiles = els().filterIsInstance<PanelEl.Btn>().filter { it.look == PanelEl.Look.TILE }
        val twice = tiles.filter { it.label != "ניקוד אוטומטי" }.groupBy { it.icon }.filter { it.value.size > 1 }.map { (i, l) -> "$i: " + l.map { it.label } }
        assertTrue("$twice", twice.isEmpty()); assertTrue(tiles.size > 20)
        val made = els().dropWhile { (it as? PanelEl.Title)?.text != "יצירה" }.drop(1).takeWhile { it !is PanelEl.Title }
        assertEquals("full rows of four", 0, made.size % 4); assertNotNull(btn("היצירות שלי"))
        // Each icon really is a drawing.
        for (i in tiles.mapNotNull { it.icon } + listOf("album", "create")) { val b = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888); Icons.draw(Canvas(b), i, 24f, 24f, 44f, -1); val px = IntArray(48 * 48); b.getPixels(px, 0, 48, 0, 0, 48, 48); assertTrue(i, px.count { it != 0 } > 60) }
    }

    @Test fun theShortSpaceKeyIsPlain() { for (t in worlds) {
        start(type = InputType.TYPE_CLASS_NUMBER) { it.themeId = t }; lay(); val n = svc.keyboardForTest().keys.first { it.key.code == Codes.SPACE }
        assertEquals("$t: no big drawing under the word", KeyKind.FUNCTION, n.role.kind); assertEquals("it still types like a space", KeyKind.SPACE, n.key.kind)
        start { it.themeId = t }; lay(); assertEquals(KeyKind.SPACE, svc.keyboardForTest().keys.first { it.key.code == Codes.SPACE }.role.kind)
    } }

    // ---------------- finding what is new ----------------

    @Test fun theThemesOpenWhereThereIsSomethingToSee() {
        fun shown(f: (PanelEl.ThemeCard) -> Boolean): Boolean { svc.showContentForTest("THEMES"); lay(); val p = svc.panelForTest(); val r = p.rectForTest(els().first { it is PanelEl.ThemeCard && f(it) })!!; return r.top < p.height && r.bottom > 0 }
        start { it.themeId = "dark" }; assertTrue("the worlds first", shown { it.theme.id == worlds[0] })
        start { it.themeId = worlds.last() }; assertTrue("the chosen world", shown { it.selected })
    }

    private fun reopen() { svc.onFinishInputView(true); svc.onStartInputView(info, false); idle() }
    private fun offers() = svc.stripForTest().filter { b -> Discover.values().any { it.text == b.label } }
    private fun fresh(type: Int = InputType.TYPE_CLASS_TEXT, seen: Int = 1, set: (Prefs) -> Unit = {}) {
        if (used) svc.onDestroy(); used = true // or the one before goes on writing down what it shows
        start(type = type) { it.tipsShown = seen; set(it) }
    }
    private var used = false

    @Test fun worldsStickersAndAppsAreOfferedOnceEach() {
        fresh(seen = 0); val met = ArrayList<String>(); val at = ArrayList<Int>()
        repeat(40) { n -> offers().forEach { met += it.label; at += n }; assertTrue(n > 5 || svc.stripForTest().size > 2); reopen() }
        assertTrue("the first time one meets the toolbar: $at", at.first() > 0); assertTrue("and all three soon after it", at.last() < 5)
        assertEquals(Discover.values().map { it.text }, met); assertEquals("nothing was sent", 0, srv.requests)
        fresh { it.themeId = worlds[3] }; assertEquals("this one was found already", Discover.MAKE.text, offers().single().label)
        fresh(seen = 27); assertEquals("also for who knows all the tips", 1, offers().size)
        fresh(seen = 99); assertEquals(0, offers().size)
        for (t in listOf(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_CLASS_NUMBER)) { fresh(t); assertEquals(0, offers().size); assertEquals("and it is not used up ($t)", 0, Prefs(app).discovered) }
    }
    @Test fun anOfferLeadsThereAndTypingPutsItAway() {
        fresh(); render("offer_1"); offers().single().action!!(); idle(); assertTrue(els().any { it is PanelEl.ThemeCard })
        reopen(); reopen(); render("offer_2"); offers().single().action!!(); idle(); assertNotNull(btn("מדבקה"))
        reopen(); render("offer_3"); offers().single().action!!(); until { els().any { it is PanelEl.Thumb } }
        fresh(); lay(); val k = svc.keyboardForTest().keys.first { it.key.label == "ש" }.key; svc.onKey(k); idle(200); assertEquals(0, offers().size)
        fresh(); svc.stripForTest().first { it.icon == "close" }.action!!(); idle(); assertEquals(0, offers().size); svc.onStartInputView(info, true); idle(); assertEquals(0, offers().size)
    }

    // ---------------- the photo editor ----------------

    @Test fun thePhotoEditorAsksForAPhotoFirst() {
        start(); val a = org.robolectric.Robolectric.buildActivity(EditActivity::class.java).setup().get(); val v = a.window.decorView
        fun all(v: View): List<View> = listOf(v) + if (v is android.view.ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
        assertTrue("no tools without a photo", all(v).filterIsInstance<ToolTab>().none { it.isShown })
        assertFalse(all(v).filterIsInstance<android.widget.TextView>().first { it.text.toString() == "סיום" }.isEnabled)
        a.load(android.net.Uri.fromFile(File(app.cacheDir, "p.png").apply { writeBytes(png(chat(300, 400))) })); until { a.photo != null }; idle(200)
        v.measure(View.MeasureSpec.makeMeasureSpec((360 * dp).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((780 * dp).toInt(), View.MeasureSpec.EXACTLY)); v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val tabs = all(v).filterIsInstance<ToolTab>(); assertTrue(tabs.all { it.isShown })
        assertTrue("all the tools fit side by side", (tabs[0].parent as View).width <= (tabs[0].parent.parent as View).width)
    }

    // ---------------- to look at ----------------

    @Test fun pictures() {
        for ((t, b) in listOf("robot" to "cat", "undersea" to "octopus", "comic" to "dragon", "jerusalem" to "ghost")) {
            start("אני רוצה ") { it.themeId = t; it.buddy = b; it.photoAi = true }; render("${t}_open")
            strip.setItems(listOf(g, BarItem("שלנו", style = BarStyle.WORD, weight = 1f), BarItem("שלום", style = BarStyle.BEST, weight = 1f), BarItem("שלי", style = BarStyle.WORD, weight = 1f))); render("${t}_words")
            svc.openToolsForTest(); render("${t}_tools"); svc.showContentForTest("EDIT"); render("${t}_edit"); open("היצירות שלי"); idle(300); Thread.sleep(80); idle(300); render("${t}_works")
        }
    }
}
