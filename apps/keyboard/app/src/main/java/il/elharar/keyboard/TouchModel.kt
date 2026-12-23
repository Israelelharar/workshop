package il.elharar.keyboard

import java.io.File
import kotlin.math.abs
import kotlin.math.floor

/**
 * Where this user's finger usually lands compared with the middle of the key it was meant for (thumbs tend to hit low,
 * or towards their own side). Learned from words that were accepted, used to move the key centers the touches are
 * compared with.
 *
 * Only 30 average offsets are kept - never letters, words or times. Each spot of the keyboard starts from what its
 * row and hand do, and those from the overall average, so a few words already help and a rarely used key can't be led
 * astray by one odd touch. Offsets are limited to [MAX], so the model can't run away.
 */
class TouchModel {
    // Per cell (3 letter rows x 10 key widths, the same for both languages): touches counted (up to a limit, so old
    // habits fade) and their average offset, in key units.
    private val n = FloatArray(CELLS); private val mx = FloatArray(CELLS); private val my = FloatArray(CELLS)
    /** The offsets in use: cell averages pulled towards their row + hand, and those towards the overall average. */
    private val ox = FloatArray(CELLS); private val oy = FloatArray(CELLS)
    /** Overall average offset: moves the touch itself when deciding which key (also space, delete...) was hit. */
    var allX = 0f; private set
    var allY = 0f; private set
    /** Changes with every update (for caches). */
    var version = 0; private set
    val touches get() = n.sum()

    /**
     * [word] was accepted (typed and kept, or the correction was kept) and its letters were touched at [points].
     * [centers] = the real key centers, not shifted.
     */
    fun learn(word: String, points: List<GlideDecoder.Pt?>, centers: Map<Char, GlideDecoder.Pt>) {
        if (word.length != points.size) return
        val top = centers.values.minOfOrNull { it.y } ?: return
        var any = false
        for (i in word.indices) {
            val p = points[i] ?: continue
            val c = centers[word[i].lowercaseChar()] ?: continue
            val dx = p.x - c.x; val dy = p.y - c.y
            if (abs(dx) > FAR || abs(dy) > FAR) continue // that wasn't this key
            val k = cell(c, top)
            n[k] = minOf(n[k] + 1, KEEP)
            mx[k] += (dx - mx[k]) / n[k]; my[k] += (dy - my[k]) / n[k]
            any = true
        }
        if (any) update()
    }

    private fun update() {
        var sn = 0f; var sx = 0f; var sy = 0f
        for (k in 0 until CELLS) { sn += n[k]; sx += n[k] * mx[k]; sy += n[k] * my[k] }
        val gx = sx / (sn + TRUST_ALL); val gy = sy / (sn + TRUST_ALL)
        for (row in 0 until 3) for (hand in 0 until 2) {
            var hn = 0f; var hx = 0f; var hy = 0f
            for (k in row * 10 + hand * 5 until row * 10 + hand * 5 + 5) { hn += n[k]; hx += n[k] * mx[k]; hy += n[k] * my[k] }
            hx = (hx + TRUST_ROW * gx) / (hn + TRUST_ROW); hy = (hy + TRUST_ROW * gy) / (hn + TRUST_ROW)
            for (k in row * 10 + hand * 5 until row * 10 + hand * 5 + 5) {
                ox[k] = ((n[k] * mx[k] + TRUST_KEY * hx) / (n[k] + TRUST_KEY)).coerceIn(-MAX, MAX)
                oy[k] = ((n[k] * my[k] + TRUST_KEY * hy) / (n[k] + TRUST_KEY)).coerceIn(-MAX, MAX)
            }
        }
        allX = gx.coerceIn(-MAX_ALL, MAX_ALL); allY = gy.coerceIn(-MAX_ALL, MAX_ALL)
        version++
    }

    private var last: Map<Char, GlideDecoder.Pt>? = null; private var lastVersion = -1; private var lastShifted: Map<Char, GlideDecoder.Pt> = emptyMap()

