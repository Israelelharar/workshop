package il.elharar.keyboard

/**
 * WhatsApp-style formatting of plain text: *bold*, _italic_, ~strike~, ```mono```, lists and quotes.
 * Pure text in, one [Edit] out - the caller applies it to the field and records it for undo.
 */
object TextFormat {
    enum class Mark(val s: String, val label: String, val icon: String) {
        BOLD("*", "מודגש", "bold"), ITALIC("_", "נטוי", "italic"), STRIKE("~", "קו חוצה", "strike"), MONO("```", "רוחב קבוע", "mono")
    }
    enum class Line(val label: String, val icon: String) {
        BULLET("רשימה", "bullets"), NUMBER("רשימה ממוספרת", "numbers"), QUOTE("ציטוט", "quote")
    }

    /**
     * Replace the selection together with [delBefore] characters before it and [delAfter] after it ([old]) by [new],
     * then select [selStart]..[selEnd] inside it.
     */
    data class Edit(val delBefore: Int, val delAfter: Int, val old: String, val new: String, val selStart: Int, val selEnd: Int)

    /** A piece of text with the marks around it, outermost first. */
    private class Piece(val from: Int, val to: Int, val coreFrom: Int, val coreTo: Int, val marks: List<Mark>)

    private fun has(s: String, at: Int, m: String) = at >= 0 && s.startsWith(m, at)

    /** Finds the marks around [from]..[to]: those inside its edges and those right outside it. */
    private fun piece(s: String, from: Int, to: Int): Piece {
        var a = from; var b = to
        val marks = ArrayList<Mark>()
        // Longest first, so ``` is never read as something else.
        while (true) {
            val m = Mark.values().sortedByDescending { it.s.length }.firstOrNull { b - a >= 2 * it.s.length && has(s, a, it.s) && has(s, b - it.s.length, it.s) } ?: break
            // "**" around nothing is an empty pair; a lone run like "***" is not formatting of a mark by itself.
            a += m.s.length; b -= m.s.length; marks += m
        }
        var o = from; var p = to
        while (true) {
            val m = Mark.values().sortedByDescending { it.s.length }.firstOrNull { has(s, o - it.s.length, it.s) && has(s, p, it.s) } ?: break
            o -= m.s.length; p += m.s.length; marks.add(0, m)
        }
        return Piece(o, p, a, b, marks)
    }

    private fun isGap(c: Char) = c.isWhitespace()

    /** The pieces a format button acts on: every non-blank line of the selection, or the word at the cursor. */
    private fun pieces(before: String, selected: String, after: String, wholeLines: Boolean): List<Piece> {
        val s = before + selected + after
        var a = before.length; var b = a + selected.length
        if (selected.isNotBlank()) {
            while (isGap(s[a])) a++
            while (isGap(s[b - 1])) b--
            if (wholeLines || s.indexOf('\n', a).let { it < 0 || it >= b }) return listOf(piece(s, a, b))
            val l = ArrayList<Piece>(); var i = a
            while (i < b) {
                val end = s.indexOf('\n', i).let { if (it < 0 || it > b) b else it }
                var x = i; var y = end
                while (x < y && isGap(s[x])) x++
                while (y > x && isGap(s[y - 1])) y--
                if (y > x) l += piece(s, x, y)
                i = end + 1
            }
            return l
        }
        a = b
        while (a > 0 && !isGap(s[a - 1])) a--
        while (b < s.length && !isGap(s[b])) b++
        return listOf(piece(s, a, b))
    }

    fun isOn(before: String, selected: String, after: String, mark: Mark): Boolean {
        val l = pieces(before, selected, after, mark == Mark.MONO)
        return l.isNotEmpty() && l.all { mark in it.marks }
    }

    /** Wraps the selection (or the word at the cursor) in [mark], or takes the mark off if it is already there. */
    fun wrap(before: String, selected: String, after: String, mark: Mark): Edit {
        val s = before + selected + after
        val l = pieces(before, selected, after, mark == Mark.MONO)
        val off = l.all { mark in it.marks }
        val start = minOf(before.length, l.first().from); val end = maxOf(before.length + selected.length, l.last().to)
        val sb = StringBuilder(); var at = start
        var selFrom = -1; var selTo = 0
        for (p in l) {
            sb.append(s, at, p.from)
            val marks = p.marks.toMutableList()
            if (off) marks.remove(mark)
            // ``` goes innermost: nothing inside it is formatted. Everything else goes around what is there.
            else if (mark !in marks) { if (mark == Mark.MONO) marks.add(mark) else marks.add(0, mark) }
            for (m in marks) sb.append(m.s)
            if (selFrom < 0) selFrom = sb.length
            sb.append(s, p.coreFrom, p.coreTo)
            selTo = sb.length
            for (m in marks.asReversed()) sb.append(m.s)
            at = p.to
        }
        val tail = sb.length
        sb.append(s, at, end)
        if (l.size > 1) { selFrom = l.first().from - start; selTo = tail } // several lines: the marks stay selected, so the next tap finds them
        if (selected.isBlank()) {
            // No selection: keep the cursor where it was in the word; at its end, typing goes on after the closing mark.
            val p = l[0]; val caret = before.length + selected.length
            val c = when {
                p.coreFrom == p.coreTo -> if (off) tail else selFrom
                caret >= p.coreTo -> tail
                else -> selFrom + (caret - p.coreFrom).coerceAtLeast(0)
            }
            selFrom = c; selTo = c
        }
        return edit(before, selected, s, start, end, sb.toString(), selFrom, selTo)
    }

