package il.elharar.keyboard

import android.content.Context
import android.graphics.Typeface
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** One visual theme. Colors are ARGB ints. */
data class KbTheme(
    val id: String,
    val name: String,
    val bgTop: Int,
    val bgBottom: Int,
    val key: Int,
    val keyPressed: Int,
    val fnKey: Int,
    val label: Int,
    val fnLabel: Int,
    val hint: Int,
    val accent: Int,
    val accentLabel: Int,
    val keyShadow: Int,
    val keyStroke: Int = 0,
    val stripText: Int = label,
    val chipBg: Int = key,
    val light: Boolean = false,
    /** Font file inside assets/ (null = default UI font Heebo). */
    val fontAsset: String? = null,
    /** Absolute path of an external font (used only by the optional STaM theme). */
    val fontFile: String? = null,
    val labelScale: Float = 1f,
    /** Second color of the Enter / accent gradient (= [accent] for a flat accent). */
    val accent2: Int = accent,
    /** Id of the background art drawn by [ThemeArt], or null. */
    val art: String? = null,
    /** What the keys are made of ([KeyMaterials.STYLES]); null = the plain look. */
    val keyStyle: String? = null,
    /** Second color of the key material: grass, moss, gold corners. */
    val keyTrim: Int = accent,
    /** Colors of the letter keys, taken in turn; empty = made from [key]. */
    val tones: List<Int> = emptyList(),
    /** How strongly the picture is veiled behind the words of the strip (alpha of [bgTop]). */
    val veil: Int = 0xB4,
    /** Nobody looked at this theme before the user: its keys get an even patch behind the letter, whatever they are made of. */
    val calm: Boolean = false,
) {
    /** True when the theme uses a decorative font that "text as image" can render. */
    val hasDecorativeFont get() = fontAsset != null || fontFile != null
}

object Themes {
    const val DEFAULT_ID = "dark"
    const val STAM_ID = "stam"

    private fun c(hex: Long) = hex.toInt()

