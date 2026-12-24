package il.elharar.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The little characters that can live at the edge of the strip. */
object Buddies {
    class Kind(val id: String, val name: String)
    val ALL = listOf(Kind("cube", "קובייה"), Kind("robot", "רובוט"), Kind("cat", "חתול"), Kind("ghost", "רוח רפאים"), Kind("dragon", "דרקון קטן"), Kind("octopus", "תמנון"))
    fun name(id: String) = ALL.firstOrNull { it.id == id }?.name ?: ""
}

/** How a character stands at one moment. All numbers are shares (0..1) unless said otherwise. */
class Pose {
    /** Where the eyes look, -1..1 each way. */
    var gx = 0f; var gy = 0f
    var lid = 0f
    /** Smiling closed eyes, wide eyes with an open mouth. */
    var joy = 0f; var fright = 0f
    var arms = 0f
    /** Units (of 40) off the ground, flattening (negative = stretched), turn in degrees. */
    var up = 0f; var squash = 0f; var tilt = 0f
    /** Hands (or what there is) over the eyes. */
    var hide = 0f
    /** Tails, tentacles and wings: their clock in seconds, and how strongly they move. */
    var beat = 0f; var live = 0f
    /** Progress of the character's own trick, 0 = none. */
    var trick = 0f
    var sleep = false
    fun rest() { gx = 0f; gy = 0f; lid = 0f; joy = 0f; fright = 0f; arms = 0f; up = 0f; squash = 0f; tilt = 0f; hide = 0f; beat = 0f; live = 0f; trick = 0f; sleep = false }
}

/** Draws the characters: vectors on a field of 40 x 40 units, feet at y = 37. Nothing is allocated per frame. */
class BuddyArt {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val r = RectF()
    private lateinit var p: Pose

    fun draw(c: Canvas, id: String, pose: Pose) {
        p = pose
        // the shadow stays on the ground and shrinks while the character is in the air
        val far = 1 - min(0.55f, max(0f, p.up) / 14f)
        if (id != "ghost") { fill.color = 0x33000000; r.set(20 - 10.5f * far, 35.6f, 20 + 10.5f * far, 38.2f); c.drawOval(r, fill) }
        c.save(); c.translate(0f, -p.up); c.rotate(p.tilt, 20f, 30f); c.scale(1 + p.squash * 0.5f, 1 - p.squash, 20f, 37f)
        when (id) { "cube" -> cube(c); "robot" -> robot(c); "cat" -> cat(c); "ghost" -> ghost(c); "dragon" -> dragon(c); else -> octopus(c) }
        c.restore()
        if (p.sleep) zzz(c)
    }

    private fun solid(c: Canvas, color: Int, edge: Int, w: Float = 1.1f) { fill.color = color; c.drawPath(path, fill); line.color = edge; line.strokeWidth = w; c.drawPath(path, line) }
    private fun oval(c: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, color: Int) { fill.color = color; r.set(cx - rx, cy - ry, cx + rx, cy + ry); c.drawOval(r, fill) }
    private fun stroke(c: Canvas, color: Int, w: Float) { line.color = color; line.strokeWidth = w; c.drawPath(path, line) }
    private fun wave(speed: Float, at: Float = 0f) = sin(p.beat * speed + at)

    /** Two eyes at (20 +- [gap], [y]) of size [s], in the state of the pose. */
    private fun eyes(c: Canvas, y: Float, gap: Float, s: Float, ink: Int, white: Boolean = true) {
        for (side in -1..1 step 2) {
            val x = 20 + side * gap
            if (p.joy > 0.5f || p.lid > 0.7f) { // an arc: up when happy, down when asleep
                val up = p.joy > 0.5f; path.rewind(); val h = s * 0.62f
                path.moveTo(x - s * 0.8f, y + if (up) h * 0.5f else -h * 0.1f); path.quadTo(x, y + if (up) -h * 1.5f else h * 1.35f, x + s * 0.8f, y + if (up) h * 0.5f else -h * 0.1f); stroke(c, ink, s * 0.36f); continue
            }
            val big = 1 + p.fright * 0.28f; val open = max(0.14f, 1 - p.lid)
            if (white) {
                oval(c, x, y, s * big, s * 1.12f * big * open, Color.WHITE); line.color = Tint.alpha(ink, 90); line.strokeWidth = 0.5f; c.drawOval(r, line)
                val q = s * (0.62f - 0.26f * p.fright)
                val ex = x + p.gx * (s - q) * 0.95f; val ey = y + p.gy * (s * 1.1f - q) * 0.85f
                oval(c, ex, ey, q, q * min(1f, open * 1.25f), ink); if (open > 0.5f) oval(c, ex - q * 0.32f, ey - q * 0.38f, q * 0.34f, q * 0.34f, Color.WHITE)
            } else {
                oval(c, x + p.gx * s * 0.55f, y + p.gy * s * 0.5f, s * 0.8f * big, s * 1.05f * big * open, ink)
                if (open > 0.5f) oval(c, x + p.gx * s * 0.55f - s * 0.22f, y + p.gy * s * 0.5f - s * 0.42f, s * 0.26f, s * 0.26f, Color.WHITE)
            }
        }
    }

