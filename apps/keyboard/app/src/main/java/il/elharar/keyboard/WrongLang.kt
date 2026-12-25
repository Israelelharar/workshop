package il.elharar.keyboard

/**
 * A word typed with the keyboard in the wrong language: "ajyu" that was meant to be "שלום". The keys of the two languages don't sit
 * one above the other, so the word is read again from where the fingers landed, on the letters of the other language.
 * Nothing is replaced by itself: the result is only offered. Pure logic, no Android.
 */
class WrongLang(private val s: Suggester) {
    /** What the word was meant to be, if it makes no sense in [lang] and is a word in the other language.
     *  @param points where each letter was touched, [centersOf] where the letters of the other language are, both in key units
     *  @param here what is suggested for it in [lang]
     *  @param typing the word may go on: then the start of a longer word is not strange yet
     *  @param after the word before it was in the wrong language too, so this one probably is
     */
    fun read(word: String, lang: String, points: List<GlideDecoder.Pt?>, centersOf: () -> Map<Char, GlideDecoder.Pt>, here: Suggestions?, typing: Boolean, after: Boolean = false): String? {
        if (word.isEmpty() || points.size != word.length || word.any { !it.isLetter() }) return null
        val other = if (lang == "en") "he" else "en"
        if (s.lexicon(lang).size < 1000 || s.lexicon(other).size < 1000) return null // (still loading, or the word lists are off)
        val low = word.lowercase()
        if (low.any { (it in 'a'..'z') != (lang == "en") }) return null // written before the language was changed
        if (!after) {
            if (word.length < 3 || low in s.shortcuts || word in s.shortcuts || s.isKnown(word, lang)) return null
            if (low.toSet().size < 2) return null // "חחח"
            if (typing && s.lexicon(lang).prefixCount(low) > 0) return null
        }
        val centers = centersOf().ifEmpty { return null }
        val sb = StringBuilder(word.length)
        for (p in points) { if (p == null) return null; sb.append(centers.minByOrNull { (_, c) -> (c.x - p.x) * (c.x - p.x) + (c.y - p.y) * (c.y - p.y) }!!.key) }
        val there = sb.toString()
        val p = chance(there, other); val slip = slip(low, lang, here)
        if (after) {
            // The word before it was a guess: what is good here stays, or one wrong guess would drag the next words along.
            if (p > NEVER) return if (p < maxOf(slip, chance(low, lang)) + AFTER_MARGIN) null else show(there, other)
            return if (slip > NEVER || s.isKnown(word, lang)) null else if (typing) there else fixed(there, other, points, centers) ?: there
        }
        if (p > NEVER) {
            // ("mtac" is in the list of rare words, but "תודה" is what people write)
            if (p < (if (s.lexicon(lang).rare?.has(low) == true) COMMON else if (word.length == 3) SHORT else RARE)) return null
            // Autocorrect has an idea of its own: a slip in this language is the usual thing, so the other reading must be much likelier.
            if (p < slip + MARGIN) return null
            // About to be offered, which is rare: worth a second look at what the letters alone may be a slip of.
            if (p < slip(low, lang, s.suggest(word, lang, 4)) + MARGIN) return null
            return show(there, other)
        }
        // Neither here nor there a word: a slip on top of the wrong language.
        return if (typing || word.length < 4 || slip > NEVER || slip(low, lang, s.suggest(word, lang, 4)) > NEVER) null else fixed(there, other, points, centers)?.takeIf { chance(it.lowercase(), other) > SHORT }
    }

    /** How likely the word is just a typo in [lang]. Not only what autocorrect does: it leaves alone a key that was hit in its middle, but people do write "דלום". */
    private fun slip(low: String, lang: String, here: Suggestions?): Double {
        if (here == null) return NEVER
        var best = here.autocorrect?.takeIf { s.isKnown(it, lang) }?.let { chance(it.lowercase(), lang) } ?: NEVER
        for (w in here.words) w.lowercase().let { x -> if (oneSlip(low, x)) best = maxOf(best, chance(x, lang)) }
        return best
    }

    /** One letter wrong, missing, too many, or two that changed places. */
    internal fun oneSlip(a: String, b: String): Boolean {
        if (a == b) return true
        val long = if (a.length >= b.length) a else b; val short = if (a.length >= b.length) b else a
        var i = 0; while (i < short.length && a[i] == b[i]) i++
        if (long.length == short.length) return a.substring(i + 1) == b.substring(i + 1) || i + 1 < a.length && a[i] == b[i + 1] && a[i + 1] == b[i] && a.substring(i + 2) == b.substring(i + 2)
        return long.length == short.length + 1 && long.substring(i + 1) == short.substring(i)
    }

    private fun fixed(w: String, lang: String, points: List<GlideDecoder.Pt?>, centers: Map<Char, GlideDecoder.Pt>) =
        s.suggest(w, lang, 1, null, TouchTrace(points, centers, w)).autocorrect?.takeIf { s.isKnown(it, lang) }

    /** ln P of a whole word, without context; [NEVER] = not a word. */
    private fun chance(w: String, lang: String): Double {
        val l = s.lexicon(lang)
        fun p(x: String) = l.indexOf(x).let { if (it >= 0) l.logP(it).toDouble() else if (s.userCount(x, lang) > 0) RARE else NEVER }
        var best = p(w)
        if (lang != "en") for ((pre, rest) in s.hebrewPrefixSplits(w)) if (rest.length > 1) best = maxOf(best, p(rest) - 2.5 * pre.length)
        return best
    }

    /** "i" -> "I", "london" -> "London". */
    private fun show(w: String, lang: String) = s.lexicon(lang).canonical(w) ?: w

    companion object {
        private const val NEVER = -90.0
        private const val RARE = -14.0
        private const val COMMON = -9.5
        private const val SHORT = -12.0
        private const val MARGIN = -2.0
        private const val AFTER_MARGIN = -5.0

        /** Letter centers of [l] in key units, when it is drawn over the same rows (heights in [rowY]) and the same width as a layout of [units]. */
        fun centers(l: Layout, units: Float, rowY: List<Float>): Map<Char, GlideDecoder.Pt> {
            if (l.rows.size != rowY.size) return emptyMap()
            val k = units / l.units; val m = HashMap<Char, GlideDecoder.Pt>()
            for ((i, row) in l.rows.withIndex()) {
                var x = (l.units - row.units) / 2f + row.indent + row.lead
                for (key in row.keys) { if (key.isLetter) m[key.label[0].lowercaseChar()] = GlideDecoder.Pt((x + key.width / 2f) * k, rowY[i]); x += key.width }
            }
            return m
        }
    }
}
