package il.elharar.keyboard

/** Screens of the settings app, in the order of the home grid. [color] is the face of the category's keycap. */
enum class Cat(val id: String, val title: String, val icon: String, val color: Int, val onHome: Boolean = true) {
    LOOK("look", "מראה", "palette", 0xFF7657E8.toInt()),
    TYPING("typing", "הקלדה", "keyboard", 0xFF2F6BFF.toInt()),
    WORDS("words", "תיקון והצעות", "spell", 0xFF0D8F82.toInt()),
    BAR("bar", "סרגל הכלים", "grid", 0xFF4E5BD0.toInt()),
    ACCESS("access", "נגישות", "access", 0xFF00838F.toInt()),
    FEEL("feel", "קול ורטט", "sound", 0xFFE2602A.toInt()),
    FX("fx", "אפקטים וצלילים", "burst", 0xFFC2388F.toInt()),
    CLIP("clip", "העתקה וצילומי מסך", "clipboard", 0xFFB96E00.toInt()),
    AI("ai", "בינה מלאכותית ותרגום", "ai", 0xFFB63CC4.toInt()),
    SHORTCUTS("shortcuts", "קיצורים ומילים", "bolt", 0xFF1583BD.toInt()),
    BACKUP("backup", "גיבוי", "box", 0xFF3B8E4B.toInt()),
    HELP("help", "עזרה ובדיקה", "help", 0xFFDB4167.toInt()),
    ABOUT("about", "אודות ורישיונות", "info", 0xFF5A6577.toInt()),
    // Reached from other screens, not from the grid.
    STUDIO("studio", "סטודיו הערכות", "wand", 0xFF7657E8.toInt(), false),
    MINE("mine", "הכפתורים שלי", "wand", 0xFFB63CC4.toInt(), false),
    CHECK("check", "בדיקה ודיווח", "done", 0xFFDB4167.toInt(), false),
    NEW("new", "מה חדש", "gift", 0xFF2F6BFF.toInt(), false),
    SEARCH("search", "חיפוש", "search", 0xFF2F6BFF.toInt(), false);

    companion object { fun byId(id: String) = values().firstOrNull { it.id == id } }
}

/** One findable setting. [key] is the anchor its row registers in the screen; [words] are other names people use for it. */
class Entry(val cat: Cat, val key: String, val title: String, val words: String, val tab: Int = 0)

