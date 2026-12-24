package il.elharar.keyboard

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout

/** Told by [KeyboardView] where a finger landed (an interface and not a lambda, which would box the numbers). */
interface KeyTouch { fun touch(kb: KeyboardView, kg: KeyGeom, x: Float, y: Float) }

/** Ways a key press can feel. "" = as it always was. */
object KeyVibe {
    val ALL = listOf("" to "רגיל", "soft" to "רך", "crisp" to "חד", "double" to "כפול", "type" to "מכונת כתיבה")

    /** The effects for a letter, space, delete and enter. [level] 1..3. */
    fun effects(v: Vibrator, feel: String, level: Int): Array<VibrationEffect> {
        val q = Build.VERSION.SDK_INT >= 29; val amp = v.hasAmplitudeControl(); val l = level.coerceIn(1, 3)
        fun shot(ms: Long, a: Int) = VibrationEffect.createOneShot(ms, if (amp) (a * (0.5f + 0.25f * l)).toInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE)
        fun waves(ms: LongArray, a: IntArray) = if (amp) VibrationEffect.createWaveform(ms, IntArray(a.size) { (a[it] * (0.5f + 0.25f * l)).toInt().coerceIn(0, 255) }, -1) else VibrationEffect.createWaveform(ms, -1)
        fun ready(id: Int) = if (q) VibrationEffect.createPredefined(id) else null
        fun all(e: VibrationEffect) = arrayOf(e, e, e, e)
        return when (feel) {
            // Weak and a little longer; a phone with only on and off gets its own light tick.
            "soft" -> if (amp) arrayOf(shot(14, 70), shot(18, 80), shot(14, 70), shot(22, 95)) else all(ready(VibrationEffect.EFFECT_TICK) ?: shot(7, 0))
            "crisp" -> if (q) { val k = ready(if (l == 1) VibrationEffect.EFFECT_TICK else VibrationEffect.EFFECT_CLICK)!!; arrayOf(k, ready(VibrationEffect.EFFECT_CLICK)!!, k, ready(VibrationEffect.EFFECT_HEAVY_CLICK)!!) } else arrayOf(shot(5, 255), shot(8, 255), shot(5, 255), shot(12, 255))
            "double" -> waves(longArrayOf(0, 8, 32, 6), intArrayOf(0, 200, 0, 120)).let { arrayOf(it, it, it, waves(longArrayOf(0, 10, 34, 12), intArrayOf(0, 180, 0, 255))) }
            // The type bar, the space bar, the ratchet back, and the carriage running to the start of the line.
            "type" -> arrayOf(ready(VibrationEffect.EFFECT_CLICK) ?: shot(8, 220), shot(14, 150), waves(longArrayOf(0, 5, 18, 5), intArrayOf(0, 140, 0, 180)),
                waves(longArrayOf(0, 5, 13, 5, 13, 5, 13, 5, 16, 16), intArrayOf(0, 80, 0, 100, 0, 120, 0, 140, 0, 255)))
            else -> all(when {
                level <= 1 -> ready(VibrationEffect.EFFECT_TICK) ?: VibrationEffect.createOneShot(8, VibrationEffect.DEFAULT_AMPLITUDE)
                level == 2 -> ready(VibrationEffect.EFFECT_CLICK) ?: VibrationEffect.createOneShot(14, VibrationEffect.DEFAULT_AMPLITUDE)
                else -> VibrationEffect.createOneShot(26, 255)
            })
        }
    }

    /**
     * "Touch" vibrations are muted when the phone's touch-vibration setting is off; the user turned vibration on in the
     * keyboard, so in that case ([asTouch] false) it is a plain vibration that still plays.
     */
    fun play(v: Vibrator, e: VibrationEffect, asTouch: Boolean) = try { if (Build.VERSION.SDK_INT >= 33 && asTouch) v.vibrate(e, touch as android.os.VibrationAttributes) else v.vibrate(e) } catch (_: Exception) { }
    private val touch: Any? by lazy { if (Build.VERSION.SDK_INT >= 33) android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_TOUCH) else null }
    fun touchHaptics(c: Context) = try { android.provider.Settings.System.getInt(c.contentResolver, android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0 } catch (_: Exception) { true }

    fun kind(k: Key) = when (k.code) { Codes.SPACE -> 1; Codes.DELETE -> 2; Codes.ENTER -> 3; else -> 0 }
}

