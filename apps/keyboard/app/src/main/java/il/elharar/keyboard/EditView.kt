package il.elharar.keyboard

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** The photo being edited, and what fingers do on it. It only suggests a new [PhotoState]; the activity keeps them. */
@SuppressLint("ViewConstructor")
class EditView(private val ui: Ui, private val host: Host) : View(ui.ctx) {
    interface Host {
        val photo: Photo?
        val state: PhotoState?
        /** [done] = the finger is up: one step for undo. */
        fun change(s: PhotoState, done: Boolean)
        /** Something on the photo was chosen ([id]) or left (null). */
        fun chosen(id: Long?)
        /** A second tap on the chosen thing. */
        fun again(id: Long)
    }
    /** MOVE: things on the photo; HIDE and PEN: the finger draws; CROP: the frame. */
    enum class Mode { MOVE, HIDE, PEN, CROP }

    var mode = Mode.MOVE; set(v) { if (field != v) { field = v; if (v != Mode.MOVE) selected = null; line = null; invalidate() } }
    var selected: Long? = null; set(v) { field = v; invalidate() }
    var penColor = 0xFFFF3B5C.toInt(); var penWidth = 1.4f; var penGlow = false
    /** Width / height of the crop frame; null = free. */
    var ratio: Float? = null
    /** Holding a finger on the photo shows it as it was. */
    var comparing = false; private set

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val m = Matrix(); private val inv = Matrix(); private val pt = FloatArray(2)
    private var line: ArrayList<Float>? = null
    private var id0 = -1; private var id1 = -1
    private var downX = 0f; private var downY = 0f; private var lx = 0f; private var ly = 0f
    private var moved = false; private var from: PhotoState? = null
    private var grabX = 0f; private var grabY = 0f; private var span0 = 0f; private var ang0 = 0f; private var base: PhotoItem? = null; private var midX = 0f; private var midY = 0f
    private var handle = 0
    private val slop = ui.dp(6f)
    private val compare = Runnable { if (!moved && id1 < 0 && line == null) { comparing = true; invalidate() } }

    init { contentDescription = "התמונה שנערכת"; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES }

    /** The part of the photo that is on the screen: all of it while cropping, otherwise what stays. */
    private fun shown(s: PhotoState) = if (mode == Mode.CROP) RectF(0f, 0f, s.w, s.h) else s.crop
    private fun place(s: PhotoState) {
        val r = shown(s); val pad = if (mode == Mode.CROP) ui.dp(20f) else ui.dp(8f)
        val k = min((width - 2 * pad) / r.width(), (height - 2 * pad) / r.height()).coerceAtLeast(1e-3f)
        m.setTranslate(-r.centerX(), -r.centerY()); m.postScale(k, k); m.postTranslate(width / 2f, height / 2f); m.invert(inv)
    }
    private val scale: Float get() = m.mapRadius(1f)
    private fun photoPoint(x: Float, y: Float): FloatArray { pt[0] = x; pt[1] = y; inv.mapPoints(pt); return pt }

