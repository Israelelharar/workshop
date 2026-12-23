package il.elharar.keyboard

/** Key codes for non-character keys. Character keys use the char code. */
object Codes {
    const val SHIFT = -1
    const val SYMBOLS = -2
    const val ALPHA = -3
    const val ENTER = -4
    const val DELETE = -5
    const val LANG = -6
    const val MORE_SYMBOLS = -7
    const val EMOJI = -8
    const val TEXT = -9      // outputs Key.text (e.g. ".com")
    const val SPACE = ' '.code
}

enum class KeyKind { CHAR, FUNCTION, SPACE, ENTER }

data class Key(
    val code: Int,
    val label: String,
    val width: Float = 1f,
    val kind: KeyKind = KeyKind.CHAR,
    /** Long-press alternatives. */
    val popup: List<String> = emptyList(),
    /** Small corner hint (usually popup[0]). */
    val hint: String? = null,
    /** Text to output for Codes.TEXT keys. */
    val text: String? = null,
) {
    val isLetter get() = kind == KeyKind.CHAR && label.length == 1 && Character.isLetter(label[0])
    val output: String get() = text ?: label
}

/** One row. [indent] is padding (in key units) added on both sides; [lead] is empty space on the left side only. */
data class Row(val keys: List<Key>, val indent: Float = 0f, val lead: Float = 0f) {
    val units: Float get() = keys.sumOf { it.width.toDouble() }.toFloat() + 2 * indent + lead
}

data class Layout(val id: String, val rows: List<Row>, val isAlpha: Boolean, val lang: String) {
    val units: Float get() = rows.maxOf { it.units }
}

enum class FieldKind { TEXT, EMAIL, URL, NUMBER, PHONE }

object Layouts {
    private fun fn(code: Int, label: String, w: Float, kind: KeyKind = KeyKind.FUNCTION) = Key(code, label, w, kind)

    val shift get() = fn(Codes.SHIFT, "shift", 1.5f)
    val delete get() = fn(Codes.DELETE, "delete", 1.5f)

    private val numberPopups = mapOf(
        "1" to listOf("!", "¹", "½", "⅓", "¼"), "2" to listOf("@", "²", "⅔"), "3" to listOf("#", "³", "¾"),
        "4" to listOf("₪", "$", "€", "£"), "5" to listOf("%", "‰"), "6" to listOf("^"), "7" to listOf("&"),
        "8" to listOf("*", "•"), "9" to listOf("("), "0" to listOf(")", "°", "∅"),
    )

    fun numberRow(): Row = Row("1234567890".map { d ->
        val p = numberPopups[d.toString()] ?: emptyList()
        Key(d.code, d.toString(), popup = p, hint = null)
    })

    /** Bottom row shared by all letter / symbol pages: page, 🌐, slash (hold: comma and friends), space, period, enter. */
    private fun bottomRow(lang: String, page: String, field: FieldKind): Row {
        val modeKey = when (page) {
            "alpha" -> fn(Codes.SYMBOLS, "!#1", 1.4f)
            else -> fn(Codes.ALPHA, if (lang == "he") "אבג" else "ABC", 1.4f)
        }
        val left = when (field) {
            FieldKind.EMAIL -> Key('@'.code, "@", popup = listOf(",", "_", "-", "/"))
            FieldKind.URL -> Key('/'.code, "/", popup = listOf(",", ":", "_", "-"))
            else -> Key('/'.code, "/", popup = if (lang == "he") listOf(",", "?", "!", "-", "\"", "'", ":", ";", "״", "׳") else listOf(",", "?", "!", "-", "\"", "'", ":", ";"))
        }
        val right = when (field) {
            FieldKind.EMAIL, FieldKind.URL -> Key('.'.code, ".", popup = listOf(".com", ".co.il", ".org", ".net", ".il"))
            else -> Key('.'.code, ".", popup = listOf(",", "?", "!", "…", ":", ";", "-", "\"", "'"))
        }
        return Row(listOf(
            modeKey,
            fn(Codes.LANG, "lang", 1f), left,
            Key(Codes.SPACE, if (lang == "he") "עברית" else "English", 4.1f, KeyKind.SPACE),
            right,
            fn(Codes.ENTER, "enter", 1.5f, KeyKind.ENTER),
        ))
    }

