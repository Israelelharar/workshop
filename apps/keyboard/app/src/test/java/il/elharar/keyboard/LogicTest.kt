package il.elharar.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

/** Pure logic (level: unit). */
class LayoutsTest {
    private fun letters(l: Layout) = l.rows.flatMap { r -> r.keys.filter { it.isLetter }.map { it.label } }

    @Test fun hebrewHasAll27LettersOnceInSamsungOrder() {
        val l = Layouts.hebrew(numberRow = false)
        val ls = letters(l)
        assertEquals(27, ls.size)
        assertEquals(27, ls.toSet().size)
        assertEquals("קראטוןםפ", l.rows[0].keys.filter { it.isLetter }.joinToString("") { it.label })
        assertEquals("שדגכעיחלךף", l.rows[1].keys.joinToString("") { it.label })
        assertEquals("זסבהנמצתץ", l.rows[2].keys.joinToString("") { it.label })
        assertEquals(Codes.DELETE, l.rows[0].keys.last().code)
    }

    private fun row(l: Layout, i: Int) = l.rows[i].keys.joinToString(" ") { it.label }

    /** The order in the screenshots of the user's own keyboard, key by key. */
    @Test fun keysAreInTheOrderTheUserAskedFor() {
        val he = Layouts.hebrew(true)
        assertEquals("ק ר א ט ו ן ם פ delete", row(he, 1)); assertEquals(0.5f, he.rows[1].lead); assertEquals(0.5f, he.rows[3].indent)
        assertEquals("!#1 lang / עברית . enter", row(he, 4))
        val hints = he.rows.flatMap { it.keys }.filter { it.isLetter }.associate { it.label to it.hint }
        assertEquals(null, hints["ר"]); assertEquals(null, hints["ע"]); assertEquals("ג׳", hints["ג"]); assertEquals("ש\u05C2", hints["ש"]); assertEquals("ק\u05BC", hints["ק"])
        assertTrue("the symbol is still there, second", he.rows[2].keys[0].popup == listOf("ש\u05C2", "@"))
        val en = Layouts.english(true)
        assertEquals("shift z x c v b n m delete", row(en, 3)); assertEquals("!#1 lang / English . enter", row(en, 4))
        assertTrue(en.rows.flatMap { it.keys }.all { it.hint == null })
        val sym = Layouts.symbols("he")
        assertEquals(listOf("1 2 3 4 5 6 7 8 9 0", "+ × ÷ = / _ < > [ ]", "! @ # ₪ % ^ & * ( )", "1/2 - ' \" : ; , ? delete", "אבג lang / עברית . enter"), sym.rows.indices.map { row(sym, it) })
        val slash = he.rows[4].keys[2]; assertEquals("comma is one hold away", ",", slash.popup.first())
    }

    @Test fun deleteCanMoveToThirdRow() {
        val l = Layouts.hebrew(numberRow = false, deleteTop = false)
        assertTrue(l.rows[0].keys.none { it.code == Codes.DELETE })
        assertEquals(Codes.DELETE, l.rows[2].keys.last().code)
        assertEquals(27, letters(l).size)
        for (r in l.rows) assertEquals(10f, r.units, 0.01f)
    }

    @Test fun numberRowIsOptional() {
        assertEquals(5, Layouts.hebrew(true).rows.size)
        assertEquals(4, Layouts.hebrew(false).rows.size)
        assertEquals("1234567890", Layouts.hebrew(true).rows[0].keys.joinToString("") { it.label })
        // Without the number row, the top letters carry the digits on long-press.
        assertEquals("1", Layouts.hebrew(false).rows[0].keys[0].popup.first())
    }

    @Test fun allRowsFitTenUnits() {
        for (l in listOf(Layouts.hebrew(true), Layouts.english(true), Layouts.symbols("he"), Layouts.symbols2("en"), Layouts.numpad(false))) {
            for (r in l.rows) assertEquals("${l.id} row", 10f, r.units, 0.01f)
        }
    }

    @Test fun englishQwertyAndEmailKeys() {
        val l = Layouts.english(false, FieldKind.EMAIL)
        assertEquals("qwertyuiop", l.rows[0].keys.joinToString("") { it.label })
        assertTrue(l.rows.last().keys.any { it.label == "@" })
        assertEquals(26, letters(l).size)
    }

    @Test fun bottomRowHasGlobeSpaceAndEnter() {
        val b = Layouts.hebrew(true).rows.last().keys
        assertTrue(b.any { it.code == Codes.LANG })
        assertTrue(b.any { it.code == Codes.SPACE && it.width >= 4f })
        assertEquals(Codes.ENTER, b.last().code)
    }
}

class WordEngineTest {
    private val he = Lexicon.of("שלום" to 240, "שלומי" to 120, "של" to 254, "שלוש" to 200, "מה" to 250, "קורה" to 180, "אני" to 252, "לא" to 254, "יודע" to 200, "תודה" to 230)
    private val en = Lexicon.of("the" to 255, "they" to 230, "then" to 220, "hello" to 200, "help" to 210, "I" to 253, "I'm" to 240, "don't" to 235, "keyboard" to 150)
    private fun sug(user: UserDictionary = UserDictionary(null)) = Suggester(he, en, user)