/** Search over every setting by Hebrew (or English) words. The titles here are also the titles shown on the rows. */
object SettingsIndex {
    val ALL = listOf(
        Entry(Cat.LOOK, "theme", "ערכת נושא", "עיצוב צבעים מראה רקע כהה בהיר שחור theme skin סגנון רשי סתם", 0),
        Entry(Cat.LOOK, "night_theme", "ערכה ללילה", "מצב כהה לילה dark mode חושך אוטומטי", 0),
        Entry(Cat.STUDIO, "studio", "ערכה משלי", "ליצור לבנות ערכה אישית צבע רקע סטודיו custom בוחר צבעים הפתעה"),
        Entry(Cat.LOOK, "accent", "צבע הדגשה", "אנטר enter מקש כחול ורוד אדום ירוק accent", 1),
        Entry(Cat.LOOK, "art", "ציורי רקע", "איור מאויר ציור art תמונה בערכה", 1),
        Entry(Cat.LOOK, "photo", "תמונת רקע", "גלריה תמונה שלי צילום photo background רקע אישי", 1),
        Entry(Cat.LOOK, "shape", "צורת המקשים", "עגול מרובע תלת מימד shape פינות כפתורים", 2),
        Entry(Cat.LOOK, "font", "גופן האותיות", "פונט כתב אות font", 2),
        Entry(Cat.LOOK, "borderless", "מקשים בלי מסגרת", "נקי שקוף גבולות borderless", 2),
        Entry(Cat.LOOK, "hints", "סימנים בפינת המקש", "רמז סמלים קטנים לחיצה ארוכה דגש גרש hint", 2),
        Entry(Cat.LOOK, "popup", "הגדלת האות בלחיצה", "בועה תצוגה מקדימה קופץ popup preview", 2),
        Entry(Cat.LOOK, "animations", "אנימציות", "תנועה אנימציה חלק מהיר animations", 2),
        Entry(Cat.LOOK, "font_send", "שליחה בכתב מיוחד", "רשי סתם תמונה גופן וואטסאפ לשלוח", 2),
        Entry(Cat.LOOK, "height", "גובה המקלדת", "גודל גדולה קטנה נמוך height size", 3),
        Entry(Cat.LOOK, "label_size", "גודל האותיות", "אותיות גדולות קטנות ראייה פונט size", 3),
        Entry(Cat.LOOK, "one_hand", "מקלדת ליד אחת", "אגודל צד ימין שמאל טלפון גדול one hand", 3),

        Entry(Cat.TYPING, "number_row", "שורת מספרים", "ספרות מספר 123 numbers row"),
        Entry(Cat.TYPING, "delete_pos", "מקום מקש המחיקה", "מחק backspace delete שורה עליונה"),
        Entry(Cat.TYPING, "glide", "הקלדה בהחלקה", "סוויפ swipe glide להחליק גרירה"),
        Entry(Cat.TYPING, "trail", "שובל בהחלקה", "קו פס trail"),
        Entry(Cat.TYPING, "space_swipe", "החלקה על הרווח מחליפה שפה", "רווח שפה סמן space אנגלית עברית"),
        Entry(Cat.TYPING, "double_space", "רווח כפול = נקודה", "נקודה סוף משפט period פיסוק"),
        Entry(Cat.TYPING, "auto_cap", "אות גדולה בתחילת משפט", "אנגלית caps shift רישית capital"),
        Entry(Cat.TYPING, "aim", "התאמה לאצבעות שלי", "דיוק הקשה פספוס מיקום אגודל נגיעה למידה איפוס touch"),
        Entry(Cat.TYPING, "long_press", "זמן לחיצה ארוכה", "החזקה מהירות זמן long press"),

        Entry(Cat.WORDS, "suggestions", "הצעות מילים", "השלמה ניבוי suggestions prediction פס הצעות"),
        Entry(Cat.WORDS, "wrong_lang", "שפה לא נכונה", "גלובוס עברית אנגלית בטעות ג'יבריש החלפת שפה akuo"),
        Entry(Cat.WORDS, "autocorrect", "תיקון אוטומטי", "שגיאות כתיב איות תיקונים autocorrect"),
        Entry(Cat.WORDS, "learn", "ללמוד מהכתיבה שלי", "למידה מילים אישי learn המילה הבאה"),
        Entry(Cat.WORDS, "dict", "מילון מובנה", "מילים dictionary עברית אנגלית"),
        Entry(Cat.WORDS, "incognito", "מצב פרטי", "פרטיות סודי incognito לא לשמור גלישה"),

        Entry(Cat.BAR, "toolbar", "הכפתורים והסדר שלהם", "סרגל כלים אייקונים להסתיר לסדר כפתור toolbar אימוג'י לוח"),
        Entry(Cat.BAR, "mic_strip", "מיקרופון ליד ההצעות", "הקלטה דיבור הכתבה mic"),

        Entry(Cat.ACCESS, "easy", "מצב גדול וברור", "נגישות ראייה מבוגרים קשה לראות גדול ענק accessibility"),
        Entry(Cat.ACCESS, "contrast", "ניגודיות גבוהה", "שחור לבן קונטרסט contrast ראייה"),
        Entry(Cat.ACCESS, "bold", "אותיות מודגשות", "עבה בולט bold ראייה"),
        Entry(Cat.ACCESS, "big_strip", "הצעות וכלים גדולים", "סרגל גדול מילים גדולות פס הצעות ראייה"),

        Entry(Cat.FEEL, "vibrate", "רטט בהקשה", "ויברציה רטט haptic vibrate"),
        Entry(Cat.FEEL, "vibrate_level", "עוצמת הרטט", "חזק חלש ויברציה"),
        Entry(Cat.FEEL, "sound", "צליל בהקשה", "קול קליק sound רעש תקתוק"),
        Entry(Cat.FEEL, "volume", "עוצמת הצליל", "ווליום volume חזק חלש קול"),
        Entry(Cat.FEEL, "voice", "הקלדה קולית", "מיקרופון הכתבה דיבור voice mic הרשאה להקליט"),

        Entry(Cat.FEEL, "voice_marks", "סימנים בדיבור", "פיסוק הקלטה מיקרופון פסיק נקודה סימן שאלה שורה חדשה הכתבה"),
        Entry(Cat.FEEL, "voice_long", "להמשיך להקשיב בין משפטים", "הקלטה ארוכה רצופה מיקרופון נעצר דיבור"),

        Entry(Cat.FX, "fx", "אפקט בלחיצה", "אפקטים ניצוצות בועות קוביות קונפטי ברק לבבות דיו פיקסלים כוכבים אש חלקיקים effects הנפשה"),
        Entry(Cat.FX, "fx_moments", "רגעים מיוחדים", "גל שליחה אנטר חגיגה 100 מילים אימוג'י עולה"),
        Entry(Cat.FX, "buddy", "חבר למקלדת", "דמות חיה חתול רובוט דרקון תמנון רוח קובייה חמוד מלווה buddy pet"),
        Entry(Cat.FX, "sound_pack", "סוג הצליל", "צלילים מכונת כתיבה מכנית פסנתר תופים טיפות עץ 8 ביט sound pack"),
        Entry(Cat.FX, "vibrate_feel", "תחושת הרטט", "ויברציה רך חד כפול haptic"),

        Entry(Cat.CLIP, "clip_history", "היסטוריית העתקות", "הדבקה לוח clipboard העתק הדבק"),
        Entry(Cat.CLIP, "clip_shots", "צילומי מסך להדבקה", "תמונות screenshot צילום גלריה הרשאה"),
        Entry(Cat.CLIP, "clip_clear", "ניקוי ההיסטוריה", "מחיקה למחוק העתקות"),

        Entry(Cat.AI, "ai_on", "הפעלת בינה מלאכותית", "ai gpt claude קלוד gemini groq חכם שכתוב"),
        Entry(Cat.AI, "ai_provider", "ספק", "claude קלוד anthropic google gemini groq openai שרת"),
        Entry(Cat.AI, "ai_key", "מפתח API", "סיסמה קוד api key טוקן להדביק"),
        Entry(Cat.AI, "ai_test", "בדיקת חיבור", "עובד לא עובד test בדוק"),
        Entry(Cat.AI, "credit", "מד קרדיט", "כמה נשאר יתרה כסף דולר מכסה תקציב עלות מחיר שימוש claude credit"),
        Entry(Cat.AI, "ai_model", "מודל", "model רשימת מודלים מומלצים כתובת שרת flash haiku sonnet opus"),
        Entry(Cat.AI, "photo_ai", "תמונות כמו צילום", "תמונה צילום google גוגל nano banana gemini יצירת תמונות מדבקה"),
        Entry(Cat.AI, "answer_lang", "שפת התשובות", "עברית אנגלית english hebrew הסבר סיכום עונה"),
        Entry(Cat.AI, "style", "הסגנון שלי", "ניסוח שכתוב טון כתיבה"),
        Entry(Cat.MINE, "mine", "כפתורים משלי", "קסמים כפתור אישי פעולה prompt ניסוח דוגמאות"),
        Entry(Cat.AI, "translate", "תרגום חי", "שפה אנגלית עברית translate לתרגם"),

        Entry(Cat.SHORTCUTS, "shortcuts", "קיצורי טקסט", "קיצור כתובת חתימה snippets מהיר ראשי תיבות"),
        Entry(Cat.SHORTCUTS, "learned", "מילים שנלמדו", "מחיקת מילים למידה מילון אישי לשכוח"),

        Entry(Cat.BACKUP, "backup", "גיבוי", "שמירה drive שיתוף העברה לטלפון חדש backup"),
        Entry(Cat.BACKUP, "restore", "שחזור מגיבוי", "להחזיר restore ייבוא"),

        Entry(Cat.HELP, "guide", "מדריך קצר", "איך עושים עזרה הסבר טיפים פסיק דגש גרש ניקוד מחשבון תאריך עברי סרגל כלים אימוג'י סמן ביטול help"),
        Entry(Cat.HELP, "check", "בדיקה ודיווח", "דוח בעיה באג תקלה report"),
        Entry(Cat.HELP, "faults", "תקלות שנרשמו", "קריסה באג לוג crash log"),
        Entry(Cat.ABOUT, "about", "גרסה ומה חדש", "עדכון version גירסה חדש"),
        Entry(Cat.ABOUT, "licenses", "רישיונות", "קרדיט מקורות גופנים מילונים license"),
    )

