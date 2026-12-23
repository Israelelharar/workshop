package il.elharar.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import java.text.BreakIterator

object TextTools {
    /** Number of UTF-16 units of the last user-perceived character (emoji, flag, letter+niqqud). */
    fun lastGraphemeLength(text: CharSequence): Int {
        if (text.isEmpty()) return 0
        val s = text.toString()
        val it = BreakIterator.getCharacterInstance()
        it.setText(s)
        val end = it.last()
        val start = it.previous()
        return if (start == BreakIterator.DONE) s.length else end - start
    }

    /** [out] with the spaces and line breaks [src] starts and ends with (a language model drops them, and words would stick together). */
    fun withEdgesOf(src: String, out: String) = if (src.isBlank()) out else
        src.takeWhile { it.isWhitespace() } + out.trim() + src.takeLastWhile { it.isWhitespace() }

    /** True when the window looks cut in the middle of a grapheme and needs a bigger read. */
    fun graphemeFillsWindow(text: CharSequence) = text.isNotEmpty() && lastGraphemeLength(text) == text.length && text.length > 2

    private fun isWordChar(c: Char) = Character.isLetter(c) || Character.getType(c) == Character.NON_SPACING_MARK.toInt()
    private fun isInnerMark(c: Char) = c == '\'' || c == '"' || c == '׳' || c == '״' || c == '’'

    /** The word fragment directly before the cursor ("" if the cursor is not right after a word). */
    fun wordBefore(text: CharSequence): String {
        var i = text.length
        while (i > 0) {
            val c = text[i - 1]
            if (isWordChar(c)) { i--; continue }
            // apostrophe / geresh inside a word: צ'יפס, don't, צה"ל
            if (isInnerMark(c) && i - 2 >= 0 && isWordChar(text[i - 2]) && i < text.length) { i--; continue }
            break
        }
        return text.substring(i)
    }

    /** The complete word before [text]'s trailing separator, e.g. "hello" in "say hello ". */
    fun previousWord(text: CharSequence): String? {
        var end = text.length
        while (end > 0 && !isWordChar(text[end - 1])) {
            if (text[end - 1] == '\n' || text[end - 1] == '.' || text[end - 1] == '?' || text[end - 1] == '!') return null
            end--
        }
        val w = wordBefore(text.subSequence(0, end))
        return w.ifEmpty { null }
    }

    /** The two complete words before the cursor's word (older, newer), [NextWords.START] where a sentence starts. */
    fun previousWords(text: CharSequence): Pair<String?, String> {
        val p = previousWord(text) ?: return null to NextWords.START
        val before = text.subSequence(0, text.toString().lastIndexOf(p))
        return (previousWord(before) ?: NextWords.START) to p
    }

    /** Is [word], at the end of [before], a piece of an address, a tag, or stuck to a number ("name@gmial", "ynet.co", "#tag", "5pm")? */
    fun inAddress(before: CharSequence, word: String): Boolean {
        var i = before.length - word.length
        val end = i
        while (i > 0 && !before[i - 1].isWhitespace()) i--
        if (i == end) return false
        val head = before.subSequence(i, end)
        if (head.any { it in "@#/\\_=&%~" } || head.last().isDigit()) return true
        return head.last() in ".:" && head.length > 1 && head[head.length - 2].let { it.isDigit() || it in 'a'..'z' || it in 'A'..'Z' } && word.none { isHebrew(it) }
    }

    fun isHebrew(c: Char) = c in '\u0590'..'\u05FF'
    fun containsHebrew(s: CharSequence) = s.any { isHebrew(it) }

    /** Sentence start for auto-capitalization (English). */
    fun atSentenceStart(before: CharSequence): Boolean {
        val t = before.trimEnd(' ')
        if (t.isEmpty()) return true
        val last = t.last()
        return (last == '.' || last == '!' || last == '?' || last == '\n') && (before.length > t.length || last == '\n')
    }
}

/**
 * Sensitive fields: passwords, fields that ask for no suggestions, and fields that ask for no personalized learning.
 * In these fields the keyboard does no suggestions, learning, undo, clipboard history, autocorrect, shortcuts,
 * microphone, live translate, or AI.
 */
object FieldGate {
    fun isSensitive(info: EditorInfo?): Boolean {
        if (info == null) return false
        return isSensitive(info.inputType, info.imeOptions)
    }

    fun isSensitive(inputType: Int, imeOptions: Int): Boolean {
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        if (cls == InputType.TYPE_CLASS_TEXT) {
            if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) return true
            if (inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0) return true
        }
        if (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) return true
        if (imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0) return true
        return false
    }

    fun isPassword(info: EditorInfo?): Boolean {
        if (info == null) return false
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val v = info.inputType and InputType.TYPE_MASK_VARIATION
        return (cls == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
    }

    fun fieldKind(info: EditorInfo?): FieldKind {
        if (info == null) return FieldKind.TEXT
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        return when (cls) {
            InputType.TYPE_CLASS_NUMBER -> FieldKind.NUMBER
            InputType.TYPE_CLASS_PHONE -> FieldKind.PHONE
            InputType.TYPE_CLASS_DATETIME -> FieldKind.NUMBER
            InputType.TYPE_CLASS_TEXT -> when (variation) {
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> FieldKind.EMAIL
                InputType.TYPE_TEXT_VARIATION_URI -> FieldKind.URL
                else -> FieldKind.TEXT
            }
            else -> FieldKind.TEXT
        }
    }

    /** Fields where predictive features are pointless (emails, URLs, passwords). */
    fun wantsSuggestions(info: EditorInfo?): Boolean {
        if (info == null) return true
        val k = fieldKind(info)
        return k == FieldKind.TEXT && !isSensitive(info)
    }
}