    val ALL: List<KbTheme> = listOf(
        KbTheme("dark", "כהה", c(0xFF1C2029), c(0xFF12141A), c(0xFF323743), c(0xFF4C5464), c(0xFF242933),
            c(0xFFF5F7FB), c(0xFFC9D0DC), c(0xFF949DAD), c(0xFF5A9BFF), c(0xFF08152B), c(0xFF07080B), accent2 = c(0xFF3FC3EE)),
        KbTheme("black", "שחור", c(0xFF000000), c(0xFF000000), c(0xFF1A1A1C), c(0xFF38383C), c(0xFF101012),
            c(0xFFFFFFFF), c(0xFFC2C2C6), c(0xFF8A8A90), c(0xFFFFFFFF), c(0xFF0A0A0B), c(0xFF000000), keyStroke = c(0xFF26262A),
            accent2 = c(0xFFC9CCD6)),
        KbTheme("blue", "כחול", c(0xFF0E3355), c(0xFF071B31), c(0xFF1D4A78), c(0xFF2F6BA6), c(0xFF123A60),
            c(0xFFEFF6FF), c(0xFFBCD2EA), c(0xFF8FB0D2), c(0xFF49B6FA), c(0xFF04203A), c(0xFF041222), accent2 = c(0xFF57DDD8)),
        KbTheme("light", "בהיר", c(0xFFF1F3F7), c(0xFFDFE3EA), c(0xFFFFFFFF), c(0xFFD3DAE6), c(0xFFD3D9E3),
            c(0xFF14171D), c(0xFF343A45), c(0xFF7D8491), c(0xFF2563EB), c(0xFFFFFFFF), c(0xFFAFB7C5), light = true, accent2 = c(0xFF0B6BBD)),
        // ---- themes with their own drawn scene ----
        KbTheme("jerusalem", "ירושלים בשקיעה", c(0xFF16254A), c(0xFF1E1424), c(0x9E4A2C3A), c(0xD98A4F42), c(0xA62C1B2C),
            c(0xFFFFF6EA), c(0xFFF7DDBE), c(0xFFD8AE8C), c(0xFFF3BC55), c(0xFF33190F), c(0x90140A14), keyStroke = c(0x2EFFD9A8),
            accent2 = c(0xFFE8854A), art = "jerusalem"),
        KbTheme("negev", "לילה בנגב", c(0xFF070D22), c(0xFF120E16), c(0x942B3656), c(0xD94F6290), c(0xA6192039),
            c(0xFFF6F3EC), c(0xFFDCD5C9), c(0xFFABA6A8), c(0xFFF0C987), c(0xFF2A1A10), c(0x99050710), keyStroke = c(0x24E8D9C0),
            accent2 = c(0xFFD98F62), art = "negev"),
        KbTheme("sea", "הים התיכון", c(0xFFFBEFD9), c(0xFF6CC0C8), c(0xC9FFFFFF), c(0xFFFFF1DC), c(0x8CE4F6F4),
            c(0xFF07303C), c(0xFF0B4350), c(0xFF3C7480), c(0xFFFF8A66), c(0xFF3A1206), c(0x5C2A8794), keyStroke = c(0x66FFFFFF), light = true,
            accent2 = c(0xFFFFB45E), art = "sea"),
        KbTheme("aurora", "זוהר צפוני", c(0xFF050D1A), c(0xFF050B10), c(0x8F16323A), c(0xD92C6B66), c(0x99091C24),
            c(0xFFEFFFFA), c(0xFFBDEBDC), c(0xFF86B8AE), c(0xFF4DEBAA), c(0xFF03231A), c(0x99020608), keyStroke = c(0x268CFFDA),
            accent2 = c(0xFF35C6E0), art = "aurora"),
        KbTheme("almond", "שקדייה פורחת", c(0xFFA9D8DC), c(0xFFCFE8E2), c(0xD6FFFFFF), c(0xFFFFDDE4), c(0xB8D9EEEC),
            c(0xFF3D2A2C), c(0xFF4A3A3E), c(0xFF8A6A70), c(0xFFB83A62), c(0xFFFFFFFF), c(0x5C5E9298), keyStroke = c(0x80FFFFFF), light = true, stripText = c(0xFF241516),
            accent2 = c(0xFFC24A56), art = "almond"),
        KbTheme("city", "תל אביב בלילה", c(0xFF050912), c(0xFF04070D), c(0x9C0D2734), c(0xD91F6472), c(0xA6071620),
            c(0xFFF0FEFF), c(0xFFA5EDF0), c(0xFF72AEB6), c(0xFF27E0E8), c(0xFF02242A), c(0x99010306), keyStroke = c(0x5227E0E8),
            accent2 = c(0xFF5AF2B4), art = "city"),
        KbTheme("topo", "מפת שבילים", c(0xFFEFE9D6), c(0xFFE2DAC0), c(0xD1FFFDF6), c(0xFFF6DEB8), c(0xBFE3DBBE),
            c(0xFF2E2A1C), c(0xFF463F2A), c(0xFF857650), c(0xFFC4431F), c(0xFFFFFFFF), c(0x66917C4C), keyStroke = c(0x38A8743F), light = true,
            accent2 = c(0xFFA84812), art = "topo"),
        KbTheme("mosaic", "פסיפס רימונים", c(0xFF123A66), c(0xFF0C2A50), c(0xB3174672), c(0xE62F78A0), c(0xB30B2647),
            c(0xFFF7FBFF), c(0xFFC9E4EC), c(0xFF9CC0D4), c(0xFFC93A3E), c(0xFFFFFFFF), c(0x99051226), keyStroke = c(0x4DC79A4B),
            accent2 = c(0xFFA82742), art = "mosaic"),
        KbTheme("wash", "צבעי מים", c(0xFFFBF8F1), c(0xFFF4EFE6), c(0xBFFFFFFF), c(0xFFFFFFFF), c(0x73FFFFFF),
            c(0xFF26303F), c(0xFF384456), c(0xFF6D7686), c(0xFF2B4C7E), c(0xFFFFFFFF), c(0x4D8A7F70), keyStroke = c(0x8CFFFFFF), light = true,
            accent2 = c(0xFF2F7486), art = "wash"),
        KbTheme("citrus", "תפוזי יפו", c(0xFFFFF3DA), c(0xFFFBE3B4), c(0xD6FFFEFA), c(0xFFFFE0AE), c(0xB8F1E4BC),
            c(0xFF33301A), c(0xFF44492A), c(0xFF847848), c(0xFFF28C1F), c(0xFF2E1703), c(0x66B08A45), keyStroke = c(0x66FFFFFF), light = true,
            accent2 = c(0xFFFFB636), art = "citrus"),
        // ---- plain ones ----
        KbTheme("sand_sea", "חול וים", c(0xFFF6ECDA), c(0xFFE6D2B0), c(0xFFFFFBF3), c(0xFFEBD8B4), c(0xFFDCC5A0),
            c(0xFF33281C), c(0xFF483823), c(0xFF8C7655), c(0xFF117180), c(0xFFFFFFFF), c(0xFFC3AB82), light = true, accent2 = c(0xFF17756C)),
        KbTheme("amoled_mint", "אמולד מנטה", c(0xFF000000), c(0xFF000000), c(0xFF0D1A16), c(0xFF1C4335), c(0xFF07110D),
            c(0xFFE0FFF4), c(0xFF7FE6C2), c(0xFF5BA188), c(0xFF2EE6A8), c(0xFF00150D), c(0xFF000000), keyStroke = c(0xFF1D4234),
            stripText = c(0xFF9FF5D6), accent2 = c(0xFF2FD0D6)),
        KbTheme("paper_ink", "נייר ודיו", c(0xFFF7F4ED), c(0xFFEBE4D5), c(0xFFFFFEFA), c(0xFFE4DCC9), c(0xFFE5DDCC),
            c(0xFF141C33), c(0xFF28324C), c(0xFF7E7766), c(0xFF18213A), c(0xFFFCFBF7), c(0xFFCBC2AD), keyStroke = c(0xFFDDD5C3),
            light = true, accent2 = c(0xFF2B3A63)),
        KbTheme("coffee", "קפה קלוי", c(0xFF33231A), c(0xFF1C120C), c(0xFF4A3527), c(0xFF6B4A35), c(0xFF38271C),
            c(0xFFFBEEDC), c(0xFFE0C5A2), c(0xFFB49676), c(0xFFDB9A58), c(0xFF24140A), c(0xFF100A06), accent2 = c(0xFFEFC083)),
        KbTheme("steel", "פלדה ואור", c(0xFF343C4A), c(0xFF1F242D), c(0xFF4B566A), c(0xFF6A7890), c(0xFF39424F),
            c(0xFFF3F6FA), c(0xFFCBD3E0), c(0xFFB9C3D3), c(0xFF9ADBEA), c(0xFF13202A), c(0xFF151920), keyStroke = c(0xFF5B667B), accent2 = c(0xFFD5EEF2)),
        KbTheme("rashi", "כתב רש\"י", c(0xFFF2E8D2), c(0xFFE2D1AD), c(0xFFFBF4E4), c(0xFFE8D7B3), c(0xFFDAC6A0),
            c(0xFF33240F), c(0xFF463216), c(0xFF8B744A), c(0xFF7A4E1E), c(0xFFFBF4E4), c(0xFFC3AD82), light = true,
            fontAsset = "fonts/rashi.ttf", labelScale = 1.08f, accent2 = c(0xFF8F5A22)),
        // Sephardic scribal script (Stam Sefarad CLM, Culmus, GPL v2 + font exception - see licenses/).
        KbTheme("stam_sefarad", "סת\"ם ספרדי", c(0xFFF0E5CC), c(0xFFDFCCA5), c(0xFFFBF4E2), c(0xFFE6D3AB), c(0xFFD9C397),
            c(0xFF14100A), c(0xFF2A2013), c(0xFF857148), c(0xFF6B4A1F), c(0xFFFAF2DE), c(0xFFBFA77A), light = true,
            fontAsset = "fonts/stam_sefarad.ttf", labelScale = 1.25f, accent2 = c(0xFF4A3112)),
        KbTheme("sunset", "שקיעה", c(0xFF2B2140), c(0xFF9C403C), c(0x2BFFE9DC), c(0x5CFFE9DC), c(0x17FFE9DC),
            c(0xFFFFFFFF), c(0xFFFFF4EE), c(0xFFFFDCCD), c(0xFFFFB84D), c(0xFF3A1A22), c(0x33140818), keyStroke = c(0x29FFE3D0), accent2 = c(0xFFFF8A5C)),
        KbTheme("pastel", "פסטל", c(0xFFFDF3F5), c(0xFFF0E4F3), c(0xFFFFFFFF), c(0xFFF9DDE8), c(0xFFEADDF1),
            c(0xFF43304A), c(0xFF5F4468), c(0xFF957C9B), c(0xFFF08FB2), c(0xFF43142A), c(0xFFDCC3DB), light = true, accent2 = c(0xFFF7B59B)),
        KbTheme("forest", "יער לילה", c(0xFF162C22), c(0xFF0A1510), c(0xFF234636), c(0xFF35644E), c(0xFF183226),
            c(0xFFEAF6EE), c(0xFFB1D5BE), c(0xFF83AD93), c(0xFF86D08A), c(0xFF0A1A10), c(0xFF050C08), accent2 = c(0xFFC5DC7C)),
        KbTheme("glass", "זכוכית", c(0xFF0C2438), c(0xFF0B1A2A), c(0x26FFFFFF), c(0x5CFFFFFF), c(0x12FFFFFF),
            c(0xFFFFFFFF), c(0xFFE2EEF6), c(0xFFC0D4E1), c(0xFFF2F8FC), c(0xFF0E2A40), c(0x40020A12), keyStroke = c(0x57FFFFFF),
            accent2 = c(0xFFBFE0EE), art = "orbs"),
    ) + ThemeWorlds.THEMES

