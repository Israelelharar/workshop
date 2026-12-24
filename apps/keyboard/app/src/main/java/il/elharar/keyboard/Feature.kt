package il.elharar.keyboard

import android.content.Context
import java.io.File

/** A line the user writes on the strip with the keyboard's own keys (nothing goes to the field), e.g. what to draw. */
class Prompt(val hint: String, val button: String, val icon: String, val start: String = "", val onCancel: (() -> Unit)? = null, val onDone: (String) -> Unit)

/** What a [Feature] may ask of the keyboard. Everything here is on the main thread. */
interface KeyboardHost {
    val context: Context
    val prefs: Prefs
    val theme: KbTheme
    val ai: AiClient
    /** A password or another private field: no feature is offered and nothing is sent. */
    val sensitive: Boolean
    /** For [AiClient.make]: the last check right before something is sent. */
    fun mayCreate(): Boolean
    /** Shows the panel of [f]; also when something in it changed. If the user has gone elsewhere, only the next opening shows it ([refresh]). */
    fun open(f: Feature)
    /** Redraws the panel of [f] if it is the one on the screen. */
    fun refresh(f: Feature)
    fun keys()
    fun ask(p: Prompt)
    fun toast(s: String)
    /** Puts a picture (a file in cacheDir/images, see [ImageProvider]) in the chat, or opens the share window if the app takes none. True = went straight in. */
    fun sendPicture(f: File, mime: String, desc: String): Boolean
    /** Writes [s] at the cursor, with undo. */
    fun insert(s: String)
    /** The text the user marked, or all of the field. "" in a private field. */
    fun fieldText(): String
    fun copy(s: String)
    fun openSettings(section: String)

    // ---- for features that work on the text ----
    /** What is in the field now, to put an answer in its place later. null = private, or the app doesn't answer. */
    fun field(): MyKeyboardService.Snapshot?
    /** True while [s] belongs to the field the keyboard is in now. */
    fun here(s: MyKeyboardService.Snapshot): Boolean
    /**
     * Puts [text] in place of [over] (if the text is another one by now the user is asked; undo works; it checks that the app
     * really took it), or beside the cursor when [over] is null. True = done, the keys are back. [again]: the "try again" of the
     * question that may be shown.
     */
    fun put(text: String, over: MyKeyboardService.Snapshot?, title: String, icon: String, again: () -> Unit): Boolean
    /** The last copied text; "" = none, null = it is a password or a key. */
    fun copied(): String?

    // ---- pictures the user may pick (Screenshots.kt) ----
    /** The copied picture ([Shot.takenMs] = 0) and the last screenshots. */
    fun pictures(): List<Shot>
    /** Looks for new screenshots; the open panel is refreshed. */
    fun findPictures()
    fun shotsAllowed(): Boolean
    fun thumb(s: Shot): android.graphics.Bitmap?
    /** Slow: only inside [work]. */
    fun readPicture(s: Shot): ByteArray?
    /** Runs [slow] off the main thread and [done] on it. */
    fun <T> work(slow: () -> T?, done: (T?) -> Unit)
    /** The kinds of pictures the field takes, in its own words (e.g. "image/webp.wasticker"); empty = none. */
    val pictureTypes: List<String> get() = emptyList()
    /** Pictures the keyboard already knows: the copied one and, if the user turned that on, recent screenshots. A null bitmap is on its way. */
    fun recentPictures(): List<Pair<Shot, android.graphics.Bitmap?>> = emptyList()
    /** Copies [s] into cacheDir/images; null = it can't be read. */
    fun copyPicture(s: Shot, done: (File?) -> Unit) = done(null)
    /** Puts on a theme (at night the night theme, if there is one) and redraws; null = the chosen one was just deleted. */
    fun useTheme(id: String?)
}

/** A tool with a panel of its own, kept out of the service. Listed in [Features.all]. */
abstract class Feature(protected val host: KeyboardHost) {
    abstract val id: String
    /** Its buttons in the "יצירה" group of the tools panel (a LINK stands beside the group's title). Not asked for in private fields. */
    abstract fun tiles(): List<PanelEl.Btn>
    /** It works on words: its buttons stand among the AI actions and not under "יצירה". */
    open val onText = false
    abstract fun panel(): List<PanelEl>
    /** The keyboard goes away or memory is short: drop bitmaps that can be made again. */
    open fun trim() {}
    /** The text or the marking in the field changed while the panel is open. */
    open fun fieldChanged() {}
}

object Features {
    fun all(h: KeyboardHost): List<Feature> { val see = SeeFeature(h); return listOf(MagicFeature(h, see), see, DrawFeature(h), AppsFeature(h), ThemeMakerPanel(h), PhotoFeature(h)) }
}
