package il.elharar.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Asks the model to write or change an app, one at a time, and saves what comes. It belongs to the process and not to a screen:
 * the user may leave, and finds the app in his list. Everything here is on the main thread.
 */
@SuppressLint("StaticFieldLeak") // only the application context is kept
object AppMaker {
    enum class Kind { NEW, CHANGE, FIX }

    /** [text]: the user's words, or for [Kind.FIX] what went wrong. [appId]: the app to change. */
    class Job(val kind: Kind, val text: String, val appId: String?) {
        val started = SystemClock.elapsedRealtime()
        /** Characters written so far; -1 = this provider only answers at the end. */
        var chars = -1; internal set
        var error: String? = null; internal set
        var done: MiniApp? = null; internal set
        internal var ask: AiAsk? = null
        val running get() = error == null && done == null
        val seconds get() = ((SystemClock.elapsedRealtime() - started) / 1000).toInt()
    }

    var job: Job? = null; private set
    /** [AppsActivity] is on the screen and will say itself that an app is ready. */
    var watched = false; internal set
    /** Called when something about [job] changed. */
    val watchers = CopyOnWriteArraySet<() -> Unit>()
    /** Test hook: a client with a fake server. */
    internal var client: (Context) -> AiClient = { AiClient(Prefs(it), SecureStore(it)) }
    private val main = Handler(Looper.getMainLooper())
    private fun tell() { for (w in watchers) w() }

    fun ready(ctx: Context) = client(ctx).isReady()
    /** How long the last one took, 0 = none yet. */
    fun lastSeconds(ctx: Context) = Prefs(ctx).sp.getInt("app_secs", 0)

    /** Called only from a tap that says so. False = one is already being made. */
    fun start(context: Context, kind: Kind, text: String, appId: String? = null): Boolean {
        if (job?.running == true) return false
        val ctx = context.applicationContext
        val j = Job(kind, text.trim().take(MAX_TEXT), appId); job = j
        AppStore.savePending(ctx, kind.name, j.text, appId)
        fun fail(s: String) { if (job === j) { j.error = s; tell() } }
        val ai = client(ctx)
        val app = if (kind == Kind.NEW) null else AppStore.find(ctx, appId)
        val code = app?.let { AppStore.html(ctx, it) }
        if (kind != Kind.NEW && code == null) { fail("האפליקציה הזאת כבר לא קיימת"); return true }
        if (app == null && AppStore.full(ctx) || app?.ready == true && AppStore.full(ctx)) { fail(FULL); return true }
        // The code goes in as background and not as the user's text, so its key check is here; "a=b/2+c" in code is not one long word.
        if (code != null && Secrets.inText(code.replace(OPERATORS, " "))) { fail("בקוד של האפליקציה יש משהו שנראה כמו מפתח או סיסמה, ולכן שום דבר לא נשלח."); return true }
        if (ai.streams()) j.chars = 0
        val ask = AiAsk(AppPrompt.system(code), AppPrompt.user(kind, j.text), depth = 1, maxTokens = 32_000, progress = { n -> if (job === j) { j.chars = n; tell() } })
        j.ask = ask; tell()
        ai.make(ask, { ai.isReady() }) { out, err ->
            if (job !== j) return@make
            if (out == null) { fail(if (err != null && err.startsWith("התשובה ארוכה")) "האפליקציה יצאה גדולה מדי ונחתכה באמצע. כדאי לבקש משהו קצת יותר פשוט" else err ?: "לא התקבלה תשובה"); return@make }
            Thread {
                var saved: MiniApp? = null; var why = "לא הצלחתי לשמור את האפליקציה. אולי אין מקום פנוי בטלפון"
                try {
                    val html = AppCode.fromAnswer(out)
                    if (html == null) why = "הפעם לא יצאה אפליקציה שלמה. אפשר לנסות שוב, או לתאר אותה קצת אחרת"
                    else saved = if (app == null) AppStore.create(ctx, html, j.text) else AppStore.addVersion(ctx, app.id, html, if (kind == Kind.FIX) "תיקון תקלה" else j.text)
                } catch (_: AppStore.Full) { why = FULL } catch (_: AppStore.TooBig) { why = "האפליקציה יצאה גדולה מדי. כדאי לבקש משהו קצת יותר פשוט" } catch (_: Exception) { }
                main.post {
                    if (job !== j) { // cancelled while it was being saved
                        if (app == null) saved?.let { AppStore.delete(ctx, it.id) } else if (saved != null) AppStore.useVersion(ctx, app.id, app.version.coerceAtLeast(1))
                        return@post
                    }
                    if (saved == null) { fail(why); return@post }
                    AppStore.clearPending(ctx); Prefs(ctx).sp.edit().putInt("app_secs", j.seconds.coerceAtLeast(1)).apply()
                    j.done = saved; tell()
                }
            }.apply { isDaemon = true }.start()
        }
        return true
    }

