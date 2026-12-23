package il.elharar.keyboard

import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** The basics on the oldest supported Android (8.0, API 26) and on Android 11 (level: JVM behavior). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 30])
class OldAndroidTest {
    @Test fun keyboardWorks() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences("settings", 0).edit().clear().putString("theme", "rashi").commit()
        val svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        val root = svc.onCreateInputView()
        val ic = object : BaseInputConnection(View(app), true) {
            val e: Editable = Editable.Factory.getInstance().newEditable("")
            override fun getEditable() = e
        }
        Selection.setSelection(ic.editable, 0)
        svc.testIc = ic
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }
        svc.testInfo = info
        svc.suggesterForTest().hebrew = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }
        svc.onStartInputView(info, false)
        val kb = svc.keyboardForTest()
        fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        for (c in "דלום") { svc.onKey(kb.layout.rows.flatMap { it.keys }.first { it.label == c.toString() }); idle() }
        svc.onKey(kb.layout.rows.flatMap { it.keys }.first { it.code == Codes.SPACE }); idle()
        assertEquals("שלום ", ic.editable.toString())
        svc.onKey(kb.layout.rows.flatMap { it.keys }.first { it.code == Codes.DELETE }); idle()
        assertEquals("דלום", ic.editable.toString())
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST))
        assertTrue(root.measuredHeight in 300..1100)
        for (m in listOf("EMOJI", "TOOLS", "CLIP", "EDIT", "THEMES")) svc.showContentForTest(m)
        assertTrue(Themes.available(app).isNotEmpty())
    }
}
