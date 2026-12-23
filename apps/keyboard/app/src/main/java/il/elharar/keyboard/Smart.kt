package il.elharar.keyboard

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** Inline calculator: "12*3=" offers "36". Pure, no network. */
object Calc {
    private val ALLOWED = Regex("[0-9.,+\\-*/×÷()%\\s]+")

    /** The arithmetic expression right before a trailing "=", if there is one. */
    fun trailingExpression(before: String): String? {
        if (!before.endsWith("=")) return null
        var i = before.length - 1
        while (i > 0 && ALLOWED.matches(before[i - 1].toString())) {
            // A comma counts only as a thousands separator (1,000); "1, 2, 3" is a list - stop there.
            if (before[i - 1] == ',' && !(i - 2 >= 0 && before[i - 2].isDigit() && i < before.length && before[i].isDigit())) break
            i--
        }
        val expr = before.substring(i, before.length - 1).trim()
        if (expr.isEmpty() || !expr.any { it.isDigit() } || !expr.any { it in "+-*/×÷%" }) return null
        if (expr.trimStart().startsWith("-").not() && !expr.first().isDigit() && expr.first() != '(') return null
        return expr
    }

    fun evaluate(expr: String): BigDecimal? {
        val noThousands = expr.replace(Regex("(?<=\\d),(?=\\d{3}(\\D|$))"), "")
        if (noThousands.contains(',')) return null // a list like "1, 2" is not arithmetic
        return try {
            val p = Parser(noThousands.replace('×', '*').replace('÷', '/').replace(" ", ""))
            val v = p.expr()
            if (p.pos != p.s.length) null else v
        } catch (_: Exception) { null }
    }

    fun format(v: BigDecimal): String {
        val r = v.round(MathContext(12, RoundingMode.HALF_UP)).stripTrailingZeros()
        return if (r.scale() <= 0) r.toBigInteger().toString() else r.setScale(minOf(r.scale(), 8), RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }

    /** Result text for the expression before the cursor, or null. */
    fun answer(before: String): String? = trailingExpression(before)?.let { evaluate(it) }?.let { format(it) }

    private class Parser(val s: String) {
        var pos = 0
        fun expr(): BigDecimal {
            var v = term()
            while (pos < s.length && (s[pos] == '+' || s[pos] == '-')) {
                val op = s[pos++]; var r = term()
                // "200+17%" means 200 plus 17% of 200 (like phone calculators), not 200.17
                if (pos > 0 && s[pos - 1] == '%') r = v.multiply(r)
                v = if (op == '+') v.add(r) else v.subtract(r)
            }
            return v
        }
        fun term(): BigDecimal {
            var v = factor()
            while (pos < s.length && (s[pos] == '*' || s[pos] == '/')) {
                val op = s[pos++]; val r = factor()
                v = if (op == '*') v.multiply(r) else v.divide(r, MathContext.DECIMAL64)
            }
            return v
        }
        fun factor(): BigDecimal {
            if (pos < s.length && s[pos] == '-') { pos++; return factor().negate() }
            if (pos < s.length && s[pos] == '+') { pos++; return factor() }
            var v: BigDecimal
            if (pos < s.length && s[pos] == '(') {
                pos++; v = expr()
                require(pos < s.length && s[pos] == ')'); pos++
            } else {
                val start = pos
                while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
                require(pos > start)
                v = BigDecimal(s.substring(start, pos))
            }
            if (pos < s.length && s[pos] == '%') { pos++; v = v.divide(BigDecimal(100)) }
            return v
        }
    }
}

object SmartChips {
    val EMAIL_DOMAINS = listOf("gmail.com", "walla.co.il", "hotmail.com", "yahoo.com", "outlook.com", "icloud.com")

    /** Domain chips after "name@" in an email field. */
    fun emailDomains(before: String): List<String> {
        val at = before.lastIndexOf('@')
        if (at < 1 || before[at - 1].isWhitespace()) return emptyList()
        val typed = before.substring(at + 1)
        if (typed.any { it.isWhitespace() }) return emptyList()
        return EMAIL_DOMAINS.filter { it.startsWith(typed) && it != typed }.take(4)
    }

    /** An emoji that fits the word just typed, if any. */
    fun emojiFor(word: String): String? {
        val w = word.lowercase(java.util.Locale.ROOT)
        EMOJI[w]?.let { return it }
        if (w.length >= 3 && w.all { it == 'ח' }) return "😂"
        if (w.length >= 4 && HAHA.matches(w)) return "😂"
        // "הכלב", "לפיצה", "והמסיבה": one or two prefix letters before a word of the table.
        for (n in 1..2) if (w.length - n >= 3 && w.take(n).all { it in "הולבש" }) EMOJI[w.substring(n)]?.let { return it }
        // dogs, parties
        if (w.length >= 4 && w[0] in 'a'..'z' && w.endsWith("s")) return EMOJI[w.dropLast(1)] ?: if (w.endsWith("es")) EMOJI[w.dropLast(2)] else null
        return null
    }

