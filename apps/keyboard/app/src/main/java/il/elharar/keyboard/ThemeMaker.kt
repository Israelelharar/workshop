package il.elharar.keyboard

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout

/** "עיצוב לפי תיאור": the user describes a keyboard, the AI designs it. The steps, without a screen; the panel and the sheet below show them. */
internal class ThemeMaker(private val context: Context, private val ai: AiClient, private val allowed: () -> Boolean, private val changed: () -> Unit) {
    sealed class State {
        object Idle : State()
        class Busy(val chars: Int) : State()
        class Ready(val theme: KbTheme) : State() { var picture: Bitmap? = null }
        class Failed(val message: String) : State()
    }
    var state: State = State.Idle; private set
    /** The last wish, to try again or to write it a bit differently. */
    var wish = ""; private set
    private var design: AiDesign? = null
    private var ask: AiAsk? = null
    private var last: String = ""

    fun make(text: String) { wish = text.trim().take(MAX_WISH); if (wish.isNotEmpty()) send("The wish: $wish") }
    fun again() = send(last.ifEmpty { return })
    /** The same design with a change. */
    fun change(what: String) {
        val d = design ?: return make(what)
        send("The wish: $wish\n\nYour design so far:\n${d.spec}\n${d.svg}\n\nChange this in it, and keep the rest: ${what.trim().take(MAX_WISH)}")
    }

    private fun send(message: String) {
        ask?.cancel(); last = message
        val q = AiAsk(SYSTEM, message, depth = 1, maxTokens = 20_000, progress = { n -> if (state is State.Busy) { state = State.Busy(n); changed() } })
        ask = q; state = State.Busy(0); changed()
        ai.make(q, allowed) { answer, problem ->
            if (ask !== q) return@make
            ask = null
            val d = answer?.let { try { AiDesign.parse(it) } catch (_: Exception) { null } }
            if (d == null) state = State.Failed(if (answer == null) problem ?: "לא הצלחתי הפעם" else "התשובה לא הייתה עיצוב שאפשר לצייר. אפשר לנסות שוב, או לתאר אחרת")
            else { design = d; show(AiThemes.draft(d, "draft${++count}")) }
            changed()
        }
    }

    /** The preview is painted in the background. */
    private fun show(t: KbTheme) {
        val s = State.Ready(t); state = s
        val w = 720; val h = 460
        if (!Background.on) { s.picture = ThemeMini.picture(t, w, h, context); return }
        Background.want(t.id, null, urgent = true, after = changed) { s.picture = ThemeMini.picture(t, w, h, context) }
    }

    fun cancel() { ask?.cancel(); ask = null; state = design?.let { d -> State.Idle.also { design = null } } ?: State.Idle; changed() }
    fun close() { ask?.cancel(); ask = null; design = null; state = State.Idle }
    /** Saves the design; [instead] is deleted first when there is no more room. Returns its id. */
    fun save(instead: String? = null): String? {
        val d = design ?: return null
        if (instead != null) AiThemes.delete(context, instead)
        return AiThemes.save(context, d)?.also { close() }
    }

