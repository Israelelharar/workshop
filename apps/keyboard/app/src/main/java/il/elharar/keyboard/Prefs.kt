package il.elharar.keyboard

import android.content.Context
import android.content.SharedPreferences

/** All user settings in one place. Defaults follow the product spec (AI off, clipboard history opt-in). */
class Prefs(context: Context) {
    val sp: SharedPreferences = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun b(k: String, d: Boolean) = sp.getBoolean(k, d)
    private fun i(k: String, d: Int) = sp.getInt(k, d)
    private fun s(k: String, d: String) = sp.getString(k, d) ?: d

    var themeId get() = s("theme", Themes.DEFAULT_ID); set(v) = sp.edit().putString("theme", v).apply()
    /** Theme used while the phone is in dark mode ("" = same as the day theme). */
    var nightThemeId get() = s("night_theme", ""); set(v) = sp.edit().putString("night_theme", v).apply()
    /** Use the user's photo (files/keyboard_bg.jpg) as the keyboard background. */
    var bgImageOn get() = b("bg_image", false); set(v) = sp.edit().putBoolean("bg_image", v).apply()
    /** Letter size on keys in percent (90 / 100 / 115 / 130). */
    var labelSizePct get() = i("label_size", 100); set(v) = sp.edit().putInt("label_size", v).apply()
    /** Heavier letters on the keys. */
    var boldLabels get() = b("bold_labels", false); set(v) = sp.edit().putBoolean("bold_labels", v).apply()
    /** Black and white with clear key borders, whatever the theme is ([Themes.strong]). */
    var contrast get() = b("contrast", false); set(v) = sp.edit().putBoolean("contrast", v).apply()
    /** Larger suggestions, toolbar icons and panels. */
    var bigStrip get() = b("big_strip", false); set(v) = sp.edit().putBoolean("big_strip", v).apply()
    /** The buttons of the toolbar in their order ([Toolbar]); "" = the usual ones. */
    var toolbar get() = s("toolbar", ""); set(v) = sp.edit().putString("toolbar", v).apply()
    /** A microphone beside the suggestions, whenever no word is being typed. */
    var micStrip get() = b("mic_strip", true); set(v) = sp.edit().putBoolean("mic_strip", v).apply()
    /** Pictures that look like photographs, by Google, paid by the user's own Google key ([PhotoFeature]). */
    var photoAi get() = b("photo_ai", false); set(v) = sp.edit().putBoolean("photo_ai", v).apply()
    /** The microphone goes on listening after each sentence, until it is quiet or the user stops it. */
    var voiceLong get() = b("voice_long", true); set(v) = sp.edit().putBoolean("voice_long", v).apply()

    /** Dictation: "פסיק" and "שורה חדשה" are written as signs ([Spoken]). */
    var voiceMarks get() = b("voice_marks", true); set(v) = sp.edit().putBoolean("voice_marks", v).apply()

    /**
     * "Large and clear" in one tap. What it changed is remembered in "easy_was", and turning it off puts that back - except
     * for what the user has changed by hand since.
     */
    var easy: Boolean
        get() = sp.contains("easy_was")
        set(on) {
            if (on == easy) return
            val e = sp.edit()
            if (on) {
                e.putString("easy_was", EASY.keys.joinToString(";") { k -> "$k=" + (sp.all[k] ?: "") })
                for ((k, v) in EASY) if (v is Int) e.putInt(k, v) else e.putBoolean(k, v as Boolean)
            } else {
                for (p in s("easy_was", "").split(';')) {
                    val k = p.substringBefore('='); val was = p.substringAfter('='); val set = EASY[k] ?: continue
                    if (sp.all[k] != set) continue
                    when { was.isEmpty() -> e.remove(k); set is Int -> was.toIntOrNull()?.let { e.putInt(k, it) }; else -> e.putBoolean(k, was == "true") }
                }
                e.remove("easy_was")
            }
            e.apply()
        }

