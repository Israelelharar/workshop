package il.elharar.keyboard

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * The keyboard's own key sounds, synthesized once into tiny WAV files. Unlike the system click, they play even when the
 * phone's "touch sounds" setting is off (the user turned sound on in the keyboard). A pack is made and loaded in the
 * background when it is first wanted; until then its keys are silent, never late.
 */
class KeySound(context: Context) {
    private val dir = File(context.cacheDir, "sounds")
    private val pool = SoundPool.Builder().setMaxStreams(5)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    // (these three: main thread only)
    private var plain: IntArray? = null
    private var chosen: IntArray? = null
    private var pack = ""
    val ready get() = (if (pack == CLICK) plain else chosen) != null
    @Volatile private var closed = false
    private var turn = 0

    /** Gets [id] ready. The click is loaded beside another pack only once it is needed ([withPlain]: a private field). */
    fun use(id: String, withPlain: Boolean = false) {
        val p = SoundPacks.byId(id).id
        val old = chosen
        if (p != pack) { pack = p; chosen = null; turn = 0; if (old != null && old !== plain) for (i in old) pool.unload(i) }
        if (p == CLICK || withPlain) want(CLICK)
        if (p != CLICK) want(p)
    }
    private val asked = HashSet<String>()
    private fun want(p: String) {
        if (p == CLICK && plain != null || p != CLICK && chosen != null || !asked.add(p)) return
        Thread({
            var ids: IntArray? = null
            try {
                val files = files(p)
                // Loading and closing exclude each other: a sound must not be loaded into a player that is gone.
                ids = synchronized(pool) { if (closed) null else IntArray(files.size) { pool.load(files[it].path, 1) } }
            } catch (_: Throwable) { } // no room for the files: the keys stay silent
            main.post {
                asked.remove(p); val got = ids
                if (closed || got == null) return@post
                if (p == CLICK) plain = got else if (p == pack && chosen == null) chosen = got else for (i in got) pool.unload(i) // another one was chosen meanwhile
            }
        }, "sounds").apply { priority = Thread.MIN_PRIORITY + 2 }.start()
    }
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** The files of a pack; made if missing, each written aside first so that a half written one is never used. */
    private fun files(p: String): List<File> {
        dir.mkdirs()
        val names = List(SoundPacks.byId(p).count) { File(dir, "${p}_v2_$it.wav") }
        if (names.any { !it.isFile }) SoundPacks.make(p).forEachIndexed { i, pcm ->
            val tmp = File(dir, names[i].name + ".tmp"); FileOutputStream(tmp).use { it.write(wav(pcm)) }; tmp.renameTo(names[i])
        }
        return names
    }

    /** kind: 0 letter, 1 space, 2 delete, 3 enter. volume 0..1. [secret]: one and the same plain click for every key. */
    fun play(kind: Int, volume: Float, secret: Boolean = false) {
        if (secret) { plain?.let { pool.play(it[0], volume, volume, 1, 0, 1f) }; return }
        if (pack == CLICK) { plain?.let { pool.play(it[kind], volume, volume, 1, 0, 1f) }; return }
        val ids = chosen ?: return; val p = SoundPacks.byId(pack)
        val i = when {
            pack == "piano" -> when (kind) { 1 -> p.letters; 3 -> p.letters + 1; 2 -> { turn = max(0, turn - 1); SoundPacks.tune(turn) }; else -> SoundPacks.tune(turn).also { turn++ } }
            kind == 0 -> { turn = (turn + 1) % 4096; turn % p.letters }
            else -> p.letters + kind - 1
        }
        // A hair higher or lower each time, or a row of letters sounds like a machine gun.
        val rate = if (kind != 0 || pack == "piano") 1f else 0.97f + 0.02f * (turn * 7 % 4)
        pool.play(ids[i], volume, volume, 1, 0, rate)
    }

    fun release() { synchronized(pool) { closed = true; pool.release() } }

    companion object {
        const val RATE = 44100
        const val CLICK = "click"

        /** A short "tick": a decaying tone with a soft attack, plus a little noise for texture. */
        fun click(hz: Double, ms: Int): ShortArray {
            val n = RATE * ms / 1000
            val rnd = java.util.Random(7)
            return ShortArray(n) { i ->
                val t = i.toDouble() / RATE
                val env = (1 - exp(-t * 4000)) * exp(-t * 320)
                val v = 0.75 * sin(2 * PI * hz * t) + 0.25 * (rnd.nextDouble() * 2 - 1) * exp(-t * 900)
                (v * env * 0.6 * Short.MAX_VALUE).toInt().toShort()
            }
        }

        fun wav(pcm: ShortArray): ByteArray {
            val data = pcm.size * 2
            val b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
            b.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray())
            b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
            b.put("data".toByteArray()).putInt(data)
            for (s in pcm) b.putShort(s)
            return b.array()
        }
    }
}

