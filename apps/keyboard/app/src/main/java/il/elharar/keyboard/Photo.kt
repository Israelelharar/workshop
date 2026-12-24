package il.elharar.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** A ready look for a photo: colors, and optionally darker corners and a veil of light over it. */
class PhotoFilter(val id: String, val label: String, val vignette: Float = 0f, val veil: IntArray? = null, private val build: ColorMatrix.() -> Unit) {
    val matrix: ColorMatrix by lazy { ColorMatrix().apply(build) }

    companion object {
        private fun ColorMatrix.sat(v: Float) = postConcat(ColorMatrix().apply { setSaturation(v) })
        /** Each color times [r], [g], [b], then plus [ar], [ag], [ab]. */
        private fun ColorMatrix.mix(r: Float, g: Float, b: Float, ar: Float = 0f, ag: Float = 0f, ab: Float = 0f) =
            postConcat(ColorMatrix(floatArrayOf(r, 0f, 0f, 0f, ar, 0f, g, 0f, 0f, ag, 0f, 0f, b, 0f, ab, 0f, 0f, 0f, 1f, 0f)))
        private fun ColorMatrix.contrast(c: Float, up: Float = 0f) = mix(c, c, c, 128 * (1 - c) + up, 128 * (1 - c) + up, 128 * (1 - c) + up)

        val ALL = listOf(
            PhotoFilter("none", "מקורי") {},
            PhotoFilter("vivid", "חי") { sat(1.38f); contrast(1.1f, 4f) },
            PhotoFilter("film", "פילם", 0.32f, intArrayOf(0x30FF8A3D, 0x00FF8A3D, 0x00000000, 0x182E5BFF)) { sat(0.86f); contrast(0.94f, 4f); mix(1.05f, 1f, 0.92f, 8f, 6f, 16f) },
            PhotoFilter("bw", "שחור־לבן") { sat(0f); contrast(1.1f, 3f) },
            PhotoFilter("noir", "דרמטי", 0.6f) { sat(0f); contrast(1.45f, -6f) },
            PhotoFilter("warm", "חמים", 0.12f) { sat(1.12f); mix(1.09f, 1.01f, 0.86f, 6f, 3f, -2f) },
            PhotoFilter("cold", "קריר") { sat(0.96f); mix(0.91f, 1f, 1.12f, -2f, 2f, 8f); contrast(1.04f) },
            PhotoFilter("sunset", "שקיעה", 0.2f, intArrayOf(0x2E8E2DE2, 0x14FF5E62, 0x4CFF9A3D)) { sat(1.2f); mix(1.08f, 0.96f, 0.92f, 6f, 0f, 4f) },
            PhotoFilter("dream", "חלום", 0f, intArrayOf(0x46FFC4E6, 0x26E5D4FF, 0x3CBFE3FF)) { sat(0.9f); contrast(0.84f, 16f); mix(1.03f, 0.99f, 1.05f) },
            PhotoFilter("night", "לילה", 0.55f, intArrayOf(0x501B2A7A, 0x20102050, 0x3A2C0F52)) { sat(0.72f); contrast(1.12f, -18f); mix(0.76f, 0.88f, 1.16f) },
            PhotoFilter("faded", "דהוי") { sat(0.7f); contrast(0.8f, 16f); mix(1.02f, 1f, 0.96f) },
            PhotoFilter("old", "של פעם", 0.4f) { sat(0f); contrast(0.95f, 2f); mix(1.09f, 0.95f, 0.74f, 10f, 4f, 0f) },
            PhotoFilter("pop", "פופ") { sat(1.75f); contrast(1.22f, 2f) },
            PhotoFilter("forest", "יער", 0.22f) { sat(0.94f); mix(0.94f, 1.06f, 0.92f, 4f, 2f, 8f); contrast(1.06f, -3f) },
        )
        fun of(id: String) = ALL.firstOrNull { it.id == id } ?: ALL[0]

        /** The filter with the three sliders (-100..100) on top of it; null = the photo as it is. */
        fun colors(f: PhotoFilter, bright: Int, contrast: Int, warmth: Int): ColorFilter? {
            if (f.id == "none" && bright == 0 && contrast == 0 && warmth == 0) return null
            val m = ColorMatrix(f.matrix)
            if (contrast != 0) m.contrast(1 + contrast / 100f * if (contrast > 0) 0.7f else 0.55f)
            if (warmth != 0) { val w = warmth / 100f; m.mix(1 + 0.16f * w, 1 + 0.02f * w, 1 - 0.2f * w, 6 * w, 0f, -6 * w) }
            if (bright != 0) { val b = bright / 100f; m.mix(1 + 0.18f * b, 1 + 0.18f * b, 1 + 0.18f * b, 46 * b, 46 * b, 46 * b) }
            return ColorMatrixColorFilter(m)
        }
    }
}