    @Test fun lexiconPrefixRanksByFrequency() {
        assertEquals(listOf("the", "they", "then"), en.prefix("th", 3).map { it.first })
        assertEquals(listOf("של", "שלום", "שלוש"), he.prefix("של", 3).map { it.first })
        assertTrue(en.prefix("zz", 3).isEmpty())
    }

    @Test fun completionsForHebrew() {
        val r = sug().suggest("שלו", "he")
        assertEquals("שלום", r.words.first())
        assertFalse(r.typedIsKnown)
    }

    @Test fun autocorrectsNeighborTypo() {
        // ש and ד are neighbors: "דלום" -> "שלום"
        val r = sug().suggest("דלום", "he")
        assertEquals("שלום", r.autocorrect)
    }

    @Test fun finalLetterFix() {
        assertEquals("שלום", sug().suggest("שלומ", "he").autocorrect)
    }

    @Test fun finalLetterAlwaysFixedEvenInShortWords() {
        val lex = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }
        val s = Suggester(lex, Lexicon.EMPTY, UserDictionary(null))
        assertEquals("כן", s.suggest("כנ", "he").autocorrect)
        assertEquals("גם", s.suggest("גמ", "he").autocorrect)
        assertEquals("ארץ", s.suggest("ארצ", "he").autocorrect)
        assertNull(s.suggest("כמה", "he").autocorrect) // real word with כ/מ inside: untouched
    }

    @Test fun knownWordIsNeverAutocorrected() {
        assertNull(sug().suggest("שלוש", "he").autocorrect)
        assertNull(sug().suggest("help", "en").autocorrect)
    }

    @Test fun learnedWordBeatsDictionaryAndIsNotCorrected() {
        val u = UserDictionary(null)
        repeat(3) { u.learn("שלומית", null) }
        val r = sug(u).suggest("שלו", "he")
        assertEquals("שלומית", r.words.first())
        assertNull(sug(u).suggest("שלומית", "he").autocorrect)
    }

    @Test fun fixedTableAndCase() {
        assertEquals("don't", sug().suggest("dont", "en").autocorrect)
        assertEquals("I'm", sug().suggest("im", "en").autocorrect)
        assertEquals("Help", sug().suggest("Hel", "en").words.first())
        assertEquals("HELLO", sug().suggest("HELL", "en").words.first())
        assertEquals("I", sug().suggest("i", "en").autocorrect)
    }

    @Test fun builtinDictionaryCanBeTurnedOff() {
        val s = sug(); s.useBuiltin = false
        assertTrue(s.suggest("שלו", "he").words.isEmpty())
        assertNull(s.suggest("דלום", "he").autocorrect)
    }

    @Test fun shortcutExpansionIsTopSuggestion() {
        val s = sug(); s.shortcuts = mapOf("כת" to "רחוב הרצל 1, תל אביב")
        assertEquals("רחוב הרצל 1, תל אביב", s.suggest("כת", "he").words.first())
    }

    @Test fun nextWordPredictionFromUserHabits() {
        val u = UserDictionary(null)
        u.learn("מה", null); repeat(3) { u.learn("קורה", "מה") }; repeat(2) { u.learn("נשמע", "מה") }
        assertEquals(listOf("קורה", "נשמע"), sug(u).predict("מה"))
    }

    @Test fun aTypoTypedOnceDoesNotBecomeAWord() {
        // Typo poisoning: one slip that wasn't corrected was learned as a word, and was then never corrected again
        // (and offered as a suggestion).
        val u = UserDictionary(null)
        u.learn("דלום", null)
        val s = sug(u)
        assertFalse(s.isKnown("דלום", "he"))
        assertEquals("שלום", s.suggest("דלום", "he").autocorrect)
        assertFalse(s.suggest("דלו", "he").words.contains("דלום"))
        u.learn("מה", null); u.learn("קורע", "מה") // a typo after "מה", once
        assertFalse(s.predict("מה").contains("קורע"))
        u.learn("דלום", null) // typed again: the user means it
        assertTrue(s.isKnown("דלום", "he"))
        assertNull(s.suggest("דלום", "he").autocorrect)
    }

    @Test fun keptWordIsTrustedAtOnceAndDictionaryWordsCountFromTheFirstTime() {
        val u = UserDictionary(null)
        u.keep("דלום", null) // tapped in the strip / autocorrect undone
        assertTrue(sug(u).isKnown("דלום", "he"))
        assertNull(sug(u).suggest("דלום", "he").autocorrect)
        u.learn("שלוש", null)
        assertEquals(1, sug(u).userCount("שלוש", "he"))
    }

    @Test fun userDictionarySavesLoadsEvictsAndForgets() {
        val dir = Files.createTempDirectory("ud").toFile()
        val f = File(dir, "u.txt")
        val u = UserDictionary(f, maxWords = 3)
        u.learn("אחת", null); u.learn("שתיים", "אחת"); u.learn("שלוש", null); u.learn("אחת", null); u.learn("ארבע", null)
        assertEquals(3, u.size())
        assertTrue(u.contains("אחת"))   // used twice, survives
        u.save()
        val u2 = UserDictionary(f, maxWords = 3)
        assertEquals(u.allWords().toSet(), u2.allWords().toSet())
        u2.forget("אחת"); assertFalse(u2.contains("אחת"))
        u2.clear(); assertEquals(0, UserDictionary(f).size())
    }

    @Test fun onlyRealWordsAreLearned() {
        assertTrue(UserDictionary.isLearnable("צ'יפס"))
        assertTrue(UserDictionary.isLearnable("don't"))
        assertFalse(UserDictionary.isLearnable("a"))
        assertFalse(UserDictionary.isLearnable("abc123"))
        assertFalse(UserDictionary.isLearnable("https://x"))
    }

    @Test fun realDictionariesLoad() {
        val heF = File("src/main/assets/dict/he.txt"); val enF = File("src/main/assets/dict/en.txt")
        val h = heF.inputStream().use { Lexicon.load(it) }
        val e = enF.inputStream().use { Lexicon.load(it) }
        assertTrue(h.size > 40000); assertTrue(e.size > 35000)
        val s = Suggester(h, e, UserDictionary(null))
        assertEquals("שלום", s.suggest("דלום", "he").autocorrect)
        assertTrue(s.suggest("תוד", "he").words.contains("תודה"))
        assertEquals("the", s.suggest("teh", "en").autocorrect)
        assertNull(s.suggest("אני", "he").autocorrect)
        assertNull(s.suggest("keyboard", "en").autocorrect)
        for (w in listOf("it's", "don't", "can't", "you're", "I'm")) assertNull("$w must be left alone", s.suggest(w, "en").autocorrect)
    }

    @Test fun shortcutsRoundTrip() {
        val m = mapOf("כת" to "שורה 1\nשורה 2", "מייל" to "a@b.c")
        assertEquals(m, Prefs.parseShortcuts(Prefs.formatShortcuts(m)))
    }
}