/** The sounds themselves, all worked out here from tones and noise. A pack is some letters, then space, delete and enter. */
object SoundPacks {
    /** (On the piano, delete steps back along the tune and has no sound of its own.) */
    class Pack(val id: String, val name: String, val letters: Int) { val count get() = letters + if (id == "piano") 2 else 3 }
    val ALL = listOf(Pack("click", "קליק", 1), Pack("type", "מכונת כתיבה", 4), Pack("mech", "מקלדת מכנית", 4), Pack("bubble", "בועות", 4), Pack("bit", "8 ביט", 4),
        Pack("drum", "תופים", 3), Pack("piano", "פסנתר", 11), Pack("water", "טיפות מים", 4), Pack("wood", "עץ", 4))
    fun byId(id: String) = ALL.firstOrNull { it.id == id } ?: ALL[0]

    /** The piano walks up and down a scale of five notes to the octave, in which any two notes go together. */
    private val TUNE = intArrayOf(0, 2, 3, 5, 4, 3, 5, 6, 8, 7, 5, 6, 4, 3, 2, 4, 5, 7, 8, 10, 9, 8, 6, 7, 5, 4, 6, 5, 3, 2, 1, 2)
    fun tune(step: Int) = TUNE[step % TUNE.size]
    private val SCALE = intArrayOf(0, 2, 4, 7, 9)
    private fun note(n: Int) = 261.63 * 2.0.pow((SCALE[n % 5] + 12 * (n / 5)) / 12.0)