/** What can lie on a photo. Its size is in its own units; [PhotoItem.s] makes it larger or smaller. */
sealed class PhotoLook {
    abstract val w: Float
    abstract val h: Float
    abstract val desc: String
    /** Around (0, 0). */
    abstract fun draw(c: Canvas)

    /** [style]: 0 = letters with an outline, 1 = on a colored label, 2 = plain with a soft shadow. */
    class Words(val ctx: Context, val text: String, val font: String, val color: Int, val style: Int, val emoji: Boolean = false) : PhotoLook() {
        private val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 100f; if (!emoji) typeface = face(ctx, font) }
        private val l: StaticLayout = run {
            val most = text.lines().maxOf { p.measureText(it) }
            StaticLayout.Builder.obtain(text, 0, text.length, p, kotlin.math.ceil(min(most, 1100f) + 2).toInt()).setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0f, 0.95f).setIncludePad(false).build()
        }
        private val pad = if (style == 1) 34f else 14f
        override val w = l.width + 2 * pad; override val h = l.height + 2 * (if (style == 1) 18f else pad)
        override val desc get() = text
        override fun draw(c: Canvas) {
            if (style == 1) { val b = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = this@Words.color }; c.drawRoundRect(-w / 2, -h / 2, w / 2, h / 2, 34f, 34f, b) }
            c.save(); c.translate(-l.width / 2f, -l.height / 2f)
            if (!emoji && style == 0) { p.style = Paint.Style.STROKE; p.strokeWidth = 15f; p.strokeJoin = Paint.Join.ROUND; p.color = if (UiColors.luminance(color) > 0.35) 0xFF17131F.toInt() else Color.WHITE; l.draw(c); p.style = Paint.Style.FILL }
            if (style == 2) p.setShadowLayer(14f, 0f, 5f, 0xB0000000.toInt()) else p.clearShadowLayer()
            p.color = if (style == 1) Contrast.best(color) else color
            l.draw(c); c.restore()
        }
        companion object { fun face(c: Context, font: String): Typeface = if (font.isEmpty()) StickerArt.font(c)(800) else KeyFonts.typeface(c, font) }
    }

    class Art(val bmp: Bitmap, override val desc: String) : PhotoLook() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        override val w = bmp.width.toFloat(); override val h = bmp.height.toFloat()
        override fun draw(c: Canvas) = c.drawBitmap(bmp, -w / 2, -h / 2, p)
    }
}

/** Something on the photo: middle ([x], [y]) in photo points, size factor, turn in degrees. */
data class PhotoItem(val look: PhotoLook, val x: Float, val y: Float, val s: Float, val deg: Float = 0f, val id: Long = next()) {
    fun hit(px: Float, py: Float, slack: Float): Boolean {
        val a = Math.toRadians(-deg.toDouble()); val dx = px - x; val dy = py - y
        val u = (dx * Math.cos(a) - dy * Math.sin(a)).toFloat(); val v = (dx * Math.sin(a) + dy * Math.cos(a)).toFloat()
        return kotlin.math.abs(u) <= look.w * s / 2 + slack && kotlin.math.abs(v) <= look.h * s / 2 + slack
    }
    companion object { private var last = 0L; @Synchronized private fun next() = ++last
        /** An id that came back from a file is not given again. */
        @Synchronized fun seen(id: Long) { last = maxOf(last, id) } }
}

/** A finger line: [pts] = x, y, x, y… in photo points. [hide] = it blurs what is under it. */
class PhotoStroke(val pts: FloatArray, val width: Float, val color: Int, val hide: Boolean = false, val glow: Boolean = false) {
    val path: Path by lazy { Path().apply {
        if (pts.size < 2) return@apply
        moveTo(pts[0], pts[1]); if (pts.size == 2) lineTo(pts[0] + 0.1f, pts[1])
        for (i in 2 until pts.size - 1 step 2) { val mx = (pts[i - 2] + pts[i]) / 2; val my = (pts[i - 1] + pts[i + 1]) / 2; quadTo(pts[i - 2], pts[i - 1], mx, my) }
        if (pts.size >= 4) lineTo(pts[pts.size - 2], pts[pts.size - 1])
    } }
}

