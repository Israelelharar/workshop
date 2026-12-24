package il.elharar.keyboard

/** One ready magic. [hint]: what to ask when the field is empty; "" = it needs nothing and picks a subject by itself. */
class Spell(
    val id: String, val label: String, val icon: String, val hint: String, val system: (style: String) -> String,
    val shape: Shape = Shape.TEXT, val depth: Int = 0, val use: Job.Use = Job.Use.REPLACE, val labels: List<Pair<String, String>> = emptyList(), val refine: Boolean = false,
)

/** The groups of the "קסמים" panel. The instructions are in English (models follow them best); the answer is in the language of the text. */
object Spells {
    private const val ABOUT = "על מה? כמה מילים ואמשיך"
    private fun style(id: String, label: String, icon: String, what: String, depth: Int = 0) = Spell(id, label, icon, ABOUT, { Ask.rework(what) }, depth = depth, refine = true)
    private fun write(id: String, label: String, icon: String, hint: String, what: String) = Spell(id, label, icon, hint, { Ask.write(what, it) }, refine = true)
    private fun help(id: String, label: String, icon: String, what: String, use: Job.Use = Job.Use.INSERT) = Spell(id, label, icon, "איזה טקסט?", { Ask.rework(what) }, use = use)
    private fun game(id: String, label: String, icon: String, what: String, shape: Shape = Shape.TEXT) = Spell(id, label, icon, "", { Ask.about(what, shape == Shape.TEXT) }, shape, use = Job.Use.INSERT)
    private fun code(id: String, label: String, icon: String, hint: String, what: String, use: Job.Use = Job.Use.INSERT) = Spell(id, label, icon, hint, { Ask.code(what) }, Shape.CODE, 1, use)

    val THREE = listOf("⚡" to "קצרה", "🤗" to "חמה", "😄" to "מצחיקה")

