package il.elharar.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

private fun dict(name: String) = File("src/main/assets/dict/$name").inputStream()
private val HE by lazy { Lexicon.load(dict("he.txt"), dict("he_rare.bin")) }
private val EN by lazy { Lexicon.load(dict("en.txt"), dict("en_rare.bin")) }
private val HE_NEXT by lazy { NextWords.load(dict("he_next.bin"), HE) }
private val EN_NEXT by lazy { NextWords.load(dict("en_next.bin"), EN) }

/** The real word lists and language model working together (level: unit). */
class LanguageTest {
    private val user = UserDictionary(null)
    private val s = Suggester(HE, EN, user).also { it.hebrewNext = HE_NEXT; it.englishNext = EN_NEXT }

    private val heKeys: Map<Char, GlideDecoder.Pt> = buildMap {
        listOf("קראטוןםפ" to 0f, "שדגכעיחלךף" to 0f, "זסבהנמצתץ" to 0.5f).forEachIndexed { r, (row, off) -> row.forEachIndexed { i, c -> put(c, GlideDecoder.Pt(i + off + .5f, r + .5f)) } }
    }
    /** Autocorrect of the last word of [text], every key hit dead center. */
    private fun fix(text: String, lang: String = "he"): String? {
        val w = text.substringAfterLast(' '); val (p2, p1) = TextTools.previousWords(text.dropLast(w.length))
        val pts = if (lang == "he") w.map { heKeys[it] } else null
        return s.suggest(w, lang, 4, p1, pts?.let { TouchTrace(it, heKeys, w) }, p2).autocorrect
    }
    private fun look(text: String) = s.secondLook(text, text.substringAfterLast(' ').substringAfterLast('.'), "he")?.let { (n, t) -> text.dropLast(n) + t }

    @Test fun modelFitsItsWordListOnly() {
        assertTrue(HE_NEXT.size > 15000); assertTrue(EN_NEXT.size > 8000)
        assertEquals("a model over another list must not load", 0, NextWords.load(dict("he_next.bin"), EN).size)
    }

    @Test fun twoPreviousWordsDecide() {
        assertEquals("אביב", s.predict("תל", 3, "he").first())
        assertEquals("you", s.predict("thank", 3, "en").first())
        assertTrue(s.predict("יום", 3, "he").contains("הולדת"))
        assertTrue(s.predict("to", 3, "en", "want") != s.predict("to", 3, "en", "according"))
    }

    @Test fun wordsRunTogetherAreSplit() {
        assertEquals("מה קורה", fix("מהקורה")); assertEquals("אני רוצה", fix("אנירוצה")); assertEquals("לא יודע", fix("אני לאיודע"))
        for (w in listOf("מהבית", "שלכולם", "ולילדים")) assertNull("$w is one word", fix(w))
    }

    @Test fun periodOrSpaceInsideAWord() {
        assertEquals("שלום", look("של.ום")); assertEquals("אני מחר", "אני מחר", look("אני מחר") ?: "אני מחר")
        assertEquals("מה קורה", look("מה.קורה"))
        assertNull("a real sentence end", look("הגעתי.תודה")); assertNull(look("אני הולך"))
    }

    @Test fun mixedUpWords() {
        assertEquals("אל תדאג", look("על תדאג")); assertNull(look("אל תדאג")); assertNull(look("על זה"))
        assertNull(fix("נראה אם")); assertNull(fix("בוא עם"))
    }

    @Test fun spellingMistakes() {
        assertEquals("עכשיו", fix("אכשיו")); assertEquals("בסדר", fix("בסדרר")); assertEquals("שלום", fix("שלומ"))
        assertEquals("צה\"ל", fix("צהל"))
    }

    @Test fun stretchedWordsAreMeant() {
        for (w in listOf("כןןן", "חחחח", "חחחחחחחח", "דייייי", "אמאאאא", "וואוווו")) { assertNull(w, fix(w)); assertNull(w, s.suggest(w, "he").autocorrect) }
        assertNull(s.suggest("yesss", "en").autocorrect)
    }

