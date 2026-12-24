package il.elharar.keyboard

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/** An AI button the user made: [wish] says in their own words what it does with a text. */
data class MyAction(val id: String, val name: String, val icon: String, val wish: String)

/** The user's own buttons, in their order. Kept in the settings on the phone; a wish is sent only when its button is tapped. */
object MyActions {
    const val MAX = 24
    const val NAME = 24
    const val WISH = 600
    const val ICON = "✨"
    val ICONS = listOf("✨", "💼", "💬", "📝", "❤️", "😎", "🔥", "🎯", "✅", "📌", "🙏", "🎉", "📣", "🧠", "👑", "🌟", "🛠️", "📚", "🏠", "🎓", "🕊️", "⚡", "🌍", "🎨")
    /** Ready ones to start from. */
    val EXAMPLES = listOf(
        MyAction("ex_work", "הודעה לעבודה", "💼", "תכתוב את זה כמו הודעה לעבודה: קצר, ברור ומכובד, בלי אימוג'ים"),
        MyAction("ex_family", "לקבוצה המשפחתית", "🏠", "תכתוב את זה חם ושמח, כמו הודעה לקבוצה של המשפחה, עם אימוג'י אחד או שניים"),
        MyAction("ex_calm", "להירגע לפני ששולחים", "🕊️", "תגיד את אותו הדבר בלי כעס: רגוע, ענייני ומכבד, אבל שיישאר ברור מה מפריע לי ומה אני רוצה"),
        MyAction("ex_sell", "מודעת מכירה", "📣", "תהפוך את זה למודעה למכירה: כותרת קצרה, שלוש נקודות חזקות ומחיר אם כתבתי. בלי הגזמות"),
        MyAction("ex_service", "פנייה לשירות לקוחות", "🎯", "תכתוב מזה פנייה לשירות לקוחות: מה קרה, מתי, ומה אני מבקש שייעשה. מנומס אבל תקיף"),
        MyAction("ex_two", "עברית וגם אנגלית", "🌍", "תכתוב את הטקסט פעם אחת בעברית, ומתחתיו את אותו הדבר באנגלית טבעית"),
    )

    fun all(p: Prefs): List<MyAction> = parse(p.myActions)
    fun parse(json: String): List<MyAction> = if (json.isEmpty()) emptyList() else try {
        val a = JSONArray(json)
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { MyAction(it.optString("id"), it.optString("name"), it.optString("icon").ifEmpty { ICON }, it.optString("wish")) }
            .filter { it.id.isNotEmpty() && it.name.isNotBlank() && it.wish.isNotBlank() }.distinctBy { it.id }.take(MAX)
    } catch (_: Exception) { emptyList() }

    fun save(p: Prefs, l: List<MyAction>) {
        p.myActions = if (l.isEmpty()) "" else JSONArray().apply { for (m in l.take(MAX)) put(JSONObject().put("id", m.id).put("name", m.name).put("icon", m.icon).put("wish", m.wish)) }.toString()
    }

    /** Adds [m] at the end, or puts it in place of the one with its id. Returns what is wrong, or null. */
    fun put(p: Prefs, m: MyAction): String? {
        val l = all(p); val at = l.indexOfFirst { it.id == m.id }
        val n = m.copy(name = m.name.trim().take(NAME), wish = m.wish.trim().take(WISH))
        when {
            n.name.isEmpty() || n.wish.isEmpty() -> return "צריך שם, ומה הכפתור עושה"
            Secrets.inText(n.wish) || Secrets.inText(n.name) -> return "יש כאן משהו שנראה כמו מפתח או סיסמה. לא נשמר"
            at < 0 && l.size >= MAX -> return "יש כבר $MAX כפתורים. מוחקים אחד כדי להוסיף"
        }
        save(p, if (at < 0) l + n else l.toMutableList().also { it[at] = n })
        return null
    }
    fun remove(p: Prefs, id: String) = save(p, all(p).filter { it.id != id })
    fun move(p: Prefs, id: String, by: Int): Int {
        val l = all(p).toMutableList(); val i = l.indexOfFirst { it.id == id }; val to = i + by
        if (i < 0 || to !in l.indices) return i
        l.add(to, l.removeAt(i)); save(p, l); return to
    }
    fun newId() = "m" + java.lang.Long.toString(System.nanoTime(), 36)

    /** From a backup: only those that aren't here yet. */
    fun merge(p: Prefs, json: String) {
        val have = all(p)
        save(p, have + parse(json).filter { n -> have.none { it.id == n.id || it.name == n.name && it.wish == n.wish } && !Secrets.inText(n.wish) })
    }
}

