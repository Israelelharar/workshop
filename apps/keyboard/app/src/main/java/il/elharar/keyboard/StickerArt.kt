package il.elharar.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Turns drawings into what is sent: a die-cut sticker, a picture, a file of the right kind and size. Slow: off the main thread. */
object StickerArt {
    private val fonts = ConcurrentHashMap<Int, Typeface>()
    /** The app's Hebrew font for the words in a drawing. */
    fun font(c: Context): (Int) -> Typeface { val app = c.applicationContext; return { w -> val k = (w / 100 * 100).coerceIn(100, 900); fonts.getOrPut(k) { Draw.weight(app, k) } } }

    const val SIDE = 512
    /** The largest file chat apps take as a sticker that doesn't move. */
    const val MAX_BYTES = 100 * 1024

    /** A model sometimes paints a background although it was told not to: a first shape that covers everything goes. */
    fun withoutBackdrop(svg: String): String {
        val start = svg.indexOf("<svg"); if (start < 0) return svg
        var from = svg.indexOf('>', start) + 1; if (from <= 0) return svg
        val head = Regex("\\s*<(defs|style|title|desc)\\b[^>]*?(/>|>.*?</\\1>)", RegexOption.DOT_MATCHES_ALL)
        while (true) { val m = head.find(svg, from) ?: break; if (m.range.first != from) break; from = m.range.last + 1 }
        val box = Regex("viewBox\\s*=\\s*[\"']([^\"']*)").find(svg, start)?.let { Svg.nums(it.groupValues[1]) }?.takeIf { it.size == 4 } ?: return svg
        val r = Regex("\\s*<rect\\b[^>]*?(/>|>\\s*</rect>)").find(svg, from)?.takeIf { it.range.first == from } ?: return svg
        fun size(k: String, of: Float): Float { val v = Regex("\\s$k\\s*=\\s*[\"']([\\d.]+)(%?)").find(r.value) ?: return 0f; val n = v.groupValues[1].toFloatOrNull() ?: 0f; return if (v.groupValues[2] == "%") n / 100 * of else n }
        return if (size("width", box[2]) >= box[2] * 0.95f && size("height", box[3]) >= box[3] * 0.95f) svg.removeRange(r.range) else svg
    }

    /** Is there something to see? */
    fun blank(b: Bitmap): Boolean {
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        var seen = 0; val first = px.firstOrNull { it ushr 24 > 60 } ?: return true; var other = 0
        for (p in px) if (p ushr 24 > 60) { seen++; if (p != first) other++ }
        return seen < px.size / 100 || other < px.size / 200
    }

    /**
     * The figure in the middle of a see-through square with a thick white edge around all of it, like a cut-out sticker.
     * The edge follows the drawing itself: small gaps are closed, holes are filled, and a faint shadow keeps it visible on white.
     */
    fun sticker(svg: Svg, font: (Int) -> Typeface): Bitmap = cutOut(svg, font, figure(svg, font, listOf(-1f)), SIDE, -1f)

    /** Where the figure is, in picture units, over all [times]. */
    private fun figure(svg: Svg, font: (Int) -> Typeface, times: List<Float>): RectF {
        // A hop may leave the picture: room for that all around.
        val b = RectF(); val h = 320f * svg.box.height() / svg.box.width(); val out = if (times[0] < 0) 0f else 0.15f * max(320f, h); val r = RectF(out, out, out + 320, out + h)
        val probe = Bitmap.createBitmap((320 + 2 * out).toInt(), max(1, (h + 2 * out).toInt()), Bitmap.Config.ARGB_8888)
        for (t in times) { probe.eraseColor(0); svg.draw(Canvas(probe), r, font = font, time = t); bounds(probe)?.let { b.union(it) } }
        if (b.isEmpty) b.set(r)
        val k = svg.box.width() / 320
        return RectF(svg.box.left + (b.left - out) * k, svg.box.top + (b.top - out) * k, svg.box.left + (b.right - out) * k, svg.box.top + (b.bottom - out) * k)
    }

