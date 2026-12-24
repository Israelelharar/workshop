package il.elharar.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/** Line icons drawn from paths on a 24x24 grid, so they stay sharp at any size and take the theme color. */
object Icons {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    /** Draws [name] centered at (cx, cy) with the given size in px. Locked: theme previews are drawn on another thread. */
    @Synchronized fun draw(c: Canvas, name: String, cx: Float, cy: Float, size: Float, color: Int, filled: Boolean = false) {
        if (name.isNotEmpty() && name[0] > '\u2000') { emoji(c, name, cx, cy, size, color); return }
        val s = size / 24f
        c.save()
        c.translate(cx - size / 2, cy - size / 2)
        c.scale(s, s)
        p.color = color
        p.strokeWidth = 1.9f
        p.style = Paint.Style.STROKE
        path.reset()
        when (name) {
            "delete" -> {
                path.moveTo(8f, 5f); path.lineTo(21f, 5f); path.lineTo(21f, 19f); path.lineTo(8f, 19f); path.lineTo(2.5f, 12f); path.close()
                c.drawPath(path, p)
                c.drawLine(11.5f, 9f, 17f, 15f, p); c.drawLine(17f, 9f, 11.5f, 15f, p)
            }
            "shift" -> {
                path.moveTo(12f, 3.5f); path.lineTo(21f, 13f); path.lineTo(16f, 13f); path.lineTo(16f, 19f)
                path.lineTo(8f, 19f); path.lineTo(8f, 13f); path.lineTo(3f, 13f); path.close()
                if (filled) { p.style = Paint.Style.FILL_AND_STROKE }
                c.drawPath(path, p)
            }
            "capslock" -> {
                path.moveTo(12f, 3f); path.lineTo(21f, 12f); path.lineTo(16f, 12f); path.lineTo(16f, 16f)
                path.lineTo(8f, 16f); path.lineTo(8f, 12f); path.lineTo(3f, 12f); path.close()
                p.style = Paint.Style.FILL_AND_STROKE; c.drawPath(path, p)
                p.style = Paint.Style.STROKE; c.drawLine(8f, 20.5f, 16f, 20.5f, p)
            }
            "enter" -> {
                path.moveTo(20f, 5f); path.lineTo(20f, 13f); path.lineTo(5f, 13f)
                c.drawPath(path, p)
                path.reset(); path.moveTo(9f, 9f); path.lineTo(5f, 13f); path.lineTo(9f, 17f); c.drawPath(path, p)
            }
            "send" -> {
                path.moveTo(3f, 11f); path.lineTo(21f, 3.5f); path.lineTo(14f, 21f); path.lineTo(11f, 13f); path.close()
                c.drawPath(path, p); c.drawLine(11f, 13f, 21f, 3.5f, p)
            }
            "search" -> { c.drawCircle(10.5f, 10.5f, 6.5f, p); c.drawLine(15.5f, 15.5f, 20.5f, 20.5f, p) }
            "next" -> {
                c.drawLine(4f, 12f, 19f, 12f, p)
                path.moveTo(13f, 6f); path.lineTo(19f, 12f); path.lineTo(13f, 18f); c.drawPath(path, p)
            }
            "prev" -> {
                c.drawLine(5f, 12f, 20f, 12f, p)
                path.moveTo(11f, 6f); path.lineTo(5f, 12f); path.lineTo(11f, 18f); c.drawPath(path, p)
            }
            "done" -> { path.moveTo(4.5f, 12.5f); path.lineTo(9.5f, 17.5f); path.lineTo(19.5f, 6.5f); c.drawPath(path, p) }
            "lang" -> {
                c.drawCircle(12f, 12f, 9f, p)
                c.drawLine(3f, 12f, 21f, 12f, p)
                c.drawOval(8f, 3f, 16f, 21f, p)
            }
            "mic" -> {
                c.drawRoundRect(9f, 3f, 15f, 14.5f, 3f, 3f, p)
                path.moveTo(5.5f, 11f); path.cubicTo(5.5f, 19f, 18.5f, 19f, 18.5f, 11f); c.drawPath(path, p)
                c.drawLine(12f, 17.5f, 12f, 21f, p)
            }
            "emoji" -> {
                c.drawCircle(12f, 12f, 9f, p)
                p.style = Paint.Style.FILL; c.drawCircle(9f, 10f, 1.2f, p); c.drawCircle(15f, 10f, 1.2f, p)
                p.style = Paint.Style.STROKE
                path.moveTo(8f, 14.5f); path.quadTo(12f, 18f, 16f, 14.5f); c.drawPath(path, p)
            }
            "clipboard" -> {
                c.drawRoundRect(5f, 5f, 19f, 21f, 2.5f, 2.5f, p)
                c.drawRoundRect(9f, 3f, 15f, 7f, 1.5f, 1.5f, p)
                c.drawLine(8.5f, 12f, 15.5f, 12f, p); c.drawLine(8.5f, 16f, 13.5f, 16f, p)
            }
            "undo" -> {
                path.moveTo(9f, 5f); path.lineTo(4.5f, 9.5f); path.lineTo(9f, 14f); c.drawPath(path, p)
                path.reset(); path.moveTo(4.5f, 9.5f); path.lineTo(14f, 9.5f); path.cubicTo(22f, 9.5f, 22f, 20f, 14f, 20f)
                path.lineTo(9f, 20f); c.drawPath(path, p)
            }
            "ai" -> {
                star(11f, 12f, 8f); c.drawPath(path, p)
                path.reset(); star(18.5f, 5f, 3.2f); p.style = Paint.Style.FILL; c.drawPath(path, p)
            }
            "settings" -> { // a gear: eight soft teeth around a ring
                for (i in 0 until 8) {
                    val a = i * 45.0
                    gear(a - 13, 9.3f, i == 0); gear(a + 13, 9.3f, false); gear(a + 21, 7f, false); gear(a + 24, 7f, false)
                }
                path.close(); c.drawPath(path, p); c.drawCircle(12f, 12f, 2.9f, p)
            }
            "translate" -> {
                c.drawRoundRect(2.5f, 3f, 13.5f, 14f, 2f, 2f, p)
                c.drawRoundRect(10.5f, 10f, 21.5f, 21f, 2f, 2f, p)
                c.drawLine(5.5f, 7f, 10.5f, 7f, p); c.drawLine(8f, 7f, 8f, 11f, p)
                c.drawLine(13.5f, 18.5f, 16f, 12.5f, p); c.drawLine(16f, 12.5f, 18.5f, 18.5f, p); c.drawLine(14.5f, 16.5f, 17.5f, 16.5f, p)
            }
            "hide" -> { path.moveTo(5f, 9f); path.lineTo(12f, 16f); path.lineTo(19f, 9f); c.drawPath(path, p) }
            "up" -> { path.moveTo(5f, 15f); path.lineTo(12f, 8f); path.lineTo(19f, 15f); c.drawPath(path, p) }
            "access" -> { // a person with open arms
                c.drawCircle(12f, 4.6f, 1.9f, p)
                path.moveTo(4.5f, 9f); path.lineTo(9.8f, 10.2f); path.lineTo(9.8f, 14f); path.lineTo(7.6f, 21f)
                path.moveTo(19.5f, 9f); path.lineTo(14.2f, 10.2f); path.lineTo(14.2f, 14f); path.lineTo(16.4f, 21f)
                path.moveTo(9.8f, 10.2f); path.lineTo(14.2f, 10.2f); path.moveTo(9.8f, 14f); path.lineTo(14.2f, 14f)
                c.drawPath(path, p)
            }
            "palette" -> {
                path.moveTo(12f, 3f); path.cubicTo(5f, 3f, 2.5f, 9f, 3.5f, 13.5f); path.cubicTo(4.5f, 18f, 9f, 21f, 12f, 21f)
                path.cubicTo(14f, 21f, 14f, 18.5f, 13f, 17.5f); path.cubicTo(12f, 16f, 13f, 14.5f, 15f, 14.5f)
                path.lineTo(17f, 14.5f); path.cubicTo(20f, 14.5f, 21.5f, 12.5f, 21f, 10f); path.cubicTo(20f, 5.5f, 16f, 3f, 12f, 3f)
                c.drawPath(path, p)
                p.style = Paint.Style.FILL
                c.drawCircle(8f, 10f, 1.3f, p); c.drawCircle(12f, 7f, 1.3f, p); c.drawCircle(16f, 9.5f, 1.3f, p); c.drawCircle(8f, 14.5f, 1.3f, p)
            }
            "wand" -> {
                c.drawLine(4f, 20f, 15f, 9f, p)
                path.moveTo(17.5f, 2.5f); path.lineTo(18.4f, 5.6f); path.lineTo(21.5f, 6.5f); path.lineTo(18.4f, 7.4f)
                path.lineTo(17.5f, 10.5f); path.lineTo(16.6f, 7.4f); path.lineTo(13.5f, 6.5f); path.lineTo(16.6f, 5.6f); path.close()
                p.style = Paint.Style.FILL; c.drawPath(path, p)
            }
            "image" -> {
                c.drawRoundRect(3f, 4.5f, 21f, 19.5f, 2.5f, 2.5f, p)
                c.drawCircle(8.5f, 9.5f, 1.8f, p)
                path.moveTo(3.5f, 17f); path.lineTo(9f, 12.5f); path.lineTo(13f, 16f); path.lineTo(16f, 13.5f); path.lineTo(20.5f, 17.5f)
                c.drawPath(path, p)
            }
            "grid" -> {
                c.drawRoundRect(4f, 4f, 11f, 11f, 2.2f, 2.2f, p); c.drawRoundRect(13f, 4f, 20f, 11f, 2.2f, 2.2f, p)
                c.drawRoundRect(4f, 13f, 11f, 20f, 2.2f, 2.2f, p); c.drawRoundRect(13f, 13f, 20f, 20f, 2.2f, 2.2f, p)
            }
            "close" -> { c.drawLine(6f, 6f, 18f, 18f, p); c.drawLine(18f, 6f, 6f, 18f, p) }
            "keyboard" -> {
                c.drawRoundRect(2.5f, 6f, 21.5f, 18f, 2.5f, 2.5f, p)
                p.style = Paint.Style.FILL
                for (r in 0..1) for (k in 0..4) c.drawCircle(6f + k * 3f, 9.5f + r * 3f, 0.9f, p)
                p.style = Paint.Style.STROKE; c.drawLine(8f, 15.2f, 16f, 15.2f, p)
            }
            "cursor" -> {
                path.moveTo(4f, 12f); path.lineTo(8f, 8f); path.moveTo(4f, 12f); path.lineTo(8f, 16f)
                path.moveTo(20f, 12f); path.lineTo(16f, 8f); path.moveTo(20f, 12f); path.lineTo(16f, 16f)
                c.drawPath(path, p); c.drawLine(12f, 5f, 12f, 19f, p)
            }
            "trash" -> {
                c.drawLine(4f, 6.5f, 20f, 6.5f, p)
                path.moveTo(6f, 6.5f); path.lineTo(7.2f, 20f); path.lineTo(16.8f, 20f); path.lineTo(18f, 6.5f); c.drawPath(path, p)
                path.reset(); path.moveTo(9.5f, 6.5f); path.lineTo(9.5f, 3.8f); path.lineTo(14.5f, 3.8f); path.lineTo(14.5f, 6.5f); c.drawPath(path, p)
            }
            "pin" -> {
                path.moveTo(9f, 3f); path.lineTo(15f, 3f); path.lineTo(14f, 9f); path.lineTo(17.5f, 13f); path.lineTo(6.5f, 13f)
                path.lineTo(10f, 9f); path.close(); if (filled) p.style = Paint.Style.FILL_AND_STROKE; c.drawPath(path, p); c.drawLine(12f, 13f, 12f, 21f, p)
            }
            "stop" -> { p.style = Paint.Style.FILL; c.drawRoundRect(6f, 6f, 18f, 18f, 2.5f, 2.5f, p) }
            "swap" -> { // move to the other side
                path.moveTo(4f, 8.5f); path.lineTo(19f, 8.5f); path.moveTo(15.5f, 5f); path.lineTo(19f, 8.5f); path.lineTo(15.5f, 12f)
                path.moveTo(20f, 15.5f); path.lineTo(5f, 15.5f); path.moveTo(8.5f, 12f); path.lineTo(5f, 15.5f); path.lineTo(8.5f, 19f)
                c.drawPath(path, p)
            }
            "expand" -> { // back to full width
                c.drawLine(3.5f, 6f, 3.5f, 18f, p); c.drawLine(20.5f, 6f, 20.5f, 18f, p); c.drawLine(7f, 12f, 17f, 12f, p)
                path.moveTo(10f, 9f); path.lineTo(7f, 12f); path.lineTo(10f, 15f); path.moveTo(14f, 9f); path.lineTo(17f, 12f); path.lineTo(14f, 15f)
                c.drawPath(path, p)
            }
            "onehand" -> { // a narrow keyboard pushed to one side
                c.drawRoundRect(9f, 6f, 21.5f, 18f, 2.2f, 2.2f, p)
                p.style = Paint.Style.FILL
                for (r in 0..1) for (k in 0..2) c.drawCircle(12.5f + k * 3f, 9.5f + r * 3f, 0.9f, p)
                p.style = Paint.Style.STROKE
                path.moveTo(2.5f, 12f); path.lineTo(6.5f, 12f); path.moveTo(4.8f, 10f); path.lineTo(6.8f, 12f); path.lineTo(4.8f, 14f)
                c.drawPath(path, p)
            }
            // ---- editing ----
            "left" -> { path.moveTo(14.5f, 5f); path.lineTo(7.5f, 12f); path.lineTo(14.5f, 19f); c.drawPath(path, p) }
            "right" -> { path.moveTo(9.5f, 5f); path.lineTo(16.5f, 12f); path.lineTo(9.5f, 19f); c.drawPath(path, p) }
            "wordleft" -> {
                path.moveTo(11.5f, 6f); path.lineTo(5.5f, 12f); path.lineTo(11.5f, 18f)
                path.moveTo(18.5f, 6f); path.lineTo(12.5f, 12f); path.lineTo(18.5f, 18f); c.drawPath(path, p)
            }
            "wordright" -> {
                path.moveTo(12.5f, 6f); path.lineTo(18.5f, 12f); path.lineTo(12.5f, 18f)
                path.moveTo(5.5f, 6f); path.lineTo(11.5f, 12f); path.lineTo(5.5f, 18f); c.drawPath(path, p)
            }
            "lineleft" -> {
                c.drawLine(5f, 5.5f, 5f, 18.5f, p); c.drawLine(9f, 12f, 20f, 12f, p)
                path.moveTo(14f, 7f); path.lineTo(9f, 12f); path.lineTo(14f, 17f); c.drawPath(path, p)
            }
            "lineright" -> {
                c.drawLine(19f, 5.5f, 19f, 18.5f, p); c.drawLine(4f, 12f, 15f, 12f, p)
                path.moveTo(10f, 7f); path.lineTo(15f, 12f); path.lineTo(10f, 17f); c.drawPath(path, p)
            }
            "doctop" -> {
                c.drawLine(5.5f, 4.5f, 18.5f, 4.5f, p); c.drawLine(12f, 9f, 12f, 20f, p)
                path.moveTo(7f, 14f); path.lineTo(12f, 9f); path.lineTo(17f, 14f); c.drawPath(path, p)
            }
            "docbottom" -> {
                c.drawLine(5.5f, 19.5f, 18.5f, 19.5f, p); c.drawLine(12f, 4f, 12f, 15f, p)
                path.moveTo(7f, 10f); path.lineTo(12f, 15f); path.lineTo(17f, 10f); c.drawPath(path, p)
            }
            "select" -> { // a selection handle next to a highlighted word
                val a = p.alpha
                p.style = Paint.Style.FILL; p.alpha = a * 35 / 100; c.drawRoundRect(7f, 6.5f, 21f, 16f, 2f, 2f, p); p.alpha = a
                c.drawCircle(5f, 19f, 2.6f, p)
                p.style = Paint.Style.STROKE; c.drawLine(5f, 4f, 5f, 18f, p); c.drawLine(10f, 11.2f, 18f, 11.2f, p)
            }
            "selectall" -> {
                path.moveTo(4f, 8f); path.lineTo(4f, 5.5f); path.quadTo(4f, 4f, 5.5f, 4f); path.lineTo(8f, 4f)
                path.moveTo(16f, 4f); path.lineTo(18.5f, 4f); path.quadTo(20f, 4f, 20f, 5.5f); path.lineTo(20f, 8f)
                path.moveTo(20f, 16f); path.lineTo(20f, 18.5f); path.quadTo(20f, 20f, 18.5f, 20f); path.lineTo(16f, 20f)
                path.moveTo(8f, 20f); path.lineTo(5.5f, 20f); path.quadTo(4f, 20f, 4f, 18.5f); path.lineTo(4f, 16f)
                c.drawPath(path, p); c.drawLine(8f, 10f, 16f, 10f, p); c.drawLine(10f, 14f, 16f, 14f, p)
            }
            "cut" -> {
                c.drawCircle(6.5f, 18f, 2.6f, p); c.drawCircle(17.5f, 18f, 2.6f, p)
                c.drawLine(8f, 15.8f, 16.5f, 3.5f, p); c.drawLine(16f, 15.8f, 7.5f, 3.5f, p)
            }
            "paste" -> {
                path.moveTo(9f, 4.8f); path.lineTo(7f, 4.8f); path.quadTo(5f, 4.8f, 5f, 6.8f); path.lineTo(5f, 18.5f); path.quadTo(5f, 20.5f, 7f, 20.5f)
                path.lineTo(17f, 20.5f); path.quadTo(19f, 20.5f, 19f, 18.5f); path.lineTo(19f, 6.8f); path.quadTo(19f, 4.8f, 17f, 4.8f); path.lineTo(15f, 4.8f)
                c.drawPath(path, p); c.drawRoundRect(9f, 3f, 15f, 6.8f, 1.5f, 1.5f, p)
                path.reset(); path.moveTo(12f, 10f); path.lineTo(12f, 16.5f); path.moveTo(9.3f, 14f); path.lineTo(12f, 16.7f); path.lineTo(14.7f, 14f); c.drawPath(path, p)
            }
            "bold" -> {
                p.strokeWidth = 2.9f
                path.moveTo(7.5f, 5f); path.lineTo(7.5f, 19f); path.lineTo(13.5f, 19f); path.cubicTo(18.5f, 19f, 18.5f, 11.8f, 13.5f, 11.8f)
                path.lineTo(7.5f, 11.8f); path.moveTo(7.5f, 5f); path.lineTo(12.7f, 5f); path.cubicTo(17f, 5f, 17f, 11.8f, 12.7f, 11.8f); c.drawPath(path, p)
            }
            "italic" -> { c.drawLine(10f, 5f, 17f, 5f, p); c.drawLine(7f, 19f, 14f, 19f, p); c.drawLine(13.7f, 5f, 10.3f, 19f, p) }
            "strike" -> {
                path.moveTo(17f, 7.5f); path.cubicTo(15.5f, 3.6f, 7f, 3.8f, 7f, 8.2f); path.cubicTo(7f, 10.2f, 8.6f, 11.3f, 11f, 12f)
                path.moveTo(15f, 13f); path.cubicTo(20f, 16f, 16f, 20f, 12f, 20f); path.cubicTo(9f, 20f, 7f, 18.6f, 6.6f, 16.2f)
                c.drawPath(path, p); c.drawLine(3.5f, 12f, 20.5f, 12f, p)
            }
            "mono" -> {
                path.moveTo(8f, 7f); path.lineTo(3f, 12f); path.lineTo(8f, 17f); path.moveTo(16f, 7f); path.lineTo(21f, 12f); path.lineTo(16f, 17f); c.drawPath(path, p)
                c.drawLine(13.6f, 5f, 10.4f, 19f, p)
            }
            "bullets" -> { // right-to-left list
                for (i in 0..2) c.drawLine(4f, 6f + i * 6f, 15f, 6f + i * 6f, p)
                p.style = Paint.Style.FILL; for (i in 0..2) c.drawCircle(19.5f, 6f + i * 6f, 1.6f, p)
            }
            "numbers" -> {
                for (i in 0..2) c.drawLine(3.5f, 6f + i * 6f, 13f, 6f + i * 6f, p)
                p.strokeWidth = 1.6f
                path.moveTo(17.5f, 5f); path.lineTo(19.3f, 3.7f); path.lineTo(19.3f, 9.3f)
                path.moveTo(17.3f, 14.6f); path.cubicTo(17.6f, 12.6f, 21f, 13f, 20.6f, 15.2f); path.cubicTo(20.4f, 16.6f, 18f, 18f, 17.2f, 19.6f); path.lineTo(21f, 19.6f)
                c.drawPath(path, p)
            }
            "quote" -> {
                c.drawLine(19.5f, 4.5f, 19.5f, 19.5f, p)
                c.drawLine(4f, 7f, 15f, 7f, p); c.drawLine(7f, 12f, 15f, 12f, p); c.drawLine(4f, 17f, 15f, 17f, p)
            }
            // ---- clipboard ----
            "link" -> {
                path.moveTo(10f, 14f); path.cubicTo(8f, 12f, 8.5f, 10.3f, 10f, 8.8f); path.lineTo(13.2f, 5.6f); path.cubicTo(17f, 2.2f, 21.8f, 7f, 18.4f, 10.8f); path.lineTo(16.6f, 12.6f)
                path.moveTo(14f, 10f); path.cubicTo(16f, 12f, 15.5f, 13.7f, 14f, 15.2f); path.lineTo(10.8f, 18.4f); path.cubicTo(7f, 21.8f, 2.2f, 17f, 5.6f, 13.2f); path.lineTo(7.4f, 11.4f)
                c.drawPath(path, p)
            }
            "mail" -> {
                c.drawRoundRect(3f, 5.5f, 21f, 18.5f, 2.5f, 2.5f, p)
                path.moveTo(4f, 7.5f); path.lineTo(12f, 13.5f); path.lineTo(20f, 7.5f); c.drawPath(path, p)
            }
            "phone" -> {
                path.moveTo(5f, 4.5f); path.lineTo(8.5f, 4f); path.lineTo(10.3f, 8.6f); path.lineTo(8.2f, 10.4f); path.cubicTo(9.4f, 13f, 11f, 14.6f, 13.6f, 15.8f)
                path.lineTo(15.4f, 13.7f); path.lineTo(20f, 15.5f); path.lineTo(19.5f, 19f); path.cubicTo(19.3f, 20f, 18.5f, 20.4f, 17.6f, 20.4f)
                path.cubicTo(9.6f, 20f, 4f, 14.4f, 3.6f, 6.4f); path.cubicTo(3.6f, 5.4f, 4f, 4.7f, 5f, 4.5f); path.close(); c.drawPath(path, p)
            }
            "code" -> { // a one-time code: key-shaped
                c.drawCircle(8f, 14.5f, 4.3f, p); c.drawLine(11.2f, 11.5f, 19.5f, 4f, p)
                path.moveTo(16f, 7.3f); path.lineTo(18.7f, 10f); c.drawPath(path, p)
            }
            "warn" -> {
                path.moveTo(12f, 3.8f); path.lineTo(21.3f, 19.8f); path.lineTo(2.7f, 19.8f); path.close(); c.drawPath(path, p); c.drawLine(12f, 9.8f, 12f, 14f, p)
                p.style = Paint.Style.FILL; c.drawCircle(12f, 16.8f, 1.1f, p)
            }
            "text" -> { c.drawLine(4.5f, 6f, 19.5f, 6f, p); c.drawLine(4.5f, 12f, 19.5f, 12f, p); c.drawLine(10.5f, 18f, 19.5f, 18f, p) }
            // ---- tools ----
            "gauge" -> { // how much is left
                c.drawArc(3.5f, 5f, 20.5f, 22f, 160f, 220f, false, p); c.drawLine(12f, 14f, 15.8f, 9.6f, p)
                p.style = Paint.Style.FILL; c.drawCircle(12f, 14f, 1.7f, p)
            }
            "calendar" -> {
                c.drawRoundRect(3.5f, 5f, 20.5f, 20.5f, 2.8f, 2.8f, p); c.drawLine(3.5f, 10f, 20.5f, 10f, p)
                c.drawLine(8f, 3f, 8f, 6.5f, p); c.drawLine(16f, 3f, 16f, 6.5f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(8.2f, 13.7f, 1.15f, p); c.drawCircle(12f, 13.7f, 1.15f, p); c.drawCircle(15.8f, 13.7f, 1.15f, p); c.drawCircle(8.2f, 17.2f, 1.15f, p); c.drawCircle(12f, 17.2f, 1.15f, p)
            }
            "hcalendar" -> { // Hebrew date: a page with a Star of David
                c.drawRoundRect(3.5f, 5f, 20.5f, 20.5f, 2.8f, 2.8f, p); c.drawLine(8f, 3f, 8f, 6.5f, p); c.drawLine(16f, 3f, 16f, 6.5f, p)
                p.strokeWidth = 1.4f
                path.moveTo(12f, 8.6f); path.lineTo(15.8f, 15.2f); path.lineTo(8.2f, 15.2f); path.close()
                path.moveTo(12f, 17.4f); path.lineTo(15.8f, 10.8f); path.lineTo(8.2f, 10.8f); path.close(); c.drawPath(path, p)
            }
            "niqqud" -> { // the letter bet with vowel points under it
                path.moveTo(6.5f, 4.5f); path.lineTo(14f, 4.5f); path.quadTo(16.8f, 4.5f, 16.8f, 7.3f); path.lineTo(16.8f, 14f)
                path.moveTo(5.5f, 14f); path.lineTo(19f, 14f); c.drawPath(path, p)
                p.style = Paint.Style.FILL; c.drawCircle(8.2f, 19f, 1.3f, p); c.drawCircle(12.2f, 19f, 1.3f, p); c.drawCircle(16.2f, 19f, 1.3f, p); c.drawCircle(11.6f, 9.3f, 1.2f, p)
            }
            "retry" -> {
                path.moveTo(19.2f, 9f); path.cubicTo(17.6f, 5.8f, 14.8f, 4.2f, 11.8f, 4.2f); path.cubicTo(7.4f, 4.2f, 4f, 7.7f, 4f, 12f)
                path.cubicTo(4f, 16.3f, 7.4f, 19.8f, 11.8f, 19.8f); path.cubicTo(15.4f, 19.8f, 18.3f, 17.7f, 19.4f, 14.6f)
                path.moveTo(19.8f, 4.2f); path.lineTo(19.5f, 9.2f); path.lineTo(14.6f, 8.8f); c.drawPath(path, p)
            }
            "numrow" -> { // a keyboard with a marked top row
                c.drawRoundRect(2.5f, 4.5f, 21.5f, 19.5f, 2.8f, 2.8f, p); c.drawLine(2.5f, 10.8f, 21.5f, 10.8f, p)
                val a = p.alpha
                p.style = Paint.Style.FILL; p.alpha = a * 40 / 100; c.drawRoundRect(3.4f, 5.4f, 20.6f, 10.2f, 1.6f, 1.6f, p); p.alpha = a
                c.drawCircle(7f, 7.7f, 1.05f, p); c.drawCircle(12f, 7.7f, 1.05f, p); c.drawCircle(17f, 7.7f, 1.05f, p)
                p.style = Paint.Style.STROKE; c.drawLine(8f, 15.4f, 16f, 15.4f, p)
            }
            "vibrate" -> {
                c.drawRoundRect(8f, 3.8f, 16f, 20.2f, 2f, 2f, p); c.drawLine(4.8f, 7.5f, 4.8f, 16.5f, p); c.drawLine(19.2f, 7.5f, 19.2f, 16.5f, p)
                c.drawLine(1.9f, 10f, 1.9f, 14f, p); c.drawLine(22.1f, 10f, 22.1f, 14f, p)
            }
            "private" -> { // an eye crossed out
                path.moveTo(3f, 12f); path.cubicTo(7f, 5.2f, 17f, 5.2f, 21f, 12f); path.cubicTo(17f, 18.8f, 7f, 18.8f, 3f, 12f); path.close(); c.drawPath(path, p)
                c.drawCircle(12f, 12f, 2.7f, p); c.drawLine(4.5f, 19.5f, 19.5f, 4.5f, p)
            }
            "fix" -> { // checked spelling
                path.moveTo(3.5f, 14f); path.lineTo(7.7f, 4f); path.lineTo(12f, 14f); path.moveTo(5f, 10.6f); path.lineTo(10.4f, 10.6f)
                path.moveTo(10.5f, 18f); path.lineTo(13.7f, 21f); path.lineTo(20.8f, 13.2f); c.drawPath(path, p)
            }
            "to_en" -> { path.moveTo(8f, 16.5f); path.lineTo(12f, 7.5f); path.lineTo(16f, 16.5f); path.moveTo(9.5f, 13.4f); path.lineTo(14.5f, 13.4f); c.drawPath(path, p); c.drawRoundRect(3.5f, 3.5f, 20.5f, 20.5f, 4f, 4f, p) }
            "to_he" -> { // alef
                path.moveTo(8f, 7.5f); path.lineTo(16f, 16.5f); path.moveTo(15.8f, 7.5f); path.lineTo(15.8f, 9f); path.quadTo(15.6f, 11.4f, 13.2f, 12.8f)
                path.moveTo(10f, 10f); path.quadTo(8f, 11.6f, 8.2f, 16.5f); c.drawPath(path, p); c.drawRoundRect(3.5f, 3.5f, 20.5f, 20.5f, 4f, 4f, p)
            }
            "formal" -> { // a briefcase
                c.drawRoundRect(3f, 7.5f, 21f, 19.5f, 2.5f, 2.5f, p); c.drawLine(3.5f, 12.7f, 20.5f, 12.7f, p); c.drawLine(12f, 11.3f, 12f, 14.3f, p)
                path.moveTo(8.5f, 7.5f); path.lineTo(8.5f, 5.8f); path.quadTo(8.5f, 4.2f, 10.1f, 4.2f); path.lineTo(13.9f, 4.2f); path.quadTo(15.5f, 4.2f, 15.5f, 5.8f); path.lineTo(15.5f, 7.5f); c.drawPath(path, p)
            }
            "casual" -> { bubble(c); p.style = Paint.Style.FILL; c.drawCircle(9.3f, 9.2f, 1.2f, p); c.drawCircle(14.7f, 9.2f, 1.2f, p); p.style = Paint.Style.STROKE
                path.reset(); path.moveTo(8.8f, 12f); path.quadTo(12f, 14.8f, 15.2f, 12f); c.drawPath(path, p) }
            "shorten" -> { // two arrows squeezing a line
                c.drawLine(4f, 12f, 20f, 12f, p); c.drawLine(12f, 2.8f, 12f, 8f, p); c.drawLine(12f, 21.2f, 12f, 16f, p)
                path.moveTo(9f, 5.6f); path.lineTo(12f, 8.4f); path.lineTo(15f, 5.6f); path.moveTo(9f, 18.4f); path.lineTo(12f, 15.6f); path.lineTo(15f, 18.4f); c.drawPath(path, p)
            }
            "reply" -> {
                path.moveTo(14.5f, 5f); path.lineTo(20f, 10.3f); path.lineTo(14.5f, 15.6f); path.moveTo(20f, 10.3f); path.lineTo(11f, 10.3f)
                path.cubicTo(6f, 10.3f, 4f, 13.5f, 4f, 19f); c.drawPath(path, p)
            }
            "summarize" -> {
                c.drawLine(4f, 5f, 20f, 5f, p); c.drawLine(4f, 9.2f, 20f, 9.2f, p)
                val a = p.alpha; p.style = Paint.Style.FILL; p.alpha = a * 40 / 100; c.drawRoundRect(4f, 13f, 20f, 20f, 2.5f, 2.5f, p); p.alpha = a
                p.style = Paint.Style.STROKE; c.drawRoundRect(4f, 13f, 20f, 20f, 2.5f, 2.5f, p)
            }
            "continue" -> {
                c.drawLine(4f, 6f, 20f, 6f, p); c.drawLine(12f, 12f, 20f, 12f, p); c.drawLine(4f, 12f, 8f, 12f, p); c.drawLine(4f, 18f, 13f, 18f, p)
                path.moveTo(7f, 15f); path.lineTo(4f, 18f); path.lineTo(7f, 21f); c.drawPath(path, p); p.style = Paint.Style.FILL
                c.drawCircle(16.4f, 18f, 1.1f, p); c.drawCircle(19.6f, 18f, 1.1f, p)
            }
            "ask" -> { bubble(c); path.reset(); path.moveTo(9.7f, 8.4f); path.cubicTo(10f, 5.6f, 14.6f, 5.9f, 14.3f, 8.7f); path.cubicTo(14.1f, 10.2f, 12f, 10.2f, 12f, 11.8f); c.drawPath(path, p)
                p.style = Paint.Style.FILL; c.drawCircle(12f, 14f, 1.1f, p) }
            // ---- emoji categories ----
            "clock" -> { c.drawCircle(12f, 12f, 8.8f, p); path.moveTo(12f, 7f); path.lineTo(12f, 12.3f); path.lineTo(15.5f, 14.3f); c.drawPath(path, p) }
            "people" -> { c.drawCircle(12f, 7.8f, 4f, p); path.moveTo(4.2f, 20.5f); path.cubicTo(4.8f, 12.8f, 19.2f, 12.8f, 19.8f, 20.5f); path.close(); c.drawPath(path, p) }
            "nature" -> { // a paw
                p.style = Paint.Style.FILL
                c.save(); c.rotate(-18f, 5.2f, 11f); c.drawOval(3.4f, 8.4f, 7f, 13.4f, p); c.restore()
                c.save(); c.rotate(18f, 18.8f, 11f); c.drawOval(17f, 8.4f, 20.6f, 13.4f, p); c.restore()
                c.drawOval(7.4f, 3.2f, 11.2f, 8.8f, p); c.drawOval(12.8f, 3.2f, 16.6f, 8.8f, p)
                p.style = Paint.Style.STROKE
                path.moveTo(12f, 11.4f); path.cubicTo(15f, 11.4f, 18.6f, 16f, 17.3f, 18.8f); path.cubicTo(16f, 21.4f, 13.8f, 19.7f, 12f, 19.7f)
                path.cubicTo(10.2f, 19.7f, 8f, 21.4f, 6.7f, 18.8f); path.cubicTo(5.4f, 16f, 9f, 11.4f, 12f, 11.4f); path.close(); c.drawPath(path, p)
            }
            "food" -> { // a steaming cup
                path.moveTo(4f, 10f); path.lineTo(17f, 10f); path.lineTo(17f, 14f); path.cubicTo(17f, 21.5f, 4f, 21.5f, 4f, 14f); path.close()
                path.moveTo(17f, 11.4f); path.cubicTo(22f, 11f, 22f, 16.8f, 16.4f, 16.6f)
                path.moveTo(8f, 3.3f); path.quadTo(6.8f, 5f, 8f, 6.8f); path.moveTo(12.7f, 3.3f); path.quadTo(11.5f, 5f, 12.7f, 6.8f); c.drawPath(path, p)
            }
            "travel" -> { // a car from the front
                path.moveTo(4f, 12f); path.lineTo(6.2f, 6.6f); path.quadTo(6.8f, 5.2f, 8.4f, 5.2f); path.lineTo(15.6f, 5.2f); path.quadTo(17.2f, 5.2f, 17.8f, 6.6f); path.lineTo(20f, 12f); c.drawPath(path, p)
                c.drawRoundRect(3.2f, 11.6f, 20.8f, 17.6f, 2.4f, 2.4f, p); c.drawLine(6f, 17.8f, 6f, 20.3f, p); c.drawLine(18f, 17.8f, 18f, 20.3f, p)
                p.style = Paint.Style.FILL; c.drawCircle(7.3f, 14.6f, 1.2f, p); c.drawCircle(16.7f, 14.6f, 1.2f, p)
            }
            "activity" -> { // a basketball
                c.drawCircle(12f, 12f, 8.8f, p); c.drawLine(12f, 3.2f, 12f, 20.8f, p); c.drawLine(3.2f, 12f, 20.8f, 12f, p)
                path.moveTo(5.6f, 5.9f); path.cubicTo(9.6f, 9f, 9.6f, 15f, 5.6f, 18.1f); path.moveTo(18.4f, 5.9f); path.cubicTo(14.4f, 9f, 14.4f, 15f, 18.4f, 18.1f); c.drawPath(path, p)
            }
            "objects" -> { // a light bulb
                path.moveTo(9f, 16.5f); path.cubicTo(9f, 14.2f, 5.6f, 13f, 5.6f, 9.2f); path.cubicTo(5.6f, 1f, 18.4f, 1f, 18.4f, 9.2f); path.cubicTo(18.4f, 13f, 15f, 14.2f, 15f, 16.5f); path.close()
                c.drawPath(path, p); c.drawLine(9.7f, 20.3f, 14.3f, 20.3f, p)
            }
            "heart" -> {
                path.moveTo(12f, 20f); path.cubicTo(-2f, 11f, 6f, 0.5f, 12f, 7f); path.cubicTo(18f, 0.5f, 26f, 11f, 12f, 20f); path.close()
                if (filled) p.style = Paint.Style.FILL_AND_STROKE; c.drawPath(path, p)
            }
            "flag" -> {
                c.drawLine(5f, 3.5f, 5f, 21f, p)
                path.moveTo(5f, 4.8f); path.cubicTo(9f, 2.6f, 13f, 7.4f, 19.5f, 4.8f); path.lineTo(19.5f, 13.6f); path.cubicTo(13f, 16.2f, 9f, 11.4f, 5f, 13.6f); c.drawPath(path, p)
            }
            "star" -> {
                for (i in 0 until 10) {
                    val a = Math.toRadians(-90.0 + i * 36); val r = if (i % 2 == 0) 9.2f else 4.2f
                    val x = 12 + r * Math.cos(a).toFloat(); val y = 12.6f + r * Math.sin(a).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close(); if (filled) p.style = Paint.Style.FILL_AND_STROKE; c.drawPath(path, p)
            }
            "candles" -> { // two Shabbat candles
                c.drawRoundRect(5f, 11f, 9f, 20.5f, 1f, 1f, p); c.drawRoundRect(15f, 11f, 19f, 20.5f, 1f, 1f, p)
                p.style = Paint.Style.FILL
                path.moveTo(7f, 2.8f); path.cubicTo(10f, 6f, 9f, 8.6f, 7f, 8.6f); path.cubicTo(5f, 8.6f, 4f, 6f, 7f, 2.8f)
                path.moveTo(17f, 2.8f); path.cubicTo(20f, 6f, 19f, 8.6f, 17f, 8.6f); path.cubicTo(15f, 8.6f, 14f, 6f, 17f, 2.8f); c.drawPath(path, p)
            }
            "gift" -> {
                c.drawRoundRect(3.5f, 8f, 20.5f, 12f, 1.2f, 1.2f, p); path.moveTo(5f, 12f); path.lineTo(5f, 20.5f); path.lineTo(19f, 20.5f); path.lineTo(19f, 12f)
                path.moveTo(12f, 8f); path.lineTo(12f, 20.5f); path.moveTo(12f, 8f); path.cubicTo(3.5f, 7.6f, 7.5f, 0.5f, 12f, 8f); path.cubicTo(16.5f, 0.5f, 20.5f, 7.6f, 12f, 8f); c.drawPath(path, p)
            }
            "app" -> { // a small screen with a spark
                path.moveTo(12.5f, 3.5f); path.lineTo(7f, 3.5f); path.quadTo(4f, 3.5f, 4f, 6.5f); path.lineTo(4f, 17.5f); path.quadTo(4f, 20.5f, 7f, 20.5f); path.lineTo(13.5f, 20.5f); path.quadTo(16.5f, 20.5f, 16.5f, 17.5f); path.lineTo(16.5f, 12.5f); c.drawPath(path, p); path.reset()
                c.drawLine(8.6f, 16.8f, 11.9f, 16.8f, p); c.drawLine(8f, 9f, 11.5f, 9f, p); c.drawLine(8f, 12.6f, 12f, 12.6f, p)
                p.style = Paint.Style.FILL; star(19.2f, 6.2f, 4.6f); c.drawPath(path, p)
            }
            "dots" -> { p.style = Paint.Style.FILL; for (i in 0..2) c.drawCircle(12f, 5.5f + i * 6.5f, 1.9f, p) }
            "chat" -> { bubble(c); c.drawLine(8f, 8.3f, 16f, 8.3f, p); c.drawLine(10.5f, 11.9f, 16f, 11.9f, p) }
            "sticker" -> { // a smiling sheet with a peeling corner
                path.moveTo(20.5f, 13.5f); path.lineTo(20.5f, 7f); path.quadTo(20.5f, 3.5f, 17f, 3.5f); path.lineTo(7f, 3.5f); path.quadTo(3.5f, 3.5f, 3.5f, 7f); path.lineTo(3.5f, 17f); path.quadTo(3.5f, 20.5f, 7f, 20.5f); path.lineTo(13.5f, 20.5f)
                path.close(); path.moveTo(13.5f, 20.5f); path.lineTo(13.5f, 16f); path.quadTo(13.5f, 13.5f, 16f, 13.5f); path.lineTo(20.5f, 13.5f)
                path.moveTo(7.6f, 13f); path.quadTo(8.7f, 15.2f, 10.6f, 15.6f); c.drawPath(path, p)
                p.style = Paint.Style.FILL; c.drawCircle(8.4f, 8.8f, 1.3f, p); c.drawCircle(14.6f, 8.8f, 1.3f, p)
            }
            "scan" -> { // text inside the corners of a screen
                for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) { path.moveTo(12f + sx * 4.6f, 12f + sy * 8.6f); path.lineTo(12f + sx * 6.4f, 12f + sy * 8.6f); path.quadTo(12f + sx * 8.6f, 12f + sy * 8.6f, 12f + sx * 8.6f, 12f + sy * 6.4f); path.lineTo(12f + sx * 8.6f, 12f + sy * 4.6f) }
                c.drawPath(path, p); c.drawLine(7.8f, 9f, 16.2f, 9f, p); c.drawLine(7.8f, 12.2f, 16.2f, 12.2f, p); c.drawLine(11.6f, 15.4f, 16.2f, 15.4f, p)
            }
            "camera" -> {
                path.moveTo(5.5f, 7.5f); path.lineTo(7.8f, 7.5f); path.lineTo(9.3f, 4.8f); path.lineTo(14.7f, 4.8f); path.lineTo(16.2f, 7.5f); path.lineTo(18.5f, 7.5f); path.quadTo(21f, 7.5f, 21f, 10f); path.lineTo(21f, 16.8f)
                path.quadTo(21f, 19.3f, 18.5f, 19.3f); path.lineTo(5.5f, 19.3f); path.quadTo(3f, 19.3f, 3f, 16.8f); path.lineTo(3f, 10f); path.quadTo(3f, 7.5f, 5.5f, 7.5f); path.close(); c.drawPath(path, p); c.drawCircle(12f, 13.2f, 3.6f, p)
            }
            "moving" -> { // a smile that jumps from side to side
                c.drawCircle(12f, 11.4f, 6.3f, p); path.moveTo(9.4f, 13f); path.quadTo(12f, 15.4f, 14.6f, 13f)
                path.moveTo(3.6f, 7f); path.quadTo(1.8f, 11.4f, 3.6f, 15.8f); path.moveTo(20.4f, 7f); path.quadTo(22.2f, 11.4f, 20.4f, 15.8f); path.moveTo(8f, 21f); path.lineTo(16f, 21f); c.drawPath(path, p)
                p.style = Paint.Style.FILL; c.drawCircle(9.9f, 10f, 1.1f, p); c.drawCircle(14.1f, 10f, 1.1f, p)
            }
            "album" -> { // a pile of pictures
                c.drawRoundRect(3.5f, 9f, 20.5f, 20.5f, 2.4f, 2.4f, p); c.drawLine(5.8f, 6f, 18.2f, 6f, p); c.drawLine(8.2f, 3.2f, 15.8f, 3.2f, p)
                path.moveTo(4.5f, 18.4f); path.lineTo(9.5f, 14f); path.lineTo(12.8f, 17f); path.lineTo(15.4f, 14.8f); path.lineTo(19.6f, 18.4f); c.drawPath(path, p)
            }
            "letters" -> { // an alef with a flourish
                path.moveTo(5.5f, 5.5f); path.lineTo(18.5f, 19.5f); path.moveTo(17.8f, 4.5f); path.cubicTo(18.6f, 9f, 16.8f, 11.2f, 13.6f, 14f); path.moveTo(9f, 9.6f); path.cubicTo(5.6f, 12f, 5.2f, 15.5f, 6.2f, 19.5f); c.drawPath(path, p)
                path.reset(); star(20.4f, 12.4f, 2.6f); star(12.4f, 4.2f, 2.2f); p.style = Paint.Style.FILL; c.drawPath(path, p)
            }
            "create" -> { // a pencil that leaves sparks
                path.moveTo(4f, 20f); path.lineTo(5f, 15.4f); path.lineTo(15.4f, 5f); path.quadTo(17.2f, 3.4f, 18.9f, 5.1f); path.quadTo(20.6f, 6.8f, 19f, 8.6f); path.lineTo(8.6f, 19f); path.close(); path.moveTo(13.4f, 7f); path.lineTo(17f, 10.6f); c.drawPath(path, p)
                path.reset(); star(6.4f, 6.4f, 3.4f); star(18.6f, 17.6f, 3f); p.style = Paint.Style.FILL; c.drawPath(path, p)
            }
            "design" -> { // a keyboard with a spark
                path.moveTo(12.5f, 7f); path.lineTo(5f, 7f); path.quadTo(2.5f, 7f, 2.5f, 9.5f); path.lineTo(2.5f, 17.5f); path.quadTo(2.5f, 20f, 5f, 20f); path.lineTo(19f, 20f); path.quadTo(21.5f, 20f, 21.5f, 17.5f); path.lineTo(21.5f, 13f); c.drawPath(path, p); c.drawLine(8f, 16.8f, 16f, 16.8f, p)
                path.reset(); star(18f, 6.4f, 4.4f); p.style = Paint.Style.FILL; c.drawPath(path, p); for (i in 0..3) c.drawCircle(6.4f + i * 3.4f, 11.8f, 1.1f, p)
            }
            "tune" -> { // three sliders
                for ((y, x) in listOf(6f to 15.5f, 12f to 8.5f, 18f to 13f)) { c.drawLine(3.5f, y, x - 2.4f, y, p); c.drawLine(x + 2.4f, y, 20.5f, y, p); c.drawCircle(x, y, 2.4f, p) }
            }
            "brush" -> {
                path.moveTo(20.5f, 3.5f); path.lineTo(10f, 12.2f); path.lineTo(12f, 14.2f); path.close()
                path.moveTo(9f, 13.6f); path.cubicTo(5.8f, 13f, 5.8f, 17f, 3.5f, 18.6f); path.cubicTo(6.6f, 21.4f, 12f, 20f, 10.6f, 15.2f); path.close(); c.drawPath(path, p)
            }
            "copy" -> {
                c.drawRoundRect(8f, 8f, 20f, 20f, 2.5f, 2.5f, p)
                path.moveTo(16f, 4.5f); path.lineTo(6.5f, 4.5f); path.quadTo(4.5f, 4.5f, 4.5f, 6.5f); path.lineTo(4.5f, 16f); c.drawPath(path, p)
            }
        }
        c.restore()
    }

    /** An emoji can be an icon too (the phone's own drawing of it). */
    private val ep = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private fun emoji(c: Canvas, s: String, cx: Float, cy: Float, size: Float, color: Int) {
        ep.color = color; ep.textSize = size * 0.92f
        c.drawText(s, cx, cy - (ep.ascent() + ep.descent()) / 2, ep)
    }

    private fun gear(deg: Double, r: Float, first: Boolean) {
        val a = Math.toRadians(deg); val x = 12 + r * Math.cos(a).toFloat(); val y = 12 + r * Math.sin(a).toFloat()
        if (first) path.moveTo(x, y) else path.lineTo(x, y)
    }

    /** An empty speech bubble. */
    private fun bubble(c: Canvas) {
        path.moveTo(5.5f, 3.5f); path.lineTo(18.5f, 3.5f); path.quadTo(21f, 3.5f, 21f, 6f); path.lineTo(21f, 14f); path.quadTo(21f, 16.5f, 18.5f, 16.5f)
        path.lineTo(11f, 16.5f); path.lineTo(7f, 20.5f); path.lineTo(7f, 16.5f); path.lineTo(5.5f, 16.5f); path.quadTo(3f, 16.5f, 3f, 14f); path.lineTo(3f, 6f); path.quadTo(3f, 3.5f, 5.5f, 3.5f)
        path.close(); c.drawPath(path, p)
    }

    private fun star(cx: Float, cy: Float, r: Float) {
        val k = r * 0.28f
        path.moveTo(cx, cy - r); path.quadTo(cx + k, cy - k, cx + r, cy); path.quadTo(cx + k, cy + k, cx, cy + r)
        path.quadTo(cx - k, cy + k, cx - r, cy); path.quadTo(cx - k, cy - k, cx, cy - r); path.close()
    }
}
