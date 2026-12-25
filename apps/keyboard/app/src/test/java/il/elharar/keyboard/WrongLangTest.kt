package il.elharar.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.exp
import kotlin.random.Random

/** Reading a word on the letters of the other language (level: unit, with made-up fingers). */
class WrongLangTest {
    companion object {
        private fun dict(n: String) = File("src/main/assets/dict/$n")
        val he by lazy { dict("he.txt").inputStream().use { a -> Lexicon.load(a, dict("he_rare.bin").takeIf { it.isFile }?.inputStream()) } }
        val en by lazy { dict("en.txt").inputStream().use { a -> Lexicon.load(a, dict("en_rare.bin").takeIf { it.isFile }?.inputStream()) } }
    }
    private val s = Suggester(he, en, UserDictionary(null))
    private val w = WrongLang(s)
    private val rows = listOf(0.43f, 1.36f, 2.36f, 3.36f, 4.36f)
    private val at = mapOf("he" to WrongLang.centers(Layouts.hebrew(true), 10f, rows), "en" to WrongLang.centers(Layouts.english(true), 10f, rows))
    private fun other(l: String) = if (l == "he") "en" else "he"
    private fun gauss(r: Random) = (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5).toFloat() * 1.4f

    /** The finger goes for the letters of [meant]; the keyboard shows [shown]. Null = a letter that isn't there. */
    private fun type(word: String, meant: String, shown: String, noise: Float, r: Random): Pair<String, List<GlideDecoder.Pt>>? {
        val pts = word.lowercase().map { c -> val p = at[meant]!![c] ?: return null; GlideDecoder.Pt(p.x + gauss(r) * noise, p.y + gauss(r) * noise * 0.8f) }
        return pts.map { p -> at[shown]!!.minByOrNull { (_, c) -> (c.x - p.x) * (c.x - p.x) + (c.y - p.y) * (c.y - p.y) }!!.key }.joinToString("") to pts
    }
    private fun read(typed: String, pts: List<GlideDecoder.Pt>, shown: String, typing: Boolean = false, after: Boolean = false): String? {
        val here = s.suggest(typed, shown, 4, null, TouchTrace(pts, at[shown]!!, typed))
        return w.read(typed, shown, pts, { at[other(shown)]!! }, here, typing, after)
    }
    private fun meant(word: String, meant: String) = type(word, meant, other(meant), 0f, Random(1))!!.let { (t, p) -> read(t, p, other(meant)) }

    @Test fun everydayWordsAreFound() {
        for (x in listOf("שלום", "תודה", "מתי", "אפשר", "היום", "בבוקר")) assertEquals(x, meant(x, "he"))
        for (x in listOf("hello", "thanks", "please", "tomorrow")) assertEquals(x, meant(x, "en"))
    }

    @Test fun theNextWordNeedsLess() {
        val (t, p) = type("מה", "he", "en", 0f, Random(1))!!
        assertNull(read(t, p, "en")); assertEquals("מה", read(t, p, "en", after = true))
    }

    @Test fun oneWrongGuessDoesNotDragTheNextWordsAlong() {
        val r = Random(3)
        for ((l, line) in listOf("en" to "the me we tomorow you are what", "he" to "של זה מה כן אני בדרך")) for (x in line.split(' '))
            type(x, l, l, 0f, r)!!.let { (t, p) -> assertNull(x, read(t, p, l, after = true)) }
        for (x in "מה קורה איך את היום".split(' ')) type(x, "he", "en", 0f, r)!!.let { (t, p) -> assertEquals(x, read(t, p, "en", after = true)) }
    }

    @Test fun wordsOfTheLanguageAreLeftAlone() {
        val r = Random(3)
        for (x in listOf("שלום", "חחח", "כןן", "להתראות", "בבית")) type(x, "he", "he", 0f, r)!!.let { (t, p) -> assertNull(x, read(t, p, "he")) }
        for (x in listOf("hello", "hmmm", "ok", "london")) type(x, "en", "en", 0f, r)!!.let { (t, p) -> assertNull(x, read(t, p, "en")) }
    }

    /** Words drawn by how common they are, typed with noise. */
    private fun rates(meant: String, noise: Float, n: Int = 3000): Triple<Double, Double, Double> {
        val l = s.lexicon(meant); val r = Random(11); val sum = DoubleArray(l.size); var a = 0.0
        for (i in 0 until l.size) { a += exp(l.logP(i).toDouble()); sum[i] = a }
        fun draw(): String { while (true) { val i = sum.binarySearch(r.nextDouble() * a).let { if (it < 0) -it - 1 else it }.coerceAtMost(l.size - 1); val x = l.words[i]; if (x.length >= 3 && x.all { it.isLetter() }) return x } }
        var found = 0; var wrong = 0; var alarm = 0
        repeat(n) {
            val x = draw()
            type(x, meant, other(meant), noise, r)?.let { (t, p) -> read(t, p, other(meant)).let { g -> if (g.equals(x, true)) found++ else if (g != null) wrong++ } }
            type(x, meant, meant, noise, r)?.let { (t, p) -> if (read(t, p, meant) != null) alarm++ }
        }
        return Triple(100.0 * found / n, 100.0 * wrong / n, 100.0 * alarm / n)
    }

    /** How often a word with an ordinary typo is taken for the other language: a wrong neighbor, a letter missing, twice, or two that changed places. */
    private fun slips(lang: String, n: Int = 3000): Double {
        val l = s.lexicon(lang); val r = Random(5); val c = at[lang]!!; val sum = DoubleArray(l.size); var a = 0.0; var alarm = 0; var all = 0
        for (i in 0 until l.size) { a += exp(l.logP(i).toDouble()); sum[i] = a }
        while (all < n) {
            val x = l.words[sum.binarySearch(r.nextDouble() * a).let { if (it < 0) -it - 1 else it }.coerceAtMost(l.size - 1)].lowercase()
            if (x.length < 3 || !x.all { it in c }) continue
            val i = r.nextInt(x.length - 1)
            val y = when (r.nextInt(4)) {
                0 -> { val p = c[x[i]]!!; x.replaceRange(i, i + 1, c.entries.filter { it.key != x[i] && (it.value.x - p.x).let { d -> d * d } + (it.value.y - p.y).let { d -> d * d } < 1.7f }.random(r).key.toString()) }
                1 -> x.removeRange(i, i + 1); 2 -> x.substring(0, i) + x[i] + x.substring(i); else -> x.substring(0, i) + x[i + 1] + x[i] + x.substring(i + 2)
            }
            if (y.length < 3) continue
            all++; type(y, lang, lang, 0.15f, r)!!.let { (t, p) -> if (read(t, p, lang) != null) alarm++ }
        }
        return 100.0 * alarm / n
    }

    @Test fun aTypoIsNotAnotherLanguage() { for (l in listOf("he", "en")) slips(l).let { println("RATES typo $l ${"%.2f".format(it)}%"); assertTrue("$l $it", it < 1.5) } }

    @Test fun foundOftenAndHardlyEverByMistake() {
        for (l in listOf("he", "en")) for (noise in listOf(0.15f, 0.25f, 0.4f)) {
            val (f, x, a) = rates(l, noise)
            println("RATES meant $l noise $noise: found ${"%.1f".format(f)}% other word ${"%.1f".format(x)}% false alarm ${"%.2f".format(a)}%")
            if (noise < 0.3f) assertTrue("$l $noise found $f", f > 60)
            assertTrue("$l $noise false alarms $a", a < 0.6)
        }
    }
}
