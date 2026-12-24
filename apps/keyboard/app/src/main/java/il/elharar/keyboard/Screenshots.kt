package il.elharar.keyboard

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import java.io.File
import java.io.InputStream

/** A picture the keyboard can paste: a recent screenshot or a copied image. */
data class Shot(val uri: Uri, val takenMs: Long, val mime: String)

/** Where recent screenshots come from: the phone's gallery (a fake in tests). */
interface ShotSource {
    /** True when the user allowed reading pictures. */
    fun allowed(): Boolean
    fun recent(maxAgeMs: Long, limit: Int): List<Shot>
    fun thumbnail(shot: Shot, px: Int): Bitmap?
    fun open(uri: Uri): InputStream?
}

/**
 * Recent screenshots from the phone's gallery (MediaStore). Read only after the user turned the option on and allowed
 * photo access; nothing leaves the phone until the user taps a picture to paste it.
 */
class GalleryShots(private val context: Context) : ShotSource {
    override fun allowed() = Screenshots.hasPermission(context)

    override fun recent(maxAgeMs: Long, limit: Int): List<Shot> {
        if (!allowed()) return emptyList()
        val since = (System.currentTimeMillis() - maxAgeMs) / 1000
        val where = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH else @Suppress("DEPRECATION") MediaStore.Images.Media.DATA
        val proj = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.DISPLAY_NAME, where)
        val out = ArrayList<Shot>()
        try {
            context.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, proj, "${MediaStore.Images.Media.DATE_ADDED} >= ?",
                arrayOf(since.toString()), "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    if (!Screenshots.isScreenshot(c.getString(4) ?: "", c.getString(3) ?: "")) continue
                    val mime = c.getString(2) ?: continue
                    if (Screenshots.extFor(mime) == null) continue
                    out += Shot(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0)), c.getLong(1) * 1000, mime)
                }
            }
        } catch (_: Exception) { } // permission revoked meanwhile, gallery unavailable: just nothing to show
        return out
    }

    override fun thumbnail(shot: Shot, px: Int): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(shot.uri, Size(px, px * 2), null)
        else open(shot.uri)?.use { s ->
            BitmapFactory.decodeStream(s, null, BitmapFactory.Options().apply { inSampleSize = 8 })
        }
    } catch (_: Throwable) { null }

    override fun open(uri: Uri): InputStream? = try { context.contentResolver.openInputStream(uri) } catch (_: Exception) { null }
}

object Screenshots {
    /** Photo access: "photos and videos" on Android 13+, storage before. */
    fun permission(): String = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasPermission(context: Context) = context.checkSelfPermission(permission()) == PackageManager.PERMISSION_GRANTED

    /** Screenshot folders ("DCIM/Screenshots/" on Samsung, "Pictures/Screenshots/" elsewhere) or "Screenshot_..." files. */
    fun isScreenshot(path: String, name: String) = path.contains("screenshot", ignoreCase = true) || name.startsWith("screenshot", ignoreCase = true)

    fun extFor(mime: String): String? = when (mime.lowercase()) {
        "image/png" -> "png"; "image/jpeg", "image/jpg" -> "jpg"; "image/webp" -> "webp"; "image/gif" -> "gif"; else -> null
    }

    /** When a picture was taken, in words. */
    fun ago(ms: Long): String {
        val m = (System.currentTimeMillis() - ms) / 60_000
        return when {
            m < 1 -> "עכשיו"; m < 2 -> "לפני דקה"; m < 60 -> "לפני $m דק׳"; m < 120 -> "לפני שעה"; m < 24 * 60 -> "לפני ${m / 60} שע׳"
            m < 48 * 60 -> "אתמול"; m < 72 * 60 -> "לפני יומיים"; else -> "לפני ${m / (24 * 60)} ימים"
        }
    }

    /** Pictures over this size are not copied (a screenshot is a few MB at most). */
    const val MAX_BYTES = 25L * 1024 * 1024

    /**
     * Copies the picture into the keyboard's own image folder, so the app we type into is given access to just this
     * one picture (and only for this paste). Old copies are removed.
     */
    fun copyForSending(context: Context, source: ShotSource, shot: Shot): File? {
        val ext = extFor(shot.mime) ?: return null
        val dir = File(context.cacheDir, "images").apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - 24 * 3600_000L
        dir.listFiles()?.forEach { if (it.name.startsWith("pic_") && it.lastModified() < cutoff) it.delete() }
        val f = File(dir, "pic_${System.currentTimeMillis()}.$ext")
        return try {
            val n = source.open(shot.uri)?.use { input ->
                f.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024); var total = 0L
                    while (true) {
                        val r = input.read(buf); if (r < 0) break
                        total += r; if (total > MAX_BYTES) return@use -1L
                        out.write(buf, 0, r)
                    }
                    total
                }
            } ?: -1L
            if (n <= 0) { f.delete(); null } else f
        } catch (_: Exception) { f.delete(); null }
    }
}
