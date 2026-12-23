package il.elharar.keyboard

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The keyboard's own click sounds, synthesized once into tiny WAV files. Unlike the system click,
 * they play even when the phone's "touch sounds" setting is off (the user turned sound on in the keyboard).
 */
class KeySound(context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(4)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val ids = IntArray(4) { -1 }

    init {
        try {
            val dir = File(context.cacheDir, "sounds").apply { mkdirs() }
            listOf(2600.0 to 14, 1700.0 to 18, 1200.0 to 22, 1900.0 to 20).forEachIndexed { i, (hz, ms) ->
                val f = File(dir, "click_v1_$i.wav")
                if (!f.isFile) FileOutputStream(f).use { it.write(wav(click(hz, ms))) }
                ids[i] = pool.load(f.path, 1)
            }
        } catch (e: Exception) {
            pool.release() // don't leak a player when the sounds can't be prepared (e.g. storage full)
            throw e
        }
    }

    /** kind: 0 letter, 1 space, 2 delete, 3 enter. volume 0..1 */
    fun play(kind: Int, volume: Float) {
        val id = ids.getOrElse(kind) { -1 }
        if (id > 0) pool.play(id, volume, volume, 1, 0, 1f)
    }

    fun release() = pool.release()

    companion object {
        const val RATE = 44100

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