/**
 * Undo for changes made by the keyboard itself (deletions and replacements), in the current field only.
 * Each entry says: [inserted] (may be empty) now sits just before the cursor where [deleted] used to be.
 */
class UndoBuffer(private val max: Int = 30) {
    data class Entry(val deleted: String, val inserted: String = "")

    private val stack = ArrayDeque<Entry>()
    private var merging = false

    /** Record text the keyboard just deleted (left of cursor). Consecutive single deletions merge. */
    fun recordDelete(deleted: String, mergeable: Boolean) {
        if (deleted.isEmpty()) return
        val top = stack.lastOrNull()
        if (mergeable && merging && top != null && top.inserted.isEmpty()) {
            stack.removeLast(); stack.addLast(Entry(deleted + top.deleted))
        } else push(Entry(deleted))
        merging = mergeable
    }

    fun recordReplace(old: String, new: String) { if (old != new) { push(Entry(old, new)); merging = false } }

    private fun push(e: Entry) { stack.addLast(e); if (stack.size > max) stack.removeFirst() }

    /** The keyboard put [text] back right after deleting it: forget that deletion (the newest one is in front). */
    fun unrecordDelete(text: String) {
        val top = stack.lastOrNull() ?: return
        if (top.inserted.isNotEmpty() || !top.deleted.startsWith(text)) return
        stack.removeLast()
        if (top.deleted.length > text.length) stack.addLast(Entry(top.deleted.substring(text.length)))
    }

    /** What was left before the cursor after the last deletion. */
    private var left: String? = null
    /** Call before a deletion with the text before the cursor, and after it with what is left: only neighbors merge. */
    fun deletingAt(before: CharSequence) { left?.let { l -> val n = minOf(l.length, before.length); if (l.takeLast(n) != before.toString().takeLast(n)) merging = false } }
    fun deletedTo(rest: CharSequence) { left = rest.toString() }

    /** Typing anything else ends the current merge group. */
    fun breakMerge() { merging = false }
    fun pop(): Entry? { merging = false; return stack.removeLastOrNull() }
    fun canUndo() = stack.isNotEmpty()
    fun clear() { stack.clear(); merging = false; left = null }
}

/**
 * "Special letters" (experimental): swaps some Hebrew letters for look-alike characters from other Unicode blocks,
 * so the text looks "styled" without a font. Each converted word is wrapped in RLO…PDF and followed by RLM,
 * so it still reads right-to-left. The mapping was chosen independently by shape; letters without a convincing
 * look-alike stay as they are. Fully reversible.
 */
object Babel {
    const val RLO = '\u202E'
    const val PDF = '\u202C'
    const val RLM = '\u200F'

    val MAP: Map<Char, String> = linkedMapOf(
        'א' to "ℵ", 'ב' to "ℶ", 'ג' to "ℷ", 'ד' to "ℸ", 'ח' to "П", 'ט' to "ပ", 'כ' to "Ɔ", 'ם' to "ㅁ",
        'ן' to "ӏ", 'ס' to "ơ", 'ע' to "ɣ", 'ק' to "ρ", 'ר' to "ᒣ", 'ש' to "ϣ", 'ת' to "ກ",
    )
    private val REVERSE: Map<String, Char> = MAP.entries.associate { it.value to it.key }

    fun encode(text: String): String {
        val sb = StringBuilder()
        // The look-alikes are left-to-right characters; an RLM first keeps the whole line right-to-left
        // (otherwise punctuation like "?" jumps to the wrong side in apps that guess direction from the text).
        if (TextTools.containsHebrew(text)) sb.append(RLM) // our marker; decode() removes exactly this one
        var i = 0
        while (i < text.length) {
            if (!TextTools.isHebrew(text[i])) { sb.append(text[i]); i++; continue }
            var j = i
            while (j < text.length && (TextTools.isHebrew(text[j]) || text[j] == '\'' || text[j] == '"')) j++
            val word = text.substring(i, j)
            sb.append(RLO)
            for (c in word) sb.append(MAP[c] ?: c.toString())
            sb.append(PDF).append(RLM)
            i = j
        }
        return sb.toString()
    }

    fun decode(text: String): String {
        val sb = StringBuilder()
        // encode() adds one leading RLM to any text it converts; drop it so the round trip is exact.
        var i = if (text.startsWith(RLM) && isEncoded(text)) 1 else 0
        while (i < text.length) {
            val c = text[i]
            if (c == RLO) {
                val end = text.indexOf(PDF, i + 1).let { if (it < 0) text.length else it }
                val inner = text.substring(i + 1, end)
                var k = 0
                while (k < inner.length) {
                    val cp = inner.codePointAt(k)
                    val s = String(Character.toChars(cp))
                    sb.append(REVERSE[s] ?: s)
                    k += Character.charCount(cp)
                }
                i = end + 1
                if (i < text.length && text[i] == RLM) i++
            } else { sb.append(c); i++ }
        }
        return sb.toString()
    }

    fun isEncoded(text: String) = text.indexOf(RLO) >= 0
}