class TextToolsTest {
    @Test fun graphemeDeletion() {
        assertEquals(1, TextTools.lastGraphemeLength("שלום"))
        assertEquals(2, TextTools.lastGraphemeLength("hi 😀"))
        assertEquals("👨‍👩‍👧".length, TextTools.lastGraphemeLength("a👨‍👩‍👧"))
        assertEquals("🇮🇱".length, TextTools.lastGraphemeLength("x🇮🇱"))
        assertEquals(2, TextTools.lastGraphemeLength("בָּ".substring(0, 2)))   // letter + niqqud stays together
        assertEquals(0, TextTools.lastGraphemeLength(""))
    }

    @Test fun wordBeforeCursor() {
        assertEquals("שלו", TextTools.wordBefore("היי שלו"))
        assertEquals("", TextTools.wordBefore("היי "))
        assertEquals("צ'יפס", TextTools.wordBefore("אכלתי צ'יפס"))
        assertEquals("don't", TextTools.wordBefore("I don't"))
        assertEquals("", TextTools.wordBefore("\"שלום\""))
        assertEquals("abc", TextTools.wordBefore("x.abc"))
    }

    @Test fun previousWord() {
        assertEquals("מה", TextTools.previousWord("מה "))
        assertNull(TextTools.previousWord("מה. "))
        assertNull(TextTools.previousWord(""))
    }

    @Test fun sentenceStart() {
        assertTrue(TextTools.atSentenceStart(""))
        assertTrue(TextTools.atSentenceStart("Hi. "))
        assertFalse(TextTools.atSentenceStart("Hi "))
    }

    @Test fun undoMergesConsecutiveDeletes() {
        val u = UndoBuffer()
        u.recordDelete("ם", true); u.recordDelete("ו", true); u.recordDelete("ל", true)
        u.breakMerge()
        u.recordDelete("abc", false)
        assertEquals(UndoBuffer.Entry("abc"), u.pop())
        assertEquals(UndoBuffer.Entry("לום"), u.pop())
        assertNull(u.pop())
        u.recordReplace("teh", "the")
        assertEquals(UndoBuffer.Entry("teh", "the"), u.pop())
    }

    @Test fun babelRoundTripAndScope() {
        val src = "שלום עולם! hello 123"
        val enc = Babel.encode(src)
        assertTrue(Babel.isEncoded(enc))
        assertTrue(enc.contains("ϣ"))
        assertTrue(enc.contains("hello 123"))
        assertEquals(src, Babel.decode(enc))
        assertEquals(Babel.RLM, enc[0]) // whole line stays right-to-left
        for (t in listOf("hi שלום", "123 אבג!", "?מה", "\u200Fשלום")) assertEquals(t, Babel.decode(Babel.encode(t)))
        // Latin look-alikes outside converted words are never changed back.
        assertEquals("hello O", Babel.decode("hello O"))
    }

