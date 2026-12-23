package il.elharar.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import kotlin.math.min

/** A round icon button for the one-handed side strip (a real View, so TalkBack reads and presses it). */
class RailButton(context: Context, private val icon: String, desc: String, onClick: () -> Unit) : View(context) {
    var theme: KbTheme = Themes.ALL[0]
        set(v) { field = v; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dp = resources.displayMetrics.density

    init { contentDescription = desc; isClickable = true; isFocusable = true; setOnClickListener { onClick() } }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val s = (56 * dp).toInt()
        setMeasuredDimension(resolveSize(s, widthMeasureSpec), resolveSize(s, heightMeasureSpec))
    }

    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }

    override fun onDraw(c: Canvas) {
        val r = min(width, height) / 2f - 6 * dp
        if (r <= 0) return
        paint.color = KeyboardView.withAlpha(0xFF000000.toInt(), if (theme.light) 26 else 70)
        c.drawCircle(width / 2f, height / 2f + 1.4f * dp, r, paint)
        paint.color = if (isPressed) theme.accent else KeyboardView.solidKey(theme)
        c.drawCircle(width / 2f, height / 2f, r, paint)
        Icons.draw(c, icon, width / 2f, height / 2f, r * 1.05f, if (isPressed) theme.accentLabel else theme.label)
    }
}

/** The empty side in one-handed mode: move the keyboard to the other side, or back to full width. */
class OneHandRail(context: Context, onSwap: () -> Unit, onExpand: () -> Unit) : LinearLayout(context) {
    val swap = RailButton(context, "swap", "העבר את המקלדת לצד השני", onSwap)
    val expand = RailButton(context, "expand", "מקלדת ברוחב מלא", onExpand)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setWillNotDraw(false)
        addView(swap, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(expand, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = (14 * resources.displayMetrics.density).toInt() })
    }

    var theme: KbTheme = Themes.ALL[0]
        set(v) { field = v; swap.theme = v; expand.theme = v; invalidate() }

    /** The user's animations setting (the art fades in). */
    var animations = true
    private val paint = Paint(Paint.DITHER_FLAG)

    /** The keyboard's own background goes on beside it, art included (mirrored at the seam, so it joins exactly). */
    override fun onDraw(c: Canvas) {
        val w = width; val h = height
        if (w <= 0 || h <= 0) return
        paint.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), theme.bgTop, theme.bgBottom, android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        val keys = ((parent as? View)?.width ?: 0) - w
        if (theme.art == null || photo || keys < w) return
        // Fades out away from the seam, so a mirrored moon or sun does not look like a second one.
        val seam = if (left == 0) w.toFloat() else 0f
        c.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), null)
        c.save(); c.translate(if (left == 0) w.toFloat() else keys.toFloat(), 0f); c.scale(-1f, 1f)
        val st = ThemeArt.draw(c, theme, keys, h, 0, h, this, fade = animations && android.animation.ValueAnimator.areAnimatorsEnabled())
        if (st == ThemeArt.State.FADING) postInvalidateOnAnimation()
        c.restore()
        fade.shader = android.graphics.LinearGradient(seam, 0f, w - seam, 0f, intArrayOf(0xFF000000.toInt(), 0x70000000, 0x28000000), floatArrayOf(0f, 0.4f, 1f), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fade)
        c.restore()
    }

    private val fade = Paint().apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN) }

    /** The user's photo covers the keyboard: no art here either. */
    var photo = false
        set(v) { field = v; invalidate() }

    companion object {
        /** The narrowed keyboard's share of the screen width. */
        const val WIDTH = 0.82f
    }
}
