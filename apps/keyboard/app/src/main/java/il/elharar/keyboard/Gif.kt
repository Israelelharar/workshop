package il.elharar.keyboard

import java.io.ByteArrayOutputStream

/** A small writer of moving GIF pictures: one palette for all frames, and only what changed since the last frame. */
object Gif {
    /** [frames]: opaque ARGB pictures of [w] x [h], shown [ms] each, over and over. */
    fun write(frames: List<IntArray>, w: Int, h: Int, ms: Int): ByteArray {
        val pal = palette(frames); val o = ByteArrayOutputStream(frames.size * w * h / 6)
        fun le(v: Int) { o.write(v and 255); o.write(v shr 8 and 255) }
        o.write("GIF89a".toByteArray(Charsets.US_ASCII)); le(w); le(h); o.write(0xF7); o.write(0); o.write(0)
        for (i in 0 until 256) { val c = if (i < pal.size) pal[i] else 0; o.write(c shr 16 and 255); o.write(c shr 8 and 255); o.write(c and 255) }
        o.write(byteArrayOf(0x21, 0xFF.toByte(), 11)); o.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII)); o.write(byteArrayOf(3, 1, 0, 0, 0))
        val near = ShortArray(1 shl 15) { -1 }; var last: ByteArray? = null
        for (f in frames) {
            val now = ByteArray(w * h)
            for (i in now.indices) { val c = f[i]; val k = (c shr 19 and 31 shl 10) or (c shr 11 and 31 shl 5) or (c shr 3 and 31); var n = near[k].toInt(); if (n < 0) { n = nearest(pal, k); near[k] = n.toShort() }; now[i] = n.toByte() }
            var x0 = 0; var y0 = 0; var x1 = w - 1; var y1 = h - 1; val was = last
            if (was != null) {
                x0 = w; y0 = h; x1 = -1; y1 = -1
                for (y in 0 until h) for (x in 0 until w) if (now[y * w + x] != was[y * w + x]) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; y1 = y }
                if (x1 < 0) { x0 = 0; y0 = 0; x1 = 0; y1 = 0 }
            }
            val iw = x1 - x0 + 1; val ih = y1 - y0 + 1; val px = ByteArray(iw * ih)
            for (y in 0 until ih) for (x in 0 until iw) { val i = (y + y0) * w + x + x0; px[y * iw + x] = if (was != null && now[i] == was[i]) SAME.toByte() else now[i] }
            // Stay on the screen (1), with one color that means "as before".
            o.write(byteArrayOf(0x21, 0xF9.toByte(), 4, (1 shl 2 or 1).toByte())); le(ms / 10); o.write(SAME); o.write(0)
            o.write(0x2C); le(x0); le(y0); le(iw); le(ih); o.write(0); lzw(px, o); last = now
        }
        o.write(0x3B); return o.toByteArray()
    }

    private const val SAME = 255

    private fun nearest(p: IntArray, k: Int): Int {
        val r = (k shr 10 and 31) * 255 / 31; val g = (k shr 5 and 31) * 255 / 31; val b = (k and 31) * 255 / 31; var best = 0; var d = Int.MAX_VALUE
        for (i in p.indices) { val x = (p[i] shr 16 and 255) - r; val y = (p[i] shr 8 and 255) - g; val z = (p[i] and 255) - b; val q = 2 * x * x + 4 * y * y + z * z; if (q < d) { d = q; best = i } }
        return best
    }

    /** Up to 255 colors: the box of colors with the widest side is cut in the middle, again and again. */
    private fun palette(frames: List<IntArray>): IntArray {
        val n = IntArray(1 shl 15)
        for (f in frames.filterIndexed { i, _ -> i % 4 == 0 }) for (c in f) n[(c shr 19 and 31 shl 10) or (c shr 11 and 31 shl 5) or (c shr 3 and 31)]++
        class Box(val l: List<Int>) { val many = l.sumOf { n[it].toLong() }; val side: Int; val wide: Int
            init { var bs = 0; var bw = -1; for (s in intArrayOf(5, 10, 0)) { val v = l.maxOf { it shr s and 31 } - l.minOf { it shr s and 31 }; if (v > bw) { bw = v; bs = s } }; side = bs; wide = bw } }
        val boxes = arrayListOf(Box(n.indices.filter { n[it] > 0 }))
        while (boxes.size < 255) {
            val b = boxes.filter { it.l.size > 1 }.maxByOrNull { it.wide * Math.sqrt(it.many.toDouble()) } ?: break
            val l = b.l.sortedBy { it shr b.side and 31 }; var sum = 0L; var cut = 1
            for (i in l.indices) { sum += n[l[i]]; if (sum * 2 >= b.many) { cut = (i + 1).coerceIn(1, l.size - 1); break } }
            boxes -= b; boxes += Box(l.subList(0, cut)); boxes += Box(l.subList(cut, l.size))
        }
        fun mean(b: Box, s: Int) = (b.l.sumOf { (it shr s and 31).toLong() * n[it] } * 255 / 31 / b.many).toInt()
        return IntArray(boxes.size) { i -> val b = boxes[i]; mean(b, 10) shl 16 or (mean(b, 5) shl 8) or mean(b, 0) }
    }

    /** The packing of GIF: codes of 9 to 12 bits for runs that were seen before. */
    private fun lzw(px: ByteArray, o: ByteArrayOutputStream) {
        o.write(8); val block = ByteArray(255); var len = 0; var acc = 0; var bits = 0
        fun byte(b: Int) { block[len++] = b.toByte(); if (len == 255) { o.write(255); o.write(block, 0, 255); len = 0 } }
        var size = 9; var next = 258
        fun put(c: Int) { acc = acc or (c shl bits); bits += size; while (bits >= 8) { byte(acc and 255); acc = acc ushr 8; bits -= 8 } }
        // From (code so far, next point) to a longer code.
        val keys = IntArray(1 shl 14) { -1 }; val vals = IntArray(1 shl 14)
        put(256); var cur = px[0].toInt() and 255
        for (i in 1 until px.size) {
            val c = px[i].toInt() and 255; val key = cur shl 8 or c; var h = (key * -1640531527 ushr 18) and 16383
            while (keys[h] != -1 && keys[h] != key) h = h + 1 and 16383
            if (keys[h] == key) { cur = vals[h]; continue }
            put(cur)
            if (next < 4096) { keys[h] = key; vals[h] = next; if (next == 1 shl size && size < 12) size++; next++ }
            else { put(256); keys.fill(-1); size = 9; next = 258 }
            cur = c
        }
        put(cur); put(257); if (bits > 0) byte(acc and 255)
        if (len > 0) { o.write(len); o.write(block, 0, len) }; o.write(0)
    }
}