    @Test fun babelMappingIsReversible() {
        assertEquals(Babel.MAP.size, Babel.MAP.values.toSet().size)
        assertTrue(Babel.MAP.values.none { v -> v.any { TextTools.isHebrew(it) } })
    }

    @Test fun sensitiveFields() {
        val text = android.text.InputType.TYPE_CLASS_TEXT
        assertTrue(FieldGate.isSensitive(text or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD, 0))
        assertTrue(FieldGate.isSensitive(text or android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, 0))
        assertTrue(FieldGate.isSensitive(text or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, 0))
        assertTrue(FieldGate.isSensitive(android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD, 0))
        assertTrue(FieldGate.isSensitive(text or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0))
        assertTrue(FieldGate.isSensitive(text, android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING))
        assertFalse(FieldGate.isSensitive(text, 0))
        assertFalse(FieldGate.isSensitive(text or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE, 0))
    }
}

class GlideTest {
    /** Lays keys out like the real Hebrew rows: 100px wide, 150px tall rows. */
    private val centers: Map<Char, GlideDecoder.Pt> = buildMap {
        listOf("קראטוןםפ" to 0f, "שדגכעיחלךף" to 0f, "זסבהנמצתץ" to 0.5f).forEachIndexed { r, (row, off) ->
            row.forEachIndexed { i, c -> put(c, GlideDecoder.Pt((i + off) * 100f + 50f, r * 150f + 75f)) }
        }
    }

    private fun pathThrough(word: String): List<GlideDecoder.Pt> {
        val out = ArrayList<GlideDecoder.Pt>()
        val pts = word.map { centers[it]!! }
        for (i in 0 until pts.size - 1) for (s in 0 until 10) {
            val t = s / 10f
            out += GlideDecoder.Pt(pts[i].x + (pts[i + 1].x - pts[i].x) * t + 6f, pts[i].y + (pts[i + 1].y - pts[i].y) * t - 5f)
        }
        out += pts.last()
        return out
    }

    @Test fun resampleKeepsEnds() {
        val r = GlideDecoder.resample(listOf(GlideDecoder.Pt(0f, 0f), GlideDecoder.Pt(100f, 0f)), 5)
        assertEquals(5, r.size); assertEquals(0f, r[0].x, 0.01f); assertEquals(100f, r[4].x, 0.01f); assertEquals(50f, r[2].x, 0.5f)
    }

    @Test fun decodesHebrewWords() {
        val lex = Lexicon.of("שלום" to 240, "שלוש" to 200, "של" to 254, "שמש" to 150, "תודה" to 230, "תורה" to 190, "מה" to 250, "שולם" to 60)
        val d = GlideDecoder(centers, 100f)
        assertEquals("שלום", d.decodePts(pathThrough("שלום"), lex, null).first())
        assertEquals("תודה", d.decodePts(pathThrough("תודה"), lex, null).first())
        assertEquals("מה", d.decodePts(pathThrough("מה"), lex, null).first())
    }

    @Test fun learnedWordsCanBeGlided() {
        val u = UserDictionary(null); u.learn("שלומי", null); u.learn("שלומי", null) // trusted after twice (TRUST_MIN)
        val d = GlideDecoder(centers, 100f)
        assertTrue(d.decodePts(pathThrough("שלומי"), Lexicon.EMPTY, u).contains("שלומי"))
    }
}

class SmartTest {
    @Test fun calculator() {
        assertEquals("36", Calc.answer("12*3="))
        assertEquals("2.5", Calc.answer("כמה זה 10/4="))
        assertEquals("14", Calc.answer("2+3*4="))
        assertEquals("9", Calc.answer("(1+2)×3="))
        assertEquals("100", Calc.answer("50%*200="))
        assertEquals("2", Calc.answer("-3+5="))
        assertEquals("1001", Calc.answer("1,000+1="))
        assertEquals("0.33333333", Calc.answer("1÷3="))
        assertNull(Calc.answer("1/0="))
        assertNull(Calc.answer("5="))
        assertNull(Calc.answer("a=b"))
        assertNull(Calc.answer("12*3"))
        assertEquals("7", Calc.answer("items 1, 2, 3+4="))
        assertEquals("234", Calc.answer("מחיר 200+17%="))     // add VAT like a phone calculator
        assertEquals("90", Calc.answer("100-10%="))   // a list before the sum is not part of it
        assertEquals("1001", Calc.answer("1,000+1="))          // thousands separator still fine
    }

    @Test fun emailDomains() {
        assertEquals(listOf("gmail.com"), SmartChips.emailDomains("dan@g"))
        assertEquals(4, SmartChips.emailDomains("dan@").size)
        assertTrue(SmartChips.emailDomains("dan").isEmpty())
        assertTrue(SmartChips.emailDomains("dan@gmail.com").isEmpty())
    }

    @Test fun emojiHints() {
        assertEquals("😂", SmartChips.emojiFor("חחחח"))
        assertEquals("🍕", SmartChips.emojiFor("פיצה"))
        assertEquals("❤️", SmartChips.emojiFor("Love"))
        assertNull(SmartChips.emojiFor("שולחן"))
    }