/**
 * What answers a key press besides the text: vibration, sound, the effects over the keys and the companion. It is told that
 * something happened, not what was written. Everything that can be worked out ahead is ([apply]), so a press costs next to nothing.
 */
class KeyFeel(private val ctx: Context, private val prefs: Prefs) : KeyTouch {
    private val vibrator = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    private var sound: KeySound? = null
    private var soundFailed = false
    private var effects: Array<VibrationEffect>? = null; private var effectsFor = ""
    private var asTouch = true
    private var vibrate = true; private var sounds = false; private var volume = 0f

    private var layer: FxLayer? = null
    private var bar: TopBar? = null; private var keys: KeyboardView? = null; private var box: FrameLayout? = null
    var buddy: BuddyView? = null; private set
    private var theme: KbTheme = Themes.ALL[0]
    /** A private field: no effects (on a filmed screen they would show which key was pressed), one plain click for every key. */
    private var secret = false
    private var moments = false
    private val days = DayWords(prefs)
    internal fun layerForTest() = layer
    internal fun soundForTest() = sound

    /** Returns [bar] in a frame in which the companion has a place of its own. */
    fun attach(kb: KeyboardView, bar: TopBar): View {
        buddy = null; keys = kb; kb.touchFx = this; this.bar = bar
        return FrameLayout(ctx).also { it.addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)); box = it }
    }
    /** Lays the effects over what [root] holds so far. */
    fun layerOn(root: FrameLayout) { layer = FxLayer(ctx).also { root.addView(it, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) } }

    /** The settings, the theme or the field changed. [t] is the theme on the screen. */
    fun apply(t: KbTheme, secret: Boolean) {
        theme = t; this.secret = secret
        vibrate = prefs.vibrate; sounds = prefs.sound; volume = prefs.soundVolume / 100f
        val v = vibrator
        if (vibrate && v != null) { val key = prefs.vibrateFeel + prefs.vibrateLevel; if (key != effectsFor || effects == null) try { effects = KeyVibe.effects(v, prefs.vibrateFeel, prefs.vibrateLevel); effectsFor = key } catch (_: Exception) { effects = null }; asTouch = KeyVibe.touchHaptics(ctx) }
        if (sounds && sound == null && !soundFailed) sound = try { KeySound(ctx) } catch (_: Exception) { soundFailed = true; null }
        if (sounds) sound?.use(prefs.soundPack, withPlain = secret)

        val l = layer ?: return
        // Nothing chosen: nothing more is asked of the phone while the keyboard opens.
        val wanted = Fx.resolve(prefs.keyFx.let { if (it == Fx.THEME && prefs.contrast) Fx.NONE else it }, t)
        val motion = (wanted >= 0 || prefs.buddy.isNotEmpty()) && moves(ctx, prefs)
        // High contrast is for whoever finds the screen hard to read: there only an effect the user picked himself.
        val fx = if (!motion || secret) -1 else wanted
        l.fx.setup(fx, t); l.fresh()
        moments = motion && !secret && prefs.fxMoments && (fx >= 0 || prefs.buddy.isNotEmpty())
        val on = fx >= 0 || moments
        if (!on) l.stop()
        l.visibility = if (on) View.VISIBLE else View.GONE
        placeBuddy(motion)
    }

    private fun placeBuddy(motion: Boolean) {
        val b = box ?: return; val strip = bar ?: return; val id = prefs.buddy.takeIf { i -> Buddies.ALL.any { it.id == i } }
        if (id == null) { buddy?.let { it.pause(); b.removeView(it) }; buddy = null; strip.inset = 0; return }
        val w = (WIDTH_DP * ctx.resources.displayMetrics.density).toInt()
        val v = buddy ?: BuddyView(ctx).also { buddy = it; b.addView(it, FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT)) }
        strip.inset = w; v.who = id; v.moves = motion; v.shy = secret; v.isHapticFeedbackEnabled = prefs.vibrate
    }

    fun soundReady() = !sounds || sound?.ready != false

    // ---------------- keys ----------------

    /** The finger is down: what is felt and heard. */
    fun press(key: Key) {
        val k = KeyVibe.kind(key)
        if (vibrate) { val v = vibrator; val e = effects; if (v != null && e != null) KeyVibe.play(v, e[k], asTouch) }
        if (sounds) sound?.play(k, volume, secret)
    }

    /** And what is seen. */
    override fun touch(kb: KeyboardView, kg: KeyGeom, x: Float, y: Float) {
        if (secret) return
        val l = layer ?: return; val now = SystemClock.uptimeMillis()
        val b = buddy
        if (b != null) { val s = box!!; b.key(l.offsetX(kb) + x - l.offsetX(s) - b.left - b.width / 2f, l.offsetY(kb) + y - l.offsetY(s) - b.height / 2f) }
        if (l.visibility != View.VISIBLE) return
        val enter = kg.key.code == Codes.ENTER; val fx = l.fx
        if (fx.effect < 0 && !(enter && moments)) return
        val ox = l.offsetX(kb); val oy = l.offsetY(kb)
        if (enter && moments) fx.wave(kb.keys, ox, oy, x + ox, y + oy, kb.width * if (kb.enterIcon == "enter") 0.6f else 1.05f, now)
        fx.press(x + ox, y + oy, min(kg.rect.height(), kg.rect.width()) / 2, now, if (enter) 1.45f else 1f)
        l.invalidate()
    }
    private fun min(a: Float, b: Float) = if (a < b) a else b

    /** Delete is being held: [count] repeats so far. */
    fun deleting(count: Int) { if (count == 9) buddy?.fright() }

    // ---------------- moments ----------------

    /** The app emptied the field, or Enter sent the message. */
    fun sent() { if (!secret) buddy?.party() }

    /** A word was finished. */
    fun word() {
        if (secret || !days.count()) return
        buddy?.party()
        val l = layer ?: return; val s = bar ?: return
        if (!moments || l.width == 0) return
        l.fx.party("${DayWords.GOAL} מילים היום", l.offsetX(s), l.offsetY(s), (s.width - s.inset).toFloat(), s.height.toFloat(), Draw.medium(ctx), theme, SystemClock.uptimeMillis()); l.invalidate()
    }

    /** [word] was just finished: if there is an emoji for it, it floats up from the space bar. Looked up on the phone, nothing is kept. */
    fun finished(word: String) {
        val l = layer ?: return; val kb = keys ?: return
        if (!moments || secret || l.width == 0 || word.length > 20) return
        val e = SmartChips.emojiFor(word) ?: return
        val space = kb.keys.firstOrNull { it.key.code == Codes.SPACE } ?: return
        l.fx.emoji(e, l.offsetX(kb) + space.rect.centerX(), l.offsetY(kb) + space.rect.top, SystemClock.uptimeMillis()); l.invalidate()
    }

    private var heardSince = 0L
    /** Words arrive from the microphone ([on]), or it was closed. */
    fun dictation(on: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (!on) { heardSince = 0L; buddy?.dance(false); return }
        if (heardSince == 0L) heardSince = now
        if (now - heardSince > LONG_TALK_MS) buddy?.dance(true)
    }

    // ---------------- life ----------------

    fun show() { buddy?.resume() }
    /** The keyboard goes away: nothing goes on behind it. */
    fun hide() { layer?.stop(); buddy?.pause(); heardSince = 0L; days.save() }
    fun release() { hide(); sound?.release(); sound = null }

    companion object {
        /** The companion's place at the end of the strip. */
        const val WIDTH_DP = 44
        private const val LONG_TALK_MS = 4000L
        /** Motion is wanted: not switched off in the keyboard or in the phone, and the battery is not being saved. */
        fun moves(c: Context, p: Prefs) = p.animations && android.animation.ValueAnimator.areAnimatorsEnabled() && !saving(c)
        fun saving(c: Context) = try { (c.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true } catch (_: Exception) { false }
    }
}

/** How many words were written today: a number and a date, kept only for the small celebration at [GOAL]. */
class DayWords(private val prefs: Prefs, private val today: () -> Long = { System.currentTimeMillis().let { (it + java.util.TimeZone.getDefault().getOffset(it)) / 86_400_000L } }) {
    private var day = -1L; private var n = 0; private var dirty = false
    /** True once a day, for the word that reaches the goal. Nothing is counted in private mode. */
    fun count(): Boolean {
        if (prefs.incognito) return false
        val d = today()
        if (d != day) { day = d; n = if (prefs.sp.getLong("st_day", -1L) == d) prefs.sp.getInt("st_day_words", 0) else 0 }
        n++; dirty = true
        return n == GOAL
    }
    fun save() { if (dirty) { dirty = false; prefs.sp.edit().putLong("st_day", day).putInt("st_day_words", n).apply() } }
    companion object { const val GOAL = 100 }
}
