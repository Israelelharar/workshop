package il.elharar.keyboard

import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.util.Locale

/** Read-only frequency word list (word \t freq 1..254, "!" = never suggest), sorted for fast prefix lookup. */
class Lexicon private constructor(val words: Array<String>, val freqs: IntArray, private val hide: BooleanArray?, /** Valid but too rare to suggest. */ val rare: WordSet? = null) {
    private val keys: Array<String> = Array(words.size) { words[it].lowercase(Locale.ROOT) }
    private val order: IntArray = keys.indices.sortedWith { a, b -> keys[a].compareTo(keys[b]) }.toIntArray()
    private val sorted: Array<String> = Array(order.size) { keys[order[it]] }

    /** Index of [word] (case-insensitive; the most frequent spelling if several), or -1. Binary search - no hash table. */
    fun indexOf(word: String): Int {
        val k = word.lowercase(Locale.ROOT)
        val lo = lower(k)
        return if (lo < sorted.size && sorted[lo] == k) order[lo] else -1 // stable sort: equal keys keep file order
    }

    /** First position in [sorted] that isn't before [x]. */
    private fun lower(x: String): Int {
        var lo = 0; var hi = sorted.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (sorted[mid] < x) lo = mid + 1 else hi = mid }
        return lo
    }

    /** Words written with geresh/gershayim, keyed without the marks: "צהל" -> "צה\"ל". */
    private val marked = HashMap<String, Int>().also { m ->
        for (i in keys.indices) if (keys[i].any { it in MARKS }) m.putIfAbsent(stripMarks(keys[i]), i)
    }

    val size get() = words.size

    /** The marked spelling of [typed] if it is a known acronym / geresh word typed without marks. */
    fun marked(typed: String): Pair<String, Int>? =
        marked[stripMarks(typed.lowercase(Locale.ROOT))]?.let { words[it] to freqs[it] }

    /** How many words start with [prefix] (case-insensitive). Two binary searches, no scanning. */
    fun prefixCount(prefix: String): Int {
        val p = prefix.lowercase(Locale.ROOT)
        return lower(p + '\uFFFF') - lower(p)
    }
    fun freq(word: String): Int = indexOf(word).let { if (it < 0) 0 else freqs[it] }
    fun contains(word: String) = indexOf(word) >= 0
    /** Canonical spelling (e.g. "I'm" for "im" is not done here; only case: "i" -> "I"). */
    fun canonical(word: String): String? = indexOf(word).let { if (it < 0) null else words[it] }

    /** An offensive word: known (never "corrected"), but only the user can type it - it is never offered. */
    fun hidden(i: Int) = hide != null && hide[i]
    fun hidden(word: String) = hide != null && indexOf(word).let { it >= 0 && hide[it] }

    // ---- probabilities ----

    private val logTotal: Float = run { var s = 0.0; for (f in freqs) s += kotlin.math.exp((f - 254) / F_PER_NAT); maxOf(kotlin.math.ln(maxOf(s, 1.0)).toFloat(), 3f) } // (a handful of words is not a whole language)
    /** ln of how often word [i] is used, among all words. */
    fun logP(i: Int): Float = ((freqs[i] - 254) / F_PER_NAT).toFloat() - logTotal
    /** Running sum of word probabilities in alphabetical order. */
    private val running = IntArray(order.size + 1).also { r -> var s = 0.0; for (i in order.indices) { s += kotlin.math.exp(logP(order[i]).toDouble()); r[i + 1] = (s * RUNNING).toInt() } }
    /** How likely a word is to start with [prefix] (lowercase). Two binary searches. */
    fun prefixP(prefix: String): Double = (running[lower(prefix + '\uFFFF')] - running[lower(prefix)]) / RUNNING

    /** Identifies this exact list (the next-word model refers to words by number). */
    fun checksum(): Int { var h = 0; for (w in words) h = h * 31 + w.hashCode(); return h }

    /** Up to [limit] words starting with [prefix] (case-insensitive), most frequent first. */
    fun prefix(prefix: String, limit: Int): List<Pair<String, Int>> = prefixIds(prefix.lowercase(Locale.ROOT), limit).map { words[it] to freqs[it] }

    /** Same, as word numbers; [p] is lowercase. */
    fun prefixIds(p: String, limit: Int): List<Int> {
        if (limit <= 0) return emptyList()
        if (p.length == 1 && limit <= FIRST_TOP) firstTop[p[0]]?.let { return it.take(limit) }
        val best = ArrayList<Int>(limit + 1)
        var i = lower(p)
        while (i < sorted.size && sorted[i].startsWith(p)) {
            val wi = order[i]
            val f = freqs[wi]
            if ((best.size < limit || f > freqs[best[best.size - 1]]) && !hidden(wi)) {
                var pos = best.size
                while (pos > 0 && freqs[best[pos - 1]] < f) pos--
                best.add(pos, wi)
                if (best.size > limit) best.removeAt(best.size - 1)
            }
            i++
        }
        return best
    }

    /** The most frequent words for each first letter (a one-letter prefix has thousands of matches). */
    private val firstTop: Map<Char, List<Int>> by lazy {
        val m = HashMap<Char, MutableList<Int>>()
        for (i in keys.indices) { val k = keys[i]; if (k.isNotEmpty() && !hidden(i)) m.getOrPut(k[0]) { ArrayList() }.add(i) }
        m.mapValues { (_, idx) -> idx.sortedByDescending { freqs[it] }.take(FIRST_TOP) }
    }

    /** Lowercase form of word [i] (the same index as [words]). */
    fun key(i: Int): String = keys[i]

    /** What words in this list look like, letter by letter. Built lazily. */
    val chars: CharModel by lazy { CharModel.train(keys) }

    /**
     * All words of one length packed letter after letter (marks like geresh left out), grouped by first letter: every
     * word can be compared with the touches in one straight pass over a byte array.
     */
    class Bucket(val len: Int, val ids: IntArray, val letters: ByteArray, /** where the words of each first letter start */ val start: IntArray)

    /** By word length (0..[MAX_LEN]). Offensive words are left out: nothing is ever corrected into them. */
    val buckets: Array<Bucket> by lazy {
        val by = Array(MAX_LEN + 1) { ArrayList<Int>() }
        val tmp = ByteArray(MAX_LEN + 1)
        for (i in keys.indices) { val n = pack(keys[i], tmp); if (n in 1..MAX_LEN && !hidden(i)) by[n].add(i) }
        Array(MAX_LEN + 1) { n ->
            val ids = by[n].sortedBy { pack(keys[it], tmp); tmp[0].toInt() }.toIntArray()
            val l = ByteArray(ids.size * n); val start = IntArray(LETTERS + 1)
            for (k in ids.indices) { pack(keys[ids[k]], tmp); System.arraycopy(tmp, 0, l, k * n, n); start[tmp[0] + 1]++ }
            for (c in 0 until LETTERS) start[c + 1] += start[c]
            Bucket(n, ids, l, start)
        }
    }

    companion object {
        /** Frequency units per nat: the word lists store log-frequency, the most common word = 254. */
        const val F_PER_NAT = 20.0
        private const val RUNNING = 2e9
        const val LETTERS = 27 + 26
        const val MAX_LEN = 20
        /** Hebrew letters (with finals) 0..26, English 27..52, anything else -1. */
        fun letterIndex(c: Char): Int = when (c) { in 'א'..'ת' -> c - 'א'; in 'a'..'z' -> 27 + (c - 'a'); else -> -1 }
        /** Letters of [w] (lowercase) without marks into [out]; returns how many, or -1 if it has anything else / is too long. */
        fun pack(w: String, out: ByteArray): Int {
            var n = 0
            for (c in w) {
                if (c in MARKS) continue
                val i = letterIndex(c); if (i < 0 || n >= MAX_LEN) return -1
                out[n++] = i.toByte()
            }
            return n
        }

        fun load(input: InputStream, rare: InputStream? = null): Lexicon {
            val w = ArrayList<String>(70000); var fr = IntArray(70000)
            var hide: java.util.BitSet? = null
            BufferedReader(InputStreamReader(input, Charsets.UTF_8), 1 shl 16).useLines { lines ->
                lines.forEach { line ->
                    val tab = line.indexOf('\t')
                    if (tab > 0) {
                        var e = line.length
                        if (line[e - 1] == '!') { e--; hide = (hide ?: java.util.BitSet()).also { it.set(w.size) } }
                        if (w.size == fr.size) fr = fr.copyOf(fr.size * 2)
                        fr[w.size] = line.substring(tab + 1, e).trim().toIntOrNull() ?: 1
                        w += line.substring(0, tab)
                    }
                }
            }
            return Lexicon(w.toTypedArray(), fr.copyOf(w.size), hide?.let { b -> BooleanArray(w.size) { b.get(it) } }, rare?.let { WordSet.load(it) })
        }
        const val MARKS = "'\"׳״’"
        fun stripMarks(s: String) = s.filter { it !in MARKS }
        const val FIRST_TOP = 24
        fun of(vararg pairs: Pair<String, Int>) = Lexicon(pairs.map { it.first }.toTypedArray(), pairs.map { it.second }.toIntArray(), null)
        val EMPTY = of()
    }
}

