package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Contact sheets of the effects in build/screenshots/fx: each row an effect, each column a moment (level: render). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class FxLookTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val dp get() = app.resources.displayMetrics.density
    private fun save(b: Bitmap, name: String) = FileOutputStream(File(File("build/screenshots/fx").apply { mkdirs() }, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun board(t: KbTheme): Pair<KeyboardView, Bitmap> {
        val kb = KeyboardView(app, null).apply { animations = false; theme = t; layout = Layouts.hebrew(true) }
        kb.measure(View.MeasureSpec.makeMeasureSpec((412 * dp).toInt(), View.MeasureSpec.EXACTLY), 0); kb.layout(0, 0, kb.measuredWidth, kb.measuredHeight)
        return kb to Bitmap.createBitmap(kb.width, kb.height, Bitmap.Config.ARGB_8888).also { kb.draw(Canvas(it)) }
    }

    private val times = listOf(30L, 90L, 160L, 240L, 330L, 430L)

    @Test fun effects() {
        app.getSharedPreferences("settings", 0).edit().clear().commit()
        for (id in listOf("dark", "light")) {
            val t = Themes.byId(app, id); val (kb, pic) = board(t); val key = kb.keys.first { it.key.label == "י" || it.key.label == "ח" }.rect
            val w = (118 * dp).toInt(); val h = (118 * dp).toInt(); val half = Fx.ALL.size / 2 + 1
            for (part in 0..1) {
                val list = Fx.ALL.indices.filter { it / half == part }
                val out = Bitmap.createBitmap(w * times.size, h * list.size, Bitmap.Config.ARGB_8888); val c = Canvas(out)
                for ((row, e) in list.withIndex()) {
                    val fx = KeyFx(dp); fx.setup(e, t); fx.press(key.centerX() + 4 * dp, key.centerY() + 3 * dp, key.height() / 2, 1000L)
                    for ((col, at) in times.withIndex()) {
                        c.save(); c.translate((col * w).toFloat(), (row * h).toFloat()); c.clipRect(0, 0, w - 4, h - 4)
                        c.translate(w / 2f - key.centerX(), h * 0.56f - key.centerY()); c.drawBitmap(pic, 0f, 0f, Paint()); fx.draw(c, 1000L + at); c.restore()
                    }
                }
                save(out, "${id}_$part")
            }
        }
    }

    @Test fun moments() {
        app.getSharedPreferences("settings", 0).edit().clear().commit()
        for (id in listOf("dark", "sea")) {
            val t = Themes.byId(app, id); val (kb, pic) = board(t); val enter = kb.keys.first { it.key.code == Codes.ENTER }.rect; val space = kb.keys.first { it.key.code == Codes.SPACE }.rect
            val strip = (44 * dp).toInt(); val out = Bitmap.createBitmap(kb.width * 3, (kb.height + strip) * 4, Bitmap.Config.ARGB_8888); val c = Canvas(out); c.drawColor(t.bgTop)
            for (kind in 0..3) for ((col, at) in listOf(90L, 220L, 380L).withIndex()) {
                val fx = KeyFx(dp); fx.setup(Fx.ALL.indexOfFirst { it.id == if (kind == 1) "fire" else "star" }, t)
                when (kind) {
                    0, 1 -> { fx.wave(kb.keys, 0f, strip.toFloat(), enter.centerX(), enter.centerY() + strip, kb.width * 1.05f, 1000L); fx.press(enter.centerX(), enter.centerY() + strip, enter.height() / 2, 1000L, 1.5f) }
                    2 -> fx.emoji("🎂", space.centerX(), space.top + strip, 1000L)
                    else -> fx.party("100 מילים היום", 0f, 0f, kb.width.toFloat(), strip.toFloat(), Themes.uiFont(app), t, 1000L)
                }
                c.save(); c.translate((col * kb.width).toFloat(), (kind * (kb.height + strip)).toFloat()); c.clipRect(0, 0, kb.width - 6, kb.height + strip - 6)
                c.drawBitmap(pic, 0f, strip.toFloat(), Paint()); fx.draw(c, 1000L + if (kind == 3) at * 2 else at); c.restore()
            }
            save(out, "moments_$id")
        }
    }

    /** Every character in every state, on a dark and on a light strip. */
    @Test fun buddies() {
        app.getSharedPreferences("settings", 0).edit().clear().commit()
        val u = (44 * dp).toInt(); val w = (46 * dp).toInt()
        val shots = listOf<Triple<BuddyView.Act, Long, Float>>(Triple(BuddyView.Act.REST, 600, 0f), Triple(BuddyView.Act.REST, 600, -1f), Triple(BuddyView.Act.HAPPY, 700, 0f), Triple(BuddyView.Act.SLEEP, 900, 0f), Triple(BuddyView.Act.FRIGHT, 170, 0f),
            Triple(BuddyView.Act.PARTY, 560, 0f), Triple(BuddyView.Act.DANCE, 300, 0f), Triple(BuddyView.Act.SHY, 700, 0f), Triple(BuddyView.Act.TRICK, 350, 0f), Triple(BuddyView.Act.TRICK, 640, 0f), Triple(BuddyView.Act.TRICK, 900, 0f))
        val z = 1.6f
        for ((name, bg) in listOf("dark" to 0xFF1C2029.toInt(), "light" to 0xFFF1F3F7.toInt())) {
            val out = Bitmap.createBitmap((w * shots.size * z).toInt(), (u * Buddies.ALL.size * z).toInt(), Bitmap.Config.ARGB_8888); val c = Canvas(out); c.drawColor(bg); c.scale(z, z)
            for ((row, b) in Buddies.ALL.withIndex()) for ((col, s) in shots.withIndex()) {
                val v = BuddyView(app).apply { who = b.id }; v.layout(0, 0, w, u)
                c.save(); c.translate((col * w).toFloat(), (row * u).toFloat()); v.drawAt(c, s.first, s.second, s.third, if (s.third == 0f) 0f else 0.8f); c.restore()
            }
            save(out, "buddies_$name")
        }
    }
}
