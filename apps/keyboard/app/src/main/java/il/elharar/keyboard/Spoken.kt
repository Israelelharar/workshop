package il.elharar.keyboard

/**
 * Signs said out loud while dictating: "מה שלומך סימן שאלה" -> "מה שלומך?". The names are words too ("עוד נקודה אחת", "שמתי
 * פסיק"): "נקודה" is a sign only at the end of what was said, and none is one after a word that makes it a thing. Pure logic.
 */
object Spoken {
    private class Sign(val said: List<String>, val sign: String, /** a word of its own as well: only at the end */ val careful: Boolean = false)
    private fun s(said: String, sign: String, careful: Boolean = false) = Sign(said.split(' '), sign, careful)
    private val HE = listOf(s("סימן שאלה", "?"), s("סימן קריאה", "!"), s("פסקה חדשה", "\n\n"), s("שורה חדשה", "\n"), s("ירידת שורה", "\n"),
        s("נקודתיים", ":", careful = true), s("פסיק", ","), s("נקודה", ".", careful = true))
    private val EN = listOf(s("question mark", "?"), s("exclamation mark", "!"), s("exclamation point", "!"), s("new paragraph", "\n\n"), s("new line", "\n"),
        s("full stop", "."), s("comma", ","))
    /** "עוד נקודה", "בלי פסיק", "a new line", "מאותה נקודה": the thing itself. */
    private val THING = ("עוד בלי עם יש אין איזה איזו כל זה זו זאת הזה הזאת את של שום אותה אותו לשים שים תשים תשימי להוסיף תוסיף תוסיפי או על שמתי שמת שם שמה שמו חסר חסרה נשאר נשארה צריך צריכה היה היתה הייתה לי לך לו לה לנו לכם להם שתי הרבה כמה באמצע " +
        "a the another no with without this that every one add of or any our my your his her their").split(' ').toSet()

    /** [inside]: something is written before it already, so a sign may come first. [lines]: the field takes more than one line. */
    fun marks(text: String, lang: String, lines: Boolean, inside: Boolean): String {
        val signs = if (lang == "en") EN else HE
        val w = text.trim().split(Regex("\\s+")); val out = StringBuilder(); var i = 0
        fun bare(x: String) = x.trimEnd('.', ',', '?', '!', ':').lowercase()
        fun thing(x: String) = x in THING || x.length > 2 && x[0] in "במלשוהכ" && x.substring(1) in THING
        fun number(x: String) = x.isNotEmpty() && (x[0].isDigit() || x in NUMBERS)
        fun at(i: Int): Sign? = signs.firstOrNull { g -> i + g.said.size <= w.size && g.said.indices.all { k -> bare(w[i + k]) == g.said[k] } }
        while (i < w.size) {
            val g = at(i); val before = if (i > 0) bare(w[i - 1]) else ""
            val ends = g != null && (i + g.said.size == w.size || at(i + g.said.size)?.sign?.startsWith("\n") == true)
            val next = w.getOrNull(i + (g?.said?.size ?: 0))?.let(::bare) ?: ""
            val point = g?.sign == "," && number(before) && number(next) || next == "of" // "שלוש פסיק חמש", "a new line of..."
            if (g != null && !point && !thing(before) && (out.isNotEmpty() || inside) && (!g.careful || ends)) {
                val n = g.sign.startsWith("\n")
                if (n && !lines) { i += g.said.size; continue } // (the next word brings its own space)
                // The recognizer may have put a sign of its own there.
                if (!n) while (out.isNotEmpty() && out.last() in MARKS) out.setLength(out.length - 1)
                out.append(g.sign); i += g.said.size
            } else {
                if (out.isNotEmpty() && out.last() != '\n') out.append(' ')
                out.append(w[i]); i++
            }
        }
        return out.toString()
    }

    private val NUMBERS = "אפס אחת אחד שתיים שניים שלוש ארבע חמש שש שבע שמונה תשע עשר zero one two three four five six seven eight nine ten".split(' ').toSet()
    private const val MARKS = ".,?!:"

    /** Starts with a sign: no space before it. */
    fun sticks(s: String) = s.isNotEmpty() && (s[0] in MARKS || s[0] == '\n')
}
