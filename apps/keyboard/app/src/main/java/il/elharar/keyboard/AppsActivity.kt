package il.elharar.keyboard

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** "What shall I build?": the user writes what he wants, waits a little, and has an app. Also the list of his apps. */
class AppsActivity : Activity() {
    private lateinit var ui: Ui
    private lateinit var root: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var body: LinearLayout
    private var box: EditText? = null
    private var draft = ""
    /** The user went back to the list while an app is being made. */
    private var aside = false
    private var front = false
    private val main = Handler(Looper.getMainLooper())
    private var clock: (() -> Unit)? = null
    private val watcher = { jobChanged() }
    private var shown: AppMaker.Job? = null
    private var apps: List<MiniApp> = emptyList()

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        CrashLog.install(this)
        ui = Ui(this)
        root = ui.column().apply { layoutDirection = View.LAYOUT_DIRECTION_RTL; setBackgroundColor(ui.bg); isFocusableInTouchMode = true }
        setContentView(root); bars(this, ui)
        root.addView(ui.row().apply {
            setPaddingRelative(ui.dp(6), ui.dp(4), ui.dp(16), ui.dp(4)); minimumHeight = ui.dp(56)
            addView(ui.iconButton("next", "חזרה") { @Suppress("DEPRECATION") onBackPressed() })
            addView(ui.text("אפליקציות קטנות", 21f, ui.text, ui.bold).apply { Ui.heading(this) }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(4) })
        })
        scroll = ScrollView(this).apply { isFillViewport = true; clipToPadding = false; isVerticalScrollBarEnabled = false }
        val side = maxOf(ui.dp(16), (resources.displayMetrics.widthPixels - ui.dp(640)) / 2)
        body = ui.column().apply { setPaddingRelative(side, ui.dp(8), side, ui.dp(36)) }
        scroll.addView(body); root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        draft = s?.getString("draft") ?: Unsent.get(this, Unsent.NEW); aside = s?.getBoolean("aside") ?: false
        AppMaker.recover(this)
        if (s == null && AppMaker.job?.done != null) AppMaker.clear(this) // made while this screen was closed: it is in the list, marked as new
        AppMaker.watchers += watcher
        if (s == null) work(intent)
        build()
    }

    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); intent = i; work(i); build() }

    /** A change or a repair the user has just asked for on the app's own screen. */
    private fun work(i: Intent?) {
        val k = i?.getStringExtra("kind") ?: return
        i.removeExtra("kind")
        val kind = AppMaker.Kind.values().firstOrNull { it.name == k && it != AppMaker.Kind.NEW } ?: return
        aside = false
        val text = i.getStringExtra("text").orEmpty(); val app = i.getStringExtra("app").orEmpty()
        // The words that waited are in the new ones now, if he saw them when he wrote.
        if (kind == AppMaker.Kind.CHANGE && Unsent.get(this, app) == i.getStringExtra("was")) Unsent.put(this, app, "")
        AppMaker.job?.let { if (it.error != null) putBack(it) } // its place is taken now
        if (AppMaker.start(this, kind, text, app)) return
        if (kind == AppMaker.Kind.CHANGE) Unsent.add(this, app, text)
        toast(if (kind == AppMaker.Kind.CHANGE) "הבקשה נשמרה. קודם נגמור את האפליקציה שנבנית עכשיו" else "עוד לא סיימתי את האפליקציה הקודמת. אפשר לנסות שוב בעוד רגע")
    }

    /** The words of a request that came to nothing: a wish goes back to the box, a change waits for its app. */
    private fun putBack(j: AppMaker.Job) {
        // A next wish that he began meanwhile stays too.
        if (j.kind == AppMaker.Kind.NEW) draft = if (draft.isBlank() || draft.trim() == j.text) j.text else j.text + "\n\n" + draft
        if (j.kind == AppMaker.Kind.CHANGE && j.appId != null) Unsent.add(this, j.appId, j.text)
    }

    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("draft", box?.text?.toString() ?: draft); o.putBoolean("aside", aside) }
    override fun onResume() { super.onResume(); front = true; AppMaker.watched = true; val d = AppMaker.job?.done; if (d != null) jobChanged() else refresh() }
    override fun onPause() { super.onPause(); front = false; AppMaker.watched = false
        val t = box?.text?.toString() ?: draft; Unsent.put(this, Unsent.NEW, if (t.trim() == AppMaker.job?.text) "" else t) } // what is being made is kept by its maker
    override fun onDestroy() { super.onDestroy(); AppMaker.watchers -= watcher; main.removeCallbacksAndMessages(null) }

    @SuppressLint("MissingSuperCall") @Deprecated("plain Activity API")
    override fun onBackPressed() { if (AppMaker.job != null && !aside) { if (AppMaker.job?.running == true) { aside = true; build() } else stop() } else finish() }

    private fun jobChanged() {
        val j = AppMaker.job
        val d = j?.done
        if (d != null) {
            // Straight into the new app if the user waited for it; otherwise it is in the list with a mark.
            if (front && !aside) { AppMaker.clear(this); if (draft.trim() == j.text) draft = ""; build(); RunActivity.open(this, d.id); return }
            if (front) { if (box?.text?.toString()?.trim() == j.text) box?.setText(""); AppMaker.clear(this); aside = false; toast("\"${d.name}\" מוכנה!"); build(); return }
            return
        }
        if (j !== shown || j?.running != true || clock == null) build() else clock?.invoke()
    }

    /** The list may have changed elsewhere. */
    fun refresh() { if (AppMaker.job == null || aside) build() }

    private fun build() {
        box?.let { draft = it.text.toString() } // what is being written stays
        main.removeCallbacksAndMessages(null); clock = null; box = null
        body.removeAllViews()
        val j = AppMaker.job; shown = j
        if (j?.running != true) aside = false // also a failure comes to the front
        when {
            j != null && !aside && j.running -> waiting(j)
            j != null && !aside && j.error != null -> failed(j)
            else -> home(j)
        }
    }

    private fun top(dp: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(dp) }
    private fun heading(s: String, sub: String? = null) {
        body.addView(ui.text(s, 14.5f, ui.sub, ui.bold).apply { setPaddingRelative(ui.dp(4), ui.dp(26), ui.dp(4), ui.dp(if (sub == null) 12 else 4)); Ui.heading(this) })
        if (sub != null) body.addView(ui.text(sub, 13.5f, ui.sub).apply { setPaddingRelative(ui.dp(4), 0, ui.dp(4), ui.dp(12)) })
    }

    // ---------- the first screen ----------

    private fun home(j: AppMaker.Job?) {
        scroll.scrollTo(0, 0)
        if (j?.running == true) busy(j)
        waitingChanges()
        val c = ui.card().apply { showDividers = 0; setPaddingRelative(0, ui.dp(20), 0, ui.dp(18)) }
        fun inner(t: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(t); marginStart = ui.dp(18); marginEnd = ui.dp(18) }
        c.addView(ui.text("מה לבנות לך?", 27f, ui.text, ui.black).also { Ui.heading(it) }, inner())
        c.addView(ui.text("כותבים במילים פשוטות, ומקבלים אפליקציה קטנה שעובדת.", 14.5f, ui.sub).apply { setPaddingRelative(0, ui.dp(6), 0, ui.dp(14)) }, inner())
        val e = ui.edit("למשל: אפליקציה שסופרת כמה כוסות מים שתיתי היום", draft, multi = true).apply {
            minLines = 3; maxLines = 8; textSize = 17f; id = R_BOX; filters = arrayOf(android.text.InputFilter.LengthFilter(AppMaker.MAX_TEXT))
        }
        box = e; c.addView(e, inner())
        val row = ui.row().apply { setPaddingRelative(ui.dp(14), 0, ui.dp(14), 0) }
        for (i in IDEAS) row.addView(TextView(this).apply {
            text = "${i.icon} ${i.name}"; textSize = 14.5f; typeface = ui.medium; setTextColor(ui.text); gravity = Gravity.CENTER; includeFontPadding = false; maxLines = 1
            background = android.graphics.drawable.InsetDrawable(ui.ripple(ui.round(ui.soft, 18f), 18f), ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4))
            setPaddingRelative(ui.dp(18), 0, ui.dp(18), 0); minHeight = ui.dp(50)
            contentDescription = "רעיון: ${i.name}"; Ui.asButton(this)
            // Only fills the box: he can still change the words, and nothing is sent.
            setOnClickListener { e.setText(i.text); e.setSelection(i.text.length); scroll.smoothScrollTo(0, 0) }
        })
        c.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(8) })
        c.addView(ui.button("לבנות", Ui.Kind.PRIMARY, "wand") { go(e) }.apply { textSize = 17f; minHeight = ui.dp(56) }, inner(10))
        c.addView(ui.text(if (AppMaker.ready(this)) "המשפט שכתבת נשלח אל ${AiClient(Prefs(this), SecureStore(this)).providerName()}, וזה הכול. האפליקציה עובדת אצלך, בלי אינטרנט." else "כדי לבנות חדשות צריך לחבר פעם אחת בינה מלאכותית. המוכנות שלמטה עובדות כבר עכשיו.", 13f, ui.sub)
            .apply { setPaddingRelative(ui.dp(2), ui.dp(14), ui.dp(2), 0) }, inner())
        body.addView(c)

        apps = try { AppStore.mine(this) } catch (_: Exception) { emptyList() }
        if (apps.isNotEmpty()) { heading("האפליקציות שלי", if (apps.size < 4) "לחיצה ארוכה: שם, מסך הבית, שיתוף ומחיקה" else null); grid(apps) }
        val r = AppStore.ready(this)
        if (r.isNotEmpty()) { heading("מוכנות לשימוש"); grid(r) }
    }

    private fun grid(l: List<MiniApp>) {
        val g = CellGrid(this, if (resources.configuration.screenWidthDp >= 600) 5 else if (resources.configuration.fontScale > 1.4f) 2 else 3, ui.dp(10))
        for (app in l) {
            val v = ui.column().apply { gravity = Gravity.CENTER_HORIZONTAL; background = ui.ripple(ui.round(ui.card, 22f), 22f); setPadding(ui.dp(8), ui.dp(16), ui.dp(8), ui.dp(14))
                setOnClickListener { RunActivity.open(this@AppsActivity, app.id, Unsent.get(this@AppsActivity, app.id)) }
                setOnLongClickListener { AppMenu(this@AppsActivity, ui, app).show(); true }
                contentDescription = app.name + if (app.fresh) ", חדשה" else ""; Ui.asButton(this, "תפריט") }
            v.addView(TileView(ui, app, ui.dp(62)), LinearLayout.LayoutParams(ui.dp(62), ui.dp(62)))
            v.addView(ui.text(app.name, 14.5f, ui.text, ui.bold).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, ui.dp(10), 0, 0); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(-1, -2))
            if (app.fresh) v.addView(ui.text("חדשה", 12.5f, ui.ok, ui.bold).apply { setPadding(0, ui.dp(4), 0, 0); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(-2, -2))
            g.addView(v)
        }
        body.addView(g)
    }

    /** Changes he asked for that were not made; a tap opens the app with the words ready to be sent. */
    private fun waitingChanges() {
        for ((app, text) in Unsent.changes(this)) {
            val r = ui.row().apply { background = ui.ripple(ui.round(ui.card, 20f), 20f); setPaddingRelative(ui.dp(14), ui.dp(10), ui.dp(4), ui.dp(10)); minimumHeight = ui.dp(64)
                setOnClickListener { RunActivity.open(this@AppsActivity, app.id, text, ask = true) }; Ui.asButton(this) }
            r.addView(TileView(ui, app, ui.dp(38)), LinearLayout.LayoutParams(ui.dp(38), ui.dp(38)))
            val t = ui.column()
            t.addView(ui.text("שינוי שמחכה ל\"${app.name}\"", 15.5f, ui.text, ui.bold))
            t.addView(ui.text(text.replace('\n', ' '), 13.5f, ui.sub).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPaddingRelative(0, ui.dp(3), 0, 0) })
            r.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(12) })
            r.addView(ui.iconButton("close", "מחיקת הבקשה ל\"${app.name}\"", ui.sub, 18f) { Unsent.put(this, app.id, ""); build() })
            body.addView(r); body.addView(View(this), LinearLayout.LayoutParams(1, ui.dp(14)))
        }
    }

    /** While one is being made and the user looks around. */
    private fun busy(j: AppMaker.Job) {
        val r = ui.row().apply { background = ui.ripple(ui.round(ui.soft, 20f), 20f); setPaddingRelative(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12)); minimumHeight = ui.dp(60); setOnClickListener { aside = false; build() }; Ui.asButton(this) }
        r.addView(IconView(this, "wand", ui.accent, ui.dp(22)))
        val t = ui.text("", 15.5f, ui.accent, ui.bold); r.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(12) })
        body.addView(r); body.addView(View(this), LinearLayout.LayoutParams(1, ui.dp(14)))
        ticking(250) { t.text = "האפליקציה נבנית: ${seconds(j.seconds)}" }
    }

    private fun go(e: EditText) {
        val s = e.text.toString().trim(); draft = s
        if (s.length < 3) { toast("צריך לכתוב מה לבנות, או לבחור רעיון"); e.requestFocus(); return }
        if (!AppMaker.ready(this)) { connect(); return }
        if (AppMaker.job?.running == true) { toast("עוד לא סיימתי את האפליקציה הקודמת. אפשר לנסות שוב בעוד רגע"); return }
        if (AppStore.full(this)) { toast("יש כבר ${AppStore.MAX_APPS} אפליקציות. כדי להוסיף צריך למחוק אחת"); return }
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(e.windowToken, 0)
        aside = false; AppMaker.start(this, AppMaker.Kind.NEW, s)
    }

    private fun connect() {
        Sheet(ui, "צריך לחבר בינה מלאכותית", "היא זאת שכותבת את האפליקציה. מחברים פעם אחת, עם מפתח אישי משלך, ומה שכתבת כאן יחכה לך.")
            .button("לחיבור", Ui.Kind.PRIMARY) { settings(); true }.button("לא עכשיו").show()
    }
    private fun settings() = startActivity(Intent(this, SettingsActivity::class.java).putExtra("section", "ai"))

    // ---------- waiting ----------

    private fun waiting(j: AppMaker.Job) {
        scroll.scrollTo(0, 0)
        body.addView(ui.text(when (j.kind) { AppMaker.Kind.NEW -> "האפליקציה שלך נבנית"; AppMaker.Kind.CHANGE -> "משנה את האפליקציה"; AppMaker.Kind.FIX -> "מתקן את האפליקציה" }, 25f, ui.text, ui.black).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER; Ui.heading(this) }, top(8))
        if (j.kind != AppMaker.Kind.FIX) body.addView(ui.text("\"${j.text.replace('\n', ' ')}\"", 15f, ui.sub).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }, top(8))
        val art = BuildView(ui, j.text.hashCode()); body.addView(art, LinearLayout.LayoutParams(-1, ui.dp(if (resources.configuration.screenHeightDp < 640) 210 else 310)).apply { topMargin = ui.dp(16) })
        val r = ui.row().apply { gravity = Gravity.CENTER }
        fun number(label: String): TextView {
            val b = ui.column().apply { background = ui.round(ui.card, 20f); setPadding(ui.dp(10), ui.dp(14), ui.dp(10), ui.dp(12)) }
            val n = ui.text("0", 30f, ui.text, ui.black).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER; fontFeatureSettings = "tnum" }
            b.addView(n); b.addView(ui.text(label, 13.5f, ui.sub).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER; setPadding(0, ui.dp(4), 0, 0) })
            r.addView(b, LinearLayout.LayoutParams(0, -1, 1f).apply { if (r.childCount > 0) marginStart = ui.dp(10) }); return n
        }
        val sec = number("שניות"); val got = if (j.chars >= 0) number("תווים של קוד נכתבו") else null
        body.addView(r, top(16))
        val say = ui.text("", 15f, ui.text, ui.medium).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        body.addView(say, top(18))
        body.addView(ui.text("אפשר לצאת מכאן. כשהאפליקציה תהיה מוכנה, היא תחכה לך ברשימה.", 13.5f, ui.sub).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }, top(8))
        waitingNote(body)
        body.addView(ui.button("ביטול", Ui.Kind.SOFT, "close") { stop() }, top(20))
        val last = AppMaker.lastSeconds(this)
        ticking(200) {
            val s = j.seconds; sec.text = "$s"; got?.text = "%,d".format(java.util.Locale.ROOT, j.chars)
            art.progress(j.chars, s)
            val line = when {
                j.chars == 0 -> if (s < 12) "הבקשה נשלחה. מחכה לשורה הראשונה…" else "עוד לא התחיל לכתוב. לפעמים השרת עמוס"
                s >= 60 -> "זה לוקח יותר מהרגיל, אבל עדיין עובד"
                j.chars < 0 && last > 0 && s < last -> "בפעם הקודמת זה לקח ${seconds(last)}"
                j.chars < 0 -> "הספק הזה שולח הכול בבת אחת, בסוף"
                s < 8 && last > 0 -> "בפעם הקודמת זה לקח ${seconds(last)}"
                else -> LINES[(s / 7 + (j.text.hashCode() and 7)) % LINES.size]
            }
            if (say.text.toString() != line) say.text = line
        }
    }

    private fun waitingNote(to: LinearLayout) = Unsent.changes(this).forEach { (app, _) ->
        to.addView(ui.text("השינוי שביקשת ל\"${app.name}\" שמור, ומחכה ברשימה.", 14.5f, ui.accent, ui.medium).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }, top(14)) }

    /** Calls [f] now and every [ms]. */
    private fun ticking(ms: Long, f: () -> Unit) {
        clock = f; f()
        val r = object : Runnable { override fun run() { if (AppMaker.job?.running == true) { f(); main.postDelayed(this, ms) } } }
        main.postDelayed(r, ms)
    }

    /** Cancelled or put away: a new wish goes back to the box, and a change returns to its app. */
    private fun stop() {
        val j = AppMaker.job
        if (j != null) putBack(j)
        AppMaker.clear(this); build()
        if (j?.appId != null && AppStore.find(this, j.appId) != null) RunActivity.open(this, j.appId, Unsent.get(this, j.appId))
    }

    private fun failed(j: AppMaker.Job) {
        val c = ui.card().apply { showDividers = 0; setPaddingRelative(ui.dp(20), ui.dp(22), ui.dp(20), ui.dp(20)) }
        val h = ui.row(); h.addView(IconView(this, "warn", ui.warn, ui.dp(26)))
        h.addView(ui.text("הפעם זה לא הצליח", 22f, ui.text, ui.bold).also { Ui.heading(it) }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(12) }); c.addView(h)
        c.addView(ui.text(j.error.orEmpty(), 16f, ui.text).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }, top(14))
        if (j.kind != AppMaker.Kind.FIX) {
            c.addView(ui.text("מה שכתבת נשמר:", 13.5f, ui.sub, ui.medium), top(18))
            c.addView(ui.text(j.text, 15.5f, ui.text).apply { background = ui.round(ui.field, 16f); setPaddingRelative(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12)); maxLines = 6; ellipsize = android.text.TextUtils.TruncateAt.END }, top(6))
        }
        c.addView(ui.button("נסה שוב", Ui.Kind.PRIMARY, "retry") { if (AppMaker.ready(this)) AppMaker.retry(this) else connect() }, top(20))
        c.addView(ui.button(if (j.kind == AppMaker.Kind.NEW) "לשנות את הטקסט" else "חזרה לאפליקציה") { stop() }, top(10))
        body.addView(c, top(8))
    }

    private fun seconds(n: Int) = if (n == 1) "שנייה אחת" else "$n שניות"
    private fun toast(s: String) = Toast.makeText(this, s, if (s.length > 40) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    class Idea(val icon: String, val name: String, val text: String)

    companion object {
        const val R_BOX = 0x00A99002

        val IDEAS = listOf(
            Idea("⏱️", "טיימר", "טיימר עם עיגול גדול שמתרוקן, כפתורים מהירים ל-1, 5, 10 ו-25 דקות, אפשרות לבחור זמן אחר, וצליל נעים בסוף"),
            Idea("🗓️", "ספירה לאחור לחג", "ספירה לאחור לחג הבא: כמה ימים ושעות נשארו, ומתחת רשימה של החגים הקרובים עם התאריך העברי והלועזי של כל אחד"),
            Idea("🏦", "מחשבון הלוואה", "מחשבון הלוואה ומשכנתה: סכום, ריבית שנתית וכמה שנים. מראה החזר חודשי, כמה ריבית משלמים בסך הכול, וגרף פשוט של הקרן והריבית"),
            Idea("🧠", "כרטיסיות לימוד", "כרטיסיות לימוד: מוסיפים שאלה ותשובה, הופכים כרטיס בלחיצה, ומסמנים ידעתי או לא ידעתי. מה שלא ידעתי חוזר יותר"),
            Idea("🎨", "מצייר", "לוח ציור עם צבעים יפים, כמה עוביי מכחול, מחק, ביטול הפעולה האחרונה וניקוי הלוח"),
            Idea("💧", "כמה מים שתיתי", "מעקב שתיית מים: כוס גדולה שמתמלאת בכל לחיצה, יעד יומי שאפשר לשנות, וגרף של השבוע האחרון"),
            Idea("🧱", "משחק לבנים", "משחק שבו מזיזים משטח באצבע, מקפיצים כדור ושוברים לבנים צבעוניות. עם שלבים, חיים וניקוד שיא"),
            Idea("💸", "מי חייב למי", "חישוב הוצאות של קבוצה בטיול: מוסיפים שמות והוצאות, ורואים מי צריך להעביר למי וכמה"),
            Idea("🏋️", "אימון קצר", "אימון בית של 7 דקות: תרגיל, מנוחה, תרגיל, עם ספירה גדולה, ציור פשוט של כל תרגיל וצפצוף בכל החלפה"),
            Idea("🔢", "תרגול לוח הכפל", "משחק ללוח הכפל לילדים: שאלות מהירות עם ארבע תשובות, כוכבים על הצלחה, ותרגול נוסף של מה שטעו בו"),
            Idea("🌡️", "ממיר מידות", "ממיר מידות למטבח: כוסות, כפות, גרמים ומיליליטר, לפי סוג המצרך: קמח, סוכר, שמן, מים"),
            Idea("📝", "יומן יומי קצר", "יומן שבו כותבים כל יום שורה אחת ובוחרים מצב רוח, ורואים את החודש כולו בצבעים"),
        )
        /** True whatever is being written. */
        private val LINES = listOf("הקוד נכתב עכשיו, שורה אחרי שורה", "עיצוב, כפתורים, חישובים: הכול בקובץ אחד", "כל התווים האלה יהפכו למסך אחד פשוט", "בינתיים אפשר למתוח את הגב", "אם משהו לא ייצא מדויק, אפשר לבקש שינוי")

        fun intent(ctx: Context): Intent = Intent(ctx, AppsActivity::class.java)
        /** [was]: words that waited for this app ([Unsent]) and were shown to the user. */
        fun work(ctx: Context, k: AppMaker.Kind, text: String, app: String, was: String = ""): Intent = intent(ctx).putExtra("kind", k.name).putExtra("text", text).putExtra("app", app).putExtra("was", was)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** The phone's own bars in the color of the screen. */
        @Suppress("DEPRECATION")
        fun bars(a: Activity, ui: Ui) {
            a.window.statusBarColor = ui.bg; a.window.navigationBarColor = ui.bg
            a.window.decorView.systemUiVisibility = if (ui.night) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
    }
}

/** An app's tile; what it is called stands beside it. */
@SuppressLint("ViewConstructor")
class TileView(ui: Ui, private val app: MiniApp, private val size: Int) : View(ui.ctx) {
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(size, size)
    override fun onDraw(c: android.graphics.Canvas) = AppArt.draw(c, app, 0f, 0f, width.toFloat())
}
