package il.elharar.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The colors the strip and the panels share, worked out once per theme. Themes only name a few colors; everything
 * here that carries text is nudged until it has a contrast of at least 4.5:1 on what is behind it.
 */
class UiColors(val t: KbTheme) {
    /** What a tile really looks like (theme keys can be translucent). */
    val tile = KeyboardView.over(t.key, KeyboardView.blend(t.bgTop, t.bgBottom, 0.5f))
    private val grounds = intArrayOf(t.bgTop or OPAQUE, t.bgBottom or OPAQUE, tile)
    /** Main text. */
    val ink = t.label
    /** Quiet text: titles, notes, captions. */
    val soft = toward(KeyboardView.blend(t.label, KeyboardView.blend(t.bgTop, t.bgBottom, 0.5f), 0.42f), t.label, 4.5, *grounds)
    /** The accent as a text / icon color on the background and on tiles. */
    val accentInk = toward(t.accent, t.label, 4.5, *grounds)
    /** The accent as a background under [onAccent]. */
    val accent = fill(t.accent, t.accentLabel)
    val accent2 = fill(t.accent2, t.accentLabel)
    val onAccent = t.accentLabel
    val pressed = if (t.light) 0x1F000000 else 0x2BFFFFFF
    /** A switch that is on: the tile takes on the accent, the text stays the text color. */
    val onTile = tinted(if (t.light) 0.20f else 0.30f)
    val onInk = toward(t.accent, t.label, 4.5, onTile)
    /** Tiles that belong to the AI group: the same tile with a breath of the accent. */
    val aiTile = tinted(if (t.light) 0.10f else 0.16f)
    val aiInk = toward(t.accent, t.label, 4.5, aiTile)
    val groupBg = KeyboardView.withAlpha(t.accent, if (t.light) 0x16 else 0x1C)
    val line = KeyboardView.withAlpha(t.label, if (t.light) 0x1C else 0x20)
    val danger = 0xFFD0342C.toInt()
    val warn = toward(if (t.light) 0xFF9A5B00.toInt() else 0xFFFFC04D.toInt(), t.label, 4.5, *grounds)

    /** The tile with up to [k] of the accent in it, as long as the label stays readable. */
    private fun tinted(k: Float): Int {
        var i = 10
        while (i > 0) { val c = KeyboardView.blend(tile, t.accent, k * i / 10f); if (contrast(t.label or OPAQUE, c) >= 4.6) return c; i-- }
        return tile
    }

    companion object {
        private const val OPAQUE = 0xFF shl 24

        fun luminance(c: Int): Double {
            fun ch(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }
            return 0.2126 * ch(c shr 16 and 0xff) + 0.7152 * ch(c shr 8 and 0xff) + 0.0722 * ch(c and 0xff)
        }
        fun contrast(a: Int, b: Int): Double { val x = luminance(a); val y = luminance(b); return (max(x, y) + 0.05) / (min(x, y) + 0.05) }

        /** The hairline around tiles and cards: the theme's own, or a stronger one where nobody would see where a tile ends. */
        fun edge(t: KbTheme): Int {
            val bg = KeyboardView.blend(t.bgTop, t.bgBottom, 0.5f); val tile = KeyboardView.over(t.key, bg)
            if (contrast(tile, bg) >= 1.2 || t.keyStroke != 0 && contrast(KeyboardView.over(t.keyStroke, tile), bg) >= 1.5) return t.keyStroke
            return KeyboardView.withAlpha(t.label, if (t.light) 0x2E else 0x4A)
        }

        /** [c] moved toward [goal] in small steps until it reads on every one of [on]. */
        private fun toward(c: Int, goal: Int, min: Double, vararg on: Int): Int {
            var i = 0
            while (i < 20) { val v = KeyboardView.blend(c, goal, i / 20f); if (on.all { contrast(v, it) >= min }) return v; i++ }
            return goal or OPAQUE
        }
        /** [c] made darker (or lighter) until [text] reads on it. */
        private fun fill(c: Int, text: Int): Int =
            toward(c, if (luminance(text) > 0.4) 0xFF000000.toInt() else 0xFFFFFFFF.toInt(), 4.5, text or OPAQUE)
    }
}

/** Fonts and small helpers shared by the hand-drawn strip and panels. */
object Draw {
    private var mediumFont: Typeface? = null
    private var boldFont: Typeface? = null
    fun weight(context: Context, w: Int): Typeface = try {
        Typeface.Builder(context.assets, "fonts/heebo.ttf").setFontVariationSettings("'wght' $w").build()
    } catch (_: Exception) { null } ?: Themes.uiFont(context)
    fun medium(context: Context): Typeface = mediumFont ?: weight(context, 500).also { mediumFont = it }
    fun bold(context: Context): Typeface = boldFont ?: weight(context, 650).also { boldFont = it }

    /** Animations run only for a view on screen, with the user's setting and the phone's animations both on. */
    fun animates(v: View, pref: Boolean) = pref && v.isAttachedToWindow && ValueAnimator.areAnimatorsEnabled()

    /** The start of [s] that fits in [avail] px, followed by "…" if cut. */
    fun fitStart(s: String, avail: Float, p: Paint): String {
        if (p.measureText(s) <= avail) return s
        var lo = 0; var hi = s.length
        while (lo < hi) { val mid = (lo + hi + 1) / 2; if (p.measureText(s.substring(0, mid) + "…") <= avail) lo = mid else hi = mid - 1 }
        if (lo in 1 until s.length && Character.isLowSurrogate(s[lo])) lo-- // never split an emoji
        return s.substring(0, lo) + "…"
    }

