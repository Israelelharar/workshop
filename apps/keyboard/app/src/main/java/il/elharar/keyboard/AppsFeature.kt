package il.elharar.keyboard

import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import java.lang.ref.WeakReference

/** Small apps from the keyboard: a tile among the tools, and a panel to open one or to build a new one. */
class AppsFeature(host: KeyboardHost) : Feature(host) {
    override val id = "apps"
    private val main = Handler(Looper.getMainLooper())
    /** Null = still being read from disk. */
    private var list: List<Pair<MiniApp, Bitmap?>>? = null

    init { now = WeakReference(this); if (!watching) { watching = true; AppMaker.watchers += { now.get()?.jobChanged() } } }
    private var told: AppMaker.Job? = null

    private fun jobChanged() {
        val j = AppMaker.job
        if (j?.done != null && j !== told) { told = j; if (list != null) load(); if (!AppMaker.watched) host.toast("האפליקציה \"${j.done?.name}\" מוכנה") }
        else if (list != null && j?.running != busy) host.refresh(this)
        busy = j?.running
    }
    private var busy: Boolean? = null

    override fun tiles() = listOf(PanelEl.Btn("אפליקציה קטנה", "app", look = PanelEl.Look.TILE) { host.open(this); load() })

    private fun load() {
        val ctx = host.context.applicationContext; val dp = ctx.resources.displayMetrics.density
        Thread {
            val l = try { (AppStore.mine(ctx) + AppStore.ready(ctx)).take(MAX).map { it to try { AppArt.card(it, (76 * dp).toInt(), (116 * dp).toInt()) } catch (_: Throwable) { null } } } catch (_: Exception) { emptyList() }
            main.post { list = l; host.refresh(this) }
        }.apply { isDaemon = true }.start()
    }

    override fun panel(): List<PanelEl> {
        val out = ArrayList<PanelEl>()
        out += PanelEl.Title("אפליקציות קטנות", "app")
        val j = AppMaker.job
        if (j?.running == true) out += PanelEl.Body("אפליקציה חדשה נבנית עכשיו, והיא תופיע כאן כשתהיה מוכנה.", tone = PanelEl.Tone.NOTE)
        val l = list
        if (l == null) out += PanelEl.Body("רגע…", tone = PanelEl.Tone.NOTE)
        else for ((app, pic) in l) out += PanelEl.Thumb(pic, "פתיחת האפליקציה", app.name) { start(RunActivity.intent(host.context, app.id)) }
        out += PanelEl.Body("כותבים מה רוצים, והבינה המלאכותית בונה אפליקציה קטנה שעובדת גם בלי אינטרנט.", tone = PanelEl.Tone.NOTE)
        out += PanelEl.Btn("בנה חדשה", "wand", BarStyle.CHIP_ACCENT, footer = true) { start(AppsActivity.intent(host.context)) }
        out += PanelEl.Btn("חזרה למקלדת", "keyboard", footer = true) { host.keys() }
        return out
    }

    private fun start(i: Intent) = try { host.keys(); host.context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { host.toast("לא הצלחתי לפתוח את האפליקציה") }

    override fun trim() { list = null }

    private companion object {
        const val MAX = 24
        /** The service may be made again in the same process; only its last one listens. */
        var now = WeakReference<AppsFeature>(null)
        var watching = false
    }
}
