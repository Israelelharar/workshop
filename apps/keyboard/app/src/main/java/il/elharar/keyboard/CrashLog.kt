package il.elharar.keyboard

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local fault log. Never sent anywhere: the user can copy it from settings and paste it to whoever fixes bugs.
 * Contains only stack traces and versions - never typed text.
 */
object CrashLog {
    private const val MAX = 24_000

    private fun file(ctx: Context) = File(ctx.filesDir, "faults.txt")

    @Synchronized
    fun record(ctx: Context, t: Throwable, where: String, fatal: Boolean = false) {
        try {
            val sw = StringWriter()
            t.printStackTrace(PrintWriter(sw))
            val ver = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (_: Exception) { "?" }
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
            val entry = "=== $stamp | v$ver | Android ${Build.VERSION.RELEASE} (${Build.MODEL}) | ${if (fatal) "CRASH" else "error"} in $where\n" +
                clean(sw.toString()).lines().take(30).joinToString("\n") + "\n"
            val f = file(ctx)
            val old = if (f.isFile) f.readText() else ""
            f.writeText((old + entry).takeLast(MAX))
        } catch (_: Exception) { }
    }

    /** Some exceptions quote what they choked on (For input string: "…"), and that can be typed text. */
    internal fun clean(s: String) = s.replace(QUOTED, "\"…\"").replace(HEBREW, "…")
    private val QUOTED = Regex("\"[^\"\n]*\"")
    private val HEBREW = Regex("[\u0590-\u05FF]+")

    fun read(ctx: Context): String = try { file(ctx).takeIf { it.isFile }?.readText() ?: "" } catch (_: Exception) { "" }
    fun clear(ctx: Context) { file(ctx).delete() }

    /** Records fatal crashes too, then lets Android handle them as usual. */
    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        if (prev is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(app, prev))
    }

    private class Handler(val ctx: Context, val prev: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            record(ctx, e, "thread ${t.name}", fatal = true)
            prev?.uncaughtException(t, e)
        }
    }
}

/** Small local counters for the "your stats" card. Counted in memory: writing them rewrites the whole settings file. */
class Stats(private val prefs: Prefs) {
    private val pending = HashMap<String, Int>()
    private fun inc(k: String, by: Int = 1) { if (by > 0 && !prefs.incognito) pending[k] = (pending[k] ?: 0) + by }
    /** Adds what was counted to the file (when the keyboard closes). */
    fun save() {
        if (pending.isEmpty()) return
        val e = prefs.sp.edit()
        for ((k, n) in pending) e.putInt(k, prefs.sp.getInt(k, 0) + n)
        pending.clear(); e.apply()
    }
    var onWord: (() -> Unit)? = null
    fun word() { inc("st_words"); onWord?.invoke() }
    fun autocorrect() = inc("st_auto")
    fun glide() = inc("st_glide")
    fun saved(keys: Int) = inc("st_saved", keys)
    val words get() = prefs.sp.getInt("st_words", 0)
    val autocorrects get() = prefs.sp.getInt("st_auto", 0)
    val glides get() = prefs.sp.getInt("st_glide", 0)
    val savedKeys get() = prefs.sp.getInt("st_saved", 0)
    fun reset() = prefs.sp.edit().remove("st_words").remove("st_auto").remove("st_glide").remove("st_saved").apply()
}