/** Settings: the user's own AI buttons. */
class MineScreen(a: SettingsActivity) : Screen(a, Cat.MINE) {
    override fun build() {
        val l = MyActions.all(prefs)
        body.addView(ui.text("כותבים פעם אחת, במילים שלכם, מה לעשות עם הטקסט. מאז זו לחיצה אחת: בכלים, תחת \"קסמים\".", 14f, ui.sub).apply { setPaddingRelative(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(12)) })
        val c = card {
            if (l.isEmpty()) note("אין עדיין כפתורים. אפשר להתחיל מאחת הדוגמאות שלמטה.")
            for ((i, m) in l.withIndex()) {
                val r = row(m, false) { edit(m) }.apply { tag = m.id }
                fun move(by: Int, icon: String, label: String) {
                    val can = i + by in l.indices
                    r.addView(ui.iconButton(icon, "${m.name}: $label", if (can) ui.text else ui.sub) {
                        val to = MyActions.move(prefs, m.id, by); rebuild()
                        // The row was built again somewhere else: a screen reader stays on it and hears where it is now.
                        body.findViewWithTag<View>(m.id)?.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
                        body.announceForAccessibility("${m.name}, מקום ${to + 1}")
                    }.apply { if (!can) { isEnabled = false; alpha = 0.3f } })
                }
                if (l.size > 1) { move(-1, "up", "להזיז למעלה"); move(1, "hide", "להזיז למטה") }
                addView(r)
            }
            buttonBar(ui.button("כפתור חדש", Ui.Kind.PRIMARY, "plus") { edit(null) })
        }
        anchors["mine"] = c
        val left = MyActions.EXAMPLES.filter { e -> l.none { it.id == e.id } }
        if (left.isNotEmpty()) section("דוגמאות להתחלה", "לחיצה מוסיפה. אחר כך אפשר לשנות הכול") {
            for (e in left) addView(row(e, true) { MyActions.put(prefs, e)?.let { a.toast(it) } ?: a.toast("\"${e.name}\" נוסף"); rebuild() }.apply {
                addView(IconView(ui.ctx, "plus", ui.accent, ui.dp(22)), LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)))
                contentDescription = "להוסיף: ${e.name}. ${e.wish}"
            })
        }
        body.addView(ui.text("כשלוחצים על כפתור, הטקסט ומה שכתבתם כאן נשלחים אל ${AiProvider.displayName(prefs.aiProvider)}. התוצאה מוצגת לפני שמשהו משתנה.", 13.5f, ui.sub).apply { setPaddingRelative(ui.dp(4), ui.dp(16), ui.dp(4), 0) })
    }

    /** [whole]: all of the wish is shown, else its first lines. */
    private fun row(m: MyAction, whole: Boolean, tap: () -> Unit) = ui.row().apply {
        minimumHeight = ui.dp(72); setPaddingRelative(ui.dp(14), ui.dp(10), ui.dp(8), ui.dp(10)); background = ui.ripple(null, 0f)
        setOnClickListener { tap() }
        addView(FrameLayout(ui.ctx).apply { background = ui.round(ui.soft, 14f); addView(IconView(ui.ctx, m.icon, ui.accent, ui.dp(24)), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)) }, LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)))
        val t = ui.column()
        t.addView(ui.text(m.name, 16f, ui.text, ui.medium))
        t.addView(ui.text(m.wish.replace('\n', ' '), 13.5f, ui.sub).apply { if (!whole) { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }; setPaddingRelative(0, ui.dp(3), 0, 0) })
        addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(12); marginEnd = ui.dp(4) })
    }

    private fun edit(m: MyAction?) {
        val name = ui.edit("שם קצר, למשל: הודעה לעבודה", m?.name ?: ""); val wish = ui.edit("מה לעשות עם הטקסט? למשל: תכתוב את זה קצר ומכובד", m?.wish ?: "", multi = true).apply { minLines = 3; maxLines = 7 }
        name.filters = arrayOf(android.text.InputFilter.LengthFilter(MyActions.NAME)); wish.filters = arrayOf(android.text.InputFilter.LengthFilter(MyActions.WISH))
        var icon = m?.icon ?: MyActions.ICON
        val cells = ArrayList<Pair<String, View>>()
        fun tint() { for ((i, v) in cells) v.background = ui.ripple(ui.round(if (i == icon) ui.soft else ui.field, 14f).apply { if (i == icon) setStroke(ui.dp(2), ui.accent) }, 14f) }
        val grid = CellGrid(ui.ctx, 6, ui.dp(6)).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            for ((n, i) in (listOf(icon) + MyActions.ICONS).distinct().withIndex()) addView(FrameLayout(ui.ctx).apply {
                minimumHeight = ui.dp(44); addView(IconView(ui.ctx, i, ui.accent, ui.dp(23)), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
                contentDescription = "סמל ${n + 1}"; Ui.asRadio(this) { i == icon }
                setOnClickListener { icon = i; tint() }; cells += i to this
            })
        }
        tint()
        val s = Sheet(ui, if (m == null) "כפתור חדש" else "עריכת כפתור").add(name, 16).add(wish, 10).add(grid, 12)
        if (m != null) s.add(ui.button("מחיקת הכפתור", Ui.Kind.DANGER, "trash") { MyActions.remove(prefs, m.id); s.dismiss(); a.toast("\"${m.name}\" נמחק"); rebuild() }, 14)
        s.button("שמירה", Ui.Kind.PRIMARY) {
            val bad = MyActions.put(prefs, MyAction(m?.id ?: MyActions.newId(), name.text.toString(), icon, wish.text.toString()))
            if (bad != null) a.toast(bad) else rebuild()
            bad == null
        }.button("ביטול").show()
    }
}