    val HELP = listOf(
        help("simple", "הסבר פשוט", "💡", "Explain what the text says so that anyone understands it: everyday words, short sentences, and a small example where it helps. Say what it means in practice, not only what the words mean."),
        help("points", "נקודות עיקריות", "📌", "Give the main points of the text as three to six short lines, the most important first. Each line starts with \"• \" and holds one point."),
        help("tasks", "רשימת משימות", "✅", "Take out of the text everything that somebody has to do, as a list. Each line starts with \"☐ \" and a verb, with who and by when if the text says so. Add no tasks of your own. If there is nothing to do in it, say so in one short sentence."),
        Spell("tone", "איך זה נשמע?", "🌡️", "איזו הודעה לבדוק?", { Ask.rework("The user is about to send the text and wants to know how it will sound to the one who reads it. Be honest and kind. Answer exactly in this form:\n" +
            "### one emoji and the tone in two to four words\none or two short sentences, spoken to the user: how it may be taken, and which words cause that. This part is in %ME%\n" +
            "### better\nthe text itself, in its own language, with the least change that makes it land well\n" +
            "If it already sounds right, say so and leave out the part \"### better\".", plain = false) }, Shape.TONE, labels = listOf("✍️" to "נוסח מוצע")),
        help("emoji", "להוסיף אימוג'ים", "😊", "Add fitting emoji to the text, one or two for a sentence, at the places where they help. Change no word.", Job.Use.REPLACE),
        Spell("longer", "ארוך יותר", "↔️", ABOUT, { Ask.rework("Make the text about twice as long: develop what is already in it and make it flow, in the same tone. No padding.") + Ask.own(it) }, refine = true),
        Spell("three", "3 נוסחים", "🔀", "איזה טקסט לנסח?", { Ask.picks("Write the text in three clearly different ways, all with the same meaning and facts: first short and direct; second warm and personal; third polite and professional.", "") }, Shape.PICKS,
            labels = listOf("⚡" to "קצר וישיר", "🤗" to "חם ואישי", "💼" to "מכובד")),
        Spell("story", "סיפור באימוג'ים", "🎬", "איזה משפט לספר?", { Ask.about("Tell the text with emoji only, in the order things happen: five to twelve emoji, no words, so that a friend could guess it. Be clever, not literal word by word.") }, use = Job.Use.INSERT),
    )
    val WRITE = listOf(
        write("birthday", "ברכת יום הולדת", "🎂", "למי? למשל: אחותי, בת 30, אוהבת ים", "Write a birthday greeting that sounds personal and not like a printed card: three to five sentences, warm, with something about this person from the details, and a wish at the end. One or two emoji."),
        write("thanks", "תודה", "🙏", "למי ועל מה? למשל: לשכן, על העזרה בהובלה", "Write a thank-you message: two to four sentences that say exactly what the thanks are for and what it meant. Sincere, not exaggerated."),
        write("sorry", "התנצלות", "💐", "למי ועל מה? למשל: לחבר, שאיחרתי", "Write an apology: two to four sentences. Say what happened, take responsibility without excuses and without blaming the other, and offer to make it right. Honest, not dramatic."),
        write("no", "סירוב מנומס", "✋", "למה לסרב? למשל: הזמנה לחתונה בשבת", "Write a polite refusal: two or three sentences with a clear no, thanks for the offer, and a kind ending. No long excuses, and no invented reason."),
        write("pay", "תזכורת לתשלום", "💸", "מי, כמה ועל מה? למשל: 200 שקל על הנסיעה", "Write a gentle reminder about money that is owed: two or three friendly sentences, clear about the sum and what it is for if given, assuming it was simply forgotten. No pressure and no apology for asking."),
        write("invite", "הזמנה לאירוע", "💌", "לאיזה אירוע, מתי ואיפה?", "Write an invitation: a short happy opening, then what, when and where, each on its own line with a fitting emoji, and a request to answer. Leave out a line whose detail isn't given."),
        write("post", "פוסט", "📣", "על מה הפוסט?", "Write a post for social media: a first line that makes people stop, two or three short paragraphs in a natural voice, and a question or thought at the end. At most three emoji and no hashtags."),
        Spell("titles", "כותרות", "📰", "למה צריך כותרת?", { Ask.picks("Write three different titles for the text or for what it describes, each of at most eight words: first a clear one that says what it is; second one that makes people curious, but honestly; third a witty one.", "") }, Shape.PICKS, use = Job.Use.INSERT,
            labels = listOf("🎯" to "ברורה", "👀" to "מסקרנת", "😏" to "שנונה")),
    )
    val STYLES = listOf(
        style("rhyme", "שיר בחרוזים", "🎵", "Turn the text into a short poem in rhyme: two or three stanzas of four lines, where lines two and four of each stanza truly rhyme (in Hebrew the last syllables must sound the same) and the rhythm is even. Playful and musical.", 1),
        style("pirate", "כמו שודד ים", "🏴‍☠️", "Rewrite the text as an old pirate captain would say it: shouts, the sea, a ship, treasure and rum, full of bravado. About as long as the text, and still understandable."),
        style("bible", "עברית תנ\"כית", "📜", "Rewrite the text in the grand style of ancient chronicles: in Hebrew, biblical Hebrew with the narrative vav (ויהי, ויאמר), parallel phrases and old words; in another language, its archaic scripture style. Keep today's things and names, which makes it funny. Quote no real verses.", 1),
        style("drama", "דרמטי מדי", "🎭", "Rewrite the text as if it were the most dramatic moment in history: pauses, great emotion, fate and thunder, far out of proportion. Two to five sentences."),
        style("news", "קריין חדשות", "🎙️", "Rewrite the text as breaking news read by a television anchor: an urgent opening, serious tone, \"our sources report\", and a short sign-off. Name no real channel or person that isn't in the text."),
        style("kids", "סיפור לילדים", "🧸", "Tell the text as a bedtime story for a child of five: simple words, short sentences, a small hero, a little wonder and a good ending. Six to ten sentences."),
        style("romance", "רומנטי", "🌹", "Rewrite the text in a romantic, tender voice, like a love letter: warm images and gentle words, about as long as the text, sweet but not vulgar."),
        style("law", "כמו עורך דין", "⚖️", "Rewrite the text as a formal letter from an overly careful lawyer: \"whereas\", \"hereinafter\", numbered clauses, for a perfectly ordinary matter. Humorous. Cite no real laws."),
    )
    val GAMES = listOf(
        game("riddle", "חידה", "🧩", "Write an original riddle connected to the subject in the text: two to four short lines that give fair hints without naming the answer, and one clear answer. Answer exactly in this form:\n### riddle\nthe riddle\n### answer\nthe answer in a few words", Shape.QUIZ),
        game("joke", "בדיחה", "😂", "Tell one short, clean joke connected to the subject in the text. A real surprise at the end, suitable for children and grandparents, at nobody's expense: no peoples, religions, politics or looks. No explanation of the joke."),
        game("fact", "עובדה מפתיעה", "🤯", "Tell one surprising fact connected to the subject in the text, in one or two sentences. Only something well established that you are sure of; not a popular myth. Start straight with the fact."),
        game("rather", "מה עדיף?", "🤔", "Write one question of the kind \"what would you rather\" connected to the subject in the text, to get a chat going: two funny or hard choices that are equally tempting, in one or two sentences, with nothing after it."),
    )
    val CODE = listOf(
        code("write_code", "כתוב קוד", "💻", "מה הקוד צריך לעשות?", "Write code that does what the text describes. If it names no language, choose the one that fits best. One block with all the code, short comments only where needed. After it, at most two short sentences: how to run or use it."),
        code("fix_code", "תקן קוד", "🔧", "איזה קוד לתקן?", "Find and fix what is wrong in the code. First one block with the whole corrected code, changing nothing that works. After it, one short line for each thing that was fixed. If nothing is wrong, say so.", Job.Use.REPLACE),
        code("explain_code", "הסבר קוד", "🔍", "איזה קוד להסביר?", "Explain what the code does to someone who is not a programmer: first one sentence with the whole idea, then the steps in order, each in a short sentence. Mention a bug or a danger if there is one. Repeat no code unless it is needed.", Job.Use.READ),
        code("regex", "ביטוי רגולרי", "🧬", "מה למצוא? למשל: מספרי טלפון", "Write one regular expression that matches what the text describes. A block with only the expression, without slashes around it. After it, in three short lines: what it matches, an example that matches, and one that doesn't."),
        code("excel", "נוסחת אקסל", "📊", "מה לחשב? למשל: סכום עמודה B אם A גדול מ-10", "Write a spreadsheet formula that does what the text describes. A block with only the formula, starting with =, with English function names and commas between the arguments. After it, one or two short sentences: where to put it and which cells to change. Prefer functions that work in every version."),
    )
    val GROUPS = listOf(Triple("לעזור לי", "💡", HELP), Triple("לכתוב בשבילי", "✍️", WRITE), Triple("סגנונות", "🎭", STYLES), Triple("משחקים", "🎲", GAMES), Triple("קוד", "💻", CODE))
    val ALL = GROUPS.flatMap { it.third }