/**
 * "Is this a real word?" for some 150,000 rare words and inflections in about 1 byte each (a Bloom filter: it may say
 * yes for 2% of other strings). They are never suggested; knowing them keeps autocorrect from "fixing" them.
 */
class WordSet private constructor(private val bits: Int, private val hashes: Int, private val b: ByteArray) {
    fun has(w: String): Boolean {
        var x = -0x340d631b7bdddcdbL
        for (c in w) x = (x xor c.code.toLong()) * 0x100000001b3L
        x = x xor (x ushr 33); x *= -0xae502812aa7333L; x = x xor (x ushr 33)
        val step = (x ushr 32) or 1; var p = x and 0xffffffffL
        repeat(hashes) {
            val i = (p % bits).toInt()
            if (b[i shr 3].toInt() shr (i and 7) and 1 == 0) return false
            p = (p + step) and 0xffffffffL
        }
        return true
    }

    companion object {
        fun load(input: InputStream): WordSet = java.io.DataInputStream(input).let { d -> WordSet(d.readInt(), d.readInt(), d.readBytes()) }
    }
}

/** Words the user typed, plus which word followed which (next-word prediction). Local file only. */
class UserDictionary(private val file: File?, val maxWords: Int = 2000, val maxPairs: Int = 4000) {
    private val counts = LinkedHashMap<String, Int>()
    private val pairs = LinkedHashMap<String, Int>() // "prev\u0001next" -> count
    @Volatile var dirty = false; private set
    /** Changes whenever the words or pairs change (for caches). */
    @Volatile var version = 0; private set
    private fun changed() { dirty = true; version++ }