    const val SYSTEM_ID = "system"

    /** Android 12+ "Material You": colors taken from the phone's wallpaper palette. */
    fun system(context: Context): KbTheme? {
        if (android.os.Build.VERSION.SDK_INT < 31) return null
        val r = context.resources
        fun col(id: Int) = r.getColor(id, null)
        val night = (r.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val a = android.R.color::class.java
        fun sys(name: String): Int = col(a.getField(name).getInt(null))
        return try {
            if (night) KbTheme(SYSTEM_ID, "צבעי המערכת", sys("system_neutral1_900"), sys("system_neutral1_900"), sys("system_neutral2_800"),
                sys("system_neutral2_600"), sys("system_neutral2_700"), sys("system_neutral1_50"), sys("system_accent2_100"),
                sys("system_neutral2_400"), sys("system_accent1_200"), sys("system_accent1_900"), sys("system_neutral1_1000"))
            else KbTheme(SYSTEM_ID, "צבעי המערכת", sys("system_neutral1_50"), sys("system_neutral2_100"), sys("system_neutral1_10"),
                sys("system_neutral2_200"), sys("system_accent2_100"), sys("system_neutral1_900"), sys("system_accent2_800"),
                sys("system_neutral2_500"), sys("system_accent1_600"), sys("system_neutral1_0"), sys("system_neutral2_300"), light = true)
        } catch (e: Exception) { null }
    }

    /** The theme with the user's chosen accent color (0 = keep the theme's own). */
    fun withAccent(t: KbTheme, accent: Int): KbTheme {
        if (accent == 0) return t
        val ink = Tint.inkOn(accent)
        return t.copy(accent = accent, accentLabel = ink, accent2 = accentPartner(accent, ink))
    }

    /** [t] in black and white with bordered keys, for whoever finds the usual colors hard to see. Its letters (Rashi, STaM) and accent stay. */
    fun strong(t: KbTheme): KbTheme {
        val black = 0xFF000000.toInt(); val white = 0xFFFFFFFF.toInt()
        val ink = if (t.light) black else white; val paper = if (t.light) white else black
        val soft = Tint.mix(ink, paper, 0.15f)
        val accent = Tint.readable(Tint.solid(t.accent), paper, 4.5f)
        return t.copy(bgTop = if (t.light) 0xFFE4E4E4.toInt() else black, bgBottom = if (t.light) 0xFFE4E4E4.toInt() else black,
            key = if (t.light) white else 0xFF141414.toInt(), keyPressed = if (t.light) 0xFFFFD84D.toInt() else 0xFF6B5200.toInt(),
            fnKey = if (t.light) 0xFFCFCFCF.toInt() else 0xFF2E2E2E.toInt(), label = ink, fnLabel = ink, hint = soft,
            accent = accent, accentLabel = if (Tint.contrast(white, accent) >= Tint.contrast(black, accent)) white else black, accent2 = accent,
            keyShadow = if (t.light) 0xFF5A5A5A.toInt() else black, keyStroke = if (t.light) 0xFF5A5A5A.toInt() else 0xFF9A9A9A.toInt(),
            stripText = ink, chipBg = if (t.light) white else 0xFF141414.toInt(), art = null, keyStyle = null)
    }

    /** A neighboring hue for the end of the accent gradient, on which [ink] is still readable. */
    private fun accentPartner(accent: Int, ink: Int): Int {
        val far = Tint.shift(accent, if (Tint.lum(accent) > 0.35f) 22f else -18f, 1f, if (Tint.lum(ink) > 0.5f) 0.94f else 1.08f)
        var k = 1f
        while (k > 0f) { val a2 = Tint.mix(accent, far, k); if (Tint.contrast(ink, a2) >= min(4.5f, Tint.contrast(ink, accent))) return a2; k -= 0.2f }
        return accent
    }

    const val CUSTOM_ID = "custom"

    /**
     * The user's own theme: three colors picked by hand, everything else derived so that it is always readable
     * (labels at least 4.5:1 on their key, hints 3:1), whatever was picked. A key color of middling brightness, on which
     * neither black nor white reads well, is moved slightly to the nearer side.
     */
    fun makeCustom(bg: Int, key: Int, accent: Int): KbTheme {
        val b = Tint.solid(bg); val k = Tint.workable(Tint.solid(key)); val ac = Tint.workable(Tint.solid(accent))
        val light = Tint.lum(b) > 0.30f
        val shade = if (light) c(0xFF000000) else c(0xFFFFFFFF)
        val fn = Tint.workable(Tint.mix(k, b, 0.5f).let { if (Tint.contrast(it, b) < 1.05f) Tint.mix(it, shade, 0.08f) else it })
        // The label carries a breath of the background's color, unless the key is a difficult mid tone.
        val label = Tint.readable(Tint.mix(Tint.inkOn(k), b, 0.10f), k, 7f)
        val ink = Tint.inkOn(ac)
        val top = Tint.mix(b, c(0xFFFFFFFF), if (light) 0.18f else 0.05f)
        return KbTheme(CUSTOM_ID, "הערכה שלי", top, Tint.mix(b, c(0xFF000000), if (light) 0.05f else 0.18f),
            k, Tint.mix(k, ac, 0.32f), fn, label, Tint.readable(Tint.mix(Tint.inkOn(fn), b, 0.14f), fn, 5.8f),
            Tint.readable(Tint.mix(label, k, 0.38f), k, 3.8f), ac, ink, Tint.mix(b, c(0xFF000000), if (light) 0.22f else 0.6f),
            // Keys in (almost) the background's color still need an edge.
            keyStroke = if (Tint.contrast(k, b) < 1.12f) Tint.mix(k, shade, 0.16f) else 0,
            stripText = Tint.readable(Tint.mix(Tint.inkOn(top), b, 0.08f), top, 5.5f), light = light, accent2 = accentPartner(ac, ink))
    }

    /** Reads "background,key,accent" (ARGB numbers, as saved in prefs.customTheme); null if there is no valid theme. */
    fun parseCustom(raw: String): KbTheme? {
        val v = raw.split(',').map { it.trim().toLongOrNull()?.toInt() ?: return null }
        return if (v.size == 3) makeCustom(v[0], v[1], v[2]) else null
    }

    fun formatCustom(bg: Int, key: Int, accent: Int) = "$bg,$key,$accent"

    val ACCENTS = listOf(0, c(0xFF2F6BFF), c(0xFF1C8C9C), c(0xFF2EB872), c(0xFFFFB347), c(0xFFFF7A3D), c(0xFFE5484D), c(0xFFFF5FA2), c(0xFF8B5CF6))

    /** External font path for the optional STaM theme. Never bundled (licensing undecided). */
    fun stamFontFile(context: Context): File? = context.getExternalFilesDir(null)?.let { File(it, "fonts/stam.ttf") }

    fun available(context: Context): List<KbTheme> {
        val f = stamFontFile(context)
        val base = listOfNotNull(parseCustom(Prefs(context).customTheme)) + AiThemes.all(context) + listOfNotNull(system(context)) + ALL
        return if (f != null && f.isFile && f.length() > 1000) base + KbTheme(
            STAM_ID, "קלף סת\"ם", c(0xFFEADCBF), c(0xFFDCC9A2), c(0xFFF6EBD3), c(0xFFDFCCA4), c(0xFFD3BD93),
            c(0xFF120D06), c(0xFF2A1F10), c(0xFF8F7A55), c(0xFF2A1F10), c(0xFFF6EBD3), c(0xFFC2AA7E), light = true,
            fontFile = f.absolutePath, labelScale = 1.1f,
        ) else base
    }

    fun isNight(context: Context) = (context.resources.configuration.uiMode and
        android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES

    /** The theme to show now: the night theme while the phone is in dark mode, if one is set. */
    fun current(context: Context, day: String, night: String): KbTheme =
        byId(context, if (night.isNotEmpty() && isNight(context)) night else day)

    fun byId(context: Context, id: String): KbTheme = available(context).firstOrNull { it.id == id } ?: ALL[0]

    private val cache = HashMap<String, Typeface>()

    /** UI font (Heebo) used for key labels when the theme has no decorative font. */
    fun uiFont(context: Context): Typeface = load(context, "fonts/heebo.ttf", null) ?: Typeface.DEFAULT

    private var heeboKeys: Typeface? = null

    /** The letters on the keys: the user's [KeyFonts] choice, or Heebo a bit firmer (500) than the UI text. */
    fun keyFont(context: Context, id: String = Prefs(context).keyFont): Typeface {
        if (!Prefs(context).boldLabels) return lightKeyFont(context, id)
        return boldKeys.getOrPut(id) {
            if (id.isEmpty() || KeyFonts.ALL.none { it.id == id && it.asset != null }) Draw.weight(context, 800)
            else Typeface.create(lightKeyFont(context, id), Typeface.BOLD)
        }
    }
    private val boldKeys = java.util.concurrent.ConcurrentHashMap<String, Typeface>()

    private fun lightKeyFont(context: Context, id: String): Typeface {
        val asset = if (id.isEmpty()) null else KeyFonts.ALL.firstOrNull { it.id == id }?.asset
        if (asset != null) load(context, asset, null)?.let { return it }
        heeboKeys?.let { return it }
        val tf = try {
            Typeface.Builder(context.assets, "fonts/heebo.ttf").setFontVariationSettings("'wght' 500").build()
        } catch (e: Exception) { null } ?: uiFont(context)
        heeboKeys = tf
        return tf
    }

    /** Letters of theme [t]: its own script (Rashi, STaM) always wins over the user's font choice. */
    fun labelFont(context: Context, t: KbTheme): Typeface = when {
        t.fontFile != null -> load(context, null, t.fontFile) ?: uiFont(context)
        t.fontAsset != null -> load(context, t.fontAsset, null) ?: uiFont(context)
        else -> keyFont(context)
    }

    @Synchronized
    private fun load(context: Context, asset: String?, file: String?): Typeface? {
        val key = asset ?: file ?: return null
        cache[key]?.let { return it }
        val tf = try {
            if (asset != null) Typeface.createFromAsset(context.assets, asset) else Typeface.createFromFile(file)
        } catch (e: Exception) { null }
        if (tf != null) cache[key] = tf
        return tf
    }
}

/** Small color math: contrast (WCAG), mixing and hue shifts. Pure Kotlin, no allocation. */
object Tint {
    fun alpha(c: Int, a: Int) = (c and 0x00ffffff) or (a shl 24)
    fun solid(c: Int) = c or (0xff shl 24)

    /** [a] to [b] by [t], alpha included. */
    fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun ch(sh: Int): Int { val x = a ushr sh and 0xff; val y = b ushr sh and 0xff; return (x + (y - x) * k + 0.5f).toInt() }
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun lin(v: Int): Float { val s = v / 255f; return if (s <= 0.03928f) s / 12.92f else ((s + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat() }
    fun lum(c: Int) = 0.2126f * lin(c shr 16 and 0xff) + 0.7152f * lin(c shr 8 and 0xff) + 0.0722f * lin(c and 0xff)
    fun contrast(a: Int, b: Int): Float { val x = lum(a); val y = lum(b); return (max(x, y) + 0.05f) / (min(x, y) + 0.05f) }

    /** White or near-black, for text on [bg]: white as long as it is properly readable. */
    fun inkOn(bg: Int): Int {
        val white = 0xFFFFFFFF.toInt(); val dark = 0xFF1A1A1A.toInt()
        val w = contrast(white, bg)
        if (w >= 4.49f) return white // the default accent blue is at 4.499
        if (contrast(dark, bg) >= 4.5f) return dark
        return if (w > contrast(0xFF000000.toInt(), bg)) white else 0xFF000000.toInt()
    }

    /** [bg] itself if text can be clearly readable on it (with a margin for the key's shading), or the nearest shade where it can. */
    fun workable(bg: Int): Int {
        val white = 0xFFFFFFFF.toInt(); val black = 0xFF000000.toInt()
        val dark = contrast(white, bg) >= contrast(0xFF1A1A1A.toInt(), bg)
        var k = 0f
        while (k < 1f) { val c = mix(bg, if (dark) black else white, k); if (contrast(if (dark) white else 0xFF1A1A1A.toInt(), c) >= 5.4f) return c; k += 0.03f }
        return bg
    }

    /** [fg] pushed towards white or black until it has [want]:1 on [bg] (or as much as is possible there). */
    fun readable(fg: Int, bg: Int, want: Float): Int {
        val end = if (contrast(0xFFFFFFFF.toInt(), bg) > contrast(0xFF000000.toInt(), bg)) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        var k = 0f
        while (k < 1f) { val c = mix(fg, end, k); if (contrast(c, bg) >= want) return c; k += 0.1f }
        return end
    }

    /** Hue turned by [deg], saturation and value multiplied. */
    fun shift(c: Int, deg: Float, sat: Float, value: Float): Int {
        val r = (c shr 16 and 0xff) / 255f; val g = (c shr 8 and 0xff) / 255f; val b = (c and 0xff) / 255f
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b)); val d = mx - mn
        var h = when { d == 0f -> 0f; mx == r -> 60f * ((g - b) / d); mx == g -> 60f * ((b - r) / d + 2); else -> 60f * ((r - g) / d + 4) } + deg
        h = ((h % 360f) + 360f) % 360f
        val s = (if (mx == 0f) 0f else d / mx) * sat; val v = min(1f, mx * value)
        fun f(n: Float): Int { val k = (n + h / 60f) % 6f; return ((v - v * s.coerceIn(0f, 1f) * max(0f, min(k, min(4 - k, 1f)))) * 255 + 0.5f).toInt() }
        return (c and (0xff shl 24)) or (f(5f) shl 16) or (f(3f) shl 8) or f(1f)
    }
}