    @Test fun rareButRealWordsAreLeftAlone() {
        for (w in listOf("הצעתה", "ימריא", "להפריז", "גיחכו", "ונלחמנו", "שהתעוורתי")) assertNull(w, fix(w))
    }

    @Test fun offensiveWordsAreKnownButNeverOffered() {
        for ((lang, w) in listOf("he" to "זונה", "he" to "שרמוטה", "en" to "bitch", "en" to "fucking")) {
            val lex = s.lexicon(lang)
            assertTrue("$w is known", lex.contains(w)); assertTrue(lex.hidden(w)); assertNull(s.suggest(w, lang).autocorrect)
            for (n in 1 until w.length) assertFalse("$w offered for ${w.take(n)}", s.suggest(w.take(n), lang, 8).words.any { it.equals(w, true) })
        }
        val u = UserDictionary(null); repeat(5) { u.learn("זונה", "בת") }
        val mine = Suggester(HE, EN, u).also { it.hebrewNext = HE_NEXT }
        assertFalse(mine.predict("בת", 5, "he").contains("זונה")); assertFalse(mine.suggest("זונ", "he", 8).words.contains("זונה"))
    }

    @Test fun englishNamesGetTheirCapital() {
        assertEquals("London", s.suggest("london", "en").autocorrect); assertEquals("Monday", s.suggest("monday", "en").autocorrect)
        assertNull(s.suggest("may", "en").autocorrect); assertNull(s.suggest("London", "en").autocorrect)
    }

    @Test fun habitsOfTheUserWin() {
        repeat(6) { user.learn("פילאטיס", "עכשיו") }
        assertEquals("פילאטיס", s.predict("עכשיו", 3, "he").first())
        assertEquals("פילאטיס", s.suggest("פ", "he", 4, "עכשיו").words.first())
    }

    /** One key press must stay far below a frame, touches included (a phone is several times slower than the build machine). */
    @Test fun keyPressBudget() {
        val u = UserDictionary(null); HE.words.take(2000).forEach { w -> u.learn(w + "י", "אני"); u.learn(w + "י", "אני") }
        val t = Suggester(HE, EN, u).also { it.hebrewNext = HE_NEXT }
        val words = HE.words.filter { w -> w.length >= 4 && w.all { it in heKeys } }.take(300)
        var n = 0; var spent = 0L
        for (round in 0..2) { n = 0; spent = 0; for (w in words) for (k in 1..w.length) {
            val p = w.take(k); val pts = p.map { c -> heKeys[c]!!.let { GlideDecoder.Pt(it.x + .2f, it.y - .15f) } }
            val t0 = System.nanoTime()
            t.prefixLogP(p, "he", "אני", "רוצה"); t.suggest(p, "he", 4, "רוצה", TouchTrace(pts, heKeys, p), "אני")
            spent += System.nanoTime() - t0; n++
        } }
        val ms = spent / 1e6 / n
        println("key press with touches: %.3f ms".format(ms))
        assertTrue("too slow: $ms ms", ms < 2.0)
    }
}

/** Learned aim (level: unit). */
class TouchModelTest {
    private val keys: Map<Char, GlideDecoder.Pt> = buildMap {
        listOf("קראטוןםפ" to 0f, "שדגכעיחלךף" to 0f, "זסבהנמצתץ" to 0.5f).forEachIndexed { r, (row, off) -> row.forEachIndexed { i, c -> put(c, GlideDecoder.Pt(i + off + .5f, r + 1.5f)) } }
    }
    private fun TouchModel.type(w: String, dx: Float, dy: Float) = learn(w, w.map { c -> keys[c]!!.let { GlideDecoder.Pt(it.x + dx, it.y + dy) } }, keys)

    @Test fun startsNeutralAndLearnsAnOffset() {
        val m = TouchModel()
        assertEquals(keys, m.shifted(keys))
        m.type("שלום", 0f, .25f)
        assertTrue("one word moves little: ${m.allY}", m.allY < .03f)
        repeat(100) { m.type("שלום", 0f, .25f); m.type("מהקורה", 0f, .25f) }
        val s = m.shifted(keys)
        assertEquals(.25f, s['ש']!!.y - keys['ש']!!.y, .04f)
        assertEquals("keys never touched follow their row", .22f, s['ף']!!.y - keys['ף']!!.y, .06f)
        assertEquals(0f, s['ש']!!.x - keys['ש']!!.x, .01f)
    }