    /** Key shape: "soft" (default rounded), "round" (pill / circle), "square", "drop" (deep 3D key). */
    var keyShape get() = s("key_shape", "soft"); set(v) = sp.edit().putString("key_shape", v).apply()
    /** Letter font on the keys: a [KeyFonts] id ("" = Heebo). Themes with their own script (Rashi, STaM) keep it. */
    var keyFont get() = s("key_font", ""); set(v) = sp.edit().putString("key_font", v).apply()
    /** Drawn background art of the themes that have one. */
    var artOn get() = b("theme_art", true); set(v) = sp.edit().putBoolean("theme_art", v).apply()
    /** Key and panel animations (always off when the phone's animations are off). */
    var animations get() = b("animations", true); set(v) = sp.edit().putBoolean("animations", v).apply()
    /** The user's own theme: "background,key,accent" as ARGB ints; "" = none yet. */
    /** Themes made from a description, see [AiThemes]. */
    var aiThemes get() = s("ai_themes", ""); set(v) = sp.edit().putString("ai_themes", v).apply()
    var customTheme get() = s("custom_theme", ""); set(v) = sp.edit().putString("custom_theme", v).apply()
    var borderless get() = b("borderless", false); set(v) = sp.edit().putBoolean("borderless", v).apply()
    var accentColor get() = i("accent", 0); set(v) = sp.edit().putInt("accent", v).apply()
    var heightPercent get() = i("height_pct", 100); set(v) = sp.edit().putInt("height_pct", v).apply()
    /** One-handed keyboard: 0 = full width, 1 = narrowed to the right side, 2 = to the left side. */
    var oneHand get() = i("one_hand", 0); set(v) = sp.edit().putInt("one_hand", v).apply()
    /** Hebrew backspace: true = end of top row, false = end of third row. */
    var deleteTop get() = b("delete_top", true); set(v) = sp.edit().putBoolean("delete_top", v).apply()
    /** How many of [Discover] were seen. */
    var discovered get() = i("discovered", 0); set(v) = sp.edit().putInt("discovered", v).apply()
    var tipsShown get() = i("tips_shown", 0); set(v) = sp.edit().putInt("tips_shown", v).apply()
    var spaceSwipeLang get() = b("space_swipe_lang", false); set(v) = sp.edit().putBoolean("space_swipe_lang", v).apply()
    /** With a decorative-font theme (Rashi): show the live preview + "send as image" bar. */
    var fontSend get() = b("font_send", true); set(v) = sp.edit().putBoolean("font_send", v).apply()
    var numberRow get() = b("number_row", true); set(v) = sp.edit().putBoolean("number_row", v).apply()
    var vibrate get() = b("vibrate", true); set(v) = sp.edit().putBoolean("vibrate", v).apply()
    /** 1 = light tick, 2 = click, 3 = strong. */
    var vibrateLevel get() = i("vibrate_level", 1); set(v) = sp.edit().putInt("vibrate_level", v).apply()
    var sound get() = b("sound", false); set(v) = sp.edit().putBoolean("sound", v).apply()
    var soundVolume get() = i("sound_volume", 45); set(v) = sp.edit().putInt("sound_volume", v).apply()
    /** Which sound: a [SoundPacks] id. */
    var soundPack get() = s("sound_pack", KeySound.CLICK); set(v) = sp.edit().putString("sound_pack", v).apply()
    /** How the vibration feels ([KeyVibe]); "" = the usual one. */
    var vibrateFeel get() = s("vibrate_feel", ""); set(v) = sp.edit().putString("vibrate_feel", v).apply()
    /** The effect at the finger: an [Fx] id, "theme" (the one that fits the theme, none for plain ones) or "none". */
    var keyFx get() = s("key_fx", Fx.THEME); set(v) = sp.edit().putString("key_fx", v).apply()
    /** The wave of Enter, the emoji of a finished word, 100 words in a day. */
    var fxMoments get() = b("fx_moments", true); set(v) = sp.edit().putBoolean("fx_moments", v).apply()
    /** The companion at the edge of the strip: a [Buddies] id, "" = none. */
    var buddy get() = s("buddy", ""); set(v) = sp.edit().putString("buddy", v).apply()
    var popupPreview get() = b("popup_preview", true); set(v) = sp.edit().putBoolean("popup_preview", v).apply()
    var longPressMs get() = i("long_press_ms", 320); set(v) = sp.edit().putInt("long_press_ms", v).apply()
    var keyHints get() = b("key_hints", true); set(v) = sp.edit().putBoolean("key_hints", v).apply()

