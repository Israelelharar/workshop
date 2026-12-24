package il.elharar.keyboard

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.time.Duration

/** How what was left looks when the user comes back (build/screenshots/safe/). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w412dp-h915dp-xxhdpi")
class SafeLookTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val out = File("build/screenshots/safe").apply { mkdirs() }
    private fun idle(ms: Long = 400) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun spec(v: Int, m: Int) = View.MeasureSpec.makeMeasureSpec(v, m)
    private fun lay(v: View, h: Int) { v.measure(spec(1236, View.MeasureSpec.EXACTLY), spec(h, View.MeasureSpec.AT_MOST)); v.layout(0, 0, v.measuredWidth, v.measuredHeight); idle() }
    private fun shot(root: View, name: String, over: View? = null) {
        val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888); val c = Canvas(b); root.draw(c)
        if (over != null) { lay(over, 2400); c.drawColor(0x99000000.toInt()); c.translate(0f, root.height - over.height.toFloat()); over.draw(c) }
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun reset() { app.getSharedPreferences("settings", 0).edit().clear().putString("seen_version", "x").putInt("tips_shown", 99).commit(); File(app.filesDir, "apps").deleteRecursively(); Unsent.forget(); AppMaker.clear(app); EditDraft.dir(app).deleteRecursively(); ShadowDialog.reset() }

    @Test fun lightPictures() = screens("light")
    @Test @Config(qualifiers = "+night") fun darkPictures() = screens("dark")

    private fun screens(n: String) {
        reset(); Prefs(app).apply { aiEnabled = true; aiProvider = AiProvider.CLAUDE }
        val m = AppStore.create(app, "<!DOCTYPE html><html><head><title>כוסות מים</title><meta name=app-icon content=\"💧\"></head><body><script></script></body></html>", "x")
        Unsent.put(app, m.id, "שהכפתור יהיה גדול וכחול, ושיהיה גם גרף של השבוע"); fun <A : Activity> show(a: A, name: String) { idle(); shot(a.window.decorView, "${name}_$n") }
        show(Robolectric.buildActivity(AppsActivity::class.java, AppsActivity.intent(app)).setup().get(), "apps")
        show(Robolectric.buildActivity(SettingsActivity::class.java, Intent(app, SettingsActivity::class.java).putExtra("section", "backup")).setup().get(), "backup")
        EditActivity.inline = true
        try {
            fun f(name: String, c: Int) = File(File(app.cacheDir, "images").apply { mkdirs() }, name).also { o -> o.outputStream().use { Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
            fun open(f: File) = Robolectric.buildActivity(EditActivity::class.java, Intent(app, EditActivity::class.java).putExtra(EditActivity.FILE, f.name)).setup().also { idle() }
            val c = open(f("pic_1.jpg", 0xFF5A8CBE.toInt())); c.get().addForTest(PhotoLook.Words(app, "שבת שלום", "", -1, 1), 0.7f); c.pause().stop().saveInstanceState(Bundle())
            val d = open(f("pic_2.jpg", 0xFFBE8C5A.toInt())).get(); shot(d.window.decorView, "draft_$n", ShadowDialog.getLatestDialog().window!!.decorView)
        } finally { EditActivity.inline = false }
    }

    @Test fun keyboardPictures() {
        for (t in listOf("dark", "light", "citrus")) {
            reset(); Prefs(app).apply { themeId = t; aiEnabled = true; aiProvider = AiProvider.CLAUDE }
            val svc = Robolectric.buildService(MyKeyboardService::class.java).create().get(); val root = svc.onCreateInputView(); svc.aiForTest().testKey = "k"
            val ic = ServiceTest.FakeIc(View(app)); svc.testIc = ic; svc.testInfo = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT; it.packageName = "com.example.chat" }
            fun again() { svc.onFinishInputView(false); svc.onStartInputView(svc.testInfo, false); idle(); root.layoutParams = android.view.ViewGroup.LayoutParams(-1, -2); lay(root, 2700) }
            svc.onStartInputView(svc.testInfo, false); idle(); svc.openToolsForTest(); idle()
            svc.panelForTest().elementsForTest().filterIsInstance<PanelEl.Btn>().first { it.label == "שאל AI" }.action(); for (c in "איך מחליפים גלגל באופניים של ילדים") svc.onText(c.toString()); idle(); again(); shot(root, "line_$t")
            svc.stripForTest().last().action!!.invoke(); ic.commitText("מה שלומך", 1); svc.injectAiResultForTest(AiAction.IMPROVE, "מה שלומך היום?"); idle(); again(); shot(root, "answer_$t")
        }
    }
}