    init { load() }

    @Synchronized fun count(word: String) = counts[word] ?: 0
    @Synchronized fun contains(word: String) = counts.containsKey(word)

    /** lowercase -> stored spelling; rebuilt lazily after any change. */
    private var lowerIndex: HashMap<String, String>? = null
    private fun index(): HashMap<String, String> = lowerIndex ?: HashMap<String, String>(counts.size * 2).also { m ->
        for (k in counts.keys) m[k.lowercase(Locale.ROOT)] = k
        lowerIndex = m
    }
    /** The stored spelling of [word] ignoring case ("london" -> "London"), or null. */
    @Synchronized fun canonical(word: String): String? = index()[word.lowercase(Locale.ROOT)]
    /** Count ignoring case. */
    @Synchronized fun countCI(word: String): Int = canonical(word)?.let { counts[it] } ?: 0
    @Synchronized fun size() = counts.size

    @Synchronized fun learn(word: String, prev: String?) {
        if (!isLearnable(word)) return
        lowerIndex = null
        counts[word] = (counts.remove(word) ?: 0) + 1 // re-insert: most recent at the end
        if (counts.size > maxWords) evict(counts, maxWords)
        if (prev != null && isLearnable(prev)) {
            val k = prev + "\u0001" + word
            pairs[k] = (pairs.remove(k) ?: 0) + 1
            if (pairs.size > maxPairs) evict(pairs, maxPairs)
        }
        changed()
    }

