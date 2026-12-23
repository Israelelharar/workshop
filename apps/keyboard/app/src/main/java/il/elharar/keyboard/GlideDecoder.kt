package il.elharar.keyboard

import android.graphics.PointF
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.ln

/**
 * Turns a finger path over the letter keys into ranked words.
 * Candidates are words whose first/last letters are near the path's ends; each is scored by comparing
 * the resampled path with the word's ideal key-to-key path, plus a check that every letter was passed near,
 * plus how likely the word is after the previous words. Not thread safe: make one per decoding.
 */
class GlideDecoder(
    private val centers: Map<Char, Pt>,
    private val keyWidth: Float,
    /** Also try Hebrew prefix letters + common words (only for the Hebrew layout). */
    private val prefixes: Boolean = centers.containsKey('ש') && centers.containsKey('ו'),
) {
    data class Pt(val x: Float, val y: Float)

    /** Key centers by [Lexicon.letterIndex]. */
    private val key = arrayOfNulls<Pt>(Lexicon.LETTERS).also { a -> for ((c, p) in centers) Lexicon.letterIndex(c).let { if (it >= 0) a[it] = p } }

    fun decode(path: List<PointF>, lex: Lexicon, user: UserDictionary?, limit: Int = 5, context: WordContext? = null): List<String> =
        decodePts(path.map { Pt(it.x, it.y) }, lex, user, limit, context)

    fun decodePts(raw: List<Pt>, lex: Lexicon, user: UserDictionary?, limit: Int = 5, context: WordContext? = null): List<String> {
        if (raw.size < 2 || centers.isEmpty()) return emptyList()
        val path = resample(raw, N)
        val dense = resample(raw, M)
        for (i in 0 until M) { dx[i] = dense[i].x; dy[i] = dense[i].y }
        for (i in 0 until N) { px[i] = path[i].x; py[i] = path[i].y }
        pathLen = length(dense)
        for (l in key.indices) key[l]?.let { k -> for (i in 0 until M) far[l * M + i] = hypot(dx[i] - k.x, dy[i] - k.y) / keyWidth }
        val starts = nearestKeys(raw.first(), 3).map { Lexicon.letterIndex(it) }.filter { it >= 0 }
        val ends = BooleanArray(Lexicon.LETTERS).also { e -> nearestKeys(raw.last(), 3).forEach { c -> Lexicon.letterIndex(c).let { if (it >= 0) e[it] = true } } }
        val best = HashMap<String, Double>()
        // Only the best few matter: a word whose shape is already worse than the last of them needs no name.
        var worst = Double.MAX_VALUE
        fun keep(w: String, total: Double) {
            val old = best[w]
            if (old != null && old <= total) return
            best[w] = total
            if (best.size > limit * 3) { val cut = best.values.sorted()[limit]; best.values.removeAll { it > cut }; worst = cut }
        }

        for (b in lex.buckets) for (f in starts) for (k in b.start[f] until b.start[f + 1]) {
            if (b.len == 0 || !ends[b.letters[(k + 1) * b.len - 1].toInt()]) continue
            val id = b.ids[k]
            val lp = context?.logP(id) ?: lex.logP(id).toDouble()
            val total = score(b.letters, k * b.len, b.len, -1, 0) - WORD_WEIGHT * lp
            if (total < worst) keep(lex.words[id], total)
        }
        val tmp = ByteArray(Lexicon.MAX_LEN + 1)
        user?.allWords()?.forEach { (w, cnt) ->
            val i = lex.indexOf(w)
            if (cnt < UserDictionary.TRUST_MIN && i < 0 || i >= 0 && lex.hidden(i)) return@forEach // a typo typed once is not a word
            val n = Lexicon.pack(w.lowercase(Locale.ROOT), tmp)
            if (n < 1 || tmp[0].toInt() !in starts || !ends[tmp[n - 1].toInt()]) return@forEach
            var lp = Suggester.USER_BASE + ln(1.0 + cnt)
            if (i >= 0) lp = maxOf(lp, context?.logP(i) ?: lex.logP(i).toDouble())
            if (context != null) lp = context.withHabit(w, lp)
            keep(w, score(tmp, 0, n, -1, 0) - WORD_WEIGHT * lp - OWN_BONUS)
        }
        // Hebrew prefix letters (ו ה ב ל מ ש כ, and common pairs like וה / שה): prefix + a common word,
        // since the word list can't hold every combination ("ובבית", "שהוא").
        if (prefixes) for (pre in PREFIXES) {
            val p0 = pre[0] - 'א'; val p1 = if (pre.length > 1) pre[1] - 'א' else 0
            if (p0 !in starts) continue
            for (n in 2..Lexicon.MAX_LEN - 2) {
                val b = lex.buckets[n]
                for (k in b.ids.indices) {
                    val id = b.ids[k]
                    if (id >= PREFIX_TOP || !ends[b.letters[(k + 1) * n - 1].toInt()]) continue // ids are in order of frequency
                    val total = score(b.letters, k * n, n, p0, if (pre.length > 1) p1 else -1) - WORD_WEIGHT * (lex.logP(id) - PREFIX_NAT * pre.length)
                    if (total < worst) { val full = pre + lex.words[id]; if (!best.containsKey(full) && !lex.contains(full)) keep(full, total) }
                }
            }
        }
        return best.entries.filter { it.value < NO / 2 }.sortedBy { it.value }.take(limit).map { it.key }
    }

    // Working space, reused for every word.
    private val dx = FloatArray(M); private val dy = FloatArray(M); private val px = FloatArray(N); private val py = FloatArray(N)
    private val far = FloatArray(Lexicon.LETTERS * M) // distance from each letter key to each path point, in key widths
    private var pathLen = 0f
    private val seq = IntArray(Lexicon.MAX_LEN + 3)
    private var cost = FloatArray(M); private var peak = FloatArray(M); private var cost2 = FloatArray(M); private var peak2 = FloatArray(M)

    /**
     * How badly the path fits the word at [o] ([len] packed letters), after optional prefix letters [p0], [p1]
     * (-1 = none). Lower is better; huge = it can't be this word.
     */
    private fun score(w: ByteArray, o: Int, len: Int, p0: Int, p1: Int): Double {
        var n = 0
        if (p0 >= 0) { seq[n++] = p0; if (p1 >= 0 && p1 != p0) seq[n++] = p1 }
        for (i in 0 until len) { val c = w[o + i].toInt(); if (key[c] == null) return NO; if (n == 0 || seq[n - 1] != c) seq[n++] = c }
        // Every letter must be passed close by, in order. Optimal monotonic alignment (dynamic programming):
        // letter k is matched to path point i >= the point of letter k-1; the first letter sits at the start
        // of the path and the last at its end.
        val inf = Float.MAX_VALUE / 4
        var a = seq[0] * M
        for (i in 0 until M) { val d = far[a + i]; cost[i] = d + i * START_SLACK; peak[i] = d }
        for (k in 1 until n) {
            a = seq[k] * M
            var bp = inf; var bm = 0f; var least = inf
            for (i in 0 until M) {
                if (cost[i] < bp) { bp = cost[i]; bm = peak[i] }
                val d = far[a + i]
                cost2[i] = bp + d; peak2[i] = if (bm > d) bm else d
                if (d < least) least = d
            }
            if (least > MAX_MISS) return NO // nowhere near this key
            val c = cost; cost = cost2; cost2 = c; val q = peak; peak = peak2; peak2 = q
        }
        // the last letter must be at (or very near) the end of the path
        var end = M - 1; var miss = inf
        for (i in M - 4 until M) { val v = cost[i] + (M - 1 - i) * START_SLACK; if (v < miss) { miss = v; end = i } }
        if (peak[end] > MAX_MISS) return NO
        // Same walk along the ideal path as the finger's: N equal steps.
        var total = 0f
        for (k in 1 until n) total += dist(key[seq[k - 1]]!!, key[seq[k]]!!)
        val step = total / (N - 1)
        var sum = 0f; var k = 1; var from = key[seq[0]]!!; var to = if (n > 1) key[seq[1]]!! else from
        var seg = dist(from, to); var done = 0f // length of the ideal path before this segment
        for (i in 0 until N) {
            val at = i * step
            while (at > done + seg && k < n - 1) { done += seg; k++; from = to; to = key[seq[k]]!!; seg = dist(from, to) }
            val t = if (seg > 0f) ((at - done) / seg).coerceIn(0f, 1f) else 0f
            sum += hypot(px[i] - (from.x + t * (to.x - from.x)), py[i] - (from.y + t * (to.y - from.y)))
        }
        // A long, winding path should not turn into a short word (and the other way round).
        return (sum / N / keyWidth + 0.6f * miss / n + LEN_WEIGHT * kotlin.math.abs(pathLen - total) / keyWidth).toDouble()
    }

    private fun dist(a: Pt, b: Pt) = hypot(a.x - b.x, a.y - b.y)
    private fun length(p: List<Pt>): Float { var s = 0f; for (i in 1 until p.size) s += dist(p[i - 1], p[i]); return s }

    private fun nearestKeys(p: Pt, n: Int): List<Char> =
        centers.entries.sortedBy { hypot(it.value.x - p.x, it.value.y - p.y) }
            .filterIndexed { i, e -> i == 0 || hypot(e.value.x - p.x, e.value.y - p.y) < keyWidth * 1.1f }
            .take(n).map { it.key }

    companion object {
        const val N = 32
        private const val M = 64
        private const val NO = 1e9
        /** Max distance (in key widths) between any letter and the path. */
        @JvmField var MAX_MISS = 1.25f
        /** Small cost per path point skipped before the first letter / after the last one. */
        @JvmField var START_SLACK = 0.04f
        @JvmField var LEN_WEIGHT = 0.06f
        /** How much one nat of word likelihood is worth against path misfit (key widths). */
        @JvmField var WORD_WEIGHT = 0.05
        @JvmField var OWN_BONUS = 0.1
        val PREFIXES = listOf("ו", "ה", "ב", "ל", "מ", "ש", "כ", "וה", "וב", "ול", "ומ", "וש", "שה", "מה", "כש", "שב", "של")
        /** How many of the most common words are tried after a prefix. */
        @JvmField var PREFIX_TOP = 3000
        @JvmField var PREFIX_NAT = 1.5

        fun resample(pts: List<Pt>, n: Int): List<Pt> {
            if (pts.size == 1) return List(n) { pts[0] }
            var total = 0f
            for (i in 1 until pts.size) total += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
            if (total == 0f) return List(n) { pts[0] }
            val step = total / (n - 1)
            val out = ArrayList<Pt>(n)
            out += pts[0]
            var acc = 0f
            var prev = pts[0]
            var i = 1
            while (i < pts.size && out.size < n) {
                val cur = pts[i]
                val d = hypot(cur.x - prev.x, cur.y - prev.y)
                if (acc + d >= step && d > 0) {
                    val t = (step - acc) / d
                    val q = Pt(prev.x + t * (cur.x - prev.x), prev.y + t * (cur.y - prev.y))
                    out += q; prev = q; acc = 0f
                } else { acc += d; prev = cur; i++ }
            }
            while (out.size < n) out += pts.last()
            return out
        }
    }
}
