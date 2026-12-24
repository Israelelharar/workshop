package il.elharar.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.accessibility.AccessibilityNodeProvider
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

sealed class PanelEl {
    /** A section title. [group]: everything up to the next title sits in one tinted box (the AI actions). */
    class Title(val text: String, val icon: String? = null, val group: Boolean = false, val btn: Btn? = null) : PanelEl()

    enum class Tone { PLAIN, NOTE, WARN, RESULT }
    class Body(val text: String, val boxed: Boolean = false, val maxLines: Int = 40, val tone: Tone = Tone.PLAIN) : PanelEl()

    /** A picture to tap (a screenshot or copied image); null bitmap = still loading. Pictures in a row scroll sideways. */
    class Thumb(val bitmap: Bitmap?, val desc: String, val caption: String = "", val onLong: (() -> Unit)? = null, val longLabel: String? = null,
        /** Whole pictures in a grid instead of a row. */ val grid: Boolean = false, val action: () -> Unit) : PanelEl()

    /** A picture that was made or is being changed: whole, not cropped, as large as fits. [checker]: shows what is see-through. [zoom]: a small sign that a tap makes it larger. */
    class Picture(val bitmap: Bitmap?, val desc: String, val checker: Boolean = false, val maxH: Float = 0.62f, val zoom: Boolean = false,
        /** Buttons beside the picture, which then takes the full height. */ val side: List<Btn> = emptyList(),
        /** A short film in place of [bitmap]. */ val frames: List<Bitmap>? = null, val frameMs: Int = 70, val action: (() -> Unit)? = null) : PanelEl()

    /** PILL flows by its width, TILE and CELL sit in a grid, KEY has a fixed place ([Btn.cell]), ICON / LINK are small extras. */
    enum class Look { PILL, TILE, CELL, KEY, ICON, LINK }
    class Btn(
        val label: String, val icon: String? = null, val style: BarStyle = BarStyle.CHIP,
        val full: Boolean = false, val onLong: (() -> Unit)? = null,
        val look: Look = Look.PILL,
        /** KEY only: left, top, right, bottom as fractions of the panel. */
        val cell: RectF? = null,
        /** Acts on touch and keeps going while held (arrows, delete). */
        val repeat: Boolean = false,
        val enabled: Boolean = true,
        /** Drawn quietly (nothing to do right now) but still works. */
        val dim: Boolean = false,
        /** Stays at the bottom of the panel while the rest scrolls. */
        val footer: Boolean = false,
        /** A switch: on / off; null = a plain button. */
        val on: Boolean? = null,
        val ai: Boolean = false,
        val iconOnly: Boolean = false,
        val action: () -> Unit,
    ) : PanelEl()

    class ThemeCard(val theme: KbTheme, val selected: Boolean, val action: () -> Unit) : PanelEl()

    /** A copied text. Without [onPin] / [onDelete] the card has no small buttons. */
    class Clip(
        val text: String, val kind: ClipKind, val pinned: Boolean = false, val note: String = kind.note(text), val full: Boolean = false,
        val onPin: (() -> Unit)? = null, val onDelete: (() -> Unit)? = null, val action: () -> Unit,
    ) : PanelEl()

    /** An answer, one of several (then [action] uses it), or [code]: left to right, in a fixed-width font. All of it is shown. */
    class Card(val text: String, val title: String = "", val icon: String = "", val code: Boolean = false, val onCopy: (() -> Unit)? = null, val action: (() -> Unit)? = null) : PanelEl()

    /** How much is left of something: words, more words at the other end, and a bar of [part]. */
    class Meter(val text: String, val side: String, val part: Float, val low: Boolean, val action: () -> Unit) : PanelEl()

    /** Waiting for an answer: a card with shimmering lines. */
    class Loading(val text: String) : PanelEl()
    /** Nothing here yet. [icon]: what would be here; null = copied texts. */
    class Empty(val title: String, val text: String, val icon: String? = null) : PanelEl()

    /** An area that moves the text cursor under a dragging finger: [onMove] gets steps right / down. */
    class Pad(val cell: RectF, val hint: String, val onDouble: () -> Unit, val onMove: (Int, Int) -> Unit) : PanelEl()
}