    private fun mouth(c: Canvas, y: Float, w: Float, ink: Int, inside: Int = 0xFFE0566B.toInt()) {
        if (p.sleep) { oval(c, 20f, y + 0.4f, 0.9f, 0.8f, ink); return }
        if (p.fright > 0.4f) { oval(c, 20f, y + 0.8f, w * 0.42f, w * 0.55f, ink); return }
        path.rewind()
        if (p.joy > 0.5f) { path.moveTo(20 - w, y - 0.4f); path.quadTo(20f, y + w * 1.75f, 20 + w, y - 0.4f); path.quadTo(20f, y + 0.7f, 20 - w, y - 0.4f); path.close(); fill.color = inside; c.drawPath(path, fill); stroke(c, ink, 0.8f) }
        else { path.moveTo(20 - w * 0.62f, y); path.quadTo(20 + p.gx * 0.7f, y + w * 0.62f, 20 + w * 0.62f, y); stroke(c, ink, 1f) }
    }

    /** An arm from the shoulder: hanging, raised ([Pose.arms]) or over the eyes at height [eyeY] ([Pose.hide]). */
    private fun arm(c: Canvas, side: Int, sx: Float, sy: Float, len: Float, w: Float, color: Int, edge: Int, eyeY: Float, gap: Float) {
        val up = p.arms * (1 + 0.12f * wave(16f, side.toFloat())); val h = p.hide
        var hx = sx + side * len * (0.5f + 0.35f * up); var hy = sy + len * (0.75f - 1.75f * up)
        hx += (20 + side * gap * 0.82f - hx) * h; hy += (eyeY - hy) * h
        path.rewind(); path.moveTo(sx, sy); path.quadTo(sx + side * len * (0.55f + 0.4f * h), sy + len * (0.35f - 0.5f * up) * (1 - h) + len * 0.1f * h, hx, hy)
        stroke(c, edge, w + 1.5f); stroke(c, color, w)
        val paw = w * (0.62f + 0.36f * h); val tall = paw * (1 + 0.22f * h); oval(c, hx, hy, paw + 0.7f, tall + 0.7f, edge); oval(c, hx, hy, paw, tall, color)
        if (h > 0.8f) for (k in 0..1) { path.rewind(); val x = hx + (k * 2 - 1) * paw * 0.36f; path.moveTo(x, hy - tall * 0.95f); path.lineTo(x, hy - tall * 0.3f); stroke(c, edge, 0.7f) }
    }

    private fun zzz(c: Canvas) {
        for (k in 0..1) {
            val s = 3.4f - k * 1.1f; val x = 32f + k * 3.4f; val y = 8.5f - k * 4.4f
            path.rewind(); path.moveTo(x - s / 2, y - s / 2); path.lineTo(x + s / 2, y - s / 2); path.lineTo(x - s / 2, y + s / 2); path.lineTo(x + s / 2, y + s / 2)
            stroke(c, 0xAA1B2333.toInt(), 2.1f); stroke(c, 0xFFE8F0FF.toInt(), 1.05f)
        }
    }

    /** A cube of warm clay with a sprout on its head. Its trick: it comes apart into slices and closes again. */
    private fun cube(c: Canvas) {
        val face = 0xFFFF8F5E.toInt(); val top = 0xFFFFC08F.toInt(); val side = 0xFFD9653B.toInt(); val edge = 0xFF7E3118.toInt()
        val open = sin(p.trick * PI.toFloat()) * 4.2f
        for (s in -1..1 step 2) { path.rewind(); r.set(20 + s * 5.4f - 2.8f, 32f, 20 + s * 5.4f + 2.8f, 37f); path.addRoundRect(r, 1.8f, 1.8f, Path.Direction.CW); solid(c, side, edge) }
        // the sprout
        val lean = wave(7f) * 1.6f * p.live - p.gx
        path.rewind(); path.moveTo(21.5f, 10f - open); path.quadTo(21.2f, 7f - open, 21f + lean, 5.2f - open); stroke(c, 0xFF2F6B2A.toInt(), 1.5f)
        for (s in -1..1 step 2) { path.rewind(); val x = 21f + lean; val y = 5.4f - open; path.moveTo(x, y); path.cubicTo(x + s * 1.5f, y - 4.4f, x + s * 6f, y - 4.2f, x + s * 6.2f, y - 2.4f); path.cubicTo(x + s * 5.6f, y + 0.8f, x + s * 2.4f, y + 0.9f, x, y); path.close(); solid(c, if (s < 0) 0xFF7ED957.toInt() else 0xFF5FC043.toInt(), 0xFF2F6B2A.toInt(), 0.9f) }
        path.rewind(); path.moveTo(9f, 15f - open); path.lineTo(13f, 9.6f - open); path.lineTo(33.4f, 9.6f - open); path.lineTo(30.4f, 15f - open); path.close(); solid(c, top, edge)
        path.rewind(); path.moveTo(30.4f, 15f - open); path.lineTo(33.4f, 9.6f - open); path.lineTo(33.4f, 28f - open * 0.2f); path.lineTo(30.4f, 34f); path.close(); solid(c, side, edge)
        path.rewind(); r.set(8.4f, 14.6f - open, 30.8f, 34f); path.addRoundRect(r, 3f, 3f, Path.Direction.CW); solid(c, face, edge)
        if (open > 0.4f) { fill.color = 0xFFFFE08A.toInt(); c.drawRect(9.2f, 16f - open, 30f, 16.6f, fill) } // light from inside
        c.save(); c.translate(-0.5f, 0f)
        oval(c, 12.4f, 27.2f, 1.9f, 1.2f, 0x66E8365D); oval(c, 27.6f, 27.2f, 1.9f, 1.2f, 0x66E8365D)
        eyes(c, 22.6f, 4.9f, 3f, 0xFF3A1710.toInt()); mouth(c, 28.3f, 3f, 0xFF3A1710.toInt()); c.restore()
        arm(c, -1, 8.6f, 26.5f, 5.6f, 2.4f, face, edge, 22.6f, 5.3f); arm(c, 1, 31.6f, 26.5f, 5.6f, 2.4f, side, edge, 22.6f, 4.4f)
    }