    /** Something to start from when nothing was written, so that every game is another one. */
    val SUBJECTS = listOf("הים", "החלל", "חתולים", "כלבים", "אוכל", "קפה", "גשם", "כדורגל", "מוזיקה", "גוף האדם", "ים המלח", "דבורים", "שינה", "מחשבים", "היסטוריה", "דינוזאורים", "ירושלים", "טיולים", "מתמטיקה", "צבעים",
        "ציפורים", "שוקולד", "המצאות", "הירח", "שפות", "בית ספר", "רכבות", "תמנונים", "זמן", "הרים")
}

/** "קסמים": one-tap things to do with what is written in the field, and the buttons the user made. */
class MagicFeature(host: KeyboardHost, private val see: SeeFeature? = null) : AnswerFeature(host) {
    override val id = "magic"
    private sealed class Ui {
        object Main : Ui()
        class Confirm(val message: String, val copied: Boolean) : Ui()
        class Note(val title: String, val text: String) : Ui()
        class Icon(val wish: String, val name: String) : Ui()
        object Examples : Ui()
    }
    private var ui: Ui = Ui.Main

    override val onText = true
    override fun tiles(): List<PanelEl.Btn> = if (!host.ai.isReady()) emptyList() else listOf(
        PanelEl.Btn("קסמים", "wand", look = PanelEl.Look.TILE, ai = true) { ui = Ui.Main; enter() },
        PanelEl.Btn("3 תשובות", "chat", look = PanelEl.Look.TILE, ai = true) { replies() },
    )