    @Test fun neverRunsAwayAndForgets() {
        val m = TouchModel()
        repeat(2000) { m.type("שלום", .8f, -.8f) }
        for ((c, p) in m.shifted(keys)) { assertTrue(Math.abs(p.x - keys[c]!!.x) <= TouchModel.MAX + 1e-4); assertTrue(Math.abs(p.y - keys[c]!!.y) <= TouchModel.MAX + 1e-4) }
        assertTrue(m.allX <= TouchModel.MAX_ALL && m.allY >= -TouchModel.MAX_ALL)
        repeat(300) { m.type("שלום", 0f, 0f) } // a new habit replaces the old one
        assertTrue(Math.abs(m.shifted(keys)['ש']!!.x - keys['ש']!!.x) < .05f)
        m.clear(); assertEquals(keys, m.shifted(keys))
    }

    @Test fun touchesOnOtherKeysAndNonTapsDontCount() {
        val m = TouchModel()
        repeat(50) { m.type("שלום", 2f, 0f); m.learn("שלום", listOf(null, null, null, null), keys); m.learn("שלום", listOf(null), keys) }
        assertEquals(keys, m.shifted(keys))
    }

    @Test fun fileHoldsOnlyNumbersPerWayOfHolding() {
        val f = File(Files.createTempDirectory("aim").toFile(), "aim.txt")
        val a = TouchModels(f); repeat(30) { a.of("1-0").type("סודי", .2f, .1f) }
        assertTrue(a.dirty); a.save(); assertFalse(a.dirty)
        assertFalse("no letters in the file", f.readText().any { it in 'א'..'ת' })
        val b = TouchModels(f)
        assertEquals(a.of("1-0").shifted(keys)['ס']!!.x, b.of("1-0").shifted(keys)['ס']!!.x, .002f)
        assertEquals("landscape has its own aim", keys, b.of("2-0").shifted(keys))
        b.clear(); assertFalse(f.exists()); assertEquals(keys, b.of("1-0").shifted(keys))
    }
}

/** Addresses, tags and numbers are never "corrected" (level: unit). */
class LiteralTest {
    @Test fun addressesTagsAndNumbers() {
        for ((t, w) in listOf("name@gmial" to "gmial", "www.ynte" to "ynte", "https://exmaple" to "exmaple", "#tbt" to "tbt", "5pm" to "pm", "10:30pm" to "pm", "a/b" to "b", "user_nmae" to "nmae"))
            assertTrue(t, TextTools.inAddress(t, w))
        for ((t, w) in listOf("שלום" to "שלום", "כן.תודה" to "תודה", "(hello" to "hello", "hi ther" to "ther", "\"שלמ" to "שלמ", "ה-iphnoe" to "iphnoe", "well-knwon" to "knwon"))
            assertFalse(t, TextTools.inAddress(t, w))
    }

    @Test fun previousWords() {
        assertEquals("אני" to "רוצה", TextTools.previousWords("היום אני רוצה "))
        assertEquals(NextWords.START to "מה", TextTools.previousWords("הגעתי. מה "))
        assertEquals(null to NextWords.START, TextTools.previousWords("הגעתי. "))
    }

    @Test fun emojiForManyWordsAndTheirForms() {
        assertTrue("${SmartChips.emojiWordCount()} words", SmartChips.emojiWordCount() >= 350)
        for ((w, e) in listOf("הכלב" to "🐶", "כלבים" to "🐶", "dogs" to "🐶", "לפיצה" to "🍕", "חחחח" to "😂", "hahaha" to "😂", "יומולדת" to "🎂", "parties" to null, "שולחן" to null, "אני" to null, "כן" to "👍"))
            assertEquals(w, e, SmartChips.emojiFor(w))
    }
}