    @Test fun acronymsAndPrefixCount() {
        val lex = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }
        val s = Suggester(lex, Lexicon.EMPTY, UserDictionary(null))
        assertEquals("צה\"ל", s.suggest("צהל", "he").autocorrect)
        assertEquals("צ'יפס", s.suggest("ציפס", "he").words.firstOrNull { it.contains('\'') })
        assertTrue(lex.prefixCount("של") > 50)
        assertEquals(0, lex.prefixCount("תודץ"))
        assertEquals(1, Lexicon.of("abc" to 1, "abd" to 1, "b" to 1).prefixCount("abc"))
        assertEquals(2, Lexicon.of("abc" to 1, "abd" to 1, "b" to 1).prefixCount("ab"))
    }

    @Test fun accentOverride() {
        val t = Themes.ALL[0]
        assertEquals(t, Themes.withAccent(t, 0))
        assertEquals(0xFFFFFFFF.toInt(), Themes.withAccent(t, 0xFF2F6BFF.toInt()).accentLabel)
        assertEquals(0xFF1A1A1A.toInt(), Themes.withAccent(t, 0xFFFFB347.toInt()).accentLabel)
    }
}

/** Speed budget on the JVM (a phone is slower; these leave a wide margin for a key press). */
class SpeedTest {
    private val he = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }

    @Test fun suggestionsAreFast() {
        val u = UserDictionary(null, maxWords = 2000)
        he.words.take(2000).forEach { u.learn(it + "י", null) }
        val s = Suggester(he, Lexicon.EMPTY, u)
        val prefixes = he.words.filter { it.length >= 4 }.take(400).flatMap { w -> (1..w.length).map { w.take(it) } }
        repeat(200) { s.suggest(prefixes[it], "he") } // warm up
        val t0 = System.nanoTime()
        for (p in prefixes) { s.suggest(p, "he"); s.prefixLogP(p, "he") }
        val avgMs = (System.nanoTime() - t0) / 1e6 / prefixes.size
        println("suggest avg: %.3f ms over %d calls".format(avgMs, prefixes.size))
        assertTrue("suggest too slow: $avgMs ms", avgMs < 2.0)
    }

    @Test fun dictionaryMemory() {
        fun used(): Long { repeat(3) { System.gc(); Thread.sleep(50) }; val r = Runtime.getRuntime(); return r.totalMemory() - r.freeMemory() }
        val before = used()
        val heL = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }
        val enL = File("src/main/assets/dict/en.txt").inputStream().use { Lexicon.load(it) }
        heL.buckets; enL.buckets; heL.prefix("ה", 3); enL.prefix("t", 3)
        val mid = used()
        val heN = File("src/main/assets/dict/he_next.bin").inputStream().use { NextWords.load(it, heL) }
        val enN = File("src/main/assets/dict/en_next.bin").inputStream().use { NextWords.load(it, enL) }
        val mb = (used() - before) / 1e6
        println("dictionary memory: %.1f MB (word lists %.1f MB, next-word lists %.1f MB)".format(mb, (mid - before) / 1e6, (used() - mid) / 1e6))
        assertTrue(heL.size + enL.size + heN.size + enN.size > 0)
    }

    @Test fun dictionariesLoadQuickly() {
        repeat(2) { File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) } } // warm up
        val t0 = System.nanoTime()
        val heL = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }
        val enL = File("src/main/assets/dict/en.txt").inputStream().use { Lexicon.load(it) }
        val heN = File("src/main/assets/dict/he_next.bin").inputStream().use { NextWords.load(it, heL) }
        val enN = File("src/main/assets/dict/en_next.bin").inputStream().use { NextWords.load(it, enL) }
        heL.buckets; enL.buckets
        val ms = (System.nanoTime() - t0) / 1e6
        println("dictionaries load: %.0f ms (%d + %d words, %d + %d next lists)".format(ms, heL.size, enL.size, heN.size, enN.size))
        assertTrue("load too slow: $ms ms", ms < 1500)
    }

    @Test fun glideIsFast() {
        val centers = buildMap {
            listOf("קראטוןםפ" to 0f, "שדגכעיחלךף" to 0f, "זסבהנמצתץ" to 0.5f).forEachIndexed { r, (row, off) ->
                row.forEachIndexed { i, c -> put(c, GlideDecoder.Pt((i + off) * 100f + 50f, r * 150f + 75f)) }
            }
        }
        val d = GlideDecoder(centers, 100f)
        val path = "שלום".map { centers[it]!! }.let { pts -> pts.zipWithNext().flatMap { (a, b) -> (0 until 12).map { GlideDecoder.Pt(a.x + (b.x - a.x) * it / 12f, a.y + (b.y - a.y) * it / 12f) } } + pts.last() }
        repeat(5) { d.decodePts(path, he, null) }
        val t0 = System.nanoTime()
        repeat(20) { d.decodePts(path, he, null) }
        val ms = (System.nanoTime() - t0) / 1e6 / 20
        println("glide decode: %.1f ms".format(ms))
        assertTrue("glide too slow: $ms ms", ms < 40)
        assertEquals("שלום", d.decodePts(path, he, null).first())
    }
}

