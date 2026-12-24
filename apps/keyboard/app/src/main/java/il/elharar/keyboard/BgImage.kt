package il.elharar.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/**
 * The user's own photo as keyboard background. Stored privately in the app; drawn "center-crop"
 * across the whole keyboard (strip + keys) as one picture, dimmed so keys stay readable.
 */
object BgImage {
    /** The decoded file (null = it can't be read) and when that file was written. Replaced as one, so it is read without a lock. */
    private class Shown(val stamp: Long, val bmp: Bitmap?)
    @Volatile private var shown: Shown? = null
    private val saving = Any()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val src = Rect()
    private val dst = RectF()

    fun file(ctx: Context) = File(ctx.filesDir, "keyboard_bg.jpg")
    fun exists(ctx: Context) = file(ctx).isFile

    @Synchronized fun bitmap(ctx: Context): Bitmap? {
        val f = file(ctx)
        if (!f.isFile) { shown = null; return null }
        val stamp = f.lastModified() // read before decoding, so a file swapped in meanwhile is noticed next time
        shown?.let { if (it.stamp == stamp) return it.bmp }
        return Shown(stamp, try { BitmapFactory.decodeFile(f.path) } catch (_: Throwable) { null }).also { shown = it }.bmp
    }

    /**
     * For the main thread: the photo if it is ready (or the one before it, while a new one is being read). Otherwise
     * null; it is decoded in the background and [then] runs on the main thread. See [waiting].
     */
    fun ready(ctx: Context, then: () -> Unit): Bitmap? {
        if (!Background.on) return bitmap(ctx)
        val f = file(ctx)
        if (!f.isFile) return null
        val s = shown; val stamp = f.lastModified()
        if (s != null && s.stamp == stamp) return s.bmp
        val app = ctx.applicationContext
        Background.want("photo$stamp", null, urgent = true, after = then) { bitmap(app) }
        return s?.bmp
    }

    /** There is a photo, but it was not read yet. */
    fun waiting(ctx: Context) = Background.on && shown == null && exists(ctx)

