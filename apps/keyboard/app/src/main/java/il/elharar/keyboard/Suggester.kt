package il.elharar.keyboard

import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln

data class Suggestions(
    /** Ordered best-first. */
    val words: List<String>,
    /** Replacement to apply automatically on space, if any (may be two words: "מהקורה" -> "מה קורה"). */
    val autocorrect: String? = null,
    /** True if the typed word itself is a known word. */
    val typedIsKnown: Boolean = false,
)

/**
 * Where each letter of the typed word was touched (null = not a tap) and where the letter keys are, in key units;
 * [raw] = the letters actually under the finger (a near miss can be shown as its neighbor while typing).
 */
class TouchTrace(val points: List<GlideDecoder.Pt?>, val centers: Map<Char, GlideDecoder.Pt>, val raw: String? = null)

/**
 * Ranks completions and corrections. No network, no Android dependencies.
 *
 * Every candidate gets one score in nats (natural-log units): how likely the word is after the previous words
 * ([WordContext]) minus how unlikely the touches / the spelling slip would be if that word was meant.
 */
class Suggester(
    hebrew: Lexicon,
    english: Lexicon,
    val user: UserDictionary,
) {
    var hebrew: Lexicon = hebrew; set(v) { field = v; reset() }
    var english: Lexicon = english; set(v) { field = v; reset() }
    var useBuiltin = true; set(v) { if (field != v) { field = v; reset() } }
    var shortcuts: Map<String, String> = emptyMap()
    var hebrewNext: NextWords = NextWords.EMPTY; set(v) { field = v; reset() }
    var englishNext: NextWords = NextWords.EMPTY; set(v) { field = v; reset() }

    private fun nextWords(lang: String) = if (!useBuiltin) NextWords.EMPTY else if (lang == "en") englishNext else hebrewNext

    fun lexicon(lang: String) = if (useBuiltin) (if (lang == "en") english else hebrew) else Lexicon.EMPTY

    // ---- caches (one word at a time is typed: the context and the user's list only change between words) ----

    private var ctx: WordContext? = null
    private var ctxKey = ""
    private var mine: UserWords? = null
    private var mineKey = ""
    private fun reset() { ctx = null; mine = null }

    /** What is known before the first letter, given the previous words (null = unknown, [NextWords.START] = sentence start). */
    fun context(lang: String, prev2: String?, prev: String?): WordContext {
        val key = "$lang|${user.version}|$prev2|$prev"
        ctx?.let { if (key == ctxKey) return it }
        val habits = if (prev == null || prev == NextWords.START) emptyList() else user.next(prev, 60).filter { userCount(it.first, lang) > 0 }
        return WordContext(lexicon(lang), nextWords(lang), prev2, prev, habits).also { ctx = it; ctxKey = key }
    }

    /** The user's own trusted words of one language, packed like [Lexicon.Bucket]. */
    class UserWords(val words: Array<String>, /** lowercase */ val keys: Array<String>, val counts: IntArray, val inList: IntArray, val letters: Array<ByteArray>)

    private fun userWords(lang: String): UserWords {
        val key = "$lang|${user.version}"
        mine?.let { if (key == mineKey) return it }
        val lex = lexicon(lang); val en = lang == "en"; val tmp = ByteArray(Lexicon.MAX_LEN + 1)
        val w = ArrayList<String>(); val c = ArrayList<Int>(); val at = ArrayList<Int>(); val l = ArrayList<ByteArray>()
        for ((word, count) in user.allWords()) {
            val n = Lexicon.pack(word.lowercase(Locale.ROOT), tmp)
            if (n < 1 || (tmp[0] >= 27) != en) continue
            val i = lex.indexOf(word)
            if (i < 0 && count < UserDictionary.TRUST_MIN || i >= 0 && lex.hidden(i)) continue
            w += word; c += count; at += i; l += tmp.copyOf(n)
        }
        return UserWords(w.toTypedArray(), Array(w.size) { w[it].lowercase(Locale.ROOT) }, c.toIntArray(), at.toIntArray(), l.toTypedArray()).also { mine = it; mineKey = key }
    }

    /** ln P of a word the user typed [count] times, by itself. */
    private fun userLogP(count: Int) = USER_BASE + ln(1.0 + count)

    /** How natural it is that the next letter after [prefix] makes [prefix]: ln P, for touches between two keys. */
    fun prefixLogP(prefix: String, lang: String, prev2: String? = null, prev: String? = null): Double {
        val c = context(lang, prev2, prev)
        var p = exp(c.prefixLogP(prefix))
        val u = userWords(lang)
        for (i in u.words.indices) if (u.inList[i] < 0 && u.keys[i].startsWith(prefix)) p += exp(userLogP(u.counts[i]))
        // "ו" + "בבית": what is a word after Hebrew prefix letters is a possible word too.
        if (lang != "en") for ((pre, rest) in hebrewPrefixSplits(prefix)) p += exp(-PREFIX_NAT * pre.length) * c.lex.prefixP(rest)
        return ln(maxOf(p, 1e-9))
    }

    /** ln P that [word] (lowercase) is a whole word here, on the same scale as [prefixLogP]. */
    fun wordLogP(word: String, lang: String, prev2: String? = null, prev: String? = null): Double {
        val c = context(lang, prev2, prev)
        fun p(w: String): Double {
            val i = c.lex.indexOf(w); val n = userCount(w, lang)
            return maxOf(if (i >= 0) c.logP(i) else if (c.lex.rare?.has(w) == true) c.unseen(RARE_NAT) else -99.0, if (n > 0) userLogP(n) else -99.0)
        }
        var best = p(word)
        if (lang != "en") for ((pre, rest) in hebrewPrefixSplits(word)) best = maxOf(best, p(rest) - PREFIX_NAT * pre.length)
        return maxOf(best, WORD_FLOOR)
    }

    fun isKnown(word: String, lang: String): Boolean =
        isKnownExact(word, lang) || (lang != "en" && hebrewPrefixSplits(word).any { isKnownExact(it.second, lang) })

    private fun isKnownExact(word: String, lang: String): Boolean =
        userCount(word, lang) > 0 || lexicon(lang).contains(word)

    /** How often the user typed [w], counting a word outside the dictionary only once it is trusted (see TRUST_MIN). */
    fun userCount(w: String, lang: String): Int {
        val c = user.countCI(w)
        return if (c >= UserDictionary.TRUST_MIN || (c > 0 && lexicon(lang).contains(w))) c else 0
    }

    // ---- suggestions ----

    /** The best candidates so far, best first, each word once; plus the total weight of everything offered. */
    private class Top(val k: Int) {
        val words = ArrayList<String>(k + 1); val scores = ArrayList<Double>(k + 1); val near = ArrayList<Boolean>(k + 1)
        /** Sum of e^score of all candidates (also those that didn't make the list). */
        var total = 0.0
        fun offer(w: String, s: Double, isNear: Boolean = true) {
            total += exp(s)
            if (words.size == k && s <= scores[k - 1]) return
            val at = words.indexOf(w)
            if (at >= 0) { total -= exp(minOf(s, scores[at])); if (scores[at] >= s) return; words.removeAt(at); scores.removeAt(at); near.removeAt(at) }
            var pos = scores.size
            while (pos > 0 && scores[pos - 1] < s) pos--
            words.add(pos, w); scores.add(pos, s); near.add(pos, isNear)
            if (words.size > k) { words.removeAt(k); scores.removeAt(k); near.removeAt(k) }
        }
        /** Would a candidate with score [s] make the list? (Saves building its text when not.) */
        fun wants(s: Double) = words.size < k || s > scores[k - 1]
    }

    /**
     * @param prev the previous word ([NextWords.START] at the start of a sentence, null = unknown), [prev2] the one before.
     * @param trace where the letters were touched, if they were.
     */
    fun suggest(typed: String, lang: String, limit: Int = 3, prev: String? = null, trace: TouchTrace? = null, prev2: String? = null): Suggestions {
        if (typed.isEmpty()) return Suggestions(emptyList())
        val lex = lexicon(lang)
        val lower = typed.lowercase(Locale.ROOT)
        val c = context(lang, prev2, prev)
        val known = isKnown(typed, lang)
        val exact = isKnownExact(typed, lang)
        val touches = Touches.of(lower, trace, lang, if (!exact) C_SOUND else if (lower in CONFUSED) C_CONFUSED else C_SOUND_REAL)
        val fix = Top(FIX_LIST)
        if (touches != null) {
            findWords(touches, lang, c, fix)
            if (!exact) findTwoWords(lower, touches, lang, c, prev, fix)
        }

        val out = HashMap<String, Double>()
        fun add(w: String, s: Double) { if (s > (out[w] ?: Double.NEGATIVE_INFINITY)) out[w] = s }
        shortcuts[typed]?.let { add(it, 1000.0) }
        FIXES[lower]?.let { add(it, 900.0) }
        complete(lower, lang, c, touches) { w, s -> add(w, s) }
        for (i in fix.words.indices) add(fix.words[i], fix.scores[i])
        val ranked = out.entries.sortedByDescending { it.value }.map { matchCase(it.key, typed) }
            .filter { it != typed }.distinct().take(limit)
        return Suggestions(ranked, autocorrect(typed, lower, lang, c, exact, fix, trace), known)
    }

    /** Words that start with what was typed (or with what the touches may have meant). */
    private inline fun complete(lower: String, lang: String, c: WordContext, touches: Touches?, add: (String, Double) -> Unit) {
        val lex = c.lex
        val u = userWords(lang)
        for (i in u.words.indices) if (u.keys[i].startsWith(lower)) {
            val own = userLogP(u.counts[i])
            add(u.words[i], c.withHabit(u.words[i], maxOf(own + USER_LIFT, if (u.inList[i] >= 0) c.logP(u.inList[i]) else c.unseen(own))))
        }
        for (i in lex.prefixIds(lower, 12)) add(lex.words[i], c.logP(i))
        c.each { i, lp -> if (lex.key(i).startsWith(lower) && !lex.hidden(i)) add(lex.words[i], lp) }
        // Hebrew prefix letters (ו ה ב ל מ ש כ): complete the rest of the word, e.g. "וכשה" -> "וכשהוא".
        if (lang != "en") for ((pre, rest) in hebrewPrefixSplits(lower)) {
            for (i in lex.prefixIds(rest, 5)) add(pre + lex.words[i], c.unseen(lex.logP(i) - PREFIX_NAT * pre.length))
        }
        if (touches == null || touches.n < 2) return
        // Nearly the typed letters, going by where the finger landed.
        val top = Top(8)
        val n = touches.n; val cost = touches.cost
        for (len in n + 1..Lexicon.MAX_LEN) {
            val b = lex.buckets[len]
            for (first in 0 until Lexicon.LETTERS) {
                val c0 = cost[first]
                if (c0 > MAX_PREFIX) continue
                for (k in b.start[first] until b.start[first + 1]) {
                    var s = c0; var j = 1; val o = k * len
                    while (j < n) { s += cost[j * Lexicon.LETTERS + b.letters[o + j]]; if (s > MAX_PREFIX) break; j++ }
                    if (j < n || s <= 0f) continue
                    val score = lex.logP(b.ids[k]) - s.toDouble()
                    if (top.wants(score)) top.offer(lex.words[b.ids[k]], score)
                }
            }
        }
        for (i in top.words.indices) add(top.words[i], top.scores[i])
    }

    /** Whole words that explain the touches: any near misses, or near misses plus one slip (missing, extra, swapped letter). */
    private fun findWords(t: Touches, lang: String, c: WordContext, out: Top) {
        val lex = c.lex; val n = t.n
        val u = userWords(lang)
        fun offer(id: Int, cost: Float, near: Boolean) {
            val s = c.logP(id) - cost
            if (out.wants(s)) out.offer(lex.words[id], s, near) else out.total += exp(s)
        }
        for (len in maxOf(1, n - 1)..minOf(n + 1, Lexicon.MAX_LEN)) {
            val b = lex.buckets[len]
            if (len == n) for (first in 0 until Lexicon.LETTERS) {
                if (t.cost[first] > MAX_MISS) continue
                for (k in b.start[first] until b.start[first + 1]) { val s = t.direct(b.letters, k * len, 0); if (s <= MAX_MISS) offer(b.ids[k], s, true) }
            }
            if (n >= 2) for (k in b.ids.indices) { val s = t.oneSlip(b.letters, k * len, len); if (s <= MAX_SLIP) offer(b.ids[k], s, false) }
        }
        // Prefix letters + a word, when the list doesn't hold them together ("ובבית").
        if (lang != "en" && n >= 4) for (pre in PREFIXES) {
            if (n - pre.length < 2) continue
            var pc = 0f
            for (j in pre.indices) pc += t.cost[j * Lexicon.LETTERS + (pre[j] - 'א')]
            if (pc > MAX_PREFIX) continue
            val len = n - pre.length; val b = lex.buckets[len]; val at = pre.length * Lexicon.LETTERS
            for (first in 0 until 27) {
                if (t.cost[at + first] + pc > MAX_MISS) continue
                for (k in b.start[first] until b.start[first + 1]) {
                    val s = t.direct(b.letters, k * len, pre.length) + pc
                    if (s > MAX_MISS) continue
                    val score = c.unseen(lex.logP(b.ids[k]) - PREFIX_NAT * pre.length) - s
                    if (score < MIN_SCORE || !out.wants(score)) continue
                    val w = pre + lex.words[b.ids[k]]
                    if (!lex.contains(w)) out.offer(w, score, true)
                }
            }
        }
        for (i in u.words.indices) {
            val l = u.letters[i]
            if (l.size < n - 1 || l.size > n + 1) continue
            val direct = if (l.size == n) t.direct(l, 0, 0) else Float.MAX_VALUE
            val slip = if (n >= 2) t.oneSlip(l, 0, l.size) else Float.MAX_VALUE
            val cost = minOf(direct, slip)
            if (direct > MAX_MISS && slip > MAX_SLIP) continue
            val own = userLogP(u.counts[i])
            val listed = u.inList[i]
            val lp = c.withHabit(u.words[i], maxOf(own, if (listed >= 0) c.logP(listed) else -99.0))
            out.offer(if (listed >= 0) lex.words[listed] else u.words[i], lp - cost, direct <= slip)
        }
    }

    /** Two words with the space missing ("מהקורה"), or with a letter of the bottom row hit instead of it ("מהבקורה"). */
    private fun findTwoWords(lower: String, t: Touches, lang: String, c: WordContext, prev: String?, out: Top) {
        if (t.n < 4 || t.n != lower.length) return
        val lex = c.lex; val model = nextWords(lang)
        for (k in 2..t.n - 2) {
            val left = lex.indexOf(lower.substring(0, k))
            if (left < 0 || lex.hidden(left)) continue
            for (skip in 0..1) {
                if (t.n - k - skip < 2) break
                val cost = if (skip == 0) C_GLUE else t.spaceCost[k]
                if (cost > MAX_MISS) continue
                val right = lex.indexOf(lower.substring(k + skip))
                if (right < 0 || lex.hidden(right)) continue
                if (k == 2 && lex.logP(left) < SHORT_MIN || t.n - k - skip == 2 && lex.logP(right) < SHORT_MIN) continue // odd two-letter "words" fit anywhere
                val after = WordContext(lex, model, prev, lex.words[left], emptyList())
                // Words that never met before: more likely a compound the list doesn't have ("spacewalk").
                val s = c.logP(left) + after.logP(right) - cost - (if (after.lists(right)) 0f else C_NEVER_MET)
                if (out.wants(s)) out.offer(lex.words[left] + " " + lex.words[right], s, skip == 1)
            }
        }
    }

    /**
     * A second look at the end of the text when [word] was just finished (and kept): slips that only show now.
     * [text] ends with [word]; returns how the end of it should read: (number of characters to replace, new text).
     *  - "של.ום", "של ום": a period or space hit inside a word (or instead of a bottom-row letter: "מ ינה")
     *  - "מה.קורה": a period hit instead of the space, when these two words usually go together
     *    ([doubtful]: that touch was on the side of the space bar; then "מה/קורה" too)
     *  - "על תדאג" -> "אל תדאג": two words people mix up, when the next word decides
     * Hebrew only: a period between Latin letters is an address.
     */
    fun secondLook(text: String, word: String, lang: String, doubtful: Boolean = false): Pair<Int, String>? {
        if (lang == "en" || word.isEmpty() || !word.all { it in 'א'..'ת' } || !text.endsWith(word) || stretched(word)) return null
        val sep = text.length - word.length - 1
        if (sep < 1 || text[sep] != ' ' && text[sep] != '.' && !(text[sep] == '/' && doubtful)) return null
        var s = sep
        while (s > 0 && text[s - 1] in 'א'..'ת') s--
        val left = text.substring(s, sep)
        if (left.isEmpty() || s > 0 && !text[s - 1].isWhitespace()) return null
        val lex = lexicon(lang); val model = nextWords(lang)
        val (p2, p1) = TextTools.previousWords(text.substring(0, s))
        val c = WordContext(lex, model, p2, p1, emptyList())
        val l = lex.indexOf(left); val w = lex.indexOf(word)
        val realWord = if (word.length == 1) word[0] in "אהובלשכמ" else isKnown(word, lang) || word.length > 2 && lex.rare?.has(word) == true
        val realLeft = l >= 0 || isKnown(left, lang) || left.length > 2 && lex.rare?.has(left) == true
        if (!realWord || !realLeft) {
            if (text[sep] == '/') return null // לקוח/ות
            var best = -1; var bestP = JOIN_MIN
            for (x in if (text[sep] == '.') "_צתץ" else "_בהנמצ") {
                val i = lex.indexOf(if (x == '_') left + word else left + x + word)
                if (i >= 0 && !lex.hidden(i) && c.logP(i) - (if (x == '_') 0.0 else 1.0) > bestP) { best = i; bestP = c.logP(i) }
            }
            if (best >= 0) return text.length - s to lex.words[best]
        }
        if (l < 0 || w < 0) return null
        val after = WordContext(lex, model, p1, left, emptyList())
        if (text[sep] != ' ') {
            val gain = after.logP(w) - lex.logP(w)
            if (after.known && lex.logP(w) > -13 && (gain > PAIR_MIN && after.logP(w) > -5 || doubtful && gain > PAIR_DOUBTFUL)) return text.length - s to "$left $word"
            return null
        }
        val other = CONFUSED[left]?.let { lex.indexOf(it) } ?: -1
        if (other >= 0) {
            val gain = c.logP(other) + WordContext(lex, model, p1, lex.words[other], emptyList()).logP(w) - c.logP(l) - after.logP(w)
            if (gain > CONFUSED_MIN) return text.length - s to lex.words[other] + " " + word
        }
        return null
    }

    // ---- autocorrect ----

    private fun autocorrect(typed: String, lower: String, lang: String, c: WordContext, exact: Boolean, fix: Top, trace: TouchTrace?): String? {
        val lex = c.lex
        FIXES[lower]?.let { if (userCount(typed, lang) == 0) return matchCase(it, typed) }
        if (stretched(lower) || lower.length < 2) return null
        val traced = trace != null && trace.points.size == typed.length && trace.points.any { it != null }
        val raw = trace?.raw?.takeIf { it.length == typed.length }
        val best = fix.words.firstOrNull(); val bestScore = fix.scores.firstOrNull() ?: Double.NEGATIVE_INFINITY
        // Hebrew words don't end in a non-final כ/מ/נ/צ ("כנ" -> "כן"). Not פ: loanwords end in it (טרמפ, טיפ).
        if (lang != "en" && !exact && typed.length >= 2 && typed.last() in "כמנצ") {
            val f = typed.dropLast(1) + FINALS[typed.last()]
            if (isKnown(f, lang) && (best == null || best == f || !lex.contains(best))) return f
        }
        // Letters guessed between two keys while typing: if they led nowhere, go back to the keys really hit.
        val asTyped = if (raw != null && !exact) raw else typed
        val at = asTyped.lowercase(Locale.ROOT)
        if (best == null) return if (asTyped != typed) asTyped else null
        if (typed.any { it in Lexicon.MARKS }) return null // written with geresh on purpose
        if (exact) {
            if (lang == "en" && typed == lower) lex.canonical(typed)?.let { if (it != typed && userCount(typed, lang) == 0) return it } // london -> London
            // A real word, but another one fits what came before and where the finger landed far better.
            if (!traced || user.countCI(typed) >= UserDictionary.TRUST_MIN && !lex.contains(typed)) return null
            var j = 0
            while (j < fix.words.size && (!fix.near[j] || fix.words[j].equals(typed, true))) j++
            if (j == fix.words.size) return null
            val i = lex.indexOf(typed)
            // (if a letter was only our guess between two keys, the guess gets no such benefit of the doubt)
            val guessed = raw != null && raw != typed
            val other = exp(fix.scores[j] - if (guessed || CONFUSED[lower] == fix.words[j]) 0.0 else REAL_NAT)
            val own = exp(maxOf(if (i >= 0) c.logP(i) else -99.0, if (userCount(typed, lang) > 0) c.withHabit(typed, userLogP(user.countCI(typed))) else -99.0))
            return if (other / (other + own) >= (if (guessed) 0.5 else P_REAL)) matchCase(fix.words[j], typed) else null
        }
        // How likely is it that these letters were meant: a rare word, prefix letters + a word, or a name or slang the
        // lists don't have (more likely the more word-like it looks; impossible with a final letter in the middle).
        var own = if (lang == "en" || plausibleHebrew(at)) OOV_NAT + PLAUSIBLE_W * (if (lex.size > 1000) lex.chars.logProb(at) else -3.0 * at.length) else -99.0
        if (lex.rare?.has(at) == true) own = maxOf(own, RARE_NAT)
        if (lang != "en") for ((pre, rest) in hebrewPrefixSplits(at)) {
            val i = lex.indexOf(rest); val uc = userCount(rest, lang)
            val p = maxOf(if (i >= 0) lex.logP(i).toDouble() else if (lex.rare?.has(rest) == true) RARE_NAT else -99.0, if (uc > 0) userLogP(uc) else -99.0)
            own = maxOf(own, p - PREFIX_NAT * pre.length)
        }
        if (lang == "en") for (e in ENDINGS) if (at.length > e.length + 2 && at.endsWith(e)) {
            val i = lex.indexOf(at.dropLast(e.length)); if (i >= 0) own = maxOf(own, lex.logP(i) - ENDING_NAT)
        }
        val asIs = c.unseen(own)
        val p = exp(bestScore) / (fix.total + exp(asIs))
        if (bestScore > asIs && Lexicon.stripMarks(best).equals(at, true)) return matchCase(best, typed) // only the geresh is missing: צהל -> צה"ל
        val need = if (!traced) P_NO_TOUCH else if (fix.near[0]) P_AUTO else P_SLIP
        if (p >= need && !(typed.length <= 2 && !traced)) return matchCase(best, typed)
        return if (asTyped != typed) asTyped else null
    }

    /** "חחחח", "כןןן", "דייייי": three or more of the same letter in a row is always on purpose. */
    private fun stretched(w: String): Boolean {
        for (i in 2 until w.length) if (w[i] == w[i - 1] && w[i] == w[i - 2]) return true
        return false
    }

    /** Could [w] be a Hebrew word at all: final letters only at the end, and no regular כ/מ/נ/צ there (פ: loanwords). */
    private fun plausibleHebrew(w: String): Boolean {
        for (i in 0 until w.length - 1) if (w[i] in "ךםןףץ") return false
        return w.isEmpty() || w.last() !in "כמנצ"
    }

    /** Ways to read [w] as Hebrew prefix letters + a word: "ובבית" -> ("ו","בבית"), ("וב","בית"). Up to 3 letters. */
    fun hebrewPrefixSplits(w: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        var i = 0
        while (i < minOf(3, w.length - 2) && w[i] in HE_PREFIXES) {
            // ו only at the very start; ש/ה/ב/ל/מ/כ can follow
            if (w[i] == 'ו' && i > 0) break
            i++
            out += w.substring(0, i) to w.substring(i)
        }
        return out
    }

    /** Next-word predictions after a completed word: the user's own habits first, then common phrases. */
    fun predict(prev: String, limit: Int = 3, lang: String = "he", prev2: String? = null): List<String> {
        val c = context(lang, prev2, prev); val lex = c.lex
        val top = Top(limit + 2)
        val model = nextWords(lang)
        if (c.known) {
            c.each { i, lp -> if (!lex.hidden(i) && lex.key(i).length > 1) top.offer(lex.words[i], c.withHabit(lex.key(i), lp)) }
            for (i in 0 until minOf(20, lex.size)) if (!lex.hidden(i)) top.offer(lex.words[i], c.withHabit(lex.key(i), c.logP(i)))
        } else if (model.lex !== lex) model.next(prev, limit).forEach { (w, p) -> top.offer(w, c.withHabit(w, ln(p / 1000.0))) }
        for ((w, _) in user.next(prev, limit * 2)) if (userCount(w, lang) > 0 && !lex.hidden(w)) {
            val i = lex.indexOf(w); top.offer(w, c.withHabit(w, if (i >= 0) c.logP(i) else -20.0))
        }
        return top.words.take(limit)
    }

    /**
     * What each touch says: cost[i * LETTERS + letter] = how much worse (in nats) that letter explains touch i than the
     * typed letter does. Negative when another key is closer to where the finger landed (the typed letter was a guess
     * between keys). Without touch positions, a neighbor key is taken as a likely miss.
     */
    private class Touches(val n: Int, val cost: FloatArray, val typed: ByteArray, val extra: FloatArray, /** same for "it was the space bar" */ val spaceCost: FloatArray, val he: Boolean) {
        private val fwd = FloatArray(Lexicon.MAX_LEN + 3); private val bwd = FloatArray(Lexicon.MAX_LEN + 3)

        /** Cost of reading the touches from [skip] on as exactly the packed word at [o]. */
        fun direct(w: ByteArray, o: Int, skip: Int): Float {
            var s = 0f
            for (i in skip until n) { s += cost[i * Lexicon.LETTERS + w[o + i - skip]]; if (s > MAX_MISS) return Float.MAX_VALUE }
            return s
        }

        /** Cheapest reading of the touches as the word at [o] ([m] letters) with one letter missing, extra or two swapped. */
        fun oneSlip(w: ByteArray, o: Int, m: Int): Float {
            val need = if (m == n) n - 2 else minOf(m, n)
            var f = 0f; var kf = 0; val most = minOf(m, n)
            while (kf < most) { f += cost[kf * Lexicon.LETTERS + w[o + kf]]; if (f > SLIP_MISS) break; kf++; fwd[kf] = f }
            f = 0f; var kb = 0
            while (kb < most) { f += cost[(n - 1 - kb) * Lexicon.LETTERS + w[o + m - 1 - kb]]; if (f > SLIP_MISS) break; kb++; bwd[kb] = f }
            if (kf + kb < need) return Float.MAX_VALUE
            var best = Float.MAX_VALUE
            for (k in maxOf(0, need - kb)..minOf(kf, need)) {
                val rest = fwd[k] + bwd[need - k]
                val slip = when {
                    m > n -> missing(w[o + k].toInt(), if (k > 0) typed[k - 1].toInt() else -1)
                    m < n -> extra[k]
                    else -> cost[(k + 1) * Lexicon.LETTERS + w[o + k]] + cost[k * Lexicon.LETTERS + w[o + k + 1]] + C_SWAP
                }
                if (rest + slip < best) best = rest + slip
            }
            return best
        }

        /** A letter that wasn't typed; in Hebrew a missing ו / י (vowel letters) is especially common. */
        private fun missing(c: Int, before: Int) = if (c == before) C_MISS_DOUBLE else if (he && (c == VAV || c == YUD)) C_MISS_VOWEL else C_MISS

        companion object {
            private const val VAV = 'ו' - 'א'; private const val YUD = 'י' - 'א'

            fun of(word: String, trace: TouchTrace?, lang: String, sound: Float): Touches? {
                val he = lang != "en"
                val typed = ByteArray(Lexicon.MAX_LEN); val n = Lexicon.pack(word, typed)
                if (n < 1) return null
                val nl = Lexicon.LETTERS
                val from = if (he) 0 else 27; val to = if (he) 27 else nl
                val cost = FloatArray(n * nl) { Float.POSITIVE_INFINITY }
                val traced = trace != null && trace.points.size == word.length && trace.centers.isNotEmpty() && n == word.length
                val near = if (he) HE_NEAR else EN_NEAR
                val centers = arrayOfNulls<GlideDecoder.Pt>(nl)
                if (traced) for ((c, p) in trace!!.centers) Lexicon.letterIndex(c).let { if (it >= 0) centers[it] = p }
                // How carefully was this word typed? If every touch is near the middle of some key, one on another key
                // was hardly a miss; in a sloppy word it easily is.
                var spread = TAP_PRIOR * TAP_SIGMA * TAP_SIGMA; var axes = TAP_PRIOR
                if (traced) for (p in trace!!.points) if (p != null) {
                    var d = Float.MAX_VALUE
                    for (c in from until to) centers[c]?.let { d = minOf(d, (p.x - it.x) * (p.x - it.x) + (p.y - it.y) * (p.y - it.y)) }
                    spread += d; axes += 2
                }
                val inv = 1f / (2 * maxOf(spread / axes, TAP_MIN * TAP_MIN))
                val space = FloatArray(n) { Float.POSITIVE_INFINITY }
                val spaceY = if (traced) trace!!.centers.values.maxOf { it.y } + 1 else 0f
                for (i in 0 until n) {
                    val t = typed[i].toInt(); val row = i * nl
                    val p = if (traced) trace!!.points[i] else null
                    val tc = centers[t]
                    if (p != null && tc != null) {
                        val base = ((p.x - tc.x) * (p.x - tc.x) + (p.y - tc.y) * (p.y - tc.y)) * inv
                        val sx = (kotlin.math.abs(p.x - SPACE_X) - SPACE_HALF).coerceAtLeast(0f); val sy = spaceY - p.y
                        space[i] = (sx * sx + sy * sy) * inv - base
                        for (c in from until to) centers[c]?.let { k -> cost[row + c] = ((p.x - k.x) * (p.x - k.x) + (p.y - k.y) * (p.y - k.y)) * inv - base }
                    } else if (traced) cost[row + t] = 0f // not a tap (popup, accessibility): exactly what was meant
                    else { for (c in from until to) cost[row + c] = if (near[t * nl + c]) C_NEAR else C_FAR; cost[row + t] = 0f }
                    if (he) for (s in SPELL) { // the same sound, or a final letter's regular twin: a spelling slip, not a miss
                        val b = cost[row + s.b] + (if (s.final) C_FINAL else sound)
                        if (b < cost[row + s.a]) cost[row + s.a] = b
                    }
                }
                // An extra letter: doubled, or a neighbor of the letter next to it (the finger hit two keys)
                val extra = FloatArray(n) { i ->
                    val t = typed[i].toInt()
                    val a = if (i > 0) typed[i - 1].toInt() else -1; val b = if (i < n - 1) typed[i + 1].toInt() else -1
                    // Shrinking a short word to a 1-2 letter word (ישד -> יש) is rarely what was meant.
                    (if (t == a || t == b) C_DOUBLE else if (a >= 0 && near[a * nl + t] || b >= 0 && near[b * nl + t]) C_EXTRA_NEAR else C_EXTRA) + (if (n <= 3) 1.5f else 0f)
                }
                return Touches(n, cost, typed, extra, space, he)
            }
        }
    }

    private class Spell(val a: Int, val b: Int, val final: Boolean)

    private fun matchCase(w: String, typed: String): String {
        if (typed.isEmpty() || !typed[0].isUpperCase()) return w
        if (typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() }) return w.uppercase(Locale.ROOT)
        return w.replaceFirstChar { it.uppercase(Locale.ROOT) }
    }

    companion object {
        // Costs in nats: how unlikely each slip is (tuned on simulated typing of held-out conversations).
        @JvmField var C_FINAL = 0.3f
        @JvmField var C_SOUND = 5.0f
        /** Same, when the "misspelling" is itself a real word; and for the pairs people really do mix up. */
        @JvmField var C_SOUND_REAL = 7.5f
        @JvmField var C_CONFUSED = 3.0f
        @JvmField var C_NEAR = 1.8f
        @JvmField var C_FAR = 5.0f
        @JvmField var C_SWAP = 6.0f
        @JvmField var C_DOUBLE = 3.2f
        @JvmField var C_EXTRA_NEAR = 9.5f
        @JvmField var C_EXTRA = 11.0f
        @JvmField var C_MISS = 6.5f
        @JvmField var C_MISS_DOUBLE = 3.0f
        @JvmField var C_MISS_VOWEL = 6.0f
        /** ln P of a word the user typed once, by itself; and how much more useful own words are as completions. */
        @JvmField var USER_BASE = -7.7
        @JvmField var USER_LIFT = 3.0
        /** ln P of all words that are in no list together, times how their letters look (see [CharModel]). */
        @JvmField var OOV_NAT = -2.5
        @JvmField var PLAUSIBLE_W = 0.8
        /** ln P of one of the rare words. */
        @JvmField var RARE_NAT = -11.0
        /** ln P of a string that is no word (the same floor as [prefixLogP]). */
        private const val WORD_FLOOR = -20.7
        /** How much less likely (nats) each Hebrew prefix letter makes a word that the lists don't hold in that form. */
        @JvmField var PREFIX_NAT = 3.0
        /** Autocorrect when the best word has at least this probability: read from the touches / with a slip on top / no touches / instead of a real word. */
        @JvmField var P_AUTO = 0.38
        @JvmField var P_SLIP = 0.8
        @JvmField var P_NO_TOUCH = 0.85
        @JvmField var P_REAL = 0.8
        /** How much less likely (nats) a slip is when what came out is a real word anyway. */
        @JvmField var REAL_NAT = 2.5
        /** Joining two pieces needs a word at least this likely (ln P); two words after "." must go together this much (nats). */
        @JvmField var JOIN_MIN = -13.0
        @JvmField var PAIR_MIN = 4.0
        /** Same, when the touch was next to the space bar. */
        @JvmField var PAIR_DOUBTFUL = 1.5
        @JvmField var CONFUSED_MIN = 4.5
        /** A forgotten space. */
        @JvmField var C_GLUE = 1.5f
        @JvmField var SHORT_MIN = -9.0
        @JvmField var C_NEVER_MET = 5.0f
        /** Where the space bar is (key units, both layouts): its center and half its width. */
        private const val SPACE_X = 5.5f; private const val SPACE_HALF = 2f
        /** Spread of touches around a key center (in key widths) when re-reading a word from where it was touched. */
        @JvmField var TAP_SIGMA = 0.36f
        /** How many measurements that assumption is worth against the touches of the word itself; and the least spread assumed. */
        @JvmField var TAP_PRIOR = 5f
        @JvmField var TAP_MIN = 0.15f
        /** Words whose keys are further than this (nats) from the touches are not considered. */
        @JvmField var MAX_MISS = 9f
        @JvmField var MAX_PREFIX = 3f
        @JvmField var MAX_SLIP = 9f
        /** Misses allowed next to a slip. */
        @JvmField var SLIP_MISS = 3.5f
        private const val MIN_SCORE = -30.0
        private const val FIX_LIST = 12
        /** English endings that make a real word the list may not have ("evangelicals"), and how much rarer it is than its stem. */
        private val ENDINGS = listOf("s", "es", "ed", "d", "ing", "ly", "er", "ers")
        private const val ENDING_NAT = 4.0
        const val HE_PREFIXES = "ובהלמשכ"
        private val PREFIXES = listOf("ו", "ה", "ב", "ל", "מ", "ש", "כ", "וה", "וב", "ול", "ומ", "וש", "וכ", "שה", "שב", "של", "שמ", "שכ", "מה", "כש", "וכש", "ושה", "כשה", "לכש")
        val FINALS = mapOf('כ' to 'ך', 'מ' to 'ם', 'נ' to 'ן', 'פ' to 'ף', 'צ' to 'ץ', 'ך' to 'כ', 'ם' to 'מ', 'ן' to 'נ', 'ף' to 'פ', 'ץ' to 'צ')
        /** Real words that are often written for one another. */
        private val CONFUSED = listOf("אם" to "עם", "אל" to "על", "קרה" to "קרא").flatMap { (a, b) -> listOf("", "ו", "ש").flatMap { listOf(it + a to it + b, it + b to it + a) } }.toMap()
        /** Letters that sound alike, both ways. */
        private val SOUNDS = listOf("אע", "אה", "טת", "כק", "חכ", "וב", "סש")
        private val SPELL: List<Spell> = FINALS.map { (a, b) -> Spell(a - 'א', b - 'א', true) } +
            SOUNDS.flatMap { listOf(Spell(it[0] - 'א', it[1] - 'א', false), Spell(it[1] - 'א', it[0] - 'א', false)) }

        private fun nearOf(rows: List<String>, offsets: List<Float>): BooleanArray {
            val pos = HashMap<Char, Pair<Float, Int>>()
            rows.forEachIndexed { r, s -> s.forEachIndexed { i, c -> pos[c] = (i + offsets[r]) to r } }
            val m = BooleanArray(Lexicon.LETTERS * Lexicon.LETTERS)
            for ((c, p) in pos) for ((o, q) in pos)
                if (o != c && kotlin.math.abs(q.second - p.second) <= 1 && kotlin.math.abs(q.first - p.first) <= 1.1f) m[Lexicon.letterIndex(c) * Lexicon.LETTERS + Lexicon.letterIndex(o)] = true
            return m
        }
        // Visual left-to-right order of the on-screen rows.
        private val HE_NEAR = nearOf(listOf("קראטוןםפ", "שדגכעיחלךף", "זסבהנמצתץ"), listOf(0.5f, 0f, 0.5f))
        private val EN_NEAR = nearOf(listOf("qwertyuiop", "asdfghjkl", "zxcvbnm"), listOf(0f, 0.5f, 1.5f))
        fun isNear(a: Char, b: Char): Boolean {
            val x = Lexicon.letterIndex(a); val y = Lexicon.letterIndex(b)
            return x >= 0 && y >= 0 && (HE_NEAR[x * Lexicon.LETTERS + y] || EN_NEAR[x * Lexicon.LETTERS + y])
        }

        /** Small fixed typo table (spec: autocorrect-lite). */
        val FIXES = mapOf(
            "teh" to "the", "dont" to "don't", "cant" to "can't", "wont" to "won't", "im" to "I'm", "ive" to "I've",
            "youre" to "you're", "thats" to "that's", "didnt" to "didn't", "doesnt" to "doesn't",
            "isnt" to "isn't", "wasnt" to "wasn't", "arent" to "aren't", "couldnt" to "couldn't", "shouldnt" to "shouldn't",
            "wouldnt" to "wouldn't", "havent" to "haven't", "theyre" to "they're",
            "whats" to "what's", "i" to "I", "recieve" to "receive", "adress" to "address",
            "definately" to "definitely", "seperate" to "separate", "occured" to "occurred", "untill" to "until",
            "אנלא" to "אני לא", "לאיודע" to "לא יודע", "מהקורה" to "מה קורה",
            "תודהרבה" to "תודה רבה", "אניי" to "אני", "שלומ" to "שלום", "בסדרר" to "בסדר",
        ).filter { it.key != it.value }
    }
}