    /** A letter's small corner sign: its form with a dagesh, a shin dot or a geresh. Held, it comes first; then the symbols. */
    private val heMarks = mapOf(
        "ק" to "ק\u05BC", "א" to "א\u05B7", "ט" to "ט\u05BC", "ו" to "ו\u05B9", "ן" to "ן\u05BC", "ם" to "ם\u05BC", "פ" to "פ\u05BC",
        "ש" to "ש\u05C2", "ד" to "ד\u05BC", "ג" to "ג׳", "כ" to "כ\u05BC", "י" to "י\u05BC", "ח" to "ח׳", "ל" to "ל\u05BC", "ך" to "ך\u05BC", "ף" to "ף\u05BC",
        "ז" to "ז׳", "ס" to "ס\u05BC", "ב" to "ב\u05BC", "ה" to "ה\u05BC", "נ" to "נ\u05BC", "מ" to "מ\u05BC", "צ" to "צ׳", "ת" to "ת׳", "ץ" to "ץ׳",
    )
    private val heSymbols = mapOf(
        "ש" to "@", "ד" to "#", "ג" to "₪", "כ" to "_", "ע" to "&", "י" to "-", "ח" to "+", "ל" to "(", "ך" to ")", "ף" to "/",
        "ז" to "*", "ס" to "\"", "ב" to "'", "ה" to ":", "נ" to ";", "מ" to "!", "צ" to "?", "ת" to "~", "ץ" to "=",
    )

    /**
     * Hebrew in the order of the phone's own keyboard: the standard Israeli (SI-1452) letter positions, the short top
     * row pushed half a key to the right with backspace at its end.
     * @param deleteTop true: backspace at the end of the top row (default).
     *                  false: backspace at the end of the third row, top row centered.
     */
    fun hebrew(numberRow: Boolean, field: FieldKind = FieldKind.TEXT, deleteTop: Boolean = true): Layout {
        fun l(c: Char, digit: Char? = null): Key {
            val s = c.toString(); val d = digit?.toString()
            return Key(c.code, s, popup = listOfNotNull(d, heMarks[s], heSymbols[s]), hint = d ?: heMarks[s])
        }
        val r1 = "קראטוןםפ".mapIndexed { i, c -> l(c, if (numberRow) null else '1' + i) }
        val r2 = "שדגכעיחלךף".map { l(it) }
        val r3 = "זסבהנמצתץ".map { l(it) }
        val rows = mutableListOf<Row>()
        if (numberRow) rows += numberRow()
        if (deleteTop) { rows += Row(r1 + delete, lead = 0.5f); rows += Row(r2); rows += Row(r3, indent = 0.5f) }
        else { rows += Row(r1, indent = 1f); rows += Row(r2); rows += Row(r3 + delete.copy(width = 1f)) }
        rows += bottomRow("he", "alpha", field)
        return Layout("he", rows, isAlpha = true, lang = "he")
    }

    private val enAccents = mapOf(
        "a" to listOf("à", "á", "â", "ä", "ã", "å", "æ"), "e" to listOf("è", "é", "ê", "ë"),
        "i" to listOf("ì", "í", "î", "ï"), "o" to listOf("ò", "ó", "ô", "ö", "õ", "ø", "œ"),
        "u" to listOf("ù", "ú", "û", "ü"), "c" to listOf("ç"), "n" to listOf("ñ"), "s" to listOf("ß"), "y" to listOf("ý", "ÿ"),
    )