    /** The user kept this word on purpose (tapped it, or undid its autocorrect): trust it right away. */
    @Synchronized fun keep(word: String, prev: String?) {
        if (!isLearnable(word)) return
        learn(word, prev)
        if ((counts[word] ?: 0) < TRUST_MIN) { counts[word] = TRUST_MIN; changed() }
    }

    @Synchronized fun forget(word: String) {
        lowerIndex = null
        counts.remove(word)
        pairs.keys.removeAll { it.startsWith(word + "\u0001") || it.endsWith("\u0001" + word) }
        changed()
    }

    fun clear() { synchronized(this) { lowerIndex = null; counts.clear(); pairs.clear(); changed() }; save(force = true) } // (not locked: see save)

    @Synchronized fun prefix(prefix: String, limit: Int): List<Pair<String, Int>> {
        val p = prefix.lowercase(Locale.ROOT)
        return counts.entries.filter { it.key.lowercase(Locale.ROOT).startsWith(p) }
            .sortedByDescending { it.value }.take(limit).map { it.key to it.value }
    }

    @Synchronized fun next(prev: String, limit: Int): List<Pair<String, Int>> {
        val pre = prev + "\u0001"
        return pairs.entries.filter { it.key.startsWith(pre) }.sortedByDescending { it.value }.take(limit)
            .map { it.key.substring(pre.length) to it.value }
    }

    @Synchronized fun allWords(): List<Pair<String, Int>> = counts.entries.map { it.key to it.value }

    private fun evict(m: LinkedHashMap<String, Int>, max: Int) {
        // Drop the least used among the oldest quarter.
        while (m.size > max) {
            val oldest = m.entries.take(maxOf(1, m.size / 4))
            val victim = oldest.minByOrNull { it.value }!!.key
            m.remove(victim)
        }
    }

    /** Same text format as the file: "w\tword\tcount" and "p\tprev\tnext\tcount" lines. */
    @Synchronized fun exportText(): String {
        val sb = StringBuilder()
        counts.forEach { (w, c) -> sb.append("w\t").append(w).append('\t').append(c).append('\n') }
        pairs.forEach { (k, c) -> val p = k.split('\u0001'); sb.append("p\t").append(p[0]).append('\t').append(p[1]).append('\t').append(c).append('\n') }
        return sb.toString()
    }

    /** Merges a backup (keeps the higher count). Returns how many words were added or raised. */
    @Synchronized fun importText(text: String): Int {
        lowerIndex = null
        var n = 0
        text.lineSequence().forEach { line ->
            val p = line.split('\t')
            when {
                p.size == 3 && p[0] == "w" && isLearnable(p[1]) -> {
                    val c = p[2].toIntOrNull() ?: 1
                    if (c > (counts[p[1]] ?: 0)) { counts[p[1]] = c; n++ }
                }
                p.size == 4 && p[0] == "p" && isLearnable(p[1]) && isLearnable(p[2]) -> {
                    val k = p[1] + "\u0001" + p[2]; val c = p[3].toIntOrNull() ?: 1
                    if (c > (pairs[k] ?: 0)) pairs[k] = c
                }
            }
        }
        if (counts.size > maxWords) evict(counts, maxWords)
        if (pairs.size > maxPairs) evict(pairs, maxPairs)
        changed()
        return n
    }

    /** Re-reads the file (after settings changed it). */
    @Synchronized fun reload() { lowerIndex = null; counts.clear(); pairs.clear(); load(); changed(); dirty = false }

    /** File time when this instance last read or wrote the file; another writer changing it means our copy is stale. */
    @Volatile private var syncedStamp = 0L