    private val HAHA = Regex("(ha){2,}h?|(he){2,}h?|(חה){2,}ח?|(הא){2,}ה?|lo+l")

    /** One line per emoji: the words that call for it (Hebrew with its common inflections, English in the base form). */
    private val EMOJI: Map<String, String> by lazy {
        val m = HashMap<String, String>()
        for (line in EMOJI_WORDS.trim().lines()) {
            val p = line.trim().split(' ')
            for (i in 1 until p.size) m[p[i]] = p[0]
        }
        m
    }
    internal fun emojiWordCount() = EMOJI.size

    private const val EMOJI_WORDS = """
        ❤️ לב לבבות לבי אוהב אוהבת אוהבים אוהבות אהבתי אוהבך love heart
        😍 אהבה מאוהב מאוהבת יפה יפים יפות יפהפה יפהפייה חתיך חתיכה חמוד חמודה חמודים מהמם מהממת מהממים beautiful gorgeous cute pretty
        🥺 מתגעגע מתגעגעת געגועים התגעגעתי געגוע miss
        😂 צחוק צחוקים מצחיק מצחיקה מצחיקים קורע קורעת צחקתי בדיחה בדיחות lol lmao haha hahaha hehe rofl funny joke
        🙏 תודה תודות בבקשה אמן בעז"ה תפילה תפילות מתפלל מתפללת thanks thank please pray amen thx
        🍀 מזל בהצלחה luck
        👍 טוב טובה כן בסדר מאשר מאשרת סגור yes okay sure agree
        👎 לא no nope
        ☀️ בוקר שמש שמשי קיץ sun morning sunny summer
        🌙 לילה לילות ירח night moon goodnight
        🕯️ שבת נר נרות candle shabbat
        🎂 יומולדת הולדת עוגה עוגות birthday cake
        🎉 מסיבה מסיבות חג חגים חגיגה חוגגים חוגג מסיבת party congrats congratulations celebrate celebration
        🥳 קולולו יאי מזלטוב yay woohoo
        🍕 פיצה פיצות pizza
        ☕ קפה תה אספרסו קפוצ'ינו coffee tea espresso latte
        🍺 בירה בירות beer
        🍻 לחיים cheers
        🍷 יין יינות wine
        🍽️ אוכל ארוחה ארוחת צהריים מסעדה מסעדות dinner lunch restaurant food
        🤤 רעב רעבה רעבים טעים טעימה טעימים hungry yummy delicious tasty
        🍔 המבורגר המבורגרים burger hamburger
        🍟 צ'יפס fries
        🍣 סושי sushi
        🥙 שווארמה פלאפל לאפה פיתה falafel shawarma
        🍦 גלידה גלידות icecream
        🍫 שוקולד chocolate
        🍩 סופגניה סופגנייה סופגניות דונאט donut
        🍎 תפוח תפוחים apple
        🍉 אבטיח watermelon
        🥗 סלט סלטים salad
        🐶 כלב כלבים כלבה כלבלב dog puppy doggy
        🐱 חתול חתולה חתולים חתלתול cat kitty kitten
        🐴 סוס סוסים horse
        🦁 אריה lion
        🐦 ציפור ציפורים bird
        🐟 דג דגים fish
        🦋 פרפר פרפרים butterfly
        🌊 ים גלים גל sea ocean wave
        🏖️ חופש חופשה חוף חופים בריכה beach vacation holiday
        🌧️ גשם גשום גשמים rain rainy umbrella
        ❄️ שלג חורף snow winter
        🥶 קר קרה קפוא קפואה cold freezing
        🥵 חם חמה שרב hot
        🌈 קשת rainbow
        🔥 אש אשש להבה fire lit
        ⭐ כוכב כוכבים star
        💯 מאה מושלם מושלמת מדויק perfect
        😮 וואו ואו הלם מופתע מופתעת wow omg shocked
        😢 עצוב עצובה עצובים בוכה בכיתי דמעות sad crying tears
        💔 שבור שבורה פרידה נפרדנו heartbroken breakup
        😠 כועס כועסת כועסים עצבני עצבנית angry mad
        😴 עייף עייפה עייפים ישן ישנה לישון שינה tired sleepy sleep asleep
        🤒 חולה חולים חום sick fever
        💊 תרופה תרופות כדור pill medicine
        🏥 ביה"ח hospital
        💪 חזק חזקה כושר אימון gym workout strong
        🏃 ריצה רץ רצה run running
        💰 כסף משכורת money cash salary
        💸 יקר יקרה expensive
        🛒 קניות סופר shopping
        💼 עבודה עבודות משרד עובד עובדת work office job
        📅 פגישה פגישות תאריך יומן meeting calendar
        ⏰ שעון מאחר מאחרת alarm late
        🏠 בית הביתה דירה בתים home house
        🚗 אוטו רכב מכונית נוסע נוסעת car driving
        🚌 אוטובוס bus
        🚆 רכבת train
        🚕 מונית taxi cab
        🚲 אופניים bike bicycle
        ✈️ טיסה טיסות טס טסה מטוס flight plane airport
        🧳 מזוודה מזוודות suitcase
        ⚽ כדורגל גול soccer football goal
        🏀 כדורסל basketball
        🏆 ניצחון ניצחנו אליפות גביע winner champion trophy
        🎵 מוזיקה שיר שירים music song
        💃 ריקוד רוקדת לרקוד dance dancing
        🎤 הופעה הופעות קריוקי concert karaoke
        🎬 סרט סרטים קולנוע movie film cinema
        📺 טלוויזיה סדרה tv
        🎮 גיימינג פלייסטיישן gaming xbox playstation
        📚 ספר ספרים לימודים book study
        🎓 תואר אוניברסיטה graduation university
        📝 מבחן מבחנים exam homework
        💻 מחשב מחשבים computer laptop
        📱 טלפון פלאפון נייד phone
        📷 תמונה תמונות מצלמה photo picture camera
        💡 רעיון רעיונות idea
        🎁 מתנה מתנות gift
        🌸 פרח אביב flower spring
        💐 פרחים זר bouquet
        🌹 ורד ורדים rose
        👌 סבבה אחלה סבבי ok
        🤩 מעולה מעולים מדהים מדהימה מדהימים amazing awesome excited
        😎 מגניב מגניבה cool
        😊 שמח שמחה שמחים שמחות מאושר מאושרת happy glad smile
        🤗 חיבוק חיבוקים hug
        😘 נשיקה נשיקות kiss xoxo
        💋 שפתיים lipstick
        💍 חתונה חתונות טבעת התחתנו מתחתנים wedding ring engaged married
        👰 כלה bride
        👶 תינוק תינוקת תינוקות baby newborn
        👑 מלך מלכה מלכת king queen
        🤔 חושב חושבת מעניין hmm thinking
        🤷 אולי idk dunno
        😱 מפחיד מפחידה פחד scary scared
        🙄 נו עאלק whatever
        😅 אופס oops
        🤫 סוד סודות secret
        👋 היי שלום ביי להתראות hi hello hey bye goodbye
        ✌️ שלווה peace
        ✡️ יהודי יהודים
        🇮🇱 ישראל israel
        🕎 חנוכה חנוכייה hanukkah
        🎭 פורים תחפושת purim
        🍯 דבש honey
        💩 קקי poop
        👻 ghost
        🤖 רובוט robot ai
        🚀 טיל חלל rocket
        🌍 עולם world earth
        🔑 מפתח מפתחות key
        🎈 בלון בלונים balloon
        📍 מיקום כתובת location address
        ✅ בוצע סיימתי done finished
        ❌ ביטול בוטל cancelled canceled
    """
}

/** Hebrew calendar date in letters, e.g. "כ״ו בחשון תשפ״ז". Uses the phone's ICU calendar, no network. */
object HebrewDate {
    private val ONES = arrayOf("", "א", "ב", "ג", "ד", "ה", "ו", "ז", "ח", "ט")
    private val TENS = arrayOf("", "י", "כ", "ל", "מ", "נ", "ס", "ע", "פ", "צ")
    private val HUNDREDS = arrayOf("", "ק", "ר", "ש", "ת", "תק", "תר", "תש", "תת", "תתק")