    /** A round robot with a dark screen for a face. Its trick: the head goes round once. */
    private fun robot(c: Canvas) {
        val body = 0xFFDCE6F2.toInt(); val shade = 0xFF9FB2C8.toInt(); val edge = 0xFF3F4F66.toInt(); val glow = if (p.fright > 0.4f) 0xFFFF6B5E.toInt() else 0xFF5FF0E0.toInt()
        path.rewind(); r.set(12.5f, 31.6f, 27.5f, 37.2f); path.addRoundRect(r, 2.8f, 2.8f, Path.Direction.CW); solid(c, 0xFF55657D.toInt(), edge)
        for (k in 0..2) oval(c, 15.6f + k * 4.4f, 34.4f, 1.25f, 1.25f, shade)
        path.rewind(); r.set(11.6f, 24f, 28.4f, 32.8f); path.addRoundRect(r, 3.6f, 3.6f, Path.Direction.CW); solid(c, shade, edge)
        oval(c, 20f, 29.6f, 1.7f, 1.7f, edge); oval(c, 20f, 29.6f, 1.1f, 1.1f, if (p.sleep) 0xFF5C6E86.toInt() else 0xFFFFC94D.toInt())
        arm(c, -1, 11.6f, 27.2f, 6f, 2f, shade, edge, 17f, 4.4f); if (p.hide < 0.5f) arm(c, 1, 28.4f, 27.2f, 6f, 2f, shade, edge, 17f, 4.4f)
        // the antenna
        val lean = -p.gx * 1.2f + wave(9f) * 1.2f * p.live
        path.rewind(); path.moveTo(20f, 8.6f); path.quadTo(20f, 6f, 20f + lean, 4.4f); stroke(c, edge, 1.5f)
        oval(c, 20f + lean, 3.4f, 2.4f, 2.4f, edge); oval(c, 20f + lean, 3.4f, 1.6f, 1.6f, if (p.joy > 0.5f || p.trick > 0f) 0xFFFFD84D.toInt() else if (p.sleep) shade else 0xFFFF6B5E.toInt())
        for (s in -1..1 step 2) { path.rewind(); r.set(20 + s * 11.6f - 1.7f, 13.6f, 20 + s * 11.6f + 1.7f, 20.4f); path.addRoundRect(r, 1.5f, 1.5f, Path.Direction.CW); solid(c, shade, edge) }
        path.rewind(); r.set(8.6f, 8.4f, 31.4f, 25.2f); path.addRoundRect(r, 7f, 7f, Path.Direction.CW); solid(c, body, edge)
        // the screen slides around the head while it turns
        c.save(); c.clipPath(path); val turn = p.trick * 40f; c.translate(if (p.trick == 0f) 0f else if (turn < 20) turn else turn - 40f, 0f)
        r.set(11.2f, 11.2f, 28.8f, 22.6f); fill.color = 0xFF142033.toInt(); c.drawRoundRect(r, 4.6f, 4.6f, fill)
        if (p.joy > 0.5f || p.lid > 0.7f) eyes(c, 16.4f, 4.4f, 2.8f, if (p.sleep) Tint.alpha(glow, 150) else glow)
        else for (s in -1..1 step 2) { val h = max(0.5f, 2.7f * (1 - p.lid) * (1 + 0.3f * p.fright)); r.set(20 + s * 4.4f - 1.5f + p.gx * 1.7f, 16.4f - h + p.gy * 1.3f, 20 + s * 4.4f + 1.5f + p.gx * 1.7f, 16.4f + h + p.gy * 1.3f); fill.color = glow; c.drawRoundRect(r, 1.4f, 1.4f, fill) }
        path.rewind(); if (p.fright > 0.4f) { for (k in 0..4) { val x = 17.2f + k * 1.4f; val y = 20.6f + if (k % 2 == 0) 0.6f else -0.6f; if (k == 0) path.moveTo(x, y) else path.lineTo(x, y) } } else { path.moveTo(18.2f, 20.2f); path.quadTo(20f, if (p.joy > 0.5f) 22f else 21f, 21.8f, 20.2f) }
        if (!p.sleep) stroke(c, glow, 0.9f)
        c.restore()
        line.color = 0x88FFFFFF.toInt(); line.strokeWidth = 1f; r.set(10.6f, 10f, 20f, 19f); c.drawArc(r, 190f, 55f, false, line)
        if (p.hide >= 0.5f) { arm(c, -1, 11.6f, 27.2f, 6f, 2f, shade, edge, 17f, 4.4f); arm(c, 1, 28.4f, 27.2f, 6f, 2f, shade, edge, 17f, 4.4f) }
    }

