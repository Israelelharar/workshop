package il.elharar.keyboard

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File

/** Hands out a small app as an .html file, only one the user has just chosen to share, read-only. */
class AppFiles : ContentProvider() {
    override fun onCreate() = true
    private fun file(uri: Uri): File? = uri.lastPathSegment?.takeIf { NAME.matches(it) }?.let { File(folder(context!!), it) }?.takeIf { it.isFile }
    override fun getType(uri: Uri) = "text/html"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? = if (mode != "r") null else file(uri)?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val f = file(uri) ?: return null
        val name = AppStore.find(context!!, f.name.removeSuffix(".html"))?.name ?: "app"
        return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any>(name.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim() + ".html", f.length())) }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        const val AUTHORITY = "il.elharar.keyboard.apps"
        private val NAME = Regex("[a-z0-9]{2,16}\\.html")
        private fun folder(ctx: Context) = File(ctx.cacheDir, "apps").apply { mkdirs() }
        /** The shared file keeps the content policy, so it stays offline in a browser too. */
        fun prepare(ctx: Context, app: MiniApp): Uri {
            val html = AppStore.html(ctx, app) ?: throw java.io.FileNotFoundException(app.id)
            folder(ctx).listFiles()?.forEach { it.delete() }
            File(folder(ctx), "${app.id}.html").writeText(SafeWeb.wrap(html))
            return Uri.parse("content://$AUTHORITY/${app.id}.html")
        }
    }
}

/** Apps on the phone's home screen. A shortcut may open a screen that other apps can't, so nothing has to be opened to the outside. */
object AppPin {
    private fun manager(ctx: Context) = ctx.getSystemService(ShortcutManager::class.java)
    private fun info(ctx: Context, app: MiniApp) = ShortcutInfo.Builder(ctx, app.id).setShortLabel(app.name).setLongLabel(app.name)
        .setIcon(Icon.createWithAdaptiveBitmap(AppArt.adaptive(app, (108 * ctx.resources.displayMetrics.density).toInt().coerceIn(108, 432)))).setIntent(RunActivity.intent(ctx, app.id)).build()

    /** The phone asks the user itself. False = this home screen has no shortcuts. */
    fun request(ctx: Context, app: MiniApp): Boolean = try { val m = manager(ctx); m != null && m.isRequestPinShortcutSupported && m.requestPinShortcut(info(ctx, app), null) } catch (_: Exception) { false }
    /** A new name or icon, if it is on the home screen. */
    fun update(ctx: Context, app: MiniApp) { try { manager(ctx)?.let { m -> if (m.pinnedShortcuts.any { it.id == app.id }) m.updateShortcuts(listOf(info(ctx, app))) } } catch (_: Exception) { } }
    fun disable(ctx: Context, id: String) { try { manager(ctx)?.disableShortcuts(listOf(id), "האפליקציה הזאת נמחקה") } catch (_: Exception) { } }
}
