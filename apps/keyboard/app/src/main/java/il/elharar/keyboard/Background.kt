package il.elharar.keyboard

import android.os.Handler
import android.os.Looper
import android.view.View
import java.lang.ref.WeakReference
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** A view that keeps a finished picture of itself and has to draw it again when its art arrives. */
interface ArtUser { fun onArtReady() }

/**
 * Slow pictures (a whole scene, theme previews, the user's photo) are made here, off the main thread: the keyboard
 * opens and takes keys at once, and the picture joins when it is done. One small thread that goes away when idle.
 */
internal object Background {
    /** Tests turn this off to get every picture at once. */
    @Volatile var on = true

    private class Job(val key: Any, val urgent: Boolean, val single: Boolean, val keep: Boolean, val work: (waited: () -> Boolean) -> Unit) {
        val views = ArrayList<WeakReference<View>>(3)
        val after = ArrayList<() -> Unit>(1)
    }
    private val jobs = ArrayList<Job>()
    private var running: Job? = null
    private val pool = ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, LinkedBlockingQueue()) { r -> Thread(r, "pictures").apply { priority = Thread.NORM_PRIORITY - 1 } }
        .apply { allowCoreThreadTimeOut(true) }

    /**
     * Runs [work] unless the same [key] is already on its way, then redraws [view] and calls [after] (on the main thread).
     * [urgent] work goes first. A view needs only one such picture at a time ([single]): asking for another one (the keyboard's
     * height is being dragged) drops the earlier wish. [work] must store its result even if it failed, or every
     * redraw would ask again; it can ask whether a view was already drawn without it.
     */
    @Synchronized fun want(key: Any, view: View?, urgent: Boolean, after: (() -> Unit)? = null, single: Boolean = urgent, work: (waited: () -> Boolean) -> Unit) {
        if (view != null && single) for (i in jobs.size - 1 downTo 0) {
            val j = jobs[i]; if (!j.single || j.key == key) continue
            j.views.removeAll { it.get().let { v -> v == null || v === view } }
            if (j.views.isEmpty() && !j.keep) jobs.removeAt(i)
        }
        val job = running?.takeIf { it.key == key } ?: jobs.firstOrNull { it.key == key }
            ?: Job(key, urgent, single, view == null, work).also { jobs += it; pool.execute(::step) }
        if (view != null && job.views.none { it.get() === view }) job.views += WeakReference(view)
        if (after != null) job.after += after
    }

    private fun step() {
        val job = synchronized(this) {
            val j = jobs.firstOrNull { it.urgent } ?: jobs.firstOrNull() ?: return
            jobs -= j; running = j; j
        }
        try { job.work { synchronized(this) { job.views.isNotEmpty() } } } catch (_: Throwable) { } // also out of memory: then there is just no picture
        // From here a view that asks finds the result.
        val (views, after) = synchronized(this) { running = null; job.views.mapNotNull { it.get() } to job.after.toList() }
        if (views.isNotEmpty() || after.isNotEmpty()) Handler(Looper.getMainLooper()).post {
            for (v in views) if (v is ArtUser) v.onArtReady() else v.invalidate()
            for (f in after) f()
        }
    }
}