    /** A sitting ginger cat. Its trick: it turns round after its tail. */
    private fun cat(c: Canvas) {
        val fur = 0xFFF5A94E.toInt(); val dark = 0xFFD97F2B.toInt(); val cream = 0xFFFFF0D9.toInt(); val edge = 0xFF6E3A14.toInt(); val ink = 0xFF2B1A12.toInt()
        c.save(); if (p.trick > 0f) c.scale(kotlin.math.cos(p.trick * 4 * PI.toFloat()).let { if (abs(it) < 0.12f) 0.12f else it }, 1f, 20f, 30f)
        // tail
        val sway = wave(6f) * 3.2f * p.live + p.fright * 2f
        path.rewind(); path.moveTo(28f, 34.6f); path.cubicTo(37f, 35.4f, 36f + sway * 0.4f, 27f, 34f + sway, 22.6f - p.fright * 3); stroke(c, edge, 4.6f + p.fright * 1.6f); stroke(c, fur, 3.1f + p.fright * 1.6f)
        path.rewind(); path.moveTo(34.4f + sway * 0.8f, 24.6f - p.fright * 3); path.lineTo(34f + sway, 22.6f - p.fright * 3); stroke(c, cream, 3.1f)
        // body
        path.rewind(); path.moveTo(12.6f, 36.8f); path.cubicTo(10f, 29f, 14f, 22f, 20f, 22f); path.cubicTo(26f, 22f, 30.6f, 29f, 29f, 36.8f); path.close(); solid(c, fur, edge)
        path.rewind(); path.moveTo(16f, 36f); path.cubicTo(15f, 30f, 17f, 26f, 20f, 26f); path.cubicTo(23f, 26f, 25f, 30f, 24f, 36f); path.close(); fill.color = cream; c.drawPath(path, fill)
        for (s in -1..1 step 2) { path.rewind(); r.set(20 + s * 4.6f - 2.7f, 34f, 20 + s * 4.6f + 2.7f, 37.4f); path.addRoundRect(r, 1.7f, 1.7f, Path.Direction.CW); solid(c, cream, edge, 0.9f) }
        // ears and head
        for (s in -1..1 step 2) {
            val tip = p.fright * 1.6f
            path.rewind(); path.moveTo(20 + s * 10.4f, 15f); path.lineTo(20 + s * (9.6f + tip), 4.6f + tip); path.lineTo(20 + s * 2.6f, 9.4f); path.close(); solid(c, fur, edge)
            path.rewind(); path.moveTo(20 + s * 8.8f, 12f); path.lineTo(20 + s * (8.6f + tip), 7.4f + tip); path.lineTo(20 + s * 5.2f, 9.8f); path.close(); fill.color = 0xFFFF9FA6.toInt(); c.drawPath(path, fill)
        }
        path.rewind(); path.moveTo(20f, 8f); path.cubicTo(28f, 8f, 32f, 12.6f, 31.6f, 18f); path.cubicTo(31.2f, 24f, 26f, 26.6f, 20f, 26.6f); path.cubicTo(14f, 26.6f, 8.8f, 24f, 8.4f, 18f); path.cubicTo(8f, 12.6f, 12f, 8f, 20f, 8f); path.close(); solid(c, fur, edge)
        for (k in -1..1) { path.rewind(); path.moveTo(20 + k * 2.6f, 8.8f + abs(k) * 0.3f); path.lineTo(20 + k * 2.1f, 12f - abs(k) * 0.6f); stroke(c, dark, 1.3f) }
        oval(c, 20f, 22.4f, 4.8f, 3.3f, cream)
        eyes(c, 17.2f, 5.2f, 2.75f, ink)
        path.rewind(); path.moveTo(18.8f, 20.6f); path.lineTo(21.2f, 20.6f); path.lineTo(20f, 21.9f); path.close(); solid(c, 0xFFE8677A.toInt(), 0xFFE8677A.toInt(), 0.7f)
        if (p.joy > 0.5f || p.fright > 0.4f) mouth(c, 22.7f, 1.9f, ink)
        else { path.rewind(); path.moveTo(17.8f, 22.6f); path.quadTo(18.8f, 24f, 20f, 22.4f); path.quadTo(21.2f, 24f, 22.2f, 22.6f); stroke(c, ink, 0.8f) }
        for (s in -1..1 step 2) for (k in 0..1) { path.rewind(); path.moveTo(20 + s * 8f, 21f + k * 1.8f); path.lineTo(20 + s * 13.4f, 20.2f + k * 2.8f); stroke(c, Tint.alpha(edge, 170), 0.6f) }
        if (p.arms > 0.05f || p.hide > 0.05f) for (s in -1..1 step 2) arm(c, s, 20 + s * 7.6f, 28.6f, 5.6f, 3f, fur, edge, 17.2f, 5f)
        c.restore()
    }