    companion object {
        const val MAX_WISH = 600
        private var count = 0
        val EXAMPLES = listOf("חללית של פינגווינים", "ג'ונגל עם קופים שובבים", "בית קפה בגשם", "רובוטים במאפייה")
        const val NOTE = "התיאור נשלח אל %s. העיצוב מוצג כאן קודם, ורק אם תבחרו בו הוא נשמר."
        fun busy(chars: Int) = when { chars == 0 -> "חושב על העיצוב…"; chars < 700 -> "בוחר צבעים…"; else -> "מצייר… (${chars / 1000 + 1} אלף תווים)" }

        private val SYSTEM = """You design themes for a Hebrew phone keyboard. From the user's wish you invent a small world with its own characters: funny, bold, full of personality, nothing generic.

Answer with exactly two things and nothing else: first one JSON object, then one SVG picture.

The JSON object:
{"name": a short Hebrew name (at most 3 words), "dark": true or false, "top": background color at the top, "bottom": background color at the bottom, "key": color of the letter keys, "fn": color of the function keys, "accent": color of the Enter key, "accent2": a neighbor of accent for a gradient, "trim": a small detail color on the keys, "keys": what the keys are made of, "tones": 3 to 6 colors for the letter keys that vary from key to key}
Colors are "#RRGGBB". If dark is true, top, bottom, key, fn and all tones are dark and the letters are white; if false they are all light and the letters are near black. The accent is vivid and stands out.
"keys" is one of:
${KeyMaterials.STYLES.entries.joinToString("\n") { "- ${it.key}: ${it.value}" }}

The SVG picture is the background scene: viewBox="0 0 412 300", with a full background first.
- What is seen: the strip above the keys (y 0 to 48), a thin line between the keys, and three small windows with no key: x 0-20 y 100-148, x 0-20 y 200-248, x 392-412 y 200-248. Everything else is behind the keys.
- Put characters, 26 to 38 units tall, in the strip at about x=60, x=150, x=309 and x=394, where there are no words. Put a small character or thing in each of the three windows. Keep the strip calm in between, and use mid tones there.
- Below the strip: calm shapes and small details, no big contrasts, fading to the "bottom" color at y=300.
- Use simple shapes and paths, flat colors and gradients, 60 to 160 elements. Give characters a face, a pose and something funny they are doing. No text or letters, no images, no filters, no animation, no scripts.

Everything is your own invention. Never draw, imitate or name a character, logo or design from a film, series, game, book or brand; if the wish names one, invent something new with a similar mood instead."""
    }
}

/** The same in the keyboard. */
internal class ThemeMakerPanel(host: KeyboardHost) : Feature(host) {
    override val id = "theme_maker"
    private val maker by lazy { ThemeMaker(host.context, host.ai, { host.mayCreate() }) { if (waiting) { waiting = false; host.open(this) } else host.refresh(this) } }
    /** The next change opens the panel (a request was just sent from the strip). */
    private var waiting = false
    private var choosing = false

    override fun tiles() = if (host.ai.isReady()) listOf(PanelEl.Btn("עיצוב לפי תיאור", "design", look = PanelEl.Look.TILE, ai = true) { show() }) else emptyList()
    fun show() { choosing = false; host.open(this) }
    override fun trim() { if (maker.state is ThemeMaker.State.Idle) maker.close() }

    private fun describe(start: String = "") = host.ask(Prompt("איזה עיצוב? למשל: חללית של פינגווינים", "עיצוב", "palette", start, onCancel = { host.open(this) }) { go { maker.make(it) } })
    private fun go(f: () -> Unit) { waiting = true; f() }