    private fun nothing(c: Canvas) {
        val x = width / 2f; val y = height / 2f; val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ui.soft; textAlign = Paint.Align.CENTER; textSize = ui.dp(17f); typeface = ui.medium }
        c.drawCircle(x, y - ui.dp(24f), ui.dp(52f), p); Glyphs.draw(c, "image", x, y - ui.dp(24f), ui.dp(44f), ui.accent)
        p.color = ui.sub; c.drawText("איזו תמונה לערוך?", x, y + ui.dp(60f), p)
    }

    override fun onDraw(c: Canvas) {
        val ph = host.photo ?: return nothing(c); val s = host.state ?: return
        place(s)
        val r = shown(s); val on = RectF(); m.mapRect(on, r)
        c.save(); c.clipRect(on); c.concat(m)
        val k = line
        val live = if (k != null && k.size >= 2) s.copy(strokes = s.strokes + stroke(ph, k)) else s
        ph.draw(c, live, bare = comparing); c.restore()
        if (mode == Mode.CROP) { frame(c, s, on); return }
        val i = selected?.let { s.item(it) } ?: return
        if (comparing) return
        pt[0] = i.x; pt[1] = i.y; m.mapPoints(pt); val w = i.look.w * i.s * scale / 2 + ui.dp(6f); val h = i.look.h * i.s * scale / 2 + ui.dp(6f)
        c.save(); c.translate(pt[0], pt[1]); c.rotate(i.deg)
        p.style = Paint.Style.STROKE; p.strokeWidth = ui.dp(3f); p.color = 0x66000000; c.drawRoundRect(-w, -h, w, h, ui.dp(10f), ui.dp(10f), p)
        p.strokeWidth = ui.dp(1.6f); p.color = -1; p.pathEffect = DASH; c.drawRoundRect(-w, -h, w, h, ui.dp(10f), ui.dp(10f), p); p.pathEffect = null; p.style = Paint.Style.FILL
        for ((a, b) in CORNERS) { p.color = 0x55000000; c.drawCircle(a * w, b * h + ui.dp(1f), ui.dp(6.5f), p); p.color = -1; c.drawCircle(a * w, b * h, ui.dp(5.5f), p); p.color = ui.accent; c.drawCircle(a * w, b * h, ui.dp(3f), p) }
        c.restore()
    }
    private val DASH = DashPathEffect(floatArrayOf(ui.dp(6f), ui.dp(4f)), 0f)

    private fun frame(c: Canvas, s: PhotoState, all: RectF) {
        val f = RectF(); m.mapRect(f, s.crop)
        p.style = Paint.Style.FILL; p.color = 0xA6000000.toInt()
        c.drawRect(all.left, all.top, all.right, f.top, p); c.drawRect(all.left, f.bottom, all.right, all.bottom, p); c.drawRect(all.left, f.top, f.left, f.bottom, p); c.drawRect(f.right, f.top, all.right, f.bottom, p)
        p.color = 0x77FFFFFF; p.strokeWidth = ui.dp(1f)
        for (i in 1..2) { val x = f.left + f.width() * i / 3; val y = f.top + f.height() * i / 3; c.drawLine(x, f.top, x, f.bottom, p); c.drawLine(f.left, y, f.right, y, p) }
        p.style = Paint.Style.STROKE; p.color = -1; p.strokeWidth = ui.dp(1.5f); c.drawRect(f, p)
        p.strokeWidth = ui.dp(4.5f); p.strokeCap = Paint.Cap.ROUND; val l = min(ui.dp(20f), min(f.width(), f.height()) / 3)
        for ((a, b) in CORNERS) { val x = if (a < 0) f.left else f.right; val y = if (b < 0) f.top else f.bottom; c.drawLine(x, y, x - a * l, y, p); c.drawLine(x, y, x, y - b * l, p) }
        if (ratio == null) { c.drawLine(f.centerX() - l / 2, f.top, f.centerX() + l / 2, f.top, p); c.drawLine(f.centerX() - l / 2, f.bottom, f.centerX() + l / 2, f.bottom, p); c.drawLine(f.left, f.centerY() - l / 2, f.left, f.centerY() + l / 2, p); c.drawLine(f.right, f.centerY() - l / 2, f.right, f.centerY() + l / 2, p) }
        p.style = Paint.Style.FILL
    }

    private fun stroke(ph: Photo, l: List<Float>) = if (mode == Mode.HIDE) PhotoStroke(l.toFloatArray(), ph.hideWidth, 0, hide = true) else PhotoStroke(l.toFloatArray(), penWidth * ph.unit, penColor, glow = penGlow)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val s = host.state ?: return false; host.photo ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                place(s); id0 = e.getPointerId(0); id1 = -1; downX = e.x; downY = e.y; lx = e.x; ly = e.y; moved = false; from = s; base = null
                val q = photoPoint(e.x, e.y)
                when (mode) {
                    Mode.HIDE, Mode.PEN -> { line = arrayListOf(q[0], q[1]); invalidate() }
                    Mode.CROP -> handle = grip(s, e.x, e.y)
                    Mode.MOVE -> {
                        val slack = ui.dp(12f) / scale
                        // What is chosen stays under the finger, even below something else.
                        val hit = s.items.lastOrNull { it.id == selected && it.hit(q[0], q[1], slack) } ?: s.items.lastOrNull { it.hit(q[0], q[1], slack) }
                        if (hit != null) { base = hit; grabX = q[0] - hit.x; grabY = q[1] - hit.y; downTwice = hit.id == selected; if (hit.id != selected) { selected = hit.id; host.chosen(hit.id) } }
                        else { downTwice = false; postDelayed(compare, 260) }
                    }
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (id1 < 0) {
                if (mode == Mode.MOVE) {
                    id1 = e.getPointerId(e.actionIndex); removeCallbacks(compare)
                    base = selected?.let { host.state?.item(it) }; val i0 = e.findPointerIndex(id0); val i1 = e.findPointerIndex(id1); if (i0 < 0 || i1 < 0) return true
                    span0 = hypot(e.getX(i1) - e.getX(i0), e.getY(i1) - e.getY(i0)).coerceAtLeast(1f); ang0 = angle(e, i0, i1); midX = (e.getX(i0) + e.getX(i1)) / 2; midY = (e.getY(i0) + e.getY(i1)) / 2
                } else if (mode != Mode.CROP && (line?.size ?: 0) < 12) { line = null; invalidate() } // two fingers were not meant to draw
            }
            MotionEvent.ACTION_MOVE -> {
                val i0 = e.findPointerIndex(id0); if (i0 < 0) return true
                val x = e.getX(i0); val y = e.getY(i0)
                if (!moved && hypot(x - downX, y - downY) > slop) { moved = true; removeCallbacks(compare) }
                when (mode) {
                    Mode.HIDE, Mode.PEN -> line?.let { l ->
                        for (h in 0 until e.historySize) { val q = photoPoint(e.getHistoricalX(i0, h), e.getHistoricalY(i0, h)); l += q[0]; l += q[1] }
                        val q = photoPoint(x, y); l += q[0]; l += q[1]; invalidate()
                    }
                    Mode.CROP -> if (moved) { val a = photoPoint(x, y).clone(); val b = photoPoint(lx, ly); host.change(s.copy(crop = pull(s, a[0] - b[0], a[1] - b[1])), false) }
                    Mode.MOVE -> { val b = base; val i1 = if (id1 >= 0) e.findPointerIndex(id1) else -1
                        if (b != null && i1 >= 0) {
                            moved = true
                            val k = hypot(e.getX(i1) - x, e.getY(i1) - y) / span0; var d = b.deg + angle(e, i0, i1) - ang0
                            val near = Math.round(d / 90f) * 90f; if (abs(d - near) < 4) d = near // straight is easy to find
                            val dx = ((x + e.getX(i1)) / 2 - midX) / scale; val dy = ((y + e.getY(i1)) / 2 - midY) / scale
                            val big = max(b.look.w, b.look.h); val lo = 0.03f * max(s.w, s.h) / big; val hi = 3f * max(s.w, s.h) / big
                            host.change(s.with(b.copy(x = keep(b.x + dx, s.crop.left, s.crop.right), y = keep(b.y + dy, s.crop.top, s.crop.bottom), s = (b.s * k).coerceIn(min(lo, b.s), max(hi, b.s)), deg = d)), false)
                        } else if (b != null && moved && id1 < 0) {
                            val q = photoPoint(x, y); var nx = q[0] - grabX; val ny = q[1] - grabY
                            if (abs(nx - s.crop.centerX()) < ui.dp(5f) / scale) { if (!centered) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); centered = true; nx = s.crop.centerX() } else centered = false
                            host.change(s.with((s.item(b.id) ?: b).copy(x = keep(nx, s.crop.left, s.crop.right), y = keep(ny, s.crop.top, s.crop.bottom))), false)
                        } }
                }
                lx = x; ly = y
            }
            MotionEvent.ACTION_POINTER_UP -> { val id = e.getPointerId(e.actionIndex)
                if (id == id1 || id == id0) { // the finger that stays goes on moving, from where it is
                    if (mode == Mode.MOVE && id1 >= 0) {
                        id0 = if (id == id0) id1 else id0; id1 = -1; base = selected?.let { host.state?.item(it) }
                        val i = e.findPointerIndex(id0); val b = base; if (i >= 0 && b != null) { val q = photoPoint(e.getX(i), e.getY(i)); grabX = q[0] - b.x; grabY = q[1] - b.y }
                    }
                } }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(compare)
                val up = e.actionMasked == MotionEvent.ACTION_UP; val l = line; line = null
                if (comparing) { comparing = false; invalidate(); return true }
                when (mode) {
                    Mode.HIDE, Mode.PEN -> if (up && l != null) host.change(s.copy(strokes = s.strokes + stroke(host.photo!!, l)), true) else invalidate()
                    Mode.CROP -> if (moved) host.change(s, true)
                    Mode.MOVE -> if (moved && base != null) host.change(s, true) else if (up && !moved) {
                        val b = base
                        if (b == null) { if (selected != null) { selected = null; host.chosen(null) } } else if (downTwice) host.again(b.id)
                    }
                }
                id0 = -1; id1 = -1; base = null
            }
        }
        return true
    }
    private var downTwice = false; private var centered = false
    private fun keep(v: Float, a: Float, b: Float) = v.coerceIn(a, b)
    private fun angle(e: MotionEvent, a: Int, b: Int) = Math.toDegrees(atan2((e.getY(b) - e.getY(a)).toDouble(), (e.getX(b) - e.getX(a)).toDouble())).toFloat()

    /** Which part of the frame is held: 1 left, 2 right, 4 top, 8 bottom (corners = two), 16 = all of it. */
    private fun grip(s: PhotoState, x: Float, y: Float): Int {
        val f = RectF(); m.mapRect(f, s.crop); val d = ui.dp(28f); var g = 0
        val inX = x > f.left - d && x < f.right + d; val inY = y > f.top - d && y < f.bottom + d; if (!inX || !inY) return 0
        val dx = min(d, f.width() / 3); val dy = min(d, f.height() / 3)
        if (x < f.left + dx) g = 1 else if (x > f.right - dx) g = 2
        if (y < f.top + dy) g = g or 4 else if (y > f.bottom - dy) g = g or 8
        if (ratio != null && g != 0 && (g and 3 == 0 || g and 12 == 0)) return 16 // a fixed shape is pulled by its corners
        return if (g == 0) 16 else g
    }

    private fun pull(s: PhotoState, dx: Float, dy: Float): RectF {
        val c = RectF(s.crop); val least = min(max(s.w, s.h) * 0.08f, min(c.width(), c.height())) // a long narrow picture is thinner than that already
        if (handle == 16) { c.offset(dx.coerceIn(-c.left, s.w - c.right), dy.coerceIn(-c.top, s.h - c.bottom)); return c }
        if (handle and 1 != 0) c.left = (c.left + dx).coerceIn(0f, c.right - least)
        if (handle and 2 != 0) c.right = (c.right + dx).coerceIn(c.left + least, s.w)
        if (handle and 4 != 0) c.top = (c.top + dy).coerceIn(0f, c.bottom - least)
        if (handle and 8 != 0) c.bottom = (c.bottom + dy).coerceIn(c.top + least, s.h)
        val r = ratio ?: return c
        // Keep the shape; the corner across stays where it is.
        val roomW = if (handle and 1 != 0) c.right else s.w - c.left; val roomH = if (handle and 4 != 0) c.bottom else s.h - c.top
        val w = max(c.width(), c.height() * r).coerceAtMost(min(roomW, roomH * r)); val h = w / r
        if (handle and 1 != 0) c.left = c.right - w else c.right = c.left + w
        if (handle and 4 != 0) c.top = c.bottom - h else c.bottom = c.top + h
        return c
    }

    private companion object { val CORNERS = listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f) }
}

/** The largest frame of the shape [ratio] in the middle of what is cropped now. */
fun PhotoState.shaped(ratio: Float?): PhotoState {
    if (ratio == null) return this
    val c = crop; var w = c.width(); var h = w / ratio; if (h > c.height()) { h = c.height(); w = h * ratio }
    return copy(crop = RectF(c.centerX() - w / 2, c.centerY() - h / 2, c.centerX() + w / 2, c.centerY() + h / 2))
}
