package il.elharar.keyboard

/**
 * What nobody would look for in a keyboard. Each is offered once, in the empty strip of one of the first openings:
 * a tap goes there, typing or the x puts it away, and it does not come back.
 */
enum class Discover(val text: String, val icon: String) {
    WORLDS("עולמות מצוירים למקלדת · לבחור", "palette"),
    MAKE("מדבקות, תמונות וברכות · לראות", "sticker"),
    APPS("קניות, משחק ועוד אפליקציות קטנות", "app");

    companion object {
        /** The next one that was not seen yet; null = nothing to offer. */
        fun next(p: Prefs, theme: KbTheme): Discover? {
            if (!left(p)) return null
            val i = p.discovered
            // Who already has a drawn world found them alone.
            return values().getOrNull(if (i == WORLDS.ordinal && ThemeWorlds.THEMES.any { it.id == theme.id }) i + 1 else i)
        }
        fun left(p: Prefs) = p.tipsShown < OFF && p.discovered < values().size
        fun seen(p: Prefs, d: Discover) { if (p.discovered <= d.ordinal) p.discovered = d.ordinal + 1 }
        /** Tips are turned off. */
        private const val OFF = 99
    }
}