/**
 * Everything done to a photo so far. Never changed, only replaced: undo is going back to an earlier one.
 * [w] x [h] = the photo as it is turned now ([turn]: from the file to that); [crop] = what stays, in the same points.
 */
data class PhotoState(
    val w: Float, val h: Float, val turn: Matrix = Matrix(), val crop: RectF = RectF(0f, 0f, w, h),
    val filter: String = "none", val bright: Int = 0, val contrast: Int = 0, val warmth: Int = 0,
    val strokes: List<PhotoStroke> = emptyList(), val items: List<PhotoItem> = emptyList(),
) {
    private fun map(m: Matrix, w: Float, h: Float, deg: (Float) -> Float): PhotoState {
        val c = RectF(crop); m.mapRect(c)
        return copy(w = w, h = h, turn = Matrix(turn).apply { postConcat(m) }, crop = c,
            strokes = strokes.map { s -> val p = s.pts.clone(); m.mapPoints(p); PhotoStroke(p, s.width, s.color, s.hide, s.glow) },
            items = items.map { i -> val p = floatArrayOf(i.x, i.y); m.mapPoints(p); i.copy(x = p[0], y = p[1], deg = deg(i.deg)) })
    }
    /** A quarter turn to the right, with all that lies on the photo. */
    fun turned() = map(Matrix().apply { setRotate(90f); postTranslate(h, 0f) }, h, w) { it + 90 }
    /** Left and right change places; words stay readable. */
    fun flipped() = map(Matrix().apply { setScale(-1f, 1f); postTranslate(w, 0f) }, w, h) { -it }
    fun item(id: Long) = items.firstOrNull { it.id == id }
    fun with(i: PhotoItem) = copy(items = items.map { if (it.id == i.id) i else it })
}

/** The photo itself. Drawing is the same for the screen and for the file. */
class Photo(val base: Bitmap) {
    /** Coarse squares that take the place of what is hidden. */
    private val block = max(max(base.width, base.height) / 42, 18)
    private val coarse = coarse(base, block)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    val start get() = PhotoState(base.width.toFloat(), base.height.toFloat())
    /** Finger widths are measured on this. */
    val unit = max(base.width, base.height) / 100f
    val hideWidth = max(block * 2.4f, unit * 7)

