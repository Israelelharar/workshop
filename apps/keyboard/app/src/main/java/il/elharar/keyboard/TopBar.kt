package il.elharar.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextPaint
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.accessibility.AccessibilityNodeProvider
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class BarStyle { WORD, BEST, ICON, CHIP, CHIP_ACCENT, CHIP_DANGER, FIELD }

class BarItem(
    /** The text; for icons the state: "on" = this panel is open, "off" = nothing to do now, "" = normal. */
    val label: String = "",
    val icon: String? = null,
    val style: BarStyle = BarStyle.WORD,
    /** >0: share of the free width; 0: sized to content. */
    val weight: Float = 0f,
    val onLong: (() -> Unit)? = null,
    /** Draw the label in this font (e.g. a live Rashi preview). */
    val font: Typeface? = null,
    /** FIELD: what to write in it while it is empty. */
    val hint: String = "",
    /** FIELD: an answer is on its way (moving dots). */
    val busy: Boolean = false,
    /** What TalkBack says, when the label alone isn't clear. */
    val say: String? = null,
    val action: (() -> Unit)? = null,
)

/** The buttons of the toolbar: which there are, and which the user wants to see, in what order. */
object Toolbar {
    class Tool(val id: String, val name: String)
    /** Ids are also the names of the icons. In the usual order. */
    val ALL = listOf(Tool("emoji", "אימוג'י"), Tool("clipboard", "לוח הדבקה"), Tool("mic", "הקלדה קולית"), Tool("ai", "כלים ובינה מלאכותית"),
        Tool("translate", "תרגום תוך כדי הקלדה"), Tool("cursor", "עריכת טקסט"), Tool("undo", "שחזור"), Tool("palette", "ערכת נושא"), Tool("settings", "הגדרות"))
    /** Always there: every button that is hidden can be found in its panel. */
    const val FIXED = "ai"

    fun name(id: String) = ALL.first { it.id == id }.name
    fun shown(raw: String): List<String> {
        if (raw.isEmpty()) return ALL.map { it.id }
        val l = raw.split(',').filter { id -> ALL.any { it.id == id } }.distinct()
        return if (FIXED in l) l else l + FIXED
    }
    fun hidden(raw: String): List<String> = shown(raw).let { s -> ALL.map { it.id }.filter { it !in s } }
    /** What to save for [shown] ("" for the usual order, so that it stays the usual one). */
    fun save(shown: List<String>) = if (shown == ALL.map { it.id }) "" else shown.joinToString(",")
}