    /** The marking changed in the field: the line that says what will be worked on follows it. */
    override fun fieldChanged() { if (state is State.Home && ui === Ui.Main) host.refresh(this) }

    private fun show(u: Ui) { ui = u; state = State.Home; host.open(this) }

    override fun home(): List<PanelEl> {
        val l = ArrayList<PanelEl>()
        when (val u = ui) {
            Ui.Main -> main(l)
            is Ui.Confirm -> {
                l += PanelEl.Title("להציע 3 תשובות להודעה הזו?", "reply")
                l += PanelEl.Body(u.message.trim().let { if (it.length > 700) it.take(700) + "…" else it }, boxed = true)
                l += PanelEl.Body((if (u.copied) "זה הטקסט האחרון שהעתקת." else "לא העתקת הודעה, אז זה מה שכתוב בשדה.") + " הוא יישלח אל ${host.ai.providerName()} רק אם תאשר.", tone = PanelEl.Tone.NOTE)
                l += PanelEl.Btn("כן, 3 תשובות", "done", BarStyle.CHIP_ACCENT, footer = true) {
                    ui = Ui.Main
                    run(Job("3 תשובות", "reply", Ask.replies(host.prefs.styleProfile), u.message, Shape.PICKS, labels = Spells.THREE))
                }
                see?.let { s -> l += PanelEl.Btn("מצילום מסך", "image", footer = true) { ui = Ui.Main; s.start() } }
                l += PanelEl.Btn("ביטול", "close", footer = true) { show(Ui.Main) }
            }
            is Ui.Note -> {
                l += PanelEl.Empty(u.title, u.text, "chat")
                see?.let { s -> l += PanelEl.Btn("מצילום מסך", "image", BarStyle.CHIP_ACCENT, footer = true) { ui = Ui.Main; s.start() } }
                l += PanelEl.Btn("חזרה", "close", footer = true) { show(Ui.Main) }
            }
            is Ui.Icon -> {
                l += PanelEl.Title("איזה סמל לכפתור \"${u.name}\"?", "✨")
                for (i in MyActions.ICONS) l += PanelEl.Btn("סמל $i", i, iconOnly = true) {
                    MyActions.put(host.prefs, MyAction(MyActions.newId(), u.name, i, u.wish))?.let { host.toast(it) } ?: host.toast("הכפתור \"${u.name}\" מוכן")
                    show(Ui.Main)
                }
            }
            Ui.Examples -> {
                val have = MyActions.all(host.prefs)
                l += PanelEl.Title("דוגמאות: לחיצה מוסיפה", "✨")
                for (e in MyActions.EXAMPLES.filter { e -> have.none { it.id == e.id } }) l += PanelEl.Card(e.wish, e.name, e.icon) { MyActions.put(host.prefs, e)?.let { host.toast(it) } ?: host.toast("\"${e.name}\" נוסף"); show(Ui.Main) }
                l += PanelEl.Btn("כפתור משלי", "✏️", BarStyle.CHIP_ACCENT, footer = true) { create() }
                l += PanelEl.Btn("חזרה", "close", footer = true) { show(Ui.Main) }
            }
        }
        return l
    }

    private fun tile(label: String, icon: String, onLong: (() -> Unit)? = null, act: () -> Unit) = PanelEl.Btn(label, icon, look = PanelEl.Look.TILE, ai = true, onLong = onLong, action = act)