    var suggestions get() = b("suggestions", true); set(v) = sp.edit().putBoolean("suggestions", v).apply()
    var learnWords get() = b("learn_words", true); set(v) = sp.edit().putBoolean("learn_words", v).apply()
    /** Learn where the user's fingers land on each key (see TouchModel). Needs [learnWords]; off = forgotten. */
    var learnAim get() = b("learn_aim", true); set(v) = sp.edit().putBoolean("learn_aim", v).apply()
    var builtinDict get() = b("builtin_dict", true); set(v) = sp.edit().putBoolean("builtin_dict", v).apply()
    var autocorrect get() = b("autocorrect", true); set(v) = sp.edit().putBoolean("autocorrect", v).apply()
    /** "ajyu" -> "שלום": offer what a word typed in the wrong language was meant to be ([WrongLang]). */
    var wrongLang get() = b("wrong_lang", true); set(v) = sp.edit().putBoolean("wrong_lang", v).apply()
    var autoCap get() = b("auto_cap", true); set(v) = sp.edit().putBoolean("auto_cap", v).apply()
    var doubleSpacePeriod get() = b("double_space", true); set(v) = sp.edit().putBoolean("double_space", v).apply()
    var glide get() = b("glide", true); set(v) = sp.edit().putBoolean("glide", v).apply()
    var glideTrail get() = b("glide_trail", true); set(v) = sp.edit().putBoolean("glide_trail", v).apply()
    var clipboardHistory get() = b("clip_history", false); set(v) = sp.edit().putBoolean("clip_history", v).apply()
    /** Offer recent screenshots in the clipboard panel (opt-in; needs photo access). */
    var clipScreenshots get() = b("clip_shots", false); set(v) = sp.edit().putBoolean("clip_shots", v).apply()

    /** Private mode: nothing is learned or saved while on. */
    var incognito get() = b("incognito", false); set(v) = sp.edit().putBoolean("incognito", v).apply()
    var lastLang get() = s("last_lang", "he"); set(v) = sp.edit().putString("last_lang", v).apply()

    /** The user was told once that speech goes through the phone's (online) speech service. */
    var voiceToldOnline get() = b("voice_told", false); set(v) = sp.edit().putBoolean("voice_told", v).apply()
    /** Languages the phone can't recognize by itself (found out by trying), as "he,en". */
    var voiceOnline get() = s("voice_online", ""); set(v) = sp.edit().putString("voice_online", v).apply()

    var aiEnabled get() = b("ai_enabled", false); set(v) = sp.edit().putBoolean("ai_enabled", v).apply()
    var aiProvider get() = s("ai_provider", AiProvider.GEMINI); set(v) = sp.edit().putString("ai_provider", v).apply()
    var geminiModel get() = s("gemini_model", AiModels.GEMINI[0].id); set(v) = sp.edit().putString("gemini_model", v).apply()
    var claudeModel get() = s("claude_model", AiModels.CLAUDE[0].id); set(v) = sp.edit().putString("claude_model", v).apply()
    var openaiBaseUrl get() = s("openai_base", "https://api.groq.com/openai/v1"); set(v) = sp.edit().putString("openai_base", v).apply()
    var openaiModel get() = s("openai_model", AiModels.GROQ[0].id); set(v) = sp.edit().putString("openai_model", v).apply()
    var styleProfile get() = s("style_profile", ""); set(v) = sp.edit().putString("style_profile", v).apply()
    /** The language the AI speaks to the user in: "he" or "en". Texts that are rewritten, and replies to others, keep their own. */
    var answerLang get() = s("answer_lang", "he"); set(v) = sp.edit().putString("answer_lang", v).apply()
    var translateTarget get() = s("translate_target", "en"); set(v) = sp.edit().putString("translate_target", v).apply()
    /** Provider name for which the live-translate disclosure was accepted; empty = never. */
    var translateDisclosureFor get() = s("translate_ok_for", ""); set(v) = sp.edit().putString("translate_ok_for", v).apply()

    /** The user's own AI buttons, as JSON ([MyActions]). */
    var myActions get() = s("my_actions", ""); set(v) = sp.edit().putString("my_actions", v).apply()
    /** The last style chosen for a drawing ([DrawStyle]). */
    var drawStyle get() = s("draw_style", ""); set(v) = sp.edit().putString("draw_style", v).apply()

    /** Shortcuts stored as lines "trigger\u0001expansion". */
    var shortcutsRaw get() = s("shortcuts", ""); set(v) = sp.edit().putString("shortcuts", v).apply()

    fun shortcuts(): Map<String, String> = parseShortcuts(shortcutsRaw)
    fun saveShortcuts(m: Map<String, String>) { shortcutsRaw = formatShortcuts(m) }

    companion object {
        private val EASY = linkedMapOf<String, Any>("height_pct" to 120, "label_size" to 130, "bold_labels" to true, "contrast" to true,
            "big_strip" to true, "long_press_ms" to 450, "popup_preview" to true)

        fun parseShortcuts(raw: String): Map<String, String> {
            val m = LinkedHashMap<String, String>()
            raw.split('\n').forEach { line ->
                val p = line.split('\u0001', limit = 2)
                if (p.size == 2 && p[0].isNotBlank()) m[p[0]] = p[1].replace('\u0002', '\n')
            }
            return m
        }
        fun formatShortcuts(m: Map<String, String>): String =
            m.entries.joinToString("\n") { it.key.trim() + "\u0001" + it.value.replace('\n', '\u0002') }
    }
}
