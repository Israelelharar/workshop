package il.elharar.keyboard

import java.io.DataInputStream
import java.io.InputStream
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln

/**
 * Which word usually comes next: a small 3-word language model (how likely is each word after the previous one or two),
 * built by scripts/dict from public subtitles. Words are kept as their number in the [Lexicon] and probabilities as one
 * byte, so half a million word sequences take about 2 MB of memory and load in a few milliseconds.
 *
 * Only sequences that say something the plain word frequency doesn't are stored; for anything else
 * P(word | context) = "leftover" of the context * P(word).
 */
class NextWords private constructor(
    val lex: Lexicon,
    /** Previous word -> its followers: ids of the previous words (sorted), where each list starts, leftover. */
    private val ctx1: IntArray, private val at1: IntArray, private val rest1: ByteArray, private val w1: CharArray, private val p1: ByteArray,
    /** Two previous words (older shl 16 or newer), same layout. */
    private val ctx2: LongArray, private val at2: IntArray, private val rest2: ByteArray, private val w2: CharArray, private val p2: ByteArray,
) {
    val size get() = ctx1.size

    /** What may follow [prev] (and [prev2] before it). [START] = the beginning of a sentence. */
    fun after(prev2: String?, prev: String?): Following {
        val b = id(prev)
        val i = if (b < 0) -1 else ctx1.binarySearch(b)
        if (i < 0) return Following.NONE
        val base = -(rest1[i].toInt() and 255) / STEP
        val from = at1[i]; val n = at1[i + 1] - from
        val a = id(prev2)
        val j = if (a < 0) -1 else ctx2.binarySearch((a.toLong() shl 16) or b.toLong())
        if (j < 0) return Following(IntArray(n) { w1[from + it].code }, FloatArray(n) { -(p1[from + it].toInt() and 255) / STEP }, base)
        // Two known words before: their followers, and for the rest what follows the last word alone.
        val base2 = -(rest2[j].toInt() and 255) / STEP
        val f2 = at2[j]; val e2 = at2[j + 1]
        val ids = IntArray(n + e2 - f2); val lp = FloatArray(ids.size)
        var x = from; var y = f2; var k = 0
        while (x < from + n || y < e2) {
            val wx = if (x < from + n) w1[x].code else Int.MAX_VALUE
            val wy = if (y < e2) w2[y].code else Int.MAX_VALUE
            if (wy <= wx) { ids[k] = wy; lp[k++] = -(p2[y].toInt() and 255) / STEP; if (wx == wy) x++; y++ }
            else { ids[k] = wx; lp[k++] = base2 - (p1[x].toInt() and 255) / STEP; x++ }
        }
        return Following(ids.copyOf(k), lp.copyOf(k), base + base2)
    }

    private fun id(w: String?): Int = when (w) { null -> -1; START -> START_ID; else -> lex.indexOf(w) }

    /** The most likely followers of [prev] as (word, probability in 1/1000). */
    fun next(prev: String, limit: Int = 8): List<Pair<String, Int>> = after(null, prev).let { f ->
        f.ids.indices.sortedByDescending { f.logP[it] }.take(limit).map { lex.words[f.ids[it]] to Math.round(1000 * exp(f.logP[it])) }
    }

    /** Followers of one context: word numbers (sorted) with ln P, and ln of the leftover factor for every other word. */
    class Following(val ids: IntArray, val logP: FloatArray, val base: Float) {
        companion object { val NONE = Following(IntArray(0), FloatArray(0), 0f) }
    }

    companion object {
        /** Stands for "a sentence starts here" as the previous word. */
        const val START = "\u0002"
        private const val START_ID = 0xFFFE
        /** Stored probabilities are -8 * ln P. */
        private const val STEP = 8f
        val EMPTY = NextWords(Lexicon.EMPTY, IntArray(0), IntArray(1), ByteArray(0), CharArray(0), ByteArray(0), LongArray(0), IntArray(1), ByteArray(0), CharArray(0), ByteArray(0))

        /** Reads *_next.bin. Its word numbers only fit the word list it was built with: any other list gives [EMPTY]. */
        fun load(input: InputStream, lex: Lexicon): NextWords {
            val d = DataInputStream(input)
            if (d.readInt() != 0x4C4D3200 || d.readInt() != lex.checksum()) return EMPTY
            val nc1 = d.readInt(); val n1 = d.readInt(); val nc2 = d.readInt(); val n2 = d.readInt()
            val b = d.readBytes()
            var p = 0
            fun num(): Long { var x = 0L; var s = 0; while (true) { val c = b[p++].toInt(); x = x or ((c and 127).toLong() shl s); if (c >= 0) return x; s += 7 } }
            fun starts(nc: Int) = IntArray(nc + 1).also { for (i in 0 until nc) it[i + 1] = it[i] + num().toInt() }
            fun bytes(n: Int) = b.copyOfRange(p, p + n).also { p += n }
            fun ids(at: IntArray, n: Int) = CharArray(n).also { for (i in 0 until at.size - 1) { var w = -1; for (k in at[i] until at[i + 1]) { w += num().toInt() + 1; it[k] = w.toChar() } } }
            val c1 = IntArray(nc1).also { var w = -1; for (i in 0 until nc1) { w += num().toInt() + 1; it[i] = w } }
            val at1 = starts(nc1); val r1 = bytes(nc1); val w1 = ids(at1, n1); val p1 = bytes(n1)
            val c2 = LongArray(nc2).also { var w = -1L; for (i in 0 until nc2) { w += num() + 1; it[i] = w } }
            val at2 = starts(nc2); val r2 = bytes(nc2); val w2 = ids(at2, n2); val p2 = bytes(n2)
            return NextWords(lex, c1, at1, r1, w1, p1, c2, at2, r2, w2, p2)
        }

        /** A tiny model from counts, for tests. */
        fun of(vararg e: Pair<String, List<Pair<String, Int>>>): NextWords {
            val words = (e.map { it.first } + e.flatMap { x -> x.second.map { it.first } }).distinct()
            val lex = Lexicon.of(*words.map { it to 100 }.toTypedArray())
            val by = e.sortedBy { lex.indexOf(it.first) }
            val at = IntArray(e.size + 1); val w = ArrayList<Int>(); val p = ArrayList<Byte>()
            by.forEachIndexed { i, (_, l) ->
                val total = l.sumOf { it.second } + 1.0
                l.sortedBy { lex.indexOf(it.first) }.forEach { (x, c) -> w += lex.indexOf(x); p += Math.round(-STEP * ln(c / total)).toInt().toByte() }
                at[i + 1] = w.size
            }
            return NextWords(lex, IntArray(e.size) { lex.indexOf(by[it].first) }, at, ByteArray(e.size) { 8 }, CharArray(w.size) { w[it].toChar() }, p.toByteArray(),
                LongArray(0), IntArray(1), ByteArray(0), CharArray(0), ByteArray(0))
        }
    }
}