    private fun main(l: ArrayList<PanelEl>) {
        val f = host.field(); val text = f?.let { it.selected.ifEmpty { it.whole } }.orEmpty()
        l += PanelEl.Title("קסמים", "wand", btn = last?.let { d -> PanelEl.Btn("התשובה האחרונה", "undo", look = PanelEl.Look.LINK) { state = d; host.open(this) } })
        l += PanelEl.Body(if (text.isBlank()) "השדה ריק: בוחרים, וכותבים בכמה מילים על מה." else (if (f!!.selected.isNotEmpty()) "על מה שסימנת: " else "על הטקסט: ") + short(text, 60), tone = PanelEl.Tone.NOTE)
        val mine = MyActions.all(host.prefs)
        // Who has none yet meets the ready ones first.
        if (mine.isNotEmpty()) own(l, mine)
        l += PanelEl.Title("לענות להודעה", "💬", group = true)
        l += tile("3 תשובות", "💬") { replies() }
        see?.let { s -> l += tile("מצילום מסך", "📷") { s.start() } }
        for ((title, icon, spells) in Spells.GROUPS) {
            l += PanelEl.Title(title, icon, group = true)
            for (s in spells) l += tile(s.label, s.icon) { cast(s) }
        }
        if (mine.isEmpty()) own(l, mine)
        l += PanelEl.Body("הטקסט נשלח אל ${host.ai.providerName()} רק כשלוחצים, והתוצאה מוצגת לפני שמשהו משתנה.", tone = PanelEl.Tone.NOTE)
    }

    private fun own(l: ArrayList<PanelEl>, mine: List<MyAction>) {
        l += PanelEl.Title("הכפתורים שלי", "⭐", group = true, btn = if (mine.isEmpty()) null else PanelEl.Btn("עריכה", "settings", look = PanelEl.Look.LINK) { host.openSettings("mine") })
        for (m in mine) l += tile(m.name, m.icon, onLong = { host.openSettings("mine") }) { cast(Spell(m.id, m.name, m.icon, "על איזה טקסט?", { Ask.mine(m.wish, it) }, refine = true)) }
        if (mine.isEmpty()) {
            l += PanelEl.Body("כפתור שעושה בדיוק מה שביקשת, במילים שלך.", tone = PanelEl.Tone.NOTE)
            l += PanelEl.Btn("כפתור חדש", "✏️") { create() }
            l += PanelEl.Btn("מדוגמה", "✨") { show(Ui.Examples) }
        } else if (mine.size < MyActions.MAX) l += tile("כפתור חדש", "✏️") { create() }
    }

    private fun cast(s: Spell) {
        val f = host.field() ?: run { host.toast("האפליקציה לא ענתה, אפשר ללחוץ שוב"); return }
        val text = f.selected.ifEmpty { f.whole }
        fun go(t: String, over: MyKeyboardService.Snapshot?, fresh: (() -> String)? = null) =
            run(Job(s.label, s.icon, s.system(host.prefs.styleProfile), t, s.shape, s.depth, s.use, over, labels = s.labels, fresh = fresh, refine = s.refine))
        when {
            text.isNotBlank() -> go(text, f)
            s.hint.isEmpty() -> { val any = { Spells.SUBJECTS.random() }; go(any(), null, any) }
            else -> host.ask(Prompt(s.hint, "קדימה", s.icon, onCancel = { host.open(this) }) { go(it, null) })
        }
    }

    /** As with the usual "suggest a reply": a copied text can be anything, so it is shown first and sent only after a yes. */
    private fun replies() {
        val c = host.copied(); val field = host.fieldText()
        show(when {
            c == null || c.isBlank() && Secrets.inText(field) -> Ui.Note("זה נראה כמו מפתח או סיסמה", "לכן שום דבר לא נשלח. אפשר להעתיק את ההודעה שקיבלת, ולנסות שוב.")
            c.isNotBlank() -> Ui.Confirm(c, true)
            field.isNotBlank() -> Ui.Confirm(field, false)
            else -> Ui.Note("על איזו הודעה לענות?", "לוחצים לחיצה ארוכה על ההודעה שקיבלת, מעתיקים, וחוזרים לכאן. אפשר גם מצילום מסך של השיחה.")
        })
    }

    /** What it does, then its name, then its icon. */
    private fun create() {
        val back = { show(Ui.Main) }
        host.ask(Prompt("מה לעשות עם הטקסט? למשל: קצר ומכובד", "המשך", "✏️", onCancel = back) { wish ->
            if (Secrets.inText(wish)) { host.toast("זה נראה כמו מפתח או סיסמה. לא נשמר"); back(); return@Prompt }
            host.ask(Prompt("איך לקרוא לכפתור?", "המשך", "✏️", onCancel = back) { name -> show(Ui.Icon(wish, name.take(MyActions.NAME))) })
        })
    }
}
