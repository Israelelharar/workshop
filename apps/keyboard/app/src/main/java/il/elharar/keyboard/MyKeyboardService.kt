package il.elharar.keyboard

import android.Manifest
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.PointF
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import java.io.File

class MyKeyboardService : InputMethodService(), KeyboardListener, EmojiListener, VoiceInput.Callback,
    SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var prefs: Prefs
    private lateinit var secure: SecureStore
    private lateinit var ai: AiClient
    private lateinit var userDict: UserDictionary
    private lateinit var suggester: Suggester
    private lateinit var clips: ClipHistory
    private var clipWatcher: ClipWatcher? = null
    private var emojiData: EmojiData? = null
    private val main = Handler(Looper.getMainLooper())
    private var audio: AudioManager? = null
    private lateinit var feel: KeyFeel
    /** Sounds couldn't be prepared (e.g. storage full): don't retry on every key press. */

    // views
    private var root: FrameLayout? = null
    private lateinit var topBar: TopBar
    private lateinit var kb: KeyboardView
    private lateinit var overlay: PreviewOverlay
    private lateinit var content: FrameLayout
    private lateinit var column: LinearLayout
    private lateinit var row: LinearLayout
    private lateinit var rail: OneHandRail
    /** What one-handed layout is in place (mode * 100000 + screen width), -1 = none yet. */
    private var appliedOneHand = -1
    private var emojiPanel: EmojiPanel? = null
    private lateinit var panel: PanelView
    private var theme: KbTheme = Themes.ALL[0]

    // state
    enum class Page { ALPHA, SYM1, SYM2, NUMPAD, PHONE }
    enum class Content { KEYS, EMOJI, CLIP, TOOLS, THEMES, EDIT, DISCLOSURE, LANGS, FEATURE }
    enum class Search { NONE, EMOJI, AI_ASK, TRANSLATE, CLIP, PROMPT }

    private var lang = "he"
    private var page = Page.ALPHA
    private var contentMode = Content.KEYS
    private var search = Search.NONE
    private val searchBuf = StringBuilder()
    private var fieldKind = FieldKind.TEXT
    private var sensitive = false
    private var epoch = 0
    private var lastShiftTap = -10_000L
    private var toolbarPinned = false
    private val undo = UndoBuffer()

    private var lastSuggest: Suggestions? = null
    private var lastSuggestTyped = ""
    private var lastAutocorrect: Pair<String, String>? = null
    private var suppressAutocorrect: String? = null
    private var lastAutoSpace = false
    private var lastSpaceTime = 0L
    private var glideWord: String? = null
    /** The word being typed, kept in sync on every key so touch resolution never waits for the app. */
    private var typedWord = ""
    /** The two words before the one being typed (older first), read once when it starts. */
    private var wordContext: Pair<String?, String?>? = null
    /** Where each letter of [tapsWord] was touched (key units; null = not a tap), kept in step with the typed word. */
    private var tapsWord = ""
    private val taps = ArrayList<GlideDecoder.Pt?>()
    /** The letters actually under the finger (a near miss can be shown as its neighbor while typing). */
    private val tapsRaw = StringBuilder()
    private fun resetTaps() { tapsWord = ""; taps.clear(); tapsRaw.setLength(0) }
    private fun addTap(letter: String) {
        taps += kb.tapPoint
        val r = kb.tapRaw
        tapsRaw.append(if (r == null) letter[0] else if (letter[0].isUpperCase()) r.uppercaseChar() else r)
    }
    private fun traceFor(word: String): TouchTrace? =
        if (word.isNotEmpty() && word == tapsWord && taps.size == word.length && tapsRaw.length == word.length && ::kb.isInitialized)
            aimCenters().let { c -> TouchTrace(ArrayList(taps), c, if (aim() == null) tapsRaw.toString() else lettersAt(taps, c, word)) } else null

    // ---- the user's aim (see TouchModel): learned and used only outside private mode and sensitive fields ----
    private lateinit var aims: TouchModels
    private fun aim(): TouchModel? = if (!::aims.isInitialized || !learning() || !prefs.learnAim) null else
        aims.of("${resources.configuration.orientation}-${prefs.oneHand}")
    private fun aimCenters() = kb.letterCenters().let { aim()?.shifted(it) ?: it }
    private var lastLetterAt = 0L
    /** The touch in progress hit a period or slash on the side of the space bar; and: such a mark was just typed. */
    private var maybeSpace = false
    private var doubtfulMark = false
    /** The last finished word and where it was touched: counted once the user goes on without undoing it. */
    private var aimPending: Pair<String, List<GlideDecoder.Pt?>>? = null
    private fun learnAim() {
        val (w, p) = aimPending ?: return
        aimPending = null
        aim()?.learn(w, p, kb.letterCenters())
    }

    /**
     * Which key a touch belongs to: moved back by the user's average miss; and while a word is being typed, a touch
     * on the very edge of the number row or of delete still means the letter next to it, and 🌐, or the side of the slash
     * key next to the space bar, hit in the full flow of typing means space (nobody switches language a fifth of a
     * second after a letter). Around the edges of the space bar the word so far has a say too (see [aroundSpace]).
     */
    private fun hitTest(x: Float, y: Float): KeyGeom? {
        val a = aim(); val kw = kb.keyWidthPx()
        val rh = kb.rowUnitPx()
        val fx = x - (a?.allX ?: 0f) * kw; val fy = y - (a?.allY ?: 0f) * rh
        maybeSpace = false
        val k = kb.keyAt(fx, fy) ?: return null
        if (page != Page.ALPHA || !suggestionsOn() || search != Search.NONE) return k
        val c = k.key.code
        if (typedWord.isEmpty()) return aroundSpace(k, fx / kw, fy / rh, kw, rh)
        if (c in '0'.code..'9'.code) kb.keyAt(fx, fy + EDGE_NUMBERS * rh)?.let { if (it.key.isLetter) return it }
        if ((c == Codes.LANG || c == '/'.code && typedWord.length > 1 && fx > k.rect.centerX()) && SystemClock.uptimeMillis() - lastLetterAt < FLOW_MS) return kb.keys.firstOrNull { it.key.code == Codes.SPACE } ?: k
        if (c == Codes.DELETE) kb.keyAt(fx - EDGE_DELETE * kw, fy)?.let { if (it.key.isLetter) return it }
        return aroundSpace(k, fx / kw, fy / rh, kw, rh).also { maybeSpace = it.key.code == '/'.code && fx > it.rect.centerX() || it.key.code == '.'.code && fx < it.rect.centerX() }
    }

    /**
     * The space bar (and the period and slash at its sides) or a letter of the row above? Weighs where the finger landed
     * against how well each goes on from the word typed so far: a whole word calls for a space, half a word for a letter.
     * [x], [y] in key units.
     */
    private fun aroundSpace(k: KeyGeom, x: Float, y: Float, kw: Float, rh: Float): KeyGeom {
        val space = kb.keys.firstOrNull { it.key.code == Codes.SPACE } ?: return k
        if (k.row != space.row && (k.row != space.row - 1 || !k.key.isLetter)) return k
        val dy = y - space.rect.centerY() / rh
        if (dy < -REACH) return k
        val w = typedWord.lowercase()
        fun beside() = x * kw < space.rect.left || x * kw > space.rect.right
        var below = if (k.row == space.row) k else kb.keyAt(x * kw, space.rect.centerY()) ?: return k
        // "24/7", "3.14", "ו/או": hardly a space after a digit or one Hebrew letter, so there the bar is only as wide as it looks.
        if (below === space && beside() && (w.length == 1 && lang == "he" || w.isEmpty() && ic()?.getTextBeforeCursor(1, 0)?.lastOrNull()?.isDigit() == true)) below = kb.keys.filter { it.row == space.row }.minByOrNull { maxOf(it.rect.left - x * kw, x * kw - it.rect.right) }!!
        if (dy > (if (below === space) -MIDDLE else -MIDDLE_MARK) || below !== space && below.key.kind != KeyKind.CHAR) return if (k.row == space.row) below else k
        val whole = if (w.isNotEmpty()) {
            val fix = lastSuggest?.autocorrect?.takeIf { lastSuggestTyped == typedWord && ' ' !in it }?.lowercase()
            fun p(t: String) = suggester.wordLogP(t, lang, wordContext?.first, wordContext?.second)
            maxOf(p(w), if (fix != null) p(fix) - FIX_NAT else -99.0)
        } else {
            val before = ic()?.getTextBeforeCursor(64, 0) ?: return k
            if (before.isNotEmpty() && !before.last().isWhitespace()) return if (k.row == space.row) below else k
            wordContext = TextTools.previousWords(before)
            AGAIN_NAT
        }
        var best = k; var bestScore = Double.NEGATIVE_INFINITY
        fun offer(g: KeyGeom, d2: Float, lp: Double) { val s = -d2 / (2 * TOUCH_SIGMA * TOUCH_SIGMA) + SPACE_ALPHA * lp; if (s > bestScore) { best = g; bestScore = s } }
        offer(below, dy * dy, whole - (if (below !== space) MARK_NAT else 0.0))
        for (g in kb.keys) if (g.row == space.row - 1 && g.key.isLetter) {
            val dx = x - g.rect.centerX() / kw; val ly = y - g.rect.centerY() / rh
            if (dx < 1 && dx > -1) offer(g, dx * dx + ly * ly, suggester.prefixLogP(w + g.key.label.lowercase(), lang, wordContext?.first, wordContext?.second))
        }
        return best
    }
    private var glidePreview: String? = null
    private var glideSession = 0
    private var glidePreviewBusy = false
    private var glideAlternatives: List<String> = emptyList()

    // voice
    private var voice: VoiceInput? = null
    /** What was heard so far, as it stands in the field (it changes until the sentence ends). */
    private var voiceShown = ""
    /** The language that is listened to (🌐 may change [lang] meanwhile), and the space a said sign took the place of. */
    private var voiceLang = "he"
    private var voiceTook = ""
    /** The app made our unfinished words final: they are taken out by hand before the better version is written. */
    private var voiceLoose = false
    /** The microphone key was tapped before the microphone was allowed: when, and in which app. */
    private var micWantedAt = 0L
    private var micWantedIn = ""
    private var voiceSnapshot: Snapshot? = null

    // AI / tools
    private sealed class AiState {
        object Idle : AiState()
        class Loading(val action: AiAction) : AiState()
        class Result(val action: AiAction, val text: String, val snap: Snapshot, val replaceField: Boolean, val warning: String? = null,
            /** The question, or the copied message that was answered (for "again"). */
            val asked: String? = null, val note: String? = null,
            /** The text in the field is another one by now: the user decides what to do with the answer. */
            val changed: Boolean = false,
            /** An answer of a feature (Feature.kt), not of an [AiAction]. */
            val by: AnswerOf? = null) : AiState()
        class AnswerOf(val title: String, val icon: String, val again: () -> Unit)
        /** A reply to the last copied text: the user sees it before it is sent. */
        class Confirm(val copied: String) : AiState()
        class Error(val msg: String, val retry: (() -> Unit)? = null) : AiState()
    }
    private var aiState: AiState = AiState.Idle
    private var aiSeq = 0
    /** The request on its way, to stop it. */
    private var aiAsk: AiAsk? = null
    /** Where [aiState] belongs, and whether that is here. */
    private var aiAt: Place? = null
    private var aiHere = Place.Same.NO
    /** It ended while the user was at something else: said on the strip. */
    private var aiOffer = false
    /** He waved it away: it stays in the tools only. */
    private var aiQuiet = false
    /** A line of the strip that was not finished when the keyboard closed, and where the present one is written. */
    private class Line(val search: Search, val prompt: Prompt?, val text: String, val at: Place)
    private var line: Line? = null
    private var lineHere = Place.Same.NO
    private var lineAt: Place? = null
    /** A word is being typed since the keyboard opened: it has the strip. */
    private var midWord = false
    /** For [Place]. */
    private var fieldNow = ""
    private var visit = 0
    private var pendingDisclosure: (() -> Unit)? = null
    private var disclosureText = ""
    private var disclosureTitle = ""

    // Translate bar (like Gboard's): what is typed in the bar is translated straight into the app.
    private val transBuf = StringBuilder()
    private var transStatus: String? = null
    private var transBusy = false
    /** Bumped when the box is cleared / sent / closed: answers for the old text are dropped. */
    private var transEpoch = 0
    private var transSeq = 0
    private var transAppliedSeq = 0
    /** The text whose translation is in the field now ("" = none). */
    private var transAppliedFor = ""
    /** Our translation is in the field as composing (replaceable) text. */
    private var transHasComposing = false
    private var transSendWhenReady = false
    private var lastTranslateAt = -TRANSLATE_SLOW_MS
    /** The provider said "too many requests": nothing is sent before this time, and how many times in a row it said so. */
    private var transHoldUntil = 0L
    private var transQuotaHits = 0
    /** The text of the newest question, and whether newer text waits for its answer. */
    private var transAskedFor = ""
    private var transHeld = false
    private val translateRunnable = Runnable { requestTranslation() }
    /** Test hook: how a text is translated (default: the user's AI provider). */
    internal var translator: ((String, String, (String?, String?) -> Unit) -> Unit)? = null

    /** Test hooks: a fake text field for JVM tests. Null in the real app. */
    internal var testIc: InputConnection? = null
    internal var testInfo: EditorInfo? = null
    private fun ic(): InputConnection? = testIc ?: currentInputConnection
    private fun editorInfo(): EditorInfo? = testInfo ?: currentInputEditorInfo

    internal fun suggesterForTest() = suggester
    internal fun stripForTest() = topBar.itemsForTest()
    internal fun keyboardForTest() = kb
    internal fun railForTest() = rail
    internal fun overlayForTest() = overlay
    internal fun panelForTest() = panel
    internal fun startVoiceSnapshotForTest() { voiceSnapshot = readField(); voiceLang = lang }
    internal fun injectAiResultForTest(action: AiAction, text: String) {
        showAi(AiState.Result(action, text, readField()!!, action.replaces)); showContent(Content.TOOLS)
    }
    internal fun stripViewForTest() = topBar
    internal fun openToolsForTest() = showContent(Content.TOOLS)
    internal fun fontSendOnForTest() = fontSendOn
    internal fun showContentForTest(name: String) = showContent(Content.valueOf(name))
    internal fun undoForTest() = doUndo()
    internal fun contentForTest() = contentMode.name
    internal fun userDictForTest() = userDict
    internal fun aiForTest() = ai
    internal fun toggleTranslateForTest() = toggleTranslate()
    internal fun translateBoxForTest() = transBuf.toString()

    private fun sendKey(code: Int, meta: Int = 0) {
        val ic = ic() ?: return
        val t = SystemClock.uptimeMillis()
        val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags))
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags))
    }

    /** What the field looked like when a voice/AI request started; results only apply if it is unchanged. */
    data class Snapshot(val epoch: Int, val before: String, val after: String, val selected: String) {
        val whole get() = before + selected + after
    }

    // ---------------- lifecycle ----------------

    /** Runs [block]; an unexpected error is written to the local fault log instead of killing the keyboard. */
    private inline fun safe(where: String, block: () -> Unit) {
        try { block() } catch (e: Exception) { onSafeError(e, where) }
    }

    private fun onSafeError(e: Exception, where: String) {
        CrashLog.record(this, e, where)
        if (::kb.isInitialized) kb.cancelAll()
    }

    private lateinit var stats: Stats
    private fun learning() = prefs.learnWords && !prefs.incognito && !sensitive

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        prefs = Prefs(this)
        stats = Stats(prefs)
        secure = SecureStore(this)
        ai = AiClient(prefs, secure)
        userDict = UserDictionary(File(filesDir, "user_words.txt"))
        aims = TouchModels(TouchModels.file(this))
        suggester = Suggester(Lexicon.EMPTY, Lexicon.EMPTY, userDict)
        clips = ClipHistory(prefs)
        shots = GalleryShots(this)
        lang = prefs.lastLang
        feel = KeyFeel(this, prefs); stats.onWord = { feel.word() }
        audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        prefs.sp.registerOnSharedPreferenceChangeListener(this)
        Thread {
            fun words(l: String) = try { assets.open("dict/$l.txt").use { w -> assets.open("dict/${l}_rare.bin").use { r -> Lexicon.load(w, r) } } } catch (e: Exception) { Lexicon.EMPTY }
            val he = words("he"); val en = words("en")
            he.buckets; en.buckets; he.chars; en.chars // warm word indexes + letter models off the main thread
            val heNext = try { assets.open("dict/he_next.bin").use { NextWords.load(it, he) } } catch (e: Exception) { NextWords.EMPTY }
            val enNext = try { assets.open("dict/en_next.bin").use { NextWords.load(it, en) } } catch (e: Exception) { NextWords.EMPTY }
            main.post { suggester.hebrew = he; suggester.english = en; suggester.hebrewNext = heNext; suggester.englishNext = enNext }
            val emoji = try { EmojiData.load(this) } catch (e: Exception) { null }
            main.post { if (emojiData == null) emojiData = emoji }
            try { TextImage.clean(this) } catch (_: Exception) { }
        }.apply { name = "dict-load"; priority = Thread.MIN_PRIORITY + 2 }.start()
        updateClipWatcher()
    }

    override fun onDestroy() {
        ThemeArt.clear(); if (!SettingsActivity.open) ThemeMini.clear() // another keyboard was chosen: this process may live on for hours
        watchShots(false)
        voice?.stop()
        clipWatcher?.stop()
        feel.release()
        prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
        saveDictAsync(); stats.save()
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onCreateInputView(): View {
        val ctx = this
        overlay = PreviewOverlay(ctx)
        topBar = TopBar(ctx)
        kb = KeyboardView(ctx, overlay).also { it.listener = this; it.touchResolver = { c -> resolveTouch(c) }; it.hitTest = { x, y -> hitTest(x, y) }; it.aimCenters = { aimCenters() } }
        // Keep the photo slice in the strip lined up when the keys area changes height (letters <-> symbols <-> numbers).
        kb.onHeightChanged = { h -> topBar.bgTotalHeight = topBar.barHeight() + h }
        panel = PanelView(ctx)
        val strip = feel.attach(kb, topBar)
        content = FrameLayout(ctx)
        content.addView(kb, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(strip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        rail = OneHandRail(ctx, onSwap = { prefs.oneHand = if (prefs.oneHand == 2) 1 else 2 }, onExpand = { prefs.oneHand = 0 })
        row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        appliedOneHand = -1
        val r = object : FrameLayout(ctx) {
            /** A fault in a button must not take the keyboard down in the middle of typing. */
            override fun dispatchTouchEvent(e: android.view.MotionEvent): Boolean = try { super.dispatchTouchEvent(e) } catch (x: Exception) { onSafeError(x, "touch"); true }
        }
        // Key order is physical: never mirror the keyboard when the system language is Hebrew.
        r.layoutDirection = View.LAYOUT_DIRECTION_LTR
        r.addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        feel.layerOn(r)
        r.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root = r
        emojiPanel = null
        applySettings()
        // Made again in the middle of a field (the phone was turned, day / night changed): go on where we were.
        if (viewStarted) { kb.enterIcon = enterIconFor(editorInfo()); showContent(contentMode) }
        return r
    }
    /** Between onStartInputView and onFinishInputView: what we know about the field ([sensitive]...) is up to date. */
    private var viewStarted = false

    /** One-handed (portrait only): the strip + keys narrow to one side; the other side holds "switch side" / "full width". */
    private fun applyOneHand() {
        val dm = resources.displayMetrics
        val mode = if (dm.widthPixels > dm.heightPixels) 0 else prefs.oneHand.coerceIn(0, 2)
        val key = mode * 100_000 + dm.widthPixels
        if (key == appliedOneHand) return
        appliedOneHand = key
        row.removeAllViews()
        if (mode == 0) { row.addView(column, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)); return }
        val colLp = LinearLayout.LayoutParams((dm.widthPixels * OneHandRail.WIDTH).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        val railLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        if (mode == 1) { row.addView(rail, railLp); row.addView(column, colLp) } else { row.addView(column, colLp); row.addView(rail, railLp) }
    }

    private fun applySettings() {
        if (root == null) return
        applyOneHand()
        // Optional photo background: one picture across strip + keys. Read in the background the first time.
        val photoOn = prefs.bgImageOn && !prefs.contrast
        val photo = if (photoOn) BgImage.ready(this) { applySettings() } else null
        val art = prefs.artOn && !(photoOn && BgImage.waiting(this)) // no drawing for a moment before the photo
        theme = Themes.withAccent(Themes.current(this, prefs.themeId, prefs.nightThemeId), prefs.accentColor)
            .let { if (prefs.contrast) Themes.strong(it) else if (art) it else it.copy(art = null) }
        topBar.big = prefs.bigStrip; panel.big = prefs.bigStrip; emojiPanel?.big = prefs.bigStrip
        kb.animations = prefs.animations; topBar.animations = prefs.animations; rail.animations = prefs.animations
        kb.keyShape = prefs.keyShape
        kb.theme = theme
        kb.heightPercent = prefs.heightPercent
        kb.glideEnabled = prefs.glide
        kb.spaceSwipeLang = prefs.spaceSwipeLang
        kb.showTrail = prefs.glideTrail
        kb.popupPreview = prefs.popupPreview
        kb.showHints = prefs.keyHints
        kb.borderless = prefs.borderless && !prefs.contrast
        kb.labelSize = prefs.labelSizePct / 100f
        kb.longPressMs = prefs.longPressMs.toLong()
        topBar.theme = theme
        rail.theme = theme
        panel.theme = theme
        emojiPanel?.theme = theme
        root?.setBackgroundColor(theme.bgBottom)
        colorNavBar()
        feel.apply(theme, sensitive)
        suggester.useBuiltin = prefs.builtinDict
        suggester.shortcuts = prefs.shortcuts()
        if (::kb.isInitialized) { kb.layout = buildLayout(); }
        topBar.bgTotalHeight = topBar.barHeight() + kb.desiredHeight()
        kb.bgOffsetY = topBar.barHeight()
        kb.bgImage = photo
        topBar.bgImage = photo
        rail.photo = photo != null
        panel.bgImage = photo; panel.bgOffsetY = topBar.barHeight()
        emojiPanel?.let { it.bgImage = photo; it.bgOffsetY = topBar.barHeight() }
        topBar.animateItems = prefs.animations; panel.animations = prefs.animations
        for (v in listOfNotNull(topBar, panel, emojiPanel, kb)) v.isHapticFeedbackEnabled = prefs.vibrate
    }

    /** The system navigation bar under the keyboard takes the keyboard's color (light icons on dark themes). */
    @Suppress("DEPRECATION")
    private fun colorNavBar() {
        val w = window?.window ?: return
        try {
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            w.navigationBarColor = theme.bgBottom or 0xFF000000.toInt()
            val d = w.decorView
            d.systemUiVisibility = if (theme.light) d.systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            else d.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
        } catch (_: Exception) { }
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        if (key == "clips" || key?.startsWith("emoji_") == true || key?.startsWith("st_") == true || key == "tips_shown" ||
            key == "last_lang" || key == "voice_told" || key == "voice_online" || key == "translate_ok_for" || key == "easy_was" || key == "my_actions") return
        if (key == "dict_version") { userDict.reload(); if (userDict.size() == 0) aims.clear(); return } // "forget everything" includes the aim
        // "bg_version" (a new photo was saved) falls through to applySettings below.
        if (key == "clip_history") updateClipWatcher()
        if (key == "learn_aim" && !prefs.learnAim) aims.clear()
        main.post { safe("settings") { applySettings() }; refreshStrip() }
    }

    private fun updateClipWatcher() {
        if (prefs.clipboardHistory) {
            if (clipWatcher == null) clipWatcher = ClipWatcher(this) { t -> if (!sensitive && !prefs.incognito) clips.add(t) }
            clipWatcher?.start()
        } else clipWatcher?.stop()
    }

    override fun onStartInput(info: EditorInfo?, restarting: Boolean) { super.onStartInput(info, restarting); if (!restarting) visit++ }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (!::kb.isInitialized) return
        val going = restarting && viewStarted
        viewStarted = true
        safe("start") { startInputView(info, restarting, going) }
    }

    /** [going]: the app restarted the input while the keyboard was in use (some do it after every change). */
    private fun startInputView(info: EditorInfo?, restarting: Boolean, going: Boolean) {
        if (!restarting) {
            epoch++
            aimPending = null
            cursorAt = info?.let { if (it.initialSelStart == it.initialSelEnd) it.initialSelEnd else -1 } ?: -1; echoAt = -1
            undo.clear()
            resetTranslate()
            toolbarPinned = false
            draft = ""
            val chat = "${info?.packageName}/${info?.fieldId}"
            if (chat != sentIn) { sentIn = chat; sent.clear() }
        }
        val was = sensitive to fieldKind
        sensitive = FieldGate.isSensitive(info)
        fieldKind = FieldGate.fieldKind(info)
        // The same field goes on: the page, the language, caps lock and an open panel stay as the user left them.
        val fresh = !going || was != sensitive to fieldKind
        if (fresh) stopVoice() else if (voiceShown.isNotEmpty()) voiceLoose = true
        if (restarting && info?.initialSelEnd == 0) cheer(cursorAt)
        if (restarting && !sensitive) noticeSent() // many apps empty the field this way when a message is sent
        if (fresh) { holdLine(); search = Search.NONE }
        fieldNow = Place.field(info)
        tip = null; offer = null
        // A tip on every third opening only (the toolbar stays reachable the rest of the time), each tip once.
        // The very first opening shows the toolbar; what is new ([Discover]) comes in the few after it.
        val n = prefs.tipsShown
        if (!restarting && !sensitive && fieldKind == FieldKind.TEXT && (n < TIPS.size * 3 || Discover.left(prefs))) {
            if (n % 3 == 2) tip = TIPS.getOrNull(n / 3) else if (n > 0) offer = Discover.next(prefs, theme)
            prefs.tipsShown = n + 1
        }
        if (fresh) page = when (fieldKind) { FieldKind.NUMBER -> Page.NUMPAD; FieldKind.PHONE -> Page.PHONE; else -> Page.ALPHA }
        // Passwords, emails and web addresses are almost always Latin: open them in English (like Samsung does),
        // without changing the language remembered for normal fields.
        if (fresh) englishField = fieldKind == FieldKind.EMAIL || fieldKind == FieldKind.URL || FieldGate.isPassword(info)
        // If the app says which language the field expects (hint locales), follow it for this field only.
        val hinted = info?.hintLocales?.takeIf { it.size() > 0 }?.get(0)?.language
        val hintLang = when (hinted) { "en" -> "en"; "he", "iw" -> "he"; else -> null }
        if (fresh && hintLang == "en") englishField = true
        if (fresh) lang = if (englishField) "en" else hintLang ?: prefs.lastLang
        lastAutocorrect = null; lastAutoSpace = false; glideWord = null; suppressAutocorrect = null; strayWords.clear()
        glidePreview = null; glideSession++
        if (fresh) { kb.shiftState = 0; kb.cancelAll(keepTaps = onDigits && kb.layout == buildLayout()); showContent(Content.KEYS) }
        applySettings()
        prepareArt()
        kb.enterIcon = enterIconFor(info)
        if (!restarting) fontSendOn = theme.hasDecorativeFont && prefs.fontSend && !sensitive && fieldKind == FieldKind.TEXT
        updateAutoCap()
        refreshLatestShot(); watchShots(true)
        if (fresh) leftovers()
        refreshStrip()
        if (fresh && !sensitive && fieldKind == FieldKind.TEXT) Works.takeNext()?.let { id -> features.firstNotNullOfOrNull { it as? DrawFeature }?.openSaved(id) }
        startWantedMic(info)
        feel.show()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        viewStarted = false
        glidePreview = null; glideSession++
        feel.hide()
        stopVoice()
        // The translation in the field is final once the keyboard goes away: a late answer would be added after it.
        if (search == Search.TRANSLATE) { resetTranslate(); search = Search.NONE }
        holdLine()
        if (prefs.incognito || contentMode == Content.TOOLS && aiState is AiState.Error) dropAi() // (a fault that was read is done with)
        if (::kb.isInitialized) kb.cancelAll(keepTaps = finishingInput && onDigits) // (maybe only on the way to the next code box)
        watchShots(false)
        // Nobody is looking: no more tries to translate, and nothing is sent.
        main.removeCallbacks(translateRunnable)
        saveDictAsync(); stats.save()
    }

    private val onDigits get() = page == Page.NUMPAD || page == Page.PHONE

    /** Starts painting the theme's scene now, a few frames before the keys are drawn for the first time. */
    private fun prepareArt() {
        if (kb.bgImage != null) return
        val dm = resources.displayMetrics
        // Lying down, bars and the camera can take a part of the width: wait for the real one.
        val w = if (kb.width > 0) kb.width else if (dm.widthPixels > dm.heightPixels) return else if (prefs.oneHand in 1..2) (dm.widthPixels * OneHandRail.WIDTH).toInt() else dm.widthPixels
        ThemeArt.prepare(theme, w, topBar.barHeight() + kb.desiredHeight())
    }

    /** The phone is short of memory while the keyboard is not in use: pictures can be made again. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) { ThemeMini.clear(); thumbs.clear(); if (featuresLazy.isInitialized()) features.forEach { it.trim() } }
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) ThemeArt.clear()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        stopVoice()
        main.removeCallbacks(draftRunnable); draft = ""; sent.clear() // the next field may be another chat
        resetTranslate()
        if (search == Search.TRANSLATE) search = Search.NONE
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        if (::kb.isInitialized) { kb.cancelAll(); kb.rest(); ThemeArt.rest(theme) }
        if (!SettingsActivity.open) ThemeMini.clear() // (it shows the same previews)
        stopVoice()
        watchShots(false)
    }

    override fun onUpdateSelection(oss: Int, ose: Int, nss: Int, nse: Int, cs: Int, ce: Int) {
        super.onUpdateSelection(oss, ose, nss, nse, cs, ce)
        // The app took our translation as final (sent it, or the user tapped elsewhere): start a new one.
        if (search == Search.TRANSLATE && transHasComposing && cs < 0 && ce < 0) resetTranslate()
        if (voiceShown.isNotEmpty()) followVoice(nss, nse, cs, ce)
        if (nss == 0 && nse == 0 && draft.isNotEmpty()) noticeSent()
        if (nss == 0 && nse == 0) cheer(oss)
        // Only the echo of the letter just typed: the strip already follows it. Reading the text again would make
        // the keyboard wait for the app twice on every key.
        val echo = nss == nse && nse == echoAt
        cursorAt = if (nss == nse) nse else -1; echoAt = -1
        if (!echo) scheduleRefresh()
        if (contentMode == Content.FEATURE) feature?.fieldChanged()
    }
    /** The cursor as the app last reported it, and where it will be after the letter just typed (-1 = not known). */
    private var cursorAt = -1
    private var echoAt = -1

    private var learnedSinceSave = 0

    /** Learn a word; every 15 words the file is saved in the background (Android may kill the keyboard any time). */
    private fun learn(word: String, prev: String?, keep: Boolean = false) {
        if (keep) userDict.keep(word, prev) else userDict.learn(word, prev)
        if (++learnedSinceSave >= 15) { learnedSinceSave = 0; saveDictAsync() }
    }

    /** Learns a correction, which may be two words ("מה קורה"). */
    private fun learnWords(text: String, prev: String?) {
        var p = prev
        for (w in text.split(' ')) { learn(w, p); p = w }
    }

    private fun saveDictAsync() {
        if (!::userDict.isInitialized || !userDict.dirty && !aims.dirty) return
        Thread({ if (userDict.dirty) userDict.save(); aims.save() }, "dict-save").start()
    }

    private fun enterIconFor(info: EditorInfo?): String {
        if (info == null) return "enter"
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return "enter"
        return when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEND -> "send"
            EditorInfo.IME_ACTION_SEARCH -> "search"
            EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_NEXT -> "next"
            EditorInfo.IME_ACTION_DONE -> "done"
            EditorInfo.IME_ACTION_PREVIOUS -> "prev"
            else -> "enter"
        }
    }

    private fun buildLayout(): Layout = when (page) {
        Page.NUMPAD -> Layouts.numpad(false)
        Page.PHONE -> Layouts.numpad(true)
        Page.SYM1 -> Layouts.symbols(lang, fieldKind)
        Page.SYM2 -> Layouts.symbols2(lang, fieldKind)
        Page.ALPHA -> Layouts.forLang(lang, prefs.numberRow, fieldKind, prefs.deleteTop)
    }

    private fun setPage(p: Page) { page = p; kb.layout = buildLayout(); updateAutoCap(); refreshStrip() }

    // ---------------- feedback ----------------

    override fun onPress(key: Key) {
        feel.press(key)
    }

    /**
     * A short message. Android 13+ silently drops the toasts of an app that has no permission for notifications, and a
     * keyboard has no reason to ask for one: then the message is shown on the strip.
     */
    private fun toast(s: String) {
        val seen = try { (getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager).areNotificationsEnabled() } catch (_: Exception) { true }
        if (seen || root == null) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); return }
        notice = s
        main.removeCallbacks(noticeOver); main.postDelayed(noticeOver, 2500L + 45L * s.length)
        refreshStrip()
    }
    private var notice: String? = null
    private val noticeOver = Runnable { if (notice != null) { notice = null; refreshStrip() } }

    // ---------------- keys ----------------

    override fun onKey(key: Key) = safe("key") { onKeyImpl(key); afterSign(key.code) }

    /** A sign was written since the page of signs was opened: the next space goes back to the letters. */
    private var signWritten = false
    /** The keyboard itself has just put the space behind a comma. */
    private var spaceWritten = false

    /** "word, " with the comma from the page of signs: a space after a sign means that words follow. A space before it does not. */
    private fun afterSign(code: Int?) {
        if (page != Page.SYM1 && page != Page.SYM2) return
        when (code) {
            Codes.SPACE -> if (signWritten) setPage(Page.ALPHA)
            Codes.SYMBOLS -> { signWritten = false; spaceWritten = false }
            Codes.MORE_SYMBOLS, Codes.DELETE, Codes.ENTER, Codes.EMOJI, Codes.SHIFT -> {}
            else -> if (spaceWritten) setPage(Page.ALPHA) else signWritten = true
        }
        spaceWritten = false
    }

    private fun onKeyImpl(key: Key) {
        val ic = ic()
        when (key.code) {
            Codes.SHIFT -> { onShiftTap(); return }
            Codes.SYMBOLS -> {
                // The word is decided while its letters are here: a comma from the next page corrects it too.
                if (page == Page.ALPHA && typedWord.isNotEmpty() && lastSuggestTyped != typedWord) refreshStrip()
                setPage(Page.SYM1); return
            }
            Codes.ALPHA -> { setPage(Page.ALPHA); return }
            Codes.MORE_SYMBOLS -> { setPage(if (page == Page.SYM1) Page.SYM2 else Page.SYM1); return }
            Codes.LANG -> { switchLang(); return }
            Codes.EMOJI -> { openEmoji(); return }
        }
        if (search != Search.NONE) { onSearchKey(key); return }
        if (ic == null) return
        endVoice()
        when (key.code) {
            Codes.DELETE -> handleDelete(ic)
            Codes.ENTER -> handleEnter(ic)
            Codes.SPACE -> handleSpace(ic)
            else -> {
                var t = key.output
                if (kb.shiftState > 0 && lang == "en" && page == Page.ALPHA) t = t.uppercase()
                handleText(ic, t)
            }
        }
    }

    override fun onText(text: String) = safe("text") { onTextImpl(text); afterSign(null) }

    private fun onTextImpl(text: String) {
        if (search == Search.TRANSLATE) { transBuf.append(text); onTransChanged(); return }
        if (search != Search.NONE) { searchBuf.append(text); refreshStrip(); onSearchChanged(); return }
        val ic = ic() ?: return
        endVoice()
        handleText(ic, text)
    }

    /** With English text selected, shift cycles it: UPPER -> lower -> Title. */
    private fun cycleSelectionCase(): Boolean {
        if (lang != "en" || sensitive) return false
        val ic = ic() ?: return false
        val sel = ic.getSelectedText(0)?.toString() ?: return false
        if (sel.none { it.isLetter() }) return false
        val next = when (sel) {
            sel.uppercase() -> sel.lowercase()
            sel.lowercase() -> sel.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            else -> sel.uppercase()
        }
        val start = ic.getTextBeforeCursor(100_000, 0)?.length ?: return false
        ic.beginBatchEdit(); ic.commitText(next, 1); ic.setSelection(start, start + next.length); ic.endBatchEdit()
        return true
    }

    private fun onShiftTap() {
        if (cycleSelectionCase()) { kb.shiftState = 0; return }
        autoShifted = false
        val now = SystemClock.uptimeMillis()
        kb.shiftState = when (kb.shiftState) {
            0 -> if (now - lastShiftTap < 320) 2 else 1
            1 -> if (now - lastShiftTap < 320) 2 else 0
            else -> 0
        }
        lastShiftTap = now
    }

    override fun onShiftLongPress() { kb.shiftState = 2 }
    override fun onShiftChordRelease() { if (kb.shiftState == 1) kb.shiftState = 0 }

    override fun onLangSwipe() = safe("lang-swipe") { switchLang() }

    override fun onLangLongPress() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }

    /** "Rashi mode": live preview in the theme's font + one-tap send as an image. Per field. */
    private var fontSendOn = false

    /** True in password / email / URL fields, which open in English. */
    private var englishField = false

    /** Between the letters: Hebrew, English, Hebrew. From the signs or the numbers always to the Hebrew letters. */
    private fun switchLang() {
        val to = if (page != Page.ALPHA || lang != "he") "he" else "en"
        if (to != lang && page == Page.ALPHA) strayBeforeSwitch()
        toLang(to)
    }

    private fun toLang(to: String) {
        if (to != lang) resetTaps() // they were on the letters of the other language
        lang = to
        if (!englishField) prefs.lastLang = lang
        kb.shiftState = 0
        page = Page.ALPHA
        kb.layout = buildLayout()
        updateAutoCap()
        refreshStrip()
    }

    private fun suggestionsOn() = prefs.suggestions && !sensitive && fieldKind == FieldKind.TEXT

    private fun clearTransient() {
        lastAutocorrect = null
        glideWord = null; glideAlternatives = emptyList()
        undo.breakMerge()
    }

    /**
     * Which letter did the finger mean? Combines where it touched (a bell curve around each key center) with how well
     * each letter continues the word being typed. Tuned on simulated taps: same as plain nearest-key for accurate
     * typing, and 59% -> 70% whole words right for very sloppy fast typing.
     */
    internal fun resolveTouch(cands: List<Pair<KeyGeom, Float>>): KeyGeom {
        val first = cands.first().first
        if (!suggestionsOn() || page != Page.ALPHA || search != Search.NONE) return first
        if (typedWord.isEmpty()) wordContext = ic()?.getTextBeforeCursor(64, 0)?.let { TextTools.previousWords(it) }
        val typed = typedWord.lowercase()
        return cands.maxByOrNull { (kg, d) ->
            -d * d / (2 * TOUCH_SIGMA * TOUCH_SIGMA) + TOUCH_ALPHA * suggester.prefixLogP(typed + kg.key.label.lowercase(), lang, wordContext?.first, wordContext?.second)
        }!!.first
    }

    /**
     * The cursor was put inside a word ("של|ום"): the part before it is not a word to correct or to learn. A word typed
     * just now right before another one is ([tapsWord]: all its letters were typed in one go).
     */
    private fun insideWord(ic: InputConnection, word: String) =
        word != tapsWord && ic.getTextAfterCursor(1, 0)?.firstOrNull()?.let { Character.isLetter(it) } == true

    /** A comma or question mark ends a word just like a space does. Not a period after Latin letters: "ynet." may become an address. */
    private fun correctBefore(ic: InputConnection, mark: String): Boolean {
        if (!prefs.autocorrect || !suggestionsOn() || page != Page.ALPHA && page != Page.SYM1 && page != Page.SYM2 || mark !in listOf(",", "?", "!", ".") || mark == "." && lang == "en") return false
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return false
        val word = TextTools.wordBefore(before)
        if (word.isEmpty() || word == suppressAutocorrect || TextTools.inAddress(before, word) || insideWord(ic, word)) return false
        val (prev2, prev) = TextTools.previousWords(before.dropLast(word.length))
        val fix = (if (lastSuggestTyped == word) lastSuggest else suggester.suggest(word, lang, 4, prev, if (page == Page.ALPHA) traceFor(word) else null, prev2))?.autocorrect ?: return false
        if (fix == word) return false
        ic.beginBatchEdit()
        ic.deleteSurroundingText(word.length, 0)
        ic.commitText(fix + mark, 1)
        ic.endBatchEdit()
        typedWord = ""; resetTaps(); lastAutoSpace = false
        lastAutocorrect = word + mark to fix + mark
        if (learning()) learnWords(fix, TextTools.previousWord(before.dropLast(word.length)))
        stats.word(); stats.autocorrect()
        afterEdit()
        return true
    }

    private fun handleText(ic: InputConnection, text: String) {
        val glideWasLast = glideWord != null
        clearTransient()
        undoHint = false; lineHere = Place.Same.NO; midWord = text.length == 1 && Character.isLetter(text[0])
        toolbarPinned = false
        tip = null; offer = null; notice = null
        val letter = text.length == 1 && Character.isLetter(text[0])
        val punct = text.length == 1 && text[0] in ".,?!:;"
        if (!letter && !lastAutoSpace && !glideWasLast && strayMark(ic, text)) return
        if (punct && !lastAutoSpace && !glideWasLast && correctBefore(ic, text)) return
        if (!letter) resetTaps()
        else if (typedWord == tapsWord) { tapsWord += text; addTap(text) }
        else { resetTaps(); tapsWord = text; addTap(text) }
        if (letter) lastLetterAt = SystemClock.uptimeMillis() else doubtfulMark = maybeSpace && (text == "." || text == "/")
        typedWord = if (letter) typedWord + text else ""
        ic.beginBatchEdit()
        if (punct && lastAutoSpace) {
            val b = ic.getTextBeforeCursor(1, 0)
            if (b != null && b.toString() == " ") { ic.deleteSurroundingText(1, 0); ic.commitText("$text ", 1); spaceWritten = text == "," } else ic.commitText(text, 1)
        } else {
            if (punct && !sensitive) learnBeforeCursor(ic)
            ic.commitText(text, 1)
        }
        ic.endBatchEdit()
        lastAutoSpace = false
        if (kb.shiftState == 1 && !kb.isShiftHeld) kb.shiftState = 0
        val at = cursorAt
        afterEdit()
        if (letter && at >= 0) { cursorAt = at + 1; echoAt = at + 1 }
    }

    private fun afterEdit() {
        cursorAt = -1; echoAt = -1
        scheduleRefresh()
    }

    private fun handleSpace(ic: InputConnection) {
        undoHint = false
        val now = SystemClock.uptimeMillis()
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: ""
        val word = TextTools.wordBefore(before)
        val glided = glideWord != null && glideWord == word
        val doubtful = doubtfulMark; doubtfulMark = false
        val trace = traceFor(word)
        val whole = word.isNotEmpty() && !insideWord(ic, word)
        glideWord = null
        typedWord = ""
        resetTaps()
        undo.breakMerge()
        if (whole && !sensitive) {
            val expansion = suggester.shortcuts[word]
            val prev = TextTools.previousWord(before.dropLast(word.length))
            val (c2, c1) = TextTools.previousWords(before.dropLast(word.length))
            // Fast typing can land the space before the debounced strip refresh ran for the last letter: decide now.
            val res = if (lastSuggestTyped == word) lastSuggest
                else if (!glided && suggestionsOn() && page == Page.ALPHA) suggester.suggest(word, lang, 4, c1, trace, c2) else null
            val literal = TextTools.inAddress(before, word)
            val auto = if (prefs.autocorrect && suggestionsOn() && word != suppressAutocorrect && !literal) res?.autocorrect else null
            if (expansion == null && !glided && !literal && strayWord(word, before, trace, res)) {
                ic.commitText(" ", 1)
                lastAutocorrect = null; lastAutoSpace = false; lastSpaceTime = now
                afterEdit(); return
            }
            val replacement = expansion ?: auto
            learnAim()
            val meant = replacement ?: word
            feel.finished(meant)
            aimPending = if (learning() && expansion == null && trace != null && meant.length == trace.points.size && suggester.lexicon(lang).contains(meant)) meant to trace.points else null
            if (replacement != null && replacement != word) {
                ic.beginBatchEdit()
                ic.deleteSurroundingText(word.length, 0)
                ic.commitText("$replacement ", 1)
                ic.endBatchEdit()
                lastAutocorrect = word to "$replacement "
                if (learning() && expansion == null) learnWords(replacement, prev)
                stats.word(); if (expansion == null) stats.autocorrect()
                lastAutoSpace = false; lastSpaceTime = now
                afterEdit(); return
            }
            // A slip that only shows now that the word is finished: "של.ום", "על תדאג".
            if (prefs.autocorrect && suggestionsOn() && !glided && suppressAutocorrect?.let { before.endsWith(it) } != true) suggester.secondLook(before, word, lang, doubtful)?.let { (n, better) ->
                ic.beginBatchEdit()
                ic.deleteSurroundingText(n, 0)
                ic.commitText("$better ", 1)
                ic.endBatchEdit()
                lastAutocorrect = before.takeLast(n) to "$better "
                if (learning()) learnWords(better, null)
                stats.word(); stats.autocorrect()
                lastAutoSpace = false; lastSpaceTime = now
                afterEdit(); return
            }
            // Typed again right after undoing its autocorrect: the user means this word - trust it at once.
            if (learning() && fieldKind == FieldKind.TEXT && !literal) learn(word, prev, keep = word == suppressAutocorrect)
            stats.word()
        }
        val stray = word.isEmpty() && strayRun(before)
        lastAutocorrect = null
        // Double space -> ". "
        if (prefs.doubleSpacePeriod && now - lastSpaceTime < 600 && before.length >= 2 && before.last() == ' ' &&
            before[before.length - 2].let { Character.isLetterOrDigit(it) }) {
            ic.beginBatchEdit(); ic.deleteSurroundingText(1, 0); ic.commitText(". ", 1); ic.endBatchEdit()
            if (stray) strayWords[strayWords.size - 1] = strayWords.last().let { (a, b) -> a.dropLast(1) + ". " to b.dropLast(1) + ". " }
            lastSpaceTime = 0
        } else {
            ic.commitText(" ", 1)
            if (stray) strayWords += " " to " "
            lastSpaceTime = now
        }
        lastAutoSpace = false
        if (kb.shiftState == 1 && !kb.isShiftHeld) kb.shiftState = 0
        afterEdit()
    }

    private fun learnBeforeCursor(ic: InputConnection) {
        if (!learning() || fieldKind != FieldKind.TEXT) return
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return
        val w = TextTools.wordBefore(before)
        if (w == strayLast.first && strayLast.second != null) return // "akti"
        if (w.isNotEmpty() && !TextTools.inAddress(before, w) && !insideWord(ic, w)) learn(w, TextTools.previousWord(before.dropLast(w.length)))
    }

    /** The character the last delete press removed (put back if a slide from delete is cancelled), else null. */
    private var lastDeleted: String? = null
    /** Slide-from-delete state: text before the cursor when it started, absolute cursor (-1 = unknown), selected length. */
    private var swipeBefore: String? = null
    private var swipeCursor = -1
    private var swipeLen = 0
    private var swipeRestore: String? = null

    /** Absolute cursor position, only when the app reports it reliably (no selection); -1 otherwise. */
    private fun absoluteCursor(ic: InputConnection): Int {
        val et = try { ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) } catch (_: Exception) { null } ?: return -1
        return if (et.selectionStart >= 0 && et.selectionStart == et.selectionEnd) et.startOffset + et.selectionEnd else -1
    }

    /** The user writes on the strip (what to draw, a question…): what the keys do belongs there and not to the chat. */
    private fun onStrip() = search == Search.PROMPT || search == Search.AI_ASK
    /** A slide from delete while writing on the strip: how many words. */
    private var stripSwipe: Int? = null

    override fun onDeleteSwipe(words: Int) = safe("delete-swipe") {
        if (onStrip() || stripSwipe != null) { stripSwipe = words; return@safe }
        val ic = ic() ?: return@safe
        if (swipeBefore == null) {
            endVoice()
            swipeBefore = ic.getTextBeforeCursor(SWIPE_WINDOW, 0)?.toString() ?: ""
            swipeCursor = absoluteCursor(ic)
            swipeRestore = lastDeleted
            lastDeleted = null
        }
        val before = swipeBefore ?: return@safe
        var i = before.length
        repeat(words) {
            while (i > 0 && before[i - 1].isWhitespace()) i--
            while (i > 0 && !before[i - 1].isWhitespace()) i--
        }
        val len = before.length - i
        if (len != swipeLen) {
            swipeLen = len
            // Show what will go: the app highlights it (only with a reliable cursor position - never guess offsets).
            if (swipeCursor >= 0) ic.setSelection(swipeCursor - len, swipeCursor)
            if (prefs.vibrate) kb.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    override fun onDeleteSwipeEnd(commit: Boolean) = safe("delete-swipe-end") {
        stripSwipe?.let { n ->
            stripSwipe = null
            if (commit && onStrip()) { repeat(n) { searchBuf.setLength(searchBuf.trimEnd().indexOfLast { it.isWhitespace() } + 1) }; refreshStrip() }
            return@safe
        }
        if (commit) deletedAt = SystemClock.uptimeMillis()
        val ic = ic()
        val before = swipeBefore
        if (ic != null && before != null) {
            ic.beginBatchEdit()
            if (swipeCursor >= 0) ic.setSelection(swipeCursor, swipeCursor)
            if (commit && swipeLen > 0) {
                // Relative to the cursor, so a wrong offset can never delete the wrong text.
                ic.deleteSurroundingText(swipeLen, 0)
                if (!sensitive) { undo.deletingAt(before); undo.recordDelete(before.substring(before.length - swipeLen), true); undo.deletedTo(before.dropLast(swipeLen)); undoHint = true }
            } else swipeRestore?.let { ic.commitText(it, 1); undo.unrecordDelete(it) } // slid back: nothing is deleted
            ic.endBatchEdit()
        }
        swipeBefore = null; swipeCursor = -1; swipeLen = 0; swipeRestore = null
        typedWord = ""; resetTaps(); lastAutocorrect = null
        afterEdit()
    }

    private fun handleDelete(ic: InputConnection) {
        deletedAt = SystemClock.uptimeMillis()
        glideWord = null
        lastAutoSpace = false
        lastDeleted = null
        // Backspace right after an autocorrect restores what was typed.
        lastAutocorrect?.let { (orig, repl) ->
            lastAutocorrect = null
            val b = ic.getTextBeforeCursor(repl.length, 0)?.toString()
            if (b == repl) {
                aimPending = null
                ic.beginBatchEdit(); ic.deleteSurroundingText(repl.length, 0); ic.commitText(orig, 1); ic.endBatchEdit()
                // Undone after a comma or question mark: the word is already finished, so it is trusted here (after a space: when the space comes again).
                val word = if (orig.last().isLetter()) orig else orig.dropLast(1)
                suppressAutocorrect = word
                if (word != orig && learning() && fieldKind == FieldKind.TEXT) learn(word, null, keep = true)
                afterEdit(); return
            }
        }
        val sel = ic.getSelectedText(0)
        if (!sel.isNullOrEmpty()) {
            if (!sensitive) { undo.recordDelete(sel.toString(), false); if (sel.length >= 8) undoHint = true }
            ic.commitText("", 1)
            afterEdit(); return
        }
        var before = ic.getTextBeforeCursor(32, 0)
        if (before.isNullOrEmpty()) { sendKey(KeyEvent.KEYCODE_DEL); afterEdit(); return }
        if (TextTools.graphemeFillsWindow(before)) ic.getTextBeforeCursor(4096, 0)?.let { before = it }
        if (typedWord.isNotEmpty() && typedWord == tapsWord && taps.isNotEmpty() && tapsRaw.isNotEmpty()) {
            tapsWord = tapsWord.dropLast(1); taps.removeAt(taps.size - 1); tapsRaw.setLength(tapsRaw.length - 1)
        } else resetTaps()
        if (typedWord.isEmpty()) doubtfulMark = false
        typedWord = typedWord.dropLast(1)
        undo.deletingAt(before!!)
        val n = TextTools.lastGraphemeLength(before!!)
        val deleted = before!!.subSequence(before!!.length - n, before!!.length).toString()
        ic.deleteSurroundingText(n, 0)
        lastDeleted = deleted
        if (!sensitive) { undo.recordDelete(deleted, true); undo.deletedTo(before!!.subSequence(0, before!!.length - n)) }
        afterEdit()
    }

    override fun onDeleteRepeat(count: Int) = safe("delete-repeat") { onDeleteRepeatImpl(count); feel.deleting(count) }

    private fun onDeleteRepeatImpl(count: Int) {
        if (search == Search.TRANSLATE) { ic()?.let { onTranslateKey(kb.layout.rows.flatMap { r -> r.keys }.firstOrNull { k -> k.code == Codes.DELETE } ?: return) }; return }
        if (search != Search.NONE) { eraseOnStrip(); return }
        val ic = ic() ?: return
        endVoice()
        deletedAt = SystemClock.uptimeMillis()
        if (count < KeyboardView.WORD_DELETE_AFTER) { handleDelete(ic); return }
        // Held long: delete whole words.
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return
        if (before.isEmpty()) { sendKey(KeyEvent.KEYCODE_DEL); return }
        var i = before.length
        while (i > 0 && before[i - 1].isWhitespace()) i--
        while (i > 0 && !before[i - 1].isWhitespace()) i--
        val n = (before.length - i).coerceAtLeast(1)
        val deleted = before.substring(before.length - n)
        ic.deleteSurroundingText(n, 0)
        if (!sensitive) { undo.deletingAt(before); undo.recordDelete(deleted, true); undo.deletedTo(before.dropLast(n)); undoHint = true }
        afterEdit()
    }

    private fun handleEnter(ic: InputConnection, learn: Boolean = true) {
        rememberDraft() // Enter may send it
        clearTransient()
        typedWord = ""; resetTaps()
        if (learn) learnBeforeCursor(ic)
        lastAutoSpace = false
        val info = editorInfo()
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val noAction = (info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        if (!noAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
            if (action == EditorInfo.IME_ACTION_SEND) feel.sent()
        } else {
            val multi = (info?.inputType ?: 0) and android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
            // A real Enter key (like Gboard): editors add a new line, and apps such as WhatsApp with
            // "Enter is send" can react to it. Fall back to a newline only if there is no editor info.
            if (info == null) ic.commitText("\n", 1) else sendKey(KeyEvent.KEYCODE_ENTER)
        }
        afterEdit()
    }

    override fun onCursorDrag(steps: Int) = safe("cursor") { onCursorDragImpl(steps) }

    private fun onCursorDragImpl(steps: Int) {
        if (onStrip()) return
        endVoice()
        val code = if (steps > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        repeat(minOf(kotlin.math.abs(steps), 20)) { sendKey(code) }
        clearTransient()
    }

    // ---------------- glide ----------------

    /** What the words before the cursor say about the next one (nothing in sensitive fields). */
    private fun glideContext(): WordContext? {
        if (sensitive || search != Search.NONE) return null
        val before = ic()?.getTextBeforeCursor(64, 0) ?: return null
        // The glided word starts after the word before the cursor (a space is added), so that one is the previous word.
        val (prev2, prev) = TextTools.previousWords(if (before.isNotEmpty() && before.last().isLetter()) "$before " else before)
        return suggester.context(lang, prev2, prev)
    }

    override fun onGlideCancel() { glidePreview = null; glideSession++; refreshStrip() }

    override fun onGlideProgress(points: List<PointF>) {
        if (page != Page.ALPHA || search != Search.NONE || glidePreviewBusy) return
        glidePreviewBusy = true
        val centers = kb.keyCenters(); val kw = kb.keyWidthPx(); val lex = suggester.lexicon(lang)
        val ud = if (sensitive) null else userDict
        val session = glideSession
        val context = glideContext()
        Thread {
            val w = try { GlideDecoder(centers, kw).decode(points, lex, ud, 1, context).firstOrNull() } catch (e: Exception) { null }
            main.post {
                glidePreviewBusy = false
                if (session != glideSession || w == null) return@post
                glidePreview = casedGlide(w, kb.shiftState)
                refreshStrip()
            }
        }.start()
    }

    override fun onGlide(points: List<PointF>) {
        glideSession++
        if (page != Page.ALPHA || (search != Search.NONE && search != Search.TRANSLATE && !onStrip())) return
        val into = search
        endVoice()
        val centers = kb.keyCenters()
        val kw = kb.keyWidthPx()
        val lex = suggester.lexicon(lang)
        val ud = if (sensitive) null else userDict
        val shift = kb.shiftState
        val myEpoch = epoch
        val context = glideContext()
        Thread {
            val words = try { GlideDecoder(centers, kw).decode(points, lex, ud, 5, context) } catch (e: Exception) { CrashLog.record(this, e, "glide"); emptyList() }
            main.post { safe("glide") {
                glidePreview = null
                if (myEpoch != epoch || words.isEmpty() || onStrip() != (into == Search.PROMPT || into == Search.AI_ASK)) { refreshStrip(); return@post }
                val ic = ic() ?: return@post
                var w = words[0]
                w = casedGlide(w, shift)
                if (search == Search.TRANSLATE) {
                    if (transBuf.isNotEmpty() && !transBuf.last().isWhitespace()) transBuf.append(' ')
                    transBuf.append(w).append(' '); onTransChanged(); return@post
                }
                if (onStrip()) {
                    if (searchBuf.isNotEmpty() && !searchBuf.last().isWhitespace()) searchBuf.append(' ')
                    searchBuf.append(w); if (kb.shiftState == 1) kb.shiftState = 0
                    refreshStrip(); return@post
                }
                commitGlideWord(ic, w, null)
                stats.glide(); stats.saved(w.length - 1)
                glideAlternatives = words.drop(1)
                if (kb.shiftState == 1) kb.shiftState = 0
            } }
        }.start()
    }

    /** Caps lock -> WHOLE WORD, one-shot shift -> First letter (English only). */
    private fun casedGlide(w: String, shift: Int): String = when {
        lang != "en" || shift == 0 -> w
        shift == 2 -> w.uppercase()
        else -> w.replaceFirstChar { it.uppercase() }
    }

    private fun commitGlideWord(ic: InputConnection, w: String, replacing: String?) {
        ic.beginBatchEdit()
        if (replacing != null) ic.deleteSurroundingText(replacing.length, 0)
        else {
            // A space only after a word or sentence punctuation - never after @ . / in addresses, or an opening quote.
            val b = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
            val joinsField = fieldKind == FieldKind.EMAIL || fieldKind == FieldKind.URL
            if (!joinsField && b.isNotEmpty() && (b[0].isLetterOrDigit() || b[0] in ".,!?:;)")) ic.commitText(" ", 1)
        }
        ic.commitText(w, 1)
        ic.endBatchEdit()
        glideWord = w
        typedWord = w; resetTaps()
        lastAutoSpace = false
        afterEdit()
    }

    // ---------------- suggestions & strip ----------------

    private val refreshRunnable = Runnable {
        refreshStrip()
        main.removeCallbacks(draftRunnable)
        if (remembersSent()) main.postDelayed(draftRunnable, DRAFT_PAUSE_MS)
    }

    // ---- what the user wrote in this chat, for "ask AI": only in memory, only while the field is open, only if the AI is on ----
    private val sent = ArrayDeque<String>()
    private var sentIn = ""
    private var draft = ""
    private var deletedAt = -10_000L // long ago
    private val draftRunnable = Runnable { safe("draft") { rememberDraft() } }
    private fun remembersSent() = !sensitive && !prefs.incognito && ai.isReady()

    /** Reads the message in a pause of the typing, so that it is known once the app sends it and empties the field. */
    private fun rememberDraft() {
        if (!remembersSent()) { draft = ""; sent.clear(); return }
        val now = readField()?.let { it.before + it.selected + it.after } ?: return
        if (now.isEmpty()) noticeSent() else draft = now
    }

    /** The field is empty and the user did not delete the text: it was sent. */
    private fun noticeSent() {
        if (draft.isBlank()) return
        val ic = ic() ?: return
        if (ic.getTextBeforeCursor(1, 0)?.isEmpty() != true || !ic.getTextAfterCursor(1, 0).isNullOrEmpty()) return
        val t = draft.trim(); draft = ""
        if (!remembersSent() || SystemClock.uptimeMillis() - deletedAt < 600) return
        sent.addLast(t.take(1500))
        while (sent.size > MAX_SENT || sent.sumOf { it.length } > MAX_FIELD) sent.removeFirst()
    }
    /** The cursor went from [was] to the start: if the field is now empty and nothing was deleted, a message was sent. */
    private fun cheer(was: Int) {
        if (feel.buddy == null || was <= 0 || sensitive || SystemClock.uptimeMillis() - deletedAt < 600) return
        if (ic()?.getTextAfterCursor(1, 0)?.isEmpty() == true) feel.sent()
    }
    private fun scheduleRefresh() { main.removeCallbacks(refreshRunnable); main.postDelayed(refreshRunnable, 15) }

    /** True while the current one-shot shift was switched on by auto-capitalization (not by the user). */
    private var autoShifted = false

    private fun updateAutoCap() {
        if (!::kb.isInitialized) return
        if (lang != "en" || page != Page.ALPHA || !prefs.autoCap || fieldKind != FieldKind.TEXT || kb.shiftState == 2) return
        val ic = ic() ?: return
        val info = editorInfo() ?: return
        val caps = info.inputType != 0 && ic.getCursorCapsMode(info.inputType) != 0
        if (caps && kb.shiftState == 0) { kb.shiftState = 1; autoShifted = true }
        else if (!caps && kb.shiftState == 1 && autoShifted) { kb.shiftState = 0; autoShifted = false }
    }

    fun refreshStrip(): Unit = safe("strip") { refreshStripImpl() }

    private fun refreshStripImpl() {
        if (root == null) return
        updateAutoCap()
        val items = ArrayList<BarItem>()
        val say = notice
        val left = leftoverItems()
        when {
            say != null -> {
                items += BarItem(say, style = BarStyle.CHIP, weight = 1f) { noticeOver.run() }
                items += BarItem(icon = "close", style = BarStyle.ICON) { noticeOver.run() }
            }
            search == Search.EMOJI -> {
                items += BarItem(icon = "close", style = BarStyle.ICON) { closeSearch() }
                items += BarItem(searchBuf.toString(), "search", BarStyle.FIELD, hint = "חיפוש אימוג'י…")
                val data = emojiData ?: EmojiData.load(this).also { emojiData = it }
                val q = searchBuf.toString().trim()
                // The single best emoji for a known word (לב -> ❤️) comes first.
                val results = (listOfNotNull(SmartChips.emojiFor(q)) + data.search(q)).distinct()
                if (q.isNotEmpty() && results.isEmpty()) items += BarItem("אין תוצאות")
                results.forEach { e -> items += BarItem(e, style = BarStyle.WORD) { commitEmoji(e) } }
            }
            search == Search.TRANSLATE -> {
                items += BarItem(icon = "close", style = BarStyle.ICON) { closeTranslate() }
                items += BarItem("ל" + TranslateLangs.hebrewName(prefs.translateTarget), style = BarStyle.CHIP_ACCENT) { showContent(Content.LANGS) }
                val st = transStatus
                val shown = when {
                    st != null -> "⚠ $st"
                    else -> transBuf.toString()
                }
                items += BarItem(shown, "translate", BarStyle.FIELD, weight = 1f, hint = "כתבו כאן - התרגום נכנס לשיחה", busy = transBusy) {
                    if (transStatus != null) { transStatus = null; requestTranslation() } // tap the error to try again
                }
            }
            search == Search.CLIP -> {
                items += BarItem(icon = "close", style = BarStyle.ICON) { searchBuf.setLength(0); closeSearch() }
                items += BarItem(searchBuf.toString(), "search", BarStyle.FIELD, hint = "חיפוש בהיסטוריה…")
                val found = clips.search(searchBuf.toString())
                if (searchBuf.isNotBlank()) items += if (found.isEmpty()) BarItem("אין תוצאות") else
                    BarItem(if (found.size == 1) "תוצאה אחת" else "${found.size} תוצאות", "clipboard", BarStyle.CHIP_ACCENT, say = "הצגת כל התוצאות") { closeSearch() }
                for (f in found.take(8)) {
                    val k = ClipKind.of(f.text)
                    items += BarItem(k.shown(f.text).replace('\n', ' ').let { if (it.length > 26) it.take(26) + "…" else it }, k.icon, BarStyle.CHIP) {
                        search = Search.NONE; searchBuf.setLength(0); pasteText(f.text)
                    }
                }
            }
            search == Search.PROMPT -> {
                val p = prompt
                items += BarItem(icon = "close", style = BarStyle.ICON) { endPrompt(null) }
                items += BarItem(searchBuf.toString(), p?.icon, BarStyle.FIELD, weight = 1f, hint = p?.hint ?: "")
                items += BarItem(p?.button ?: "אישור", "send", BarStyle.CHIP_ACCENT) { endPrompt(searchBuf.toString().trim()) }
            }
            search == Search.AI_ASK -> {
                items += BarItem(icon = "close", style = BarStyle.ICON) { closeSearch(); showContent(Content.TOOLS) }
                items += BarItem(searchBuf.toString(), "ask", BarStyle.FIELD, weight = 1f, hint = if (askSees) "שאלה · גם מה שכתבת יישלח" else "מה לשאול?")
                items += BarItem("שאל", "send", BarStyle.CHIP_ACCENT) { submitAsk() }
            }
            niqqudBar && contentMode == Content.KEYS -> {
                items += BarItem(icon = "close", style = BarStyle.ICON) { niqqudBar = false; refreshStrip() }
                items += BarItem("אוטומטי", "wand", BarStyle.CHIP_ACCENT) { autoNiqqud() }
                for ((mark, name) in NIQQUD) items += BarItem(niqqudSample(mark), style = BarStyle.WORD, say = name) { ic()?.commitText(mark, 1); afterEdit() }
            }
            voice?.listening == true -> {
                // The words themselves are written in the field, where they will stay.
                items += BarItem(if (voiceShown.isEmpty()) "דברו עכשיו…" else "נכתב בשדה…", style = BarStyle.WORD, weight = 1f)
                items += BarItem("מקשיב · עצירה", "mic", BarStyle.CHIP_DANGER, say = "המיקרופון מקשיב. לחיצה עוצרת") { voice?.finish(); refreshStrip() }
            }
            contentMode != Content.KEYS -> items += toolbarItems(active = contentMode)
            left != null -> items += left
            fontSendOn && !sensitive && theme.hasDecorativeFont -> {
                val ic = ic()
                val txt = ((ic?.getTextBeforeCursor(300, 0) ?: "").toString() + (ic?.getTextAfterCursor(300, 0) ?: "").toString()).trim()
                // Still compute suggestions: keeps autocorrect working and offers the best word.
                val best = suggestionItems().firstOrNull { it.style == BarStyle.BEST }
                items += BarItem(icon = "close", style = BarStyle.ICON) { fontSendOn = false; refreshStrip() }
                items += BarItem(if (txt.isEmpty()) "כתבו, וכאן תראו איך זה ייראה" else txt, style = BarStyle.CHIP, weight = 1f,
                    font = Themes.labelFont(this, theme)) { showContent(Content.TOOLS) }
                if (best != null) items += BarItem(best.label, style = BarStyle.WORD, action = best.action)
                items += BarItem("שלח", "send", BarStyle.CHIP_ACCENT) { sendAsImage(clearAfter = true) }
            }
            else -> {
                val s = suggestionItems()
                val t = tip
                val waits = leftoverItems() // the word is known only now
                if (waits != null) items += waits
                else if (undoHint && undo.canUndo() && !sensitive) {
                    items += toolsIcon()
                    items += BarItem("שחזר מה שנמחק", "undo", BarStyle.CHIP_ACCENT, weight = 1f) { undoHint = false; doUndo() }
                    items += BarItem(icon = "close", style = BarStyle.ICON) { undoHint = false; refreshStrip() }
                } else if (s.isEmpty() && t != null && !toolbarPinned) {
                    items += toolsIcon()
                    items += BarItem(t, style = BarStyle.CHIP, weight = 1f) { tip = null; refreshStrip() }
                    items += BarItem(icon = "close", style = BarStyle.ICON) { tip = null; refreshStrip() }
                } else if (s.isEmpty() && offer != null && !toolbarPinned) offer?.let { o ->
                    Discover.seen(prefs, o)
                    items += toolsIcon()
                    items += BarItem(o.text, o.icon, BarStyle.CHIP, weight = 1f) { offer = null; discover(o) }
                    items += BarItem(icon = "close", style = BarStyle.ICON) { offer = null; refreshStrip() }
                } else if (s.isEmpty() || (toolbarPinned && glidePreview == null)) items += toolbarItems(null) else items += s
            }
        }
        topBar.setItems(items)
        // The editing panel shows what the word or selection at the cursor already is (bold, a list...).
        if (contentMode == Content.EDIT) rebuildPanel()
    }

    private fun suggestionItems(): List<BarItem> {
        if (sensitive) return emptyList()
        val ic = ic() ?: return emptyList()
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return emptyList()
        typedWord = TextTools.wordBefore(before)
        // Inline calculator: "12*3=" -> "36" (works in any non-private field).
        Calc.answer(before)?.let { ans ->
            return listOf(toolsIcon(), BarItem("= $ans", style = BarStyle.BEST, weight = 1f) { insertPlain(ans) })
        }
        if (fieldKind == FieldKind.EMAIL) {
            val d = SmartChips.emailDomains(before)
            if (d.isNotEmpty()) return listOf(toolsIcon()) + d.map { dom -> BarItem("@$dom", style = BarStyle.CHIP) { completeDomain(dom, before) } }
        }
        if (!suggestionsOn()) return emptyList()
        if (page != Page.ALPHA) return if (strayRun(before)) strayOffer() else emptyList()
        val word = typedWord
        glidePreview?.let { return slots(it, null, null) {} }
        if (glideWord != null && word == glideWord && glideAlternatives.isNotEmpty()) {
            val alts = glideAlternatives
            return slots(alts.getOrNull(0), alts.getOrNull(1), alts.getOrNull(2)) { picked -> replaceGlide(picked) }
        }
        // (After 🌐 the letters before the cursor are still those of the other language.)
        if ((word.isEmpty() || strayTo == lang) && strayRun(before)) {
            lastSuggest = null; lastSuggestTyped = ""
            return strayOffer()
        }
        if (word.isEmpty()) {
            lastSuggest = null; lastSuggestTyped = ""
            if (before.endsWith(" ")) {
                val (prev2, prev) = TextTools.previousWords(before)
                val words = if (prev != NextWords.START) suggester.predict(prev, 3, lang, prev2) else emptyList()
                if (words.isNotEmpty()) return slots(words.getOrNull(0), words.getOrNull(1), words.getOrNull(2)) { picked -> pickSuggestion(picked, true) } + micIcon()
            }
            freshShot()?.let { s ->
                return listOf(toolsIcon(), BarItem("שלח את צילום המסך", "image", BarStyle.CHIP, weight = 1f) { sendShot(s) }) + micIcon()
            }
            recentClip()?.let { (stamp, clip) ->
                val shown = clip.replace('\n', ' ').let { if (it.length > 28) it.take(28) + "…" else it }
                return listOf(toolsIcon(), BarItem("הדבק: $shown", "clipboard", BarStyle.CHIP, weight = 1f) { usedClips += stamp; pasteText(clip) }) + micIcon()
            }
            return emptyList()
        }
        val (prev2, prev) = TextTools.previousWords(before.dropLast(word.length))
        val res = suggester.suggest(word, lang, 4, prev, traceFor(word), prev2)
        lastSuggest = res; lastSuggestTyped = word
        val auto = if (prefs.autocorrect && word != suppressAutocorrect && !TextTools.inAddress(before, word)) res.autocorrect else null
        strayRead(word, before, traceFor(word), res, typing = true)?.let { meant ->
            return listOf(toolsIcon(), BarItem("\"$word\"", style = BarStyle.WORD, weight = 0.7f) { strayWords.clear(); keepTyped(word) }, strayChip(word, meant))
        }
        val list = res.words.toMutableList()
        var typedSlot: String? = null
        val best: String?
        if (auto != null) { list.remove(auto); best = auto; typedSlot = "\"$word\"" } else best = list.removeFirstOrNull()
        val items = slots(best, typedSlot ?: list.getOrNull(0), if (typedSlot != null) list.getOrNull(0) else list.getOrNull(1)) { picked ->
            if (picked == "\"$word\"") keepTyped(word) else pickSuggestion(picked, false)
        }.toMutableList()
        SmartChips.emojiFor(word)?.let { e -> if (items.isNotEmpty()) items += BarItem(e, style = BarStyle.WORD) { addEmojiAfterWord(e) } }
        return items
    }

    // ---- the wrong language (see [WrongLang]) ----
    private val wrongLang by lazy { WrongLang(suggester) }
    /** What was written in the wrong language right before the cursor, piece by piece: as it stands, and as it was meant. */
    private val strayWords = ArrayList<Pair<String, String>>()
    private var strayTo = "he"
    /** The last word that was looked at (typed, meant): the page of signs has no letters to read it from again. */
    private var strayLast: Pair<String, String?> = "" to null

    /** True while [before] still ends with [strayWords]; otherwise they are forgotten. */
    private fun strayRun(before: String): Boolean {
        if (strayWords.isEmpty()) return false
        val run = strayWords.joinToString("") { it.first }
        if (!before.endsWith(run.takeLast(24))) strayWords.clear() // (only the end of the text is read; the chip checks all of it)
        return strayWords.isNotEmpty()
    }

    /** What the word right before the cursor was meant to be in the other language, or null. [before] ends with it. */
    private fun strayRead(word: String, before: String, trace: TouchTrace?, here: Suggestions?, typing: Boolean, sure: Boolean = false): String? {
        if (!prefs.wrongLang || !suggestionsOn() || fontSendOn || search != Search.NONE || word == suppressAutocorrect || TextTools.inAddress(before, word)) return null
        if (page != Page.ALPHA) return strayLast.second?.takeIf { strayLast.first == word }
        val to = if (lang == "en") "he" else "en"
        val run = strayRun(before.dropLast(word.length)) && strayTo == to
        val meant = if (trace == null) null else {
            val a = aim()
            val at = if (a == null) trace.points else trace.points.map { p -> p?.let { GlideDecoder.Pt(it.x - a.allX, it.y - a.allY) } }
            wrongLang.read(word, lang, at, { kb.lettersOf(Layouts.forLang(to, prefs.numberRow, fieldKind, prefs.deleteTop)) }, here, typing, run || sure)
        }
        return (if (meant != null && to == "en" && prefs.autoCap && before.dropLast(word.length).trimEnd().let { it.isEmpty() || !run && it.last() in ".!?" }) meant.replaceFirstChar { it.uppercase() } else meant).also { strayLast = word to it }
    }

    /** The word is finished. True = it was in the wrong language: it is left as it is (not corrected, not learned) and offered. */
    private fun strayWord(word: String, before: String, trace: TouchTrace?, here: Suggestions?, end: String = " "): Boolean {
        // After 🌐: the word is on offer already, and only its end is new.
        if (strayTo == lang && strayRun(before)) { strayWords += end to end; return true }
        val meant = strayRead(word, before, trace, here, typing = false)
        if (meant == null) { strayWords.clear(); return false }
        strayRun(before.dropLast(word.length))
        strayTo = if (lang == "en") "he" else "en"
        strayWords += word + end to meant + end
        return true
    }

    /** A sign, a digit or an emoji behind the word, or behind what is on offer already. */
    private fun strayMark(ic: InputConnection, mark: String): Boolean {
        val ends = mark.length == 1 && mark[0] in ".,?!:;"
        if (strayWords.isEmpty() && !(ends && prefs.wrongLang && suggestionsOn())) return false
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return false
        val word = TextTools.wordBefore(before)
        if (word.isEmpty() && strayRun(before)) {
            strayWords += mark to mark; typedWord = ""; resetTaps()
            ic.commitText(mark, 1); afterEdit(); return true
        }
        if (word.isEmpty() || !ends || word in suggester.shortcuts || insideWord(ic, word)) return false
        if (!strayWord(word, before, traceFor(word), if (lastSuggestTyped == word) lastSuggest else suggester.suggest(word, lang, 4), mark)) return false
        typedWord = ""; resetTaps(); lastAutoSpace = false
        ic.commitText(mark, 1); afterEdit()
        return true
    }

    /** 🌐 in the middle of a word that says nothing: probably noticed just now. */
    private fun strayBeforeSwitch() {
        val word = typedWord
        if (word.length < 2 || suggester.isKnown(word, lang)) return
        val before = ic()?.getTextBeforeCursor(64, 0)?.toString() ?: return
        if (!before.endsWith(word)) return
        val meant = strayRead(word, before, traceFor(word), if (lastSuggestTyped == word) lastSuggest else null, typing = false, sure = true) ?: return
        strayTo = if (lang == "en") "he" else "en"
        strayWords += word to meant
    }

    private fun strayOffer() = listOf(toolsIcon(), strayChip(null, null), BarItem(icon = "close", style = BarStyle.ICON) { strayWords.clear(); refreshStrip() })

    /** "שלום מה": puts it in place of what was written, and goes on in that language. [word] = the one being typed. */
    private fun strayChip(word: String?, meant: String?): BarItem {
        val old = strayWords.joinToString("") { it.first } + (word ?: ""); val new = strayWords.joinToString("") { it.second } + (meant ?: "")
        val to = if (word == null) strayTo else if (lang == "en") "he" else "en"
        val shown = new.trim().let { if (it.length > 26) "…" + it.takeLast(25).trimStart() else it }
        return BarItem(shown, "lang", BarStyle.CHIP_ACCENT, weight = 1.5f, say = (if (to == "he") "להחליף לעברית: " else "להחליף לאנגלית: ") + new.trim()) {
            val ic = ic()
            if (ic != null && ic.getTextBeforeCursor(old.length, 0)?.toString() == old) {
                ic.beginBatchEdit(); ic.deleteSurroundingText(old.length, 0); ic.commitText(new, 1); ic.endBatchEdit()
                undo.recordReplace(old, new)
                clearTransient(); typedWord = ""; resetTaps(); lastAutoSpace = false
            }
            strayWords.clear()
            if (lang != to) toLang(to)
            afterEdit()
        }
    }

    /** Shows the toolbar (emoji, clipboard, mic, tools...) instead of suggestions. */
    private fun toolsIcon() = BarItem(icon = "grid", style = BarStyle.ICON) { toolbarPinned = true; refreshStrip() }

    /** The microphone at the other end of the strip. Not while a word is being typed: then the words need the room. */
    private fun micIcon(): List<BarItem> = if (prefs.micStrip) listOf(BarItem(icon = "mic", style = BarStyle.ICON) { onMicTap() }) else emptyList()

    private fun insertPlain(t: String) { ic()?.commitText(t, 1); afterEdit() }

    private fun completeDomain(dom: String, before: String) {
        val typed = before.substring(before.lastIndexOf('@') + 1)
        ic()?.commitText(dom.substring(typed.length.coerceAtMost(dom.length)), 1)
        afterEdit()
    }

    private fun addEmojiAfterWord(e: String) {
        val ic = ic() ?: return
        ic.commitText(" $e", 1)
        if (!prefs.incognito) emojiPanel?.addRecent(e)
        lastAutoSpace = false
        afterEdit()
    }

    // ---- recently copied text chip ----
    private var lastClipStamp = Long.MIN_VALUE
    private var lastClipText: String? = null
    private val usedClips = HashSet<Long>()

    /** Text copied in the last 90 seconds (stamp, text), for a one-tap paste chip. Never in private fields. */
    // ---------------- pictures: screenshots and copied images ----------------

    /** Where recent screenshots come from (the gallery; a fake in tests). */
    internal lateinit var shots: ShotSource
    /** Tests: run picture loading inline instead of on a background thread. */
    internal var ioInline = false
    private fun runIo(block: () -> Unit) { if (ioInline) block() else Thread { try { block() } catch (_: Throwable) { } }.apply { name = "pictures" }.start() }

    /** The newest screenshot, refreshed when the keyboard opens and when a picture is added (opt-in only). */
    private var latestShot: Shot? = null
    /** Those of the last days, for the clipboard panel (asking the gallery is too slow for the main thread). */
    private var panelShots: List<Shot> = emptyList()
    private val usedShots = HashSet<Uri>()
    private val thumbs = HashMap<Uri, android.graphics.Bitmap>()
    private val thumbsLoading = HashSet<Uri>()
    private val thumbsFailed = HashSet<Uri>()
    private var shotObserver: android.database.ContentObserver? = null

    private fun picturesOn() = prefs.clipScreenshots && !sensitive && !prefs.incognito

    private fun refreshLatestShot() {
        if (!picturesOn() || !shots.allowed()) { latestShot = null; panelShots = emptyList(); return }
        val src = shots
        runIo {
            val all = src.recent(SHOTS_PANEL_MS, 6)
            val s = all.firstOrNull()?.takeIf { System.currentTimeMillis() - it.takenMs < FRESH_SHOT_MS }
            val done = {
                val news = all.map { it.uri } != panelShots.map { it.uri }
                panelShots = all
                if (s?.uri != latestShot?.uri) { latestShot = s; refreshStrip() }
                if (news && (contentMode == Content.CLIP || contentMode == Content.FEATURE)) rebuildPanel()
            }
            if (ioInline) done() else main.post(done)
        }
    }

    /** While the keyboard is up, a new screenshot shows up in the strip right away. */
    private fun watchShots(on: Boolean) {
        val o = shotObserver
        if (!on || !picturesOn() || !shots.allowed()) {
            if (o != null) { try { contentResolver.unregisterContentObserver(o) } catch (_: Exception) { }; shotObserver = null }
            return
        }
        if (o != null) return
        val obs = object : android.database.ContentObserver(main) { override fun onChange(selfChange: Boolean) { refreshLatestShot() } }
        try { contentResolver.registerContentObserver(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, obs); shotObserver = obs } catch (_: Exception) { }
    }

    /** A screenshot from the last two minutes the user has not pasted yet. */
    private fun freshShot(): Shot? = latestShot?.takeIf {
        picturesOn() && it.uri !in usedShots && kotlin.math.abs(System.currentTimeMillis() - it.takenMs) < FRESH_SHOT_MS
    }

    private fun thumbFor(s: Shot): android.graphics.Bitmap? {
        thumbs[s.uri]?.let { return it }
        if (s.uri in thumbsFailed || !thumbsLoading.add(s.uri)) return null
        val src = shots; val px = (96 * resources.displayMetrics.density).toInt()
        runIo {
            val b = src.thumbnail(s, px)
            main.post {
                thumbsLoading.remove(s.uri)
                if (b == null) thumbsFailed += s.uri else { if (thumbs.size >= 12) thumbs.clear(); thumbs[s.uri] = b }
                if (contentMode == Content.CLIP || contentMode == Content.FEATURE) rebuildPanel()
            }
        }
        return null
    }

    /** Pastes a picture: copied into the keyboard's own folder, then inserted (or shared to this app). */
    private fun sendShot(s: Shot) {
        if (sensitive) return
        val src = shots
        runIo {
            val f = Screenshots.copyForSending(this, src, s)
            main.post {
                if (f == null) { toast("לא הצלחתי לקרוא את התמונה"); return@post }
                usedShots += s.uri
                if (commitImage(f, ImageProvider.mimeOf(f.name), "תמונה")) { showContent(Content.KEYS); afterEdit() }
                else shareImage(f, ImageProvider.mimeOf(f.name))
            }
        }
    }

    /** The image on the clipboard (someone copied a picture), if any. */
    private fun clipboardImage(): Shot? {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        return try {
            val desc = cm.primaryClipDescription ?: return null
            val uri = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri ?: return null
            val declared = (0 until desc.mimeTypeCount).map { desc.getMimeType(it) }.firstOrNull { it.startsWith("image/") } ?: return null
            val mime = if (Screenshots.extFor(declared) != null) declared else contentResolver.getType(uri) ?: return null
            if (Screenshots.extFor(mime) == null) null else Shot(uri, desc.timestamp, mime)
        } catch (_: Exception) { null }
    }

    private fun recentClip(): Pair<Long, String>? {
        if (sensitive) return null
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val desc = try { cm.primaryClipDescription } catch (_: Exception) { null } ?: return null
        val ts = desc.timestamp
        if (ts in usedClips) return null
        val fresh = kotlin.math.abs(SystemClock.elapsedRealtime() - ts) < 90_000 || kotlin.math.abs(System.currentTimeMillis() - ts) < 90_000
        if (!fresh) return null
        if (secret(desc)) return null
        if (ts != lastClipStamp) {
            lastClipStamp = ts
            // Text only: a copied picture is offered as a picture, never as its content:// address.
            lastClipText = try { cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.takeIf { it.uri == null || it.text != null }?.coerceToText(this)?.toString() } catch (_: Exception) { null }
        }
        val t = lastClipText ?: return null
        return if (t.isBlank() || t.length > 5000 || Secrets.inText(t)) null else ts to t
    }

    /** The copying app (a password manager) marked it as a secret: never shown, saved or sent; only pasted by a tap. */
    private fun secret(d: ClipDescription?) = try { d?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true } catch (_: Exception) { false }

    /** Samsung-style three slots: best in the middle. For Hebrew the second choice sits on the right. */
    private fun slots(best: String?, second: String?, third: String?, pick: (String) -> Unit): List<BarItem> {
        if (best == null) return emptyList()
        val left = if (lang == "he") third else second
        val right = if (lang == "he") second else third
        val l = ArrayList<BarItem>()
        l += toolsIcon()
        l += BarItem(left ?: "", style = BarStyle.WORD, weight = 1f, onLong = left?.let { w -> { forgetWord(w) } }) { left?.let(pick) }
        l += BarItem(best, style = BarStyle.BEST, weight = 1.2f, onLong = { forgetWord(best) }) { pick(best) }
        l += BarItem(right ?: "", style = BarStyle.WORD, weight = 1f, onLong = right?.let { w -> { forgetWord(w) } }) { right?.let(pick) }
        return l
    }

    private fun forgetWord(w: String) {
        val stored = userDict.canonical(w) ?: return
        userDict.forget(stored); toast("\"$stored\" נמחקה מהמילים שנלמדו"); refreshStrip()
    }

    private fun keepTyped(word: String) {
        val ic = ic() ?: return
        suppressAutocorrect = word
        if (learning()) learn(word, null, keep = true)
        ic.commitText(" ", 1)
        lastAutoSpace = true
        afterEdit()
    }

    private fun pickSuggestion(w: String, prediction: Boolean) {
        val ic = ic() ?: return
        // No answer from the app: the letters already typed can't be replaced, and the word would come out twice.
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: if (prediction) "" else return
        val typed = if (prediction) "" else TextTools.wordBefore(before)
        ic.beginBatchEdit()
        if (typed.isNotEmpty()) ic.deleteSurroundingText(typed.length, 0)
        ic.commitText("$w ", 1)
        ic.endBatchEdit()
        typedWord = ""; resetTaps()
        if (learning()) learn(w, TextTools.previousWord(before.dropLast(typed.length)))
        stats.word(); stats.saved(w.length + 1 - typed.length)
        clearTransient()
        lastAutoSpace = true
        if (kb.shiftState == 1) kb.shiftState = 0
        afterEdit()
    }

    private fun replaceGlide(w: String) {
        val ic = ic() ?: return
        val old = glideWord ?: return
        val alts = (listOf(old) + glideAlternatives).filter { it != w }
        commitGlideWord(ic, w, old)
        glideAlternatives = alts
    }

    /** The button [id] of the [Toolbar]; null when there is nothing for it to do here. */
    private fun tool(id: String, active: Content?): BarItem? {
        fun on(c: Content) = if (active == c) "on" else ""
        fun open(c: Content) = BarItem(on(c), id, BarStyle.ICON) { toggleContent(c) }
        return when (id) {
            "emoji" -> BarItem(on(Content.EMOJI), id, BarStyle.ICON) { if (active == Content.EMOJI) showContent(Content.KEYS) else openEmoji() }
            "clipboard" -> open(Content.CLIP)
            "mic" -> BarItem("", id, BarStyle.ICON) { onMicTap() }
            "ai" -> open(Content.TOOLS)
            "translate" -> if (ai.isReady() && !sensitive) BarItem(if (search == Search.TRANSLATE) "on" else "", id, BarStyle.ICON) { toggleTranslate() } else null
            "cursor" -> open(Content.EDIT)
            "undo" -> BarItem(if (undo.canUndo() && !sensitive) "" else "off", id, BarStyle.ICON) { doUndo() }
            "palette" -> open(Content.THEMES)
            "settings" -> BarItem("", id, BarStyle.ICON) { openSettings(null) }
            else -> null
        }
    }

    /** The toolbar reads from the right, in the user's order. "Hide" stays at the far left, where the button that opened the row was. */
    private fun toolbarItems(active: Content?): List<BarItem> {
        val l = ArrayList<BarItem>()
        for (id in Toolbar.shown(prefs.toolbar)) tool(id, active)?.let { l += it }
        l += if (active != null) BarItem("", "keyboard", BarStyle.ICON) { showContent(Content.KEYS) }
        else if (toolbarPinned) BarItem("", "hide", BarStyle.ICON, say = "חזרה להצעות") { toolbarPinned = false; refreshStrip() }
        else BarItem("", "hide", BarStyle.ICON, say = "הסתרת המקלדת") { requestHideSelf(0) }
        return l.asReversed().toList()
    }

    // ---------------- content panels ----------------

    private fun toggleContent(c: Content) = showContent(if (contentMode == c) Content.KEYS else c)

    private fun showContent(c: Content) {
        if (root == null) return
        if (c != Content.KEYS) endVoice()
        val changed = contentMode != c
        contentMode = c
        if (c != Content.CLIP) clipFilter = ""
        if (c != Content.EDIT) selecting = false
        val h = kb.desiredHeight()
        // Keys that are already there stay: taking them out would drop a key that is being pressed and redraw everything.
        val there = c == Content.KEYS && content.childCount == 1 && content.getChildAt(0) === kb
        // (the themes change the keys anyway, and a feature may need the memory)
        if (c != Content.KEYS) kb.backSoon = c != Content.THEMES && c != Content.FEATURE
        if (!there) content.removeAllViews()
        kb.animate().cancel(); kb.alpha = 1f
        when (c) {
            Content.KEYS -> {
                if (!there) content.addView(kb)
                // Only the look fades in: the keys take touches from the first moment.
                if (changed && Draw.animates(kb, prefs.animations)) { kb.alpha = 0.4f; kb.animate().alpha(1f).setDuration(90).withLayer().start() }
            }
            Content.EMOJI -> {
                val ep = emojiPanel ?: run {
                    val d = emojiData ?: EmojiData.load(this).also { emojiData = it }
                    EmojiPanel(this, d, prefs).also { it.listener = this; it.big = prefs.bigStrip; it.isHapticFeedbackEnabled = prefs.vibrate; emojiPanel = it }
                }
                ep.theme = theme; ep.panelHeight = h
                ep.bgImage = kb.bgImage; ep.bgOffsetY = topBar.barHeight()
                ep.open(EmojiPanel.Tab.EMOJI)
                content.addView(ep)
                if (changed) ep.enter()
            }
            else -> {
                panel.theme = theme; panel.panelHeight = h
                if (c == Content.CLIP && changed) refreshLatestShot()
                panel.setContent(buildPanel(c))
                content.addView(panel)
                // From a plain look one comes to see what there is, so the list starts at its top.
                if (c == Content.THEMES && theme.art != null) panel.reveal { it is PanelEl.ThemeCard && it.selected }
                if (changed) panel.enter()
            }
        }
        refreshStrip()
    }

    private fun rebuildPanel() { if (contentMode == Content.FEATURE && !viewStarted) return // nobody is looking; the keyboard comes back with the keys
        if (contentMode != Content.KEYS && contentMode != Content.EMOJI) panel.setContent(buildPanel(contentMode), keepScroll = true) }

    private fun buildPanel(c: Content): List<PanelEl> = when (c) {
        Content.CLIP -> clipPanel()
        Content.TOOLS -> toolsPanel()
        Content.THEMES -> themePanel()
        Content.EDIT -> editPanel()
        Content.FEATURE -> feature?.takeIf { !sensitive }?.panel() ?: emptyList()
        Content.LANGS -> ArrayList<PanelEl>().apply {
            add(PanelEl.Title("לתרגם ל…", "translate"))
            for ((code, names) in TranslateLangs.ALL) add(PanelEl.Btn(names.first, style = if (code == prefs.translateTarget) BarStyle.CHIP_ACCENT else BarStyle.CHIP, look = PanelEl.Look.CELL) {
                prefs.translateTarget = code
                dropTranslationAnswers() // translate the box again into the new language
                showContent(Content.KEYS)
                onTransChanged()
            })
        }
        Content.DISCLOSURE -> listOf(
            PanelEl.Title(disclosureTitle, "private"), PanelEl.Body(disclosureText, boxed = true),
            PanelEl.Btn("הבנתי, הפעל", "done", BarStyle.CHIP_ACCENT, footer = true) { val a = pendingDisclosure; pendingDisclosure = null; showContent(Content.KEYS); a?.invoke() },
            PanelEl.Btn("ביטול", footer = true) { pendingDisclosure = null; showContent(Content.KEYS) },
        )
        else -> emptyList()
    }

    /** Words the clipboard panel is filtered by ("" = show everything). */
    private var clipFilter = ""

    private fun ago(ms: Long) = Screenshots.ago(ms)

    private fun clipPanel(): List<PanelEl> {
        val l = ArrayList<PanelEl>()
        if (sensitive) { l += PanelEl.Title("היסטוריית הדבקה", "clipboard"); l += PanelEl.Body("לא זמין בשדה הזה (סיסמה או שדה פרטי).", boxed = true); return l }
        val all = if (prefs.clipboardHistory) clips.all() else emptyList()
        if (clipFilter.isNotEmpty()) {
            val found = clips.search(clipFilter)
            l += PanelEl.Title("חיפוש: $clipFilter", "search", btn = PanelEl.Btn("הצג הכל", "close", look = PanelEl.Look.LINK) { clipFilter = ""; rebuildPanel() })
            if (found.isEmpty()) l += PanelEl.Empty("לא נמצא", "אין בהיסטוריה טקסט עם \"$clipFilter\".", "search")
            for (c in found) l += clipCard(c)
            return l
        }
        l += PanelEl.Title("היסטוריית הדבקה", "clipboard",
            btn = if (all.size > SEARCH_CLIPS_FROM) PanelEl.Btn("חיפוש", "search", look = PanelEl.Look.LINK) { openClipSearch() } else null)
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clipImage = clipboardImage()
        val marked = try { secret(cm.primaryClipDescription) } catch (_: Exception) { false }
        val current = if (clipImage != null) null else
            try { cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.takeIf { it.uri == null || it.text != null }?.coerceToText(this)?.toString() } catch (_: Exception) { null }
        val secret = marked || current != null && Secrets.inText(current)
        // Pictures: a copied image, and recent screenshots (only when turned on).
        val pics = ArrayList<Shot>()
        clipImage?.let { pics += it }
        if (prefs.clipScreenshots && !prefs.incognito) {
            if (shots.allowed()) panelShots.forEach { s -> if (pics.none { it.uri == s.uri }) pics += s }
            else {
                val bare = all.isEmpty() && clipImage == null && current.isNullOrBlank() && prefs.clipboardHistory
                if (!bare) l += PanelEl.Body("כדי להציג כאן צילומי מסך צריך לאשר למקלדת גישה לתמונות.", tone = PanelEl.Tone.NOTE)
                l += PanelEl.Btn("אשר גישה לתמונות", "image", BarStyle.CHIP_ACCENT, footer = bare) { openSettings("clip") }
            }
        }
        for (s in pics) l += PanelEl.Thumb(thumbFor(s), if (s === clipImage) "תמונה שהעתקת" else "צילום מסך", if (s === clipImage) "הועתקה" else ago(s.takenMs)) { sendShot(s) }
        val offerShots = !prefs.clipScreenshots
        fun shotsBtn(footer: Boolean) = PanelEl.Btn("הצג גם צילומי מסך", "image", footer = footer) { openSettings("clip") }
        if (!prefs.clipboardHistory) {
            if (!current.isNullOrBlank()) {
                l += if (secret) secretCard(current) else PanelEl.Clip(current, ClipKind.of(current), full = true) { pasteText(current) }
                l += PanelEl.Body("היסטוריית ההדבקה כבויה. כשהיא דולקת נשמרים כאן, במכשיר בלבד, עד 20 דברים שהעתקת (לא משדות סיסמה).", tone = PanelEl.Tone.NOTE)
            } else l += PanelEl.Empty("היסטוריית ההדבקה כבויה", "כשהיא דולקת נשמרים כאן, במכשיר בלבד, עד 20 דברים שהעתקת (לא משדות סיסמה).")
            l += PanelEl.Btn("הפעל היסטוריית הדבקה", "done", BarStyle.CHIP_ACCENT, footer = true) { prefs.clipboardHistory = true; updateClipWatcher(); current?.takeIf { !secret && !prefs.incognito }?.let { clips.add(it) }; rebuildPanel() }
            if (offerShots) l += shotsBtn(true)
            return l
        }
        val fresh = current?.takeIf { it.isNotBlank() && all.none { c -> c.text == it } }
        if (fresh != null) l += if (secret) secretCard(fresh) else PanelEl.Clip(fresh, ClipKind.of(fresh), note = "הועתק עכשיו",
            onPin = if (prefs.incognito) null else ({ clips.add(fresh); clips.togglePin(fresh); rebuildPanel() })) { pasteText(fresh) }
        for (clip in all) l += clipCard(clip)
        if (prefs.incognito) {
            val what = "העתקות חדשות לא נשמרות" + if (prefs.clipScreenshots) ", וצילומי מסך לא מוצגים." else "."
            l += if (all.isEmpty() && fresh == null && pics.isEmpty()) PanelEl.Empty("מצב פרטי דולק", what, "private") else PanelEl.Body("מצב פרטי דולק: $what", tone = PanelEl.Tone.NOTE)
        } else if (all.isEmpty() && fresh == null) {
            if (pics.isEmpty()) l += PanelEl.Empty("עוד לא העתקת כלום", "מה שתעתיק בכל אפליקציה יופיע כאן, ולחיצה אחת תדביק אותו.")
            else l += PanelEl.Body("טקסטים שתעתיק יופיעו כאן. לחיצה על תמונה מדביקה אותה.", tone = PanelEl.Tone.NOTE)
        }
        if (all.any { !it.pinned }) l += PanelEl.Btn("נקה הכל (מלבד נעוצים)", "trash") { all.filter { !it.pinned }.forEach { clips.remove(it.text) }; rebuildPanel() }
        if (offerShots) l += shotsBtn(false)
        return l
    }

    /** A copied password: can be pasted, but is not written on the screen or read aloud. */
    private fun secretCard(text: String) = PanelEl.Clip("••••••••", ClipKind.TEXT, note = "תוכן מוסתר", full = true) { pasteText(text) }

    private fun clipCard(c: ClipHistory.Clip) = PanelEl.Clip(c.text, ClipKind.of(c.text), c.pinned,
        onPin = { clips.togglePin(c.text); rebuildPanel() }, onDelete = { clips.remove(c.text); rebuildPanel() }) { pasteText(c.text) }

    /** Searching the history: typed on the keys, results in the strip; Enter shows them as cards. */
    private fun openClipSearch() {
        search = Search.CLIP; searchBuf.setLength(0)
        if (page != Page.ALPHA) page = Page.ALPHA
        showContent(Content.KEYS)
        kb.layout = buildLayout()
        refreshStrip()
    }

    private fun pasteText(t: String) {
        val ic = ic() ?: return
        if (sensitive) return
        ic.commitText(t, 1)
        showContent(Content.KEYS)
        afterEdit()
    }

    /** Selecting mode for the editing panel: arrows extend the selection. */
    private var selecting = false
    private var niqqudBar = false
    /** After a big deletion/replacement, offer a one-tap undo until the user types on. */
    private var undoHint = false
    /** A short tip shown in an empty strip during the first uses. */
    private var tip: String? = null
    /** Something new to look at, one tap away ([Discover]). */
    private var offer: Discover? = null
    private fun discover(o: Discover) = when (o) {
        Discover.WORLDS -> showContent(Content.THEMES)
        Discover.MAKE -> { showContent(Content.TOOLS); panel.reveal { it is PanelEl.Btn && it.label == "עריכת תמונה" } }
        Discover.APPS -> features.firstOrNull { it.id == "apps" }?.tiles()?.firstOrNull()?.action?.invoke() ?: Unit
    }

    /** The field's text around the cursor, with the absolute position of its first letter. Null if the app doesn't tell. */
    private class Caret(val s: Snapshot, val base: Int, val anchor: Int, val focus: Int) { val text = s.before + s.selected + s.after }

    private fun caret(ic: InputConnection): Caret? {
        if (sensitive) return null
        val et = try { ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) } catch (_: Exception) { null } ?: return null
        if (et.selectionStart < 0 || et.selectionEnd < 0) return null
        val s = readField() ?: return null
        val a = et.startOffset + et.selectionStart; val b = et.startOffset + et.selectionEnd
        val base = minOf(a, b) - s.before.length
        // The two answers must agree, or a jump would land in a wrong place.
        return if (base < 0 || kotlin.math.abs(a - b) != s.selected.length) null else Caret(s, base, a - base, b - base)
    }

    private fun arrow(code: Int, times: Int = 1) {
        val shift = if (selecting) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        repeat(times.coerceIn(1, 12)) { sendKey(code, shift) }
        clearTransient(); scheduleRefresh()
    }

    /** Jumps to the next word or the end of the line, to the side the button points to (in Hebrew, left is forward). */
    private fun jump(right: Boolean, line: Boolean) {
        val ic = ic() ?: return
        val shift = if (selecting) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        val c = caret(ic)
        if (c == null) {
            if (line) sendKey(if (right) KeyEvent.KEYCODE_MOVE_END else KeyEvent.KEYCODE_MOVE_HOME, shift)
            else sendKey(if (right != (lang == "he")) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or shift)
        } else {
            val forward = right != TextNav.rtl(c.text, c.focus)
            val to = c.base + if (line) TextNav.line(c.text, c.focus, forward) else TextNav.word(c.text, c.focus, forward)
            ic.setSelection(if (selecting) c.base + c.anchor else to, to)
        }
        clearTransient(); scheduleRefresh()
    }

    private fun selectWord() {
        val ic = ic() ?: return
        val c = caret(ic) ?: return
        val w = TextNav.wordAt(c.text, c.focus) ?: return
        ic.setSelection(c.base + w.first, c.base + w.last + 1)
        clearTransient(); scheduleRefresh()
    }

    /** Applies a formatting change around the cursor / selection and keeps the text selected as [e] says. */
    private fun applyFormat(e: TextFormat.Edit) {
        val ic = ic() ?: return
        if (sensitive) return
        val at = caret(ic)?.let { it.base + minOf(it.anchor, it.focus) }
        ic.beginBatchEdit()
        ic.finishComposingText()
        ic.deleteSurroundingText(e.delBefore, e.delAfter)
        if (at != null) { ic.commitText(e.new, 1); ic.setSelection(at - e.delBefore + e.selStart, at - e.delBefore + e.selEnd) }
        else {
            // The app doesn't report positions: writing it in two parts leaves the cursor in the right place.
            ic.commitText(e.new.substring(0, e.selEnd), 1)
            if (e.selEnd < e.new.length) ic.commitText(e.new.substring(e.selEnd), 0)
        }
        ic.endBatchEdit()
        undo.recordReplace(e.old, e.new)
        clearTransient(); typedWord = ""; resetTaps()
        afterEdit()
        rebuildPanel()
    }

    /** The editing pad: formatting on top, a trackpad and an arrow cross in the middle, the clipboard keys below. */
    private fun editPanel(): List<PanelEl> {
        val l = ArrayList<PanelEl>()
        val s = if (sensitive) null else readField()
        val key = PanelEl.Look.KEY; val quiet = BarStyle.ICON
        val top = 0.18f; val row = 0.205f; val low = top + 3 * row
        // Formatting (WhatsApp style). Right-to-left, like the text.
        val fw = 1f / (TextFormat.Mark.values().size + TextFormat.Line.values().size)
        var i = 0
        fun slot() = android.graphics.RectF(1f - (i + 1) * fw, 0f, 1f - i * fw, top).also { i++ }
        for (m in TextFormat.Mark.values()) l += PanelEl.Btn(m.label, m.icon, quiet, look = key, cell = slot(), iconOnly = true, enabled = s != null,
            on = s != null && TextFormat.isOn(s.before, s.selected, s.after, m)) { readField()?.let { applyFormat(TextFormat.wrap(it.before, it.selected, it.after, m)) } }
        for (k in TextFormat.Line.values()) l += PanelEl.Btn(k.label, k.icon, quiet, look = key, cell = slot(), iconOnly = true, enabled = s != null,
            on = s != null && TextFormat.isLineOn(s.before, s.selected, s.after, k)) { readField()?.let { applyFormat(TextFormat.line(it.before, it.selected, it.after, k)) } }
        // The cross. Arrows are physical: left is left.
        val x0 = 0.43f; val cw = (1f - x0) / 3
        fun at(c: Int, r: Int) = android.graphics.RectF(x0 + c * cw, top + r * row, x0 + (c + 1) * cw, top + (r + 1) * row)
        fun k(label: String, icon: String, c: Int, r: Int, rep: Boolean = true, act: () -> Unit) { l += PanelEl.Btn(label, icon, look = key, cell = at(c, r), repeat = rep, iconOnly = true, action = act) }
        k("מילה שמאלה", "wordleft", 0, 0) { jump(right = false, line = false) }
        k("למעלה", "up", 1, 0) { arrow(KeyEvent.KEYCODE_DPAD_UP) }
        k("מילה ימינה", "wordright", 2, 0) { jump(right = true, line = false) }
        k("שמאלה", "left", 0, 1) { arrow(KeyEvent.KEYCODE_DPAD_LEFT) }
        l += PanelEl.Btn("סימון", "select", look = key, cell = at(1, 1), on = selecting) { selecting = !selecting; rebuildPanel() }
        k("ימינה", "right", 2, 1) { arrow(KeyEvent.KEYCODE_DPAD_RIGHT) }
        k("לקצה השמאלי של השורה", "lineleft", 0, 2, rep = false) { jump(right = false, line = true) }
        k("למטה", "hide", 1, 2) { arrow(KeyEvent.KEYCODE_DPAD_DOWN) }
        k("לקצה הימני של השורה", "lineright", 2, 2, rep = false) { jump(right = true, line = true) }
        // The trackpad, and the two ends of the text under it.
        l += PanelEl.Pad(android.graphics.RectF(0f, top, x0, top + 2 * row), if (selecting) "גררו כדי לסמן" else "גררו כאן להזזת הסמן", onDouble = { selectWord() }) { dx, dy ->
            if (dx != 0) arrow(if (dx > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT, kotlin.math.abs(dx))
            if (dy != 0) arrow(if (dy > 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP, kotlin.math.abs(dy))
        }
        val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        fun edge(code: Int) { sendKey(code, ctrl or if (selecting) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0); clearTransient(); scheduleRefresh() }
        l += PanelEl.Btn("לסוף", "docbottom", look = key, cell = android.graphics.RectF(0f, top + 2 * row, x0 / 2, low)) { edge(KeyEvent.KEYCODE_MOVE_END) }
        l += PanelEl.Btn("להתחלה", "doctop", look = key, cell = android.graphics.RectF(x0 / 2, top + 2 * row, x0, low)) { edge(KeyEvent.KEYCODE_MOVE_HOME) }
        // Clipboard row, right to left.
        i = 0
        val none = s != null && s.selected.isEmpty()
        fun low(label: String, icon: String, dim: Boolean = false, rep: Boolean = false, act: () -> Unit) {
            l += PanelEl.Btn(label, icon, quiet, look = key, cell = android.graphics.RectF(1f - (i + 1) / 6f, low, 1f - i / 6f, 1f), dim = dim, repeat = rep, action = act); i++
        }
        low("סמן הכל", "selectall") { ic()?.performContextMenuAction(android.R.id.selectAll); selecting = false; scheduleRefresh(); rebuildPanel() }
        low("העתק", "copy", dim = none) { hintSelect(); ic()?.performContextMenuAction(android.R.id.copy) }
        low("גזור", "cut", dim = none) { hintSelect(); if (!sensitive) ic()?.getSelectedText(0)?.toString()?.takeIf { it.isNotEmpty() }?.let { undo.recordDelete(it, false) }; ic()?.performContextMenuAction(android.R.id.cut); deletedAt = SystemClock.uptimeMillis(); afterEdit() }
        low("הדבק", "paste") { ic()?.performContextMenuAction(android.R.id.paste); afterEdit() }
        low("מחק", "delete", rep = true) { ic()?.let { handleDelete(it) } }
        low("שחזר", "undo", dim = !undo.canUndo()) { doUndo() }
        return l
    }

    /** Copy and cut with nothing selected: says what is missing, instead of a button that seems broken. */
    private fun hintSelect() {
        if (!sensitive && readField()?.selected?.isEmpty() == true) toast("קודם מסמנים טקסט, למשל עם \"סמן הכל\"")
    }

    private val gallery by lazy { ThemeGallery(host) { showContent(Content.THEMES) } }
    private fun themePanel() = gallery.panel(features.firstNotNullOfOrNull { it as? ThemeMakerPanel })

    private fun aiIcon(a: AiAction) = when (a) {
        AiAction.IMPROVE -> "tune"; AiAction.FIX -> "fix"; AiAction.TO_EN -> "to_en"; AiAction.TO_HE -> "to_he"; AiAction.FORMAL -> "formal"; AiAction.CASUAL -> "casual"
        AiAction.SHORTEN -> "shorten"; AiAction.REPLY -> "reply"; AiAction.SUMMARIZE -> "summarize"; AiAction.CONTINUE -> "continue"; AiAction.ASK -> "ask"; AiAction.NIQQUD -> "niqqud"
    }

    /** All AI actions are shown, not only the common ones. */
    private var aiMore = false
    /** Tools that touch nothing in a private field. */
    private val SAFE_TOOLS = setOf("emoji", "cursor", "palette", "settings")

    private fun toolsPanel(): List<PanelEl> {
        val l = ArrayList<PanelEl>()
        if (sensitive) {
            l += PanelEl.Title("כלים", "private")
            l += PanelEl.Body("בשדה הזה (סיסמה או שדה פרטי) הכלים והבינה המלאכותית כבויים, כדי שכלום לא יישמר ולא יישלח.", boxed = true)
            for (id in Toolbar.hidden(prefs.toolbar)) if (id in SAFE_TOOLS) tool(id, null)?.let { t -> l += PanelEl.Btn(Toolbar.name(id), id, look = PanelEl.Look.TILE) { t.action?.invoke() } }
            return l
        }
        when (val st = if (aiHere == Place.Same.SURE) aiState else AiState.Idle) {
            is AiState.Loading -> {
                l += PanelEl.Title(st.action.label, aiIcon(st.action))
                l += PanelEl.Loading("חושב… (${ai.providerName()})")
                l += PanelEl.Body("התוצאה תוצג כאן קודם. הטקסט שלך לא משתנה עד שתאשר.", tone = PanelEl.Tone.NOTE)
                l += PanelEl.Btn("ביטול", "close", footer = true) { dropAi(); rebuildPanel() }
                return l
            }
            is AiState.Result -> {
                l += PanelEl.Title((st.by?.title ?: st.action.label) + " · תצוגה מקדימה", st.by?.icon ?: aiIcon(st.action))
                st.warning?.let { l += PanelEl.Body("⚠ $it", tone = PanelEl.Tone.WARN) }
                l += PanelEl.Body(st.text, boxed = true, tone = PanelEl.Tone.RESULT)
                st.note?.let { l += PanelEl.Body(it, tone = PanelEl.Tone.NOTE) }
                ai.creditOrNull()?.let { l += PanelEl.Body(it.line(), tone = PanelEl.Tone.NOTE) }
                if (st.changed) {
                    l.add(1, PanelEl.Body("⚠ הטקסט בשדה השתנה מאז הבקשה. מה לעשות עם התשובה?", tone = PanelEl.Tone.WARN))
                    if (st.snap.selected.isEmpty()) {
                        l += PanelEl.Btn("החלף הכל", "done", BarStyle.CHIP_ACCENT, footer = true) { applyAnyway(st, true) }
                        l += PanelEl.Btn("הוסף", "paste", footer = true) { applyAnyway(st, false) }
                    } else l += PanelEl.Btn("הוסף ליד הסמן", "done", BarStyle.CHIP_ACCENT, footer = true) { applyAnyway(st, false) }
                } else l += PanelEl.Btn(if (st.replaceField) "החל על הטקסט" else "הכנס", "done", BarStyle.CHIP_ACCENT, footer = true) { applyAiResult(st) }
                l += PanelEl.Btn("העתק", "copy", footer = true) { copyText(st.text); aiQuiet = true }
                l += PanelEl.Btn("נסה שוב", "retry", footer = true) { if (st.by != null) { aiState = AiState.Idle; st.by.again() } else runAi(st.action, st.asked) }
                l += PanelEl.Btn("סגור", "close", footer = true) { aiState = AiState.Idle; rebuildPanel() }
                return l
            }
            is AiState.Confirm -> {
                l += PanelEl.Title("להציע תשובה להודעה הזו?", aiIcon(AiAction.REPLY))
                l += PanelEl.Body(st.copied.trim().let { if (it.length > 500) it.take(500) + "…" else it }, boxed = true)
                l += PanelEl.Body("זה הטקסט האחרון שהעתקת. הוא יישלח אל ${ai.providerName()} רק אם תאשר.", tone = PanelEl.Tone.NOTE)
                l += PanelEl.Btn("כן, הצע תשובה", "done", BarStyle.CHIP_ACCENT, footer = true) { runAi(AiAction.REPLY, st.copied) }
                l += PanelEl.Btn("ביטול", "close", footer = true) { aiState = AiState.Idle; rebuildPanel() }
                return l
            }
            is AiState.Error -> {
                l += PanelEl.Title("בינה מלאכותית", "ai")
                l += PanelEl.Body(st.msg, boxed = true, tone = PanelEl.Tone.WARN)
                st.retry?.let { l += PanelEl.Btn("נסה שוב", "retry", BarStyle.CHIP_ACCENT, footer = true, action = it) }
                l += PanelEl.Btn("סגור", "close", footer = true) { aiState = AiState.Idle; rebuildPanel() }
                return l
            }
            AiState.Idle -> {}
        }
        fun tile(label: String, icon: String, accent: Boolean = false, on: Boolean? = null, act: () -> Unit) {
            l += PanelEl.Btn(label, icon, if (accent) BarStyle.CHIP_ACCENT else BarStyle.CHIP, look = PanelEl.Look.TILE, on = on, action = act)
        }
        // What is ready to use comes first; without a key the AI only offers its settings, below. A special script has its "send" on top.
        val aiFirst = ai.isReady() && !theme.hasDecorativeFont
        val (link, create) = features.filter { !it.onText }.flatMap { it.tiles() }.partition { it.look == PanelEl.Look.LINK }
        fun making() { if (create.isNotEmpty()) { l += PanelEl.Title("יצירה", "create", group = true, btn = link.firstOrNull()); l += create } }
        if (aiFirst) { aiTools(l); making() }
        l += PanelEl.Title("כלים", "grid")
        val field = readField()
        if (theme.hasDecorativeFont) {
            tile("שלח ב${theme.name}", "image", accent = true) { sendAsImage(clearAfter = true) }
            tile("פס ${theme.name}", "send", on = fontSendOn) { fontSendOn = !fontSendOn; showContent(Content.KEYS) }
        }
        tile("ניקוד", "niqqud") { niqqudBar = true; if (lang != "he" || page != Page.ALPHA) switchLang(); showContent(Content.KEYS) }
        val now = System.currentTimeMillis()
        val greg = java.text.SimpleDateFormat("d.M.yyyy", java.util.Locale.ROOT).format(java.util.Date(now))
        val heb = try { HebrewDate.of(now) } catch (_: Exception) { null }
        if (heb != null) tile(heb, "hcalendar") { insertPlain(heb); showContent(Content.KEYS) }
        tile(greg, "calendar") { insertPlain(greg); showContent(Content.KEYS) }
        tile("אותיות מיוחדות", "letters") { babelConvert() }
        if (field != null && Babel.isEncoded(field.before + field.selected + field.after)) tile("החזר לאותיות רגילות", "undo") { babelRevert() }
        tile("מצב פרטי", "private", on = prefs.incognito) {
            prefs.incognito = !prefs.incognito
            toast(if (prefs.incognito) "מצב פרטי: המקלדת לא לומדת ולא שומרת כלום" else "מצב פרטי כבוי")
            rebuildPanel()
        }
        tile("יד אחת", "onehand", on = prefs.oneHand != 0) {
            prefs.oneHand = if (prefs.oneHand == 0) 1 else 0
            showContent(Content.KEYS)
        }
        tile("שורת מספרים", "numrow", on = prefs.numberRow) { prefs.numberRow = !prefs.numberRow; applySettings(); showContent(Content.KEYS) }
        tile("רטט", "vibrate", on = prefs.vibrate) { prefs.vibrate = !prefs.vibrate; rebuildPanel() }
        for (id in Toolbar.hidden(prefs.toolbar)) if (id != "translate") tool(id, null)?.let { t ->
            tile(Toolbar.name(id), id) { if (id == "undo") showContent(Content.KEYS); t.action?.invoke() }
        }
        if (!aiFirst) { making(); aiTools(l) }
        return l
    }

    /** The AI part of the tools panel: the common actions, and the rest behind "more". */
    private fun aiTools(l: ArrayList<PanelEl>) {
        l += PanelEl.Title("בינה מלאכותית", "ai", group = true, btn = if (!ai.isReady() || prefs.aiProvider != AiProvider.CLAUDE || ai.credit.on) null
            else PanelEl.Btn("מד קרדיט", "gauge", look = PanelEl.Look.LINK) { openSettings("credit") })
        if (!ai.isReady()) {
            l += PanelEl.Body("תיקון שגיאות, ניסוח, תרגום ותשובות. כדי להפעיל: בהגדרות המקלדת מדביקים מפתח API (Claude, Gemini או Groq) ומדליקים. שום דבר לא נשלח לפני כן.", tone = PanelEl.Tone.NOTE)
            l += PanelEl.Btn("בינה מלאכותית כבויה · פתח הגדרות", "settings", BarStyle.CHIP_ACCENT, full = true) { openSettings("ai") }
            return
        }
        ai.creditOrNull()?.let { l += PanelEl.Meter(it.title(), it.todayLine(), it.part, it.low) { openSettings("credit") } }
        if ("translate" in Toolbar.hidden(prefs.toolbar)) l += PanelEl.Btn("תרגום תוך כדי הקלדה", "translate", BarStyle.CHIP_ACCENT, full = true) { toggleTranslate() }
        l += PanelEl.Btn("יצירה: מדבקות, תמונות ועוד", "create", BarStyle.CHIP_ACCENT, full = true) { panel.reveal { it is PanelEl.Btn && it.label == "עריכת תמונה" } }
        // Most used first.
        val order = listOf(AiAction.FIX, AiAction.IMPROVE, AiAction.ASK, AiAction.TO_EN)
        l += features.filter { it.onText }.flatMap { it.tiles() }
        for (a in if (aiMore) order + AiAction.values().filter { it !in order } else order) l += PanelEl.Btn(a.label, aiIcon(a), look = PanelEl.Look.TILE, ai = true) { if (a == AiAction.ASK) openAsk() else runAi(a, null) }
        l += PanelEl.Btn(if (aiMore) "פחות" else "עוד פעולות", if (aiMore) "up" else "hide", look = PanelEl.Look.TILE, ai = true) { aiMore = !aiMore; panel.setContent(toolsPanel(), keepScroll = true) }
        l += PanelEl.Body("נשלח אל ${ai.providerName()} רק כשלוחצים על פעולה. התוצאה מוצגת כאן קודם, ורק \"החל\" משנה את הטקסט.", tone = PanelEl.Tone.NOTE)
    }

    private fun copyText(t: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("text", t))
        toast("הועתק")
    }

    // ---------------- field reading / snapshots ----------------

    private fun readField(): Snapshot? {
        val ic = ic() ?: return null
        val before = ic.getTextBeforeCursor(MAX_READ, 0)?.toString() ?: return null
        val after = ic.getTextAfterCursor(MAX_READ, 0)?.toString() ?: ""
        val sel = ic.getSelectedText(0)?.toString() ?: ""
        return Snapshot(epoch, before, after, sel)
    }

    private fun sameField(s: Snapshot): Boolean {
        val now = readField() ?: return false
        return s.epoch == epoch && now.before == s.before && now.after == s.after && now.selected == s.selected
    }

    /** Replace the selection (if any) or the whole field text with [text]; recorded for undo. */
    private fun replaceFieldText(s: Snapshot, text: String) {
        val ic = ic() ?: return
        ic.beginBatchEdit()
        val old: String
        if (s.selected.isNotEmpty()) { old = s.selected; ic.commitText(text, 1) }
        else {
            old = s.before + s.after
            ic.deleteSurroundingText(s.before.length, s.after.length)
            ic.commitText(text, 1)
        }
        ic.endBatchEdit()
        undo.recordReplace(old, text)
        undoHint = true
        afterEdit()
    }

    // ---------------- undo ----------------

    private fun doUndo() {
        val ic = ic() ?: return
        if (sensitive) return
        val e = undo.pop() ?: run { toast("אין מה לשחזר"); return }
        if (e.inserted.isNotEmpty()) {
            // The cursor is right after what was put in, or inside it (formatting leaves the word selected).
            val s = readField() ?: return
            val n = TextFind.around(s.before, s.selected, s.after, e.inserted)
            if (n < 0) { toast("הטקסט השתנה, אי אפשר לשחזר"); return }
            ic.beginBatchEdit(); ic.deleteSurroundingText(n, e.inserted.length - n - s.selected.length); ic.commitText(e.deleted, 1); ic.endBatchEdit()
        } else ic.commitText(e.deleted, 1)
        scheduleRefresh()
    }

    // ---------------- emoji ----------------

    private fun openEmoji() { showContent(Content.EMOJI) }

    override fun onEmoji(e: String) = safe("emoji") { commitEmoji(e) }

    private fun commitEmoji(e: String) {
        if (search == Search.TRANSLATE) { transBuf.append(e); if (!prefs.incognito) emojiPanel?.addRecent(e); onTransChanged(); return }
        if (onStrip()) { searchBuf.append(e); if (!prefs.incognito) emojiPanel?.addRecent(e); refreshStrip(); return }
        val ic = ic() ?: return
        ic.commitText(e, 1)
        if (!sensitive && !prefs.incognito) emojiPanel?.addRecent(e)
        lastAutoSpace = false
        afterEdit()
    }

    override fun onPhrase(text: String, kaomoji: Boolean) = safe("phrase") {
        if (search == Search.TRANSLATE) { transBuf.append(text); onTransChanged(); return@safe }
        if (onStrip()) { searchBuf.append(text); refreshStrip(); return@safe }
        val ic = ic() ?: return@safe
        clearTransient()
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: ""
        val gap = if (before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
        ic.commitText(gap + if (kaomoji) Kaomoji.forField(text, lang == "he" || TextTools.containsHebrew(before)) else text, 1)
        lastAutoSpace = false
        afterEdit()
    }

    override fun onEmojiDelete() = safe("emoji-delete") { if (onStrip()) eraseOnStrip() else ic()?.let { handleDelete(it) } }
    override fun onEmojiClose() = showContent(Content.KEYS)
    private fun eraseOnStrip() { if (searchBuf.isNotEmpty()) { searchBuf.setLength(searchBuf.length - TextTools.lastGraphemeLength(searchBuf).coerceIn(1, searchBuf.length)); refreshStrip() } }
    override fun onEmojiSearch() {
        if (onStrip()) { toast("קודם מסיימים לכתוב את השורה שלמעלה"); return } // the search would take its place
        search = Search.EMOJI; searchBuf.setLength(0)
        if (page != Page.ALPHA) page = Page.ALPHA
        showContent(Content.KEYS)
        kb.layout = buildLayout()
        refreshStrip()
    }

    private fun onSearchKey(key: Key) {
        if (search == Search.TRANSLATE) { onTranslateKey(key); return }
        when (key.code) {
            Codes.DELETE -> eraseOnStrip()
            Codes.ENTER -> { if (search == Search.AI_ASK) { submitAsk(); return } else if (search == Search.PROMPT) { endPrompt(searchBuf.toString().trim()); return } else { closeSearch(); return } }
            Codes.SPACE -> searchBuf.append(' ')
            else -> {
                var t = key.output
                if (kb.shiftState > 0 && lang == "en") { t = t.uppercase(); if (kb.shiftState == 1) kb.shiftState = 0 }
                searchBuf.append(t)
            }
        }
        refreshStrip()
        onSearchChanged()
    }

    private fun onSearchChanged() {}

    private fun closeSearch() {
        if (search == Search.PROMPT) { endPrompt(null); return }
        val was = search; val q = searchBuf.toString().trim()
        search = Search.NONE; searchBuf.setLength(0)
        when (was) {
            Search.EMOJI -> showContent(Content.EMOJI)
            Search.CLIP -> { clipFilter = q; showContent(Content.CLIP) }
            else -> refreshStrip()
        }
    }

    // ---------------- voice ----------------

    /** One tap on the microphone starts listening at once; what is heard is written straight into the field. */
    private fun onMicTap() {
        if (voice?.listening == true) { voice?.finish(); refreshStrip(); return }
        if (sensitive) { toast("המיקרופון כבוי בשדה הזה"); return }
        val v = voice ?: VoiceInput(this, this).also { voice = it }
        if (!v.available()) { toast("אין במכשיר שירות זיהוי דיבור"); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micWantedAt = SystemClock.uptimeMillis(); micWantedIn = editorInfo()?.packageName ?: ""
            openSettings("mic")
            return
        }
        if (search == Search.TRANSLATE) closeTranslate() else { search = Search.NONE; searchBuf.setLength(0) }
        if (contentMode != Content.KEYS) showContent(Content.KEYS)
        clearTransient()
        voiceSnapshot = readField(); voiceShown = ""; voiceLoose = false; voiceLang = lang
        val online = lang in prefs.voiceOnline.split(',')
        if (online || !v.onDevice) tellOnline()
        v.start(lang, online)
        refreshStrip()
    }

    /** Back in the chat after allowing the microphone: go on with what the user tapped. */
    private fun startWantedMic(info: EditorInfo?) {
        if (micWantedAt == 0L || info?.packageName == packageName) return
        val go = SystemClock.uptimeMillis() - micWantedAt < 30_000 && info?.packageName == micWantedIn
        micWantedAt = 0L
        if (go && !sensitive && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) onMicTap()
    }

    private fun tellOnline() {
        if (prefs.voiceToldOnline) return
        prefs.voiceToldOnline = true
        toast("הדיבור מזוהה בשירות הדיבור של הטלפון, דרך האינטרנט")
    }

    override fun onVoiceOnline(lang: String) {
        prefs.voiceOnline = (prefs.voiceOnline.split(',') + lang).filter { it.isNotEmpty() }.distinct().joinToString(",")
        tellOnline()
    }

    /** Stops listening. What is already written in the field stays there. */
    private fun stopVoice() {
        voice?.stop() // also after it finished: a recognizer that is not released stays connected
        keepVoiceText()
        voiceSnapshot = null
    }

    /** The user goes on by hand (types, deletes, opens a panel) while the microphone listens. */
    private fun endVoice() {
        if (voiceSnapshot == null) return
        val was = voice?.listening == true
        stopVoice()
        if (was) scheduleRefresh()
    }

    private fun keepVoiceText() {
        if (voiceShown.isEmpty()) return
        if (!voiceLoose) ic()?.finishComposingText()
        voiceSnapshot?.let { if (it.epoch == epoch) undo.recordReplace(it.selected, voiceShown) }
        voiceShown = ""; voiceLoose = false
    }

    private fun voiceStillThere(s: Snapshot): Boolean {
        val now = readField() ?: return false
        return s.epoch == epoch && now.selected.isEmpty() && now.after == s.after && now.before.endsWith(voiceShown)
    }

    /** The app reports the cursor while our words are in the field: were they sent, or did the user tap elsewhere? */
    private fun followVoice(start: Int, end: Int, cs: Int, ce: Int) {
        if (cs >= 0 && ce >= 0) { if (start != end || end != ce) endVoice(); return }
        val s = voiceSnapshot ?: return
        if (voiceStillThere(s)) voiceLoose = true
        else { voiceShown = ""; voiceLoose = false; endVoice() }
    }

    /** Writes what was heard in place of what was written before. False if the field is not as we left it. */
    private fun writeVoice(text: String, last: Boolean): Boolean {
        val s = voiceSnapshot ?: return false
        if (sensitive || search != Search.NONE) return false
        val ic = ic() ?: return false
        if (!(if (voiceShown.isEmpty()) sameField(s) else voiceStillThere(s))) return false
        val lines = (editorInfo()?.inputType ?: 0) and android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        val said = if (prefs.voiceMarks) Spoken.marks(text, voiceLang, lines, s.before.isNotBlank()) else text
        // "שלום " + "סימן שאלה": the sign takes the place of the space (or of the recognizer's own dot) before it.
        val takes = if (last && prefs.voiceMarks && Spoken.sticks(said) && s.selected.isEmpty() && s.before.length > 1 && (s.before.last() == ' ' || said[0] != '\n' && s.before.last() in ".,")) 1 else 0
        val out = (if (s.before.isNotEmpty() && !s.before.last().isWhitespace() && !Spoken.sticks(said)) " " else "") + said
        ic.beginBatchEdit()
        // (Deleting skips composing text, so it must not be composing any more.)
        if (voiceLoose && voiceShown.isNotEmpty()) { ic.finishComposingText(); ic.deleteSurroundingText(voiceShown.length, 0) }
        if (takes > 0) { ic.setComposingText("", 1); ic.finishComposingText(); ic.deleteSurroundingText(takes, 0) }
        voiceTook = s.before.takeLast(takes)
        if (last) ic.commitText(out, 1) else ic.setComposingText(out, 1)
        ic.endBatchEdit()
        voiceLoose = false
        voiceShown = out
        return true
    }

    override fun onPartial(text: String): Unit = safe("voice") {
        if (text.isBlank() || voiceSnapshot == null) return@safe
        if (!writeVoice(text, last = false)) { endVoice(); return@safe } // the field changed: it is not ours any more
        feel.dictation(true)
        refreshStrip()
    }

    override fun onFinal(text: String): Unit = safe("voice") {
        val s = voiceSnapshot ?: return@safe
        if (writeVoice(text, last = true)) undo.recordReplace(voiceTook + s.selected, voiceShown)
        else { toast("הטקסט בשדה השתנה בזמן ההאזנה - התוצאה לא הוכנסה"); voice?.stop() }
        voiceShown = ""; voiceLoose = false; voiceSnapshot = null
        afterEdit()
    }

    override fun onVoiceMore(): Boolean {
        if (!prefs.voiceLong || sensitive || search != Search.NONE || contentMode != Content.KEYS) return false
        voiceSnapshot = readField() ?: return false
        return true
    }

    override fun onVoiceError(msg: String) { if (voiceShown.isEmpty()) toast(msg) } // else: what was heard is there
    override fun onVoiceEnd() {
        keepVoiceText(); voiceSnapshot = null
        feel.dictation(false)
        refreshStrip()
    }

    // ---------------- AI ----------------

    private fun aiAllowed(myEpoch: Int): () -> Boolean = { myEpoch == epoch && !sensitive && ai.isReady() }

    private fun runAi(action: AiAction, question: String?) {
        if (sensitive || !ai.isReady()) return
        val snap = readField() ?: return
        dropAi(); aiAt = Place(fieldNow, visit, snap.whole); aiHere = Place.Same.SURE
        var input = if (snap.selected.isNotEmpty()) snap.selected else snap.before + snap.after
        var replaceField = action.replaces
        var note: String? = null
        if (action == AiAction.ASK) {
            // Together with what the user wrote here; a message with a key or password in it stays out.
            val mine = sent.filter { !Secrets.inText(it) }
            val written = input.isNotBlank() && !Secrets.inText(snap.before + snap.selected + snap.after)
            input = ai.askMessage(question ?: return, mine, if (written) snap.before + snap.selected + snap.after else "", if (written) snap.selected else "")
            val saw = listOfNotNull("הטקסט שבשדה".takeIf { written }, when (mine.size) { 0 -> null; 1 -> "הודעה אחת ששלחת"; else -> "${mine.size} הודעות ששלחת" })
            if (saw.isNotEmpty()) note = "נשלח עם השאלה: " + saw.joinToString(", ")
            replaceField = false
        } else if (action == AiAction.REPLY && question != null) {
            replaceField = input.isBlank(); input = question // the copied message, seen and approved
        } else if (action == AiAction.REPLY && input.isBlank()) {
            val copied = copiedText(); val hidden = copied == null
            input = copied ?: ""
            // The last copied text can be anything, also a password: nothing is sent before the user sees it.
            aiState = when {
                hidden -> AiState.Error("הטקסט האחרון שהעתקת נראה כמו מפתח או סיסמה, ולכן לא נשלח. העתק את ההודעה שקיבלת ונסה שוב.")
                input.isBlank() -> AiState.Error("כדי להציע תשובה: העתק את ההודעה שקיבלת, או כתוב אותה בשדה.")
                else -> AiState.Confirm(input)
            }
            showContent(Content.TOOLS); return
        }
        if (input.isBlank()) { aiState = AiState.Error("אין טקסט בשדה. כתוב משהו או סמן טקסט ונסה שוב."); showContent(Content.TOOLS); return }
        val seq = aiSeq
        aiState = AiState.Loading(action)
        showContent(Content.TOOLS)
        aiAsk = ai.run(if (action == AiAction.ASK) ai.askPrompt() else ai.systemPrompt(action), input, { !sensitive && ai.isReady() }) { out, err -> // (closing the keyboard doesn't undo the tap)
            if (seq != aiSeq) return@run
            ai.takeNotice()?.let { toast(it) }
            val res = if (out != null && action.replaces && action != AiAction.REPLY) TextTools.withEdgesOf(input, out) else out
            // Automatic niqqud must only add marks: say so if the model changed letters or words.
            val warn = if (action == AiAction.NIQQUD && res != null &&
                TranslateLangs.withoutNiqqud(res).trim() != TranslateLangs.withoutNiqqud(input).trim()) "שים לב: הבינה המלאכותית שינתה גם אותיות או מילים. בדוק לפני שמחילים." else null
            aiState = if (res != null && res.isNotBlank()) AiState.Result(action, res, snap, replaceField, warn, question, note) else AiState.Error(err ?: "לא התקבלה תשובה", retry = { runAi(action, question) })
            // Also while the keyboard is closed or in another field: it was paid for, and waits for the user to come back.
            if (viewStarted && contentMode == Content.TOOLS && aiHere == Place.Same.SURE) { panel.setContent(toolsPanel()); panel.enter() }
            else { aiOffer = aiHere != Place.Same.NO; if (viewStarted) refreshStrip() }
        }
    }

    private fun showAi(st: AiState.Result) { if (aiState is AiState.Loading) dropAi(); aiState = st; aiAt = Place(fieldNow, visit, st.snap.whole); aiHere = Place.Same.SURE; aiOffer = false; aiQuiet = false }
    /** Also stops a request that is on its way. */
    private fun dropAi() { aiSeq++; aiAsk?.cancel(); aiAsk = null; aiState = AiState.Idle; aiOffer = false; aiQuiet = false }

    // ---- what was left when the keyboard closed: only in memory, only for the same field, and nothing of private mode ----

    private fun holdLine() {
        if (!onStrip()) return
        val at = lineAt; val t = searchBuf.toString()
        if (at != null && t.isNotBlank() && !prefs.incognito) line = Line(search, prompt, t, at)
        prompt = null; search = Search.NONE; searchBuf.setLength(0)
    }

    /** The keyboard opened: does something that was left belong here? The field is read only if there is anything. */
    private fun leftovers() {
        if (prefs.incognito) { line = null; dropAi() }
        if (aiState is AiState.Confirm) aiState = AiState.Idle
        lineHere = Place.Same.NO; aiHere = Place.Same.NO; aiOffer = false; midWord = false
        if (sensitive || line == null && aiState === AiState.Idle) return
        val t by lazy(LazyThreadSafetyMode.NONE) { readField()?.whole }
        line?.let { lineHere = it.at.same(fieldNow, visit) { t } }
        aiAt?.let { if (aiState !== AiState.Idle) aiHere = it.same(fieldNow, visit) { t } }
        aiOffer = !aiQuiet && aiHere != Place.Same.NO && aiState !is AiState.Loading
        if (aiHere == Place.Same.SURE) rebase()
    }
    /** The field is the same one, though the keyboard was closed meanwhile. */
    private fun rebase() { (aiState as? AiState.Result)?.let { aiState = AiState.Result(it.action, it.text, it.snap.copy(epoch = epoch), it.replaceField, it.warning, it.asked, it.note, it.changed, it.by) } }

    /** What waits, as a line of the strip while no word is being typed; null = nothing. */
    private fun leftoverItems(): List<BarItem>? {
        val l = line?.takeIf { lineHere != Place.Same.NO }
        if (sensitive || contentMode != Content.KEYS || search != Search.NONE || toolbarPinned || (midWord || glideWord != null) && typedWord.isNotEmpty() || l == null && !aiOffer) return null
        if (l != null) return listOf(toolsIcon(),
            BarItem(if (lineHere == Place.Same.SURE) "להמשיך: " + l.text.trim() else "להמשיך את מה שהתחלת לכתוב כאן?", "text", BarStyle.CHIP_ACCENT, weight = 1f) {
                line = null; val p = l.prompt; if (p == null) openAsk(l.text) else host.ask(Prompt(p.hint, p.button, p.icon, l.text, p.onCancel, p.onDone)) },
            BarItem(icon = "close", style = BarStyle.ICON, say = "מחיקת השורה שהתחלת") { line = null; refreshStrip() })
        val st = aiState
        val name = when (st) { is AiState.Result -> "התשובה מוכנה" + if (aiHere == Place.Same.SURE) ": " + (st.by?.title ?: st.action.label) else ""; is AiState.Error -> "הבקשה לא הצליחה. לפרטים"; else -> return null }
        return listOf(toolsIcon(), BarItem(name, "ai", BarStyle.CHIP_ACCENT, weight = 1f) { aiHere = Place.Same.SURE; aiOffer = false; rebase(); showContent(Content.TOOLS) },
            BarItem(icon = "close", style = BarStyle.ICON, say = "לא עכשיו") { aiOffer = false; aiQuiet = true; refreshStrip() })
    }

    /** The last copied text ("" = none); null = a password or a key, which is never shown or sent. */
    private fun copiedText(): String? = try {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        if (secret(cm.primaryClipDescription)) null else (cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: "").takeIf { !Secrets.inText(it) }
    } catch (_: Exception) { "" }

    private fun applyAiResult(st: AiState.Result) {
        val ic = ic() ?: return
        if (st.snap.epoch != epoch) { toast("עברת לשדה אחר - לא הוכנס"); return }
        if (st.action == AiAction.ASK || !st.replaceField) {
            val b = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
            ic.commitText((if (b.isNotEmpty() && !b[0].isWhitespace()) " " else "") + st.text, 1)
            undo.recordReplace("", st.text)
        } else {
            val reply = st.action == AiAction.REPLY && (st.snap.before + st.snap.after + st.snap.selected).isBlank()
            if (reply) { ic.commitText(st.text, 1); undo.recordReplace("", st.text) }
            else {
                if (!putInstead(st)) return
            }
        }
        if (aiState === st) aiState = AiState.Idle // (not the unread answer of something else)
        showContent(Content.KEYS)
    }

    /**
     * Puts the answer in place of the text it was made from. Only the text counts: the cursor may have moved, and the marking
     * may be gone, from a tap in the field while the answer was read. False if the answer stays on the panel.
     */
    private fun putInstead(st: AiState.Result): Boolean {
        val ic = ic() ?: return false
        val s = st.snap
        val now = readField() ?: readField() ?: run { toast("האפליקציה לא ענתה, אפשר ללחוץ שוב"); return false }
        val part = s.selected.isNotEmpty()
        if (if (part) now.whole != s.whole else now.whole.trim() != s.whole.trim()) {
            showAi(AiState.Result(st.action, st.text, s, st.replaceField, st.warning, st.asked, st.note, changed = true, by = st.by))
            if (contentMode == Content.TOOLS) rebuildPanel() else showContent(Content.TOOLS)
            return false
        }
        if (part) {
            if (now != s) ic.setSelection(s.before.length, s.before.length + s.selected.length)
            replaceFieldText(s, st.text)
        } else replaceWhole(now, st.text)
        checkApplied(st, now.whole, again = true)
        return true
    }

    private fun replaceWhole(now: Snapshot, text: String) {
        val ic = ic() ?: return
        ic.beginBatchEdit()
        ic.finishComposingText() // (unfinished text is skipped by the deletion)
        ic.deleteSurroundingText(now.before.length, now.after.length)
        ic.commitText(text, 1) // and this replaces what is marked
        ic.endBatchEdit()
        undo.recordReplace(now.whole, text)
        undoHint = true
        afterEdit()
    }

    /** Some apps ignore the deletion or the whole change. Then it is done like a person would: mark all and write over. */
    private fun checkApplied(st: AiState.Result, old: String, again: Boolean) {
        val myEpoch = epoch
        main.postDelayed({
            safe("apply") {
                val ic = ic() ?: return@safe
                if (myEpoch != epoch || sensitive || st.text == old || readField()?.whole != old) return@safe
                if (again && st.snap.selected.isEmpty()) {
                    ic.beginBatchEdit(); ic.performContextMenuAction(android.R.id.selectAll); ic.commitText(st.text, 1); ic.endBatchEdit()
                    checkApplied(st, old, again = false)
                } else {
                    showAi(AiState.Result(st.action, st.text, st.snap, st.replaceField, "האפליקציה לא נתנה להחליף את הטקסט. אפשר להעתיק ולהדביק.", st.asked, st.note, by = st.by))
                    showContent(Content.TOOLS)
                }
            }
        }, 300)
    }

    /** At the cursor, after what is marked, and with a space before it if needed. */
    private fun insertBeside(ic: InputConnection, text: String) {
        readField()?.let { if (it.selected.isNotEmpty()) { val end = it.before.length + it.selected.length; ic.setSelection(end, end) } }
        val b = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
        val out = (if (b.isNotEmpty() && !b[0].isWhitespace()) " " else "") + text
        ic.commitText(out, 1); undo.recordReplace("", out); undoHint = true; afterEdit()
    }

    /** The field changed since the question, and the user chose what to do. */
    private fun applyAnyway(st: AiState.Result, replace: Boolean) {
        val ic = ic() ?: return
        if (sensitive) return
        if (replace) { val now = readField() ?: return; replaceWhole(now, st.text); checkApplied(st, now.whole, again = true) }
        else insertBeside(ic, st.text)
        aiState = AiState.Idle; showContent(Content.KEYS)
    }

    /** Something the user wrote will go along with the question (said in the box itself). */
    private var askSees = false

    private fun openAsk(start: String = "") {
        lineAt = Place(fieldNow, visit, readField()?.whole ?: "")
        askSees = sent.isNotEmpty() || readField()?.let { (it.before + it.selected + it.after).isNotBlank() } == true
        search = Search.AI_ASK; searchBuf.setLength(0); searchBuf.append(start)
        if (page != Page.ALPHA) page = Page.ALPHA
        showContent(Content.KEYS)
        kb.layout = buildLayout()
        refreshStrip()
    }

    // ---- tools with a panel of their own (Feature.kt) ----

    private var prompt: Prompt? = null
    private var feature: Feature? = null
    private val featuresLazy = lazy { Features.all(host) }
    private val features by featuresLazy
    internal fun featureForTest(id: String) = features.first { it.id == id }

    private fun endPrompt(answer: String?) {
        val p = prompt
        if (answer != null && answer.isEmpty()) return // nothing was written yet
        prompt = null; search = Search.NONE; searchBuf.setLength(0)
        if (answer == null) { val c = p?.onCancel; if (c != null) c() else refreshStrip() } else { refreshStrip(); p?.onDone?.invoke(answer) }
    }

    private val host = object : KeyboardHost {
        override val context: Context get() = this@MyKeyboardService
        override val prefs get() = this@MyKeyboardService.prefs
        override val theme get() = this@MyKeyboardService.theme
        override val ai get() = this@MyKeyboardService.ai
        override val sensitive get() = this@MyKeyboardService.sensitive
        override fun mayCreate() = !sensitive && ai.isReady()
        override fun open(f: Feature) { if (sensitive) return; feature = f; showContent(Content.FEATURE) }
        override fun refresh(f: Feature) { if (contentMode == Content.FEATURE && feature === f) rebuildPanel() }
        override fun keys() = showContent(Content.KEYS)
        override fun ask(p: Prompt) {
            if (sensitive) return
            lineAt = Place(fieldNow, visit, readField()?.whole ?: "")
            prompt = p; search = Search.PROMPT; searchBuf.setLength(0); searchBuf.append(p.start)
            if (page != Page.ALPHA) page = Page.ALPHA
            showContent(Content.KEYS)
            kb.layout = buildLayout()
            refreshStrip()
        }
        override fun toast(s: String) = this@MyKeyboardService.toast(s)
        override fun sendPicture(f: java.io.File, mime: String, desc: String): Boolean {
            if (sensitive) return false
            if (commitImage(f, mime, desc)) return true
            shareImage(f, mime); return false
        }
        override fun insert(s: String) { val ic = ic() ?: return; if (sensitive) return; ic.commitText(s, 1); undo.recordReplace("", s); undoHint = true; afterEdit() }
        override fun fieldText() = if (sensitive) "" else readField()?.let { if (it.selected.isNotEmpty()) it.selected else it.before + it.after } ?: ""
        override fun copy(s: String) = copyText(s)
        override fun openSettings(section: String) = this@MyKeyboardService.openSettings(section)

        override fun field() = if (sensitive) null else readField()
        override fun here(s: Snapshot) = !sensitive && (s.epoch == epoch || s.whole.isNotBlank() && readField()?.whole == s.whole) // (the keyboard was only closed and opened)
        override fun put(text: String, over: Snapshot?, title: String, icon: String, again: () -> Unit): Boolean {
            val ic = ic() ?: return false
            if (sensitive) return false
            if (over != null) applyAiResult(AiState.Result(AiAction.IMPROVE, text, over.copy(epoch = epoch), true, by = AiState.AnswerOf(title, icon, again)))
            else { insertBeside(ic, text); showContent(Content.KEYS) }
            return contentMode == Content.KEYS
        }
        override fun copied() = if (sensitive) null else if (clipboardImage() != null) "" else copiedText()
        override fun pictures(): List<Shot> {
            if (sensitive) return emptyList()
            val c = clipboardImage()?.copy(takenMs = 0)
            return listOfNotNull(c) + if (picturesOn() && shots.allowed()) panelShots.filter { it.uri != c?.uri } else emptyList()
        }
        override fun findPictures() = refreshLatestShot()
        override fun shotsAllowed() = prefs.clipScreenshots && shots.allowed()
        override fun thumb(s: Shot) = thumbFor(s)
        override fun readPicture(s: Shot): ByteArray? = shots.open(s.uri)?.use { i ->
            val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(64 * 1024)
            while (true) { val n = i.read(buf); if (n < 0) break; out.write(buf, 0, n); if (out.size() > Screenshots.MAX_BYTES) return null }
            out.toByteArray()
        }
        override fun <T> work(slow: () -> T?, done: (T?) -> Unit) = runIo { val r = try { slow() } catch (_: Throwable) { null }; main.post { safe("feature") { done(r) } } }
        override val pictureTypes get() = if (sensitive) emptyList() else editorInfo()?.contentMimeTypes?.toList() ?: emptyList()
        override fun recentPictures(): List<Pair<Shot, android.graphics.Bitmap?>> {
            if (sensitive) return emptyList()
            val l = ArrayList<Shot>(); clipboardImage()?.let { l += it }
            if (picturesOn() && shots.allowed()) panelShots.forEach { s -> if (l.none { it.uri == s.uri }) l += s }
            return l.map { it to thumbFor(it) }
        }
        override fun copyPicture(s: Shot, done: (java.io.File?) -> Unit) { if (sensitive) return; val src = shots; runIo { val f = Screenshots.copyForSending(this@MyKeyboardService, src, s); main.post { done(f) } } }
        override fun useTheme(id: String?) {
            // At night the night theme is the one on the screen, so it is the one that changes.
            if (id != null) { if (prefs.nightThemeId.isNotEmpty() && Themes.isNight(context)) prefs.nightThemeId = id else prefs.themeId = id; if (BgImage.giveWay(context, prefs, id)) toast(BgImage.GAVE_WAY) }
            applySettings(); rebuildPanel(); refreshStrip()
        }
    }

    private fun submitAsk() {
        val q = searchBuf.toString().trim()
        if (q.isNotEmpty() && readField() == null) { toast("האפליקציה לא ענתה, אפשר ללחוץ שוב"); return } // the question stays
        search = Search.NONE; searchBuf.setLength(0)
        if (q.isEmpty()) { refreshStrip(); return }
        runAi(AiAction.ASK, q)
    }

    // ---------------- translate bar (like Gboard's) ----------------

    private fun toggleTranslate() {
        if (search == Search.TRANSLATE) { closeTranslate(); return }
        if (sensitive) return
        if (!ai.isReady()) { toast("התרגום משתמש בבינה המלאכותית - צריך להפעיל אותה בהגדרות"); openSettings("ai"); return }
        if (prefs.translateDisclosureFor != prefs.aiProvider) {
            disclosureTitle = "תרגום"
            disclosureText = "בזמן שתיבת התרגום פתוחה, מה שאתה מקליד בה נשלח אל ${ai.providerName()} כדי לתרגם אותו, והתרגום נכנס לשיחה. " +
                "רק מה שבתיבת התרגום נשלח - לא שאר השיחה - ולעולם לא בשדות סיסמה."
            pendingDisclosure = { prefs.translateDisclosureFor = prefs.aiProvider; openTranslate() }
            showContent(Content.DISCLOSURE)
            return
        }
        openTranslate()
    }

    private fun openTranslate() {
        if (sensitive) return
        ic()?.finishComposingText()
        resetTranslate()
        clearTransient(); niqqudBar = false; toolbarPinned = false
        search = Search.TRANSLATE
        if (page != Page.ALPHA) setPage(Page.ALPHA)
        if (contentMode != Content.KEYS) showContent(Content.KEYS) else refreshStrip()
    }

    /** Leaves translate mode; the translation stays in the field. */
    private fun closeTranslate() {
        if (search != Search.TRANSLATE) return
        if (transHasComposing) ic()?.finishComposingText()
        resetTranslate()
        search = Search.NONE
        if (contentMode != Content.KEYS) showContent(Content.KEYS) else refreshStrip()
    }

    private fun resetTranslate() {
        main.removeCallbacks(translateRunnable)
        transBuf.setLength(0); transStatus = null; transBusy = false; transEpoch++
        transAppliedFor = ""; transHasComposing = false; transSendWhenReady = false; transHeld = false; transQuotaHits = 0
    }

    private fun onTranslateKey(key: Key) {
        val ic = ic() ?: return
        when (key.code) {
            Codes.DELETE -> {
                if (transBuf.isEmpty()) { handleDelete(ic); return } // empty box: delete in the conversation, as usual
                transBuf.setLength(transBuf.length - TextTools.lastGraphemeLength(transBuf).coerceIn(1, transBuf.length))
            }
            Codes.ENTER -> { sendTranslation(); return }
            Codes.SPACE -> transBuf.append(' ')
            else -> {
                var t = key.output
                if (kb.shiftState > 0 && lang == "en") { t = t.uppercase(); if (kb.shiftState == 1 && !kb.isShiftHeld) kb.shiftState = 0 }
                transBuf.append(t)
            }
        }
        onTransChanged()
    }

    /** Answers still on their way are for a language or a text that is not wanted any more. */
    private fun dropTranslationAnswers() { transEpoch++; transBusy = false; transAppliedFor = "" }

    private fun onTransChanged() {
        transStatus = null; transHeld = false
        main.removeCallbacks(translateRunnable)
        val text = transBuf.toString().trim()
        if (text.isEmpty()) {
            // Box emptied: take our translation back out of the field.
            dropTranslationAnswers(); transSendWhenReady = false
            if (transHasComposing) { ic()?.setComposingText("", 1); transHasComposing = false }
        } else if (text != transAppliedFor) {
            val now = SystemClock.uptimeMillis()
            main.postDelayed(translateRunnable, maxOf(TRANSLATE_PAUSE_MS, lastTranslateAt + TRANSLATE_GAP_MS - now, transHoldUntil - now))
        }
        refreshStrip()
    }

    /** [hurry]: the user is waiting for this one (Enter). */
    private fun requestTranslation(hurry: Boolean = false) {
        if (search != Search.TRANSLATE || sensitive || !viewStarted) return
        main.removeCallbacks(translateRunnable)
        val text = transBuf.toString().trim()
        if (text.isEmpty()) return
        if (text == transAppliedFor) { if (transSendWhenReady) sendTranslation(); return }
        val now = SystemClock.uptimeMillis()
        // One question at a time: the answer on its way asks again for what was typed since. Only a slow one is overtaken.
        val overtake = lastTranslateAt + TRANSLATE_SLOW_MS - now
        if (!hurry && transBusy && overtake > 0) { transHeld = true; main.postDelayed(translateRunnable, overtake); return }
        transHeld = false; transAskedFor = text
        val seq = ++transSeq; val ep = transEpoch
        lastTranslateAt = now
        transBusy = true; refreshStrip()
        val target = prefs.translateTarget
        val done: (String?, String?) -> Unit = { res, err ->
            if (search == Search.TRANSLATE && ep == transEpoch) {
                ai.takeNotice()?.let { toast(it) }
                if (seq == transSeq) transBusy = false
                if (res != null && res.isNotBlank()) {
                    if (seq > transAppliedSeq) {
                        transAppliedSeq = seq; transAppliedFor = text
                        ic()?.setComposingText(res, 1); transHasComposing = true
                    }
                    transQuotaHits = 0; transStatus = null
                    if (seq == transSeq) {
                        if (transSendWhenReady) sendTranslation()
                        else if (transHeld) requestTranslation()
                    }
                } else if (seq == transSeq) {
                    transStatus = err ?: "לא התקבל תרגום"
                    transSendWhenReady = false
                    // Free plans allow a few requests a minute: try again by itself when the provider allows, but not forever.
                    if (viewStarted && err != null && err.contains("מכסה")) {
                        val wait = maxOf(ai.retryAfterMs, TRANSLATE_RETRY_MS shl minOf(transQuotaHits, 4))
                        main.removeCallbacks(translateRunnable); transHeld = false
                        transHoldUntil = SystemClock.uptimeMillis() + minOf(wait, TRANSLATE_HOLD_MAX_MS)
                        if (++transQuotaHits <= 3 && wait <= TRANSLATE_HOLD_MAX_MS) main.postDelayed(translateRunnable, wait)
                    } else if (transHeld) requestTranslation()
                }
                refreshStrip()
            }
        }
        val t = translator
        if (t != null) t(text, target, done)
        else {
            val myEpoch = epoch
            ai.run(ai.translatePrompt(target), text, { search == Search.TRANSLATE && prefs.translateDisclosureFor == prefs.aiProvider && aiAllowed(myEpoch)() }, fast = true, done = done)
        }
    }

    /** Enter: sends the translation (waiting for it if the last words are still being translated); then a new one. */
    private fun sendTranslation() {
        val ic = ic() ?: return
        val text = transBuf.toString().trim()
        if (text.isNotEmpty() && text != transAppliedFor) {
            transSendWhenReady = true
            main.removeCallbacks(translateRunnable)
            if (!transBusy || transAskedFor != text) requestTranslation(hurry = true)
            refreshStrip()
            return
        }
        if (transHasComposing) ic.finishComposingText()
        resetTranslate()
        handleEnter(ic, learn = false)
    }

    private fun autoNiqqud() {
        if (sensitive) return
        if (!ai.isReady()) { toast("ניקוד אוטומטי משתמש בבינה המלאכותית - צריך להפעיל אותה בהגדרות"); openSettings("ai"); return }
        runAi(AiAction.NIQQUD, null)
    }

    // ---------------- babel & image ----------------

    private fun babelConvert() {
        val s = readField() ?: return
        val src = if (s.selected.isNotEmpty()) s.selected else s.before + s.after
        if (!TextTools.containsHebrew(src)) { toast("אין כאן אותיות עבריות להמרה"); return }
        replaceFieldText(s, Babel.encode(Babel.decode(src)))
        toast("הומר. ניסיוני: אצל הנמען זה עלול להיראות אחרת")
        showContent(Content.KEYS)
    }

    private fun babelRevert() {
        val s = readField() ?: return
        val src = if (s.selected.isNotEmpty()) s.selected else s.before + s.after
        replaceFieldText(s, Babel.decode(src))
        showContent(Content.KEYS)
    }

    /**
     * Sends the field text as a picture in the theme's font (the only way the other side sees Rashi exactly).
     * Uses the app's own "insert image from keyboard" support; if it has none, opens the share sheet for that app.
     */
    private fun sendAsImage(clearAfter: Boolean = false) {
        val ic = ic() ?: return
        val info = editorInfo() ?: return
        if (sensitive) return
        val s = readField() ?: return
        val text = (if (s.selected.isNotEmpty()) s.selected else s.before + s.after).trim()
        if (text.isEmpty()) { toast("כתבו קודם טקסט, ואז שלחו אותו"); return }
        val f = try { TextImage.render(this, text, theme) } catch (e: Throwable) {
            CrashLog.record(this, if (e is Exception) e else RuntimeException(e), "image"); toast("לא הצלחתי ליצור תמונה"); return
        }
        if (text.length > TextImage.MAX_CHARS) toast("הטקסט ארוך - נשלחו ${TextImage.MAX_CHARS} התווים הראשונים")
        if (commitImage(f, "image/png", text.take(40))) {
            if (clearAfter) {
                // The picture replaces the plain text, so it is not sent twice.
                val now = readField()
                if (now != null && now.selected.isEmpty() && (now.before + now.after).trim() == text) {
                    ic.deleteSurroundingText(now.before.length, now.after.length)
                    undo.recordDelete(now.before + now.after, false)
                }
            }
            showContent(Content.KEYS)
            afterEdit()
            return
        }
        shareImage(f, "image/png")
    }

    /** Inserts a picture through the app's "image from keyboard" support. False if the app has none. */
    private fun commitImage(f: java.io.File, mime: String, desc: String): Boolean {
        val ic = ic() ?: return false
        val info = editorInfo() ?: return false
        val mimes = info.contentMimeTypes ?: emptyArray()
        if (mimes.none { ClipDescription.compareMimeTypes(mime, it) }) return false
        return ic.commitContent(InputContentInfo(ImageProvider.uriFor(f), ClipDescription(desc, arrayOf(mime))),
            InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
    }

    /** Fallback: share the picture straight to the app we are typing in. */
    private fun shareImage(f: java.io.File, mime: String) {
        val info = editorInfo()
        val uri = ImageProvider.uriFor(f)
        val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        send.clipData = android.content.ClipData.newRawUri("", uri)
        val target = Intent(send).setPackage(info?.packageName)
        try {
            if (info?.packageName != null && target.resolveActivity(packageManager) != null) startActivity(target)
            else startActivity(Intent.createChooser(send, "שליחת תמונה").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
            toast("האפליקציה לא מקבלת תמונות ישירות מהמקלדת - נפתח חלון שליחה")
        } catch (e: Exception) { toast("לא הצלחתי לשלוח את התמונה") }
    }

    private fun openSettings(section: String?) {
        val i = Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (section != null) i.putExtra("section", section)
        startActivity(i)
    }

    companion object {
        const val MAX_FIELD = 4000
        /** The most that is read on each side of the cursor. More than any chat message, or a part of it would stay when it is replaced. */
        const val MAX_READ = 30_000
        const val MAX_SENT = 20
        const val DRAFT_PAUSE_MS = 200L
        const val TOUCH_SIGMA = 0.25
        const val TOUCH_ALPHA = 0.3
        /** How far into the number row / the delete key (rows / key widths) a touch still counts as the letter next to it, mid-word. */
        const val EDGE_NUMBERS = 0.2f
        const val EDGE_DELETE = 0.15f
        const val FLOW_MS = 200L
        /**
         * Around the space bar: how far (rows) above the middle of its row the word so far starts to count, and up to
         * where (a period or slash is smaller and meant more often than hit: it counts later); and the weight of the word.
         */
        private const val MIDDLE = 0.3f
        private const val MIDDLE_MARK = 0.35f
        private const val REACH = 0.6f
        private const val SPACE_ALPHA = 0.7
        /** How much rarer (nats) than a space after a word: a space after a typo, a second space, a period or slash. */
        private const val FIX_NAT = 7.0
        private const val AGAIN_NAT = -5.0
        private const val MARK_NAT = 5.0
        /** A screenshot this new is offered in the strip; the clipboard panel shows those of the last 3 days. */
        const val FRESH_SHOT_MS = 120_000L
        /** More copied texts than this: the clipboard panel offers a search. */
        const val SEARCH_CLIPS_FROM = 8
        const val SHOTS_PANEL_MS = 3 * 24 * 3600_000L
        /** Translate bar: wait for a pause in typing, keep requests apart (free plans allow a few a minute). */
        const val TRANSLATE_PAUSE_MS = 650L
        const val TRANSLATE_GAP_MS = 2000L
        /** An answer this late no longer holds back the next question. */
        const val TRANSLATE_SLOW_MS = 5000L
        const val TRANSLATE_RETRY_MS = 6000L
        const val TRANSLATE_HOLD_MAX_MS = 60_000L
        /** How much text before the cursor a slide from delete can reach. */
        const val SWIPE_WINDOW = 3000
        val TIPS = listOf(
            "💡 גרירה על מקש הרווח מזיזה את הסמן",
            "💡 החלקה על האותיות כותבת מילה שלמה",
            "💡 לחיצה ארוכה על מקש = סימנים נוספים",
            "💡 החזקת מחיקה מוחקת מילים שלמות",
            "💡 לחיצה ארוכה על הצעה מוחקת אותה",
            "💡 כתבו \u206612*3=\u2069 והתשובה תופיע כאן",
            "💡 ✨ = כלים: ניקוד, מצב פרטי, תאריך עברי",
            "💡 לחיצה ארוכה על 🌐 מחליפה מקלדת",
            "💡 פסיק: לחיצה ארוכה על /", // new tips go last: how many were shown is counted
        )
        /** A vowel mark on a letter that takes it, as shown in the niqqud row. */
        fun niqqudSample(mark: String) = when (mark) { "\u05C1", "\u05C2" -> "ש"; "\u05BC" -> "ב"; else -> "א" } + mark
        val NIQQUD = listOf(
            "\u05B7" to "פתח", "\u05B8" to "קמץ", "\u05B6" to "סגול", "\u05B5" to "צירה", "\u05B4" to "חיריק",
            "\u05B9" to "חולם", "\u05BB" to "קובוץ", "\u05B0" to "שווא", "\u05BC" to "דגש", "\u05C1" to "שין ימנית",
            "\u05C2" to "שין שמאלית", "\u05B2" to "חטף פתח", "\u05B1" to "חטף סגול", "\u05B3" to "חטף קמץ",
        )
    }
}