    /**
     * Writes the file. Several writers exist (the keyboard, and Settings for clear / import), so writes are serialized
     * process-wide, and a stale copy never overwrites a newer file (unless [force], used by clear()).
     */
    fun save(force: Boolean = false) {
        val f = file ?: return
        // The words are locked only while they are read, not while the file is written: a key never waits for the storage.
        synchronized(FILE_LOCK) {
            try {
                if (!force && f.isFile && syncedStamp != 0L && f.lastModified() != syncedStamp) return // someone else wrote it
                val tmp = File(f.path + ".tmp." + Thread.currentThread().id)
                val text = synchronized(this) { dirty = false; exportText() }
                if (try { tmp.writeText(text); tmp.renameTo(f) } catch (_: Exception) { false }) syncedStamp = f.lastModified()
                else { dirty = true; tmp.delete() }
            } catch (_: Exception) { }
        }
    }

    private fun load() {
        val f = file ?: return
        if (!f.isFile) return
        syncedStamp = f.lastModified()
        try {
            f.forEachLine { line ->
                val p = line.split('\t')
                when {
                    p.size == 3 && p[0] == "w" -> counts[p[1]] = p[2].toIntOrNull() ?: 1
                    p.size == 4 && p[0] == "p" -> pairs[p[1] + "\u0001" + p[2]] = p[3].toIntOrNull() ?: 1
                }
            }
        } catch (_: Exception) { }
    }

    companion object {
        private val FILE_LOCK = Any()
        /**
         * A learned word that is not in the dictionary counts as a word (blocks autocorrect, gets suggested) only after
         * it was typed this many times, or kept on purpose: a typo that slipped through once must not become "known".
         */
        const val TRUST_MIN = 2
        private val WORD = Regex("[\\p{L}]+(['\"׳״][\\p{L}]+)?'?")
        fun isLearnable(w: String) = w.length in 2..30 && WORD.matches(w) && !w.any { it.isDigit() }
    }
}

/**
 * What words look like: a letter-trigram model trained on the word list (each word once, so rare forms count).
 * Tells a typo ("שנכטן") from a real word the lists don't hold ("נשאלה").
 */
class CharModel private constructor(private val index: IntArray, private val v: Int, private val tri: IntArray, private val bi: IntArray, private val uni: IntArray) {
    private val triCtx = IntArray(v * v).also { c -> for (i in tri.indices) c[i / v] += tri[i] }
    private val biCtx = IntArray(v).also { c -> for (i in bi.indices) c[i / v] += bi[i] }
    private val total = uni.sum()

    private fun sym(c: Char): Int = if (c.code < index.size) index[c.code].let { if (it < 0) v - 1 else it } else v - 1

    /** Log-probability of [w] as a word (start and end included). */
    fun logProb(w: String): Double {
        var a = 0; var b = 0; var lp = 0.0
        for (i in 0..w.length) {
            val c = if (i == w.length) 0 else sym(w[i])
            val pu = (uni[c] + 1.0) / (total + v)
            val pb = (bi[b * v + c] + K * pu) / (biCtx[b] + K)
            val pt = (tri[(a * v + b) * v + c] + K * pb) / (triCtx[a * v + b] + K)
            lp += kotlin.math.ln(pt)
            a = b; b = c
        }
        return lp
    }

    companion object {
        private const val K = 3.0
        fun train(words: Array<String>): CharModel {
            val freq = HashMap<Char, Int>()
            for (w in words) for (c in w) freq[c] = (freq[c] ?: 0) + 1
            val letters = freq.entries.filter { it.value >= 30 && it.key.code < 0x3000 }.sortedByDescending { it.value }.take(60).map { it.key }
            val index = IntArray((letters.maxOfOrNull { it.code } ?: 0) + 1) { -1 }
            letters.forEachIndexed { i, c -> index[c.code] = i + 1 } // 0 = word boundary, v-1 = anything else
            val v = letters.size + 2
            val tri = IntArray(v * v * v); val bi = IntArray(v * v); val uni = IntArray(v)
            for (w in words) {
                var a = 0; var b = 0
                for (i in 0..w.length) {
                    val c = if (i == w.length) 0 else w[i].let { ch -> if (ch.code < index.size && index[ch.code] >= 0) index[ch.code] else v - 1 }
                    tri[(a * v + b) * v + c]++; bi[b * v + c]++; uni[c]++
                    a = b; b = c
                }
            }
            return CharModel(index, v, tri, bi, uni)
        }
    }
}
