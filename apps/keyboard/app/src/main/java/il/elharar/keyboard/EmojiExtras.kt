package il.elharar.keyboard

import android.graphics.Paint

/** Text faces, grouped by mood. The second value is what TalkBack says. */
object Kaomoji {
    val GROUPS: List<Pair<String, List<Pair<String, String>>>> = listOf(
        "שמח" to listOf(
            "(^▽^)" to "צוחק", "(◕‿◕)" to "מחייך", "ヽ(・∀・)ﾉ" to "ידיים למעלה", "\\(^o^)/" to "יש!", "(•‿•)" to "חיוך קטן", "(ᵔᴥᵔ)" to "חמוד",
            "(⌐■_■)" to "משקפי שמש", "ʕ•ᴥ•ʔ" to "דובי", "(¬‿¬)" to "קריצה ערמומית", "♪┏(・o･)┛♪" to "רוקד",
        ),
        "אהבה" to listOf(
            "(♥‿♥)" to "מאוהב", "(づ｡◕‿‿◕｡)づ" to "חיבוק", "(づ￣ ³￣)づ" to "נשיקה", "♡(˃͈ દ ˂͈ )♡" to "לב גדול", "(っ˘з(˘⌣˘ )" to "נשיקה בלחי", "<3" to "לב",
        ),
        "סתם" to listOf(
            "¯\\_(ツ)_/¯" to "מושך בכתפיים", "(•_•)" to "מבט ישר", "( ͡° ͜ʖ ͡°)" to "מבט ממזרי", "(－‸ლ)" to "יד על הפנים", "ಠ_ಠ" to "מבט ביקורתי",
            "(・_・;)" to "נבוך", "(⊙_⊙)" to "המום", "(°ロ°)" to "מופתע", "┐(´д`)┌" to "מה לעשות", "(－_－) zzZ" to "ישן",
        ),
        "כועס" to listOf(
            "(╯°□°)╯︵ ┻━┻" to "הופך שולחן", "(╯°□°)╯" to "זורק ידיים", "┬─┬ ノ( ゜-゜ノ)" to "מחזיר שולחן", "(ノಠ益ಠ)ノ" to "זועם", "(≖_≖ )" to "חשדן", "ᕙ(⇀‸↼‶)ᕗ" to "עושה שריר",
        ),
        "עצוב" to listOf(
            "(╥﹏╥)" to "בוכה", "(ಥ﹏ಥ)" to "בוכה מאוד", "(︶︹︶)" to "מאוכזב", "(っ˘̩╭╮˘̩)っ" to "צריך חיבוק", "(._.)" to "מושפל", "(T_T)" to "דמעות",
        ),
    )

    /** Only faces this phone's fonts can draw completely. */
    fun available(p: Paint): List<Pair<String, List<Pair<String, String>>>> = GROUPS.mapNotNull { (g, l) ->
        l.filter { (k, _) -> k.codePoints().allMatch { cp -> cp == ' '.code || Character.getType(cp) == Character.NON_SPACING_MARK.toInt() || p.hasGlyph(String(Character.toChars(cp))) } }
            .takeIf { it.isNotEmpty() }?.let { g to it }
    }

    /**
     * Inside Hebrew a face would be turned around piece by piece (the brackets flip, the arms don't).
     * An invisible left-to-right mark on both sides keeps it as drawn.
     */
    fun forField(k: String, hebrew: Boolean) = if (hebrew) "\u200E$k\u200E" else k
}

/** Ready-made Hebrew greetings and short everyday lines, each with a fitting emoji. No gendered wording. */
object Phrases {
    val GROUPS: List<Pair<String, List<String>>> = listOf(
        "שמחות" to listOf("מזל טוב! 🎉", "יום הולדת שמח 🎂", "עד 120! 🥳", "בשעה טובה 🎈", "בהצלחה! 🍀", "כל הכבוד 👏", "איזה כיף! 🤩", "לחיים! 🥂"),
        "שבת וחג" to listOf(
            "שבת שלום 🕯️🕯️", "שבת שלום ומבורך ✨", "שבוע טוב 🌟", "חג שמח 🎊", "שנה טובה ומתוקה 🍎🍯", "גמר חתימה טובה 📖", "חנוכה שמח 🕎", "פורים שמח 🎭",
            "פסח כשר ושמח 🍷", "חודש טוב 🌙", "מועדים לשמחה 🌿", "צום קל 🙏",
        ),
        "עידוד" to listOf("רפואה שלמה 💐", "הרגשה טובה ❤️", "הכול יהיה בסדר 🤗", "חושבים עליכם ❤️", "בעזרת השם 🙏", "ברוך השם 🙏", "שלא תדעו עוד צער 🕯️", "חיבוק גדול 🫂"),
        "יומיום" to listOf(
            "בוקר טוב ☀️", "לילה טוב 🌙", "צהריים טובים 😎", "ערב טוב 🌆", "אני בדרך 🚗", "עוד 5 דקות ⏱️", "נדבר אחר כך 📞", "הגעתי 🏠",
            "בתאבון 🍽️", "נסיעה טובה ✈️", "סבבה 👍", "אין בעיה 👌",
        ),
        "תודה" to listOf("תודה רבה! 🙏", "תודה מכל הלב ❤️", "בשמחה 😊", "על לא דבר 🙂", "סליחה על האיחור 🙈", "בבקשה 🙏"),
    )
}

/** How often each emoji was used (kept on the phone), for the "most used" row. */
object EmojiCounts {
    private const val MAX = 80
    fun parse(raw: String): LinkedHashMap<String, Int> = LinkedHashMap<String, Int>().apply {
        raw.split('\n').forEach { l -> val p = l.split('\u0001'); if (p.size == 2) p[1].toIntOrNull()?.let { put(p[0], it) } }
    }
    fun format(m: Map<String, Int>) = m.entries.joinToString("\n") { it.key + "\u0001" + it.value }

    /** Counts one more use. Old favorites fade: when a count gets high, all are halved. */
    fun add(raw: String, e: String): String {
        val m = parse(raw)
        m[e] = (m[e] ?: 0) + 1
        if (m[e]!! > 200) for (k in m.keys.toList()) { val v = m[k]!! / 2; if (v > 0) m[k] = v else m.remove(k) }
        val l = m.entries.sortedByDescending { it.value }.map { it.key }
        val keep = if (l.indexOf(e) < MAX) l.take(MAX) else l.take(MAX - 1) + e
        return format(keep.associateWith { m[it]!! })
    }
    fun top(raw: String, n: Int, min: Int = 3, except: Set<String> = emptySet()): List<String> =
        parse(raw).entries.filter { it.value >= min && it.key !in except }.sortedByDescending { it.value }.take(n).map { it.key }
}
