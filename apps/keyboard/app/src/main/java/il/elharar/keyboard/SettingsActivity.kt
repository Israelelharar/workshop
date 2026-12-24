package il.elharar.keyboard

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.Toast

/**
 * The settings app. This class only keeps the state shared by the screens and moves between them; what is on each
 * screen lives in SettingsScreens.kt, LookScreen.kt and ThemeStudio.kt, the controls in SettingsUi.kt.
 */
class SettingsActivity : Activity() {
    lateinit var ui: Ui; private set
    lateinit var prefs: Prefs; private set
    lateinit var secure: SecureStore; private set
    @Volatile private var savingBg = false

    /** Open screens, the visible one last. [y] = where it was scrolled when something was opened over it. */
    private class Frame(val cat: Cat?, var y: Int = 0)
    private val stack = ArrayList<Frame>()
    private lateinit var root: FrameLayout
    lateinit var screen: Screen; private set

    // Shared by screens; kept when the phone is turned.
    var lookTab = 0
    /** True while the night theme is the one being chosen (see [Prefs.nightThemeId]). */
    var nightSlot = false
    var query = ""
    var tryText = ""
    private var setupState = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); open = true
        prefs = Prefs(this)
        secure = SecureStore(this)
        ui = Ui(this)
        nightSlot = activeNight()
        root = FrameLayout(this).apply { layoutDirection = View.LAYOUT_DIRECTION_RTL; setBackgroundColor(ui.bg) }
        setContentView(root)
        edgeToEdge()
        savedInstanceState?.let { s ->
            s.getStringArray("stack")?.forEachIndexed { i, id -> stack += Frame(Cat.byId(id), s.getIntArray("ys")?.getOrNull(i) ?: 0) }
            lookTab = s.getInt("tab"); nightSlot = s.getBoolean("night"); query = s.getString("query", ""); tryText = s.getString("try", "")
        }
        if (stack.isEmpty()) stack += Frame(null)
        show(stack.last(), 0)
        savedInstanceState?.getString("studio")?.let { c -> StudioColors.parse(c)?.let { (screen as? StudioScreen)?.restore(it) } }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        stack.last().y = screen.scroll.scrollY
        out.putStringArray("stack", stack.map { it.cat?.id ?: "" }.toTypedArray()); out.putIntArray("ys", stack.map { it.y }.toIntArray())
        out.putInt("tab", lookTab); out.putBoolean("night", nightSlot); out.putString("query", query); out.putString("try", tryText)
        (screen as? StudioScreen)?.let { out.putString("studio", it.colors.save()) }
    }

    // ---------- window ----------

    @Suppress("DEPRECATION")
    private fun edgeToEdge() {
        window.statusBarColor = 0
        // Three-button navigation needs a backing; with gestures it is only the thin line.
        window.navigationBarColor = (ui.bg and 0xFFFFFF) or 0xD9000000.toInt()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        var f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (!ui.night) f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        window.decorView.systemUiVisibility = f
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        root.setOnApplyWindowInsetsListener { _, i -> applyInsets(i); i }
    }
    private var navBottom = 0

    /** The content is clear of the bars and the camera hole, scrolls under the navigation bar, and is never behind the keyboard. */
    @Suppress("DEPRECATION")
    private fun applyInsets(i: WindowInsets) {
        val ime: Int
        if (Build.VERSION.SDK_INT >= 30) {
            val b = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            ime = i.getInsets(WindowInsets.Type.ime()).bottom.let { if (it > b.bottom) it else 0 }
            navBottom = b.bottom; root.setPadding(b.left, b.top, b.right, ime)
        } else {
            // Before Android 11 the keyboard is part of the bottom inset.
            val bottom = i.systemWindowInsetBottom
            ime = if (bottom > i.stableInsetBottom + ui.dp(60)) bottom else 0
            navBottom = bottom; root.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, ime)
        }
        if (ime > 0) navBottom = 0
        if (::screen.isInitialized) screen.scroll.setPadding(0, 0, 0, navBottom)
    }

    private val cfg get() = resources.configuration
    fun wide() = cfg.screenWidthDp >= 600
    fun short() = cfg.isLandscapeShort
    /** Side margin; on wide screens the column stays a comfortable 640dp. */
    fun sidePad() = maxOf(ui.dp(16), (resources.displayMetrics.widthPixels - ui.dp(640)) / 2)
    /** Size of the fixed preview / of the big one on the home screen, compared to the real keyboard. */
    fun previewScale() = if (cfg.screenHeightDp < 700) 0.56f else 0.68f
    fun heroScale(): Float { val dm = resources.displayMetrics; return ((dm.widthPixels - 2 * sidePad() - ui.dp(32)).toFloat() / minOf(dm.widthPixels, dm.heightPixels)).coerceAtMost(0.86f) }
    /** With large text, things that stand side by side go one under the other. */
    fun bigText() = cfg.fontScale > 1.4f

    // ---------- moving between screens ----------

    private fun make(cat: Cat?): Screen = when (cat) {
        null -> HomeScreen(this); Cat.LOOK -> LookScreen(this); Cat.TYPING -> TypingScreen(this); Cat.WORDS -> WordsScreen(this)
        Cat.FEEL -> FeelScreen(this); Cat.CLIP -> ClipScreen(this); Cat.AI -> AiScreen(this); Cat.SHORTCUTS -> ShortcutsScreen(this)
        Cat.BACKUP -> BackupScreen(this); Cat.HELP -> HelpScreen(this); Cat.ABOUT -> AboutScreen(this); Cat.STUDIO -> StudioScreen(this)
        Cat.CHECK -> CheckScreen(this); Cat.NEW -> NewScreen(this); Cat.SEARCH -> SearchScreen(this)
        Cat.BAR -> BarScreen(this); Cat.FX -> FxScreen(this); Cat.ACCESS -> AccessScreen(this); Cat.MINE -> MineScreen(this)
    }

    /** [dir]: 1 = going in, -1 = going back, 0 = no transition. */
    private fun show(f: Frame, dir: Int) {
        val old = if (::screen.isInitialized) screen else null
        old?.onLeave()
        if (f.cat == null) nightSlot = activeNight()
        setupState = setupNow()
        val s = make(f.cat); screen = s
        val v = s.create()
        s.scroll.setPadding(0, 0, 0, navBottom)
        // Back to where the page was, before its first frame.
        if (f.y > 0) s.scroll.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(a: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) { s.scroll.scrollTo(0, f.y); s.scroll.removeOnLayoutChangeListener(this) }
        })
        // Leftovers of a transition that is still running.
        for (i in root.childCount - 1 downTo 0) root.getChildAt(i).let { if (it !== old?.view) { it.animate().cancel(); root.removeView(it) } }
        val o = old?.view
        if (o == null || dir == 0 || !ui.animate || root.width == 0) { root.removeAllViews(); root.addView(v, FrameLayout.LayoutParams(-1, -1)); return }
        // Right-to-left: deeper screens come from the left and leave to the left.
        val w = root.width * 0.14f
        o.animate().cancel(); o.translationX = 0f; o.alpha = 1f
        if (dir > 0) {
            root.addView(v, FrameLayout.LayoutParams(-1, -1)); v.translationX = -w; v.alpha = 0f
            v.animate().translationX(0f).alpha(1f).setDuration(210).setInterpolator(DecelerateInterpolator(1.8f)).withEndAction { root.removeView(o) }.start()
        } else {
            root.addView(v, 0, FrameLayout.LayoutParams(-1, -1))
            o.animate().translationX(-w).alpha(0f).setDuration(180).setInterpolator(DecelerateInterpolator(1.4f)).withEndAction { root.removeView(o) }.start()
        }
    }

    fun open(cat: Cat?) {
        commitFields()
        stack.last().y = screen.scroll.scrollY
        Frame(cat).let { stack += it; show(it, 1) }
    }

    /** Opens the screen of a search result and points at the setting. */
    fun goTo(e: Entry) {
        if (screen.cat != e.cat) { if (e.cat == Cat.LOOK) lookTab = e.tab; open(e.cat) }
        screen.openAt(e); screen.jump(e.key)
    }

    /** The arrow in the title bar: always one step up, also when the keyboard opened this screen directly. */
    fun back() { if (!screen.interceptBack()) leave() }

    fun leave() {
        commitFields()
        stack.removeAt(stack.size - 1)
        if (stack.isEmpty()) stack += Frame(null)
        show(stack.last(), -1)
    }

    @SuppressLint("MissingSuperCall") @Deprecated("plain Activity API")
    override fun onBackPressed() {
        if (screen.interceptBack()) return
        // Opened by the keyboard on one screen: "back" returns to the app the user came from.
        if (stack.size > 1) leave() else finish()
    }

    /** Fields that are saved when they lose focus are saved now, and the keyboard closes. */
    fun commitFields() {
        val f = currentFocus ?: return
        f.clearFocus()
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(root.windowToken, 0)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); intent = i }

    override fun onResume() {
        super.onResume()
        // Things may have changed outside: the keyboard was turned on, a permission was given, words were learned.
        if (screen.view.isLaidOut) screen.returned()
        intent?.getStringExtra("section")?.let { s -> intent.removeExtra("section"); openSection(s) }
    }

    /** "section" as sent by the keyboard ("ai", "clip", "mic") and by older versions of it. */
    fun openSection(s: String) {
        val (cat, key) = when (s) {
            "mic", "voice" -> Cat.FEEL to "voice"
            "theme" -> Cat.LOOK to null
            "credit" -> Cat.AI to s
            "setup", "stats" -> null to s
            "guide", "faults" -> Cat.HELP to s
            else -> (Cat.byId(s) ?: return) to null
        }
        commitFields(); stack.clear(); Frame(cat).let { stack += it; show(it, 0) }
        if (key != null) screen.jump(key)
        if (s == "mic") { micFromKeyboard = true; requestMic() }
    }

    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        // The system's "choose keyboard" dialog doesn't pause this screen; notice the choice when it closes.
        if (has && screen.cat == null && setupState != setupNow()) { setupState = setupNow(); screen.rebuild() }
    }

    override fun onPause() {
        super.onPause()
        currentFocus?.clearFocus() // saves fields that save on focus loss
    }

    override fun onDestroy() { super.onDestroy(); open = false; screen.onLeave(); ThemeMini.clear() }

    // ---------- used by the screens ----------

    private var lastToast: Toast? = null
    fun toast(s: String) { lastToast?.cancel(); lastToast = Toast.makeText(this, s, if (s.length > 40) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).also { it.show() } }

    fun version(): String = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (_: Exception) { "" }
    fun markNewsSeen() = prefs.sp.edit().putString("seen_version", version()).apply()

    private fun activeNight() = ui.night && prefs.nightThemeId.isNotEmpty()
    /** The theme being shown and changed: day or night, by [nightSlot]. */
    fun themeId() = if (nightSlot && prefs.nightThemeId.isNotEmpty()) prefs.nightThemeId else prefs.themeId
    fun theme(): KbTheme = Themes.withAccent(Themes.byId(this, themeId()), prefs.accentColor).let { if (prefs.contrast) Themes.strong(it) else it }
    fun pickTheme(id: String) { if (nightSlot) prefs.nightThemeId = id else prefs.themeId = id; if (BgImage.giveWay(this, prefs, id)) toast(BgImage.GAVE_WAY) }
    fun photo(): Bitmap? = if (prefs.bgImageOn && !prefs.contrast) picture() else null
    /** The saved photo, also while it is switched off. Read in the background the first time; the screen then shows it. */
    fun picture(): Bitmap? = BgImage.ready(this) { if (!isDestroyed) screen.returned() }

    private fun setupNow() = (if (isEnabledIme()) 1 else 0) + (if (isSelectedIme()) 2 else 0)
    fun isEnabledIme() = (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).enabledInputMethodList.any { it.packageName == packageName }
    fun isSelectedIme() = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true
    fun openImeList() = try { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) } catch (_: Exception) { toast("הגדרות הטלפון > ניהול כללי > רשימת מקלדות") }
    fun showImePicker() = (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()

    /** The keyboard's microphone key opened this screen. */
    private var micFromKeyboard = false
    fun requestMic() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
    }
    fun requestPhotos() = requestPermissions(arrayOf(Screenshots.permission()), REQ_PHOTOS)

    fun pickPhoto() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
        try { @Suppress("DEPRECATION") startActivityForResult(i, PICK_BG) } catch (_: Exception) { toast("אין אפליקציה לבחירת תמונות") }
    }

    fun saveBackup() = files(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain").putExtra(Intent.EXTRA_TITLE, AppBackup.name()), SAVE_BACKUP)
    fun openBackup() = files(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), OPEN_BACKUP)
    private fun files(i: Intent, code: Int) = try { @Suppress("DEPRECATION") startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE), code) } catch (_: Exception) { toast("אין בטלפון אפליקציה לבחירת קבצים") }
    private fun backup(save: Boolean, uri: Uri) {
        toast(if (save) "שומר…" else "משחזר…")
        val c = applicationContext
        Thread {
            val s = try {
                if (save) (c.contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException()).use { AppBackup.write(c, prefs, it) }.let { if (it == 0) "הגיבוי נשמר" else if (it == 1) "הגיבוי נשמר, עם אפליקציה אחת" else "הגיבוי נשמר, עם $it אפליקציות" }
                else AppBackup.told((c.contentResolver.openInputStream(uri) ?: throw java.io.IOException()).use { AppBackup.read(c, prefs, it) })
            } catch (_: Throwable) { if (save) "הגיבוי לא נשמר. אפשר לנסות מקום אחר" else "לא הצלחתי לקרוא את הקובץ" }
            runOnUiThread { toast(s); if (!isDestroyed) screen.returned() }
        }.start()
    }

    @Deprecated("plain Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if ((requestCode == SAVE_BACKUP || requestCode == OPEN_BACKUP) && resultCode == RESULT_OK) { backup(requestCode == SAVE_BACKUP, data?.data ?: return); return }
        if (requestCode == PICK_BG && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            if (savingBg) { toast("עדיין שומר את התמונה הקודמת…"); return }
            savingBg = true
            toast("טוען תמונה…")
            // Off the main thread: the picture may be large or come from the cloud.
            Thread {
                val ok = BgImage.save(this, uri)
                runOnUiThread {
                    if (ok) {
                        prefs.bgImageOn = true
                        BgImage.changed(prefs)
                        toast("התמונה נשמרה")
                    } else toast("לא הצלחתי לקרוא את התמונה")
                    savingBg = false
                    if (!isDestroyed) screen.returned()
                }
            }.start()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.isEmpty()) return // the question went away without an answer (the phone was turned)
        val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        when (requestCode) {
            REQ_MIC -> {
                if (granted && micFromKeyboard) { finish(); return } // straight back to the chat, where the keyboard starts listening
                if (granted) toast("המיקרופון אושר. אפשר לחזור למקלדת וללחוץ 🎤")
                micFromKeyboard = false
            }
            REQ_PHOTOS -> {
                prefs.clipScreenshots = granted
                toast(if (granted) "צילומי מסך יופיעו בלוח ההעתקה של המקלדת"
                    else "בלי גישה לתמונות אין צילומי מסך. אפשר לאשר בהגדרות הטלפון: אפליקציות > מקלדת שלי > הרשאות")
            }
        }
        screen.returned()
    }

    /** The checklist marks, notes and fault log as one text. Never includes typed text or keys. */
    fun report(): String {
        val sb = StringBuilder("דוח מקלדת שלי v${version().ifEmpty { "?" }} | ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE}\n")
        sb.append("ערכה: ${prefs.themeId} | שורת מספרים: ${prefs.numberRow} | החלקה: ${prefs.glide} | תיקון: ${prefs.autocorrect}\n\n")
        for ((id, title, _) in HelpData.CHECKS) {
            val st = prefs.sp.getInt("chk_$id", 0)
            sb.append(when (st) { 1 -> "✓ "; 2 -> "✗ "; else -> "– " }).append(title)
            prefs.sp.getString("chkn_$id", null)?.takeIf { st == 2 && it.isNotBlank() }?.let { sb.append(" — ").append(it) }
            sb.append('\n')
        }
        val log = CrashLog.read(this)
        sb.append("\nתקלות שנרשמו: ").append(if (log.isEmpty()) "אין" else "\n" + log.takeLast(6000))
        return sb.toString()
    }

    companion object {
        const val REQ_MIC = 7
        const val REQ_PHOTOS = 8
        const val PICK_BG = 11; const val SAVE_BACKUP = 12; const val OPEN_BACKUP = 13
        /** The settings are there (maybe behind another app). */
        var open = false; private set
    }
}
