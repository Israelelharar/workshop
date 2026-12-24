package il.elharar.keyboard

import android.graphics.Bitmap
import android.view.View

/** One size and look of a key made of something: [under] = shadow and side wall, [over] = its top, [down] = its top while pressed. */
internal class KeySprite(val kind: KeyKind, val look: Int, val w: Float, val h: Float, val under: Bitmap, val over: Bitmap, val down: Bitmap) {
    /** The showing of the keyboard in which it was last needed (see [KeySprites.rest]). */
    var used = 0
}

/**
 * The painted keys of the worlds. Painting them takes a few frames, so it happens in the background, once; all
 * keyboards of the same look share them, and opening the keyboard again finds them ready.
 */
internal object KeySprites {
    /** Everything that changes how the keys of a theme look. */
    data class Look(val theme: KbTheme, val shape: String, val photo: Boolean, val dp: Float)
    private const val MAX_LOOKS = 2
    private const val MAX_KEYS = 70
    /** There was no memory for this one: plain keys stay. */
    private var failed: Look? = null
    private val sets = LinkedHashMap<Look, ArrayList<KeySprite>>()

    @Synchronized fun find(look: Look, kg: KeyGeom): KeySprite? {
        val l = sets[look] ?: return null; val v = KeyMaterials.look(look.theme.keyStyle!!, kg.role)
        for (i in l.indices) { val q = l[i]; if (q.look == v && q.kind == kg.role.kind && q.w == kg.rect.width() && q.h == kg.rect.height()) { q.used = showing; return q } }
        return null
    }

    /** Paints the missing ones of [keys] now (never on the main thread unless there is no other). */
    fun make(look: Look, keys: List<KeyGeom>) {
        val painter = KeyPainter(look.dp).apply { setup(look.theme, look.shape, look.photo) }
        for (kg in keys) if (find(look, kg) == null) add(look, painter.sprite(kg))
    }
    @Synchronized private fun add(look: Look, s: KeySprite) {
        // Not recycled: a keyboard may be drawing them.
        val l = sets.remove(look) ?: ArrayList(); sets[look] = l
        if (l.size >= MAX_KEYS) l.subList(0, MAX_KEYS / 2).clear()
        while (sets.size > MAX_LOOKS) sets.remove(sets.keys.first())
        l += s.also { it.used = showing }
    }

    /** True if all [keys] are at hand; if not, they are painted and then [view] is told. */
    fun ready(look: Look, keys: List<KeyGeom>, view: View?): Boolean {
        val missing = keys.filter { find(look, it) == null }
        if (missing.isEmpty()) return true
        if (!Background.on || view == null) { make(look, missing); return true }
        if (look == failed) return false
        val kinds = missing.distinctBy { listOf(it.role.kind, KeyMaterials.look(look.theme.keyStyle!!, it.role), it.rect.width(), it.rect.height()) }
        Background.want(look to kinds.map { it.rect.width() to it.rect.height() }, view, urgent = true, single = false) {
            try { make(look, kinds) } catch (_: Throwable) { synchronized(this) { failed = look; sets.remove(look) } }
        }
        return false
    }

    /** How often a keyboard was put away. */
    private var showing = 0

    /**
     * The keyboard is hidden: what stays is the painted keys on its page ([keys]) and those it used lately. The other themes
     * that were tried and the other way of holding the phone (up to 45 MB) are painted again when they are needed.
     */
    @Synchronized fun rest(look: Look?, keys: List<KeyGeom>) {
        sets.keys.retainAll { it == look }
        if (look != null) for (kg in keys) find(look, kg)
        sets.values.forEach { l -> l.removeAll { it.used < showing - 1 } }
        showing++
    }

    /** Test hook: how many painted keys there are, by look. */
    @Synchronized internal fun countsForTest(): List<Int> = sets.values.map { it.size }

    /** The phone needs memory. */
    @Synchronized fun clear() { sets.clear(); failed = null }
}