/** Autocorrect must almost never turn a typo into a *different* wrong word (measured on synthetic neighbor-key typos). */
class AutocorrectSafetyTest {
    @Test fun neighborsFollowTheDrawnLayout() {
        val kb = Layouts.hebrew(true).rows.filter { r -> r.keys.any { it.isLetter } }
        val at = HashMap<Char, Pair<Float, Int>>()
        kb.forEachIndexed { r, row -> var x = row.lead + row.indent; for (k in row.keys) { if (k.isLetter) at[k.label[0]] = x to r; x += k.width } }
        for ((a, p) in at) for ((b, q) in at) if (a != b)
            assertEquals("$a $b", kotlin.math.abs(p.first - q.first) <= 1.1f && kotlin.math.abs(p.second - q.second) <= 1, Suggester.isNear(a, b))
    }

    @Test fun rarelyWrong() {
        for ((lang, file, alpha) in listOf(Triple("he", "he.txt", '\u05D0'..'\u05EA'), Triple("en", "en.txt", 'a'..'z'))) {
            val lex = File("src/main/assets/dict/$file").inputStream().use { Lexicon.load(it) }
            val s = if (lang == "he") Suggester(lex, Lexicon.EMPTY, UserDictionary(null)) else Suggester(Lexicon.EMPTY, lex, UserDictionary(null))
            val nb = alpha.associateWith { c -> alpha.filter { Suggester.isNear(c, it) }.joinToString("") }
            val rnd = kotlin.random.Random(7)
            var ok = 0; var wrong = 0; var n = 0
            for (w in lex.words.take(6000).filter { it.length >= 3 && it.all { c -> c in alpha } }.shuffled(rnd).take(1500)) {
                val i = rnd.nextInt(w.length); val near = nb[w[i]] ?: continue
                if (near.isEmpty()) continue
                val t = w.substring(0, i) + near[rnd.nextInt(near.length)] + w.substring(i + 1)
                if (lex.contains(t)) continue
                n++; val a = s.suggest(t, lang).autocorrect
                if (a == w) ok++ else if (a != null) { wrong++; if (wrong <= 20) println("WRONG $t -> $a (meant $w, len ${w.length})") }
            }
            println("$lang: fixed $ok/$n, wrong $wrong")
            // Many "wrong" ones are still sensible (יןדע -> יודע where the sampled word was the rare יידע), so allow 1.5%.
            assertTrue("$lang wrong-word autocorrects: $wrong/$n", wrong * 1000 <= n * 15)
            assertTrue("$lang should still fix some typos", ok > 0)
        }
    }
}

class KeySoundTest {
    @Test fun clickIsShortAndValidWav() {
        val pcm = KeySound.click(2600.0, 14)
        assertEquals(KeySound.RATE * 14 / 1000, pcm.size)
        assertTrue(pcm.any { it > 3000 })                          // audible
        assertTrue(kotlin.math.abs(pcm.last().toInt()) < 12000)   // fades out (no pop at the end)
        val w = KeySound.wav(pcm)
        assertEquals("RIFF", String(w, 0, 4)); assertEquals("WAVE", String(w, 8, 4))
        assertEquals(44 + pcm.size * 2, w.size)
    }
}

class HebrewPrefixTest {
    private val lex = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }
    private val s = Suggester(lex, Lexicon.EMPTY, UserDictionary(null))

    @Test fun splits() {
        assertEquals(listOf("ו" to "בבית", "וב" to "בית", "ובב" to "ית"), s.hebrewPrefixSplits("ובבית"))
        assertEquals(listOf("ש", "של"), s.hebrewPrefixSplits("שלום").map { it.first }) // tried, but "לום"/"ום" aren't words
        assertEquals(listOf("ו", "וכ", "וכש"), s.hebrewPrefixSplits("וכשהוא").map { it.first })
        assertTrue(s.hebrewPrefixSplits("אבא").isEmpty())
    }

    @Test fun modernChatWordsAreKnown() {
        for (w in listOf("קורונה", "וואטסאפ", "טיקטוק", "תכלס", "סחתיין", "תתחדש", "חחח", "זום"))
            assertTrue("$w known", s.isKnown(w, "he"))
        assertNull(s.suggest("קורונה", "he").autocorrect)
    }

    @Test fun prefixedWordsAreKnownAndNotAutocorrected() {
        for (w in listOf("ובבית", "וכשהוא", "שבבית", "ולילדים", "מהבית", "כשהגעתי")) {
            assertTrue("$w known", s.isKnown(w, "he"))
            assertNull("$w must not be changed", s.suggest(w, "he").autocorrect)
        }
    }

    @Test fun completesAfterPrefixes() {
        assertTrue(s.suggest("וכשה", "he").words.contains("וכשהוא"))
        assertTrue(s.suggest("ובבי", "he", 5).words.any { it.startsWith("ובבי") })
    }
}