    override fun panel(): List<PanelEl> {
        val l = ArrayList<PanelEl>()
        fun foot(label: String, icon: String, main: Boolean = false, act: () -> Unit) { l += PanelEl.Btn(label, icon, if (main) BarStyle.CHIP_ACCENT else BarStyle.CHIP, footer = true, action = act) }
        val s = maker.state
        if (!host.ai.isReady()) {
            l += PanelEl.Title("עיצוב לפי תיאור", "design")
            l += PanelEl.Body("כותבים מה רוצים, למשל \"חללית של פינגווינים\", ומקבלים מקלדת כזאת: רקע מצויר, מקשים וצבעים. בשביל זה צריך להפעיל את הבינה המלאכותית בהגדרות.", boxed = true)
            foot("פתח הגדרות", "settings", true) { host.openSettings("ai") }; foot("סגור", "close") { host.keys() }
            return l
        }
        when (s) {
            is ThemeMaker.State.Idle -> {
                l += PanelEl.Title("עיצוב לפי תיאור", "design")
                l += PanelEl.Body("כותבים מה רוצים, ומקבלים מקלדת כזאת: רקע מצויר, מקשים וצבעים. אפשר גם לבחור רעיון:")
                for (e in ThemeMaker.EXAMPLES) l += PanelEl.Btn(e) { maker.make(e) }
                l += PanelEl.Body(ThemeMaker.NOTE.format(host.ai.providerName()), tone = PanelEl.Tone.NOTE)
                foot("כתוב איזה עיצוב", "keyboard", true) { describe() }; foot("סגור", "close") { host.keys() }
            }
            is ThemeMaker.State.Busy -> {
                l += PanelEl.Title(maker.wish, "palette"); l += PanelEl.Loading(ThemeMaker.busy(s.chars))
                l += PanelEl.Body("זה יכול לקחת דקה או יותר. אפשר להמשיך להקליד, והעיצוב יחכה כאן.", tone = PanelEl.Tone.NOTE)
                foot("ביטול", "close") { maker.cancel() }
            }
            is ThemeMaker.State.Failed -> {
                l += PanelEl.Title("עיצוב לפי תיאור", "design"); l += PanelEl.Body(s.message, boxed = true, tone = PanelEl.Tone.WARN)
                foot("נסה שוב", "retry", true) { maker.again() }; foot("לתאר אחרת", "keyboard") { describe(maker.wish) }; foot("סגור", "close") { maker.close(); host.keys() }
            }
            is ThemeMaker.State.Ready -> if (choosing) {
                l += PanelEl.Title("יש כבר ${AiThemes.MAX} עיצובים שמורים", "palette")
                l += PanelEl.Body("איזה מהם למחוק, כדי לשמור את החדש במקומו?")
                for (t in AiThemes.all(host.context)) l += PanelEl.ThemeCard(t, false) { use(t.id) }
                foot("ביטול", "close") { choosing = false; host.refresh(this) }
            } else {
                l += PanelEl.Title(s.theme.name, "palette", btn = PanelEl.Btn("סגור", "close", look = PanelEl.Look.LINK) { maker.close(); host.keys() })
                l += PanelEl.Picture(s.picture, "המקלדת בעיצוב ${s.theme.name}", maxH = 0.74f)
                foot("השתמש", "done", true) { if (AiThemes.full(host.context)) { choosing = true; host.refresh(this) } else use(null) }
                foot("שנה…", "fix") { host.ask(Prompt("מה לשנות? למשל: צבעים יותר כהים", "לשנות", "palette", onCancel = { host.open(this) }) { go { maker.change(it) } }) }
                foot("עוד אחד", "retry") { maker.again() }
            }
        }
        return l
    }

    private fun use(instead: String?) {
        choosing = false
        val id = maker.save(instead)
        if (id == null) { host.toast("לא הצלחתי לשמור את העיצוב"); return }
        host.useTheme(id); host.toast("נשמר. העיצוב נמצא בערכות, תחת \"שלי\""); host.keys()
    }
}

/** The same in the settings app, as a sheet. [onSaved] gets the id of the new theme. */
internal class ThemeMakerSheet(private val ui: Ui, private val ai: AiClient, private val onSaved: (String) -> Unit) {
    private val maker = ThemeMaker(ui.ctx.applicationContext, ai, { ai.isReady() }) { draw() }
    private val sheet = Sheet(ui, "עיצוב לפי תיאור")
    private val box = ui.column().apply { layoutDirection = View.LAYOUT_DIRECTION_RTL }
    private var shown: Any? = null
    private var changing = false
    private var choosing = false
    val dialog: Dialog get() = sheet

    fun show() { sheet.add(box, 4); sheet.setOnDismissListener { maker.close() }; draw(); sheet.show() }

