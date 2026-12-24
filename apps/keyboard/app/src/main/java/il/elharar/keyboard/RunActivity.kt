package il.elharar.keyboard

import android.app.Activity
import android.app.ActivityManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * One small app of the user, on the whole screen with a thin bar above it. Runs in a process of its own (":apps"), so whatever an
 * app does to the browser, the keyboard goes on; that is also why the AI work is left to [AppsActivity]. Each app is a window of its own among the recent apps.
 */
class RunActivity : Activity(), SafeWeb.Host {
    private lateinit var ui: Ui
    private lateinit var app: MiniApp
    private lateinit var root: LinearLayout
    private lateinit var bar: LinearLayout
    private lateinit var stage: FrameLayout
    private lateinit var strip: LinearLayout
    private var web: WebView? = null
    private val main = Handler(Looper.getMainLooper())
    private val problems = LinkedHashSet<String>()
    private var stripClosed = false
    private var wipes = ArrayDeque<String>()
    private var current = ""
    /** Pages finished of the present app; an old check must not judge a new page. */
    private var turn = 0
    private var active = false
    /** A change that was written and not sent. */
    private var typed = ""
    /** The words that waited, as they came from the list. */
    private var offered = ""
    private var asking = false
    /** What stands in place of the page, to be shown again in other colors. */
    private var told: (() -> Unit)? = null

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        CrashLog.install(this)
        if (!begun) { begun = true; SafeWeb.ownFolder() }
        ui = Ui(this)
        root = ui.column().apply { layoutDirection = View.LAYOUT_DIRECTION_RTL; setBackgroundColor(ui.bg) }
        setContentView(root)
        AppsActivity.bars(this, ui)
        if (!take(intent)) return
        load()
        if (s == null) wanted(intent) else { typed = s.getString(CHANGE).orEmpty(); offered = s.getString(WAS).orEmpty(); if (s.getBoolean(ASK)) change() }
    }
    /** Comes with words that were not used yet. */
    private fun wanted(i: Intent?) {
        if (asking) return
        val t = i?.getStringExtra(CHANGE) ?: return; i.removeExtra(CHANGE); typed = t; offered = t
        if (i.getBooleanExtra(ASK, false)) change()
    }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString(CHANGE, typed); o.putString(WAS, offered); o.putBoolean(ASK, asking) }

    /** The phone went from light to dark or back. The page stays as it is and changes its own colors: loading it again would lose what is open in it. */
    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        if (!::app.isInitialized || Themes.isNight(this) == ui.night) return
        ui = Ui(this); theme.applyStyle(R.style.AppTheme, true); root.setBackgroundColor(ui.bg); window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(ui.bg)); AppsActivity.bars(this, ui)
        val w = web; val fault = strip.visibility == View.VISIBLE
        if (w != null) { stage.removeView(w); build(); w.setBackgroundColor(ui.bg); stage.addView(w, FrameLayout.LayoutParams(-1, -1)) } else { build(); told?.invoke() }
        if (fault) fault()
    }

    /** False = there is no such app (any more). */
    private fun take(i: Intent?): Boolean {
        val a = AppStore.find(this, i?.data?.schemeSpecificPart?.takeIf { i.data?.scheme == SCHEME })
        if (a == null) { toast("האפליקציה הזאת כבר לא קיימת"); finish(); return false }
        app = a; build()
        @Suppress("DEPRECATION") setTaskDescription(ActivityManager.TaskDescription(a.name, AppArt.adaptive(a, ui.dp(48)), ui.bg))
        title = a.name
        return true
    }

    override fun onNewIntent(i: Intent?) {
        super.onNewIntent(i); intent = i
        // A new version, or the same app opened again: then it just comes back as it was.
        val was = app; val w = web
        if (!take(i)) return
        if (was.id != app.id || was.version != app.version || w == null) load() else stage.addView(w.apply { (parent as? FrameLayout)?.removeView(this) }, FrameLayout.LayoutParams(-1, -1))
        wanted(i)
    }

    private fun build() {
        root.removeAllViews()
        bar = ui.row().apply { setPaddingRelative(ui.dp(2), 0, ui.dp(2), 0); minimumHeight = ui.dp(52) }
        bar.addView(ui.iconButton("next", "חזרה") { finish() })
        bar.addView(TileView(ui, app, ui.dp(30)), LinearLayout.LayoutParams(ui.dp(30), ui.dp(30)))
        bar.addView(ui.text(app.name, 16.5f, ui.text, ui.bold).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; Ui.heading(this) }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(10); marginEnd = ui.dp(6) })
        val tight = resources.configuration.run { fontScale > 1.3f && screenWidthDp < 480 }
        if (tight) bar.addView(ui.iconButton("wand", "שנה משהו", ui.accent) { change() })
        else bar.addView(TextView(this).apply {
            text = "שנה משהו"; textSize = 14.5f; typeface = ui.bold; setTextColor(ui.accent); gravity = Gravity.CENTER; includeFontPadding = false; maxLines = 1
            background = android.graphics.drawable.InsetDrawable(ui.ripple(ui.round(ui.soft, 16f), 16f), 0, ui.dp(6), 0, ui.dp(6)); setPaddingRelative(ui.dp(16), 0, ui.dp(16), 0); minHeight = ui.dp(48)
            setOnClickListener { change() }; Ui.asButton(this)
        })
        bar.addView(ui.iconButton("dots", "תפריט") { AppMenu(this, ui, app).show() })
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        stage = FrameLayout(this); root.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))
        strip = ui.column().apply { visibility = View.GONE; setBackgroundColor(ui.card); setPaddingRelative(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(14)) }
        root.addView(strip, LinearLayout.LayoutParams(-1, -2))
    }

    // ---------- the page ----------

    private fun load() {
        problems.clear(); stripClosed = false; strip.visibility = View.GONE; turn++
        drop()
        // Every time: a changed ready-made app that was deleted comes back under the same id, and must be emptied before it is used again and not after.
        wipes.addAll(try { AppStore.takeWipes(this) } catch (_: Exception) { emptyList() })
        val page = AppStore.html(this, app)?.let { SafeWeb.wrap(it) }
        if (page == null) { message("לא הצלחתי לפתוח את האפליקציה", "הקובץ שלה חסר או פגום.", null); return }
        val w = try { WebView(this) } catch (e: Throwable) { // the browser part of the phone is being updated, or was removed
            message("רכיב הדפדפן של הטלפון לא זמין כרגע", "אפשר לנסות שוב בעוד כמה דקות. אם זה חוזר, כדאי לעדכן את Android System WebView בחנות האפליקציות.", null); return
        }
        web = w
        SafeWeb.setup(w, resources.configuration.fontScale)
        w.webViewClient = SafeWeb.Client(app.id, page, this); w.webChromeClient = SafeWeb.Chrome(this)
        w.setDownloadListener { _, _, _, _, _ -> refused("האפליקציות כאן לא יכולות להוריד קבצים") }
        if (Build.VERSION.SDK_INT >= 29) w.webViewRenderProcessClient = object : android.webkit.WebViewRenderProcessClient() {
            private var asked = false
            override fun onRenderProcessUnresponsive(v: WebView, r: android.webkit.WebViewRenderProcess?) { if (!asked && !isFinishing) { asked = true
                Sheet(ui, "האפליקציה לא מגיבה", "אפשר לחכות עוד קצת, או לעצור אותה.").button("לעצור", Ui.Kind.DANGER) { r?.terminate(); true }.button("לחכות").apply { setOnDismissListener { asked = false } }.show() } }
            override fun onRenderProcessResponsive(v: WebView, r: android.webkit.WebViewRenderProcess?) {}
        }
        w.setBackgroundColor(ui.bg)
        stage.addView(w, FrameLayout.LayoutParams(-1, -1))
        if (active) { w.onResume(); w.resumeTimers() }
        next(page)
    }

    /** First empties what deleted apps had saved, then opens this one. */
    private fun next(page: String) {
        val w = web ?: return
        current = page
        val old = wipes.firstOrNull()
        if (old != null) { w.loadDataWithBaseURL(SafeWeb.origin(old), "<script>localStorage.clear();try{indexedDB.databases().then(function(l){l.forEach(function(d){indexedDB.deleteDatabase(d.name)})})}catch(e){}</script>", "text/html", "utf-8", null); return }
        w.loadDataWithBaseURL(SafeWeb.origin(app.id), page, "text/html", "utf-8", null)
    }

    override fun loaded() {
        if (wipes.isNotEmpty()) { wipes.removeFirst(); main.post { next(current) }; return }
        val t = turn
        if (!app.ready) Thread { try { AppStore.used(applicationContext, app.id) } catch (_: Exception) { } }.start()
        main.postDelayed({ if (t == turn) web?.evaluateJavascript(CHECK) { r -> if (t == turn && active) checked(r) } }, 1200)
    }
    /** [r]: how much there is to see on the page. */
    internal fun checked(r: String?) { if ((r?.toFloatOrNull() ?: 0f) < 1f) { if (problems.isEmpty()) problems += "The page is empty: nothing is visible after it was loaded."; fault() } }

    override fun problem(text: String, uncaught: Boolean) {
        if (problems.size < 12) problems += text
        if (uncaught) fault()
    }

    /** "Something is wrong" with what can be done, under the app; it doesn't take the app away. */
    private fun fault() {
        if (stripClosed || strip.visibility == View.VISIBLE || isFinishing) return
        strip.removeAllViews()
        val r = ui.row(); r.addView(IconView(this, "warn", ui.warn, ui.dp(22)))
        r.addView(ui.text("יש תקלה באפליקציה", 16.5f, ui.text, ui.bold), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(10) })
        r.addView(ui.iconButton("close", "סגירת ההודעה", ui.sub, 18f) { stripClosed = true; strip.visibility = View.GONE })
        strip.addView(r)
        strip.addView(ui.text("התיקון שולח לבינה המלאכותית את הקוד של האפליקציה ואת פרטי התקלה. לא את מה ששמרת בה.", 13.5f, ui.sub))
        strip.addView(ui.button("תקן אוטומטית", Ui.Kind.PRIMARY, "fix") { fix() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(12) })
        strip.visibility = View.VISIBLE
        strip.announceForAccessibility("יש תקלה באפליקציה")
    }

    private fun fix() = toMaker(AppMaker.Kind.FIX, problems.joinToString("\n").ifEmpty { "The app stopped." }.take(3000))

    override fun gone() {
        turn++; drop(); problems += "The page crashed: probably an endless loop, or too much memory."
        message("האפליקציה נעצרה", "היא השתמשה ביותר מדי זיכרון או נתקעה. המקלדת והאפליקציות האחרות לא נפגעו.", "פתיחה מחדש")
        stripClosed = false; fault()
    }

    private fun message(title: String, text: String, button: String?) {
        drop(); stage.removeAllViews(); told = { message(title, text, button) }
        val c = ui.column().apply { gravity = Gravity.CENTER; setPadding(ui.dp(32), 0, ui.dp(32), 0) }
        c.addView(ui.text(title, 21f, ui.text, ui.bold).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER; Ui.heading(this) })
        c.addView(ui.text(text, 15.5f, ui.sub).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER; setPadding(0, ui.dp(10), 0, ui.dp(20)) })
        if (button != null) c.addView(ui.button(button, Ui.Kind.PRIMARY) { load() }, LinearLayout.LayoutParams(-2, -2))
        stage.addView(c, FrameLayout.LayoutParams(-1, -1))
    }

    private fun drop() { val w = web ?: return; web = null; stage.removeAllViews(); try { w.stopLoading(); w.webChromeClient = null; w.destroy() } catch (_: Throwable) { } }

    override fun reload() = load()

    private var toldAt = 0L
    override fun refused(what: String) { val now = SystemClock.elapsedRealtime(); if (now - toldAt > 3000 || toldAt == 0L) { toldAt = now; toast(what) } }

    // ---------- the page's own dialogs ----------

    private var dialogs = 0; private var dialogAt = 0L
    /** One answer is always given, or the page would wait for ever. A page that asks again and again can be stopped. */
    private fun ask(text: String, r: JsResult, fill: Sheet.(answer: (() -> Unit) -> Boolean) -> Unit) {
        if (isFinishing) { r.cancel(); return }
        val now = SystemClock.elapsedRealtime(); dialogs = if (now - dialogAt < 1500) dialogs + 1 else 0
        var open = true
        val answer = { f: () -> Unit -> if (open) { open = false; f() }; true }
        val s = Sheet(ui, app.name, text.take(1500))
        s.fill(answer)
        if (dialogs >= 3) s.button("עצירה", Ui.Kind.DANGER) { answer { r.cancel() }; finish(); true }
        s.setOnDismissListener { dialogAt = SystemClock.elapsedRealtime(); answer { r.cancel() } }
        try { s.show() } catch (_: Exception) { answer { r.cancel() } }
    }
    override fun alert(text: String, r: JsResult) = ask(text, r) { answer -> button("הבנתי", Ui.Kind.PRIMARY) { answer { r.confirm() } } }
    override fun confirm(text: String, r: JsResult) = ask(text, r) { answer -> button("כן", Ui.Kind.PRIMARY) { answer { r.confirm() } }; button("לא") { answer { r.cancel() } } }
    override fun prompt(text: String, start: String, r: JsPromptResult) = ask(text, r) { answer ->
        val e = ui.edit("", start.take(500)); e.contentDescription = text; add(e)
        button("אישור", Ui.Kind.PRIMARY) { answer { r.confirm(e.text.toString()) } }; button("ביטול") { answer { r.cancel() } }
    }

    // ---------- changing ----------

    private fun change() {
        if (asking) return
        val e = ui.edit("למשל: תוסיף כפתור איפוס, ושהצבע יהיה כחול", typed, multi = true).apply { minLines = 3; id = R_CHANGE; setSelection(text.length) }
        e.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { typed = s.toString() }
        })
        asking = true
        Sheet(ui, "מה לשנות ב\"${app.name}\"?", "כותבים במילים פשוטות. הגרסה הקיימת נשמרת, ומה ששמרת באפליקציה נשאר.").add(e)
            .add(ui.text("הקוד של האפליקציה והבקשה נשלחים לבינה המלאכותית.", 13f, ui.sub))
            .button("לשנות", Ui.Kind.PRIMARY) { val s = e.text.toString().trim(); if (s.isEmpty()) { toast("צריך לכתוב מה לשנות"); false } else { typed = ""; toMaker(AppMaker.Kind.CHANGE, s); true } }
            .button("ביטול") { typed = ""; true }.apply { setOnDismissListener { asking = false } }.show() // a tap beside it only closes it
        e.requestFocus()
    }
    private fun toMaker(k: AppMaker.Kind, text: String) = startActivity(AppsActivity.work(this, k, text, app.id, offered))

    /** The menu changed something about this app. */
    fun changed() {
        val a = AppStore.find(this, app.id); if (a == null) { finish(); return }
        val again = a.version != app.version; app = a; val w = web
        if (again || w == null) { drop(); build(); load() } else { stage.removeView(w); build(); stage.addView(w, FrameLayout.LayoutParams(-1, -1)) }
    }
    /** Deleted from its own menu: its data goes now, not at the next opening. */
    fun wipeAndClose() { web?.evaluateJavascript("localStorage.clear()", null); finish() }

    private fun toast(s: String) = Toast.makeText(this, s, if (s.length > 40) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    // ---------- coming and going ----------

    override fun onResume() {
        super.onResume(); active = true; resumed++
        web?.let { it.onResume(); it.resumeTimers(); it.evaluateJavascript("window.__wake&&__wake()", null) }
    }
    override fun onPause() {
        super.onPause(); active = false; resumed--
        val w = web ?: return
        // The page silences its sounds first; then its clock stops, unless another app of this process is in front by now.
        w.evaluateJavascript("window.__rest&&__rest()", null)
        main.postDelayed({ if (!active && web === w) { w.onPause(); if (resumed == 0) w.pauseTimers() } }, 200)
    }
    override fun onDestroy() { super.onDestroy(); turn++; main.removeCallbacksAndMessages(null); if (::stage.isInitialized) drop() }

    companion object {
        const val SCHEME = "miniapp"
        private const val CHANGE = "change"; private const val ASK = "ask"; private const val WAS = "was"
        const val R_CHANGE = 0x00A99001
        private var begun = false
        private var resumed = 0
        private const val CHECK = "(function(){var b=document.body;if(!b)return 0;var n=0;b.querySelectorAll('canvas,svg,img,input,button,textarea,select').forEach(function(e){var r=e.getBoundingClientRect();if(r.width>4&&r.height>4)n++});return n*5+(b.innerText||'').trim().length})()"

        fun intent(ctx: Context, id: String): Intent = Intent(Intent.ACTION_VIEW, Uri.fromParts(SCHEME, id, null), ctx, RunActivity::class.java)
        /** [change]: words for a change that were not used yet; [ask]: show them at once. */
        fun open(ctx: Context, id: String, change: String = "", ask: Boolean = false) = ctx.startActivity(intent(ctx, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { if (change.isNotEmpty()) putExtra(CHANGE, change).putExtra(ASK, ask) })
    }
}

/** What can be done with an app, from its own screen and from the list. */
class AppMenu(private val a: Activity, private val ui: Ui, private val app: MiniApp) {
    private fun toast(s: String) = Toast.makeText(a, s, if (s.length > 40) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    private fun done() { (a as? RunActivity)?.changed() ?: (a as? AppsActivity)?.refresh() }
    private inline fun safe(f: () -> Unit) = try { f() } catch (_: AppStore.Full) { toast("יש כבר ${AppStore.MAX_APPS} אפליקציות. כדי להוסיף צריך למחוק אחת") } catch (_: Exception) { toast("לא הצלחתי. אולי אין מקום פנוי בטלפון") }

    fun show() {
        val s = Sheet(ui, app.name)
        fun row(icon: String, label: String, color: Int = ui.text, act: () -> Unit) {
            val r = ui.row().apply { minimumHeight = ui.dp(54); background = ui.ripple(null, 14f); setPaddingRelative(ui.dp(6), 0, ui.dp(6), 0); setOnClickListener { s.dismiss(); act() }; Ui.asButton(this) }
            r.addView(IconView(a, icon, if (color == ui.text) ui.accent else color, ui.dp(22)))
            r.addView(ui.text(label, 16.5f, color, ui.medium), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ui.dp(16) })
            s.add(r, 0)
        }
        row("pin", "הוספה למסך הבית") { pin() }
        row("text", "שינוי השם") { rename() }
        if (app.versions.size > 1) row("undo", "חזרה לגרסה קודמת") { versions() }
        row("copy", "שכפול לאפליקציה חדשה") { safe { val c = AppStore.copy(a, app); toast("נוספה \"${c.name}\""); done() } }
        row("out", "שיתוף כקובץ") { safe { share() } }
        if (!app.ready) row("trash", "מחיקה", ui.danger) { delete() }
        s.show()
    }

    private fun rename() {
        val e = ui.edit("שם", app.name)
        Sheet(ui, "שם האפליקציה").add(e).button("שמירה", Ui.Kind.PRIMARY) {
            if (AppCode.clean(e.text.toString()).isEmpty()) { toast("צריך לכתוב שם"); return@button false }
            safe { AppStore.rename(a, app.id, e.text.toString()); AppStore.find(a, app.id)?.let { AppPin.update(a, it) }; done() }; true
        }.button("ביטול").show()
        e.setSelection(e.text.length)
    }

    private fun versions() {
        val s = Sheet(ui, "גרסאות", "בוחרים גרסה, והאפליקציה חוזרת אליה. אפשר תמיד לחזור גם לחדשה.")
        val fmt = java.text.SimpleDateFormat("d.M, HH:mm", java.util.Locale.ROOT)
        for (v in app.versions.reversed()) {
            val now = v.n == app.version
            val r = ui.row().apply { minimumHeight = ui.dp(64); background = ui.ripple(ui.round(if (now) ui.soft else ui.field, 16f), 16f); setPaddingRelative(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10))
                setOnClickListener { s.dismiss(); if (!now) safe { if (AppStore.useVersion(a, app.id, v.n)) { toast("חזרנו לגרסה ${v.n}"); done() } } }; Ui.asRadio(this) { now } }
            val t = ui.column()
            t.addView(ui.text(v.note, 15.5f, if (now) ui.accent else ui.text, ui.medium).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
            t.addView(ui.text("גרסה ${v.n} · ${fmt.format(java.util.Date(v.at))}" + if (now) " · פתוחה עכשיו" else "", 13f, ui.sub).apply { setPaddingRelative(0, ui.dp(4), 0, 0) })
            r.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
            if (now) r.addView(IconView(a, "done", ui.accent, ui.dp(20)))
            s.add(r, 8)
        }
        s.show()
    }

    private fun pin() { if (!AppPin.request(a, app)) toast("מסך הבית של הטלפון לא מאפשר להוסיף קיצורים") }

    private fun share() {
        val uri = AppFiles.prepare(a, app)
        val send = Intent(Intent.ACTION_SEND).setType("text/html").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, app.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri("", uri)
        a.startActivity(Intent.createChooser(send, "שיתוף \"${app.name}\"").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    private fun delete() {
        val back = AppStore.READY.firstOrNull { it.id == app.id }
        Sheet(ui, "למחוק את \"${app.name}\"?", if (back != null) "השינויים שלך ומה ששמרת באפליקציה יימחקו. האפליקציה המקורית שבאה עם המקלדת תחזור." else "האפליקציה ומה ששמרת בה יימחקו, ואי אפשר להחזיר אותם.")
            .button("למחוק", Ui.Kind.DANGER) { safe { AppStore.delete(a, app.id); if (back == null) AppPin.disable(a, app.id); toast("נמחקה"); (a as? RunActivity)?.wipeAndClose() ?: done() }; true }.button("ביטול").show()
    }
}