class DeleteRepeatTest {
    @Test fun holdingDeleteIsFastForLettersButCalmForWords() {
        var t = 380L; var n = 0
        while (n < KeyboardView.WORD_DELETE_AFTER) { n++; t += KeyboardView.deleteRepeatDelay(n) }
        assertTrue("letters phase lasts ~1-2 s, was $t ms", t in 1000..2200)
        // In word mode: at most ~6 words per second.
        assertTrue(1000 / KeyboardView.deleteRepeatDelay(KeyboardView.WORD_DELETE_AFTER + 1) <= 6)
    }
}

/** Glide accuracy on simulated sloppy swipes over common words (level: unit). Guards against regressions. */
class GlideAccuracyTest {
    val kw = 100f; val rh = 130f
    val centers: Map<Char, GlideDecoder.Pt> = buildMap {
        listOf("קראטוןםפ" to 0f, "שדגכעיחלךף" to 0f, "זסבהנמצתץ" to 0.5f).forEachIndexed { r, (row, off) ->
            row.forEachIndexed { i, c -> put(c, GlideDecoder.Pt((i + off) * kw + kw / 2, r * rh + rh / 2)) }
        }
    }
    fun gauss(r: Random) = (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5).toFloat() * 1.4f

    fun path(word: String, r: Random, noise: Float): List<GlideDecoder.Pt> {
        val pts = word.toList().zipWithNext().filter { it.first != it.second }.map { it.first }.plus(word.last())
            .map { val c = centers[it]!!; GlideDecoder.Pt(c.x + gauss(r) * noise * kw, c.y + gauss(r) * noise * rh) }
        if (pts.size == 1) return listOf(pts[0], GlideDecoder.Pt(pts[0].x + 3, pts[0].y + 3))
        val out = ArrayList<GlideDecoder.Pt>()
        for (i in 0 until pts.size - 1) {
            val a = pts[i]; val b = pts[i + 1]
            val steps = 8 + r.nextInt(6)
            // slight curve: bow perpendicular
            val bow = gauss(r) * 0.15f * kw
            for (s in 0 until steps) {
                val t = s / steps.toFloat()
                val nx = -(b.y - a.y); val ny = (b.x - a.x); val len = kotlin.math.hypot(nx, ny).coerceAtLeast(1f)
                val k = 4 * t * (1 - t) * bow
                out += GlideDecoder.Pt(a.x + (b.x - a.x) * t + nx / len * k, a.y + (b.y - a.y) * t + ny / len * k)
            }
        }
        out += pts.last()
        return out
    }

    @Test fun accuracy() {
        val lex = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }
        val d = GlideDecoder(centers, kw)
        val r = Random(11)
        val words = lex.words.take(3000).filter { it.length in 2..8 && it.all { c -> c in centers } }.shuffled(r).take(300)
        var top1 = 0; var top3 = 0
        for (w in words) { val res = d.decodePts(path(w, r, 0.25f), lex, null, 3); if (res.firstOrNull() == w) top1++; if (w in res) top3++ }
        println("glide top1=${100 * top1 / words.size}% top3=${100 * top3 / words.size}%")
        assertTrue("top1 ${100 * top1 / words.size}%", top1 * 100 >= words.size * 85)
        assertTrue("top3 ${100 * top3 / words.size}%", top3 * 100 >= words.size * 95)
    }

    @Test fun prefixedHebrewWords() {
        val lex = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }
        val d = GlideDecoder(centers, kw)
        val r = Random(21)
        val words = lex.words.take(1500).filter { it.length in 2..6 && it.all { c -> c in centers } }.shuffled(r)
            .map { listOf("ו", "ה", "ב", "ל", "ש", "וה", "שה")[r.nextInt(7)] + it }.filter { !lex.contains(it) }.take(150)
        var top1 = 0; var top3 = 0
        for (w in words) { val res = d.decodePts(path(w, r, 0.2f), lex, null, 3); if (res.firstOrNull() == w) top1++; if (w in res) top3++ }
        println("prefixed glide top1=${100 * top1 / words.size}% top3=${100 * top3 / words.size}%")
        assertTrue(top3 * 100 >= words.size * 70)
    }

    @Test fun englishAccuracy() {
        val en: Map<Char, GlideDecoder.Pt> = buildMap {
            listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f).forEachIndexed { r, (row, off) ->
                row.forEachIndexed { i, c -> put(c, GlideDecoder.Pt((i + off) * kw + kw / 2, r * rh + rh / 2)) }
            }
        }
        val lex = File("src/main/assets/dict/en.txt").inputStream().use { Lexicon.load(it) }
        val d = GlideDecoder(en, kw)
        val r = Random(12)
        val words = lex.words.take(3000).filter { it.length in 2..8 && it.all { c -> c in en } }.shuffled(r).take(300)
        var top1 = 0; var top3 = 0
        for (w in words) {
            val pts = w.toList().zipWithNext().filter { it.first != it.second }.map { it.first }.plus(w.last()).map { en[it]!! }
            val path = ArrayList<GlideDecoder.Pt>()
            for (i in 0 until pts.size - 1) for (st in 0 until 10) { val t = st / 10f
                path += GlideDecoder.Pt(pts[i].x + (pts[i + 1].x - pts[i].x) * t + gauss(r) * 18, pts[i].y + (pts[i + 1].y - pts[i].y) * t + gauss(r) * 18) }
            path += pts.last()
            if (pts.size == 1) path += GlideDecoder.Pt(pts[0].x + 3, pts[0].y)
            val res = d.decodePts(path, lex, null, 3)
            if (res.firstOrNull() == w) top1++; if (w in res) top3++
        }
        println("english glide top1=${100 * top1 / words.size}% top3=${100 * top3 / words.size}%")
        assertTrue(top1 * 100 >= words.size * 80)
    }
}

