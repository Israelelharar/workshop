package il.elharar.keyboard

import android.content.Context
import android.util.Base64
import java.io.File

/**
 * Backup of what the keyboard learned + shortcuts + the user's own AI buttons, as plain text the user can save anywhere they like
 * (for example before reinstalling). Nothing is uploaded by the app.
 */
object Backup {
    const val HEADER = "MYKEYBOARD-BACKUP v1"

    fun dictFile(ctx: Context) = File(ctx.filesDir, "user_words.txt")

    fun export(ctx: Context, prefs: Prefs): String {
        val words = UserDictionary(dictFile(ctx)).exportText()
        val sc = Base64.encodeToString(prefs.shortcutsRaw.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val mine = prefs.myActions.let { if (it.isEmpty()) "" else "buttons\t" + Base64.encodeToString(it.toByteArray(Charsets.UTF_8), Base64.NO_WRAP) + "\n" }
        return "$HEADER\nshortcuts\t$sc\ntheme\t${prefs.themeId}\n$mine$words"
    }

    /** Returns (words merged, shortcuts merged) or null if [text] is not a backup. */
    fun import(ctx: Context, prefs: Prefs, text: String): Pair<Int, Int>? {
        if (!text.trimStart().startsWith(HEADER)) return null
        val ud = UserDictionary(dictFile(ctx))
        val n = ud.importText(text)
        ud.save()
        var sc = 0
        text.lineSequence().firstOrNull { it.startsWith("shortcuts\t") }?.let { line ->
            val raw = try { String(Base64.decode(line.substringAfter('\t'), Base64.NO_WRAP), Charsets.UTF_8) } catch (_: Exception) { "" }
            val incoming = Prefs.parseShortcuts(raw)
            val merged = LinkedHashMap(prefs.shortcuts()); merged.putAll(incoming)
            sc = incoming.size
            prefs.saveShortcuts(merged)
        }
        text.lineSequence().firstOrNull { it.startsWith("buttons\t") }?.let { line ->
            try { MyActions.merge(prefs, String(Base64.decode(line.substringAfter('\t'), Base64.NO_WRAP), Charsets.UTF_8)) } catch (_: Exception) { }
        }
        dictChanged(prefs)
        return n to sc
    }

    /** Tells a running keyboard to re-read the learned-words file. */
    fun dictChanged(prefs: Prefs) = prefs.sp.edit().putLong("dict_version", System.nanoTime()).apply()
}
