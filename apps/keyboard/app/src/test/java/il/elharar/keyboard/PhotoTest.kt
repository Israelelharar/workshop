package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.util.Base64
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration

/** Pictures by Google, against a fake server in the documented shape (level: JVM behavior). Google itself was not asked. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = TestApp::class)
class PhotoTest {
    private val app = RuntimeEnvironment.getApplication()
    private fun until(ok: () -> Boolean) { val end = System.currentTimeMillis() + 5000; while (!ok() && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)); Thread.sleep(5) }; assertTrue(ok()) }
    private fun png(): String { val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888); Canvas(b).drawColor(0xFF3355AA.toInt()); return Base64.encodeToString(ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(), Base64.NO_WRAP) }

    @Test fun aPictureIsMadeChangedAndSent() = FakeAiServer().use { srv ->
        val h = FakeHost(app); h.prefs.sp.edit().clear().commit(); h.prefs.aiEnabled = true; h.ai.testKey = "k"; h.ai.geminiBase = srv.base
        val f = PhotoFeature(h); h.open(f)
        assertTrue("paid: only after it was turned on", h.has("הגדרות תמונות")); assertFalse(h.has("מה ליצור?"))
        h.prefs.photoAi = true; h.prefs.aiProvider = AiProvider.CLAUDE; h.open(f)
        srv.reply = """{"id":"x","status":"completed","steps":[{"type":"thought"},{"type":"model_output","content":[{"type":"text","text":"ok"},{"type":"image","mime_type":"image/png","data":"${png()}"}]}]}"""
        h.tap("מדבקה"); h.tap("מה ליצור?"); assertEquals(0, srv.requests)
        h.prompt!!.onDone("כלב גולש"); until { h.has("שלח") }
        var b = JSONObject(srv.body); assertEquals("/v1beta/interactions", srv.path); assertEquals("k", srv.googKey)
        assertFalse("Google is asked not to keep it", b.getBoolean("store")); assertEquals("transparent", b.getJSONObject("response_format").getString("background"))
        assertTrue(b.getJSONArray("input").getJSONObject(0).getString("text").startsWith("כלב גולש"))
        h.tap("שנה"); h.prompt!!.onDone("עם כובע"); until { h.has("שלח") && srv.requests == 2 }
        b = JSONObject(srv.body); assertEquals("image", b.getJSONArray("input").getJSONObject(0).getString("type")); assertTrue(b.getJSONArray("input").getJSONObject(1).getString("text").contains("עם כובע"))
        val saved = Works.list(app).filter { it.kind == DrawKind.PHOTO }; assertEquals("each one was paid for and is kept", listOf("כלב גולש, עם כובע", "כלב גולש"), saved.take(2).map { it.title })
        assertEquals("png", Works.photo(app, saved[0].id)!!.extension); Works.delete(app, saved[0].id); assertNull(Works.photo(app, saved[0].id)); assertTrue(Works.list(app).none { it.id == saved[0].id })
        h.tap("שלח"); assertTrue(h.sent!!.isFile && h.sent!!.name.endsWith(".png"))
    }

    @Test fun problemsAreExplained() = FakeAiServer().use { srv ->
        val h = FakeHost(app); h.prefs.sp.edit().clear().commit(); h.prefs.aiEnabled = true; h.prefs.photoAi = true; h.ai.testKey = "k"; h.ai.geminiBase = srv.base
        val f = PhotoFeature(h); fun says() = h.shown.filterIsInstance<PanelEl.Body>().joinToString { it.text }
        fun go() { h.open(f); if (h.has("סגור")) h.tap("סגור"); h.tap("מה ליצור?"); h.prompt!!.onDone("חתול") }
        srv.status = 429; srv.reply = "{}"; go(); until { h.has("נסה שוב") }; assertTrue(says(), says().contains("חיוב"))
        srv.status = 200; srv.reply = """{"steps":[{"type":"model_output","content":[{"type":"text","text":"no"}]}]}"""; h.tap("נסה שוב"); until { srv.requests == 2 && h.has("נסה שוב") }; assertTrue(says(), says().contains("לנסח אחרת"))
        h.sensitive = true; h.tap("נסה שוב"); assertEquals("nothing is sent from a private field", 2, srv.requests); h.sensitive = false
        h.tap("סגור"); h.tap("מה ליצור?"); h.prompt!!.onDone("sk-ant-api03-abcdefgh1234"); assertEquals(2, srv.requests); assertTrue(says().contains("מפתח"))
    }
}