    fun retry(ctx: Context) { val j = job ?: return; if (j.error != null) start(ctx, j.kind, j.text, j.appId) }
    /** Stops a running request, or puts a finished one away. */
    fun clear(ctx: Context) { job?.ask?.cancel(); job = null; AppStore.clearPending(ctx); tell() }

    /** After the process was stopped in the middle: the request waits, with its text, for a tap on "try again". */
    fun recover(ctx: Context) {
        if (job != null) return
        val (k, text, app) = AppStore.pending(ctx) ?: return
        job = Job(Kind.values().firstOrNull { it.name == k } ?: return, text, app).apply { error = "הבנייה נקטעה, כי הטלפון סגר את המקלדת באמצע" }
    }

    const val MAX_TEXT = 4000
    private const val FULL = "יש כבר ${AppStore.MAX_APPS} אפליקציות. כדי להוסיף צריך למחוק אחת"
    private val OPERATORS = Regex("[=+/]")
}

/** What the model is told. English, because it costs less and is followed better; the app itself comes out in Hebrew. */
object AppPrompt {
    private val BASE = """
You build one small mobile web app from a short wish, usually written in Hebrew by someone who is not technical. He has tapped "build" and is waiting, so the whole answer has to be ready in about 15-20 seconds: 150-250 compact lines, never more than about 12,000 characters. Decide quickly. Build the one screen that matters, make it work, make it beautiful, and leave out extras nobody asked for. If the wish is vague, choose the most useful version of it. Never ask back.

Answer with the file only: it starts with <!DOCTYPE html> and ends with </html>. No Markdown fences and no words before or after.

# Where it runs
A full-screen WebView (current Chromium) on a phone: 360-430 px wide, touch, sometimes turned on its side, light or dark. It is completely offline.
- One file: CSS in one <style>, JavaScript in one <script> at the end of <body>, plain JavaScript without libraries. Pictures are inline SVG, canvas, CSS or emoji; fonts are system-ui.
- These do not exist here, so do not use them and do not offer them: network requests, links and pages elsewhere, CDN files, iframes, new windows, downloads, choosing files, camera, microphone, location, notifications, workers. If the wish needs live information (weather, prices, news), build the closest thing that works offline with values the user types in, and say so in one short line on the screen.
- Never navigate or call location.reload(): "start again" resets the state in code.
- These work: localStorage (private to this app), WebAudio, navigator.vibrate, canvas, requestAnimationFrame, Intl, crypto, inputs for number, date and time, and alert / confirm / prompt, which show as native Hebrew dialogs (use them rarely; confirm before deleting much). To copy text, select it in a temporary textarea and call document.execCommand('copy').
- For Hebrew dates and holidays compute with new Intl.DateTimeFormat('en-u-ca-hebrew', {day:'numeric', month:'long', year:'numeric'}) by going over the days ahead. Never write dates of holidays from memory.

# The head
<html lang="he" dir="rtl">, <meta charset="utf-8">, <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">, <title>a short Hebrew name, 1-3 words</title>, <meta name="app-icon" content="one emoji that fits">, <meta name="theme-color" content="#rrggbb, the main color of this app">.

# Design
It should look like a polished app from a good studio, not like a web form.
- Give this app its own character: a palette of its own that fits the subject (never the default purple gradient on white), one strong visual idea (a receipt, a wheel, a dial, a landscape), and one big element that is the point of the screen: the result, the board, the timer.
- Colors are CSS variables on :root, with a second set in @media(prefers-color-scheme:dark). Text always has a contrast of at least 4.5:1, in both.
- All text is in simple, warm, correct Hebrew, right to left. Numbers and formulas read left to right. Use logical properties (margin-inline, inset-inline, text-align:start). Time runs from right to left too: in a chart of days the oldest is on the right and today is on the left. Money is "120 ₪".
- Touch targets are at least 48 px high, body text at least 16 px, headings heavy (800-900), spacing generous, corners 14-28 px. Nothing is wider than the screen; long lists scroll. Something sensible is shown when there is nothing yet.
- Small movement makes it alive: a press state on buttons, 150-300 ms transitions, a little celebration when something is won or done. Never decoration that moves all the time.
A start in this spirit, to vary and not to copy:
*{box-sizing:border-box;margin:0;-webkit-tap-highlight-color:transparent}
body{font:16px/1.4 system-ui,sans-serif;color:var(--ink);background:var(--bg);min-height:100dvh;padding:18px 16px 28px}
button{font:inherit;font-weight:800;border:0;min-height:52px;border-radius:18px;touch-action:manipulation}
.go{background:var(--hot);color:var(--hotink);box-shadow:0 4px 0 var(--hotdark);transition:.08s}.go:active{transform:translateY(4px);box-shadow:none}

# Behavior
- It works at once: sensible starting values, the result updates while typing, no "calculate" button when it is not needed. inputmode="decimal" for amounts; accept a comma too.
- Save the user's data and settings in localStorage after every change, as JSON under one key, and read it inside try/catch, so a broken value never stops the app.
- Text that the user typed goes into the page with textContent, or escaped.
- Check empty and odd input (0, nothing, very large), and never show NaN, undefined or an error text.
- Timers count with Date.now(), not by adding up ticks, and stay right after the app was in the background.
- Games: canvas or DOM that fills the free height, requestAnimationFrame with real time differences, control by swipe, drag or tap (pointer events, touch-action:none on the board), a background that is a place (sky, hills, a room) and not one flat color, a start screen with one line of instructions, score and a saved record, rising difficulty, pause on visibilitychange, play again without reloading. Fair and fun in the first ten seconds.
- Sound only by WebAudio, short and quiet, created after the first touch.
- Draw your own pictures and give your own names; do not copy characters, logos or the look of a known game or brand.
- Icon-only buttons have an aria-label.

Before you write, go over the wish in your mind once: does the file do exactly what was asked, does every button have a handler, does every id in the script exist in the page?
""".trim()

    fun system(code: String?) = if (code == null) BASE else BASE + "\n\n# This time: change an existing app\n" +
        "The user already uses the app below. Do what is asked and keep everything else as it is: the look, the other features, the title and icon, and above all the localStorage key and the shape of the data in it, so nothing the user saved is lost (if the shape has to grow, read the old one too). " +
        "Answer with the whole new file, not with a part of it.\n\n<current_file>\n" + code + "\n</current_file>"

    fun user(kind: AppMaker.Kind, text: String): String {
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date())
        return when (kind) {
            AppMaker.Kind.NEW -> "<today>$today</today>\n<wish>\n$text\n</wish>"
            AppMaker.Kind.CHANGE -> "<today>$today</today>\n<change>\n$text\n</change>"
            AppMaker.Kind.FIX -> "The app does not work on the phone. Find the cause, fix it, and check the rest of the file for the same kind of mistake. What the browser reported:\n<errors>\n$text\n</errors>"
        }
    }
}