    fun english(numberRow: Boolean, field: FieldKind = FieldKind.TEXT): Layout {
        // Clean keys, as on the phone's own keyboard: only digits are marked (when there is no number row).
        fun l(s: String, extra: String?): Key {
            val pop = listOfNotNull(extra) + (enAccents[s] ?: emptyList())
            return Key(s[0].code, s, popup = pop, hint = extra?.takeIf { it[0].isDigit() })
        }
        val n = "1234567890"
        val r1 = "qwertyuiop".mapIndexed { i, c -> l(c.toString(), if (numberRow) null else n[i].toString()) }
        val h2 = listOf("@", "#", "$", "_", "&", "-", "+", "(", ")")
        val h3 = listOf("*", "\"", "'", ":", ";", "!", "?")
        val r2 = "asdfghjkl".mapIndexed { i, c -> l(c.toString(), h2[i]) }
        val r3 = "zxcvbnm".mapIndexed { i, c -> l(c.toString(), h3[i]) }
        val rows = mutableListOf<Row>()
        if (numberRow) rows += numberRow()
        rows += Row(r1); rows += Row(r2, indent = 0.5f)
        rows += Row(listOf(shift) + r3 + delete)
        rows += bottomRow("en", "alpha", field)
        return Layout("en", rows, isAlpha = true, lang = "en")
    }

    private fun s(x: String, vararg p: String) = Key(x.codePointAt(0), x, popup = p.toList())

    fun symbols(lang: String, field: FieldKind = FieldKind.TEXT): Layout {
        val r1 = listOf(s("+", "±"), s("×", "✕"), s("÷"), s("=", "≠", "≈"), s("/", "\\", "|"), s("_"), s("<", "«", "≤"), s(">", "»", "≥"), s("[", "{"), s("]", "}"))
        val r2 = listOf(s("!", "¡"), s("@"), s("#"), s("₪", "$", "€", "£", "¥"), s("%", "‰"), s("^"), s("&"), s("*", "★", "†"), s("(", "{"), s(")", "}"))
        val r3 = listOf(fn(Codes.MORE_SYMBOLS, "1/2", 1.5f), s("-", "–", "—", "·"), s("'", "‘", "’", "׳"), s("\"", "“", "”", "„", "״"),
            s(":"), s(";"), s(",", "‚"), s("?", "¿"), delete)
        return Layout("sym1", listOf(numberRow(), Row(r1), Row(r2), Row(r3), bottomRow(lang, "sym", field)), isAlpha = false, lang = lang)
    }

    /** Everything that is not on the first page. */
    fun symbols2(lang: String, field: FieldKind = FieldKind.TEXT): Layout {
        val r1 = listOf(s("`"), s("~"), s("\\"), s("|"), s("{"), s("}"), s("$"), s("€"), s("£"), s("¥", "¢"))
        val r2 = listOf(s("°"), s("•", "◦", "▪"), s("√"), s("π", "Ω", "∞"), s("∆"), s("¶", "§"), s("©"), s("®"), s("™"), s("✓", "✔", "✗"))
        val r3 = listOf(fn(Codes.MORE_SYMBOLS, "2/2", 1.5f), s("״"), s("׳"), s("–", "—"), s("…"), s("«"), s("»"), s("★", "☆"), delete)
        return Layout("sym2", listOf(numberRow(), Row(r1), Row(r2), Row(r3), bottomRow(lang, "sym", field)), isAlpha = false, lang = lang)
    }

    fun numpad(phone: Boolean): Layout {
        fun d(x: String, vararg p: String) = Key(x[0].code, x, 2.5f, popup = p.toList())
        val rows = listOf(
            Row(listOf(d("1"), d("2"), d("3"), if (phone) d("+", "*", "#") else d("-", "+"))),
            Row(listOf(d("4"), d("5"), d("6"), Key(Codes.SPACE, "רווח", 2.5f, KeyKind.SPACE))),
            Row(listOf(d("7"), d("8"), d("9"), delete.copy(width = 2.5f))),
            Row(listOf(if (phone) d("*", "#", "(", ")", "/", ";", "N") else d(",", "/", ":"), d("0", "+"), d(".", ","),
                fn(Codes.ENTER, "enter", 2.5f, KeyKind.ENTER))),
        )
        return Layout(if (phone) "phone" else "num", rows, isAlpha = false, lang = "num")
    }

    fun forLang(lang: String, numberRow: Boolean, field: FieldKind, deleteTop: Boolean = true) =
        if (lang == "en") english(numberRow, field) else hebrew(numberRow, field, deleteTop)
}
