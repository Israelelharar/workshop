package il.elharar.keyboard

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.EditText
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration

/** Small apps: requests that could not be made yet, light and dark, and the backup (level: JVM behavior; the browser itself is a shadow here). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "iw-rIL-w412dp-h915dp-xxhdpi")
class SafeAppsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val srv = FakeAiServer()
    private fun page(name: String, body: String = "<button>לחץ</button>") = "<!DOCTYPE html><html><head><title>$name</title><meta name=\"app-icon\" content=\"🥤\"></head><body>$body<script>let a=1</script></body></html>"
    private fun reply(text: String) = JSONObject().put("stop_reason", "end_turn").put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text))).toString()

    @Before fun setUp() {
        app.getSharedPreferences("settings", 0).edit().clear().commit(); clean(); ShadowDialog.reset()
        Prefs(app).apply { aiEnabled = true; aiProvider = AiProvider.CLAUDE }
        AppMaker.client = { AiClient(Prefs(it), SecureStore(it)).apply { testKey = "k"; claudeBase = srv.base } }
    }
    private fun clean() { File(app.filesDir, "apps").deleteRecursively(); Unsent.forget() }
    @After fun down() { AppMaker.clear(app); AppMaker.client = { AiClient(Prefs(it), SecureStore(it)) }; srv.close() }

    private fun idle(ms: Long = 60) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun until(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 15_000; while (!ok() && System.currentTimeMillis() < end) { idle(); Thread.sleep(10) }; assertTrue("waited for: $what", ok()) }
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun Activity.all() = views(window.decorView)
    private fun Activity.has(t: String) = all().any { (it as? TextView)?.text?.toString() == t }
    private fun press(vs: List<View>, label: String) { generateSequence(vs.first { (it as? TextView)?.text?.toString() == label || it.contentDescription?.toString() == label }) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick(); idle() }
    private fun Activity.tap(label: String) = press(all(), label)
    private fun sheet() = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
    private fun sheetTap(label: String) = press(views(sheet()!!.window!!.decorView), label)
    private fun changeBox() = sheet()!!.findViewById<EditText>(RunActivity.R_CHANGE)!!
    private fun Activity.box() = all().filterIsInstance<EditText>().single()
    private fun maker(i: Intent = AppsActivity.intent(app)): ActivityController<AppsActivity> = Robolectric.buildActivity(AppsActivity::class.java, i).setup().also { idle() }
    private fun run(i: Intent): ActivityController<RunActivity> = Robolectric.buildActivity(RunActivity::class.java, i).setup().also { idle() }
    private fun run(id: String) = run(RunActivity.intent(app, id))
    private fun Activity.next(): Intent = shadowOf(this).nextStartedActivity
    private fun ask(r: RunActivity, text: String): Intent { r.tap("שנה משהו"); changeBox().setText(text); sheetTap("לשנות"); return r.next() }

    // ---------- a change while another app is made ----------

    @Test fun aChangeAskedForWhileAnotherAppIsMadeWaitsWithItsWords() {
        val m = AppStore.create(app, page("כוסות"), "x"); srv.delayMs = 600; srv.reply = reply(page("חדשה"))
        val c = maker(); val a = c.get(); a.box().setText("שעון חול"); a.tap("לבנות")
        c.newIntent(ask(run(m.id).get(), "כפתור כחול")); idle()
        assertTrue(ShadowToast.getTextOfLatestToast().contains("נשמרה")); assertTrue("said also while it is made", a.has("השינוי שביקשת ל\"כוסות\" שמור, ומחכה ברשימה."))
        until("the first one") { AppMaker.job == null }; Unsent.forget() // also after the phone closed the keyboard
        val b = maker().get(); assertTrue(b.has("שינוי שמחכה ל\"כוסות\"")); assertTrue(b.has("כפתור כחול")); idle(3000); assertEquals("nothing is sent by itself", 1, srv.requests)
        b.tap("שינוי שמחכה ל\"כוסות\""); val r = run(b.next()).get(); assertEquals("כפתור כחול", changeBox().text.toString())
        changeBox().setText("כפתור כחול וגדול"); sheetTap("לשנות"); srv.delayMs = 0; val d = maker(r.next()).get()
        until("the change") { AppStore.find(app, m.id)!!.version == 2 }; assertTrue(srv.body.contains("כפתור כחול וגדול")); assertEquals("nothing waits any more", "", Unsent.get(app, m.id)); d.finish()
    }

    @Test fun aWaitingChangeCanBeDeleted() {
        val m = AppStore.create(app, page("כוסות"), "x"); Unsent.put(app, m.id, "כחול"); val a = maker().get(); a.tap("מחיקת הבקשה ל\"כוסות\"")
        assertFalse(a.has("שינוי שמחכה ל\"כוסות\"")); Unsent.forget(); assertEquals("", Unsent.get(app, m.id))
    }

    @Test fun aChangeThatFailedOrWasCancelledComesBackToItsApp() {
        val m = AppStore.create(app, page("כוסות"), "x")
        for (fails in listOf(true, false)) {
            srv.status = if (fails) 500 else 200; srv.delayMs = if (fails) 0 else 500; Unsent.put(app, m.id, "")
            val a = maker(AppsActivity.work(app, AppMaker.Kind.CHANGE, "כפתור כחול", m.id)).get()
            if (fails) { until("the error") { AppMaker.job?.error != null }; a.tap("חזרה לאפליקציה") } else a.tap("ביטול")
            val r = run(a.next()).get(); assertNull("the app comes first", sheet()); r.tap("שנה משהו"); assertEquals("כפתור כחול", changeBox().text.toString()); sheet()!!.dismiss(); idle()
        }
    }

    @Test fun aWishThatFailedIsNotPushedOutByAChange() {
        val m = AppStore.create(app, page("כוסות"), "x"); srv.status = 500
        val a = maker().get(); a.box().setText("שעון חול"); a.tap("לבנות"); until("the error") { AppMaker.job?.error != null }
        srv.status = 200; srv.reply = reply(page("כוסות 2")); val b = maker(AppsActivity.work(app, AppMaker.Kind.CHANGE, "כחול", m.id)).get()
        until("the change") { AppStore.find(app, m.id)!!.version == 2 && AppMaker.job == null }; idle(); assertEquals("שעון חול", b.box().text.toString())
    }

    @Test fun theBoxIsRememberedWhenTheScreenIsLeft() {
        var c = maker(); c.get().box().setText("רעיון לא גמור"); c.pause().stop().destroy(); Unsent.forget(); assertEquals("רעיון לא גמור", maker().also { c = it }.get().box().text.toString())
        srv.reply = reply(page("מוכנה")); c.get().tap("לבנות"); c.pause().stop().destroy(); until("made") { AppStore.mine(app).size == 1 && AppMaker.job?.running != true }
        assertEquals("what was made is not offered again", "", maker().get().box().text.toString())
    }

    @Test fun privateModeWritesNoWordsDown() {
        val m = AppStore.create(app, page("כוסות"), "x"); Prefs(app).incognito = true
        val c = maker(); c.get().box().setText("משהו פרטי"); c.pause(); Unsent.add(app, m.id, "שינוי פרטי"); assertEquals("שינוי פרטי", Unsent.get(app, m.id))
        assertFalse(File(app.filesDir, "apps/unsent.json").exists()); Unsent.forget(); assertEquals("", Unsent.get(app, m.id))
        Prefs(app).incognito = false; Unsent.put(app, m.id, "sk-" + "ant-abcdefgh12345678"); assertFalse("a key neither", File(app.filesDir, "apps/unsent.json").exists())
    }

    @Test fun wordsInTheChangeSheetSurviveATapBesideItAndANewScreen() {
        val c = run("list"); c.get().tap("שנה משהו"); changeBox().setText("כחול"); sheet()!!.cancel(); idle(); c.get().tap("שנה משהו"); assertEquals("כחול", changeBox().text.toString())
        val b = Bundle(); c.pause().stop().saveInstanceState(b); c.destroy(); sheet()?.dismiss(); val d = Robolectric.buildActivity(RunActivity::class.java, RunActivity.intent(app, "list")).setup(b); idle(); assertEquals("כחול", changeBox().text.toString())
        sheetTap("ביטול"); d.get().tap("שנה משהו"); assertEquals("", changeBox().text.toString())
    }

    // ---------- light and dark ----------

    @Test fun lightAndDarkDoNotLoadTheRunningAppAgain() {
        val c = run("list"); val a = c.get(); val w = a.all().filterIsInstance<WebView>().single(); val light = Ui(a).bg
        c.configurationChange(Configuration(a.resources.configuration).apply { uiMode = Configuration.UI_MODE_NIGHT_YES or (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) }); idle()
        assertSame("the same screen", a, c.get()); assertFalse(a.isDestroyed); assertSame("the same page", w, a.all().filterIsInstance<WebView>().single()); assertFalse(shadowOf(w).wasDestroyCalled())
        assertNotEquals("the bar around it is dark", light, (a.all().first { it is android.widget.LinearLayout && (it.background as? android.graphics.drawable.ColorDrawable) != null }.background as android.graphics.drawable.ColorDrawable).color)
        val t = a.obtainStyledAttributes(intArrayOf(android.R.attr.isLightTheme)); assertFalse("what a page asks for its colors", t.getBoolean(0, true)); t.recycle(); a.tap("שנה משהו"); assertNotNull(sheet())
    }

    // ---------- the backup ----------

    private fun save(): ByteArray = ByteArrayOutputStream().also { AppBackup.write(app, Prefs(app), it) }.toByteArray()
    private fun restore(b: ByteArray) = AppBackup.read(app, Prefs(app), ByteArrayInputStream(b))

    @Test fun themesFromADescriptionAreInTheBackup() {
        fun design(n: Int) = AiDesign.parse("{\"name\":\"עיצוב $n\",\"dark\":true,\"top\":\"#101830\",\"bottom\":\"#201040\",\"key\":\"#304060\",\"accent\":\"#FFAA33\",\"keys\":\"glass\"}<svg viewBox=\"0 0 400 300\"><circle cx=\"$n\" cy=\"40\" r=\"20\" fill=\"#ffcc00\"/></svg>")!!
        for (n in 1..3) assertNotNull(AiThemes.save(app, design(n)))
        val names = AiThemes.all(app).map { it.name }; val chosen = AiThemes.all(app)[1].id; Prefs(app).themeId = chosen; assertEquals(3, names.toSet().size)
        val file = save(); val same = restore(file)!!; assertEquals("nothing twice", 0, same.themes); assertEquals(3, AiThemes.all(app).size)
        for (t in AiThemes.all(app)) AiThemes.delete(app, t.id); assertEquals(0, AiThemes.all(app).size)
        val r = restore(file)!!; assertEquals(3, r.themes); assertTrue("with the same id, so it can be the chosen one", AiThemes.all(app).any { it.id == chosen }); assertEquals("what is on now stays", Themes.DEFAULT_ID, Prefs(app).themeId); assertEquals("in the same order", names, AiThemes.all(app).map { it.name }); assertTrue(AppBackup.told(r), AppBackup.told(r).contains("3 עיצובים"))
        AiThemes.all(app).forEach { AiThemes.delete(app, it.id) }; for (n in 11..21) AiThemes.save(app, design(n))
        val full = restore(file)!!; assertEquals(1, full.themes); assertEquals(2, full.themesLeft); assertTrue(AppBackup.told(full).contains("2 עיצובים לא נכנסו"))
        assertEquals("a damaged line is passed over", 1, restore("${Backup.HEADER}\ndesign\t!!!\n".toByteArray())!!.themesLeft)
    }

    @Test fun appsComeBackFromTheBackupWithTheirVersions() {
        val a = AppStore.create(app, page("אחת"), "ראשון"); AppStore.addVersion(app, a.id, page("אחת", "<p>שתיים</p>"), "שינוי\nשני"); AppStore.addVersion(app, a.id, page("אחת", "<p>שלוש</p>"), "ג"); AppStore.useVersion(app, a.id, 2)
        AppStore.rename(app, a.id, "השם שלי"); AppStore.addVersion(app, "tip", page("חשבון שלי"), "שינוי"); AppStore.copy(app, AppStore.find(app, a.id)!!); Prefs(app).saveShortcuts(mapOf("כת" to "כתובת"))
        val was = AppStore.mine(app).associate { it.id to listOf(it.name, it.icon, AppStore.html(app, it)!!.trim(), it.versions.map { v -> v.note }, it.created) }; val file = save()
        clean(); Prefs(app).saveShortcuts(emptyMap()); val r = restore(file)!!
        assertEquals(3, r.apps); assertEquals(0, r.left); assertEquals(mapOf("כת" to "כתובת"), Prefs(app).shortcuts())
        assertEquals("the same ids, names, open versions and history", was, AppStore.mine(app).associate { it.id to listOf(it.name, it.icon, AppStore.html(app, it)!!.trim(), it.versions.map { v -> v.note }, it.created) })
        AppStore.addVersion(app, a.id, page("אחר"), "ד"); assertEquals("a name he gave stays his", "השם שלי", AppStore.find(app, a.id)!!.name)
        val again = restore(file)!!; assertEquals("nothing twice", 0, again.apps); assertEquals(3, again.same); assertEquals(3, AppStore.mine(app).size); assertTrue(AppBackup.told(again).contains("כבר כאן"))
    }

    @Test fun anAppThatIsHereIsNeverReplaced() {
        AppStore.addVersion(app, "tip", page("מהגיבוי"), "א"); val file = save(); clean(); AppStore.addVersion(app, "tip", page("של עכשיו"), "ב")
        assertEquals(1, restore(file)!!.apps); assertEquals("של עכשיו", AppStore.find(app, "tip")!!.name); assertEquals(setOf("של עכשיו", "מהגיבוי"), AppStore.mine(app).map { it.name }.toSet())
    }

    private fun line(o: JSONObject): String { val z = ByteArrayOutputStream(); java.util.zip.GZIPOutputStream(z).use { it.write(o.toString().toByteArray()) }; return "app\t" + android.util.Base64.encodeToString(z.toByteArray(), android.util.Base64.NO_WRAP) + "\n" }
    private fun one(html: String, id: String = "aabcdefghi", name: String = "x") = JSONObject().put("id", id).put("name", name).put("v", 1).put("versions", JSONArray().put(JSONObject().put("n", 1).put("note", "").put("at", 5).put("html", html)))

    @Test fun whatComesFromAFilePassesTheChecksOfANewApp() {
        val h = Backup.HEADER + "\n"
        for (bad in listOf(one("סתם מילים, בלי שום אפליקציה בפנים"), one(page("גדולה", "x".repeat(AppStore.MAX_HTML))), one(page("קטועה").substringBefore("</script>")), JSONObject().put("id", "x")))
            assertEquals(0, restore((h + line(bad)).toByteArray())!!.let { assertEquals(1, it.left); it.apps })
        assertEquals("damaged", 2, restore((h + "app\t!!!!\napp\t\n").toByteArray())!!.left); assertTrue(AppStore.mine(app).isEmpty()); assertFalse("no folder is left behind", File(app.filesDir, "apps").list().orEmpty().any { it.startsWith("a") })
        assertEquals(1, restore((h + line(one("הנה:\n" + page("טובה") + "\nבהצלחה", id = "../../evil", name = " שם\u202e רע\n"))).toByteArray())!!.apps)
        val m = AppStore.mine(app).single(); assertTrue(m.id.matches(Regex("a[a-z0-9]{9}"))); assertEquals("שם רע", m.name); assertEquals(page("טובה"), AppStore.html(app, m)); assertTrue("runs behind the same walls", SafeWeb.wrap(AppStore.html(app, m)!!).contains(SafeWeb.POLICY))
        assertNull(restore("סתם קובץ".toByteArray())); assertNull(restore(ByteArray(0))); assertNull(restore(ByteArray(200_000) { it.toByte() }))
        // A little file that opens to a huge one.
        assertEquals(1, restore((h + line(one("a".repeat(30_000_000)))).toByteArray())!!.left)
    }

    @Test fun aFullListSaysSo() {
        for (i in 1..3) AppStore.create(app, page("גיבוי $i"), ""); val file = save(); clean(); repeat(AppStore.MAX_APPS - 1) { AppStore.create(app, page("כאן $it"), "") }
        val r = restore(file)!!; assertEquals(1, r.apps); assertEquals(2, r.left); assertTrue(r.full); assertTrue(AppBackup.told(r), AppBackup.told(r).contains("הרשימה מלאה")); assertEquals(AppStore.MAX_APPS, AppStore.mine(app).size)
    }

    @Test fun theBackupIsSavedToAFileAndReadFromIt() {
        val m = AppStore.create(app, page("כוסות"), "x"); val c = Robolectric.buildActivity(SettingsActivity::class.java, Intent(app, SettingsActivity::class.java).putExtra("section", "backup")).setup(); val a = c.get(); idle()
        val f = File(app.cacheDir, "backup.txt"); f.delete(); val u = Uri.fromFile(f)
        a.tap("שמירה לקובץ"); val s = shadowOf(a).nextStartedActivityForResult; assertEquals(Intent.ACTION_CREATE_DOCUMENT, s.intent.action); shadowOf(a).receiveResult(s.intent, Activity.RESULT_OK, Intent().setData(u))
        until("saved") { ShadowToast.getTextOfLatestToast() == "הגיבוי נשמר, עם אפליקציה אחת" }; assertTrue(f.readText().startsWith(Backup.HEADER)); clean()
        a.tap("שחזור מקובץ"); val o = shadowOf(a).nextStartedActivityForResult; shadowOf(a).receiveResult(o.intent, Activity.RESULT_OK, Intent().setData(u))
        until("restored") { AppStore.find(app, m.id) != null }; until("said") { ShadowToast.getTextOfLatestToast().startsWith("שוחזרו") }; assertTrue(ShadowToast.getTextOfLatestToast(), ShadowToast.getTextOfLatestToast().contains("אפליקציה אחת"))
        assertNotNull("an older version reads the words of the file too", Backup.import(app, Prefs(app), f.readText()))
    }
}