    /** [centers] moved to where the user really hits those keys. */
    fun shifted(centers: Map<Char, GlideDecoder.Pt>): Map<Char, GlideDecoder.Pt> {
        if (centers === last && version == lastVersion) return lastShifted
        val top = centers.values.minOfOrNull { it.y } ?: return centers
        return centers.mapValues { (_, c) -> val k = cell(c, top); GlideDecoder.Pt(c.x + ox[k], c.y + oy[k]) }
            .also { last = centers; lastVersion = version; lastShifted = it }
    }

    private fun cell(c: GlideDecoder.Pt, top: Float) =
        floor(c.y - top + .5f).toInt().coerceIn(0, 2) * 10 + floor(c.x).toInt().coerceIn(0, 9)

    fun clear() { n.fill(0f); mx.fill(0f); my.fill(0f); update() }

    fun export(): String = (0 until CELLS).joinToString(" ") { "${n[it].toInt()},${Math.round(mx[it] * 1000)},${Math.round(my[it] * 1000)}" }

    fun import(s: String) {
        s.split(' ').takeIf { it.size == CELLS }?.forEachIndexed { k, t ->
            val v = t.split(',').mapNotNull { it.toIntOrNull() }
            if (v.size == 3) { n[k] = v[0].toFloat().coerceIn(0f, KEEP); mx[k] = (v[1] / 1000f).coerceIn(-FAR, FAR); my[k] = (v[2] / 1000f).coerceIn(-FAR, FAR) }
        }
        update()
    }

    companion object {
        private const val CELLS = 30
        /** A touch this far (key widths / rows) from its key says nothing about aim. */
        private const val FAR = 0.9f
        /** Touches remembered per spot: newer ones slowly replace older ones. */
        private const val KEEP = 80f
        /** How many touches it takes to believe an average as much as the wider one behind it. */
        @JvmField var TRUST_ALL = 60f
        @JvmField var TRUST_ROW = 30f
        @JvmField var TRUST_KEY = 25f
        const val MAX = 0.35f
        const val MAX_ALL = 0.25f
    }
}

/** [word] as it was really hit: each tapped letter replaced by the one whose center is nearest, once the aim is taken into account. */
fun lettersAt(points: List<GlideDecoder.Pt?>, centers: Map<Char, GlideDecoder.Pt>, word: String): String {
    val sb = StringBuilder(word)
    for (i in word.indices) {
        val p = points[i] ?: continue
        var d = Float.MAX_VALUE
        for ((c, k) in centers) {
            val e = (p.x - k.x) * (p.x - k.x) + (p.y - k.y) * (p.y - k.y)
            if (e < d) { d = e; sb.setCharAt(i, if (word[i].isUpperCase()) c.uppercaseChar() else c) }
        }
    }
    return sb.toString()
}

/** One [TouchModel] per way of holding the phone (portrait, landscape, one-handed...), in one small file. */
class TouchModels(private val file: File?) {
    companion object {
        fun file(ctx: android.content.Context) = File(ctx.filesDir, "touch_aim.txt")
        /** For the settings app (a running keyboard clears its own copy when it sees the change). */
        fun forget(ctx: android.content.Context) { file(ctx).delete() }
    }

    private val models = HashMap<String, TouchModel>()
    private var saved = HashMap<String, Int>()

    init { load() }

    @Synchronized fun of(mode: String): TouchModel = models.getOrPut(mode) { TouchModel() }

    @Synchronized fun clear() { models.values.forEach { it.clear() }; try { file?.delete() } catch (_: Exception) { }; saved = versions() }

    private fun versions() = HashMap(models.mapValues { it.value.version })
    val dirty @Synchronized get() = versions() != saved

    @Synchronized fun save() {
        val f = file ?: return
        if (!dirty) return
        try {
            val tmp = File(f.path + ".tmp")
            tmp.writeText(models.entries.filter { it.value.touches > 0 }.joinToString("\n") { it.key + "\t" + it.value.export() })
            if (tmp.renameTo(f)) saved = versions() else tmp.delete()
        } catch (_: Exception) { }
    }

    private fun load() {
        try { if (file?.isFile == true) file.forEachLine { l -> val p = l.split('\t'); if (p.size == 2) of(p[0]).import(p[1]) } } catch (_: Exception) { }
        saved = versions()
    }
}