    fun make(id: String): List<ShortArray> = when (id) {
        "type" -> List(4) { typebar(it) } + tone(70) { thud(160.0, 0.9, 60.0); noise(0.35, 220.0, 0.25, it = 3); mode(620.0, 0.3, 120.0) } +
            tone(60) { noise(0.5, 420.0, 0.7, it = 5); noise(0.45, 420.0, 0.7, 0.022, it = 6); mode(1900.0, 0.2, 260.0) } +
            tone(150) { mode(2093.0, 0.55, 34.0); mode(4310.0, 0.25, 60.0); mode(5870.0, 0.14, 90.0); noise(0.4, 300.0, 0.8, it = 8) } // the bell at the end of the line
        "mech" -> List(4) { k -> tone(56) { noise(0.55, 1500.0, 0.95, it = k); mode(3300.0 + k * 170, 0.22, 700.0); noise(0.5, 260.0, 0.35, 0.007, it = 20 + k); mode(310.0 + k * 22, 0.85, 95.0, 0.007); mode(980.0 + k * 45, 0.35, 190.0, 0.007) } } +
            tone(75) { noise(0.4, 1100.0, 0.8, it = 9); mode(205.0, 1.0, 62.0, 0.008); mode(560.0, 0.4, 120.0, 0.008); noise(0.4, 170.0, 0.3, 0.008, it = 29) } +
            tone(54) { noise(0.55, 1500.0, 0.95, it = 11); mode(420.0, 0.7, 110.0, 0.006); mode(1250.0, 0.4, 210.0, 0.006) } +
            tone(75) { noise(0.55, 1200.0, 0.9, it = 12); mode(250.0, 1.0, 70.0, 0.008); mode(740.0, 0.45, 130.0, 0.008); noise(0.4, 190.0, 0.4, 0.008, it = 30) }
        "bubble" -> List(4) { k -> tone(62) { sweep(430.0 + k * 85, 1250.0 + k * 190, 0.9, 62.0) } } + tone(78) { sweep(250.0, 720.0, 1.0, 48.0) } + tone(62) { sweep(1150.0, 420.0, 0.9, 62.0) } +
            tone(100) { sweep(420.0, 980.0, 0.8, 66.0); sweep(720.0, 1700.0, 0.8, 58.0, 0.042) }
        "bit" -> List(4) { k -> tone(46) { square(note(5 + k * 2 % 5) * 2, 0.6, 70.0, 0.0, 0.021); square(note(6 + k * 2 % 5) * 2, 0.6, 70.0, 0.021, 0.046) } } +
            tone(56) { square(330.0, 0.7, 60.0, 0.0, 0.056) } + tone(62) { for (s in 0..3) square(880.0 / (1 + s * 0.42), 0.6, 40.0, s * 0.015, s * 0.015 + 0.015) } +
            tone(100) { for ((s, hz) in listOf(523.25, 659.25, 783.99, 1046.5).withIndex()) square(hz, 0.6, 22.0, s * 0.024, s * 0.024 + 0.028) }
        "drum" -> List(3) { k -> tone(if (k == 1) 70 else 42) { noise(0.9, if (k == 1) 85.0 else 190.0, 1.0, it = k); mode(6100.0 + k * 700, 0.1, 200.0); mode(8300.0, 0.08, 220.0) } } + // cymbals
            tone(82) { sweep(170.0, 52.0, 1.2, 46.0); noise(0.25, 900.0, 0.5, it = 5); mode(330.0, 0.5, 110.0) } + // the big drum
            tone(82) { sweep(300.0, 170.0, 1.0, 46.0); mode(510.0, 0.35, 90.0) } + tone(100) { noise(0.8, 60.0, 0.75, it = 7); mode(190.0, 0.8, 70.0); mode(335.0, 0.5, 85.0) }
        "piano" -> List(11) { n -> string(note(n), 440, 1.0) } + tone(420) { strike(note(0) / 2, 0.8, 6.5); strike(note(3) / 2, 0.45, 7.5) } + tone(560) { strike(note(0), 0.55, 6.0); strike(note(2), 0.5, 6.5); strike(note(3), 0.5, 7.0); strike(note(5), 0.4, 8.0) }
        "water" -> List(4) { k -> tone(80) { drop(880.0 + k * 165, 0.9, 58.0); if (k % 2 == 1) drop(1650.0 + k * 90, 0.3, 90.0, 0.03) } } + tone(100) { drop(520.0, 1.0, 44.0); drop(980.0, 0.35, 70.0, 0.034) } +
            tone(74) { drop(1450.0, 0.8, 72.0) } + tone(130) { drop(700.0, 0.8, 56.0); drop(1050.0, 0.7, 60.0, 0.036); drop(1480.0, 0.55, 66.0, 0.068) }
        "wood" -> List(4) { k -> val hz = 700.0 + intArrayOf(0, 85, 175, 40)[k]; tone(58) { mode(hz, 0.9, 85.0); mode(hz * 2.72, 0.35, 190.0); mode(hz * 5.1, 0.12, 420.0); noise(0.25, 1400.0, 0.5, it = k) } } +
            tone(80) { mode(390.0, 1.0, 58.0); mode(1050.0, 0.3, 130.0); noise(0.25, 900.0, 0.4, it = 7) } + tone(54) { mode(1080.0, 0.8, 110.0); mode(2900.0, 0.3, 240.0); noise(0.2, 1500.0, 0.6, it = 8) } +
            tone(96) { mode(620.0, 0.8, 80.0); mode(1690.0, 0.3, 170.0); mode(930.0, 0.8, 80.0, 0.034); mode(2530.0, 0.3, 170.0, 0.034) }
        else -> listOf(2600.0 to 14, 1700.0 to 18, 1200.0 to 22, 1900.0 to 20).map { (hz, ms) -> KeySound.click(hz, ms) }
    }.let { if (id == "click") it else it.map(::level) }

    // ---------------- the workshop: each part is added into one buffer ----------------

