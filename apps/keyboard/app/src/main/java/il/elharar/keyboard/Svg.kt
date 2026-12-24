package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Draws SVG pictures (the language in which a text model can paint) straight on an Android canvas. Only a drawing: no scripts,
 * links, outside files or animation; what it doesn't know is skipped, so a slightly wrong picture is still a picture.
 * Knows shapes, paths, text, groups, "use", gradients, clip paths, classes, transforms, strokes and opacity.
 */
class Svg private constructor(private val root: Node, private val ids: Map<String, Node>, private val css: Map<String, Map<String, String>>) {
    internal class Node(val tag: String, val at: HashMap<String, String>) { val kids = ArrayList<Node>(); val text = StringBuilder() }

    val box: RectF = run {
        val v = nums(root.at["viewBox"] ?: "")
        if (v.size == 4 && v[2] > 0 && v[3] > 0) RectF(v[0], v[1], v[0] + v[2], v[1] + v[3])
        else RectF(0f, 0f, len(root.at["width"], 512f).takeIf { it > 0 } ?: 512f, len(root.at["height"], 512f).takeIf { it > 0 } ?: 512f)
    }

    /** Inherited paint settings. */
    private class Style(
        var fill: String = "black", var stroke: String = "none", var width: Float = 1f, var fillA: Float = 1f, var strokeA: Float = 1f,
        var cap: String = "butt", var join: String = "miter", var dash: String = "none", var evenOdd: Boolean = false, var color: String = "black",
        var size: Float = 16f, var weight: Int = 400, var anchor: String = "start", var baseline: String = "", var visible: Boolean = true,
    ) {
        fun copy() = Style(fill, stroke, width, fillA, strokeA, cap, join, dash, evenOdd, color, size, weight, anchor, baseline, visible)
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private var steps = 0; private var looked = 0
    private var time = -1f
    /** Whether parts are marked to move. */
    val moves by lazy { marked(root, 0) }
    private fun marked(n: Node, d: Int): Boolean = d < MAX_DEPTH && (n.at["data-move"] != null || n.kids.any { marked(it, d + 1) })
    private var font: (Int) -> Typeface = { if (it >= 600) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }

    /** Draws the picture inside [r]. [cover]: fill all of it and cut the rest, instead of leaving margins. [font] by weight, 100..900.
     * [time] 0..1: a moment in the loop of parts marked data-move; -1 = nothing moves. */
    fun draw(c: Canvas, r: RectF, cover: Boolean = false, font: ((Int) -> Typeface)? = null, time: Float = -1f): Unit = synchronized(this) {
        this.time = time
        if (font != null) this.font = font
        steps = 0
        val sx = r.width() / box.width(); val sy = r.height() / box.height()
        val s = if (cover) max(sx, sy) else min(sx, sy)
        c.save()
        // What hops may leave the picture a little.
        if (time < 0) c.clipRect(r) else { val o = 0.15f * max(r.width(), r.height()); c.clipRect(r.left - o, r.top - o, r.right + o, r.bottom + o) }
        c.translate(r.centerX(), r.centerY()); c.scale(s, s); c.translate(-box.centerX(), -box.centerY())
        val st = Style().also { apply(it, root) }
        for (k in root.kids) node(c, k, st, 0)
        c.restore()
    }

    fun bitmap(w: Int, h: Int = (w * box.height() / box.width()).toInt().coerceIn(1, w * 4), cover: Boolean = false, font: ((Int) -> Typeface)? = null): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { draw(Canvas(it), RectF(0f, 0f, w.toFloat(), h.toFloat()), cover, font) }

    /** All the words in the picture. */
    fun words(): String { val sb = StringBuilder(); fun walk(n: Node, d: Int) { if (d > MAX_DEPTH) return; sb.append(n.text).append(' '); n.kids.forEach { if (it.tag != "style") walk(it, d + 1) } }; root.kids.forEach { walk(it, 0) }; return sb.toString() }

    /** The picture taken apart: every top part (usually a group) as a picture of its own, bottom first. More than [max]: the rest stays together. */
    fun parts(max: Int): List<Svg> {
        val seen = root.kids.filter { it.tag !in NOT_DRAWN }
        val sets = if (seen.size <= max) seen.map { listOf(it) } else seen.take(max - 1).map { listOf(it) } + listOf(seen.drop(max - 1))
        return sets.map { s -> Svg(Node("svg", root.at).apply { kids += s }, ids, css) }
    }

    /** The settings of [n]: attributes, then its classes, then its own "style". */
    private fun props(n: Node): Map<String, String> {
        val style = n.at["style"]; val cls = n.at["class"]
        if (style == null && cls == null && css.isEmpty()) return n.at
        val m = HashMap(n.at)
        css[n.tag]?.let { m.putAll(it) }
        cls?.split(' ', '\n', '\t')?.forEach { k -> css[".$k"]?.let { m.putAll(it) } }
        n.at["id"]?.let { id -> css["#$id"]?.let { m.putAll(it) } }
        style?.let { m.putAll(declarations(it)) }
        return m
    }

    private fun apply(s: Style, n: Node, p: Map<String, String> = props(n)) {
        p["color"]?.let { if (it != "inherit") s.color = it }
        p["fill"]?.let { if (it != "inherit") s.fill = it }
        p["stroke"]?.let { if (it != "inherit") s.stroke = it }
        p["stroke-width"]?.let { s.width = len(it, s.width, max(box.width(), box.height())) }
        p["fill-opacity"]?.let { s.fillA = ratio(it, 1f) }
        p["stroke-opacity"]?.let { s.strokeA = ratio(it, 1f) }
        p["stroke-linecap"]?.let { s.cap = it }
        p["stroke-linejoin"]?.let { s.join = it }
        p["stroke-dasharray"]?.let { s.dash = it }
        p["fill-rule"]?.let { s.evenOdd = it == "evenodd" }
        p["font-size"]?.let { s.size = len(it, s.size, s.size) }
        p["font-weight"]?.let { s.weight = when (it) { "bold", "bolder" -> 700; "normal" -> 400; "lighter" -> 300; else -> it.toIntOrNull()?.coerceIn(100, 900) ?: s.weight } }
        p["text-anchor"]?.let { s.anchor = it }
        (p["dominant-baseline"] ?: p["alignment-baseline"])?.let { s.baseline = it }
        p["visibility"]?.let { s.visible = it != "hidden" && it != "collapse" }
    }

    private fun node(c: Canvas, n: Node, parent: Style, depth: Int) {
        if (depth > MAX_DEPTH || ++steps > MAX_STEPS) return
        if (n.tag in NOT_DRAWN) return
        val p = props(n)
        if (p["display"] == "none") return
        val s = parent.copy(); apply(s, n, p)
        val alpha = ratio(p["opacity"], 1f)
        if (alpha <= 0f) return
        c.save()
        p["transform"]?.let { c.concat(matrix(it)) }
        if (time >= 0) n.at["data-move"]?.let { move(c, n, it) }
        clip(c, p["clip-path"], n)
        // A group is made see-through as one picture, not each part on its own.
        val layer = alpha < 1f && (n.kids.isNotEmpty() || n.tag == "use")
        if (layer) c.saveLayerAlpha(null, (alpha * 255).toInt())
        val own = if (layer) 1f else alpha
        when (n.tag) {
            "g", "a", "svg", "switch", "symbol" -> {
                if (n.tag == "svg") c.translate(len(n.at["x"], 0f), len(n.at["y"], 0f))
                for (k in n.kids) node(c, k, s, depth + 1)
            }
            "use" -> {
                val id = (n.at["href"] ?: n.at["xlink:href"])?.trim()?.removePrefix("#")
                val t = ids[id]
                if (t != null && t !== n) {
                    c.translate(len(n.at["x"], 0f, box.width()), len(n.at["y"], 0f, box.height()))
                    if (t.tag == "symbol") {
                        val v = nums(t.at["viewBox"] ?: ""); val w = len(n.at["width"], 0f, box.width()); val h = len(n.at["height"], 0f, box.height())
                        if (v.size == 4 && v[2] > 0 && v[3] > 0 && w > 0 && h > 0) { val k = min(w / v[2], h / v[3]); c.scale(k, k); c.translate(-v[0], -v[1]) }
                    }
                    node(c, t, s, depth + 1)
                }
            }
            "text" -> if (s.visible) text(c, n, s, own)
            else -> if (s.visible) shape(n)?.let { paintPath(c, it, s, own, line = n.tag == "line") }
        }
        if (layer) c.restore()
        c.restore()
    }

    /** A marked part at this [time] of the loop: it always comes back to where it began. */
    private fun move(c: Canvas, n: Node, kind: String) {
        val b = RectF(); looked = 0; extent(n, Matrix(), b, 0); if (b.isEmpty) return
        val at = nums(n.at["data-pivot"] ?: ""); val low = kind == "bounce" || kind == "sway" || kind == "wave"
        val x = at.getOrNull(0) ?: b.centerX(); val y = at.getOrNull(1) ?: if (low) b.bottom else b.centerY()
        val a = 2 * PI * time; val s = sin(a).toFloat(); val size = max(box.width(), box.height())
        when (kind) {
            "wave" -> c.rotate(sin(2 * a).toFloat() * 13, x, y)
            "sway" -> c.rotate(s * 5, x, y)
            "spin" -> c.rotate(360 * time, x, y)
            "pulse" -> { val k = 1 + 0.09f * sin(2 * a).toFloat(); c.scale(k, k, x, y) }
            "float" -> c.translate(0f, s * size * 0.018f)
            "bounce" -> { val up = abs(sin(a)).toFloat(); c.translate(0f, -up * size * 0.045f); val k = 1 - 0.05f * (1 - up) * (1 - up); c.scale(2 - k, k, x, y) }
            "blink" -> { val d = min(abs(time - 0.3f), abs(time - 0.8f)); c.scale(1f, if (d < 0.03f) 0.1f else if (d < 0.07f) 0.55f else 1f, x, y) }
        }
    }

    private fun extent(n: Node, m: Matrix, out: RectF, depth: Int) {
        if (depth > MAX_DEPTH || ++looked > MAX_LOOKED || n.tag in NOT_DRAWN) return
        shape(n)?.let { val b = RectF(); it.transform(m); it.computeBounds(b, true); out.union(b) }
        fun inner(k: Node, d: Int, x: Float = 0f, y: Float = 0f) = extent(k, Matrix(m).apply { preTranslate(x, y); k.at["transform"]?.let { preConcat(matrix(it)) } }, out, d)
        if (n.tag == "use") ids[(n.at["href"] ?: n.at["xlink:href"])?.trim()?.removePrefix("#")]?.let { if (it !== n) inner(it, depth + 8, len(n.at["x"], 0f), len(n.at["y"], 0f)) }
        for (k in n.kids) inner(k, depth + 1)
    }

    private fun clip(c: Canvas, ref: String?, user: Node) {
        val t = ids[urlId(ref ?: return) ?: return] ?: return
        if (t.tag != "clipPath") return
        val all = Path()
        for (k in t.kids) {
            val q = (if (k.tag == "use") ids[(k.at["href"] ?: k.at["xlink:href"])?.removePrefix("#")]?.let { shape(it) } else shape(k)) ?: continue
            k.at["transform"]?.let { q.transform(matrix(it)) }
            all.addPath(q)
        }
        if (t.at["clipPathUnits"] == "objectBoundingBox") { val b = RectF(); (shape(user) ?: return).computeBounds(b, true); all.transform(Matrix().apply { setScale(b.width(), b.height()); postTranslate(b.left, b.top) }) }
        t.at["transform"]?.let { all.transform(matrix(it)) }
        c.clipPath(all)
    }

    private fun shape(n: Node): Path? {
        val a = n.at; val w = box.width(); val h = box.height()
        fun x(k: String, d: Float = 0f) = len(a[k], d, w)
        fun y(k: String, d: Float = 0f) = len(a[k], d, h)
        val p = Path()
        when (n.tag) {
            "path" -> return try { path(a["d"] ?: return null) } catch (_: Exception) { null }
            "rect" -> {
                val rw = x("width"); val rh = y("height"); if (rw <= 0 || rh <= 0) return null
                val rx = x("rx", y("ry")).coerceIn(0f, rw / 2); val ry = y("ry", x("rx")).coerceIn(0f, rh / 2)
                p.addRoundRect(RectF(x("x"), y("y"), x("x") + rw, y("y") + rh), rx, ry, Path.Direction.CW)
            }
            "circle" -> { val r = len(a["r"], 0f, min(w, h)); if (r <= 0) return null; p.addCircle(x("cx"), y("cy"), r, Path.Direction.CW) }
            "ellipse" -> { val rx = x("rx"); val ry = y("ry"); if (rx <= 0 || ry <= 0) return null
                p.addOval(RectF(x("cx") - rx, y("cy") - ry, x("cx") + rx, y("cy") + ry), Path.Direction.CW) }
            "line" -> { p.moveTo(x("x1"), y("y1")); p.lineTo(x("x2"), y("y2")) }
            "polyline", "polygon" -> {
                val v = nums(a["points"] ?: ""); if (v.size < 4) return null
                p.moveTo(v[0], v[1]); for (i in 2 until v.size - 1 step 2) p.lineTo(v[i], v[i + 1])
                if (n.tag == "polygon") p.close()
            }
            else -> return null
        }
        return p
    }

    private fun paintPath(c: Canvas, q: Path, s: Style, alpha: Float, line: Boolean = false) {
        q.fillType = if (s.evenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
        if (!line && brush(s.fill, s, s.fillA * alpha, q)) { paint.style = Paint.Style.FILL; c.drawPath(q, paint) }
        if (s.width > 0 && brush(s.stroke, s, s.strokeA * alpha, q)) { pen(s); c.drawPath(q, paint) }
        paint.pathEffect = null; paint.shader = null
    }

    private fun pen(s: Style) {
        paint.style = Paint.Style.STROKE; paint.strokeWidth = s.width
        paint.strokeCap = when (s.cap) { "round" -> Paint.Cap.ROUND; "square" -> Paint.Cap.SQUARE; else -> Paint.Cap.BUTT }
        paint.strokeJoin = when (s.join) { "round" -> Paint.Join.ROUND; "bevel" -> Paint.Join.BEVEL; else -> Paint.Join.MITER }
        val d = if (s.dash == "none") emptyList() else nums(s.dash).filter { it >= 0 }
        paint.pathEffect = if (d.isEmpty() || d.sum() <= 0f) null else DashPathEffect((if (d.size % 2 == 0) d else d + d).toFloatArray(), 0f)
    }

    /** Sets color or gradient on the paint; false = nothing to draw. [q] = the shape, for gradients that are measured on it. */
    private fun brush(v: String, s: Style, alpha: Float, q: Path?, bounds: RectF? = null): Boolean {
        paint.shader = null
        val id = urlId(v)
        if (id != null) {
            val g = ids[id]
            if (g != null && (g.tag == "linearGradient" || g.tag == "radialGradient")) {
                val b = bounds ?: RectF().also { q?.computeBounds(it, true) }
                val sh = gradient(g, b, s)
                if (sh != null) { paint.color = Color.BLACK; paint.alpha = (alpha * 255).toInt().coerceIn(0, 255); paint.shader = sh; return alpha > 0 }
            }
            // url(#missing) #fallback
            val rest = v.substringAfter(')', "").trim(); val col = color(rest.ifEmpty { return false }, s.color) ?: return false
            paint.color = col; return true
        }
        val col = color(v, s.color) ?: return false
        paint.color = col; paint.alpha = ((col ushr 24) * alpha).toInt().coerceIn(0, 255)
        return paint.alpha > 0
    }

    private fun gradient(g: Node, b: RectF, s: Style): Shader? {
        // Settings and colors may come from another gradient.
        val chain = ArrayList<Node>(); var n: Node? = g
        while (n != null && chain.size < 5 && n !in chain) { chain += n; n = ids[(n.at["href"] ?: n.at["xlink:href"])?.trim()?.removePrefix("#")] }
        fun at(k: String) = chain.firstNotNullOfOrNull { it.at[k] }
        val stops = chain.firstOrNull { it.kids.any { k -> k.tag == "stop" } }?.kids?.filter { it.tag == "stop" } ?: return null
        val cols = IntArray(max(2, stops.size)); val pos = FloatArray(cols.size); var last = 0f
        stops.forEachIndexed { i, st ->
            val p = props(st)
            val col = color(p["stop-color"] ?: "black", s.color) ?: 0
            cols[i] = Tint.alpha(col, ((col ushr 24) * ratio(p["stop-opacity"], 1f)).toInt().coerceIn(0, 255))
            last = max(last, ratio(p["offset"], if (stops.size > 1) i / (stops.size - 1f) else 0f).coerceIn(0f, 1f)); pos[i] = last
        }
        if (stops.size == 1) { cols[1] = cols[0]; pos[1] = 1f }
        val user = at("gradientUnits") == "userSpaceOnUse"
        val w = if (user) box.width() else 1f; val h = if (user) box.height() else 1f
        fun v(k: String, d: String, of: Float) = len(at(k) ?: d, 0f, of)
        val mode = when (at("spreadMethod")) { "reflect" -> Shader.TileMode.MIRROR; "repeat" -> Shader.TileMode.REPEAT; else -> Shader.TileMode.CLAMP }
        val sh: Shader = if (g.tag == "linearGradient") {
            val x1 = v("x1", "0", w); val y1 = v("y1", "0", h); val x2 = v("x2", "100%", w); val y2 = v("y2", "0", h)
            LinearGradient(x1, y1, if (x1 == x2 && y1 == y2) x2 + 1e-4f else x2, y2, cols, pos, mode)
        } else RadialGradient(v("cx", "50%", w), v("cy", "50%", h), v("r", "50%", if (user) min(w, h) else 1f).coerceAtLeast(1e-4f), cols, pos, mode)
        val m = Matrix()
        at("gradientTransform")?.let { m.set(matrix(it)) }
        if (!user) { m.postScale(max(b.width(), 1e-3f), max(b.height(), 1e-3f)); m.postTranslate(b.left, b.top) }
        sh.setLocalMatrix(m)
        return sh
    }

    private fun text(c: Canvas, n: Node, s: Style, alpha: Float) {
        class Run(val t: String, val s: Style, val x: Float?, val y: Float?, val dx: Float, val dy: Float)
        val runs = ArrayList<Run>()
        fun first(v: String?, of: Float): Float? = v?.trim()?.split(' ', ',')?.firstOrNull()?.takeIf { it.isNotEmpty() }?.let { len(it, 0f, of) }
        fun walk(k: Node, st: Style, top: Boolean) {
            val own = clean(k.text.toString())
            var x = first(k.at["x"], box.width()); var y = first(k.at["y"], box.height()); val dx = first(k.at["dx"], st.size) ?: 0f; val dy = first(k.at["dy"], st.size) ?: 0f
            if (top) { x = x ?: 0f; y = y ?: 0f }
            if (own.isNotEmpty() || top) runs += Run(own, st, x, y, dx, dy)
            for (t in k.kids) if (t.tag == "tspan" && runs.size < 60) walk(t, st.copy().also { apply(it, t) }, false)
        }
        walk(n, s, true)
        var cx = 0f; var cy = 0f
        // A line = from one given place to the next; it is anchored as a whole.
        var i = 0
        while (i < runs.size) {
            var j = i + 1
            while (j < runs.size && runs[j].x == null) j++
            fun set(r: Run) { paint.textSize = r.s.size.coerceIn(0.5f, 2000f); paint.typeface = font(r.s.weight) }
            var total = 0f
            for (k in i until j) { set(runs[k]); total += paint.measureText(runs[k].t) }
            runs[i].x?.let { cx = it }
            // Words wider than the picture are made smaller: a model can't measure letters.
            val fit = if (total > box.width() * 0.86f) box.width() * 0.86f / total else 1f
            if (fit < 1f) { c.save(); c.translate(cx * (1 - fit), (runs[i].y ?: cy) * (1 - fit)); c.scale(fit, fit) }
            cx -= when (s.anchor) { "middle" -> total / 2; "end" -> total; else -> 0f }
            for (k in i until j) {
                val r = runs[k]; set(r)
                r.y?.let { cy = it }; cx += r.dx; cy += r.dy
                val fm = paint.fontMetrics
                val by = cy + when (r.s.baseline) { "middle", "central" -> -(fm.ascent + fm.descent) / 2; "hanging", "text-before-edge" -> -fm.ascent * 0.8f; else -> 0f }
                val w = paint.measureText(r.t)
                val b = RectF(cx, by + fm.ascent, cx + w, by + fm.descent)
                if (r.t.isNotEmpty()) {
                    if (r.s.width > 0 && brush(r.s.stroke, r.s, r.s.strokeA * alpha, null, b)) { pen(r.s); paint.strokeJoin = Paint.Join.ROUND; c.drawText(r.t, cx, by, paint); paint.pathEffect = null }
                    if (brush(r.s.fill, r.s, r.s.fillA * alpha, null, b)) { paint.style = Paint.Style.FILL; c.drawText(r.t, cx, by, paint) }
                    paint.shader = null
                }
                cx += w
            }
            if (fit < 1f) c.restore()
            i = j
        }
    }

    companion object {
        private const val MAX_DEPTH = 32
        private const val MAX_STEPS = 8000
        /** Parts measured for one move: "use" inside "use" could go on for ever. */
        private const val MAX_LOOKED = 1000
        private const val MAX_CHARS = 400_000
        private val NOT_DRAWN = setOf("defs", "clipPath", "mask", "filter", "linearGradient", "radialGradient", "pattern", "style", "script", "title", "desc", "metadata", "marker", "stop", "foreignObject", "image")

        /** Finds the picture in a model's answer (which may have words or ``` around it); null if there is none that can be drawn. */
        fun parse(answer: String): Svg? {
            val from = answer.indexOf("<svg"); if (from < 0) return null
            val to = answer.lastIndexOf("</svg>")
            // An answer that was cut in the middle still shows what it has.
            val src = (if (to > from) answer.substring(from, to + 6) else answer.substring(from)).take(MAX_CHARS)
            return try { read(src) } catch (_: Exception) { null }
        }

        private fun read(src: String): Svg? {
            val x: XmlPullParser = android.util.Xml.newPullParser()
            try { x.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true) } catch (_: Exception) { }
            x.setInput(StringReader(src))
            val open = ArrayList<Node>(); var root: Node? = null; val ids = HashMap<String, Node>(); val css = HashMap<String, Map<String, String>>(); var count = 0
            try {
                while (true) {
                    when (x.next()) {
                        XmlPullParser.START_TAG -> {
                            if (++count > MAX_STEPS) break
                            val at = HashMap<String, String>()
                            for (i in 0 until x.attributeCount) at[x.getAttributeName(i)] = x.getAttributeValue(i).trim()
                            val n = Node(x.name.substringAfter(':'), at)
                            at["id"]?.let { ids.putIfAbsent(it, n) }
                            if (root == null) { if (n.tag != "svg") return null; root = n } else open.lastOrNull()?.kids?.add(n)
                            open += n
                        }
                        XmlPullParser.TEXT, XmlPullParser.CDSECT -> open.lastOrNull()?.let { if (it.tag == "text" || it.tag == "tspan" || it.tag == "style") it.text.append(x.text ?: "") }
                        XmlPullParser.END_TAG -> { val n = open.removeLastOrNull() ?: break; if (n.tag == "style") css.putAll(sheet(n.text.toString())); if (open.isEmpty()) break }
                        XmlPullParser.END_DOCUMENT -> break
                    }
                }
            } catch (e: Exception) { if (count < 3) throw e } // broken near the end: what was read is drawn
            val r = root ?: return null
            return if (r.kids.isEmpty()) null else Svg(r, ids, css)
        }

        private fun declarations(s: String): Map<String, String> = s.split(';').mapNotNull { d ->
            val k = d.substringBefore(':', "").trim(); val v = d.substringAfter(':', "").replace("!important", "").trim()
            if (k.isEmpty() || v.isEmpty()) null else k to v
        }.toMap()

        /** Only simple rules (.name, tag, #id), which is what pictures use. */
        private fun sheet(s: String): Map<String, Map<String, String>> {
            val out = HashMap<String, Map<String, String>>()
            for (m in Regex("([^{}]+)\\{([^{}]*)\\}").findAll(s.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")))
                for (sel in m.groupValues[1].split(',')) { val k = sel.trim(); if (k.isNotEmpty() && ' ' !in k) out[k] = (out[k] ?: emptyMap()) + declarations(m.groupValues[2]) }
            return out
        }

        private fun clean(s: String) = s.replace(Regex("\\s+"), " ").let { if (it == " ") "" else it }
        private fun urlId(v: String): String? = if (v.startsWith("url(")) v.substringAfter("url(").substringBefore(')').trim(' ', '"', '\'').removePrefix("#") else null
        private fun ratio(v: String?, d: Float): Float { val t = v?.trim() ?: return d
            return ((if (t.endsWith("%")) t.dropLast(1).toFloatOrNull()?.div(100) else t.toFloatOrNull()) ?: d).coerceIn(0f, 1f) }

        /** A length; "%" is of [of]. */
        private fun len(v: String?, d: Float, of: Float = 100f): Float {
            val t = v?.trim() ?: return d
            if (t.endsWith("%")) return t.dropLast(1).toFloatOrNull()?.let { it * of / 100 } ?: d
            if (t.endsWith("em")) return t.removeSuffix("em").removeSuffix("r").toFloatOrNull()?.let { it * (if (t.endsWith("rem")) 16f else of) } ?: d
            return t.trimEnd { it.isLetter() }.toFloatOrNull()?.takeIf { it.isFinite() } ?: d
        }

        internal fun nums(s: String): List<Float> { val r = Scan(s); val out = ArrayList<Float>(); while (true) out += r.num() ?: break; return out }

        fun matrix(s: String): Matrix {
            val m = Matrix()
            for (f in Regex("(\\w+)\\s*\\(([^)]*)\\)").findAll(s)) {
                val v = nums(f.groupValues[2]); fun g(i: Int, d: Float = 0f) = v.getOrElse(i) { d }
                when (f.groupValues[1]) {
                    "translate" -> m.preTranslate(g(0), g(1))
                    "scale" -> m.preScale(g(0, 1f), g(1, g(0, 1f)))
                    "rotate" -> if (v.size >= 3) m.preRotate(g(0), g(1), g(2)) else m.preRotate(g(0))
                    "skewX" -> m.preSkew(tan(g(0) * PI / 180).toFloat(), 0f)
                    "skewY" -> m.preSkew(0f, tan(g(0) * PI / 180).toFloat())
                    "matrix" -> if (v.size == 6) m.preConcat(Matrix().apply { setValues(floatArrayOf(v[0], v[2], v[4], v[1], v[3], v[5], 0f, 0f, 1f)) })
                }
            }
            return m
        }

        /** Reads the numbers of a path, which may stand without spaces ("1.5.5-3", and the flags of an arc "01"). */
        private class Scan(val s: String) {
            var i = 0
            fun skip() { while (i < s.length && (s[i].isWhitespace() || s[i] == ',')) i++ }
            fun num(): Float? {
                skip(); val from = i
                if (i < s.length && (s[i] == '-' || s[i] == '+')) i++
                var digits = 0
                while (i < s.length && s[i].isDigit()) { i++; digits++ }
                if (i < s.length && s[i] == '.') { i++; while (i < s.length && s[i].isDigit()) { i++; digits++ } }
                if (digits == 0) { i = from; return null }
                if (i < s.length && (s[i] == 'e' || s[i] == 'E') && i + 1 < s.length && (s[i + 1].isDigit() || (s[i + 1] == '-' || s[i + 1] == '+') && i + 2 < s.length && s[i + 2].isDigit())) {
                    i += 2; while (i < s.length && s[i].isDigit()) i++
                }
                return s.substring(from, i).toFloatOrNull()?.takeIf { it.isFinite() } ?: 0f
            }
            fun flag(): Boolean? { skip(); if (i >= s.length || s[i] != '0' && s[i] != '1') return null; return s[i++] == '1' }
        }

        fun path(d: String): Path {
            val p = Path(); val r = Scan(d)
            var x = 0f; var y = 0f; var sx = 0f; var sy = 0f; var cx = 0f; var cy = 0f
            var cmd = ' '; var prev = ' '
            loop@ while (true) {
                r.skip(); if (r.i >= d.length) break
                val ch = d[r.i]
                if (ch.isLetter()) { cmd = ch; r.i++ } else if (cmd == ' ' || cmd == 'Z' || cmd == 'z') break
                val rel = cmd.isLowerCase(); val ox = if (rel) x else 0f; val oy = if (rel) y else 0f
                fun n() = r.num()
                when (cmd.uppercaseChar()) {
                    'M' -> { x = ox + (n() ?: break@loop); y = oy + (n() ?: break@loop); p.moveTo(x, y); sx = x; sy = y; prev = 'M'; cmd = if (rel) 'l' else 'L'; continue@loop }
                    'L' -> { x = ox + (n() ?: break@loop); y = oy + (n() ?: break@loop); p.lineTo(x, y) }
                    'H' -> { x = ox + (n() ?: break@loop); p.lineTo(x, y) }
                    'V' -> { y = oy + (n() ?: break@loop); p.lineTo(x, y) }
                    'C' -> { val a = ox + (n() ?: break@loop); val b = oy + (n() ?: break@loop); cx = ox + (n() ?: break@loop); cy = oy + (n() ?: break@loop)
                        x = ox + (n() ?: break@loop); y = oy + (n() ?: break@loop); p.cubicTo(a, b, cx, cy, x, y) }
                    'S' -> { val a = if (prev == 'C' || prev == 'S') 2 * x - cx else x; val b = if (prev == 'C' || prev == 'S') 2 * y - cy else y
                        cx = ox + (n() ?: break@loop); cy = oy + (n() ?: break@loop); x = ox + (n() ?: break@loop); y = oy + (n() ?: break@loop); p.cubicTo(a, b, cx, cy, x, y) }
                    'Q' -> { cx = ox + (n() ?: break@loop); cy = oy + (n() ?: break@loop); x = ox + (n() ?: break@loop); y = oy + (n() ?: break@loop); p.quadTo(cx, cy, x, y) }
                    'T' -> { cx = if (prev == 'Q' || prev == 'T') 2 * x - cx else x; cy = if (prev == 'Q' || prev == 'T') 2 * y - cy else y
                        x = ox + (n() ?: break@loop); y = oy + (n() ?: break@loop); p.quadTo(cx, cy, x, y) }
                    'A' -> { val rx = n() ?: break@loop; val ry = n() ?: break@loop; val rot = n() ?: break@loop; val large = r.flag() ?: break@loop; val sweep = r.flag() ?: break@loop
                        val nx = ox + (n() ?: break@loop); val ny = oy + (n() ?: break@loop); arc(p, x, y, nx, ny, abs(rx), abs(ry), rot, large, sweep); x = nx; y = ny }
                    'Z' -> { p.close(); x = sx; y = sy }
                    else -> break@loop
                }
                prev = cmd.uppercaseChar()
            }
            return p
        }

        /** An SVG arc (given by its two ends) as Bezier curves. */
        private fun arc(p: Path, x0: Float, y0: Float, x: Float, y: Float, rx0: Float, ry0: Float, deg: Float, large: Boolean, sweep: Boolean) {
            if (x0 == x && y0 == y) return
            if (rx0 == 0f || ry0 == 0f) { p.lineTo(x, y); return }
            val f = deg * PI / 180; val cf = cos(f); val sf = sin(f)
            val dx = (x0 - x) / 2.0; val dy = (y0 - y) / 2.0
            val a = cf * dx + sf * dy; val b = -sf * dx + cf * dy
            var rx = rx0.toDouble(); var ry = ry0.toDouble()
            val l = a * a / (rx * rx) + b * b / (ry * ry)
            if (l > 1) { rx *= sqrt(l); ry *= sqrt(l) }
            val q = max(0.0, (rx * rx * ry * ry - rx * rx * b * b - ry * ry * a * a) / (rx * rx * b * b + ry * ry * a * a))
            val k = (if (large == sweep) -1 else 1) * sqrt(q)
            val ca = k * rx * b / ry; val cb = -k * ry * a / rx
            val cx = cf * ca - sf * cb + (x0 + x) / 2.0; val cy = sf * ca + cf * cb + (y0 + y) / 2.0
            fun ang(ux: Double, uy: Double, vx: Double, vy: Double): Double {
                val t = acos(((ux * vx + uy * vy) / sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy))).coerceIn(-1.0, 1.0)); return if (ux * vy - uy * vx < 0) -t else t }
            val t1 = ang(1.0, 0.0, (a - ca) / rx, (b - cb) / ry)
            var dt = ang((a - ca) / rx, (b - cb) / ry, (-a - ca) / rx, (-b - cb) / ry)
            if (!sweep && dt > 0) dt -= 2 * PI else if (sweep && dt < 0) dt += 2 * PI
            val parts = ceil(abs(dt) / (PI / 2) - 1e-6).toInt().coerceIn(1, 4); val st = dt / parts; val h = 4.0 / 3 * tan(st / 4)
            var t = t1
            for (i in 0 until parts) {
                val e = t + st
                fun pt(u: Double, v: Double) = (cx + cf * rx * u - sf * ry * v).toFloat() to (cy + sf * rx * u + cf * ry * v).toFloat()
                val c1 = pt(cos(t) - h * sin(t), sin(t) + h * cos(t)); val c2 = pt(cos(e) + h * sin(e), sin(e) - h * cos(e)); val end = if (i == parts - 1) x to y else pt(cos(e), sin(e))
                p.cubicTo(c1.first, c1.second, c2.first, c2.second, end.first, end.second); t = e
            }
        }

        /** A CSS color; null = nothing to draw ("none", or not a color). */
        fun color(v: String, current: String = "black"): Int? {
            val t = v.trim().lowercase()
            if (t.isEmpty() || t == "none" || t == "transparent") return null
            if (t == "currentcolor") return if (current.lowercase() == "currentcolor") Color.BLACK else color(current)
            if (t[0] == '#') {
                val h = t.drop(1); if (h.any { it !in '0'..'9' && it !in 'a'..'f' }) return null
                return when (h.length) {
                    3 -> ("ff" + h.map { "$it$it" }.joinToString("")).toLong(16).toInt()
                    4 -> ("${h[3]}${h[3]}" + h.take(3).map { "$it$it" }.joinToString("")).toLong(16).toInt()
                    6 -> ("ff$h").toLong(16).toInt()
                    8 -> (h.drop(6) + h.take(6)).toLong(16).toInt()
                    else -> null
                }
            }
            if (t.startsWith("rgb") || t.startsWith("hsl")) {
                val parts = t.substringAfter('(', "").substringBefore(')').split(',', ' ', '/').filter { it.isNotBlank() }
                if (parts.size < 3) return null
                val al = (ratio(parts.getOrNull(3), 1f) * 255).toInt()
                if (t.startsWith("rgb")) {
                    fun ch(s: String) = (if (s.endsWith("%")) (s.dropLast(1).toFloatOrNull() ?: 0f) * 2.55f else s.toFloatOrNull() ?: 0f).toInt().coerceIn(0, 255)
                    return Color.argb(al, ch(parts[0]), ch(parts[1]), ch(parts[2]))
                }
                val hue = (((parts[0].removeSuffix("deg").toFloatOrNull() ?: 0f) % 360) + 360) % 360; val sa = ratio(parts[1], 0f); val li = ratio(parts[2], 0f)
                fun f(n: Int): Int { val k = (n + hue / 30) % 12; val a = sa * min(li, 1 - li); return ((li - a * max(-1f, min(min(k - 3, 9 - k), 1f))) * 255).toInt().coerceIn(0, 255) }
                return Color.argb(al, f(0), f(8), f(4))
            }
            return NAMES[t]
        }

        private val NAMES: Map<String, Int> by lazy {
            ("aliceblue f0f8ff antiquewhite faebd7 aqua 00ffff aquamarine 7fffd4 azure f0ffff beige f5f5dc bisque ffe4c4 black 000000 blanchedalmond ffebcd blue 0000ff blueviolet 8a2be2 brown a52a2a burlywood deb887 " +
                "cadetblue 5f9ea0 chartreuse 7fff00 chocolate d2691e coral ff7f50 cornflowerblue 6495ed cornsilk fff8dc crimson dc143c cyan 00ffff darkblue 00008b darkcyan 008b8b darkgoldenrod b8860b darkgray a9a9a9 darkgrey a9a9a9 " +
                "darkgreen 006400 darkkhaki bdb76b darkmagenta 8b008b darkolivegreen 556b2f darkorange ff8c00 darkorchid 9932cc darkred 8b0000 darksalmon e9967a darkseagreen 8fbc8f darkslateblue 483d8b darkslategray 2f4f4f darkslategrey 2f4f4f " +
                "darkturquoise 00ced1 darkviolet 9400d3 deeppink ff1493 deepskyblue 00bfff dimgray 696969 dimgrey 696969 dodgerblue 1e90ff firebrick b22222 floralwhite fffaf0 forestgreen 228b22 fuchsia ff00ff gainsboro dcdcdc ghostwhite f8f8ff " +
                "gold ffd700 goldenrod daa520 gray 808080 grey 808080 green 008000 greenyellow adff2f honeydew f0fff0 hotpink ff69b4 indianred cd5c5c indigo 4b0082 ivory fffff0 khaki f0e68c lavender e6e6fa lavenderblush fff0f5 lawngreen 7cfc00 " +
                "lemonchiffon fffacd lightblue add8e6 lightcoral f08080 lightcyan e0ffff lightgoldenrodyellow fafad2 lightgray d3d3d3 lightgrey d3d3d3 lightgreen 90ee90 lightpink ffb6c1 lightsalmon ffa07a lightseagreen 20b2aa lightskyblue 87cefa " +
                "lightslategray 778899 lightslategrey 778899 lightsteelblue b0c4de lightyellow ffffe0 lime 00ff00 limegreen 32cd32 linen faf0e6 magenta ff00ff maroon 800000 mediumaquamarine 66cdaa mediumblue 0000cd mediumorchid ba55d3 " +
                "mediumpurple 9370db mediumseagreen 3cb371 mediumslateblue 7b68ee mediumspringgreen 00fa9a mediumturquoise 48d1cc mediumvioletred c71585 midnightblue 191970 mintcream f5fffa mistyrose ffe4e1 moccasin ffe4b5 navajowhite ffdead " +
                "navy 000080 oldlace fdf5e6 olive 808000 olivedrab 6b8e23 orange ffa500 orangered ff4500 orchid da70d6 palegoldenrod eee8aa palegreen 98fb98 paleturquoise afeeee palevioletred db7093 papayawhip ffefd5 peachpuff ffdab9 peru cd853f " +
                "pink ffc0cb plum dda0dd powderblue b0e0e6 purple 800080 rebeccapurple 663399 red ff0000 rosybrown bc8f8f royalblue 4169e1 saddlebrown 8b4513 salmon fa8072 sandybrown f4a460 seagreen 2e8b57 seashell fff5ee sienna a0522d silver c0c0c0 " +
                "skyblue 87ceeb slateblue 6a5acd slategray 708090 slategrey 708090 snow fffafa springgreen 00ff7f steelblue 4682b4 tan d2b48c teal 008080 thistle d8bfd8 tomato ff6347 turquoise 40e0d0 violet ee82ee wheat f5deb3 white ffffff " +
                "whitesmoke f5f5f5 yellow ffff00 yellowgreen 9acd32").split(' ').chunked(2).associate { it[0] to ("ff" + it[1]).toLong(16).toInt() }
        }
    }
}