    /** A shy little ghost that floats. Its trick: it fades away and comes back bigger. */
    private fun ghost(c: Canvas) {
        val body = 0xFFF3F0FF.toInt(); val edge = 0xFF6A5FA8.toInt(); val ink = 0xFF2C2547.toInt()
        val gone = sin(p.trick * PI.toFloat()); val lift = 1.6f + wave(4f) * 1.1f * p.live
        oval(c, 20f, 37f, 7f - lift, 1f, 0x2A000000)
        c.save(); c.translate(0f, -lift)
        if (p.trick > 0f) { val s = if (p.trick < 0.5f) 1 - 0.25f * gone else 1 + 0.16f * gone; c.scale(s, s, 20f, 24f) }
        val a = if (p.trick in 0.01f..0.5f) (255 * (1 - 0.82f * gone)).toInt() else 255
        path.rewind(); path.moveTo(8.8f, 34f); path.cubicTo(8f, 26f, 7.4f, 8.6f, 19f, 7.4f); path.cubicTo(22f, 6.8f, 23.6f, 5.6f, 24.2f, 3.6f + wave(5f) * 0.7f); path.cubicTo(26.4f, 5f, 26.2f, 7.6f, 25.4f, 8.8f); path.cubicTo(32.4f, 12f, 32f, 26f, 31.4f, 34f)
        val w = wave(8f) * 0.9f * p.live
        path.quadTo(29.4f, 37f + w, 27.6f, 34.2f); path.quadTo(25.6f, 31.6f - w, 23.8f, 34.4f); path.quadTo(20f, 38.4f + w, 16.4f, 34.4f); path.quadTo(14.6f, 31.6f - w, 12.6f, 34.2f); path.quadTo(10.6f, 37f + w, 8.8f, 34f); path.close()
        solid(c, Tint.alpha(body, a), Tint.alpha(edge, a), 1.2f)
        // soft shade on one side
        c.save(); c.clipPath(path); oval(c, 34f, 25f, 7.4f, 17f, Tint.alpha(0xFFC9C0F2.toInt(), a / 2)); c.restore()
        oval(c, 12.6f, 22.4f, 2f, 1.3f, 0x66FF7FA8); oval(c, 27.4f, 22.4f, 2f, 1.3f, 0x66FF7FA8)
        if (a > 150) { eyes(c, 17.4f, 4.6f, 2.7f, ink, white = false); mouth(c, 22.6f, 2.5f, ink) }
        for (s in -1..1 step 2) arm(c, s, 20 + s * 10.6f, 25.4f, 4.6f, 3.2f, Tint.alpha(body, a), Tint.alpha(edge, a), 17.4f, 4.6f)
        c.restore()
    }

    /** A baby dragon. Its trick: it takes a breath and blows a small flame. */
    private fun dragon(c: Canvas) {
        val skin = 0xFF58C99A.toInt(); val dark = 0xFF2F9C78.toInt(); val belly = 0xFFFFF0B8.toInt(); val edge = 0xFF14513F.toInt(); val horn = 0xFFFFC765.toInt()
        val flap = wave(14f) * 2.6f * p.live * (0.4f + 0.6f * max(p.arms, p.joy))
        for (s in -1..1 step 2) { // wings
            val x = 20 + s * 8f; val lift = p.arms * 4f + flap
            path.rewind(); path.moveTo(x, 27f); path.quadTo(x + s * 4f, 17f - lift, x + s * 9.8f, 17.4f - lift); path.quadTo(x + s * 8f, 20.4f - lift * 0.5f, x + s * 9f, 23.4f - lift * 0.4f); path.quadTo(x + s * 5.8f, 23f, x + s * 5.6f, 27f); path.quadTo(x + s * 3f, 26.4f, x, 29f); path.close(); solid(c, 0xFFFF9A6B.toInt(), 0xFF8A3E1C.toInt(), 1f)
        }
        // tail
        val sway = wave(5f) * 1.6f * p.live
        path.rewind(); path.moveTo(26f, 35f); path.cubicTo(32f, 37.4f, 36f, 34f, 35.4f, 29.6f + sway); stroke(c, edge, 4.6f); stroke(c, skin, 3.1f)
        path.rewind(); path.moveTo(35.4f, 26f + sway); path.lineTo(38f, 30.2f + sway); path.lineTo(32.8f, 30.2f + sway); path.close(); solid(c, horn, edge, 0.9f)
        path.rewind(); path.moveTo(12f, 36.8f); path.cubicTo(9.6f, 29f, 13.6f, 23f, 20f, 23f); path.cubicTo(26.4f, 23f, 30.4f, 29f, 28f, 36.8f); path.close(); solid(c, skin, edge)
        path.rewind(); path.moveTo(15.4f, 36.2f); path.cubicTo(14f, 31f, 16f, 26.4f, 20f, 26.4f); path.cubicTo(24f, 26.4f, 26f, 31f, 24.6f, 36.2f); path.close(); fill.color = belly; c.drawPath(path, fill)
        for (k in 0..2) { path.rewind(); path.moveTo(16f, 29.8f + k * 2.3f); path.quadTo(20f, 31f + k * 2.3f, 24f, 29.8f + k * 2.3f); stroke(c, 0xFFE2C671.toInt(), 0.7f) }
        for (s in -1..1 step 2) { path.rewind(); r.set(20 + s * 5.4f - 3f, 34.2f, 20 + s * 5.4f + 3f, 37.4f); path.addRoundRect(r, 1.6f, 1.6f, Path.Direction.CW); solid(c, dark, edge, 0.9f) }
        // horns, crest, head
        for (s in -1..1 step 2) { path.rewind(); path.moveTo(20 + s * 4.4f, 9f); path.quadTo(20 + s * 5f, 5f, 20 + s * 8f, 3.2f); path.quadTo(20 + s * 9.2f, 7f, 20 + s * 8.4f, 11f); path.close(); solid(c, horn, edge, 0.9f) }
        path.rewind(); path.moveTo(18f, 8.4f); path.lineTo(20f, 3.8f); path.lineTo(22f, 8.4f); path.close(); solid(c, 0xFFFF9A6B.toInt(), edge, 0.9f)
        val puff = if (p.trick in 0.01f..0.45f) sin(p.trick / 0.45f * PI.toFloat() / 2) * 1.3f else 0f
        path.rewind(); path.moveTo(20f, 7.6f); path.cubicTo(27.6f, 7.6f, 30.4f, 12f, 30.4f, 17f); path.cubicTo(30.4f + puff, 24f, 26f + puff, 26.2f, 20f, 26.2f); path.cubicTo(14f - puff, 26.2f, 9.6f - puff, 24f, 9.6f, 17f); path.cubicTo(9.6f, 12f, 12.4f, 7.6f, 20f, 7.6f); path.close(); solid(c, skin, edge)
        path.rewind(); path.moveTo(12.6f, 21.6f); path.cubicTo(13f, 18.8f, 27f, 18.8f, 27.4f, 21.6f); path.cubicTo(27f, 25.6f, 13f, 25.6f, 12.6f, 21.6f); path.close(); fill.color = 0xFF8FE3BF.toInt(); c.drawPath(path, fill)
        oval(c, 18f, 20.6f, 0.65f, 0.5f, edge); oval(c, 22f, 20.6f, 0.65f, 0.5f, edge)
        eyes(c, 15.4f, 4.9f, 2.9f, 0xFF14302A.toInt())
        if (p.trick > 0.45f && p.trick < 1f) { // the flame
            val f = sin((p.trick - 0.45f) / 0.55f * PI.toFloat()); val l = 9f * f
            for (k in 0..1) { val q = if (k == 0) 1f else 0.55f; path.rewind(); path.moveTo(20f, 22.4f); path.cubicTo(20f - 4.6f * q * f, 24.4f, 20f - 3.4f * q * f, 23f + l * q, 20f, 24f + l * 1.25f * q); path.cubicTo(20f + 3.4f * q * f, 23f + l * q, 20f + 4.6f * q * f, 24.4f, 20f, 22.4f); path.close(); fill.color = if (k == 0) 0xFFFF7A1F.toInt() else 0xFFFFE36B.toInt(); c.drawPath(path, fill) }
        } else mouth(c, 22.8f, 2.6f, 0xFF14302A.toInt())
        for (s in -1..1 step 2) arm(c, s, 20 + s * 8.4f, 29f, 4.4f, 2.4f, skin, edge, 15.4f, 4.9f)
    }