/** A scrollable panel of cards, tiles and buttons that fill right-to-left. Same height as the keyboard. */
@SuppressLint("ViewConstructor")
class PanelView(context: Context) : View(context) {
    var theme: KbTheme = Themes.ALL[0]; set(v) { if (field != v) { field = v; colors = UiColors(v); shimmer = null; invalidate() } }
    private var colors = UiColors(theme)
    var panelHeight = 0; set(v) { field = v; requestLayout() }
    /** The user's animations setting. */
    var animations = true
    private var els: List<PanelEl> = emptyList()
    private var dp = resources.displayMetrics.density
    /** Everything in the panel a size larger. */
    var big = false; set(v) {
        if (field == v) return
        field = v; dp = resources.displayMetrics.density * if (v) 1.18f else 1f
        bodyP.textSize = 15 * dp; noteP.textSize = 12.5f * dp; tileP.textSize = 12.5f * dp; clipP.textSize = 14f * dp; codeP.textSize = 13f * dp
        shimmer = null; relayout(); invalidate()
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val surface = Surface(dp)
    private val background = PanelBackground(this)
    private val entrance = Entrance(this)
    private val ui = Themes.uiFont(context)
    private val medium = Draw.medium(context)
    private val bold = Draw.bold(context)
    // Text laid out in advance keeps its own paint; only the color changes when it is drawn.
    private val bodyP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = ui; textSize = 15 * dp }
    private val noteP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = ui; textSize = 12.5f * dp }
    private val tileP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = medium; textSize = 12.5f * dp }
    private val clipP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = ui; textSize = 14f * dp }
    private val codeP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = android.graphics.Typeface.MONOSPACE; textSize = 13f * dp }
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)

    /** A row that scrolls sideways (pictures). Starts at the right. */
    private class Lane(val top: Float, val bottom: Float) { var width = 0f; var scroll = 0f; var max = 0f }
    private class Placed(val el: PanelEl, val rect: RectF, val layout: StaticLayout? = null, val fixed: Boolean = false, val lane: Lane? = null, val text: String = "")
    private val placed = ArrayList<Placed>()
    private val lanes = ArrayList<Lane>()
    private val groups = ArrayList<RectF>()
    private val clip = Path()
    private val r1 = RectF()
    private var dots = FloatArray(0)
    internal fun elementsForTest(): List<PanelEl> = els
    /** Words in tiles and texts that did not fit and end with "…". */
    internal fun cutForTest() = placed.mapNotNull { p -> p.layout?.takeIf { p.el !is PanelEl.Clip && it.lineCount > 0 && it.getEllipsisCount(it.lineCount - 1) > 0 }?.text?.toString() }
    internal fun rectForTest(el: PanelEl): RectF? = placed.firstOrNull { it.el === el }?.let { screen(it, RectF()) }

    private var contentH = 0f
    /** The panel's bottom edge for scrolling content (above the fixed buttons, if any). */
    private var viewH = 0f
    private var scrollY0 = 0f
    private val scroller = OverScroller(context)
    private var flingLane: Lane? = null
    private var vt: VelocityTracker? = null
    private var pointer = -1
    private var downX = 0f; private var downY = 0f; private var lastX = 0f; private var lastY = 0f
    private var dragging = false
    private var dragLane: Lane? = null
    private var pressed: Placed? = null
    private var longFired = false
    private val timer = Handler(Looper.getMainLooper())
    private val longRunnable = Runnable {
        val p = pressed ?: return@Runnable
        val l = longOf(p.el) ?: return@Runnable
        longFired = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); l()
    }
    private val repeatRunnable = object : Runnable {
        override fun run() {
            val b = pressed?.el as? PanelEl.Btn ?: return
            if (b.repeat) { b.action(); timer.postDelayed(this, REPEAT_MS) }
        }
    }
    // trackpad
    private var pad: PanelEl.Pad? = null
    private var padX = 0f; private var padY = 0f
    private var padMoved = false; private var padTapAt = 0L

    fun setContent(list: List<PanelEl>, keepScroll: Boolean = false) {
        val held = pressed?.el as? PanelEl.Btn
        val waited = els.any { it is PanelEl.Loading }
        els = list
        // A tap that started on the old buttons must not run after the content changed. The editing keys are the same
        // keys in the same place after a refresh, so a held arrow goes on.
        pressed = null; timer.removeCallbacks(longRunnable)
        if (!keepScroll) { scroller.forceFinished(true); scrollY0 = 0f; lanes.clear() }
        relayout()
        if (held?.cell != null) pressed = placed.firstOrNull { it.el is PanelEl.Btn && it.el.look == PanelEl.Look.KEY && it.el.label == held.label }
        // A picture that grows while it is drawn refreshes the panel all the time: "cancel" stays "cancel".
        if (held?.footer == true && !dragging) pressed = placed.firstOrNull { it.fixed && it.el is PanelEl.Btn && it.el.label == held.label && it.el.footer }
        if (pressed == null) timer.removeCallbacks(repeatRunnable)
        if (pad != null) pad = list.firstOrNull { it is PanelEl.Pad } as PanelEl.Pad?
        nodes?.changed()
        if (waited && nodes != null) ended(list)?.let { announceForAccessibility(it) }
        invalidate()
    }

    /** Scrolls so that the first element matching [f] is in view (e.g. the chosen theme). */
    fun reveal(f: (PanelEl) -> Boolean) {
        if (width == 0) { toReveal = f; return } // first time: right after the layout
        toReveal = null
        val p = placed.firstOrNull { f(it.el) } ?: return
        if (p.fixed) return
        if (p.rect.top < scrollY0 || p.rect.bottom > scrollY0 + viewH) scrollY0 = (p.rect.centerY() - viewH / 2).coerceIn(0f, maxScroll())
        invalidate()
    }

    private var toReveal: ((PanelEl) -> Boolean)? = null

    fun enter() = entrance.start(Draw.animates(this, animations))

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), panelHeight)
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { relayout(); toReveal?.let { reveal(it) } }
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        timer.removeCallbacks(longRunnable); timer.removeCallbacks(repeatRunnable); pressed = null; pad = null; nodes?.reset()
    }
    /** The keyboard was hidden while a key of the panel was held. */
    override fun onWindowVisibilityChanged(v: Int) { super.onWindowVisibilityChanged(v); if (v != VISIBLE) release() }

    // ---------------- layout ----------------

    /** Text without letters (a phone number, "...") sits on the right, like the Hebrew around it. */
    private fun layoutText(s: String, p: TextPaint, w: Float, lines: Int, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL, gap: Float = 2f) =
        StaticLayout.Builder.obtain(s, 0, s.length, p, max(10, w.toInt())).setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL).setAlignment(align).setMaxLines(lines)
            .setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(gap * dp, 1f).setIncludePad(false).build()

    private fun pillWidth(b: PanelEl.Btn): Float {
        tp.typeface = medium; tp.textSize = 14 * dp
        return tp.measureText(b.label) + 34 * dp + (if (b.icon != null) 24 * dp else 0f)
    }

    private fun relayout() {
        placed.clear(); groups.clear()
        val oldLanes = ArrayList(lanes); lanes.clear()
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val gap = 8 * dp
        val edge = 12 * dp
        var pad = edge
        var y = 10 * dp
        var x = w - pad          // right end of the free space in the current row
        var rowH = 0f
        var gridAt = 0           // position in the running grid
        var gridKind: Any? = null
        var lane: Lane? = null
        var groupTop = -1f
        fun newline() {
            if (rowH > 0f) { y += rowH + gap; rowH = 0f }
            x = w - pad; gridAt = 0; gridKind = null
            lane?.let { it.max = max(0f, it.width - (w - 2 * edge)); it.scroll = it.scroll.coerceIn(0f, it.max) }; lane = null
        }
        fun closeGroup() {
            if (groupTop < 0) return
            groups += RectF(6 * dp, groupTop, w - 6 * dp, y + 2 * dp)
            y += 12 * dp; groupTop = -1f
        }
        /** The next cell of a grid with [cols] columns. */
        fun cell(kind: Any, cols: Int, ch: Float): RectF {
            if (gridKind != kind) { newline(); gridKind = kind }
            if (gridAt == cols) { y += rowH + gap; rowH = 0f; gridAt = 0 }
            val cw = (w - 2 * pad - (cols - 1) * gap) / cols
            val right = w - pad - gridAt * (cw + gap)
            gridAt++
            rowH = max(rowH, ch)
            return RectF(right - cw, y, right, y + ch)
        }

        val foot = els.filter { it is PanelEl.Btn && it.footer }
        viewH = if (foot.isEmpty()) h else h - 60 * dp

        for ((i, el) in els.withIndex()) when (el) {
            is PanelEl.Title -> {
                newline(); closeGroup()
                pad = edge
                if (el.group) { groupTop = y; pad = edge + 2 * dp; y += 7 * dp }
                val r = RectF(pad, y, w - pad, y + 26 * dp)
                placed += Placed(el, r)
                el.btn?.let { b ->
                    tp.typeface = medium; tp.textSize = 12.5f * dp
                    val bw = tp.measureText(b.label) + 24 * dp + if (b.icon != null) 20 * dp else 0f
                    placed += Placed(b, RectF(pad, y - 3 * dp, pad + bw, y + 29 * dp))
                }
                y += 32 * dp; x = w - pad
            }
            is PanelEl.Body -> {
                newline()
                val p = if (el.tone == PanelEl.Tone.NOTE || el.tone == PanelEl.Tone.WARN && !el.boxed) noteP else bodyP
                val inset = if (el.boxed) 14 * dp else 4 * dp
                val lead = if (el.tone == PanelEl.Tone.WARN) 22 * dp else 0f
                // The warning sign is drawn as an icon; the text (also what is read aloud) keeps the sign.
                val shown = if (el.tone == PanelEl.Tone.WARN) el.text.removePrefix("⚠").trim() else el.text
                val sl = layoutText(shown, p, w - 2 * pad - 2 * inset - lead, el.maxLines, gap = if (p === bodyP) 3f else 2f)
                val bh = sl.height + if (el.boxed) 26 * dp else 6 * dp
                placed += Placed(el, RectF(pad, y, w - pad, y + bh), sl)
                y += bh + gap
            }
            is PanelEl.Picture -> if (el.side.isNotEmpty()) {
                newline()
                val b = el.bitmap; val ratio = if (b == null || b.width == 0) 1f else b.width / b.height.toFloat()
                val bh = 44 * dp; val need = el.side.size * (bh + gap) - gap
                val ph = min(max(need, viewH - y - 8 * dp), 300 * dp); val pw = min(ph * ratio, (w - 2 * pad) * 0.58f)
                placed += Placed(el, RectF(w - pad - pw, y, w - pad, y + ph))
                val right = w - pad - pw - 10 * dp; var by = y + (ph - need) / 2
                for (s in el.side) { placed += Placed(s, RectF(pad, by, right, by + bh)); by += bh + gap }
                y += ph + gap
            } else {
                newline()
                val b = el.bitmap; val ratio = if (b == null || b.width == 0) 0.6f else b.height / b.width.toFloat()
                val top = max(90 * dp, viewH * el.maxH); var pw = w - 2 * pad; var ph = pw * ratio
                if (ph > top) { ph = top; pw = max(60 * dp, ph / ratio).coerceAtMost(w - 2 * pad) }
                placed += Placed(el, RectF(w / 2 - pw / 2, y, w / 2 + pw / 2, y + ph)); y += ph + gap
            }
            is PanelEl.Thumb -> if (el.grid) {
                val cols = max(4, (w / (100 * dp)).toInt()); placed += Placed(el, cell("thumb", cols, (w - 2 * pad - (cols - 1) * gap) / cols))
            } else {
                // On a low keyboard (landscape) the whole card with its caption still shows above the buttons.
                val tw = 76 * dp; val th = min(116 * dp, max(74 * dp, viewH - y - 10 * dp))
                if (lane == null) {
                    newline()
                    lane = Lane(y, y + th).also { l -> oldLanes.getOrNull(lanes.size)?.let { l.scroll = it.scroll }; lanes += l }
                    rowH = th
                }
                val l = lane!!
                if (l.width > 0) l.width += gap
                placed += Placed(el, RectF(w - pad - l.width - tw, y, w - pad - l.width, y + th), lane = l)
                l.width += tw
            }
            is PanelEl.Btn -> when {
                el.footer -> {}
                el.look == PanelEl.Look.KEY -> placed += Placed(el, cellRect(el.cell ?: RectF(0f, 0f, 1f, 1f)), fixed = true)
                el.look == PanelEl.Look.TILE -> {
                    val cols = max(if (big || w < 300 * dp) 3 else 4, (w / (104 * dp)).toInt()) // one-handed: whole words, not halves
                    val r = cell("tile", cols, 74 * dp)
                    placed += Placed(el, r, layoutText(el.label, tileP, r.width() - 8 * dp, 2, Layout.Alignment.ALIGN_CENTER, 0f))
                }
                el.look == PanelEl.Look.CELL -> placed += Placed(el, cell("cell", max(3, (w / (150 * dp)).toInt()), 46 * dp))
                else -> {
                    val bw = if (el.full) w - 2 * pad else if (el.iconOnly) 56 * dp else min(pillWidth(el), w - 2 * pad)
                    if (gridKind != null || lane != null || el.full || x - bw < pad - 0.5f) newline()
                    placed += Placed(el, RectF(x - bw, y, x, y + 42 * dp))
                    x -= bw + gap
                    rowH = 42 * dp
                }
            }
            is PanelEl.ThemeCard -> {
                val cols = max(3, (w / (140 * dp)).toInt())
                val cw = (w - 2 * pad - (cols - 1) * gap) / cols
                placed += Placed(el, cell("theme", cols, cw * MINI_RATIO + 28 * dp))
            }
            is PanelEl.Clip -> {
                val cols = if (el.full) 1 else max(2, (w / (240 * dp)).toInt())
                val cw = (w - 2 * pad - (cols - 1) * gap) / cols
                val sl = layoutText(el.kind.shown(el.text), clipP, cw - 24 * dp, if (el.full) 5 else 3, gap = 1f)
                // Cards of one row share the height of the tallest one: measure the neighbors too.
                var ch = sl.height + CLIP_EXTRA * dp
                if (!el.full) {
                    if (gridKind != "clip") { newline(); gridKind = "clip" }
                    val from = i - (if (gridAt == cols) 0 else gridAt)
                    for (j in from until min(els.size, from + cols)) (els[j] as? PanelEl.Clip)?.takeIf { !it.full }?.let {
                        ch = max(ch, layoutText(it.kind.shown(it.text), clipP, cw - 24 * dp, 3, gap = 1f).height + CLIP_EXTRA * dp)
                    }
                }
                val r = cell(if (el.full) "clip1" else "clip", cols, ch)
                placed += Placed(el, r, sl)
                var bx = r.left + 4 * dp
                fun small(label: String, icon: String, act: () -> Unit) {
                    placed += Placed(PanelEl.Btn(label, icon, look = PanelEl.Look.ICON, on = if (icon == "pin") el.pinned else null, action = act), RectF(bx, r.bottom - 38 * dp, bx + 38 * dp, r.bottom))
                    bx += 38 * dp
                }
                el.onPin?.let { small(if (el.pinned) "בטל נעיצה" else "נעץ", "pin", it) }
                // A pinned card has to be unpinned first, so it can't be deleted by a slip.
                if (!el.pinned) el.onDelete?.let { small("מחק מההיסטוריה", "trash", it) }
            }
            is PanelEl.Card -> {
                newline()
                val iw = w - 2 * pad - 28 * dp
                val sl = if (el.code) StaticLayout.Builder.obtain(CodeText.paint(el.text, colors.warn, colors.soft, colors.accentInk), 0, el.text.length, codeP, max(10, iw.toInt()))
                    .setTextDirection(TextDirectionHeuristics.LTR).setLineSpacing(3 * dp, 1f).setIncludePad(false).build() else layoutText(el.text, bodyP, iw, 600, gap = 3f)
                val head = if (el.title.isEmpty() && el.onCopy == null) 13 * dp else 40 * dp
                val r = RectF(pad, y, w - pad, y + max(head + sl.height + 13 * dp, 48 * dp))
                placed += Placed(el, r, sl)
                el.onCopy?.let { placed += Placed(PanelEl.Btn("העתק: ${el.title}", "copy", look = PanelEl.Look.ICON, action = it), RectF(r.left + 2 * dp, r.top, r.left + 48 * dp, r.top + 44 * dp)) }
                y = r.bottom + gap
            }
            is PanelEl.Meter -> {
                newline()
                placed += Placed(el, RectF(pad, y, w - pad, y + 52 * dp)); y += 52 * dp + gap
            }
            is PanelEl.Loading -> {
                newline()
                placed += Placed(el, RectF(pad, y, w - pad, y + 128 * dp)); y += 128 * dp + gap
            }
            is PanelEl.Empty -> {
                newline()
                val sl = layoutText(el.text, noteP, w - 72 * dp, 4, Layout.Alignment.ALIGN_CENTER)
                // Where there is little height, the words come before the drawing.
                val bh = (if (y + 120 * dp + sl.height > viewH) 34 else 114) * dp + sl.height + 6 * dp
                placed += Placed(el, RectF(pad, y, w - pad, y + bh), sl); y += bh + gap
            }
            is PanelEl.Pad -> {
                val r = cellRect(el.cell)
                val sl = layoutText(el.hint, noteP, r.width() - 24 * dp, 3, Layout.Alignment.ALIGN_CENTER)
                placed += Placed(el, r, sl, fixed = true)
                var tw = 0f; for (k in 0 until sl.lineCount) tw = max(tw, sl.getLineWidth(k))
                val hint = RectF(r.centerX() - tw / 2 - 7 * dp, r.centerY() - sl.height / 2f - 20 * dp, r.centerX() + tw / 2 + 7 * dp, r.centerY() + sl.height / 2f + 18 * dp)
                val step = 15 * dp; val nx = ((r.width() - 20 * dp) / step).toInt(); val ny = ((r.height() - 20 * dp) / step).toInt()
                val x0 = r.centerX() - (nx * step) / 2; val y0 = r.centerY() - (ny * step) / 2
                // The dots leave the hint's place free.
                val l = ArrayList<Float>()
                for (a in 0..nx) for (b in 0..ny) if (!hint.contains(x0 + a * step, y0 + b * step)) { l += x0 + a * step; l += y0 + b * step }
                dots = l.toFloatArray()
            }
        }
        newline(); closeGroup()
        contentH = y + 4 * dp
        if (foot.isNotEmpty()) layoutFooter(foot.map { it as PanelEl.Btn }, w, h)
        scrollY0 = scrollY0.coerceIn(0f, maxScroll())
    }

    private fun cellRect(f: RectF): RectF {
        val m = 7 * dp; val g = 3 * dp
        val w = width - 2 * m; val h = height - 2 * m
        return RectF(m + f.left * w + g, m + f.top * h + g, m + f.right * w - g, m + f.bottom * h - g)
    }

    /** The main action takes the free width at the right; the others shrink to icons when there is no room. */
    private fun layoutFooter(l: List<PanelEl.Btn>, w: Float, h: Float) {
        var pad = 12 * dp; var gap = 8 * dp; val bh = 44 * dp; val top = h - bh - 8 * dp
        val main = l.firstOrNull { it.style == BarStyle.CHIP_ACCENT }
        val rest = l.filter { it !== main }
        var free = w - 2 * pad - (l.size - 1) * gap
        val icons = rest.isNotEmpty() && (main?.let { pillWidth(it) } ?: 0f) + rest.sumOf { pillWidth(it).toDouble() } > free && rest.all { it.icon != null }
        // Large letters on a narrow phone: the main button still says all of it.
        val tight = icons && main != null && free - rest.size * (bh + 4 * dp) < pillWidth(main) - 14 * dp
        if (tight) { pad = 8 * dp; gap = 6 * dp; free = w - 2 * pad - (l.size - 1) * gap }
        val rw = rest.map { if (tight) bh else if (icons) bh + 4 * dp else pillWidth(it) }
        var x = w - pad
        fun put(b: PanelEl.Btn, bw: Float) { placed += Placed(b, RectF(x - bw, top, x, top + bh), fixed = true, text = if (icons && b !== main) "" else b.label); x -= bw + gap }
        main?.let { put(it, if (rest.isEmpty()) free else max(free - rw.sum(), 60 * dp)) }
        for ((i, b) in rest.withIndex()) put(b, rw[i])
    }

    private fun maxScroll() = max(0f, contentH - viewH)

    /** Where [p] is on the view now. */
    private fun screen(p: Placed, out: RectF): RectF {
        out.set(p.rect)
        if (!p.fixed) out.offset(p.lane?.scroll ?: 0f, -scrollY0)
        return out
    }

    override fun computeScroll() {
        if (!scroller.computeScrollOffset()) return
        val l = flingLane
        if (l != null) l.scroll = scroller.currX.toFloat().coerceIn(0f, l.max) else scrollY0 = scroller.currY.toFloat().coerceIn(0f, maxScroll())
        postInvalidateOnAnimation()
    }

    // ---------------- drawing ----------------

    /** The user's photo background (null = theme color); [bgOffsetY] = height of the strip above. */
    var bgImage: Bitmap? get() = background.photo; set(v) { background.photo = v }
    var bgOffsetY: Int get() = background.offsetY; set(v) { background.offsetY = v }

    override fun onDraw(c: Canvas) {
        background.draw(c, theme)
        val n = entrance.begin(c, 14 * dp)
        c.save()
        if (viewH < height) c.clipRect(0f, 0f, width.toFloat(), viewH)
        c.translate(0f, -scrollY0)
        for (g in groups) { if (g.bottom < scrollY0 || g.top > scrollY0 + viewH) continue; surface.fill(c, g, 20 * dp, colors.groupBg) }
        for (p in placed) {
            if (p.fixed || p.rect.bottom < scrollY0 || p.rect.top > scrollY0 + viewH) continue
            val lane = p.lane
            if (lane != null) { c.save(); c.translate(lane.scroll, 0f); drawOne(c, p); c.restore() } else drawOne(c, p)
        }
        c.restore()
        if (viewH < height) { paint.color = colors.line; c.drawRect(0f, viewH, width.toFloat(), viewH + max(1f, dp / 2), paint) }
        for (p in placed) if (p.fixed) drawOne(c, p)
        // A thin mark on the side: there is more below.
        val m = maxScroll()
        if (m > 12 * dp) {
            val bar = max(24 * dp, viewH * viewH / contentH); val top = 4 * dp + (viewH - bar - 8 * dp) * (scrollY0 / m)
            paint.color = KeyboardView.withAlpha(theme.label, if (dragging && dragLane == null) 0x70 else 0x38)
            c.drawRoundRect(2 * dp, top, 4.5f * dp, top + bar, 2 * dp, 2 * dp, paint)
        }
        c.restoreToCount(n)
    }

    private fun drawOne(c: Canvas, p: Placed) {
        val r = p.rect; val u = colors
        val down = p === pressed
        val shrink = down && (p.el is PanelEl.ThemeCard || p.el is PanelEl.Card || p.el is PanelEl.Btn && p.el.look != PanelEl.Look.ICON && p.el.look != PanelEl.Look.LINK)
        if (shrink) { c.save(); c.scale(0.965f, 0.965f, r.centerX(), r.centerY()) }
        when (val el = p.el) {
            is PanelEl.Title -> {
                tp.typeface = bold; tp.textSize = 13.5f * dp; tp.color = if (el.group) u.accentInk else u.soft; tp.textAlign = Paint.Align.RIGHT
                var x = r.right - 3 * dp
                if (el.icon != null) { Icons.draw(c, el.icon, x - 9 * dp, r.centerY(), 18 * dp, tp.color); x -= 25 * dp }
                val beside = el.btn?.let { b -> noteP.measureText(b.label) + (if (b.icon != null) 54 else 34) * dp } ?: 0f
                c.drawText(Draw.fitStart(el.text, x - r.left - beside, tp), x, Draw.base(r.centerY(), tp), tp)
            }
            is PanelEl.Body -> drawBody(c, el, p)
            is PanelEl.Picture -> drawPicture(c, el, r)
            is PanelEl.Thumb -> drawThumb(c, el, r, down)
            is PanelEl.Btn -> drawBtn(c, el, p, down)
            is PanelEl.ThemeCard -> drawTheme(c, el, r)
            is PanelEl.Clip -> {
                val rad = 16 * dp
                surface.card(c, r, rad, theme)
                if (down) surface.fill(c, r, rad, u.pressed)
                if (el.pinned) surface.stroke(c, r, rad, KeyboardView.withAlpha(u.accentInk, 0xA0), 1.5f * dp)
                clipP.color = u.ink
                c.save(); c.translate(r.left + 12 * dp, r.top + 11 * dp); p.layout?.draw(c); c.restore()
                val fy = r.bottom - 19 * dp
                val special = el.kind != ClipKind.TEXT
                Icons.draw(c, el.kind.icon, r.right - 20 * dp, fy, 15 * dp, if (special) u.accentInk else u.soft)
                tp.typeface = ui; tp.textSize = 12 * dp; tp.color = u.soft; tp.textAlign = Paint.Align.RIGHT
                // Next to the small buttons on a narrow card the caption may not fit; the icon says the kind.
                val left = r.left + (if (el.onPin == null) 12 * dp else if (el.pinned || el.onDelete == null) 44 * dp else 82 * dp)
                val room = r.right - 33 * dp - left
                if (room > 64 * dp || tp.measureText(el.note) <= room) c.drawText(Draw.fitStart(el.note, room, tp), r.right - 33 * dp, Draw.base(fy, tp), tp)
            }
            is PanelEl.Card -> drawCard(c, el, p, down)
            is PanelEl.Loading -> drawLoading(c, el, r)
            is PanelEl.Meter -> drawMeter(c, el, r, down)
            is PanelEl.Empty -> {
                val sl = p.layout ?: return; val top = r.bottom - sl.height - 6 * dp
                if (r.height() - sl.height > 100 * dp) { c.save(); c.scale(0.8f, 0.8f, r.centerX(), r.top + 42 * dp); drawEmptyArt(c, r.centerX(), r.top + 42 * dp, el.icon); c.restore() }
                tp.typeface = bold; tp.textSize = 15.5f * dp; tp.color = u.ink; tp.textAlign = Paint.Align.CENTER
                c.drawText(Draw.fitSmaller(el.title, r.width() - 8 * dp, tp), r.centerX(), top - 10 * dp, tp)
                noteP.color = u.soft
                c.save(); c.translate(r.centerX() - sl.width / 2f, top - 2 * dp); sl.draw(c); c.restore()
            }
            is PanelEl.Pad -> drawPad(c, el, p)
        }
        if (shrink) c.restore()
    }

    private fun drawBody(c: Canvas, el: PanelEl.Body, p: Placed) {
        val r = p.rect; val u = colors
        if (el.boxed) {
            surface.card(c, r, 16 * dp, theme)
            if (el.tone == PanelEl.Tone.RESULT) surface.stroke(c, r, 16 * dp, KeyboardView.withAlpha(u.accentInk, 0x90), 1.5f * dp)
        }
        val inset = if (el.boxed) 14 * dp else 4 * dp
        val color = when (el.tone) { PanelEl.Tone.NOTE -> u.soft; PanelEl.Tone.WARN -> u.warn; else -> u.ink }
        noteP.color = color; bodyP.color = color
        if (el.tone == PanelEl.Tone.WARN) Icons.draw(c, "warn", r.right - inset - 8 * dp, r.top + (if (el.boxed) 22 else 11) * dp, 17 * dp, color)
        c.save(); c.translate(r.left + inset, r.top + if (el.boxed) 13 * dp else 2 * dp); p.layout?.draw(c); c.restore()
    }

    private fun drawCard(c: Canvas, el: PanelEl.Card, p: Placed, down: Boolean) {
        val r = p.rect; val u = colors; val rad = 16 * dp
        surface.card(c, r, rad, theme)
        if (el.code) surface.fill(c, r, rad, KeyboardView.withAlpha(theme.label, 0x0C))
        if (down && el.action != null) surface.fill(c, r, rad, u.pressed)
        if (el.action != null) surface.stroke(c, r, rad, KeyboardView.withAlpha(u.accentInk, 0x70), 1.3f * dp)
        val head = el.title.isNotEmpty() || el.onCopy != null
        if (head) {
            var x = r.right - 14 * dp
            if (el.icon.isNotEmpty()) { Icons.draw(c, el.icon, x - 9 * dp, r.top + 21 * dp, 18 * dp, u.accentInk); x -= 26 * dp }
            tp.typeface = bold; tp.textSize = 13 * dp; tp.color = u.accentInk; tp.textAlign = Paint.Align.RIGHT
            c.drawText(Draw.fitStart(el.title, x - r.left - 52 * dp, tp), x, Draw.base(r.top + 21 * dp, tp), tp)
        }
        bodyP.color = u.ink; codeP.color = u.ink
        c.save(); c.translate(r.left + 14 * dp, r.top + (if (head) 40 else 13) * dp); p.layout?.draw(c); c.restore()
    }

    private fun drawBtn(c: Canvas, el: PanelEl.Btn, p: Placed, down: Boolean) {
        val r = p.rect; val u = colors
        val accent = el.style == BarStyle.CHIP_ACCENT || el.on == true
        when (el.look) {
            PanelEl.Look.TILE -> {
                val rad = 16 * dp
                val main = el.style == BarStyle.CHIP_ACCENT; val lit = el.on == true
                if (main) surface.accent(c, r, rad, u) else surface.card(c, r, rad, theme, if (lit) u.onTile else if (el.ai) u.aiTile else theme.key)
                if (lit) surface.stroke(c, r, rad, KeyboardView.withAlpha(u.onInk, 0x99), 1.3f * dp)
                if (down) surface.fill(c, r, rad, u.pressed)
                val fg = if (main) u.onAccent else u.ink
                val two = (p.layout?.lineCount ?: 1) > 1
                Icons.draw(c, el.icon ?: "wand", r.centerX(), r.top + (if (two) 21 else 24) * dp, (if (two) 22 else 24) * dp, if (lit) u.onInk else if (el.ai) u.aiInk else fg)
                tileP.color = fg
                val sl = p.layout ?: return
                c.save(); c.translate(r.centerX() - sl.width / 2f, r.top + (if (two) 52 else 55) * dp - sl.height / 2f); sl.draw(c); c.restore()
                // A switch shows its state with a dot as well, not by color alone.
                if (el.on != null) {
                    val x = r.left + 11 * dp; val y = r.top + 11 * dp
                    if (el.on) { paint.color = u.onInk; c.drawCircle(x, y, 3.2f * dp, paint) }
                    else { paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.3f * dp; paint.color = u.soft; c.drawCircle(x, y, 2.7f * dp, paint); paint.style = Paint.Style.FILL }
                }
            }
            PanelEl.Look.CELL -> {
                if (accent) surface.accent(c, r, 14 * dp, u) else surface.card(c, r, 14 * dp, theme)
                if (down) surface.fill(c, r, 14 * dp, u.pressed)
                tp.typeface = medium; tp.textSize = 14.5f * dp; tp.color = if (accent) u.onAccent else u.ink; tp.textAlign = Paint.Align.CENTER
                c.drawText(Draw.fitSmaller(el.label, r.width() - 12 * dp, tp), r.centerX(), Draw.base(r.centerY(), tp), tp)
            }
            PanelEl.Look.KEY -> {
                val rad = min(13 * dp, r.height() / 2.6f)
                val base = if (el.style == BarStyle.ICON) theme.fnKey else theme.key
                if (accent) surface.accent(c, r, rad, u) else surface.card(c, r, rad, theme, base)
                if (down) surface.fill(c, r, rad, u.pressed)
                var fg = if (accent) u.onAccent else u.ink
                if (!el.enabled || el.dim) fg = KeyboardView.withAlpha(fg, 0x66)
                val twoLines = !el.iconOnly && r.height() >= 43 * dp
                val size = if (el.iconOnly) min(24 * dp, r.height() * 0.56f) else min(20 * dp, r.height() * 0.5f)
                if (!twoLines && !el.iconOnly && r.width() > 100 * dp) { // low and wide (landscape): side by side
                    tp.typeface = medium; tp.textSize = 13 * dp; tp.color = fg; tp.textAlign = Paint.Align.RIGHT
                    val x = r.centerX() + (tp.measureText(el.label) + 24 * dp) / 2
                    if (el.icon != null) Icons.draw(c, el.icon, x - 9 * dp, r.centerY(), size, fg)
                    c.drawText(el.label, x - 24 * dp, Draw.base(r.centerY(), tp), tp)
                    return
                }
                if (el.icon != null) Icons.draw(c, el.icon, r.centerX(), if (twoLines) r.centerY() - 8 * dp else r.centerY(), size, fg)
                if (twoLines) {
                    tp.typeface = medium; tp.textSize = 11.5f * dp; tp.color = fg; tp.textAlign = Paint.Align.CENTER
                    c.drawText(Draw.fitSmaller(el.label, r.width() - 4 * dp, tp, 0.72f), r.centerX(), r.centerY() + 16.5f * dp, tp)
                }
            }
            PanelEl.Look.ICON -> {
                if (down) { paint.color = u.pressed; c.drawCircle(r.centerX(), r.centerY(), 16 * dp, paint) }
                Icons.draw(c, el.icon ?: "", r.centerX(), r.centerY(), 17 * dp, if (accent) u.accentInk else u.soft, filled = accent)
            }
            PanelEl.Look.LINK -> {
                if (down) surface.fill(c, r, r.height() / 2, u.pressed)
                tp.typeface = medium; tp.textSize = 12.5f * dp; tp.color = u.accentInk; tp.textAlign = Paint.Align.RIGHT
                var x = r.right - 11 * dp
                if (el.icon != null) { Icons.draw(c, el.icon, x - 7 * dp, r.centerY(), 15 * dp, tp.color); x -= 20 * dp }
                c.drawText(el.label, x, Draw.base(r.centerY(), tp), tp)
            }
            PanelEl.Look.PILL -> {
                val rad = r.height() / 2
                val fg = when { el.style == BarStyle.CHIP_DANGER -> 0xFFFFFFFF.toInt(); accent -> u.onAccent; else -> u.ink }
                when { el.style == BarStyle.CHIP_DANGER -> surface.fill(c, r, rad, u.danger); accent -> surface.accent(c, r, rad, u); else -> surface.card(c, r, rad, theme) }
                if (down) surface.fill(c, r, rad, u.pressed)
                val label = if (p.fixed) p.text else if (el.iconOnly) "" else el.label
                if (label.isEmpty()) { Icons.draw(c, el.icon ?: "", r.centerX(), r.centerY(), 20 * dp, fg); return }
                tp.typeface = medium; tp.textSize = 14 * dp; tp.color = fg; tp.textAlign = Paint.Align.RIGHT
                // Little room (a narrow phone): the icon goes first, then the letters get a bit smaller.
                val icon = el.icon != null && (!p.fixed || tp.measureText(label) <= r.width() - 44 * dp)
                val room = r.width() - (if (icon) 44 else 20) * dp
                tp.measureText(label).let { if (it > room) tp.textSize *= max(0.8f, room / it * 0.99f) }
                val s = Draw.fitStart(label, r.width() - (if (icon) 52 else if (p.fixed) 18 else 28) * dp, tp).let { if (p.fixed && icon) label else it }
                // Icon and label are centered together.
                val iw = if (icon) 25 * dp else 0f
                val x = r.centerX() + (tp.measureText(s) + iw) / 2
                if (icon) Icons.draw(c, el.icon ?: "", x - 9 * dp, r.centerY(), 18 * dp, fg)
                c.drawText(s, x - iw, Draw.base(r.centerY(), tp), tp)
            }
        }
    }

    private fun drawPicture(c: Canvas, el: PanelEl.Picture, r: RectF) {
        val rad = 14 * dp; val film = el.frames?.takeIf { it.isNotEmpty() && Draw.animates(this, animations) }
        val b = film?.get((SystemClock.uptimeMillis() / el.frameMs % film.size).toInt()) ?: el.bitmap
        if (film != null) postInvalidateDelayed(el.frameMs.toLong())
        c.save(); clip.reset(); clip.addRoundRect(r, rad, rad, Path.Direction.CW); c.clipPath(clip)
        if (b == null || b.isRecycled) { surface.fill(c, r, rad, colors.groupBg); Icons.draw(c, "image", r.centerX(), r.centerY(), 30 * dp, colors.soft) }
        else {
            if (el.checker) {
                paint.color = 0xFFFFFFFF.toInt(); c.drawRect(r, paint); paint.color = 0xFFE4E7EC.toInt(); val q = 9 * dp
                var row = 0; var y = r.top; while (y < r.bottom) { var x = r.left + (row % 2) * q; while (x < r.right) { c.drawRect(x, y, x + q, y + q, paint); x += 2 * q }; y += q; row++ }
            }
            paint.color = 0xFF000000.toInt(); paint.isFilterBitmap = true
            val s = min(r.width() / b.width, r.height() / b.height)
            r1.set(r.centerX() - b.width * s / 2, r.centerY() - b.height * s / 2, r.centerX() + b.width * s / 2, r.centerY() + b.height * s / 2)
            c.drawBitmap(b, null, r1, paint)
        }
        c.restore()
        surface.stroke(c, r, rad, KeyboardView.withAlpha(theme.label, 0x30), dp)
        if (el.zoom && b != null) { paint.color = 0xC4101216.toInt(); c.drawCircle(r.left + 18 * dp, r.bottom - 18 * dp, 13 * dp, paint); Icons.draw(c, "search", r.left + 18 * dp, r.bottom - 18 * dp, 15 * dp, 0xFFFFFFFF.toInt()) }
    }

    private fun drawThumb(c: Canvas, el: PanelEl.Thumb, r: RectF, down: Boolean) {
        val rad = 14 * dp; val u = colors
        surface.card(c, r, rad, theme)
        val b = el.bitmap
        if (b == null || b.isRecycled) Icons.draw(c, "image", r.centerX(), r.centerY() - 8 * dp, 26 * dp, u.soft)
        else {
            c.save()
            clip.reset(); clip.addRoundRect(r, rad, rad, Path.Direction.CW); c.clipPath(clip)
            // Center-crop the picture into the tile.
            val sx = r.width() / b.width; val sy = r.height() / b.height; val s = if (el.grid && b.hasAlpha()) min(sx, sy) * 0.92f else max(sx, sy)
            r1.set(r.centerX() - b.width * s / 2, r.centerY() - b.height * s / 2, r.centerX() + b.width * s / 2, r.centerY() + b.height * s / 2)
            paint.color = 0xFF000000.toInt(); paint.isFilterBitmap = true
            c.drawBitmap(b, null, r1, paint)
            c.restore()
        }
        if (el.caption.isNotEmpty()) { // a small tag that stays readable on any picture
            tp.typeface = medium; tp.textSize = 10.5f * dp; tp.textAlign = Paint.Align.CENTER; tp.color = 0xFFFFFFFF.toInt()
            val s = Draw.fitSmaller(el.caption, r.width() - 12 * dp, tp, 0.85f); val tw = min(tp.measureText(s) / 2 + 7 * dp, r.width() / 2 - 2 * dp)
            r1.set(r.centerX() - tw, r.bottom - 24 * dp, r.centerX() + tw, r.bottom - 6 * dp)
            surface.fill(c, r1, 9 * dp, 0xC4101216.toInt())
            c.drawText(s, r.centerX(), Draw.base(r1.centerY(), tp), tp)
        }
        if (down) surface.fill(c, r, rad, KeyboardView.withAlpha(theme.accent, 0x66))
        surface.stroke(c, r, rad, KeyboardView.withAlpha(theme.label, 0x30), dp)
    }

    private fun drawTheme(c: Canvas, el: PanelEl.ThemeCard, r: RectF) {
        val u = colors; val ph = r.width() * MINI_RATIO
        val rad = ph * 0.13f
        r1.set(r.left, r.top, r.right, r.top + ph)
        ThemeMini.draw(c, r1, el.theme, context, this) // keeps its own picture cache
        if (el.selected) {
            r1.inset(-3.5f * dp, -3.5f * dp); surface.stroke(c, r1, rad + 3.5f * dp, u.accentInk, 2.2f * dp)
            val x = r.left + 13 * dp; val y = r.top + 13 * dp
            paint.color = u.accent; c.drawCircle(x, y, 9.5f * dp, paint); Icons.draw(c, "done", x, y, 13 * dp, u.onAccent)
        }
        tp.typeface = if (el.selected) bold else medium; tp.textSize = 12.5f * dp; tp.color = if (el.selected) u.accentInk else u.ink; tp.textAlign = Paint.Align.CENTER
        c.drawText(Draw.fitSmaller(el.theme.name, r.width(), tp), r.centerX(), Draw.base(r.top + ph + 15 * dp, tp), tp)
    }

    private fun drawMeter(c: Canvas, el: PanelEl.Meter, r: RectF, down: Boolean) {
        val u = colors
        surface.card(c, r, 16 * dp, theme, u.aiTile); if (down) surface.fill(c, r, 16 * dp, KeyboardView.withAlpha(u.ink, 0x18))
        val mid = r.top + 20 * dp
        tp.typeface = medium; tp.textSize = 14.5f * dp; tp.color = u.ink; tp.textAlign = Paint.Align.RIGHT
        val room = r.width() - 28 * dp; val main = Draw.fitStart(el.text, room, tp); val used = tp.measureText(main)
        c.drawText(main, r.right - 14 * dp, Draw.base(mid, tp), tp)
        tp.textSize = 12.5f * dp; tp.color = u.soft; tp.textAlign = Paint.Align.LEFT
        if (tp.measureText(el.side) < room - used - 10 * dp) c.drawText(el.side, r.left + 14 * dp, Draw.base(mid, tp), tp)
        val y = r.top + 36 * dp; val l = r.left + 14 * dp; val e = r.right - 14 * dp
        paint.color = KeyboardView.withAlpha(u.ink, 0x28); c.drawRoundRect(l, y, e, y + 6 * dp, 3 * dp, 3 * dp, paint)
        // It empties toward the right, where reading starts.
        if (el.part > 0) { paint.color = if (el.low) u.warn else u.aiInk; c.drawRoundRect(e - maxOf(6 * dp, (e - l) * el.part), y, e, y + 6 * dp, 3 * dp, 3 * dp, paint) }
    }

    private var shimmer: LinearGradient? = null
    private val shimmerM = Matrix()

    private fun drawLoading(c: Canvas, el: PanelEl.Loading, r: RectF) {
        val u = colors; val moving = Draw.animates(this, animations)
        surface.card(c, r, 16 * dp, theme, u.aiTile)
        val t = (SystemClock.uptimeMillis() % 1400) / 1400f
        val pulse = if (moving) 1f + 0.12f * kotlin.math.sin(t * 2 * Math.PI).toFloat() else 1f
        Icons.draw(c, "ai", r.right - 26 * dp, r.top + 25 * dp, 22 * dp * pulse, u.aiInk)
        tp.typeface = medium; tp.textSize = 14.5f * dp; tp.color = u.ink; tp.textAlign = Paint.Align.RIGHT
        c.drawText(Draw.fitStart(el.text, r.width() - 64 * dp, tp), r.right - 46 * dp, Draw.base(r.top + 25 * dp, tp), tp)
        val lo = KeyboardView.withAlpha(u.aiInk, 0x30)
        val g = shimmer ?: LinearGradient(0f, 0f, 140 * dp, 0f, intArrayOf(lo, KeyboardView.withAlpha(u.aiInk, 0x88), lo), null, Shader.TileMode.CLAMP).also { shimmer = it }
        paint.color = 0xFF000000.toInt()
        // The light runs right-to-left, like the text that is on its way.
        shimmerM.setTranslate(if (moving) r.right - t * (r.width() + 140 * dp) else r.centerX() - 70 * dp, 0f); g.setLocalMatrix(shimmerM)
        paint.shader = g
        for (i in 0..2) {
            val y = r.top + 54 * dp + i * 21 * dp
            c.drawRoundRect(if (i == 2) r.left + r.width() * 0.42f else r.left + 16 * dp, y, r.right - 16 * dp, y + 11 * dp, 5.5f * dp, 5.5f * dp, paint)
        }
        paint.shader = null
        if (moving) postInvalidateOnAnimation()
    }

    /** Two loose notes behind a clipboard: "nothing copied yet". */
    private fun drawEmptyArt(c: Canvas, cx: Float, cy: Float, icon: String?) {
        val u = colors
        paint.color = u.groupBg; c.drawCircle(cx, cy, 50 * dp, paint)
        fun note(dx: Float, dy: Float, deg: Float, color: Int) {
            c.save(); c.translate(cx + dx * dp, cy + dy * dp); c.rotate(deg)
            r1.set(-21 * dp, -26 * dp, 21 * dp, 26 * dp); surface.fill(c, r1, 7 * dp, color)
            surface.stroke(c, r1, 7 * dp, KeyboardView.withAlpha(u.accentInk, 0x50), dp)
            c.restore()
        }
        note(-24f, 3f, -14f, KeyboardView.blend(u.tile, theme.accent, 0.14f))
        note(24f, 3f, 14f, KeyboardView.blend(u.tile, theme.accent, 0.24f))
        r1.set(cx - 25 * dp, cy - 30 * dp, cx + 25 * dp, cy + 34 * dp)
        surface.fill(c, r1, 9 * dp, KeyboardView.blend(u.tile, if (theme.light) 0xFFFFFFFF.toInt() else theme.label, if (theme.light) 0.6f else 0.08f))
        surface.stroke(c, r1, 9 * dp, u.accentInk, 2 * dp)
        if (icon != null) Icons.draw(c, icon, cx, cy + 2 * dp, 32 * dp, u.accentInk)
        else { r1.set(cx - 11 * dp, cy - 36 * dp, cx + 11 * dp, cy - 24 * dp); surface.fill(c, r1, 5 * dp, u.accentInk) }
        paint.color = KeyboardView.withAlpha(u.accentInk, 0x70)
        if (icon == null) for (i in 0..2) { val y = cy - 10 * dp + i * 12 * dp; c.drawRoundRect(cx - (if (i == 2) 0f else 14f) * dp, y, cx + 14 * dp, y + 4 * dp, 2 * dp, 2 * dp, paint) }
        Icons.draw(c, "ai", cx + 50 * dp, cy - 30 * dp, 20 * dp, u.accentInk)
        paint.color = u.accentInk; c.drawCircle(cx - 48 * dp, cy - 26 * dp, 2.4f * dp, paint); c.drawCircle(cx - 56 * dp, cy + 20 * dp, 1.7f * dp, paint)
    }

    private fun drawPad(c: Canvas, el: PanelEl.Pad, p: Placed) {
        val r = p.rect; val u = colors; val on = pad === el
        surface.card(c, r, 16 * dp, theme, theme.fnKey)
        if (on) surface.stroke(c, r, 16 * dp, KeyboardView.withAlpha(u.accentInk, 0xB0), 1.5f * dp)
        paint.color = KeyboardView.withAlpha(theme.label, 0x26); paint.strokeWidth = 2.2f * dp; paint.strokeCap = Paint.Cap.ROUND
        c.drawPoints(dots, paint)
        if (on) {
            c.save(); clip.reset(); clip.addRoundRect(r, 16 * dp, 16 * dp, Path.Direction.CW); c.clipPath(clip)
            paint.color = KeyboardView.withAlpha(u.accentInk, 0x2E); c.drawCircle(lastX, lastY, 34 * dp, paint)
            paint.color = KeyboardView.withAlpha(u.accentInk, 0x70); c.drawCircle(lastX, lastY, 13 * dp, paint)
            c.restore()
        } else {
            val sl = p.layout ?: return
            val top = r.centerY() - (sl.height + 30 * dp) / 2
            Icons.draw(c, "cursor", r.centerX(), top + 11 * dp, 22 * dp, u.accentInk)
            noteP.color = u.soft
            c.save(); c.translate(r.centerX() - sl.width / 2f, top + 28 * dp); sl.draw(c); c.restore()
        }
    }

    // ---------------- touch ----------------

    private fun actionOf(el: PanelEl): (() -> Unit)? = when (el) {
        is PanelEl.Btn -> if (el.enabled) el.action else null
        is PanelEl.Thumb -> el.action
        is PanelEl.Picture -> el.action
        is PanelEl.ThemeCard -> el.action
        is PanelEl.Clip -> el.action
        is PanelEl.Card -> el.action
        is PanelEl.Meter -> el.action
        else -> null
    }
    private fun longOf(el: PanelEl): (() -> Unit)? = when (el) { is PanelEl.Btn -> el.onLong; is PanelEl.Clip -> el.onPin; is PanelEl.Thumb -> el.onLong; else -> null }

    private fun hit(x: Float, y: Float): Placed? = placed.lastOrNull { p ->
        (p.el is PanelEl.Pad || actionOf(p.el) != null) && (p.fixed || y < viewH) && touchRect(p, r1).contains(x, y)
    }
    /** Where [p] can be tapped: the small button of a title is 48dp high, taller than its picture. */
    private fun touchRect(p: Placed, out: RectF): RectF {
        screen(p, out)
        if ((p.el as? PanelEl.Btn)?.look == PanelEl.Look.LINK) { out.bottom += 3 * dp; out.top -= 13 * dp }
        return out
    }

    private fun release() {
        timer.removeCallbacks(longRunnable); timer.removeCallbacks(repeatRunnable)
        pressed = null; pad = null; pointer = -1; vt?.recycle(); vt = null; invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroller.forceFinished(true)
                pointer = e.getPointerId(0)
                downX = e.x; downY = e.y; lastX = e.x; lastY = e.y; dragging = false; dragLane = null; longFired = false
                vt?.recycle(); vt = VelocityTracker.obtain(); vt?.addMovement(e)
                val p = hit(e.x, e.y)
                val el = p?.el
                if (el is PanelEl.Pad) { pad = el; padX = 0f; padY = 0f; padMoved = false }
                else {
                    pressed = p
                    if (el is PanelEl.Btn && el.repeat) { tick(); timer.postDelayed(repeatRunnable, REPEAT_AFTER_MS); el.action() }
                    else if (el != null && longOf(el) != null) timer.postDelayed(longRunnable, 450)
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val i = e.findPointerIndex(pointer); if (i < 0) return true
                val x = e.getX(i); val y = e.getY(i)
                val pd = pad
                if (pd != null) { movePad(pd, x - lastX, y - lastY); lastX = x; lastY = y; invalidate(); return true }
                vt?.addMovement(e)
                val held = (pressed?.el as? PanelEl.Btn)?.repeat == true
                if (!dragging && !held && !longFired) {
                    val dx = abs(x - downX); val dy = abs(y - downY)
                    if (max(dx, dy) > 8 * dp) {
                        dragLane = if (dx > dy) lanes.firstOrNull { it.max > 0 && downY + scrollY0 in it.top..it.bottom } else null
                        if (dragLane != null || dy > 8 * dp) { dragging = true; pressed = null; timer.removeCallbacks(longRunnable) }
                    }
                }
                if (dragging) {
                    val l = dragLane
                    if (l != null) l.scroll = (l.scroll + x - lastX).coerceIn(0f, l.max) else scrollY0 = (scrollY0 - (y - lastY)).coerceIn(0f, maxScroll())
                    invalidate()
                }
                lastX = x; lastY = y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                if (pointer < 0 || e.getPointerId(i) != pointer) return true
                val x = e.getX(i); val y = e.getY(i)
                val p = pressed; val pd = pad; val wasDrag = dragging
                if (wasDrag) {
                    vt?.addMovement(e); vt?.computeCurrentVelocity(1000)
                    flingLane = dragLane
                    val l = dragLane
                    if (l != null) scroller.fling(l.scroll.toInt(), 0, (vt?.getXVelocity(pointer) ?: 0f).toInt(), 0, 0, l.max.toInt(), 0, 0)
                    else scroller.fling(0, scrollY0.toInt(), 0, -(vt?.getYVelocity(pointer) ?: 0f).toInt(), 0, 0, 0, maxScroll().toInt())
                    postInvalidateOnAnimation()
                }
                dragging = false
                release()
                if (pd != null) {
                    if (!padMoved) {
                        val now = SystemClock.uptimeMillis()
                        if (now - padTapAt < 350) { padTapAt = 0; tick(); pd.onDouble() } else padTapAt = now
                    }
                } else if (!wasDrag && !longFired && p != null && (p.el as? PanelEl.Btn)?.repeat != true && touchRect(p, r1).contains(x, y)) { tick(); actionOf(p.el)?.invoke() }
            }
            MotionEvent.ACTION_CANCEL -> { dragging = false; release() }
        }
        return true
    }

    private fun tick() = performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)

    /** Turns finger movement into cursor steps: a letter every ~10dp sideways, a line every ~26dp up or down. */
    private fun movePad(p: PanelEl.Pad, dx: Float, dy: Float) {
        padX += dx; padY += dy
        val sx = (padX / (10 * dp)).toInt(); val sy = (padY / (26 * dp)).toInt()
        if (sx == 0 && sy == 0) return
        padMoved = true
        padX -= sx * 10 * dp; padY -= sy * 26 * dp
        // Moving along a line: small wobble up and down doesn't add up to a line jump (and the other way round).
        if (sx != 0) padY *= 0.4f
        if (sy != 0) padX *= 0.4f
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        p.onMove(sx, sy)
    }

    // ---------------- TalkBack ----------------

    private var nodes: A11yNodes? = null
    /** For who can't see that the waiting is over: what came. null = still being made (it can be cancelled). */
    private fun ended(l: List<PanelEl>): String? = if (l.any { it is PanelEl.Loading || it is PanelEl.Btn && it.label == "ביטול" }) null else
        l.firstNotNullOfOrNull { e -> when (e) {
            is PanelEl.Body -> if (e.tone == PanelEl.Tone.WARN) e.text else if (e.tone == PanelEl.Tone.RESULT) "התשובה מוכנה: " + e.text else null
            is PanelEl.Card -> "התשובה מוכנה: " + e.text; is PanelEl.Picture -> e.desc; else -> null
        } }?.take(400)
    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = nodes ?: object : A11yNodes(this) {
        override fun items() = placed.map { p ->
            val r = Rect(); touchRect(p, RectF()).roundOut(r)
            val el = p.el
            when (el) {
                is PanelEl.Title -> A11yItem(el.text, r, clickable = false, heading = true)
                is PanelEl.Body -> A11yItem(el.text, r, clickable = false)
                is PanelEl.Thumb -> A11yItem(listOf(el.desc, el.caption).filter { it.isNotEmpty() }.joinToString(", "), r, longLabel = el.longLabel)
                is PanelEl.Picture -> A11yItem(el.desc, r, clickable = el.action != null)
                is PanelEl.Btn -> A11yItem(el.label, r, on = el.on ?: if (el.look == PanelEl.Look.CELL) el.style == BarStyle.CHIP_ACCENT else null, enabled = el.enabled)
                is PanelEl.ThemeCard -> A11yItem("ערכת נושא ${el.theme.name}", r, on = el.selected)
                is PanelEl.Clip -> A11yItem("${el.text}, ${el.note}" + if (el.pinned) ", נעוץ" else "", r, longLabel = if (el.onPin == null) null else if (el.pinned) "ביטול נעיצה" else "נעיצה")
                is PanelEl.Card -> A11yItem(listOf(el.title, el.text).filter { it.isNotEmpty() }.joinToString(". "), r, clickable = el.action != null)
                is PanelEl.Meter -> A11yItem("${el.text}. ${el.side}", r)
                is PanelEl.Loading -> A11yItem(el.text, r, clickable = false)
                is PanelEl.Empty -> A11yItem("${el.title}. ${el.text}", r, clickable = false)
                is PanelEl.Pad -> A11yItem(el.hint, r, clickable = false)
            }
        }
        override fun press(index: Int, long: Boolean) { val el = placed.getOrNull(index)?.el ?: return; (if (long) longOf(el) else actionOf(el))?.invoke() }
        override fun canScroll(forward: Boolean) = if (forward) scrollY0 < maxScroll() - 1 else scrollY0 > 1
        override fun scroll(forward: Boolean): Boolean {
            if (!canScroll(forward)) return false
            scrollY0 = (scrollY0 + (if (forward) 1 else -1) * viewH * 0.8f).coerceIn(0f, maxScroll()); invalidate(); return true
        }
        override fun reveal(index: Int) {
            val p = placed.getOrNull(index) ?: return
            if (p.fixed) return
            if (p.rect.top < scrollY0) scrollY0 = (p.rect.top - 8 * dp).coerceIn(0f, maxScroll())
            else if (p.rect.bottom > scrollY0 + viewH) scrollY0 = (p.rect.bottom - viewH + 8 * dp).coerceIn(0f, maxScroll())
            p.lane?.let { l -> if (p.rect.left + l.scroll < 0) l.scroll = (12 * dp - p.rect.left).coerceIn(0f, l.max) else if (p.rect.right + l.scroll > width) l.scroll = (width - 12 * dp - p.rect.right).coerceIn(0f, l.max) }
            invalidate()
        }
    }.also { nodes = it }

    override fun dispatchHoverEvent(e: MotionEvent): Boolean =
        (accessibilityNodeProvider as A11yNodes).hover(e) || super.dispatchHoverEvent(e)

    private companion object {
        const val MINI_RATIO = 0.62f
        /** Room in a clip card around its text: padding and the line with the kind and the small buttons (dp). */
        const val CLIP_EXTRA = 50
        const val REPEAT_AFTER_MS = 380L
        const val REPEAT_MS = 48L
    }
}
