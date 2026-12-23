package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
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
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/**
 * The whole keyboard window, measured the way the phone measures it (height "at most the screen"),
 * in every mode. Catches layout bugs like the keyboard filling the screen (level: JVM behavior + render).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class WindowTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val out = File("build/screenshots/window").apply { mkdirs() }

    private fun service(theme: String = "dark", oneHand: Int = 0): Pair<MyKeyboardService, View> {
        app.getSharedPreferences("settings", 0).edit().clear().putString("theme", theme).putInt("tips_shown", 99).putInt("one_hand", oneHand).commit()
        val svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        val root = svc.onCreateInputView()
        val ic = object : BaseInputConnection(View(app), true) {
            val e: Editable = Editable.Factory.getInstance().newEditable("")
            override fun getEditable() = e
        }
        Selection.setSelection(ic.editable, 0)
        svc.testIc = ic
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT; it.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION }
        svc.testInfo = info
        svc.onStartInputView(info, false)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        return svc to root
    }

    private fun render(root: View, name: String): Int {
        root.layoutParams = android.view.ViewGroup.LayoutParams(-1, -2)
        root.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val b = Bitmap.createBitmap(root.measuredWidth, root.measuredHeight, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(b))
        FileOutputStream(File(out, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return root.measuredHeight
    }

    private fun <T : View> findIn(v: View, c: Class<T>): T? {
        if (c.isInstance(v)) return c.cast(v)
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) findIn(v.getChildAt(i), c)?.let { return it }
        return null
    }
    private inline fun <reified T : View> find(v: View): T = findIn(v, T::class.java) ?: throw NoSuchElementException(T::class.java.simpleName)

    private fun leftIn(root: View, v: View): Int {
        var x = 0; var cur: View? = v
        while (cur != null && cur !== root) { x += cur.left; cur = cur.parent as? View }
        return x
    }

    @Test fun oneHandedKeyboardNarrowsToOneSideSwitchesAndExpands() {
        val (_, fullRoot) = service()
        val fullH = render(fullRoot, "onehand_off")
        val (svc, root) = service(oneHand = 1)
        val h = render(root, "onehand_right")
        val kb = svc.keyboardForTest()
        val w = 1236
        assertEquals("narrowed", (w * OneHandRail.WIDTH).toInt(), kb.width)
        assertEquals("docked right", w - kb.width, leftIn(root, kb))
        assertEquals("same height as full width", fullH, h)
        assertTrue("side strip in place", svc.railForTest().parent != null && svc.railForTest().width > 0)
        svc.railForTest().swap.performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        render(root, "onehand_left")
        assertEquals("docked left", 0, leftIn(root, kb))
        svc.railForTest().expand.performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        render(root, "onehand_back")
        assertEquals("full width again", w, kb.width)
        assertEquals(0, Prefs(app).oneHand)
    }

    @Test fun keyPreviewSitsAboveTheKeyInOneHandedMode() {
        // The preview layer spans the whole window; the narrowed keyboard does not start at its left edge.
        val (svc, root) = service(oneHand = 1)
        val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        act.setContentView(root, android.view.ViewGroup.LayoutParams(-1, -2))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        val kb = svc.keyboardForTest()
        assertTrue("narrowed", kb.width < root.width)
        kb.keyWidthPx()
        val key = kb.keys.first { it.key.label == "ש" }
        val t = android.os.SystemClock.uptimeMillis()
        kb.onTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, key.rect.centerX(), key.rect.centerY(), 0))
        val pr = svc.overlayForTest().previewRectForTest()!!
        val a = IntArray(2); val b = IntArray(2)
        kb.getLocationInWindow(a); svc.overlayForTest().getLocationInWindow(b)
        assertTrue("keyboard is shifted right", a[0] - b[0] > 100)
        assertEquals(key.rect.centerX() + a[0] - b[0], pr.centerX(), 2f)
    }

    @Test fun holdingSlashOrPeriodTypesACommaOnEitherSideInOneHandedMode() {
        for (side in 0..2) {
            val (svc, root) = service(oneHand = side)
            val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
            act.setContentView(root, android.view.ViewGroup.LayoutParams(-1, -2))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            val kb = svc.keyboardForTest(); kb.keyWidthPx()
            fun ev(a: Int, x: Float, y: Float) { val t = android.os.SystemClock.uptimeMillis(); kb.onTouchEvent(android.view.MotionEvent.obtain(t, t, a, x, y, 0)) }
            for (label in listOf("/", ".")) {
                val r = kb.keys.first { it.key.label == label }.rect
                ev(0, r.centerX(), r.centerY()); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
                ev(2, r.centerX() + 4, r.centerY() + 5); ev(1, r.centerX() + 5, r.centerY() + 3)
            }
            assertEquals("side $side", ",,", svc.testIc!!.getTextBeforeCursor(100, 0).toString().replace(" ", ""))
        }
    }

    @Test fun everyModeHasTheSameSaneHeight() {
        val (svc, root) = service()
        val keys = render(root, "keys")
        assertTrue("keyboard too tall: $keys", keys in 600..1100)
        for (mode in listOf("EMOJI", "TOOLS", "CLIP", "EDIT", "THEMES")) {
            svc.showContentForTest(mode)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            assertEquals("$mode height", keys, render(root, mode.lowercase()))
        }
    }

    @Test fun rashiModeAndTheImageThatIsSent() {
        val (svc, root) = service("rashi")
        svc.testIc!!.commitText("שלום לכולם, מה שלומכם היום?", 1)
        svc.refreshStrip()
        render(root, "rashi_mode")
        val t = Themes.ALL.first { it.id == "rashi" }
        val b = TextImage.bitmap(app, "שלום לכולם, מה שלומכם היום?\nשבת שלום ומבורך!", t)
        FileOutputStream(File(out, "rashi_sent_image.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun translateBar() {
        val (svc, root) = service()
        app.getSharedPreferences("settings", 0).edit().putBoolean("ai_enabled", true).putString("ai_provider", AiProvider.GEMINI)
            .putString("translate_ok_for", AiProvider.GEMINI).commit()
        svc.aiForTest().testKey = "k"
        svc.translator = { t, _, done -> done(if (t.startsWith("שלום")) "Hello, how are you?" else t, null) }
        svc.toggleTranslateForTest()
        val kb = svc.keyboardForTest()
        for (c in "שלום מה שלומך") svc.onKey(if (c == ' ') kb.layout.rows.flatMap { it.keys }.first { it.code == Codes.SPACE }
            else kb.layout.rows.flatMap { it.keys }.first { it.kind == KeyKind.CHAR && it.label == c.toString() })
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1500))
        render(root, "translate_bar")
        assertEquals("Hello, how are you?", svc.testIc!!.getTextBeforeCursor(100, 0).toString())
    }

    @Test fun clipboardPanelWithScreenshots() {
        val (svc, root) = service()
        app.getSharedPreferences("settings", 0).edit().putBoolean("clip_shots", true).putBoolean("clip_history", true).commit()
        val fake = object : ShotSource {
            override fun allowed() = true
            override fun recent(maxAgeMs: Long, limit: Int) = (1..3).map { Shot(android.net.Uri.parse("content://media/external/images/media/$it"), System.currentTimeMillis() - it * 60_000L, "image/png") }
            override fun thumbnail(shot: Shot, px: Int): Bitmap {
                val b = Bitmap.createBitmap(90, 195, Bitmap.Config.ARGB_8888); val c = Canvas(b)
                c.drawColor(listOf(0xFF2F6BFF, 0xFF2EB872, 0xFFFF7A3D)[shot.uri.lastPathSegment!!.toInt() - 1].toInt())
                val p = android.graphics.Paint().apply { color = 0xCCFFFFFF.toInt() }
                for (i in 0..5) c.drawRect(10f, 30f + i * 25f, 80f - (i % 3) * 15f, 42f + i * 25f, p)
                return b
            }
            override fun open(uri: android.net.Uri) = null
        }
        svc.shots = fake; svc.ioInline = true
        svc.showContentForTest("CLIP")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        render(root, "clip_screenshots")
        assertEquals(3, svc.panelForTest().elementsForTest().filterIsInstance<PanelEl.Thumb>().size)
    }

    @Test fun sephardicStamModeAndTheImageThatIsSent() {
        val (svc, root) = service("stam_sefarad")
        svc.testIc!!.commitText("שלום עליכם, שבת שלום ומבורך", 1)
        svc.refreshStrip()
        val h = render(root, "stam_sefarad_mode")
        assertTrue("normal keyboard height", h in 500..1400)
        val t = Themes.ALL.first { it.id == "stam_sefarad" }
        assertTrue(t.hasDecorativeFont)
        val b = TextImage.bitmap(app, "שלום עליכם, שבת שלום ומבורך!\nבראשית ברא אלהים את השמים ואת הארץ", t)
        FileOutputStream(File(out, "stam_sefarad_sent_image.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(b.width > 200 && b.height > 100)
    }

    @Test @Config(qualifiers = "w915dp-h412dp-land-xxhdpi")
    fun landscapeKeepsMostOfTheScreenVisible() {
        val (_, root) = service()
        root.layoutParams = android.view.ViewGroup.LayoutParams(-1, -2)
        root.measure(View.MeasureSpec.makeMeasureSpec(2745, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.AT_MOST))
        val screenH = 412 * app.resources.displayMetrics.density
        assertTrue("keyboard ${root.measuredHeight}px of $screenH", root.measuredHeight < screenH * 0.62f)
    }

    @Test fun longRashiPreviewKeepsSendButtonOnScreen() {
        val (svc, root) = service("rashi")
        svc.testIc!!.commitText("זה משפט ארוך מאוד שנכתב כדי לבדוק שהכפתור שלח לא נדחף אל מחוץ למסך גם כשיש הרבה טקסט", 1)
        svc.refreshStrip()
        render(root, "rashi_long")
        val bar = find<TopBar>(root)
        val i = bar.itemsForTest().indexOfFirst { it.label == "שלח" }
        assertTrue(bar.rectsForTest()[i].right <= bar.width + 1)
    }

    @Test fun clipboardWithLongItems() {
        val (svc, root) = service()
        val prefs = Prefs(app); prefs.clipboardHistory = true
        val ch = ClipHistory(prefs)
        ch.add("קצר"); ch.add("טקסט ארוך מאוד שהועתק מתוך הודעה בוואטסאפ ויש בו הרבה מילים כדי לבדוק שהוא נחתך יפה בתוך הכפתור ולא יוצא החוצה")
        ch.togglePin("קצר")
        svc.showContentForTest("CLIP")
        render(root, "clip_long")
    }

    @Test fun emojiSearchStrip() {
        val (svc, root) = service("blue")
        svc.onEmojiSearch()
        svc.onText("ל"); svc.onText("ב")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        render(root, "emoji_search")
        val bar = find<TopBar>(root)
        assertEquals("❤️", bar.itemsForTest().first { it.style == BarStyle.WORD }.label)
    }

    @Test fun babelLooks() {
        val tp = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 70f; color = 0xFF111111.toInt() }
        val lines = listOf("שלום עולם, מה שלומכם היום?", Babel.encode("שלום עולם, מה שלומכם היום?"), "אבגדהוזחטיכלמנסעפצקרשת", Babel.encode("אבגדהוזחטיכלמנסעפצקרשת"))
        val b = Bitmap.createBitmap(1300, 120 * lines.size + 40, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(0xFFFFFFFF.toInt())
        for ((i, l) in lines.withIndex()) {
            val sl = android.text.StaticLayout.Builder.obtain(l, 0, l.length, tp, 1260).build()
            c.save(); c.translate(20f, 20f + i * 120f); sl.draw(c); c.restore()
        }
        FileOutputStream(File(out, "babel.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun photoBackground() {
        // a colorful stand-in for a gallery photo
        val bmp = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 1200f, 900f, 0xFFFF7A3D.toInt(), 0xFF5B2A86.toInt(), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 1200f, 900f, p); p.shader = null
        p.color = 0x88FFE08A.toInt(); c.drawCircle(300f, 250f, 180f, p); c.drawCircle(950f, 650f, 260f, p)
        FileOutputStream(BgImage.file(app)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val (svc, root) = service()
        Prefs(app).bgImageOn = true
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        render(root, "photo_bg")
        svc.showContentForTest("TOOLS"); render(root, "photo_bg_tools")
        BgImage.clear(app)
    }

    @Test fun savingAPickedPhotoScalesItDown() {
        val big = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888); big.eraseColor(0xFF3366AA.toInt())
        val src = File(app.cacheDir, "picked.png"); FileOutputStream(src).use { big.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(BgImage.save(app, android.net.Uri.fromFile(src)))
        val saved = BgImage.bitmap(app)!!
        assertTrue("${saved.width}x${saved.height}", maxOf(saved.width, saved.height) <= 2000)
        BgImage.clear(app)
        assertTrue(!BgImage.exists(app))
    }

    @Test fun portraitCameraPhotoIsTurnedUpright() {
        val land = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888); land.eraseColor(0xFF884422.toInt())
        val src = File(app.cacheDir, "camera.jpg"); FileOutputStream(src).use { land.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        android.media.ExifInterface(src.path).apply { setAttribute(android.media.ExifInterface.TAG_ORIENTATION, "6"); saveAttributes() }
        assertTrue(BgImage.save(app, android.net.Uri.fromFile(src)))
        val b = BgImage.bitmap(app)!!
        assertEquals(200, b.width); assertEquals(400, b.height)
        BgImage.clear(app)
    }

    @Test fun mirroredSelfieAndHugePhoto() {
        val land = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888); land.eraseColor(0xFF884422.toInt())
        val src = File(app.cacheDir, "selfie.jpg"); FileOutputStream(src).use { land.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        android.media.ExifInterface(src.path).apply { setAttribute(android.media.ExifInterface.TAG_ORIENTATION, "5"); saveAttributes() }
        assertTrue(BgImage.save(app, android.net.Uri.fromFile(src)))
        BgImage.bitmap(app)!!.let { assertEquals(200, it.width); assertEquals(400, it.height) }
        val big = Bitmap.createBitmap(3000, 4000, Bitmap.Config.ARGB_8888); big.eraseColor(0xFF224488.toInt())
        val src2 = File(app.cacheDir, "big.jpg"); FileOutputStream(src2).use { big.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        assertTrue(BgImage.save(app, android.net.Uri.fromFile(src2)))
        BgImage.bitmap(app)!!.let { assertTrue("${it.width}x${it.height}", maxOf(it.width, it.height) <= 1600) }
        BgImage.clear(app)
    }

    @Test fun photoStaysAlignedWhenSwitchingToSymbols() {
        val bmp = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888); bmp.eraseColor(0xFF336699.toInt())
        FileOutputStream(BgImage.file(app)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val (svc, root) = service()
        Prefs(app).bgImageOn = true
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        render(root, "align_letters")
        val bar = find<TopBar>(root)
        val kb = svc.keyboardForTest()
        assertEquals(bar.height + kb.height, bar.bgTotalHeight)
        svc.onKey(kb.layout.rows.flatMap { it.keys }.first { it.code == Codes.SYMBOLS })
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        render(root, "align_symbols")
        assertEquals(bar.height + kb.height, bar.bgTotalHeight)
        BgImage.clear(app)
    }

    @Test fun numberFieldAndLightTheme() {
        val (svc, root) = service("sand_sea")
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_NUMBER }
        svc.testInfo = info
        svc.onStartInputView(info, false)
        val h = render(root, "numpad_sand")
        assertTrue(h in 500..1100)
    }
}