    /** An octopus whose arms never quite rest while it is awake. Its trick: it juggles three pearls. */
    private fun octopus(c: Canvas) {
        val skin = 0xFFB07CF0.toInt(); val dark = 0xFF8A55D0.toInt(); val edge = 0xFF46207E.toInt()
        for (k in 0..5) { // back arms first
            val i = if (k < 3) k * 2 else (k - 3) * 2 + 1; val u = i - 2.5f; val s = if (u < 0) -1 else 1
            val sw = wave(7f, i * 1.1f) * 1.5f * p.live; val lifted = if (abs(u) > 2f) max(p.arms, p.trick.let { if (it > 0f) 1f else 0f }) else if (abs(u) > 1f) p.arms * 0.5f else 0f
            val x0 = 20 + u * 2.7f; val x1 = 20 + u * 5.1f + s * lifted * 1.5f; val y1 = 35.4f - abs(sw) * 0.4f - lifted * 13f
            path.rewind(); path.moveTo(x0, 25f); path.cubicTo(x0 + u * 0.6f, 31f - lifted * 3, x1 - s * 2f + sw, 37f - lifted * 8f, x1 + sw * 0.6f, y1); path.quadTo(x1 + s * 2.2f, y1 - 1.4f, x1 + s * 1.7f, y1 - 3f)
            stroke(c, edge, 4.7f); stroke(c, if (k < 3) dark else skin, 3.2f)
        }
        path.rewind(); path.moveTo(20f, 4.4f); path.cubicTo(29.6f, 4.4f, 33f, 11.4f, 31.6f, 18f); path.cubicTo(30.8f, 22f, 28.4f, 23.6f, 28.4f, 27.4f); path.quadTo(20f, 31f, 11.6f, 27.4f); path.cubicTo(11.6f, 23.6f, 9.2f, 22f, 8.4f, 18f); path.cubicTo(7f, 11.4f, 10.4f, 4.4f, 20f, 4.4f); path.close(); solid(c, skin, edge, 1.2f)
        c.save(); c.clipPath(path); oval(c, 33f, 19f, 6f, 14f, Tint.alpha(dark, 120)); c.restore()
        oval(c, 14f, 9.2f, 2f, 1.5f, 0x88E3C7FF.toInt()); oval(c, 18f, 7.4f, 1.1f, 0.8f, 0x88E3C7FF.toInt()); oval(c, 27.4f, 10.6f, 1.2f, 1f, 0x66E3C7FF)
        oval(c, 12.8f, 21.8f, 1.9f, 1.2f, 0x77FF6FA5); oval(c, 27.2f, 21.8f, 1.9f, 1.2f, 0x77FF6FA5)
        eyes(c, 16.8f, 5f, 3.1f, 0xFF27123F.toInt()); mouth(c, 22.4f, 2.7f, 0xFF27123F.toInt())
        if (p.hide > 0.05f) for (s in -1..1 step 2) { arm(c, s, 20 + s * 9f, 26f, 6f, 3.2f, skin, edge, 16.8f, 5f) }
        if (p.trick > 0f) for (k in 0..2) { val u = (p.trick * 2.4f + k / 3f) % 1f; val f = min(1f, sin(p.trick * PI.toFloat()) * 3); val x = 6f + 28f * u; val y = 19f - 17f * sin(u * PI.toFloat()); oval(c, x, y, 2.1f * f, 2.1f * f, edge); oval(c, x, y, 1.5f * f, 1.5f * f, PEARLS[k]) }
    }
    private val PEARLS = intArrayOf(0xFFFFD84D.toInt(), 0xFF6BE3F2.toInt(), 0xFFFF7F9E.toInt())
}