/** The strip above the keys: suggestions, the toolbar, or chips. Drawn by hand to stay fast. */
@SuppressLint("ViewConstructor")
class TopBar(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    var theme: KbTheme = Themes.ALL[0]; set(v) {
        if (v != field && isAttachedToWindow && isShown && animations && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            oldTheme = field; fadeStart = 0L
        }
        field = v; invalidate()
    }
    /** Cross-fade of the background when the theme changes (in step with the keys below). */
    var animations = true
    private var oldTheme: KbTheme? = null
    private var fadeStart = 0L
    private val fadePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var items: List<BarItem> = emptyList()
    private val rects = ArrayList<RectF>()
    /** The labels as they fit their place (cut with "…" where needed). */
    private val fitted = ArrayList<String>()
    /** Text size of each word: a long one is made a little smaller before it is cut. */
    private val sizes = ArrayList<Float>()
    /** Room kept free at the right end, for the companion ([BuddyView]). */
    var inset = 0; set(v) { if (field != v) { field = v; layoutItems(); nodes?.changed(); invalidate() } }
    /** Larger words, icons and strip. */
    var big = false; set(v) { if (field != v) { field = v; layoutItems(); requestLayout(); invalidate() } }
    private val k get() = if (big) BIG else 1f
    private var colorsMade: UiColors? = null
    private val colors: UiColors get() = colorsMade?.takeIf { it.t == theme } ?: UiColors(theme).also { colorsMade = it }
    /** New suggestions fade in, waiting dots move (the user's animations setting). */
    var animateItems = true
    /** Suggestions that just changed fade in, starting at [changedAt]. */
    private var fresh = BooleanArray(0)
    private var changedAt = 0L
    private val tmpRect = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val surface = Surface(dp)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val ui: Typeface = Themes.uiFont(context)
    private val medium: Typeface = Draw.medium(context)
    private val uiBold: Typeface = Draw.bold(context)
    private var calm: RadialGradient? = null; private var calmFor: KbTheme? = null; private var calmX = 0f
    private var scrollX0 = 0f
    private var contentW = 0f
    private val scroller = OverScroller(context)
    private var vt: VelocityTracker? = null
    private var pressed = -1
    private var downX = 0f
    private var lastX = 0f
    private var dragging = false
    private val handler = Handler(Looper.getMainLooper())
    private var longFired = false
    private val longRunnable = Runnable {
        val it = items.getOrNull(pressed)
        if (it?.onLong != null) { longFired = true; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); it.onLong.invoke(); pressed = -1; invalidate() }
    }

    internal fun itemsForTest(): List<BarItem> = items
    internal fun rectsForTest(): List<RectF> = rects
    internal fun fittedForTest(): List<String> = fitted

    fun barHeight() = (44 * dp * k).toInt()

    private fun same(a: BarItem?, b: BarItem?) = a != null && b != null && a.label == b.label && a.icon == b.icon && a.style == b.style

    fun setItems(list: List<BarItem>) {
        val old = items
        val unchanged = list.size == old.size && list.indices.all { same(list[it], old[it]) }
        items = list
        // The strip refreshes a moment after every key. A finger that is already on a suggestion that is still there
        // keeps its tap, and a row that didn't change stays where it was scrolled to.
        if (pressed >= 0 && !same(old.getOrNull(pressed), list.getOrNull(pressed))) { pressed = -1; handler.removeCallbacks(longRunnable) }
        if (!unchanged) { scrollX0 = 0f; scroller.forceFinished(true) }
        if (!unchanged && Draw.animates(this, animateItems)) {
            fresh = BooleanArray(list.size) { i -> isWord(list[i]) && !same(list[i], old.getOrNull(i)) }
            changedAt = SystemClock.uptimeMillis()
        } else if (!unchanged) changedAt = 0L
        layoutItems()
        if (!unchanged) nodes?.changed()
        invalidate()
    }
    private fun isWord(it: BarItem) = it.style == BarStyle.WORD || it.style == BarStyle.BEST

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), barHeight())

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { layoutItems() }

    /** Emoji and vowel marks are drawn larger than words. */
    private fun isSign(s: String) = s.isNotEmpty() && (s[0] >= '\u2000' && s.none { it.isLetterOrDigit() } || s.length == 2 && s[1] in '\u05B0'..'\u05C2')

    private fun fontAt(i: Int) { font(items[i]); sizes.getOrNull(i)?.let { if (it > 0f) text.textSize = it } }

    /** Sets the paint for [it]'s label. */
    private fun font(it: BarItem) {
        when (it.style) {
            BarStyle.WORD, BarStyle.BEST -> {
                text.typeface = if (it.style == BarStyle.BEST) uiBold else ui
                text.textSize = (if (isSign(it.label)) 21f else 16.5f) * dp * k
            }
            BarStyle.FIELD -> { text.typeface = ui; text.textSize = 15f * dp * k }
            else -> { text.typeface = it.font ?: medium; text.textSize = (if (it.font != null) 17f else 14f) * dp * (if (big) 1.12f else 1f) }
        }
    }

    private fun contentWidth(it: BarItem): Float {
        font(it)
        return when (it.style) {
            BarStyle.ICON -> 44 * dp * k
            BarStyle.WORD, BarStyle.BEST -> text.measureText(it.label) + 24 * dp
            BarStyle.FIELD -> 150 * dp
            // Drawing takes 4dp inset per side + 20dp text margin (+24dp with an icon); a few dp spare, or the label gets cut ("…").
            else -> text.measureText(it.label) + (if (it.icon != null) 28 * dp else 0f) + 32 * dp
        }
    }

    private fun layoutItems() {
        rects.clear(); fitted.clear(); sizes.clear()
        val w = width.toFloat() - inset; val h = height.toFloat()
        if (w <= 0) return
        val fixed = items.sumOf { if (it.weight > 0) 0.0 else contentWidth(it).toDouble() }.toFloat()
        val weights = items.sumOf { it.weight.toDouble() }.toFloat()
        val free = max(0f, w - fixed - 8 * dp)
        var x = 4 * dp
        // Icons only: spread evenly across the strip.
        val allIcons = items.isNotEmpty() && items.all { it.style == BarStyle.ICON }
        val iconSlot = if (allIcons) (w - 8 * dp) / items.size else 0f
        for (it in items) {
            val iw = when {
                allIcons -> iconSlot
                // Flexible items share what is left and truncate their text, so fixed buttons (e.g. "send") stay on screen.
                it.weight > 0 -> max(free * it.weight / weights, 48 * dp)
                else -> contentWidth(it)
            }
            rects += RectF(x, 0f, x + iw, h)
            x += iw
            font(it)
            var size = 0f
            val word = it.style == BarStyle.WORD || it.style == BarStyle.BEST
            if (word || it.weight > 0 && it.font == null && it.style != BarStyle.FIELD) {
                val tw = text.measureText(it.label); val room = iw - (if (word) 14 else if (it.icon != null) 52 else 28) * dp
                if (tw > room && room > 0) {
                    val least = min(text.textSize, (if (word) 13f else 11.5f) * dp)
                    size = max(text.textSize * room / tw * 0.99f, least); text.textSize = size
                    // A whole sentence (a tip, a notice) takes two lines before it loses its end.
                    if (!word && text.measureText(it.label) > room) {
                        text.textSize = min(12.5f * dp * k, h / 3.4f).also { s -> size = s }
                        var two = twoLines(it.label, room)
                        if (two == null) { text.textSize = least; size = least; two = twoLines(it.label, room) }
                        if (two != null) { sizes += size; fitted += two; continue }
                    }
                }
            }
            if (it.style == BarStyle.FIELD && it.label.isEmpty()) {
                val tw = text.measureText(it.hint); val room = iw - 54 * dp
                if (tw > room && room > 0) { size = max(text.textSize * room / tw * 0.99f, 11.5f * dp); text.textSize = size }
            }
            sizes += size
            fitted += when (it.style) {
                BarStyle.ICON -> ""
                BarStyle.WORD, BarStyle.BEST -> Draw.fitStart(it.label, iw - 14 * dp, text)
                BarStyle.FIELD -> if (it.label.startsWith(WARN)) Draw.fitStart(it.label.removePrefix(WARN).trim(), iw - 56 * dp, text)
                    else if (it.label.isEmpty()) fitHint(it.hint.ifEmpty { "הקלד לחיפוש…" }, iw - 54 * dp)
                    else Draw.fitEnd(it.label, iw - (if (it.busy) 76 else 58) * dp, text)
                else -> {
                    val avail = iw - 28 * dp - if (it.icon != null) 24 * dp else 0f
                    // A long live preview keeps its end (the newest words) visible.
                    if (it.font != null) Draw.fitEnd(it.label, avail, text) else Draw.fitStart(it.label, avail, text)
                }
            }
        }
        contentW = x + 4 * dp
        scrollX0 = scrollX0.coerceIn(0f, maxScroll())
    }

    /** [s] on two lines that both fit in [room] ("\n" between them), as even as possible; null if there is no such place. */
    private fun twoLines(s: String, room: Float): String? {
        var best: String? = null; var least = room
        for (i in s.indices) if (s[i] == ' ') {
            val a = s.substring(0, i); val b = s.substring(i + 1); val w = max(text.measureText(a), text.measureText(b))
            if (w <= least) { least = w; best = a + "\n" + b }
        }
        return best
    }

    /** A hint that is too long ends after its first part: a whole short sentence says more than half of a long one. */
    private fun fitHint(s: String, room: Float): String {
        if (text.measureText(s) <= room) return s
        val end = listOf("? ", ". ", " - ", ": ").mapNotNull { m -> s.indexOf(m).takeIf { it > 0 }?.let { if (m[0] == '?') it + 1 else it } }.minOrNull()
        return if (end != null) Draw.fitStart(s.substring(0, end), room, text) else twoLines(s, room) ?: Draw.fitStart(s, room, text)
    }

    private fun maxScroll() = max(0f, contentW - (width - inset))

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) { scrollX0 = scroller.currX.toFloat().coerceIn(0f, maxScroll()); postInvalidateOnAnimation() }
    }

    /** The user's photo (top slice of it is drawn here). */
    var bgImage: android.graphics.Bitmap? = null; set(v) { field = v; invalidate() }
    /** Height of strip + keys below it, so this strip shows the top slice of the same picture. */
    var bgTotalHeight = 0; set(v) { if (field != v) { field = v; invalidate() } }

    /** Strip + keys; a typical keyboard's proportions until the real height is known. */
    private fun artHeight() = if (bgTotalHeight > height) bgTotalHeight else (width * 0.76f).toInt()

    override fun onDraw(c: Canvas) {
        val img = bgImage
        if (img != null) BgImage.draw(c, img, width, height, 0, bgTotalHeight, KeyboardView.withAlpha(theme.bgTop, 0x80))
        else {
            paint.color = theme.bgTop
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            // The same picture as behind the keys: its top slice.
            if (ThemeArt.draw(c, theme, width, height, 0, artHeight(), this, fade = animations && android.animation.ValueAnimator.areAnimatorsEnabled()) == ThemeArt.State.FADING) postInvalidateOnAnimation()
        }
        oldTheme?.let { old ->
            val now = android.os.SystemClock.uptimeMillis(); if (fadeStart == 0L) fadeStart = now
            val q = (now - fadeStart) / KeyboardView.GHOST_MS
            if (q >= 1f || img != null) oldTheme = null
            else {
                val a = ((1 - q) * (1 - q) * 255).toInt()
                paint.color = old.bgTop; paint.alpha = a; c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                fadePaint.alpha = a; ThemeArt.drawIfReady(c, old, width, height, 0, artHeight(), fadePaint)
                postInvalidateOnAnimation()
            }
        }
        // The companion needs a quiet place: a character of the scene right behind it would look like a part of it.
        if (inset > 0 && theme.art != null && img == null) {
            val x = width - inset / 2f; val y = height * 0.44f
            val g = calm?.takeIf { calmFor == theme && calmX == x } ?: RadialGradient(x, y, inset * 0.86f,
                intArrayOf(theme.bgTop, KeyboardView.withAlpha(theme.bgTop, 0xEC), KeyboardView.withAlpha(theme.bgTop, 0)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP).also { g -> g.setLocalMatrix(android.graphics.Matrix().apply { setScale(1f, 0.7f, x, y) }); calm = g; calmFor = theme; calmX = x }
            paint.color = 0xFF000000.toInt(); paint.shader = g; c.drawRect(x - inset, 0f, width.toFloat(), height.toFloat(), paint); paint.shader = null
        }
        c.save()
        if (inset > 0) c.clipRect(0, 0, width - inset, height)
        c.translate(-scrollX0, 0f)
        val moving = Draw.animates(this, animateItems)
        val fade = if (changedAt == 0L) 1f else ((SystemClock.uptimeMillis() - changedAt) / FADE_MS).coerceIn(0f, 1f)
        if (fade >= 1f) changedAt = 0L else postInvalidateOnAnimation()
        // On a drawn scene the toolbar sits on one frosted bar, single icons and words each on their own patch of it.
        val veil = theme.art != null && bgImage == null
        val bar = veil && items.isNotEmpty() && items.all { it.style == BarStyle.ICON }
        if (bar && rects.isNotEmpty()) { tmpRect.set(rects.first().left, 5 * dp, rects.last().right, height - 5 * dp); surface.fill(c, tmpRect, 14 * dp, KeyboardView.withAlpha(theme.bgTop, theme.veil)) }
        for (i in items.indices) {
            val r = rects.getOrNull(i) ?: continue
            if (r.right < scrollX0 || r.left > scrollX0 + width) continue
            val it = items[i]; val down = i == pressed; val shown = fitted[i]
            if (veil && !bar) drawVeil(c, it, i, r, shown)
            when (it.style) {
                BarStyle.ICON -> drawIcon(c, it, r, down)
                BarStyle.WORD, BarStyle.BEST -> drawWord(c, it, i, r, down, shown, if (fade < 1f && fresh.getOrElse(i) { false }) 0.25f + 0.75f * fade else 1f)
                BarStyle.FIELD -> drawField(c, it, i, r, shown, moving)
                else -> drawChip(c, it, i, r, down, shown, moving)
            }
        }
        c.restore()
    }

    /** Half the width of the best word's capsule. On a drawn scene it hugs the word, so it doesn't cut the characters beside it. */
    private fun bestHalf(i: Int, r: RectF, shown: String): Float {
        val all = r.width() / 2 - 3 * dp
        if (theme.art == null || bgImage != null) return all
        fontAt(i); return min(max(text.measureText(shown) / 2 + 15 * dp, 32 * dp), all)
    }

    private fun drawVeil(c: Canvas, it: BarItem, i: Int, r: RectF, shown: String) {
        val hw = when (it.style) {
            BarStyle.ICON -> 17 * dp
            BarStyle.BEST -> bestHalf(i, r, shown)
            BarStyle.WORD -> { if (shown.isEmpty()) return; fontAt(i); min(text.measureText(shown) / 2 + 9 * dp, r.width() / 2 - dp) }
            else -> return // chips and fields have their own background
        }
        tmpRect.set(r.centerX() - hw, 6 * dp, r.centerX() + hw, r.bottom - 6 * dp)
        surface.fill(c, tmpRect, 12 * dp, KeyboardView.withAlpha(theme.bgTop, theme.veil))
    }

    private fun drawIcon(c: Canvas, it: BarItem, r: RectF, down: Boolean) {
        val on = it.label == "on"
        // Many icons on a narrow strip: each stays inside its own place.
        if (on || down) {
            val hw = min(18 * dp * k, r.width() / 2 - dp)
            tmpRect.set(r.centerX() - hw, r.centerY() - 16 * dp * k, r.centerX() + hw, r.centerY() + 16 * dp * k)
            surface.fill(c, tmpRect, 11 * dp, if (on) KeyboardView.withAlpha(theme.accent, if (theme.light) 0x30 else 0x42) else colors.pressed)
        }
        val color = when (it.label) { "on" -> colors.accentInk; "off" -> KeyboardView.withAlpha(theme.fnLabel, 0x60); else -> theme.fnLabel }
        Icons.draw(c, it.icon ?: "", r.centerX(), r.centerY(), min(22 * dp * k, r.width() * 0.74f), color)
    }

    /** Suggestions: the best word sits in a quiet capsule; between two plain words there is a short line. */
    private fun drawWord(c: Canvas, it: BarItem, i: Int, r: RectF, down: Boolean, shown: String, alpha: Float) {
        val best = it.style == BarStyle.BEST
        val hw = if (best) bestHalf(i, r, shown) else r.width() / 2 - 3 * dp
        tmpRect.set(r.centerX() - hw, 6 * dp, r.centerX() + hw, r.bottom - 6 * dp)
        if (best) {
            surface.fill(c, tmpRect, 12 * dp, KeyboardView.withAlpha(theme.stripText, if (theme.light) 0x14 else 0x1C))
        }
        if (down) surface.fill(c, tmpRect, 12 * dp, colors.pressed)
        fontAt(i)
        text.color = if (best) theme.stripText else KeyboardView.blend(theme.stripText, theme.bgTop, 0.2f)
        if (alpha < 1f) text.alpha = (255 * alpha).toInt()
        c.drawText(shown, r.centerX(), Draw.base(r.centerY(), text), text)
        if (!best && theme.art == null && shown.isNotEmpty() && items.getOrNull(i + 1)?.let { n -> n.style == BarStyle.WORD && n.label.isNotEmpty() } == true && !isSign(it.label)) {
            paint.color = KeyboardView.withAlpha(theme.stripText, 0x38)
            c.drawRect(r.right - 0.5f * dp, r.centerY() - 8 * dp, r.right + 0.5f * dp, r.centerY() + 8 * dp, paint)
        }
    }

    /** See-through keys: the scene must not swim behind what is written in a field or a chip. */
    private fun behind(c: Canvas, r: RectF) { if (theme.art != null && theme.key ushr 24 < 0xE6) surface.fill(c, r, r.height() / 2, KeyboardView.withAlpha(theme.bgTop, 0xE0)) }

    private fun drawField(c: Canvas, it: BarItem, i: Int, r: RectF, shown: String, moving: Boolean) {
        val warn = it.label.startsWith(WARN); val empty = it.label.isEmpty()
        val rr = tmpRect.apply { set(r.left + 4 * dp, 6 * dp, r.right - 4 * dp, r.bottom - 6 * dp) }
        behind(c, rr); surface.fill(c, rr, rr.height() / 2, theme.key)
        surface.stroke(c, rr, rr.height() / 2, if (warn) colors.warn else colors.accentInk, 1.5f * dp)
        val cy = rr.centerY()
        Icons.draw(c, if (warn) "warn" else it.icon ?: "search", rr.right - 18 * dp, cy, 17 * dp, if (warn) colors.warn else colors.accentInk)
        if (empty) fontAt(i) else font(it)
        text.color = if (warn) colors.warn else if (empty) colors.soft else theme.label
        // Hebrew starts at the right next to the icon; Latin text starts at the left. The cursor follows the last letter.
        val rtl = empty || warn || shown.any { ch -> ch in '\u0590'..'\u05FF' }
        val dots = if (it.busy) 26 * dp else 0f
        val x0 = if (rtl) rr.right - (if (empty) 38 else 33) * dp else rr.left + 14 * dp + dots
        text.textAlign = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT
        val by = Draw.base(cy, text); val cut = if (empty) shown.indexOf('\n') else -1
        if (cut < 0) c.drawText(shown, x0, by, text)
        else { val half = text.textSize * 0.56f; c.drawText(shown, 0, cut, x0, by - half, text); c.drawText(shown, cut + 1, shown.length, x0, by + half, text) }
        if (!warn) {
            val tw = if (empty) 0f else text.measureText(shown) + 2.5f * dp
            val x = if (rtl) x0 - tw + (if (empty) 3 * dp else 0f) else x0 + tw
            paint.color = colors.accentInk
            c.drawRoundRect(x - dp, cy - 9 * dp, x + dp, cy + 9 * dp, dp, dp, paint)
        }
        text.textAlign = Paint.Align.CENTER
        if (it.busy) {
            for (k in 0..2) {
                val f = if (moving) 0.35f + 0.65f * max(0f, kotlin.math.sin((SystemClock.uptimeMillis() % 900) / 900f * 6.283f + k * 0.9f)) else 0.7f
                paint.color = KeyboardView.withAlpha(colors.accentInk, (255 * f).toInt())
                c.drawCircle(rr.left + (13 + k * 7) * dp, cy, 2.1f * dp, paint)
            }
            if (moving) postInvalidateOnAnimation()
        }
    }

    private fun drawChip(c: Canvas, it: BarItem, i: Int, r: RectF, down: Boolean, shown: String, moving: Boolean) {
        val rr = tmpRect.apply { set(r.left + 4 * dp, 6 * dp, r.right - 4 * dp, r.bottom - 6 * dp) }
        val rad = rr.height() / 2
        val fg = when (it.style) { BarStyle.CHIP_ACCENT -> colors.onAccent; BarStyle.CHIP_DANGER -> 0xFFFFFFFF.toInt(); else -> theme.label }
        when (it.style) {
            BarStyle.CHIP_ACCENT -> surface.accent(c, rr, rad, colors)
            BarStyle.CHIP_DANGER -> surface.fill(c, rr, rad, colors.danger)
            else -> { behind(c, rr); surface.card(c, rr, rad, theme) }
        }
        if (it.font != null) surface.stroke(c, rr, rad, KeyboardView.withAlpha(colors.accentInk, 0x80), dp) // a live preview, not a button
        if (down) surface.fill(c, rr, rad, colors.pressed)
        fontAt(i); text.color = fg
        val iw = if (it.icon != null) 22 * dp else 0f
        val cut = shown.indexOf('\n')
        val total = (if (cut < 0) text.measureText(shown) else max(text.measureText(shown, 0, cut), text.measureText(shown, cut + 1, shown.length))) + iw
        val right = rr.centerX() + total / 2
        if (it.icon != null) {
            // Listening: the sign breathes, so it is clear the microphone is open.
            val live = it.style == BarStyle.CHIP_DANGER && moving
            val k = if (live) 1f + 0.14f * kotlin.math.sin((SystemClock.uptimeMillis() % 1100) / 1100f * 6.283f) else 1f
            if (live) postInvalidateOnAnimation()
            Icons.draw(c, it.icon, right - 8 * dp, rr.centerY(), 17 * dp * k, fg)
        }
        val cx = right - iw - (total - iw) / 2; val by = Draw.base(rr.centerY(), text)
        if (cut < 0) c.drawText(shown, cx, by, text)
        else { val half = text.textSize * 0.58f; c.drawText(shown, 0, cut, cx, by - half, text); c.drawText(shown, cut + 1, shown.length, cx, by + half, text) }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x + scrollX0
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroller.forceFinished(true)
                vt?.recycle(); vt = VelocityTracker.obtain(); vt?.addMovement(e)
                downX = e.x; lastX = e.x; dragging = false; longFired = false
                pressed = rects.indexOfFirst { x >= it.left && x < it.right }
                if (pressed >= 0 && items[pressed].onLong != null) handler.postDelayed(longRunnable, 450)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                vt?.addMovement(e)
                if (!dragging && abs(e.x - downX) > 10 * dp && contentW > width - inset) { dragging = true; pressed = -1; handler.removeCallbacks(longRunnable) }
                if (dragging) { scrollX0 = (scrollX0 - (e.x - lastX)).coerceIn(0f, maxScroll()); invalidate() }
                lastX = e.x
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longRunnable)
                val i = pressed
                pressed = -1
                if (dragging) {
                    vt?.addMovement(e); vt?.computeCurrentVelocity(1000)
                    scroller.fling(scrollX0.toInt(), 0, -(vt?.xVelocity ?: 0f).toInt(), 0, 0, maxScroll().toInt(), 0, 0); postInvalidateOnAnimation()
                } else if (!longFired && i >= 0 && rects[i].contains(x, e.y.coerceIn(0f, height - 1f))) {
                    performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                    items.getOrNull(i)?.action?.invoke()
                }
                dragging = false; vt?.recycle(); vt = null
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { handler.removeCallbacks(longRunnable); pressed = -1; dragging = false; invalidate() }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        // The strip went away under the finger: its long press must not fire later.
        handler.removeCallbacks(longRunnable); pressed = -1; dragging = false; vt?.recycle(); vt = null; nodes?.reset()
    }

    // ---------------- TalkBack ----------------

    private fun spoken(it: BarItem): String = it.say ?: when (it.style) {
        BarStyle.ICON -> ICON_NAMES[it.icon] ?: it.icon ?: ""
        BarStyle.FIELD -> it.label.ifEmpty { it.hint.ifEmpty { "חיפוש" } }
        else -> it.label
    }
    private fun readable() = items.indices.filter { rects.size > it && spoken(items[it]).isNotEmpty() }

    private var nodes: A11yNodes? = null
    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = nodes ?: object : A11yNodes(this) {
        override fun items() = readable().map { i ->
            val it = this@TopBar.items[i]; val r = Rect()
            tmpRect.set(rects[i]); tmpRect.offset(-scrollX0, 0f); tmpRect.roundOut(r)
            A11yItem(spoken(it), r, clickable = it.action != null, longLabel = if (it.onLong != null) "מחיקה מהמילים שנלמדו" else null,
                on = if (it.style == BarStyle.ICON && it.label == "on") true else null)
        }
        override fun press(index: Int, long: Boolean) {
            val it = this@TopBar.items.getOrNull(readable().getOrNull(index) ?: return) ?: return
            if (long) it.onLong?.invoke() else it.action?.invoke()
        }
        override fun canScroll(forward: Boolean) = if (forward) scrollX0 < maxScroll() - 1 else scrollX0 > 1
        override fun scroll(forward: Boolean): Boolean {
            if (!canScroll(forward)) return false
            scrollX0 = (scrollX0 + (if (forward) 1 else -1) * width * 0.8f).coerceIn(0f, maxScroll()); invalidate(); return true
        }
        override fun reveal(index: Int) {
            val r = rects.getOrNull(readable().getOrNull(index) ?: return) ?: return
            if (r.left < scrollX0) scrollX0 = r.left.coerceIn(0f, maxScroll()) else if (r.right > scrollX0 + width) scrollX0 = (r.right - width).coerceIn(0f, maxScroll())
            invalidate()
        }
    }.also { nodes = it }

    override fun dispatchHoverEvent(e: MotionEvent): Boolean =
        (accessibilityNodeProvider as A11yNodes).hover(e) || super.dispatchHoverEvent(e)

    companion object {
        const val WARN = "⚠"
        /** How much of the drawn scene the strip's text and icons cover. */
        private const val FADE_MS = 90f
        private const val BIG = 1.22f
        val ICON_NAMES = mapOf(
            "grid" to "סרגל הכלים", "emoji" to "אימוג'י", "clipboard" to "לוח הדבקה", "undo" to "שחזור", "mic" to "הקלדה קולית", "ai" to "כלים ובינה מלאכותית",
            "translate" to "תרגום תוך כדי הקלדה", "cursor" to "עריכת טקסט", "palette" to "ערכת נושא", "settings" to "הגדרות", "hide" to "הסתרה",
            "keyboard" to "חזרה לאותיות", "close" to "סגירה",
        )
    }
}
