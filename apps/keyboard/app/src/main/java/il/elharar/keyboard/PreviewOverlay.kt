package il.elharar.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Transparent layer above the keyboard + strip that draws key previews and long-press popups. Never takes touches. */
class PreviewOverlay(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    private var theme: KbTheme = Themes.ALL[0]
    private var previewRect: RectF? = null
    private var previewLabel = ""
    private var previewFont: Typeface = Typeface.DEFAULT

    private var popupItems: List<String> = emptyList()
    private val popupCells = ArrayList<RectF>()
    private var popupBox = RectF()
    private var popupSel = -1
    private var popupFont: Typeface = Typeface.DEFAULT

    /** Quick scale-in and fade-out; off when animations are off. */
    var animate = false
    private var shownAt = 0L
    /** The last bubble, fading away after the finger left. */
    private var ghostRect: RectF? = null
    private var ghostAt = 0L
    private val bubble = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val tip = Path()
    private val ink = Rect()

    init { isClickable = false; isFocusable = false }

    override fun onTouchEvent(event: MotionEvent?) = false

    /**
     * Never ask for height of our own: the keyboard's height must come from the strip + keys only.
     * (A plain View takes all the height it is offered, which made the keyboard fill the whole screen.)
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(heightMeasureSpec) else 0
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), h)
    }

    fun showPreview(keyRect: RectF, label: String, t: KbTheme, font: Typeface) {
        theme = t; previewLabel = label; previewFont = font
        val w = max(keyRect.width() * 1.18f, 42 * dp)
        val h = keyRect.height() * 1.22f
        val cx = if (width > w + 4 * dp) keyRect.centerX().coerceIn(w / 2 + 2 * dp, width - w / 2 - 2 * dp) else keyRect.centerX()
        val bottom = keyRect.top - 6 * dp
        // While typing fast the bubble only pops for the first letter; from then on it is simply there.
        val pop = previewRect == null && ghostRect == null
        previewRect = RectF(cx - w / 2, bottom - h, cx + w / 2, bottom).also { if (it.top < 0) it.offset(0f, -it.top) }
        ghostRect = null; if (pop || !animate) shownAt = SystemClock.uptimeMillis()
        shape(previewRect!!, keyRect.centerX())
        invalidate()
    }

    fun showPopup(keyRect: RectF, items: List<String>, t: KbTheme, font: Typeface) {
        theme = t; popupItems = items; popupFont = font; previewRect = null; ghostRect = null
        shownAt = SystemClock.uptimeMillis()
        // Whole words (".co.il") need room; the wide keys of the number pad do not make wide cells.
        text.typeface = font; text.textSize = keyRect.height() * 1.05f * WORD_SIZE
        val word = items.maxOf { if (it.length > 2) text.measureText(it) + 14 * dp else 0f }
        val cellW = max(keyRect.width() * 0.95f, 38 * dp).coerceAtMost(54 * dp).coerceAtLeast(word)
        val fit = max(1, ((width - 12 * dp) / cellW).toInt()).coerceAtMost(8)
        val rows = ceil(items.size / fit.toFloat()).toInt()
        val perRow = ceil(items.size / rows.toFloat()).toInt() // rows of the same length
        // Near the top edge the cells get lower rather than lie on the key.
        val cellH = min(keyRect.height() * 1.05f, max(36 * dp, (keyRect.top - 12 * dp) / rows))
        val boxW = perRow * cellW + 8 * dp
        val boxH = rows * cellH + 8 * dp
        // The first item is right above the finger; the others go on to the right, or to the left near the right edge.
        val cx = keyRect.centerX(); val far = (perRow - 0.5f) * cellW + 6 * dp
        val first = when { cx + far <= width -> 0; cx - far >= 0 -> perRow - 1; else -> ((cx - 6 * dp) / cellW).toInt().coerceIn(0, perRow - 1) }
        val cols = (0 until perRow).sortedBy { kotlin.math.abs(it - first) }
        var left = cx - (first + 0.5f) * cellW - 4 * dp
        left = max(2 * dp, min(left, width - boxW - 2 * dp)) // never throws, even on a very narrow screen
        var top = keyRect.top - boxH - 4 * dp
        if (top < 0) top = 0f
        popupBox = RectF(left, top, left + boxW, top + boxH)
        shape(popupBox, Float.NaN)
        popupCells.clear()
        // Item 0 sits closest to the finger (bottom row, nearest the key).
        for (i in items.indices) {
            val r = rows - 1 - i / perRow
            val c = cols[i % perRow]
            val x = left + 4 * dp + c * cellW
            val y = top + 4 * dp + r * cellH
            popupCells += RectF(x, y, x + cellW, y + cellH)
        }
        popupSel = 0
        invalidate()
    }

    fun popupTrack(x: Float, y: Float) {
        if (popupCells.isEmpty()) return
        var best = popupSel
        var bestD = Float.MAX_VALUE
        for ((i, r) in popupCells.withIndex()) {
            val dx = if (x < r.left) r.left - x else if (x > r.right) x - r.right else 0f
            val dy = if (y < r.top) r.top - y else if (y > r.bottom) (y - r.bottom) * 0.25f else 0f
            val d = dx * dx + dy * dy
            if (d < bestD) { bestD = d; best = i }
        }
        if (best != popupSel) { popupSel = best; invalidate() }
    }

    fun popupSelection(): String? = popupItems.getOrNull(popupSel)
    internal fun previewRectForTest() = previewRect
    internal fun previewFontForTest() = previewFont
    internal fun popupCellsForTest(): List<RectF> = popupCells
    internal fun popupBoxForTest() = popupBox

    fun hide() {
        if (previewRect == null && popupItems.isEmpty()) return
        ghostRect = if (animate) previewRect else null; ghostAt = SystemClock.uptimeMillis()
        previewRect = null; popupItems = emptyList(); popupCells.clear(); popupSel = -1
        invalidate()
    }

    /** The bubble's outline: smooth corners and, for a key preview, a small drop pointing at the key ([tipX]). */
    private fun shape(r: RectF, tipX: Float) {
        bubble.reset(); KeyForm.smooth(bubble, r, 13 * dp)
        fill.shader = LinearGradient(0f, r.top, 0f, r.bottom, face(if (theme.light) 1f else 0.20f), face(if (theme.light) 0.55f else 0.09f), Shader.TileMode.CLAMP)
        if (tipX.isNaN()) return
        val x = tipX.coerceIn(r.left + 20 * dp, max(r.left + 20 * dp, r.right - 20 * dp)); val b = r.bottom
        tip.reset(); tip.moveTo(x - 9 * dp, b - 1); tip.cubicTo(x - 4 * dp, b, x - 3 * dp, b + 5.5f * dp, x, b + 5.5f * dp)
        tip.cubicTo(x + 3 * dp, b + 5.5f * dp, x + 4 * dp, b, x + 9 * dp, b - 1); tip.close()
        bubble.op(tip, Path.Op.UNION)
    }

    /** The key's color lifted towards the light: a bubble floats above the keys. */
    private fun face(lift: Float) = KeyboardView.blend(KeyboardView.solidKey(theme), if (theme.light) 0xFFFFFFFF.toInt() else theme.label, lift)

    /** A soft shadow from a few widening outlines (a blur mask is not available on every GPU canvas). */
    private fun floatingShape(c: Canvas) {
        c.save(); c.translate(0f, 2.4f * dp)
        paint.style = Paint.Style.STROKE; paint.strokeJoin = Paint.Join.ROUND; paint.color = 0xFF000000.toInt()
        for (i in 9 downTo 1) { paint.strokeWidth = i * 1.35f * dp; paint.alpha = if (theme.light) 6 else 14; c.drawPath(bubble, paint) }
        paint.style = Paint.Style.FILL; paint.alpha = 40; c.drawPath(bubble, paint); paint.alpha = 255
        c.restore()
        c.drawPath(bubble, fill)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1f * dp
        paint.color = if (theme.light) KeyboardView.withAlpha(theme.accent, 70) else KeyboardView.withAlpha(0xFFFFFFFF.toInt(), 46)
        c.drawPath(bubble, paint); paint.style = Paint.Style.FILL
    }

    private fun drawPreview(c: Canvas, pr: RectF) {
        floatingShape(c)
        text.typeface = previewFont; text.color = theme.label; text.textSize = pr.height() * 0.56f
        // Centered by what is actually drawn: a preview shows one letter alone, there is no line to keep.
        text.getTextBounds(previewLabel, 0, previewLabel.length, ink)
        c.drawText(previewLabel, pr.centerX(), pr.centerY() - ink.exactCenterY(), text)
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        // Pops out of the key: fast, with a tiny overshoot.
        val q = if (animate) min(1f, (now - shownAt) / POP_MS) else 1f
        val e = 1f - (1f - q) * (1f - q); val s = 0.72f + 0.28f * e + 0.05f * kotlin.math.sin(e * Math.PI.toFloat())
        previewRect?.let { pr ->
            c.save(); c.scale(s, s, pr.centerX(), pr.bottom); drawPreview(c, pr); c.restore()
            if (q < 1f) postInvalidateOnAnimation()
        }
        ghostRect?.let { g ->
            val f = (now - ghostAt) / LEAVE_MS
            if (f >= 1f) ghostRect = null
            else {
                c.saveLayerAlpha(g.left - 8 * dp, g.top - 6 * dp, g.right + 8 * dp, g.bottom + 12 * dp, ((1 - f) * 255).toInt())
                c.scale(1f - 0.12f * f, 1f - 0.12f * f, g.centerX(), g.bottom); drawPreview(c, g); c.restore()
                postInvalidateOnAnimation()
            }
        }
        if (popupItems.isNotEmpty()) {
            c.save(); c.scale(s, s, popupBox.centerX(), popupBox.bottom)
            floatingShape(c)
            for ((i, cell) in popupCells.withIndex()) {
                val sel = i == popupSel
                if (sel) {
                    paint.color = 0xFF000000.toInt()
                    paint.shader = LinearGradient(cell.left, cell.top, cell.right, cell.bottom, theme.accent, theme.accent2, Shader.TileMode.CLAMP)
                    c.drawRoundRect(cell.left + 2 * dp, cell.top + 2 * dp, cell.right - 2 * dp, cell.bottom - 2 * dp, 9 * dp, 9 * dp, paint); paint.shader = null
                }
                val item = popupItems[i]
                text.typeface = popupFont
                text.color = if (sel) theme.accentLabel else theme.label
                text.textSize = cell.height() * (if (item.length > 2) WORD_SIZE else 0.44f)
                c.drawText(item, cell.centerX(), cell.centerY() - (text.ascent() + text.descent()) / 2, text)
            }
            c.restore()
            if (q < 1f) postInvalidateOnAnimation()
        }
    }

    private companion object {
        /** Text size of items like ".com" (share of the cell's height). */
        const val WORD_SIZE = 0.30f
        const val POP_MS = 90f
        const val LEAVE_MS = 80f
    }
}