/**
 * The companion. It knows only that something happened (a key at some place, a delete, a message sent, quiet), never what
 * was written. In private fields it covers its eyes and does not react: where it looks would tell which key was pressed.
 * It moves only as an answer to something: after a while without keys it falls asleep, and from then on nothing runs.
 */
@SuppressLint("ViewConstructor")
class BuddyView(context: Context) : View(context) {
    enum class Act(val ms: Float) { REST(0f), HAPPY(0f), FRIGHT(900f), PARTY(1500f), DANCE(0f), TRICK(1300f), SHY(0f), SLEEP(0f) }
    var who = "cat"; set(v) { if (field != v) { field = v; describe(); invalidate() } }
    /** False: a still picture (animations are off in the phone or in the keyboard, or the battery is being saved). */
    var moves = true; set(v) { if (field != v) { field = v; settle(); invalidate() } }
    /** A private field: eyes covered. */
    var shy = false; set(v) { if (field != v) { field = v; if (v) become(Act.SHY) else if (act == Act.SHY) become(Act.REST); if (!v) touched() } }

    var act = Act.REST; private set
    private var since = 0L
    private val pose = Pose()
    private val art = BuddyArt()
    private var lookX = 0f; private var lookY = 0f
    private var lastKey = 0L; private var hop = 0L; private var blinkAt = 0L
    /** Time between keys, smoothed: small = fast typing. */
    private var pace = 1000f
    private var lastFrame = 0L
    internal var frames = 0; private set

    init { isClickable = true; isFocusable = true; setOnClickListener { funny() }; describe() }
    private fun describe() { contentDescription = "${Buddies.name(who)}, החבר של המקלדת. לחיצה: תעלול" }

    private val now get() = SystemClock.uptimeMillis()
    private fun become(a: Act) { if (act != a) lastFrame = 0L; act = a; since = now; invalidate() }

    // What it does while nothing happens: two blinks, then sleep. After that no message and no frame is waiting.
    // A key only notes the time: the message that already waits looks at it, so typing does not queue one per key.
    private var last = 0L; private var step = 0; private var waiting = false
    private val quiet = object : Runnable {
        override fun run() {
            waiting = false; val left = last + PAUSE - now
            if (shy || !moves) return
            if (left > 0) { later(left); return }
            if (act == Act.DANCE) { later(PAUSE); return }
            when (step++) { 0, 1 -> { blinkAt = now; lookX *= 0.3f; lookY = 0f; if (act == Act.HAPPY) become(Act.REST); invalidate(); later(2900) }; else -> if (act == Act.REST || act == Act.HAPPY) become(Act.SLEEP) }
        }
    }
    private fun later(ms: Long) { waiting = true; postDelayed(quiet, ms) }
    private fun touched() { last = now; step = 0; if (!waiting && moves && !shy && isAttachedToWindow) later(PAUSE) }