    private fun add(v: View, top: Int = 12, w: Int = -1) = box.addView(v, LinearLayout.LayoutParams(w, -2).apply { topMargin = ui.dp(top) })
    private fun row(vararg v: View) = add(ui.row().apply { for ((i, x) in v.withIndex()) addView(x, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = ui.dp(10) }) }, 18)
    private fun write(hint: String, start: String): EditText = ui.edit(hint, start, multi = true).apply { contentDescription = hint }

    private fun draw() {
        val s = maker.state
        if (s is ThemeMaker.State.Busy && shown is ThemeMaker.State.Busy) { (box.getChildAt(0) as? android.widget.TextView)?.text = ThemeMaker.busy(s.chars); shown = s; return }
        shown = s; box.removeAllViews()
        when {
            s is ThemeMaker.State.Busy -> {
                add(ui.text(ThemeMaker.busy(s.chars), 16f, ui.text).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE })
                add(android.widget.ProgressBar(ui.ctx, null, android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate = true }, 14)
                add(ui.text("זה יכול לקחת דקה או יותר. סגירת החלון מבטלת.", 13.5f, ui.sub)); row(ui.button("ביטול") { maker.cancel() })
            }
            s is ThemeMaker.State.Failed -> {
                add(ui.text(s.message, 15.5f, ui.text)); row(ui.button("נסה שוב", Ui.Kind.PRIMARY) { maker.again() }, ui.button("לתאר אחרת") { maker.cancel() })
            }
            s is ThemeMaker.State.Ready && choosing -> {
                add(ui.text("יש כבר ${AiThemes.MAX} עיצובים שמורים. איזה מהם למחוק, כדי לשמור את החדש במקומו?", 15f, ui.text))
                val g = CellGrid(ui.ctx, 3, ui.dp(8)); for (t in AiThemes.all(ui.ctx)) g.addView(ThemeCard(ui, t, t.name, 0.62f) { use(t.id) }); add(g)
                row(ui.button("ביטול") { choosing = false; draw() })
            }
            s is ThemeMaker.State.Ready && changing -> {
                val e = write("מה לשנות? למשל: צבעים יותר כהים", ""); add(e)
                row(ui.button("לשנות", Ui.Kind.PRIMARY) { val t = e.text.toString(); if (t.isNotBlank()) { changing = false; maker.change(t) } }, ui.button("ביטול") { changing = false; draw() })
            }
            s is ThemeMaker.State.Ready -> {
                add(ui.text(s.theme.name, 17f, ui.text, ui.bold))
                add(ImageView(ui.ctx).apply { setImageBitmap(s.picture); adjustViewBounds = true; contentDescription = "המקלדת בעיצוב ${s.theme.name}"; if (s.picture == null) minimumHeight = ui.dp(180) })
                row(ui.button("השתמש", Ui.Kind.PRIMARY) { if (AiThemes.full(ui.ctx)) { choosing = true; draw() } else use(null) }, ui.button("שנה…") { changing = true; draw() }, ui.button("עוד אחד") { maker.again() })
            }
            else -> {
                add(ui.text("כותבים מה רוצים, ומקבלים מקלדת כזאת: רקע מצויר, מקשים וצבעים.", 15f, ui.sub))
                val e = write("למשל: חללית של פינגווינים", maker.wish); add(e)
                val ideas = ui.column(); for (two in ThemeMaker.EXAMPLES.chunked(2)) ideas.addView(ui.row().apply { isBaselineAligned = false; for ((i, x) in two.withIndex()) addView(ui.button(x) { e.setText(x) }, LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = ui.dp(8); if (i > 0) marginStart = ui.dp(8) }) }); add(ideas, 6)
                add(ui.text(ThemeMaker.NOTE.format(ai.providerName()), 13f, ui.sub)); row(ui.button("עיצוב", Ui.Kind.PRIMARY, "wand") { maker.make(e.text.toString()) })
            }
        }
    }

    private fun use(instead: String?) { val id = maker.save(instead) ?: return; sheet.dismiss(); onSaved(id) }
}
