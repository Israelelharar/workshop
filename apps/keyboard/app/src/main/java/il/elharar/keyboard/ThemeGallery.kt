package il.elharar.keyboard

/** The themes in groups, for the keyboard's own list and for the settings. */
internal object ThemeGroups {
    const val MINE = "שלי"; const val WORLDS = "עולמות"; const val ISRAEL = "ישראל"; const val CLEAN = "נקי"; const val SCRIPT = "כתב מיוחד"
    val ORDER = listOf(WORLDS, ISRAEL, CLEAN, SCRIPT, MINE)
    private val israel = setOf("jerusalem", "negev", "sea", "almond", "city", "topo", "mosaic", "citrus", "sand_sea")

    fun of(t: KbTheme) = when {
        t.id == Themes.CUSTOM_ID || AiThemes.isAi(t.id) -> MINE
        t.hasDecorativeFont -> SCRIPT
        t.id in israel -> ISRAEL
        t.keyStyle != null || t.id == "aurora" || t.id == "wash" -> WORLDS
        else -> CLEAN
    }
    fun sorted(all: List<KbTheme>): List<Pair<String, List<KbTheme>>> { val m = all.groupBy(::of); return ORDER.mapNotNull { g -> m[g]?.let { l -> g to l.sortedBy { it.keyStyle == null } } } }
}

/** The keyboard's list of themes. */
internal class ThemeGallery(private val host: KeyboardHost, private val refresh: () -> Unit) {
    private var only: String? = null
    private var deleting: String? = null
    private var last: String? = null

    fun panel(maker: ThemeMakerPanel?): List<PanelEl> {
        val l = ArrayList<PanelEl>(); val groups = ThemeGroups.sorted(Themes.available(host.context)); val now = host.theme.id
        val gone = deleting?.let { id -> AiThemes.all(host.context).firstOrNull { it.id == id } }
        if (gone != null) {
            l += PanelEl.Title("למחוק את \"${gone.name}\"?", "palette"); l += PanelEl.Body("אי אפשר להחזיר עיצוב שנמחק.")
            l += PanelEl.ThemeCard(gone, false) {}
            l += PanelEl.Btn("כן, למחוק", "trash", BarStyle.CHIP_ACCENT, footer = true) { deleting = null; val was = gone.id == now; AiThemes.delete(host.context, gone.id); if (was) host.useTheme(null) else refresh() }
            l += PanelEl.Btn("ביטול", "close", footer = true) { deleting = null; refresh() }
            return l
        }
        deleting = null
        // A theme that was just made: shown with its name and delete buttons.
        if (last != null && last != now && AiThemes.isAi(now)) only = ThemeGroups.MINE
        last = now
        if (groups.none { it.first == only }) only = null
        l += PanelEl.Title("ערכת נושא", "palette", btn = PanelEl.Btn("עוד הגדרות מראה", "settings", look = PanelEl.Look.LINK) { host.openSettings("theme") })
        if (maker != null && !host.sensitive && host.ai.isReady()) l += PanelEl.Btn("עיצוב לפי תיאור", "design", BarStyle.CHIP_ACCENT, full = true, ai = true) { maker.show() }
        for (g in listOf<String?>(null) + groups.map { it.first }) l += PanelEl.Btn(g ?: "הכל", style = if (g == only) BarStyle.CHIP_ACCENT else BarStyle.CHIP) { only = g; refresh() }
        for ((g, themes) in groups) {
            if (only != null && g != only) continue
            if (only == null) l += PanelEl.Title(g)
            for (t in themes) l += PanelEl.ThemeCard(t, t.id == now) { host.useTheme(t.id) }
            if (g == ThemeGroups.MINE && AiThemes.isAi(now) && !host.sensitive) {
                l += PanelEl.Btn("שינוי השם", "fix") { host.ask(Prompt("שם חדש לעיצוב", "שמירה", "palette", host.theme.name, onCancel = refresh) { AiThemes.rename(host.context, now, it); host.useTheme(now) }) }
                l += PanelEl.Btn("מחיקה", "trash") { deleting = now; refresh() }
            }
        }
        return l
    }
}