    /** [c] is already in photo points. [bare]: only the photo, for comparing. */
    @Synchronized fun draw(c: Canvas, s: PhotoState, bare: Boolean = false, looks: Boolean = true) {
        val f = PhotoFilter.of(s.filter)
        p.reset(); p.isAntiAlias = true; p.isFilterBitmap = true; p.isDither = true
        val colors = if (bare || !looks) null else PhotoFilter.colors(f, s.bright, s.contrast, s.warmth)
        p.colorFilter = colors
        c.save(); c.concat(s.turn); c.drawBitmap(base, 0f, 0f, p); c.restore()
        if (s.strokes.any { it.hide }) {
            val sh = BitmapShader(coarse, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            sh.setLocalMatrix(Matrix().apply { setScale(block.toFloat(), block.toFloat()); postConcat(s.turn) })
            p.shader = sh; p.isFilterBitmap = false; pen()
            for (k in s.strokes) if (k.hide) { p.strokeWidth = k.width; c.drawPath(k.path, p) }
            p.shader = null; p.isFilterBitmap = true; p.style = Paint.Style.FILL
        }
        p.colorFilter = null
        if (bare) return
        if (looks) veil(c, f, s.crop)
        for (k in s.strokes) if (!k.hide) {
            pen(); p.color = k.color
            if (k.glow) { for ((a, m) in GLOW) { p.alpha = a; p.strokeWidth = k.width * m; c.drawPath(k.path, p) }; p.color = KeyboardView.blend(k.color, Color.WHITE, 0.82f); p.strokeWidth = k.width * 0.5f }
            else p.strokeWidth = k.width
            c.drawPath(k.path, p); p.style = Paint.Style.FILL
        }
        for (i in s.items) { c.save(); c.translate(i.x, i.y); c.rotate(i.deg); c.scale(i.s, i.s); i.look.draw(c); c.restore() }
    }
    private fun pen() { p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND }

    private fun veil(c: Canvas, f: PhotoFilter, r: RectF) {
        f.veil?.let { p.color = Color.BLACK; p.shader = LinearGradient(r.left, r.top, r.right, r.bottom, it, null, Shader.TileMode.CLAMP); c.drawRect(r, p); p.shader = null }
        if (f.vignette > 0) {
            p.color = Color.BLACK
            p.shader = RadialGradient(r.centerX(), r.centerY(), hypot(r.width(), r.height()) / 2, intArrayOf(0, 0, (f.vignette * 200).toInt() shl 24), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(r, p); p.shader = null
        }
    }

    /** The result, at most [side] points large. [looks] = with filter and sliders. */
    fun render(s: PhotoState, side: Int = SIDE, looks: Boolean = true): Bitmap {
        val k = min(1f, side / max(s.crop.width(), s.crop.height()))
        val b = Bitmap.createBitmap(max(1, (s.crop.width() * k).toInt()), max(1, (s.crop.height() * k).toInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.WHITE); c.scale(b.width / s.crop.width(), b.height / s.crop.height()); c.translate(-s.crop.left, -s.crop.top)
        draw(c, s, looks = looks); return b
    }

    companion object {
        const val SIDE = 2048
        private val GLOW = listOf(0x30 to 3.4f, 0x60 to 2f, 0xFF to 1f)

        /**
         * One point for each [block] x [block] square: the mean of the square and its neighbors, rounded roughly and shaken a little,
         * so that what was there can't be worked out from the result, not even letters.
         */
        fun coarse(b: Bitmap, block: Int): Bitmap {
            val w = (b.width + block - 1) / block; val h = (b.height + block - 1) / block
            val sum = Array(3) { FloatArray(w * h) }; val row = IntArray(b.width); val n = IntArray(w * h)
            for (y in 0 until b.height) { b.getPixels(row, 0, b.width, 0, y, b.width, 1); val at = y / block * w
                for (x in row.indices) { val i = at + x / block; val v = row[x]; sum[0][i] += (v shr 16 and 255).toFloat(); sum[1][i] += (v shr 8 and 255).toFloat(); sum[2][i] += (v and 255).toFloat(); n[i]++ } }
            val r = java.security.SecureRandom(); val out = IntArray(w * h)
            for (y in 0 until h) for (x in 0 until w) {
                val shake = r.nextInt(17) - 8
                val v = IntArray(3) { k -> var a = 0f; var q = 0f
                    for (dy in -1..1) for (dx in -1..1) { val i = (y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1); val f = if (dx == 0 && dy == 0) 3f else 1f; a += f * sum[k][i] / n[i]; q += f }
                    ((a / q / 12).toInt() * 12 + 6 + shake).coerceIn(0, 255) }
                out[y * w + x] = Color.rgb(v[0], v[1], v[2])
            }
            return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        }

        /** The middle of [b], [side] points large. */
        fun square(b: Bitmap, side: Int): Bitmap {
            val k = min(b.width, b.height); val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888); val x = (b.width - k) / 2; val y = (b.height - k) / 2
            Canvas(out).drawBitmap(b, android.graphics.Rect(x, y, x + k, y + k), RectF(0f, 0f, side.toFloat(), side.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG)); return out
        }

        /** Reads a picture upright and not larger than [side]. Null = it can't be read. Slow. */
        fun read(ctx: Context, uri: Uri, side: Int = SIDE): Bitmap? = try {
            fun open() = ctx.contentResolver.openInputStream(uri)
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; open()?.use { BitmapFactory.decodeStream(it, null, o) }
            var sample = 1; while (max(o.outWidth, o.outHeight) / (sample * 2) >= side) sample *= 2
            var b = open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            if (b != null) {
                val turn = try { open()?.use { android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) } ?: 1 } catch (_: Exception) { 1 }
                val k = min(1f, side.toFloat() / max(b.width, b.height)); val m = BgImage.exifMatrix(turn) ?: Matrix()
                if (k < 1f) m.preScale(k, k)
                if (!m.isIdentity) b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
            }
            b
        } catch (_: Throwable) { null }
    }
}