    /**
     * Copies the picked image, scaled down to at most [maxSide] px, as a JPEG, turned upright
     * (camera photos store their rotation in EXIF, which BitmapFactory ignores). Call off the main thread.
     */
    fun save(ctx: Context, uri: Uri, maxSide: Int = 1600): Boolean = synchronized(saving) { try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / (sample * 2) >= maxSide) sample *= 2
        var bmp = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IllegalStateException("no image")
        // Exact size cap (inSampleSize only halves).
        val side = maxOf(bmp.width, bmp.height)
        if (side > maxSide) {
            val f = maxSide.toFloat() / side
            val scaled = Bitmap.createScaledBitmap(bmp, (bmp.width * f).toInt().coerceAtLeast(1), (bmp.height * f).toInt().coerceAtLeast(1), true)
            if (scaled !== bmp) bmp.recycle()
            bmp = scaled
        }
        // All 8 EXIF orientations (rotations and mirror images from front cameras / editors).
        val orientation = try {
            ctx.contentResolver.openInputStream(uri)?.use { s ->
                android.media.ExifInterface(s).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)
            } ?: 1
        } catch (_: Exception) { 1 }
        val m = exifMatrix(orientation)
        if (m != null) {
            val turned = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (turned !== bmp) bmp.recycle()
            bmp = turned
        }
        // Write to a temp file and swap it in, so a half-written picture is never shown.
        val tmp = File(ctx.filesDir, "keyboard_bg.jpg.tmp")
        FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        bmp.recycle()
        // Only the swap itself keeps a reader waiting: loading a picture from the cloud can take long.
        synchronized(this) { if (!tmp.renameTo(file(ctx))) { tmp.delete(); throw IllegalStateException("rename") } }
        true
    } catch (e: Throwable) { false } } // includes OutOfMemoryError for huge pictures

    /** The look before a photo was put on the keyboard with one tap, to go back to it. */
    private class Look(val photo: File?, val on: Boolean, val day: String, val night: String, val accent: Int)
    private var before: Look? = null

    /** Makes a keyboard of the picture in [f]: the photo, plain keys over it (a drawn world would fight with it) and a color out of it. Off the main thread. */
    fun wear(ctx: Context, prefs: Prefs, f: File, color: Int): Boolean {
        val old = File(ctx.filesDir, "keyboard_bg_old.jpg").apply { delete() }
        val kept = if (exists(ctx)) try { file(ctx).copyTo(old, true) } catch (_: Exception) { null } else null
        val look = Look(kept, prefs.bgImageOn, prefs.themeId, prefs.nightThemeId, prefs.accentColor)
        if (!save(ctx, Uri.fromFile(f))) { old.delete(); return false }
        before = look
        fun plain(id: String) = if (id.isEmpty() || Themes.byId(ctx, id).art == null) id else Themes.DEFAULT_ID
        prefs.themeId = plain(look.day); prefs.nightThemeId = plain(look.night); prefs.accentColor = color; prefs.bgImageOn = true
        changed(prefs); return true
    }

    /** Takes back the last [wear]. */
    fun takeOff(ctx: Context, prefs: Prefs) {
        val l = before ?: return; before = null
        clear(ctx); l.photo?.let { synchronized(this) { it.renameTo(file(ctx)) } }
        prefs.themeId = l.day; prefs.nightThemeId = l.night; prefs.accentColor = l.accent; prefs.bgImageOn = l.on; changed(prefs)
    }

    /** Tells an open keyboard to read the photo again. */
    fun changed(prefs: Prefs) = prefs.sp.edit().putLong("bg_version", System.nanoTime()).apply()

    /** A world was chosen: the photo would cover it, so it is switched off (not deleted). True if it was. */
    fun giveWay(ctx: Context, prefs: Prefs, id: String): Boolean {
        if (!prefs.bgImageOn || Themes.byId(ctx, id).art == null) return false
        prefs.bgImageOn = false; return true
    }
    const val GAVE_WAY = "תמונת הרקע כובתה כדי שיראו את העיצוב. מחזירים אותה בהגדרות, במראה"

    /** The transform that makes an image with this EXIF orientation upright, or null if none is needed. */
    fun exifMatrix(o: Int): android.graphics.Matrix? {
        val m = android.graphics.Matrix()
        when (o) {
            2 -> m.setScale(-1f, 1f)                         // flip horizontal
            3 -> m.setRotate(180f)
            4 -> m.setScale(1f, -1f)                         // flip vertical
            5 -> { m.setRotate(90f); m.postScale(-1f, 1f) }  // transpose
            6 -> m.setRotate(90f)
            7 -> { m.setRotate(-90f); m.postScale(-1f, 1f) } // transverse
            8 -> m.setRotate(-90f)
            else -> return null
        }
        return m
    }

    @Synchronized fun clear(ctx: Context) { file(ctx).delete(); shown = null }

    /**
     * Draws the slice of the picture that belongs to a view starting [offsetY] px below the top of a keyboard
     * [totalHeight] px tall (strip + keys),
     * then a dimming layer in [dim] color so labels stay readable.
     */
    fun draw(c: Canvas, bmp: Bitmap, width: Int, height: Int, offsetY: Int, totalHeight: Int, dim: Int) {
        val total = maxOf(totalHeight, offsetY + height)
        // center-crop the bitmap to the keyboard's aspect ratio
        val scale = maxOf(width.toFloat() / bmp.width, total.toFloat() / bmp.height)
        val cropW = (width / scale).toInt(); val cropH = (total / scale).toInt()
        val left = (bmp.width - cropW) / 2; val top = (bmp.height - cropH) / 2
        val sliceTop = top + (offsetY / scale).toInt(); val sliceH = (height / scale).toInt()
        src.set(left, sliceTop, left + cropW, sliceTop + sliceH)
        dst.set(0f, 0f, width.toFloat(), height.toFloat())
        c.drawBitmap(bmp, src, dst, paint)
        c.drawColor(dim)
    }
}