    /** Like [fitStart], but the letters first get smaller, down to [least] of their size. Leaves [p] at the size to draw with. */
    fun fitSmaller(s: String, avail: Float, p: Paint, least: Float = 0.8f): String {
        val w = p.measureText(s)
        if (w > avail && avail > 0) p.textSize *= max(least, avail / w * 0.99f)
        return fitStart(s, avail, p)
    }

    /** As many whole words from the start of [s] as fit; "" if not even one does. */
    fun fitWords(s: String, avail: Float, p: Paint): String {
        var t = s
        while (t.isNotEmpty() && p.measureText(t) > avail) t = t.substringBeforeLast(' ', "")
        return t
    }

    /** The end of [s] that fits in [avail] px, prefixed by "…" if cut. */
    fun fitEnd(s: String, avail: Float, p: Paint): String {
        if (p.measureText(s) <= avail) return s
        var lo = 0; var hi = s.length
        while (lo < hi) { val mid = (lo + hi) / 2; if (p.measureText("…" + s.substring(mid)) <= avail) hi = mid else lo = mid + 1 }
        if (lo in 1 until s.length && Character.isLowSurrogate(s[lo])) lo++ // never split an emoji
        return "…" + s.substring(lo)
    }

    /** Baseline that centers [p]'s text vertically on [cy]. */
    fun base(cy: Float, p: Paint) = cy - (p.ascent() + p.descent()) / 2
}

/**
 * The short entrance of a panel: its content fades in and rises a little. Only drawing is affected - touches work
 * from the first frame, and starting another panel simply starts over - so it can never hold up the user.
 */
class Entrance(private val view: View) {
    private var t0 = 0L
    fun start(on: Boolean) { t0 = if (on) SystemClock.uptimeMillis() else 0L; view.invalidate() }
    /** 0 = just appeared, 1 = in place. */
    fun progress(): Float {
        if (t0 == 0L) return 1f
        val f = (SystemClock.uptimeMillis() - t0) / MS
        if (f >= 1f || f < 0f) { t0 = 0L; return 1f }
        view.postInvalidateOnAnimation()
        return 1f - (1f - f) * (1f - f) * (1f - f)
    }
    /** Opens a layer for the content; returns the count for restoreToCount. */
    fun begin(c: Canvas, rise: Float): Int {
        val f = progress()
        val n = if (f < 1f) c.saveLayerAlpha(0f, 0f, view.width.toFloat(), view.height.toFloat(), (255 * f).toInt()) else c.save()
        if (f < 1f) c.translate(0f, rise * (1f - f))
        return n
    }
    companion object { const val MS = 130f }
}

/** The background of a panel: the lower slice of the same photo, art or gradient the keys have. */
class PanelBackground(private val view: View) {
    var photo: Bitmap? = null; set(v) { field = v; view.invalidate() }
    /** Height of the strip above the panel. */
    var offsetY = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var made: KbTheme? = null; private var madeH = 0

    fun draw(c: Canvas, t: KbTheme) {
        val w = view.width; val h = view.height
        if (w == 0 || h == 0) return
        val img = photo
        // Panels hold more text than keys do: dim the picture more.
        if (img != null) { BgImage.draw(c, img, w, h, offsetY, offsetY + h, KeyboardView.withAlpha(t.bgBottom, 0xC4)); return }
        if (made != t || madeH != h) { made = t; madeH = h; paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), t.bgTop, t.bgBottom, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        if (t.art != null) {
            ThemeArt.draw(c, t, w, h, offsetY, offsetY + h, view, fade = false)
            paint.alpha = 0xB8; c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint); paint.alpha = 255
        }
    }
}

/** Paints the shared "surface" look: a rounded fill with the theme's hairline when it has one. */
class Surface(private val dp: Float) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r2 = RectF()
    private var gTheme: UiColors? = null
    private var gShader: LinearGradient? = null
    private val gMatrix = android.graphics.Matrix()

    private var edgeOf: KbTheme? = null; private var edge = 0

    fun fill(c: Canvas, r: RectF, rad: Float, color: Int) { p.style = Paint.Style.FILL; p.color = color; c.drawRoundRect(r, rad, rad, p) }

    fun card(c: Canvas, r: RectF, rad: Float, t: KbTheme, color: Int = t.key) {
        fill(c, r, rad, color)
        if (edgeOf != t) { edgeOf = t; edge = UiColors.edge(t) }
        if (edge != 0) stroke(c, r, rad, edge, dp)
    }

    fun stroke(c: Canvas, r: RectF, rad: Float, color: Int, width: Float) {
        p.style = Paint.Style.STROKE; p.strokeWidth = width; p.color = color
        r2.set(r); r2.inset(width / 2, width / 2)
        c.drawRoundRect(r2, rad - width / 2, rad - width / 2, p); p.style = Paint.Style.FILL
    }

    /** An accent fill; themes with a second accent color get its gradient. */
    fun accent(c: Canvas, r: RectF, rad: Float, u: UiColors) {
        if (u.accent == u.accent2) { fill(c, r, rad, u.accent); return }
        if (gTheme !== u) { gTheme = u; gShader = LinearGradient(0f, 0f, 1f, 1f, u.accent, u.accent2, Shader.TileMode.CLAMP) }
        gMatrix.setScale(r.width(), r.height()); gMatrix.postTranslate(r.left, r.top); gShader?.setLocalMatrix(gMatrix)
        p.style = Paint.Style.FILL; p.color = 0xFF000000.toInt(); p.shader = gShader
        c.drawRoundRect(r, rad, rad, p); p.shader = null
    }
}