    private fun edit(before: String, selected: String, s: String, start: Int, end: Int, new: String, selFrom: Int, selTo: Int) =
        Edit(before.length - start, end - before.length - selected.length, s.substring(start, end), new, selFrom, selTo)

    private val PREFIX = Regex("^(?:([-*•]) |(\\d{1,3})\\. |(>) )")
    private fun kindOf(line: String): Line? = PREFIX.find(line)?.let {
        when { it.groups[1] != null -> Line.BULLET; it.groups[2] != null -> Line.NUMBER; else -> Line.QUOTE }
    }

    private fun lineRange(before: String, selected: String, after: String): IntArray {
        val s = before + selected + after
        val a = before.lastIndexOf('\n') + 1
        val e = before.length + selected.trimEnd('\n').length
        val b = s.indexOf('\n', e).let { if (it < 0) s.length else it }
        return intArrayOf(a, b)
    }

    fun isLineOn(before: String, selected: String, after: String, kind: Line): Boolean {
        val (a, b) = lineRange(before, selected, after)
        val lines = (before + selected + after).substring(a, b).split('\n').filter { it.isNotBlank() }
        return lines.isNotEmpty() && lines.all { kindOf(it) == kind }
    }

    /** Turns the current line(s) into a list or a quote, or back into plain lines. */
    fun line(before: String, selected: String, after: String, kind: Line): Edit {
        val s = before + selected + after
        val (a, b) = lineRange(before, selected, after)
        val lines = s.substring(a, b).split('\n')
        val off = isLineOn(before, selected, after, kind)
        val single = lines.all { it.isBlank() }
        // A list that goes on from the line above continues its numbers.
        var n = if (a == 0) 1 else s.substring(0, a - 1).substringAfterLast('\n').let { PREFIX.find(it)?.groups?.get(2)?.value?.toInt()?.plus(1) } ?: 1
        val sb = StringBuilder(); var pos = a; var caret = 0
        for ((i, l) in lines.withIndex()) {
            if (i > 0) sb.append('\n')
            val old = PREFIX.find(l)?.value?.length ?: 0
            val prefix = if (off || (l.isBlank() && !single)) "" else when (kind) { Line.BULLET -> "- "; Line.NUMBER -> "${n++}. "; Line.QUOTE -> "> " }
            if (before.length in pos..pos + l.length) caret = sb.length + prefix.length + (before.length - pos - old).coerceAtLeast(0)
            sb.append(prefix).append(l, old, l.length)
            pos += l.length + 1
        }
        val sel = selected.isNotEmpty()
        val end = maxOf(b, before.length + selected.length) // a selection that ends with a line break keeps it
        sb.append(s, b, end)
        return edit(before, selected, s, a, end, sb.toString(), if (sel) 0 else caret, if (sel) sb.length else caret)
    }
}

/** Where the cursor goes for word and line jumps. Pure text logic: "forward" is always the reading direction. */
object TextNav {
    private fun inWord(c: Char) = Character.isLetterOrDigit(c) || Character.getType(c) == Character.NON_SPACING_MARK.toInt() || Character.isSurrogate(c)

    fun word(s: CharSequence, from: Int, forward: Boolean): Int {
        var i = from.coerceIn(0, s.length)
        if (forward) { while (i < s.length && !inWord(s[i])) i++; while (i < s.length && inWord(s[i])) i++ }
        else { while (i > 0 && !inWord(s[i - 1])) i--; while (i > 0 && inWord(s[i - 1])) i-- }
        return i
    }

    /** Start / end of the line (paragraph) the cursor is in. */
    fun line(s: CharSequence, from: Int, forward: Boolean): Int {
        val i = from.coerceIn(0, s.length); val t = s.toString()
        return if (forward) t.indexOf('\n', i).let { if (it < 0) s.length else it } else if (i == 0) 0 else t.lastIndexOf('\n', i - 1) + 1
    }

    /** Is the line at [from] right-to-left? Like Android: decided by its first letter; no letters = left-to-right. */
    fun rtl(s: CharSequence, from: Int): Boolean {
        for (i in line(s, from, false) until line(s, from, true)) when (Character.getDirectionality(s[i])) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
        }
        return false
    }

    /** The word touching [at], or null. */
    fun wordAt(s: CharSequence, at: Int): IntRange? {
        var a = at.coerceIn(0, s.length); var b = a
        while (a > 0 && inWord(s[a - 1])) a--
        while (b < s.length && inWord(s[b])) b++
        return if (a == b) null else a until b
    }
}

/** Finding text the keyboard put in the field, for undo. */
object TextFind {
    /**
     * Where [what] sits so that it holds the whole selection (or the cursor touches it): how many of its characters are
     * before the selection, or -1. Right after the cursor's own insert this is simply its length.
     */
    fun around(before: String, selected: String, after: String, what: String): Int {
        val s = before + selected + after
        val a = before.length; val b = a + selected.length
        for (i in a downTo maxOf(0, b - what.length)) if (i + what.length >= b && s.startsWith(what, i)) return a - i
        return -1
    }
}