    private class Tone(ms: Int) {
        val b = DoubleArray(KeySound.RATE * ms / 1000)
        private inline fun each(at: Double, f: (Double) -> Double) { val i0 = (at * KeySound.RATE).toInt(); for (i in i0 until b.size) b[i] += f((i - i0).toDouble() / KeySound.RATE) }
        /** One way a thing rings when struck. */
        fun mode(hz: Double, amp: Double, decay: Double, at: Double = 0.0) = each(at) { t -> amp * sin(2 * PI * hz * t) * exp(-t * decay) * (1 - exp(-t * 5000)) }
        /** Noise; [bright] 1 = only its hiss, 0 = only its rumble. */
        fun noise(amp: Double, decay: Double, bright: Double, at: Double = 0.0, it: Int) { val rnd = java.util.Random(31L * it + 5); var low = 0.0; each(at) { t -> val w = rnd.nextDouble() * 2 - 1; low += (w - low) * 0.18; amp * (bright * (w - low) + (1 - bright) * low * 2.2) * exp(-t * decay) * (1 - exp(-t * 9000)) } }
        fun sweep(from: Double, to: Double, amp: Double, decay: Double, at: Double = 0.0) { var ph = 0.0; each(at) { t -> val hz = to + (from - to) * exp(-t * 60); ph += 2 * PI * hz / KeySound.RATE; amp * sin(ph) * exp(-t * decay) * (1 - exp(-t * 900)) } }
        /** A drop: the air it caught rings higher and higher as it closes. */
        fun drop(hz: Double, amp: Double, decay: Double, at: Double = 0.0) { var ph = 0.0; each(at) { t -> ph += 2 * PI * hz * (1 + 9 * t) / KeySound.RATE; amp * sin(ph) * exp(-t * decay) * (1 - exp(-t * 1200)) } }
        /** A square wave without the parts that are too high for the sampling (they would whistle). */
        fun square(hz: Double, amp: Double, decay: Double, at: Double, end: Double) = each(at) { t -> if (at + t >= end) 0.0 else { var v = 0.0; var k = 1; while (k * hz < 15000 && k < 24) { v += sin(2 * PI * hz * k * t) / k; k += 2 }; amp * v * exp(-t * decay) * min(1.0, t * 1500) * min(1.0, (end - at - t) * 1500) } }
        fun thud(hz: Double, amp: Double, decay: Double) = sweep(hz * 1.7, hz, amp, decay)
        /** A soft hammer on a string: overtones that fade faster the higher they are. */
        fun strike(hz: Double, amp: Double, decay: Double) { for (k in 1..7) { val f = hz * k * sqrt(1 + 0.0004 * k * k); if (f < 12000) mode(f, amp / k.toDouble().pow(1.75), decay * (0.7 + 0.42 * k)) }; noise(amp * 0.05, 260.0, 0.3, it = 40) }
    }
    private fun tone(ms: Int, f: Tone.() -> Unit): ShortArray = Tone(ms).apply(f).b.let { b ->
        val end = min(b.size, KeySound.RATE * 6 / 1000); for (i in 0 until end) b[b.size - 1 - i] *= i.toDouble() / end // no click where it is cut off
        val top = max(1e-9, b.maxOf { abs(it) }); ShortArray(b.size) { (b[it] / top * 0.8 * Short.MAX_VALUE).toInt().toShort() }
    }
    private fun typebar(k: Int) = tone(58) { noise(1.0, 520.0, 0.85, it = k); mode(2350.0 + k * 130, 0.4, 210.0); mode(3720.0 - k * 90, 0.28, 260.0); mode(1130.0 + k * 60, 0.35, 170.0); noise(0.3, 260.0, 0.3, 0.011, it = 12 + k) }
    private fun string(hz: Double, ms: Int, amp: Double) = tone(ms) { strike(hz, amp, 7.0) }

    /**
     * How loud a sound is on a phone: its strongest 40 ms, without the low part that such a small speaker cannot give.
     * A simple measure, meant only for comparing these sounds with each other.
     */
    fun loudness(pcm: ShortArray): Double {
        val win = KeySound.RATE / 25; val sq = DoubleArray(pcm.size); var low = 0.0; var low2 = 0.0; val k = 1 - exp(-2 * PI * 450 / KeySound.RATE)
        for (i in pcm.indices) { val v = pcm[i] / 32768.0; low += (v - low) * k; val h = v - low; low2 += (h - low2) * k; val q = h - low2; sq[i] = q * q }
        var sum = 0.0; var best = 0.0
        for (i in sq.indices) { sum += sq[i]; if (i >= win) sum -= sq[i - win]; best = max(best, sum) }
        return sqrt(best / win)
    }
    /** As loud as the plain click; peaks that would not fit are bent, not cut. */
    private fun level(pcm: ShortArray): ShortArray {
        var out = pcm
        repeat(4) { val g = target / max(1e-9, loudness(out)); out = ShortArray(out.size) { i -> val v = out[i] / 32768.0 * g; ((if (abs(v) < 0.6) v else (0.6 + 0.35 * tanh((abs(v) - 0.6) / 0.35)) * if (v < 0) -1 else 1) * 32767).toInt().toShort() } }
        return out
    }
    private val target by lazy { loudness(KeySound.click(2600.0, 14)) }
}
