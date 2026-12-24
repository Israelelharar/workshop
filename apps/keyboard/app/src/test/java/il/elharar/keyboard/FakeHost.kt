package il.elharar.keyboard

import java.io.File

/** A keyboard for tests of one [Feature]: remembers what was asked of it. */
open class FakeHost(override val context: android.content.Context) : KeyboardHost {
    override val prefs = Prefs(context); override val theme = Themes.ALL[0]; override val ai = AiClient(prefs, SecureStore(context))
    override var sensitive = false; var sent: File? = null; var shown: List<PanelEl> = emptyList(); var prompt: Prompt? = null
    override fun mayCreate() = !sensitive
    override fun open(f: Feature) { shown = f.panel() }
    override fun refresh(f: Feature) { shown = f.panel() }
    override fun keys() {}
    override fun ask(p: Prompt) { prompt = p }
    override fun toast(s: String) {}
    override fun sendPicture(f: File, mime: String, desc: String): Boolean { sent = f; return true }
    override fun insert(s: String) {}
    override fun fieldText() = ""
    override fun copy(s: String) {}
    override fun openSettings(section: String) {}
    fun tap(l: String) = shown.filterIsInstance<PanelEl.Btn>().first { it.label == l }.action()
    fun has(l: String) = shown.any { it is PanelEl.Btn && it.label == l }
    override fun field(): MyKeyboardService.Snapshot? = null
    override fun here(s: MyKeyboardService.Snapshot) = true
    override fun put(text: String, over: MyKeyboardService.Snapshot?, title: String, icon: String, again: () -> Unit) = true
    override fun useTheme(id: String?) {}
    override fun copied(): String? = ""
    override fun pictures(): List<Shot> = emptyList()
    override fun findPictures() {}
    override fun shotsAllowed() = false
    override fun thumb(s: Shot): android.graphics.Bitmap? = null
    override fun readPicture(s: Shot): ByteArray? = null
    override fun <T> work(slow: () -> T?, done: (T?) -> Unit) = done(slow())
}