    /** 1..999 in Hebrew letters with geresh/gershayim (15 = ט״ו, 16 = ט״ז). */
    fun gematria(n: Int): String {
        require(n in 1..999)
        var s = HUNDREDS[n / 100]
        val rest = n % 100
        s += when (rest) {
            15 -> "טו"; 16 -> "טז"
            else -> TENS[rest / 10] + ONES[rest % 10]
        }
        return if (s.length == 1) s + "׳" else s.dropLast(1) + "״" + s.last()
    }

    private val MONTHS = arrayOf("תשרי", "חשון", "כסלו", "טבת", "שבט", "אדר א׳", "אדר", "ניסן", "אייר", "סיון", "תמוז", "אב", "אלול")

    fun format(dayOfMonth: Int, month: Int, year: Int, leap: Boolean): String {
        val m = if (month == 6 && leap) "אדר ב׳" else MONTHS[month]
        return "${gematria(dayOfMonth)} ב$m ${gematria(year % 1000)}"
    }

    fun of(millis: Long): String {
        val c = android.icu.util.HebrewCalendar()
        c.timeInMillis = millis
        val year = c.get(android.icu.util.Calendar.EXTENDED_YEAR)
        val leap = ((7 * year + 1) % 19) < 7
        return format(c.get(android.icu.util.Calendar.DAY_OF_MONTH), c.get(android.icu.util.Calendar.MONTH), year, leap)
    }
}