class ContextTest {
    @Test fun previousWordLiftsTheUsualNextWord() {
        val lex = Lexicon.of("רבה" to 120, "רבים" to 200, "רב" to 180, "קורה" to 150)
        val s = Suggester(lex, Lexicon.EMPTY, UserDictionary(null))
        assertEquals("רבים", s.suggest("רב", "he").words.first())
        s.hebrewNext = NextWords.of("תודה" to listOf("רבה" to 14))
        assertEquals("רבה", s.suggest("רב", "he", 3, prev = "תודה").words.first())
        assertEquals("רבה", s.predict("תודה", 3, "he").first()) // (free slots are filled with common words)
        s.useBuiltin = false
        assertTrue(s.predict("תודה", 3, "he").isEmpty())
    }

    @Test fun userHabitsComeBeforeBuiltInPhrases() {
        val u = UserDictionary(null); u.learn("נשמע", "מה"); u.learn("נשמע", "מה")
        val s = Suggester(Lexicon.EMPTY, Lexicon.EMPTY, u)
        s.hebrewNext = NextWords.of("מה" to listOf("קורה" to 113, "זה" to 103))
        assertEquals(listOf("נשמע", "קורה", "זה"), s.predict("מה", 3, "he"))
    }

    @Test fun realListsLoad() {
        val words = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }
        val he = File("src/main/assets/dict/he_next.bin").inputStream().use { NextWords.load(it, words) }
        assertTrue(he.size > 10000)
        val top = he.next("מה").take(5).map { it.first }
        assertTrue(top.toString(), top.containsAll(listOf("זה", "קורה", "נשמע")))
    }
}

/** Regressions found by code review (level: unit). */
class ReviewRegressionTest {
    private val he = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }
    private val en = File("src/main/assets/dict/en.txt").inputStream().use { Lexicon.load(it) }

    @Test fun zeroLimitIsSafe() {
        assertTrue(he.prefix("של", 0).isEmpty()); assertTrue(he.prefix("ש", 0).isEmpty())
    }

    @Test fun oneLetterPrefixSeesFrequentWordsLateInTheAlphabet() {
        val top = he.prefix("ה", 24).map { it.first }
        assertTrue(top.toString(), "הרבה" in top)
        // and it is really the most frequent ones
        val freqs = he.prefix("ה", 24).map { it.second }
        assertEquals(freqs.sortedDescending(), freqs)
    }

    @Test fun typedWordIsNeverOfferedBackInAnyCase() {
        val s = Suggester(Lexicon.EMPTY, en, UserDictionary(null))
        assertTrue(s.suggest("Hello", "en").words.none { it.equals("Hello", ignoreCase = true) })
    }

    @Test fun learnedCapitalizedNamesWorkIgnoringCase() {
        val u = UserDictionary(null); repeat(3) { u.learn("Ronen", null) }
        val s = Suggester(Lexicon.EMPTY, en, u)
        assertTrue(s.isKnown("ronen", "en"))
        assertTrue(s.suggest("Ronrn", "en").words.contains("Ronen"))
        assertEquals("Ronen", u.canonical("RONEN"))
    }

    @Test fun staleCopyNeverRestoresClearedWords() {
        val f = File(Files.createTempDirectory("ud2").toFile(), "u.txt")
        val keyboard = UserDictionary(f); keyboard.learn("סודי", null); keyboard.save()
        Thread.sleep(1100) // file times have 1 s resolution on some file systems
        val settings = UserDictionary(f); settings.clear()   // user taps "delete all learned words"
        keyboard.learn("עוד", null); keyboard.save()           // the keyboard's older copy tries to save afterwards
        assertFalse("cleared words came back", f.readText().contains("סודי"))
    }
}

class ColorTest {
    @Test fun translucentKeysBecomeWhatYouSee() {
        val glass = Themes.ALL.first { it.id == "glass" }
        val k = KeyboardView.solidKey(glass)
        assertTrue("preview background must not be pure white on glass", k != 0xFFFFFFFF.toInt())
        assertEquals(0xFF, k ushr 24)
        assertEquals(0xFF123456.toInt(), KeyboardView.over(0xFF123456.toInt(), 0xFF000000.toInt()))
    }
}