    fun title(key: String) = ALL.first { it.key == key }.title

    /** Lower case, no niqqud / quotes, final letters as regular ones: "רש\"י" = "רשי", "מילים" ~ "מילימ". */
    fun norm(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s.lowercase()) when (ch) {
            in '\u0591'..'\u05BD', in '\u05BF'..'\u05C7', '"', '\'', '\u05F3', '\u05F4' -> {}
            'ך' -> sb.append('כ'); 'ם' -> sb.append('מ'); 'ן' -> sb.append('נ'); 'ף' -> sb.append('פ'); 'ץ' -> sb.append('צ')
            else -> sb.append(if (ch.isLetterOrDigit()) ch else ' ')
        }
        return sb.toString().trim()
    }

    private fun words(s: String) = norm(s).split(' ').filter { it.isNotEmpty() }

    /** How well one typed word fits one indexed word (0 = not at all). */
    private fun fit(q: String, w: String): Int = when {
        w == q -> 10
        w.startsWith(q) -> 8
        // "הרטט", "לתיקון": a one-letter Hebrew prefix, on either side.
        w.length > 2 && w[0] in PREFIX && w.startsWith(q, 1) -> 6
        q.length > 3 && q[0] in PREFIX && w.startsWith(q.substring(1)) -> 6
        q.length >= 3 && w.contains(q) -> 3
        // "מילה" finds "מילים", "צלילים" finds "צליל": the same first letters, other ending.
        q.length >= 4 && w.length >= 4 && w.startsWith(q.dropLast(1)) -> 3
        q.length >= 5 && w.length >= 3 && q.startsWith(w) -> 2
        else -> 0
    }

    /** Settings that match all the words of [query], best first. */
    fun search(query: String): List<Entry> {
        val q = words(query)
        if (q.isEmpty()) return emptyList()
        return ALL.mapNotNull { e ->
            val title = words(e.title); val other = words(e.words) + words(e.cat.title)
            var score = 0
            for (t in q) {
                val a = title.maxOf { fit(t, it) } * 3; val b = other.maxOf { fit(t, it) }
                if (a == 0 && b == 0) return@mapNotNull null
                score += maxOf(a, b)
            }
            e to score
        }.sortedByDescending { it.second }.map { it.first }
    }

    private const val PREFIX = "הבלושמכ"
}