    /** A key went down at ([x], [y]) relative to this view's middle, in px. */
    fun key(x: Float, y: Float) {
        if (shy) return
        val t = now; val gap = min(1200L, t - lastKey); lastKey = t; pace += (gap - pace) * 0.22f
        val d = 90 * resources.displayMetrics.density
        lookX = (x / d / 1.6f).coerceIn(-1f, 1f); lookY = (y / d / 1.2f).coerceIn(-1f, 1f)
        if (!moves) return
        hop = t
        when (act) { Act.SLEEP -> become(Act.REST); Act.REST -> if (pace < FAST) become(Act.HAPPY); Act.HAPPY -> if (pace > FAST * 1.5f) become(Act.REST); else -> {} }
        touched(); invalidate()
    }
    fun fright() { if (!shy && moves && act != Act.FRIGHT) become(Act.FRIGHT); touched() }
    fun party() { if (!shy && moves && act != Act.PARTY) { become(Act.PARTY); touched() } }
    /** Dictation goes on ([on]) or ended. */
    fun dance(on: Boolean) { if (shy || !moves) return; if (on && act != Act.DANCE) become(Act.DANCE) else if (!on && act == Act.DANCE) become(Act.REST); touched() }
    fun funny() { if (!shy && moves) { performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); become(Act.TRICK); touched() } }

    /** The keyboard goes away: nothing may stay behind. */
    fun pause() { stopWaiting(); settle() }
    private fun stopWaiting() { waiting = false; removeCallbacks(quiet) }
    fun resume() { if (act == Act.SLEEP) become(Act.REST); touched() }
    private fun settle() { act = if (shy) Act.SHY else Act.REST; since = now; lastFrame = 0L; pose.rest(); lookX = 0f; lookY = 0f; hop = 0L; blinkAt = 0L; invalidate() }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); stopWaiting() }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); touched() }

    /** As high as the strip and never the reason for its height. */
    override fun onMeasure(ws: Int, hs: Int) = setMeasuredDimension(MeasureSpec.getSize(ws), if (MeasureSpec.getMode(hs) == MeasureSpec.EXACTLY) MeasureSpec.getSize(hs) else 0)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean { if (e.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true); return super.onTouchEvent(e) }

    override fun onDraw(c: Canvas) {
        val t = now
        if (!moves) { pose.rest(); if (shy) { pose.hide = 1f; pose.lid = 1f } }
        else if (step(t)) { frames++; postInvalidateOnAnimation() } else lastFrame = 0L
        paint(c)
    }
    private fun paint(c: Canvas) {
        val s = min(width / 42f, height / 46.5f); if (s <= 0) return
        c.save(); c.translate(width / 2f - 20 * s, height - 40 * s); c.scale(s, s); art.draw(c, who, pose); c.restore()
    }

    private var busy = false; private var dt = 16f
    /** One step of [v] towards [goal]. What is close enough snaps, so that it ends. */
    private fun to(v: Float, goal: Float, ms: Float): Float { val n = v + (goal - v) * min(1f, dt / ms); return if (abs(goal - n) < 0.012f) goal else { busy = true; n } }

    /** Brings the pose to time [t]; false when it has come to rest and no other frame is needed. */
    internal fun step(t: Long): Boolean {
        dt = if (lastFrame == 0L) 16f else min(50L, t - lastFrame).toFloat(); lastFrame = t
        val p = pose; val e = (t - since).toFloat()
        if (act.ms > 0 && e >= act.ms) { act = Act.REST; since = t; return step(t) }
        busy = false
        var gx = lookX; var gy = lookY; var lid = 0f; var joy = 0f; var fright = 0f; var arms = 0f; var hide = 0f; var tilt = 0f; var up = 0f; var squash = 0f
        p.trick = 0f; p.sleep = false; var beat = true
        val sec = t % 100_000 / 1000f
        when (act) {
            Act.REST -> beat = t - hop < 600
            Act.HAPPY -> { joy = if (e > 250) 1f else 0f; arms = 0.35f; tilt = 3.5f * sin(sec * 7f); if (t - lastKey > 1300) { act = Act.REST; since = t } }
            Act.FRIGHT -> { fright = 1f; arms = 0.75f; val u = min(1f, e / 260f); up = 5f * sin(u * PI.toFloat()); tilt = 2.2f * sin(e / 22f) * max(0f, 1 - e / 700f); gx = 0f; gy = 0f }
            Act.PARTY -> { joy = 1f; arms = 1f; val u = e / 375f % 1f; up = 5.5f * sin(u * PI.toFloat()); squash = if (u < 0.12f) 0.14f * (1 - u / 0.12f) else if (u > 0.9f) 0.14f * (u - 0.9f) / 0.1f else -0.05f }
            Act.DANCE -> { joy = 1f; val u = sec * 2.05f; tilt = 9f * sin(u * PI.toFloat()); up = 2.4f * abs(sin(u * PI.toFloat())); arms = 0.55f + 0.45f * sin(u * PI.toFloat()); squash = 0.05f * sin(u * 2 * PI.toFloat()) }
            Act.TRICK -> { p.trick = e / act.ms; val u = p.trick; if (who == "robot" || who == "octopus") { gy = -0.6f; if (u > 0.85f) joy = 1f } else if (u > 0.82f) joy = 1f; if (who == "cube") { up = 3f * sin(u * PI.toFloat()); if (u > 0.2f) fright = if (u < 0.75f) 0.6f else 0f }; if (who == "ghost") { arms = if (u > 0.5f) 1f else 0f; fright = if (u in 0.5f..0.82f) 1f else 0f } }
            Act.SHY -> { hide = 1f; lid = 1f; gx = 0f; gy = 0f; beat = false }
            Act.SLEEP -> { lid = 1f; gx = 0f; gy = 0.6f; squash = 0.07f; p.sleep = e > 260; beat = false; if (!p.sleep) busy = true }
        }
        // a small nod with every key, and the blink
        val h = (t - hop) / 130f; if (act != Act.PARTY && act != Act.SHY && h in 0f..1f) { squash += 0.07f * sin(h * PI.toFloat()); busy = true }
        val b = (t - blinkAt) / 170f; if (act == Act.REST && b in 0f..1f) { lid = sin(b * PI.toFloat()) * 1.1f; busy = true }
        val quick = act == Act.PARTY || act == Act.DANCE || act == Act.FRIGHT || act == Act.TRICK || act == Act.HAPPY
        p.gx = to(p.gx, gx, 55f); p.gy = to(p.gy, gy, 55f); p.lid = if (b in 0f..1f && act == Act.REST) lid.coerceAtMost(1f) else to(p.lid, lid, 60f)
        p.joy = to(p.joy, joy, 45f); p.fright = to(p.fright, fright, 40f); p.arms = to(p.arms, arms, 55f); p.hide = to(p.hide, hide, 90f)
        p.tilt = if (quick) tilt else to(p.tilt, 0f, 70f); p.up = if (quick) up else to(p.up, 0f, 60f); p.squash = squash
        // Tails and tentacles start and stop softly.
        p.live = to(p.live, if (beat) 1f else 0f, 160f); if (p.live > 0f) { p.beat += dt / 1000f; if (beat) busy = true }
        return busy || quick
    }

    /** Test and settings: draws the pose of [a] as it is [ms] after it began. */
    internal fun drawAt(c: Canvas, a: Act, ms: Long, x: Float = 0f, y: Float = 0f) {
        moves = true; shy = a == Act.SHY; act = a; pose.rest(); lookX = x; lookY = y; val t0 = 1_000_000L; since = t0; lastFrame = 0L; hop = 0; blinkAt = 0; lastKey = t0 + ms
        var t = t0; while (t < t0 + ms) { step(t); t += 16 }
        paint(c)
    }

    private companion object { const val FAST = 210f; const val PAUSE = 2300L }
}