    private fun cutOut(svg: Svg, font: (Int) -> Typeface, fig: RectF, side: Int, time: Float): Bitmap {
        // Twice the size first, for smooth edges.
        val work = side * 2; val q = work / 512f; val margin = (EDGE + 10f) * q
        val s = min((work - 2 * margin) / fig.width(), (work - 2 * margin) / fig.height())
        val big = Bitmap.createBitmap(work, work, Bitmap.Config.ARGB_8888)
        val at = RectF(0f, 0f, svg.box.width() * s, svg.box.height() * s)
        at.offset(work / 2f - (fig.centerX() - svg.box.left) * s, work / 2f - (fig.centerY() - svg.box.top) * s)
        svg.draw(Canvas(big), at, font = font, time = time)
        val rim = rim(big, EDGE * q, 9f * q)
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888); val oc = Canvas(out); val p = Paint(Paint.FILTER_BITMAP_FLAG)
        oc.drawBitmap(half(rim), 0f, 0f, p); oc.drawBitmap(half(big), 0f, 0f, p)
        big.recycle(); rim.recycle()
        return out
    }

    /** The loop of a sticker that moves. */
    fun frames(svg: Svg, font: (Int) -> Typeface): List<Bitmap> {
        val times = (0 until FRAMES).map { it / FRAMES.toFloat() }; val fig = figure(svg, font, times)
        return times.map { cutOut(svg, font, fig, MOVING_SIDE, it) }
    }
    const val FRAMES = 20
    const val FRAME_MS = 70
    private const val MOVING_SIDE = 320
    private const val EDGE = 13f

    /** Chat apps show GIFs without see-through parts reliably, so the figure stands on a quiet color of its own. */
    fun gif(frames: List<Bitmap>): ByteArray {
        val w = frames[0].width; val back = KeyboardView.blend(mainColor(frames[0]), 0xFFFFFFFF.toInt(), 0.78f); val b = Bitmap.createBitmap(w, w, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        return Gif.write(frames.map { f -> c.drawColor(back); c.drawBitmap(f, 0f, 0f, null); IntArray(w * w).also { b.getPixels(it, 0, w, 0, 0, w, w) } }, w, w, FRAME_MS)
    }

    /** Half the size, each point the mean of four (sharper and smoother than the canvas does it). */
    private fun half(b: Bitmap): Bitmap = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)

    /** The white shape behind the figure, with its soft shadow. */
    private fun rim(b: Bitmap, edge: Float, close: Float): Bitmap {
        val w = b.width; val h = b.height; val n = w * h
        val px = IntArray(n); b.getPixels(px, 0, w, 0, 0, w, h)
        val d = FloatArray(n) { if (px[it] ushr 24 > 70) 0f else FAR }
        distances(d, w, h)
        // Wider than needed, then back in: narrow bays between parts fill up and the edge runs smoothly.
        val r1 = (edge + close) * (edge + close)
        for (i in 0 until n) d[i] = if (d[i] > r1) 0f else FAR
        fillHoles(d, w, h)
        distances(d, w, h) // from here: how deep inside the wide shape
        // The shadow: distance outside the final shape is close - depth.
        val drop = (2.5f * w / SIDE).toInt(); val soft = 5f * w / SIDE
        for (i in 0 until n) {
            val a = (sqrt(d[i]) - close + 0.5f).coerceIn(0f, 1f)
            var sh = 0f
            if (a < 1f) { val j = i - drop * w; if (j >= 0) { val out = close - sqrt(d[j]); sh = if (out <= 0) 0.24f else 0.24f * (1 - out / soft).coerceAtLeast(0f) } }
            val t = a + sh * (1 - a)
            px[i] = if (t <= 0f) 0 else { val v = (255 * a / t + 30 * (1 - a / t)).toInt().coerceIn(0, 255); ((t * 255).toInt() shl 24) or (v shl 16) or (v shl 8) or v }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private const val FAR = 1e12f

    /** 0 = outside. What the outside can't reach from the border is a hole: made inside. */
    private fun fillHoles(d: FloatArray, w: Int, h: Int) {
        val seen = BooleanArray(w * h); val todo = IntArray(w * h); var top = 0
        fun add(i: Int) { if (d[i] == 0f && !seen[i]) { seen[i] = true; todo[top++] = i } }
        for (x in 0 until w) { add(x); add((h - 1) * w + x) }
        for (y in 0 until h) { add(y * w); add(y * w + w - 1) }
        while (top > 0) { val i = todo[--top]; val x = i % w; if (x > 0) add(i - 1); if (x < w - 1) add(i + 1); if (i >= w) add(i - w); if (i < (h - 1) * w) add(i + w) }
        for (i in d.indices) if (d[i] == 0f && !seen[i]) d[i] = FAR
    }

    /** Squared distance of every point to the nearest 0 (exact, two passes of parabolas; Felzenszwalb and Huttenlocher). */
    private fun distances(d: FloatArray, w: Int, h: Int) {
        val n = max(w, h); val f = FloatArray(n); val v = IntArray(n); val z = FloatArray(n + 1)
        fun line(from: Int, step: Int, len: Int) {
            var any = false
            for (i in 0 until len) { f[i] = d[from + i * step]; if (f[i] < FAR) any = true }
            if (!any) return
            var k = 0; v[0] = 0; z[0] = -FAR; z[1] = FAR
            for (i in 1 until len) {
                if (f[i] >= FAR) continue
                if (f[v[0]] >= FAR && k == 0) { v[0] = i; continue }
                var s: Float
                while (true) { val p = v[k]; s = ((f[i] + i.toFloat() * i) - (f[p] + p.toFloat() * p)) / (2f * (i - p)); if (s <= z[k] && k > 0) k-- else break }
                k++; v[k] = i; z[k] = s; z[k + 1] = FAR
            }
            k = 0
            for (i in 0 until len) { while (z[k + 1] < i) k++; val p = v[k]; d[from + i * step] = (i - p).toFloat() * (i - p) + f[p] }
        }
        for (x in 0 until w) line(x, w, h)
        for (y in 0 until h) line(y * w, 1, w)
    }

    /** Where the drawing is, or null if there is nothing. */
    fun bounds(b: Bitmap, min: Int = 60): RectF? {
        val w = b.width; val h = b.height; val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        var l = w; var t = h; var r = -1; var o = -1
        for (y in 0 until h) for (x in 0 until w) if (px[y * w + x] ushr 24 > min) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > o) o = y }
        return if (r < 0) null else RectF(l.toFloat(), t.toFloat(), r + 1f, o + 1f)
    }

    /** As good as fits in [max] bytes. */
    @Suppress("DEPRECATION")
    fun webp(b: Bitmap, max: Int = MAX_BYTES): ByteArray {
        val f = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        var last = ByteArray(0)
        for (q in intArrayOf(92, 84, 74, 62, 48, 34, 20, 8)) { val o = ByteArrayOutputStream(); b.compress(f, q, o); last = o.toByteArray(); if (last.size <= max) break }
        return last
    }

    /** For apps that take no see-through pictures: the sticker on a soft background in its own colors. */
    fun onCard(b: Bitmap, side: Int = 640): Bitmap {
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888); val c = Canvas(out)
        val base = mainColor(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        p.shader = LinearGradient(0f, 0f, side * 0.3f, side.toFloat(), KeyboardView.blend(base, 0xFFFFFFFF.toInt(), 0.86f), KeyboardView.blend(base, 0xFFFFFFFF.toInt(), 0.62f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, side.toFloat(), side.toFloat(), p); p.shader = null
        val m = side * 0.06f; c.drawBitmap(b, null, RectF(m, m, side - m, side - m), p)
        return out
    }

    /** The strongest color of the drawing. */
    fun mainColor(b: Bitmap): Int {
        val s = Bitmap.createScaledBitmap(b, 48, 48, true); val sum = Array(12) { FloatArray(4) }; val hsv = FloatArray(3)
        for (y in 0 until 48) for (x in 0 until 48) {
            val p = s.getPixel(x, y); if (p ushr 24 < 200) continue
            android.graphics.Color.colorToHSV(p, hsv); val k = hsv[1] * hsv[2]; if (k < 0.15f) continue
            val bin = sum[(hsv[0] / 30).toInt().coerceIn(0, 11)]; bin[0] += k; bin[1] += k * (p shr 16 and 255); bin[2] += k * (p shr 8 and 255); bin[3] += k * (p and 255)
        }
        val t = sum.maxByOrNull { it[0] }!!; if (t[0] == 0f) return 0xFF8AA4D6.toInt()
        return android.graphics.Color.rgb((t[1] / t[0]).toInt(), (t[2] / t[0]).toInt(), (t[3] / t[0]).toInt())
    }

    /** The drawing in an answer of the AI; null = there is none. */
    fun fromAnswer(text: String, cut: Boolean): String? {
        val i = text.indexOf("<svg"); if (i < 0) return null
        val s = text.substring(i).let { val e = it.lastIndexOf("</svg>"); if (e > 0) it.substring(0, e + 6) else it }
        return if (cut) withoutBackdrop(s) else s
    }

    /** How a drawing of [kind] goes out: finished, at the size it is sent. */
    fun finished(c: Context, kind: DrawKind, svg: Svg): Bitmap = when (kind) {
        DrawKind.STICKER, DrawKind.MOVING -> sticker(svg, font(c))
        DrawKind.CARD -> svg.bitmap(1080, 1350, cover = true, font = font(c))
        else -> svg.bitmap(1024, 1024, cover = true, font = font(c))
    }

    /** No types at all: it goes through the share screen, which takes everything. */
    fun takesGif(types: List<String>) = types.isEmpty() || types.any { android.content.ClipDescription.compareMimeTypes("image/gif", it) }

    /** The file and its kind for a field that takes [types], best first. */
    fun file(c: Context, kind: DrawKind, art: Bitmap, types: List<String>, frames: List<Bitmap>? = null): Pair<java.io.File, String> {
        fun has(m: String) = types.any { it.equals(m, true) }
        fun takes(m: String) = types.any { android.content.ClipDescription.compareMimeTypes(m, it) }
        val dir = java.io.File(c.cacheDir, "images").apply { mkdirs() }; val name = "draw_${System.currentTimeMillis()}"
        fun put(ext: String, bytes: ByteArray) = java.io.File(dir, "$name.$ext").apply { writeBytes(bytes) }
        fun pack(b: Bitmap, f: Bitmap.CompressFormat, q: Int) = ByteArrayOutputStream().also { b.compress(f, q, it) }.toByteArray()
        if (!frames.isNullOrEmpty() && takesGif(types)) return put("gif", gif(frames)) to "image/gif"
        if (kind.cut) {
            // Only a field that names them: "image/*" says little about see-through pictures.
            val m = if (has(WA_STICKER)) WA_STICKER else if (has("image/webp")) "image/webp" else null
            if (m != null) return put("webp", webp(art)) to m
            return put("png", pack(onCard(art), Bitmap.CompressFormat.PNG, 100)) to "image/png"
        }
        val jpg = takes("image/jpeg") || !takes("image/png")
        return if (jpg) put("jpg", pack(art, Bitmap.CompressFormat.JPEG, 93)) to "image/jpeg" else put("png", pack(art, Bitmap.CompressFormat.PNG, 100)) to "image/png"
    }

    /** What a well-known chat app calls the stickers it takes from keyboards. */
    const val WA_STICKER = "image/webp.wasticker"
}
