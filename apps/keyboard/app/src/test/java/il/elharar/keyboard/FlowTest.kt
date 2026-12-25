package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration

/** 5.3: words in the wrong language, signs said out loud, a sign from the page of signs corrects too, large emoji, works in the backup (level: JVM behavior + render). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlowTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var svc: MyKeyboardService
    private lateinit var ic: Ic
    private lateinit var root: View

    private class Ic(view: View) : BaseInputConnection(view, true) {
        val e: Editable = Editable.Factory.getInstance().newEditable("")
        override fun getEditable(): Editable = e
    }
    private fun idle(ms: Long = 40) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun text() = ic.e.toString()
    private fun strip() = svc.stripForTest()
    private fun chip() = strip().firstOrNull { it.icon == "lang" }
    private fun tap(i: BarItem?) { i!!.action!!.invoke(); idle() }

    private fun start(lang: String = "he", type: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE, prefs: (Prefs) -> Unit = {}) {
        Thread.getAllStackTraces().keys.filter { it.name == "dict-save" }.forEach { it.join(5000) }
        File(app.filesDir, "user_words.txt").delete(); File(app.filesDir, "touch_aim.txt").delete()
        app.getSharedPreferences("settings", 0).edit().clear().putInt("tips_shown", 99).putInt("discovered", 99).commit()
        Prefs(app).apply { lastLang = lang; prefs(this) }
        svc = Robolectric.buildService(MyKeyboardService::class.java).create().get(); root = svc.onCreateInputView()
        svc.suggesterForTest().hebrew = WrongLangTest.he; svc.suggesterForTest().english = WrongLangTest.en
        ic = Ic(View(app)); Selection.setSelection(ic.e, 0)
        val info = EditorInfo().also { it.inputType = type }
        svc.testIc = ic; svc.testInfo = info; svc.onStartInputView(info, false); lay(); idle()
    }
    private fun lay() { root.measure(View.MeasureSpec.makeMeasureSpec(app.resources.displayMetrics.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST)); root.layout(0, 0, root.measuredWidth, root.measuredHeight) }

    private fun at(x: Float, y: Float) {
        val kb = svc.keyboardForTest(); val t = SystemClock.uptimeMillis()
        for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(t, t, a, x, y, 0).let { kb.onTouchEvent(it); it.recycle(); idle(30) }
    }
    private fun key(code: Int) { val kb = svc.keyboardForTest(); kb.keyAt(1f, 1f); kb.keys.first { it.key.code == code }.rect.let { at(it.centerX(), it.centerY()) } }
    private fun type(s: String) = s.forEach { c -> key(if (c == ' ') Codes.SPACE else c.code) }
    /** The fingers go where the letters of [lang] are, whatever is on the screen. */
    private fun blind(s: String, lang: String) {
        val kb = svc.keyboardForTest(); val l = Layouts.forLang(lang, true, FieldKind.TEXT, true)
        for (c in s) if (c == ' ') key(Codes.SPACE) else kb.lettersOf(l)[c]!!.let { at(it.x * kb.keyWidthPx(), it.y * kb.rowUnitPx()) }
    }
    private fun lang() = svc.keyboardForTest().layout.lang
    private fun shot(name: String) { lay(); val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888); root.draw(Canvas(b)); File("build/screenshots").mkdirs(); File("build/screenshots/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    // ---------- the wrong language ----------

    @Test fun hebrewOnTheEnglishKeysIsOfferedAndReplacedByOneTap() {
        start("en"); blind("שלום", "he"); val typed = text(); assertFalse(typed.contains("שלום"))
        assertEquals("שלום", chip()?.label); shot("flow_stray_word")
        tap(chip()); assertEquals("שלום", text()); assertEquals("the keyboard goes on in Hebrew", "he", lang())
        svc.undoForTest(); assertEquals("what was there can be brought back", typed, text())
    }

    @Test fun aWholeSentenceIsOffered() {
        start("en"); blind("שלום מה שלומך היום ", "he"); val typed = text()
        assertEquals("nothing is replaced by itself, and nothing is corrected into English", 4, typed.trim().split(' ').size)
        assertEquals("שלום מה שלומך היום", chip()?.label); shot("flow_stray_line")
        tap(chip()); assertEquals("שלום מה שלומך היום ", text()); assertEquals("he", lang()); assertNull(chip())
        assertEquals("not learned", 0, typed.lowercase().trim().split(' ').sumOf { svc.userDictForTest().countCI(it) })
    }

    @Test fun englishOnTheHebrewKeysStartsWithACapital() {
        start("he"); blind("hello", "en"); assertEquals("Hello", chip()?.label); key(Codes.SPACE); blind("where ", "en")
        tap(chip()); assertEquals("Hello where ", text()); assertEquals("en", lang())
    }

    @Test fun theGlobeInTheMiddleOfTheWordOffersItToo() {
        start("en"); blind("שלו", "he"); val typed = text(); idle(700); key(Codes.LANG); assertEquals("he", lang()); assertEquals(typed, text())
        assertEquals("שלו", chip()?.label); tap(chip()); assertEquals("שלו", text()); assertEquals("he", lang()); type("ם"); assertEquals("שלום", text())
    }

    @Test fun aSignEndsTheWordAndIsKept() {
        start("en"); blind("שלום", "he"); val typed = text(); key('.'.code); assertEquals("$typed.", text())
        assertEquals("שלום.", chip()?.label); key(Codes.SPACE); blind("מתי", "he"); assertEquals("שלום. מתי", chip()?.label); tap(chip()); assertEquals("שלום. מתי", text())
    }

    @Test fun ordinaryTypingNeverSeesIt() {
        start("he"); for (w in "היי מה קורה איך היה היום בעבודה אני בדרך הביתה".split(' ')) { for (c in w) { key(c.code); assertNull(w, chip()) }; key(Codes.SPACE); assertNull(w, chip()) }
        start("en"); for (w in "hey what are you doing tomorrow evening lets meet".split(' ')) { for (c in w) { key(c.code); assertNull(w, chip()) }; key(Codes.SPACE); assertNull(w, chip()) }
    }

    @Test fun goingOnOrClosingMakesItGoAway() {
        start("en"); blind("שלום ", "he"); assertNotNull(chip()); tap(strip().last()); assertNull(chip())
        blind("תודה ", "he"); assertEquals("only what came after it was closed", "תודה", chip()?.label)
        ic.e.clear(); type("the "); assertNull(chip())
    }

    @Test fun wantedLettersAreKeptAndLearned() {
        start("en"); blind("שלום", "he"); val typed = text(); tap(strip().first { it.label == "\"$typed\"" }); assertEquals("$typed ", text()); assertNull(chip())
        blind("שלום", "he"); assertNull("now it is a word", chip())
    }

    @Test fun notInPrivateFieldsAndNotWhenSwitchedOff() {
        start("en", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); blind("שלום ", "he"); assertNull(chip())
        start("en") { it.wrongLang = false }; blind("שלום ", "he"); assertNull(chip())
    }

    @Test fun aTypoIsNotOfferedInTheOtherLanguage() {
        start("he"); for (w in listOf("דלום", "תודב", "עבודב", "מחרר", "שלןם")) { type(w); assertNull(w, chip()); key(Codes.SPACE); assertNull(w, chip()) }
    }

    @Test fun aGoodWordBeforeTheGlobeIsLeftAlone() {
        start("he"); type("שלום"); idle(700); key(Codes.LANG); assertNull(chip()); key(Codes.SPACE); assertNull(chip()); type("the tomorow "); assertEquals("שלום the tomorrow ", text())
        start("en"); type("hello"); idle(700); key(Codes.LANG); assertNull(chip()); type(" מה "); assertEquals("Hello מה ", text().replaceFirstChar { it.uppercase() })
        // A name nobody knows: nothing may be made of it on the letters of the new language.
        for (n in listOf("moti", "shlomi", "elharar")) { start("en"); type(n); idle(700); key(Codes.LANG); key(Codes.SPACE); assertEquals("$n ", text().lowercase()) }
    }

    @Test fun theOfferStaysAfterTheGlobeAndASpace() {
        start("en"); blind("שלום", "he"); val typed = text(); idle(700); key(Codes.LANG); key(Codes.SPACE); assertEquals("$typed ", text())
        assertEquals("שלום", chip()?.label); tap(chip()); assertEquals("שלום ", text()); assertEquals("he", lang())
    }

    @Test fun aLongTextIsReplacedAsAWhole() {
        val line = "שלום מה שלומך היום אני בדרך הביתה ואני רוצה לדעת מתי אפשר לדבר איתך על העבודה "
        start("en"); blind(line, "he"); tap(chip()); assertEquals(line, text())
    }

    @Test fun signsAndADoubleSpaceKeepTheOffer() {
        start("en"); blind("שלום", "he"); key(Codes.SPACE); key(Codes.SPACE); assertTrue(text(), text().endsWith(". ")); tap(chip()); assertEquals("שלום. ", text())
        start("en"); blind("שלום", "he"); key(Codes.SYMBOLS); key('?'.code); key('!'.code); assertEquals("שלום?!", chip()?.label); tap(chip()); assertEquals("שלום?!", text())
        start("he"); blind("hello", "en"); key(Codes.SYMBOLS); key('!'.code); assertEquals("Hello!", chip()?.label)
    }

    // ---------- the page of signs ----------

    @Test fun aSignFromThePageOfSignsCorrectsTheWordBeforeIt() {
        start("he"); type("היוום "); assertEquals("היום ", text())
        start("he"); type("היוום"); key(Codes.SYMBOLS); key('!'.code); assertEquals("היום!", text())
        svc.onKey(svc.keyboardForTest().layout.rows.flatMap { it.keys }.first { it.code == Codes.DELETE }); idle(); assertEquals("a delete brings back what was typed", "היוום!", text())
        start("he"); type("שלום"); key(Codes.SYMBOLS); key('!'.code); key(Codes.SPACE); assertEquals("שלום! ", text()); assertEquals("alpha", svc.keyboardForTest().layout.let { if (it.isAlpha) "alpha" else it.id })
    }

    // ---------- signs said out loud ----------

    @Test fun signsAreWrittenWhereTheyWereSaid() {
        fun he(t: String, lines: Boolean = true, inside: Boolean = false) = Spoken.marks(t, "he", lines, inside)
        assertEquals("שלום, מה שלומך?", he("שלום פסיק מה שלומך סימן שאלה"))
        assertEquals("אני בדרך.", he("אני בדרך נקודה")); assertEquals("אני בדרך.\nנתראה!", he("אני בדרך נקודה שורה חדשה נתראה סימן קריאה"))
        for (t in listOf("יש לי נקודה חשובה", "עוד נקודה", "שים פסיק", "זאת נקודה", "בלי סימן שאלה", "פסיק", "שמתי פסיק במקום הלא נכון", "נשאר סימן שאלה גדול", "תעצור בכל נקודה", "מתחילים מאותה נקודה", "יש לי נקודה", "שלוש פסיק חמש")) assertEquals(t, he(t))
        assertEquals("?", he("סימן שאלה", inside = true)); assertEquals("הנה הרשימה:", he("הנה הרשימה נקודתיים")); assertEquals("not two", "מה שלומך?", he("מה שלומך? סימן שאלה"))
        assertEquals("אחת שתיים", he("אחת שורה חדשה שתיים", lines = false)); assertEquals("the recognizer's own dot gives way", "באמת?", he("באמת. סימן שאלה."))
        assertEquals("hello, how are you?", Spoken.marks("hello comma how are you question mark", "en", true, false)); for (t in listOf("a period of time", "a trial period", "our new line of products")) assertEquals(t, Spoken.marks(t, "en", true, false))
    }

    @Test fun dictationWritesSignsInTheField() {
        start("he"); svc.startVoiceSnapshotForTest(); svc.onPartial("מה שלומך"); svc.onPartial("מה שלומך סימן"); svc.onPartial("מה שלומך סימן שאלה"); assertEquals("מה שלומך?", text())
        svc.onFinal("מה שלומך סימן שאלה"); idle(); assertEquals("מה שלומך?", text())
        svc.startVoiceSnapshotForTest(); svc.onFinal("שורה חדשה תגיד לי"); idle(); assertEquals("מה שלומך?\nתגיד לי", text())
        svc.startVoiceSnapshotForTest(); svc.onFinal("פסיק בבקשה"); idle(); assertEquals("no space before it", "מה שלומך?\nתגיד לי, בבקשה", text())
        ic.e.clear(); ic.e.append("שלום "); svc.startVoiceSnapshotForTest(); svc.onPartial("סימן שאלה"); svc.onFinal("סימן שאלה"); idle(); assertEquals("in place of the space", "שלום?", text())
        svc.undoForTest(); assertEquals("שלום ", text())
        start("he") { it.voiceMarks = false }; svc.startVoiceSnapshotForTest(); svc.onFinal("שלום פסיק מה"); idle(); assertEquals("שלום פסיק מה", text())
    }

    // ---------- large emoji ----------

    private fun find(v: View): EmojiPanel? = v as? EmojiPanel ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
    private fun emoji(name: String) {
        svc.showContentForTest("EMOJI"); idle(400); lay(); val e = find(root)!!
        for (t in EmojiPanel.Tab.values()) { e.open(t); idle(400); shot("flow_emoji_${name}_$t"); assertTrue("room for the name", e.titleRoom() > 60 * app.resources.displayMetrics.density) }
        e.open(EmojiPanel.Tab.EMOJI); idle(400)
    }
    @Test fun emojiGrowInTheLargeMode() {
        fun size(big: Boolean): Float { start { it.bigStrip = big; it.themeId = "dark" }; emoji(if (big) "big" else "usual"); val e = find(root)!!; val a = e.centerOf("😀")!!; val b = e.centerOf("😃")!!; return kotlin.math.abs(a.first - b.first) }
        val usual = size(false); val large = size(true); assertTrue("$usual -> $large", large > usual * 1.2f)
        // Switched while it is open, and what is touched is still what is seen.
        start { it.themeId = "candy" }; emoji("candy"); Prefs(app).bigStrip = true; idle(); lay(); val e = find(root)!!; val (x, y) = e.centerOf("😂")!!
        for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) e.onTouchEvent(MotionEvent.obtain(0, 0, a, x, y, 0)); idle(); assertEquals("😂", text())
    }
    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun largeEmojiOnANarrowPhone() { start { it.bigStrip = true; it.themeId = "light" }; emoji("narrow") }

    // ---------- the works in the backup ----------

    private fun art(c: Int) = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }
    private fun svg(c: String) = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 100 100\"><circle cx=\"50\" cy=\"50\" r=\"40\" fill=\"$c\"/></svg>"
    private fun save(): ByteArray = ByteArrayOutputStream().also { told = AppBackup.told(AppBackup.write(app, Prefs(app), it)) }.toByteArray()
    private var told = ""
    private fun restore(b: ByteArray) = AppBackup.read(app, Prefs(app), ByteArrayInputStream(b))!!
    private fun wipe() { File(app.filesDir, "works").deleteRecursively() }

    @Test fun drawingsAndPhotosComeBackFromTheBackup() {
        wipe(); val jpg = File(app.cacheDir, "p.jpg").apply { outputStream().use { art(0xff336699.toInt()).compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        Works.add(app, DrawKind.STICKER, "כלב \"שמח\"", art(-1), svg("red")); Works.add(app, DrawKind.PHOTO, "תמונה", art(-1), photo = jpg); Works.add(app, DrawKind.CARD, "ברכה", art(-1), svg("blue"))
        val was = Works.list(app).map { Triple(it.id, it.kind, it.title) }; val file = save(); assertTrue(told, told == "הגיבוי נשמר, עם 3 יצירות")
        val again = restore(file); assertEquals("nothing twice", 0, again.works); assertEquals(0, again.worksLeft); assertEquals(3, Works.list(app).size)
        wipe(); val r = restore(file); assertEquals(3, r.works); assertEquals("in the same order", was, Works.list(app).map { Triple(it.id, it.kind, it.title) })
        assertEquals(svg("red"), Works.svg(app, was[2].first)); assertTrue(jpg.readBytes().contentEquals(Works.photo(app, was[1].first)!!.readBytes())); assertNotNull(Works.thumb(app, was[0].first))
        assertTrue(AppBackup.told(r), AppBackup.told(r).contains("3 יצירות"))
        assertNotNull("an older version reads the words of the file too", Backup.import(app, Prefs(app), String(file)))
    }

    @Test fun aBackupNeverPushesOutWhatIsHere() {
        wipe(); Works.add(app, DrawKind.PICTURE, "ישן", art(-1), svg("green")); val file = save(); wipe()
        for (i in 1..Works.MAX) Works.add(app, DrawKind.PICTURE, "חדש $i", art(-1), svg("#0000%02x".format(i)))
        val r = restore(file); assertEquals(0, r.works); assertEquals(1, r.worksLeft); assertEquals(Works.MAX, Works.list(app).size); assertTrue(Works.list(app).none { it.title == "ישן" })
        // A small file that opens into a huge picture is not taken in.
        wipe(); val bomb = ByteArrayOutputStream().also { Bitmap.createBitmap(6000, 6000, Bitmap.Config.ALPHA_8).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        Works.add(app, DrawKind.PICTURE, "x", art(-1), svg("red")); File(app.filesDir, "works").walk().first { it.name.endsWith(".png") }.writeBytes(bomb); val bad = save(); wipe(); assertEquals(0, restore(bad).works)
        assertEquals("a damaged line is passed over", 1, restore("${Backup.HEADER}\nwork\t!!!\n".toByteArray()).worksLeft)
    }
}