/**
 * Everything known about the word being typed before its first letter: the built-in model plus the user's own habits.
 * One is made per word (the previous words don't change while a word is typed) and answers ln P(word) quickly.
 */
class WordContext(val lex: Lexicon, model: NextWords, prev2: String?, prev: String?, userNext: List<Pair<String, Int>>) {
    private val ids: IntArray; private val logP: FloatArray
    private val base: Float
    /** Some built-in statistics exist for the previous word. */
    val known: Boolean
    /** lowercase word -> how often the user typed it after [prev], as a share. */
    private val habit = HashMap<String, Double>()
    private val habitWeight: Double

    init {
        val f = model.after(prev2, prev)
        if (model.lex === lex) { ids = f.ids; logP = f.logP; base = f.base }
        else { // a model over another word list (tests): translate
            val m = f.ids.indices.map { lex.indexOf(model.lex.words[f.ids[it]]) to f.logP[it] }.filter { it.first >= 0 }.sortedBy { it.first }
            ids = IntArray(m.size) { m[it].first }; logP = FloatArray(m.size) { m[it].second }; base = f.base
        }
        known = ids.isNotEmpty()
        val n = userNext.sumOf { it.second }
        for ((w, c) in userNext) habit.merge(w.lowercase(Locale.ROOT), c.toDouble() / n, Double::plus)
        habitWeight = n / (n + HABIT_HALF)
    }

    /** ln P of word number [i] here (habits not included). */
    fun logP(i: Int): Double {
        val k = ids.binarySearch(i)
        return if (k >= 0) logP[k].toDouble() else (base + lex.logP(i)).toDouble()
    }

    /** Is word [i] one the model really saw here? */
    fun lists(i: Int) = ids.binarySearch(i) >= 0

    /** ln P of a word that isn't in the list and is worth [own] by itself. */
    fun unseen(own: Double) = own + base

    /** Mixes in how often the user typed [w] after the previous word. */
    fun withHabit(w: String, lp: Double): Double {
        if (habit.isEmpty()) return lp
        val h = habit[w.lowercase(Locale.ROOT)] ?: 0.0
        return ln((1 - habitWeight) * exp(lp) + habitWeight * h)
    }

    /** Calls [f] for each word the model lists after the previous words. */
    inline fun each(f: (Int, Double) -> Unit) { for (k in 0 until count()) f(idAt(k), logPAt(k)) }
    fun count() = ids.size
    fun idAt(k: Int) = ids[k]
    fun logPAt(k: Int) = logP[k].toDouble()

    /** ln P that the word starts with [prefix] (lowercase): decides between two keys while typing. */
    fun prefixLogP(prefix: String): Double {
        var p = exp(base.toDouble()) * lex.prefixP(prefix)
        for (k in ids.indices) if (lex.key(ids[k]).startsWith(prefix)) p += exp(logP[k].toDouble()) - exp((base + lex.logP(ids[k])).toDouble())
        if (habitWeight > 0) { p *= 1 - habitWeight; for ((w, h) in habit) if (w.startsWith(prefix)) p += habitWeight * h }
        return ln(maxOf(p, 1e-9))
    }

    companion object { private const val HABIT_HALF = 3.0 }
}
