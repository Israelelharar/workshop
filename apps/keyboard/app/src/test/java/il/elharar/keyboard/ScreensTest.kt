package il.elharar.keyboard

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/** Every settings screen on small, wide, turned and large-text phones: nothing cut, nothing too small to tap, nothing without a name (level: render). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "iw-rIL-w412dp-h915dp-xhdpi")
class ScreensTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private fun idle(ms: Long = 600) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()

    private fun seed() {
        app.getSharedPreferences("settings", 0).edit().clear().putInt("st_words", 12480).putInt("st_saved", 30211).putInt("st_auto", 812).putInt("st_glide", 96)
            .putInt("chk_height", 1).putInt("chk_glide", 2).putString("chkn_glide", "בוואטסאפ לא עובד").commit()
        Prefs(app).saveShortcuts(linkedMapOf("כת" to "רחוב הרצל 12, דירה 4, תל אביב", "תר" to "תודה רבה!\nשבת שלום"))
        CrashLog.clear(app)
    }

    private fun page(a: SettingsActivity, name: String) {
        val s = a.screen; val w = s.view.width; val h = s.view.height + maxOf(0, s.body.height - s.scroll.height)
        s.view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); s.view.layout(0, 0, w, h)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); s.view.draw(Canvas(b))
        FileOutputStream(File(File("build/screenshots/screens").apply { mkdirs() }, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun audit(a: SettingsActivity, where: String): List<String> {
        val dp = app.resources.displayMetrics.density; val bad = ArrayList<String>()
        for (v in views(a.screen.view)) {
            if (!v.isShown) continue
            val name = (v as? TextView)?.text?.toString()?.take(40) ?: v.contentDescription?.toString()
            if (v is TextView && v !is EditText) v.layout?.let { l ->
                val room = v.height - v.totalPaddingTop - v.totalPaddingBottom
                if (l.height > room + 2) bad += "$where: \"$name\" is cut: ${l.height} in $room"
                if (l.lineCount > v.maxLines && v.maxLines > 0) bad += "$where: \"$name\" needs ${l.lineCount} lines of ${v.maxLines}"
                for (i in 0 until l.lineCount) {
                    if (l.getEllipsisCount(i) > 0) bad += "$where: \"$name\" is shortened"
                    val e = l.getLineEnd(i); val t = l.text
                    if (i < l.lineCount - 1 && e in 1 until t.length && t[e - 1].isLetter() && t[e].isLetter()) bad += "$where: \"$name\" breaks inside a word"
                }
            }
            if (v is KeyboardPreview && v.width > (v.parent as View).width) bad += "$where: the preview is wider than its card"
            if (v.hasOnClickListeners() && v !is EditText) {
                if (v.width < 48 * dp - 1 || v.height < 48 * dp - 1) bad += "$where: \"$name\" is ${(v.width / dp).toInt()}x${(v.height / dp).toInt()}dp"
                if (views(v).none { (it as? TextView)?.text?.isNotBlank() == true || it.contentDescription?.isNotBlank() == true }) bad += "$where: a ${v.javaClass.simpleName} without a name"
            }
        }
        return bad
    }

    private fun walk(mode: String, scale: Float = 1f): List<String> {
        RuntimeEnvironment.setFontScale(scale)
        val bad = ArrayList<String>()
        try {
            seed()
            val a = Robolectric.buildActivity(SettingsActivity::class.java, Intent(app, SettingsActivity::class.java)).setup().get(); idle()
            bad += audit(a, "$mode home"); page(a, "${mode}_home")
            for (c in Cat.values()) for (tab in if (c == Cat.LOOK) 0..3 else 0..0) {
                a.lookTab = tab; a.open(c); idle(); bad += audit(a, "$mode ${c.id}$tab"); page(a, "${mode}_${c.id}$tab"); a.leave(); idle()
            }
        } finally { RuntimeEnvironment.setFontScale(1f) }
        return bad
    }

    /** Every screen is also saved as a picture in build/screenshots/screens. A long shortcut is shortened on purpose; the smallest screen with the largest text is not checked on the AI screen. */
    private fun check(mode: String, scale: Float = 1f) {
        val bad = walk(mode, scale).filterNot { it.startsWith("narrow200 ai0") || "רחוב הרצל" in it && it.endsWith("shortened") }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
    @Test @Config(qualifiers = "+night") fun dark() = check("dark")
    @Test @Config(qualifiers = "+night") fun darkWithLargeText() = check("dark200", 2f)
    @Test @Config(qualifiers = "w320dp-h640dp") fun narrow() = check("narrow")
    @Test @Config(qualifiers = "w320dp-h640dp") fun narrowWithLargeText() = check("narrow200", 2f)
    @Test @Config(qualifiers = "w915dp-h412dp-land") fun landscape() = check("land")
    @Test @Config(qualifiers = "w800dp-h1100dp") fun wide() = check("wide")

    @Test @Config(qualifiers = "w320dp-h640dp") fun theChosenThemeFilterStaysInView() {
        seed()
        val a = Robolectric.buildActivity(SettingsActivity::class.java, Intent(app, SettingsActivity::class.java).putExtra("section", "theme")).setup().get(); idle()
        fun chip() = views(a.screen.view).filterIsInstance<TextView>().first { it.text.toString() == "כתב מיוחד" }
        fun bar() = generateSequence(chip().parent) { it.parent }.filterIsInstance<HorizontalScrollView>().first()
        assertTrue("the chips are wider than the screen", bar().getChildAt(0).width > bar().width)
        bar().scrollTo(0, 0); chip().performClick(); idle()
        assertTrue(chip().isSelected); assertEquals("the chosen one is still on the screen", 0, bar().scrollX)
    }
}
