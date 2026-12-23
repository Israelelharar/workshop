package il.elharar.keyboard

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

private val app get() = RuntimeEnvironment.getApplication()
private fun idle(ms: Long = 600) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
private fun open(section: String? = null): SettingsActivity {
    val i = Intent(app, SettingsActivity::class.java).apply { if (section != null) putExtra("section", section) }
    return Robolectric.buildActivity(SettingsActivity::class.java, i).setup().get().also { idle() }
}
private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
private fun SettingsActivity.texts() = views(screen.view).filterIsInstance<TextView>().map { it.text.toString() }
private fun SettingsActivity.tap(label: String) {
    val v = views(screen.view).filterIsInstance<TextView>().first { it.text.toString() == label }
    generateSequence<View>(v) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick(); idle()
}

private fun imeOn(enabled: Boolean, selected: Boolean) {
    val imm = app.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
    shadowOf(imm).setEnabledInputMethodInfoList(if (enabled) listOf(android.view.inputmethod.InputMethodInfo(app.packageName, "il.elharar.keyboard.MyKeyboardService", "מקלדת שלי", null)) else emptyList())
    android.provider.Settings.Secure.putString(app.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD, if (selected) "${app.packageName}/.MyKeyboardService" else "other/.Ime")
}

/** How every screen looks, light and dark, as PNG files in build/screenshots (set_*.png). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "iw-rIL-w412dp-h915dp-xxhdpi")
class SettingsRenderTest {
    private val out = File("build/screenshots").apply { mkdirs() }
    private fun png(b: Bitmap, name: String) = FileOutputStream(File(out, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    /** The window as the user sees it, with room for the status and navigation bars. */
    private fun shot(a: SettingsActivity, name: String) {
        val root = a.window.decorView
        val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(b)); png(b, name)
    }

    /** The whole page, however long. */
    private fun page(a: SettingsActivity, name: String) {
        val s = a.screen; val w = s.view.width; val extra = maxOf(0, s.body.height - s.scroll.height)
        val h = s.view.height + extra
        s.view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        s.view.layout(0, 0, w, h)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); s.view.draw(Canvas(b)); png(b, name)
    }

    private fun seed() {
        app.getSharedPreferences("settings", 0).edit().clear().putString("seen_version", "x").putInt("st_words", 12480).putInt("st_saved", 30211).putInt("st_auto", 812).putInt("st_glide", 96)
            .putInt("chk_height", 1).putInt("chk_glide", 2).putString("chkn_glide", "בוואטסאפ לא עובד").commit()
        Prefs(app).saveShortcuts(linkedMapOf("כת" to "רחוב הרצל 12, דירה 4, תל אביב", "תר" to "תודה רבה!\nשבת שלום"))
        CrashLog.clear(app)
    }

    private fun all(mode: String) {
        RuntimeEnvironment.setQualifiers(if (mode == "dark") "+night" else "+notnight")
        seed()
        shot(open(), "set_${mode}_home_top"); page(open(), "set_${mode}_home")
        for (tab in 0..3) { val a = open("look"); a.lookTab = tab; a.open(Cat.LOOK); idle(); page(a, "set_${mode}_look$tab"); if (tab > 0) shot(a, "set_${mode}_look${tab}_top") }
        for (c in Cat.values()) if (c != Cat.LOOK) { if (c == Cat.SEARCH) continue; page(open(c.id), "set_${mode}_${c.id}") }
        val s = open("search"); page(s, "set_${mode}_search"); s.query = "צילום"; s.screen.rebuild(); idle(); page(s, "set_${mode}_search_found")
    }

    /** The keyboard is on and chosen, a drawn theme is in use, there is news: what the user meets most days. */
    @Test fun everyday() {
        for (mode in listOf("light", "dark")) {
            RuntimeEnvironment.setQualifiers(if (mode == "dark") "+night" else "+notnight"); seed()
            app.getSharedPreferences("settings", 0).edit().putString("theme", Themes.ALL.firstOrNull { it.art != null }?.id ?: "sunset").putString("custom_theme", StudioColors.PALETTES[3].second.save()).commit()
            imeOn(true, true)
            shot(open(), "set_${mode}_ready")
            val st = open("studio"); st.window.decorView.let { idle() }
            (st.screen as StudioScreen).restore(StudioColors(0xFF6F7A8C.toInt(), 0xFF747F92.toInt(), 0xFF6A7488.toInt())); idle(1200)
            page(st, "set_${mode}_studio_warn")
        }
        imeOn(false, false)
    }

    /** Half way through a theme change: the new theme spreads over the old one. */
    @Test fun themeReveal() {
        RuntimeEnvironment.setQualifiers("+notnight"); seed(); imeOn(true, true)
        val a = open(); val p = views(a.screen.view).filterIsInstance<KeyboardPreview>().single()
        val before = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888).also { p.draw(Canvas(it)) }
        views(a.screen.view).first { it is ThemeCard && it.contentDescription == "חול וים" }.performClick(); idle()
        // The animation clock doesn't tick here frame by frame, so put it at the half way point by hand.
        fun set(n: String, v: Any?) = KeyboardPreview::class.java.getDeclaredField(n).apply { isAccessible = true }.set(p, v)
        set("old", before); set("reveal", 0.55f); shot(a, "set_light_reveal")
        val c = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888).also { p.draw(Canvas(it)) }
        val x = p.width / 12; assertEquals("still the old theme at the edge", before.getPixel(x, p.height / 40), c.getPixel(x, p.height / 40))
        set("old", null)
        assertTrue(p.contentDescription.contains("חול וים")); imeOn(false, false)
    }

    @Test fun landscapeAndBigText() {
        RuntimeEnvironment.setQualifiers("w915dp-h412dp-land"); seed()
        shot(open(), "set_land_home"); shot(open("look"), "set_land_look"); shot(open("typing"), "set_land_typing")
        RuntimeEnvironment.setQualifiers("w412dp-h915dp-port"); RuntimeEnvironment.setFontScale(1.3f)
        page(open(), "set_big_home"); page(open("look"), "set_big_look"); page(open("ai"), "set_big_ai"); page(open("check"), "set_big_check")
        RuntimeEnvironment.setFontScale(1f)
    }

    /** Dialogs are windows of their own. */
    @Test fun sheets() {
        for (mode in listOf("light", "dark")) {
            RuntimeEnvironment.setQualifiers(if (mode == "dark") "+night" else "+notnight"); seed()
            fun sheet(a: SettingsActivity, label: String, name: String) {
                a.tap(label)
                val v = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
                v.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.AT_MOST)); v.layout(0, 0, 1236, v.measuredHeight)
                val b = Bitmap.createBitmap(1236, v.height, Bitmap.Config.ARGB_8888); Canvas(b).let { it.drawColor(0xFF606468.toInt()); v.draw(it) }; png(b, "set_${mode}_sheet_$name")
            }
            sheet(open("shortcuts"), "קיצור חדש", "shortcut")
            val a = open("look"); a.lookTab = 1; a.screen.rebuild(); idle()
            views(a.screen.view).first { it.contentDescription == "צבע אחר" }.performClick(); idle()
            sheet(open("about"), "גופנים (OFL)", "license")
            UserDictionary(Backup.dictFile(app)).keep("שלום", null).also { }
        }
    }

    @Test fun light() = all("light")
    @Test fun dark() = all("dark")
}

/** What the settings screens do (level: JVM behavior on the real activity). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "iw-rIL-w412dp-h915dp-xxhdpi")
class SettingsBehaviorTest {
    private val sp get() = app.getSharedPreferences("settings", 0)
    private val prefs get() = Prefs(app)
    @Before fun reset() {
        sp.edit().clear().commit(); app.getSharedPreferences("secure", 0).edit().clear().commit(); CrashLog.clear(app); imeOn(false, false)
        UserDictionary(Backup.dictFile(app)).clear()
    }
    private fun toast() = org.robolectric.shadows.ShadowToast.getTextOfLatestToast()
    private fun dialog() = org.robolectric.shadows.ShadowDialog.getLatestDialog()
    private fun dialogTap(label: String) { views(dialog().window!!.decorView).filterIsInstance<TextView>().first { it.text.toString() == label }.performClick(); idle() }
    private fun SettingsActivity.row(key: String) = screen.anchors[key] ?: throw AssertionError("no row $key on ${screen.cat}")
    private fun SettingsActivity.pick(key: String, option: String) { views(row(key)).filterIsInstance<TextView>().first { it.text.toString() == option }.performClick(); idle() }

    // ---------- the map: search, sections, back ----------

    @Test fun everySearchResultLeadsToItsRow() {
        val a = open()
        for (e in SettingsIndex.ALL) {
            a.goTo(e); idle()
            assertEquals(e.title, e.cat, a.screen.cat)
            if (e.cat != Cat.STUDIO) assertNotNull("${e.title}: no row \"${e.key}\" on ${e.cat}", a.screen.anchors[e.key])
        }
        assertEquals("keys are unique", SettingsIndex.ALL.size, SettingsIndex.ALL.map { it.key }.toSet().size)
    }

    @Test fun searchUnderstandsEverydayWords() {
        fun first(q: String) = SettingsIndex.search(q).firstOrNull()?.key
        assertEquals("vibrate", first("רטט")); assertEquals("vibrate", first("ויברציה")); assertTrue(SettingsIndex.search("הרטט").map { it.key }.containsAll(listOf("vibrate", "vibrate_level")))
        assertEquals("autocorrect", first("תיקון")); assertEquals("number_row", first("מספרים")); assertEquals("number_row", first("שורת מספר"))
        assertEquals("clip_shots", first("צילום מסך")); assertEquals("ai_key", first("מפתח")); assertEquals("ai_key", first("api"))
        assertEquals("one_hand", first("יד אחת")); assertEquals("glide", first("swipe")); assertEquals("height", first("גובה"))
        assertEquals("theme", first("ערכת")); assertEquals("restore", first("שחזור")); assertEquals("font", first("פונט"))
        assertTrue("quotes and final letters don't matter", SettingsIndex.search("רש\"י").any { it.key == "font_send" } && SettingsIndex.search("סת\"ם").isNotEmpty())
        for (q in listOf("דגש", "גרש", "לחיצה ארוכה")) assertTrue(q, SettingsIndex.search(q).any { it.key == "hints" })
        for (q in listOf("פסיק", "מחשבון", "סרגל הכלים", "תאריך עברי", "אימוג'י")) assertTrue(q, SettingsIndex.search(q).any { it.key == "guide" })
        assertEquals(emptyList<Entry>(), SettingsIndex.search("קקטוסים")); assertEquals(emptyList<Entry>(), SettingsIndex.search("  "))
    }

    @Test fun typingInTheSearchBoxAndOpeningAResult() {
        val a = open(); a.open(Cat.SEARCH); idle()
        views(a.screen.view).filterIsInstance<EditText>().single().setText("שובל"); idle()
        a.tap("שובל בהחלקה")
        assertEquals(Cat.TYPING, a.screen.cat)
        a.onBackPressed(); idle()
        assertEquals("back to the results", Cat.SEARCH, a.screen.cat); assertTrue(a.texts().contains("שובל בהחלקה"))
        a.onBackPressed(); idle(); assertNull(a.screen.cat); assertFalse(a.isFinishing)
        a.onBackPressed(); assertTrue(a.isFinishing)
    }

    @Test fun keyboardLinksOpenTheRightScreen() {
        for ((s, cat) in listOf("ai" to Cat.AI, "clip" to Cat.CLIP, "theme" to Cat.LOOK, "typing" to Cat.TYPING, "words" to Cat.WORDS, "shortcuts" to Cat.SHORTCUTS,
            "voice" to Cat.FEEL, "check" to Cat.CHECK, "guide" to Cat.HELP, "faults" to Cat.HELP, "about" to Cat.ABOUT, "setup" to null, "nonsense" to null)) {
            val a = open(s); assertEquals(s, cat, a.screen.cat); assertNull("used once", a.intent.getStringExtra("section"))
        }
        // Back from a screen the keyboard opened returns to the chat; the arrow on the screen goes up to the home page.
        val a = open("ai"); a.back(); idle(); assertNull(a.screen.cat); assertFalse(a.isFinishing)
        val b = open("ai"); b.onBackPressed(); assertTrue(b.isFinishing)
    }

    @Test fun aLinkWhileSettingsAreOpenMovesToThatScreen() {
        val c = Robolectric.buildActivity(SettingsActivity::class.java).setup(); idle(); val a = c.get()
        c.pause(); c.newIntent(Intent(app, SettingsActivity::class.java).putExtra("section", "clip")); c.resume(); idle()
        assertEquals(Cat.CLIP, a.screen.cat)
    }

    @Test fun micLinkAsksForTheMicrophone() {
        val a = open("mic")
        assertEquals(Cat.FEEL, a.screen.cat)
        assertEquals(android.Manifest.permission.RECORD_AUDIO, shadowOf(a).lastRequestedPermission.requestedPermissions.single())
    }

    @Test fun turningThePhoneKeepsTheScreen() {
        val c: ActivityController<SettingsActivity> = Robolectric.buildActivity(SettingsActivity::class.java).setup(); idle()
        c.get().open(Cat.LOOK); c.get().lookTab = 2; c.get().open(Cat.STUDIO); idle()
        (c.get().screen as StudioScreen).restore(StudioColors.PALETTES[5].second); c.get().tryText = "אבג"
        c.recreate(); idle()
        val a = c.get()
        assertEquals(StudioColors.PALETTES[5].second, (a.screen as StudioScreen).colors); assertEquals("אבג", a.tryText)
        a.leave(); idle(); assertEquals(Cat.LOOK, a.screen.cat); assertEquals(2, a.lookTab); assertNotNull(a.screen.anchors["shape"])
    }

    // ---------- setup and news ----------

    @Test fun setupShowsTheNextStepAndThenAThinLine() {
        val a = open(); a.tap("פתיחת הרשימה")
        assertEquals(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS, shadowOf(a).nextStartedActivity.action)
        imeOn(true, false); a.onWindowFocusChanged(true); idle()
        assertTrue(a.texts().contains("בחירת המקלדת")); assertFalse(a.texts().contains("פתיחת הרשימה"))
        imeOn(true, true); a.onWindowFocusChanged(true); idle()
        assertTrue(a.texts().contains("המקלדת פעילה")); assertFalse(a.texts().contains("בחירת המקלדת"))
    }

    @Test fun whatsNewIsShownOnceButStaysReachable() {
        val a = open(); a.tap("מה חדש בגרסה ${a.version()}")
        assertEquals(Cat.NEW, a.screen.cat); for (l in HelpData.WHATS_NEW) assertTrue(a.texts().contains(l))
        a.tap("מעולה"); assertNull(a.screen.cat); assertFalse(a.texts().any { it.startsWith("מה חדש בגרסה") })
        a.open(Cat.ABOUT); idle(); a.tap("מה חדש"); assertEquals(Cat.NEW, a.screen.cat)
    }

    // ---------- every setting ----------

    @Test fun everySwitchSavesItsSetting() {
        val a = open()
        val all: List<Pair<String, () -> Boolean>> = listOf("art" to { prefs.artOn }, "borderless" to { prefs.borderless }, "hints" to { prefs.keyHints }, "popup" to { prefs.popupPreview },
            "animations" to { prefs.animations }, "font_send" to { prefs.fontSend }, "number_row" to { prefs.numberRow }, "glide" to { prefs.glide }, "trail" to { prefs.glideTrail },
            "space_swipe" to { prefs.spaceSwipeLang }, "double_space" to { prefs.doubleSpacePeriod }, "auto_cap" to { prefs.autoCap }, "suggestions" to { prefs.suggestions },
            "autocorrect" to { prefs.autocorrect }, "learn" to { prefs.learnWords }, "dict" to { prefs.builtinDict }, "incognito" to { prefs.incognito }, "vibrate" to { prefs.vibrate },
            "sound" to { prefs.sound }, "clip_history" to { prefs.clipboardHistory })
        for ((key, get) in all) {
            a.goTo(SettingsIndex.ALL.first { it.key == key }); idle()
            val row = a.row(key) as SwitchRow; val before = get()
            assertEquals("$key shows the saved value", before, row.checked)
            row.performClick(); assertEquals(key, !before, get()); assertEquals(key, !before, row.checked)
            row.performClick(); assertEquals(key, before, get())
        }
    }

    @Test fun theToolbarIsArrangedWithItsArrows() {
        val a = open("bar")
        fun btn(d: String) = views(a.screen.view).first { it.contentDescription?.toString() == d }
        btn("אימוג'י: להזיז למטה").performClick(); idle()
        assertEquals(listOf("clipboard", "emoji", "mic"), Toolbar.shown(prefs.toolbar).take(3))
        assertFalse("the first can't go up", btn("לוח הדבקה: להזיז למעלה").isEnabled)
        btn("ערכת נושא").performClick(); idle(); assertEquals(listOf("palette"), Toolbar.hidden(prefs.toolbar))
        btn("כלים ובינה מלאכותית, תמיד מוצג").performClick(); idle(); assertFalse("ai" in Toolbar.hidden(prefs.toolbar))
        btn("ערכת נושא").performClick(); idle(); assertEquals("palette", Toolbar.shown(prefs.toolbar).last())
        views(a.screen.view).filterIsInstance<TextView>().first { it.text.toString() == "חזרה לסדר הרגיל" }.performClick(); idle(); assertEquals("", prefs.toolbar)
    }

    @Test fun largeAndClearIsOneTap() {
        val a = open("access")
        (a.row("easy") as SwitchRow).performClick(); idle(); assertTrue(prefs.easy && prefs.contrast)
        assertTrue("the other rows show it", (a.row("contrast") as SwitchRow).checked && (a.row("bold") as SwitchRow).checked)
        (a.row("easy") as SwitchRow).performClick(); idle(); assertFalse(prefs.contrast)
        for ((k, get) in listOf<Pair<String, () -> Boolean>>("contrast" to { prefs.contrast }, "bold" to { prefs.boldLabels }, "big_strip" to { prefs.bigStrip })) { a.row(k).performClick(); assertTrue(k, get()) }
        assertEquals("access", SettingsIndex.search("נגישות").first().cat.id)
    }

    @Test fun everyChoiceSavesItsSetting() {
        val a = open()
        fun check(key: String, option: String, get: () -> Any, want: Any) { a.goTo(SettingsIndex.ALL.first { it.key == key }); idle(); a.pick(key, option); assertEquals(key, want, get()) }
        check("delete_pos", "בשורה השלישית", { prefs.deleteTop }, false); check("delete_pos", "בשורה העליונה", { prefs.deleteTop }, true)
        check("long_press", "ארוך", { prefs.longPressMs }, 450); check("vibrate_level", "חזק", { prefs.vibrateLevel }, 3)
        check("label_size", "גדול", { prefs.labelSizePct }, 115); check("one_hand", "שמאל", { prefs.oneHand }, 2); check("one_hand", "כבוי", { prefs.oneHand }, 0)
        check("translate", "עברית", { prefs.translateTarget }, "he"); check("ai_provider", "Groq / OpenAI", { prefs.aiProvider }, AiProvider.OPENAI)
    }

    private fun slider(a: SettingsActivity, key: String) = views(a.row(key)).filterIsInstance<SliderView>().single()
    private fun touch(v: View, action: Int, x: Float) = v.onTouchEvent(android.view.MotionEvent.obtain(0, 0, action, x, v.height / 2f, 0))

    @Test fun slidersSaveAndRunRightToLeft() {
        val a = open(); a.goTo(SettingsIndex.ALL.first { it.key == "height" }); idle()
        val s = slider(a, "height"); assertEquals(100, s.value)
        touch(s, android.view.MotionEvent.ACTION_DOWN, s.width / 2f); touch(s, android.view.MotionEvent.ACTION_MOVE, 5f)
        assertEquals("the left end is the most", 130, s.value); assertEquals("saved only when the finger lifts", 100, prefs.heightPercent)
        touch(s, android.view.MotionEvent.ACTION_UP, 5f); assertEquals(130, prefs.heightPercent)
        // A page scroll that begins on a slider leaves it alone.
        touch(s, android.view.MotionEvent.ACTION_DOWN, s.width / 2f); touch(s, android.view.MotionEvent.ACTION_CANCEL, s.width / 2f); assertEquals(130, prefs.heightPercent)
        a.goTo(SettingsIndex.ALL.first { it.key == "volume" }); idle()
        slider(a, "volume").performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null); assertEquals(55, prefs.soundVolume)
    }

    @Test fun dayAndNightThemesAccentShapeAndFont() {
        val a = open("theme")
        fun card(l: String) = views(a.screen.view).first { (it is ThemeCard || it is SampleCard || it is ColorDot) && it.contentDescription == l }
        val (one, two) = Themes.ALL.filter { it.id == "coffee" || it.id == "forest" }
        card(one.name).performClick(); assertEquals(one.id, prefs.themeId); assertTrue(card(one.name).isSelected)
        a.tap("לילה"); assertTrue("night starts as the day theme", card("כמו ביום").isSelected)
        card(two.name).performClick(); assertEquals(two.id, prefs.nightThemeId); assertEquals("day is untouched", one.id, prefs.themeId)
        card("כמו ביום").performClick(); assertEquals("", prefs.nightThemeId)
        a.tap("צבעים"); card("ורוד").performClick(); assertEquals(0xFFFF5FA2.toInt(), prefs.accentColor)
        card("הצבע של הערכה").performClick(); assertEquals(0, prefs.accentColor)
        a.tap("מקשים"); card("עגול").performClick(); assertEquals("round", prefs.keyShape)
        val f = KeyFonts.ALL.last(); card(f.name).performClick(); assertEquals(f.id, prefs.keyFont)
    }

    @Test @Config(qualifiers = "+night") fun homeStripChangesTheThemeThatIsOnScreen() {
        prefs.themeId = "light"; prefs.nightThemeId = "coffee"
        val a = open(); assertEquals("coffee", a.theme().id)
        views(a.screen.view).first { it is ThemeCard && it.contentDescription == "יער לילה" }.performClick()
        assertEquals("forest", prefs.nightThemeId); assertEquals("light", prefs.themeId)
    }

    // ---------- private things ----------

    private fun fakeKey(provider: String) = app.getSharedPreferences("secure", 0).edit().putString(SecureStore.keyName(provider), "x:y").commit()

    @Test fun aiStaysOffWithoutAKey() {
        val a = open("ai"); val row = a.row("ai_on") as SwitchRow
        row.performClick(); assertFalse(prefs.aiEnabled); assertFalse(row.checked)
        fakeKey(AiProvider.GEMINI); a.screen.rebuild(); (a.row("ai_on") as SwitchRow).performClick(); assertTrue(prefs.aiEnabled)
        a.pick("ai_provider", "Groq / OpenAI"); assertEquals(AiProvider.OPENAI, prefs.aiProvider); assertFalse("no key for the new provider", prefs.aiEnabled)
        a.pick("ai_provider", "Gemini"); (a.row("ai_on") as SwitchRow).performClick(); assertTrue(prefs.aiEnabled)
        a.tap("מחיקה"); assertFalse(prefs.aiEnabled); assertFalse(SecureStore(app).has(SecureStore.keyName(AiProvider.GEMINI)))
    }

    @Test fun everyProviderOffersRecommendedModels() {
        val a = open("ai")
        fun row(m: AiModel) = views(a.screen.view).first { it.contentDescription == "${m.name}. ${m.note}" }
        for ((label, list, get) in listOf(Triple("Claude", AiModels.CLAUDE) { prefs.claudeModel }, Triple("Gemini", AiModels.GEMINI) { prefs.geminiModel }, Triple("Groq / OpenAI", AiModels.GROQ) { prefs.openaiModel })) {
            a.pick("ai_provider", label); idle()
            assertEquals("the first is the default", list[0].id, get())
            for (m in list.reversed()) { row(m).performClick(); idle(); assertEquals(m.id, get()) }
        }
        prefs.aiProvider = AiProvider.CLAUDE; prefs.claudeModel = "claude-something"; a.screen.rebuild(); idle()
        assertTrue("a model of the user's own is shown", a.texts().contains("claude-something"))
        prefs.aiProvider = AiProvider.OPENAI; prefs.openaiBaseUrl = "https://example.com/v1"; a.screen.rebuild(); idle()
        assertFalse("another server: no guesses", a.texts().contains(AiModels.GROQ[0].name))
    }

    /** The phone's key store, in memory (Robolectric has none). */
    class FakeKeyStore : java.security.KeyStoreSpi() {
        override fun engineLoad(i: java.io.InputStream?, p: CharArray?) {}
        override fun engineGetEntry(a: String, p: java.security.KeyStore.ProtectionParameter?) = java.security.KeyStore.SecretKeyEntry(javax.crypto.spec.SecretKeySpec(ByteArray(32) { 7 }, "AES"))
        override fun engineGetKey(a: String, p: CharArray?): java.security.Key? = null
        override fun engineGetCertificateChain(a: String): Array<java.security.cert.Certificate>? = null
        override fun engineGetCertificate(a: String): java.security.cert.Certificate? = null
        override fun engineGetCreationDate(a: String): java.util.Date? = null
        override fun engineSetKeyEntry(a: String, k: java.security.Key, p: CharArray?, c: Array<java.security.cert.Certificate>?) {}
        override fun engineSetKeyEntry(a: String, k: ByteArray, c: Array<java.security.cert.Certificate>?) {}
        override fun engineSetCertificateEntry(a: String, c: java.security.cert.Certificate) {}
        override fun engineDeleteEntry(a: String) {}
        override fun engineAliases(): java.util.Enumeration<String> = java.util.Collections.emptyEnumeration()
        override fun engineContainsAlias(a: String) = true
        override fun engineSize() = 1
        override fun engineIsKeyEntry(a: String) = true
        override fun engineIsCertificateEntry(a: String) = false
        override fun engineGetCertificateAlias(c: java.security.cert.Certificate): String? = null
        override fun engineStore(o: java.io.OutputStream?, p: CharArray?) {}
    }
    @Suppress("DEPRECATION") class FakeProvider : java.security.Provider("AndroidKeyStore", 1.0, "test") { init { put("KeyStore.AndroidKeyStore", FakeKeyStore::class.java.name) } }

    @Test fun theFirstKeyOffersToTurnTheAiOnAndTestsIt() {
        java.security.Security.addProvider(FakeProvider())
        try { FakeAiServer().use { srv ->
            val a = open("ai"); (a.screen as AiScreen).prepareClient = { it.geminiBase = srv.base }
            fun paste(k: String) { views(a.row("ai_key")).filterIsInstance<EditText>().single().setText(k); a.tap("שמירת מפתח") }
            fun press(label: String) { views(dialog().window!!.decorView).filterIsInstance<TextView>().first { it.text.toString() == label }.let { v -> generateSequence<View>(v) { it.parent as? View }.first { it.hasOnClickListeners() } }.performClick(); idle(50) }
            // Under the wrong provider, with an invisible direction mark and a line break from the copied message.
            a.pick("ai_provider", "Groq / OpenAI")
            paste("\u200FAQ.Ab8RN6-secret_key\n")
            assertEquals(AiProvider.GEMINI, prefs.aiProvider)
            assertEquals("AQ.Ab8RN6-secret_key", SecureStore(app).get(SecureStore.keyName(AiProvider.GEMINI)))
            assertFalse("saving a key is not a consent", prefs.aiEnabled); assertTrue(dialog().isShowing)
            press("לא עכשיו"); assertFalse(prefs.aiEnabled); assertEquals("nothing was sent", 0, srv.requests)
            srv.reply = """{"candidates":[{"content":{"parts":[{"text":"OK"}]}}]}"""
            paste("AQ.Ab8RN6-secret_key"); press("הדלקה ובדיקה")
            assertTrue(prefs.aiEnabled)
            val end = System.currentTimeMillis() + 5000
            while (toast()?.contains("עובד") != true && System.currentTimeMillis() < end) { idle(50); Thread.sleep(10) }
            assertTrue(toast(), toast()!!.contains("✓")); assertEquals(1, srv.requests); assertEquals("AQ.Ab8RN6-secret_key", srv.googKey)
            // Another company's key is not kept as a Claude key: it would be sent to Anthropic.
            a.pick("ai_provider", "Claude"); paste("sk-proj-0123456789")
            assertFalse(SecureStore(app).has(SecureStore.keyName(AiProvider.CLAUDE))); assertTrue(toast()!!.contains("sk-ant"))
        } } finally { java.security.Security.removeProvider("AndroidKeyStore") }
    }

    @Test fun theKeyFieldIsHiddenAndNeverKept() {
        val a = open("ai"); val e = views(a.row("ai_key")).filterIsInstance<EditText>().single()
        assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD, e.inputType and android.text.InputType.TYPE_MASK_VARIATION)
        assertFalse("not written to the saved state", e.isSaveEnabled); assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO, e.importantForAutofill)
        e.setText("short"); a.tap("שמירת מפתח"); assertEquals("המפתח קצר מדי", toast())
        e.setText("a-half-typed-secret-key"); a.screen.returned(); assertEquals("coming back keeps it", "a-half-typed-secret-key", e.text.toString())
        assertFalse("never in the settings or the report", sp.all.values.any { it.toString().contains("secret") } || a.report().contains("secret"))
    }

    @Test fun aiFieldsAreSavedWhenLeaving() {
        val a = open("ai")
        fun type(key: String, s: String) = views(a.row(key)).filterIsInstance<EditText>().last().let { it.requestFocus(); it.setText(s) }
        type("ai_model", "gemini-x"); type("style", "קצר"); a.back(); idle()
        assertEquals("gemini-x", prefs.geminiModel); assertEquals("קצר", prefs.styleProfile)
    }

    @Test fun screenshotsTurnOnOnlyWithPermission() {
        val a = open("clip"); (a.row("clip_shots") as SwitchRow).performClick()
        assertFalse("not before access is given", prefs.clipScreenshots || (a.row("clip_shots") as SwitchRow).checked)
        assertEquals(Screenshots.permission(), shadowOf(a).lastRequestedPermission.requestedPermissions.single())
        a.onRequestPermissionsResult(SettingsActivity.REQ_PHOTOS, arrayOf(Screenshots.permission()), intArrayOf(-1)); assertFalse(prefs.clipScreenshots)
        shadowOf(app).grantPermissions(Screenshots.permission())
        a.onRequestPermissionsResult(SettingsActivity.REQ_PHOTOS, arrayOf(Screenshots.permission()), intArrayOf(0)); idle()
        assertTrue(prefs.clipScreenshots && (a.row("clip_shots") as SwitchRow).checked)
        shadowOf(app).denyPermissions(Screenshots.permission())
    }

    @Test fun clipboardHistoryCanBeCleared() {
        ClipHistory(prefs).add("אבג"); val a = open("clip"); assertTrue(a.texts().contains("העתקה אחת שמורה"))
        a.tap("ניקוי ההיסטוריה"); assertEquals(0, ClipHistory(prefs).all().size); assertTrue(a.texts().contains("ההיסטוריה ריקה"))
    }

    @Test fun pinnedCopiesAreClearedOnlyAfterAYes() {
        val h = ClipHistory(prefs); h.add("כתובת"); h.togglePin("כתובת"); h.add("סתם")
        val a = open("clip"); a.tap("ניקוי ההיסטוריה"); assertEquals("asks first", 2, ClipHistory(prefs).all().size)
        dialogTap("ביטול"); assertEquals(2, ClipHistory(prefs).all().size)
        a.tap("ניקוי ההיסטוריה"); dialogTap("מחיקת הכל"); assertEquals(0, ClipHistory(prefs).all().size); assertTrue(a.texts().contains("ההיסטוריה ריקה"))
    }

    // ---------- shortcuts, words, backup, help ----------

    @Test fun shortcutsCanBeAddedEditedAndRemoved() {
        val a = open("shortcuts"); a.tap("קיצור חדש")
        fun fields() = views(dialog().window!!.decorView).filterIsInstance<EditText>()
        fields()[0].setText("שני מילים"); fields()[1].setText("x"); dialogTap("שמירה"); assertTrue("stays open to fix it", dialog().isShowing); assertTrue(prefs.shortcuts().isEmpty())
        fields()[0].setText("כת"); fields()[1].setText("הרצל 12\nתל אביב"); dialogTap("שמירה"); assertFalse(dialog().isShowing)
        assertEquals(mapOf("כת" to "הרצל 12\nתל אביב"), prefs.shortcuts())
        a.tap("כת"); fields()[0].setText("בית"); dialogTap("שמירה"); assertEquals(mapOf("בית" to "הרצל 12\nתל אביב"), prefs.shortcuts())
        views(a.screen.view).first { it.contentDescription == "מחיקת הקיצור בית" }.performClick(); assertTrue(prefs.shortcuts().isEmpty())
    }

    @Test fun learnedWordsAreDeletedOnlyAfterAYes() {
        UserDictionary(Backup.dictFile(app)).apply { keep("בדיקונת", null); save(force = true) }
        val a = open("shortcuts"); a.tap("מחיקת כל המילים"); dialogTap("ביטול"); assertEquals(1, UserDictionary(Backup.dictFile(app)).size())
        a.tap("מחיקת כל המילים"); dialogTap("מחיקה"); assertEquals(0, UserDictionary(Backup.dictFile(app)).size())
    }

    @Test fun backupIsSharedAndRestored() {
        prefs.saveShortcuts(mapOf("כת" to "כתובת")); val a = open("backup"); a.tap("גיבוי ושיתוף")
        @Suppress("DEPRECATION") val text = shadowOf(a).nextStartedActivity.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.getStringExtra(Intent.EXTRA_TEXT)!!
        assertTrue(text.startsWith(Backup.HEADER)); prefs.saveShortcuts(emptyMap())
        val cm = app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("", "סתם טקסט")); a.tap("שחזור מההעתקה"); assertTrue(prefs.shortcuts().isEmpty())
        cm.setPrimaryClip(android.content.ClipData.newPlainText("", text)); a.tap("שחזור מההעתקה"); assertEquals(mapOf("כת" to "כתובת"), prefs.shortcuts())
    }

    @Test fun checklistMarksNotesAndReset() {
        val a = open("check"); val (id, title, _) = HelpData.CHECKS[2]
        fun mark(s: String) = views(a.screen.view).first { it.contentDescription == "$title: $s" }
        mark("עובד").performClick(); assertEquals(1, sp.getInt("chk_$id", 0))
        mark("לא עובד").performClick(); assertEquals(2, sp.getInt("chk_$id", 0)); idle()
        views(dialog().window!!.decorView).filterIsInstance<EditText>().single().setText("נופלות אותיות"); dialogTap("שמירה")
        assertTrue(a.texts().contains("הערה: נופלות אותיות")); assertTrue(a.report().contains("✗ $title — נופלות אותיות"))
        a.tap("העתקת דוח")
        val cm = app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        assertEquals(a.report(), cm.primaryClip!!.getItemAt(0).text.toString())
        a.tap("איפוס הסימונים"); assertEquals(0, sp.getInt("chk_$id", 0)); assertNull(sp.getString("chkn_$id", null))
    }

    @Test fun faultsAreShownCopiedAndCleared() {
        CrashLog.record(app, IllegalStateException("boom"), "key"); val a = open("faults"); assertTrue(a.texts().contains("תקלה אחת"))
        a.tap("ניקוי"); assertEquals("", CrashLog.read(app)); assertTrue(a.texts().contains("לא נרשמו תקלות"))
    }

    @Test fun everyBundledLicenseIsListed() {
        val a = open("about")
        for (f in app.assets.list("licenses")!!) assertTrue(f, a.texts().contains(HelpData.LICENSE_NAMES[f] ?: f.substringBeforeLast('.')))
    }

    // ---------- theme studio ----------

    @Test fun studioSavesTheThemeAndUsesIt() {
        prefs.accentColor = 0xFFFF5FA2.toInt(); prefs.bgImageOn = true
        val a = open("theme"); views(a.screen.view).first { it.contentDescription == "ערכה משלי" }.performClick(); idle()
        val s = a.screen as StudioScreen; val p = StudioColors.PALETTES[3]
        views(s.view).first { it is ThemeCard && it.contentDescription == p.first }.performClick(); idle()
        a.onBackPressed(); assertEquals("asks before throwing it away", Cat.STUDIO, a.screen.cat); assertTrue(dialog().isShowing); dialogTap("שמירה")
        assertEquals(p.second.save(), prefs.customTheme); assertEquals("custom", prefs.themeId); assertEquals(0, prefs.accentColor); assertFalse(prefs.bgImageOn)
        assertEquals(Cat.LOOK, a.screen.cat); assertEquals(p.second.accent, a.theme().accent)
        assertTrue(views(a.screen.view).first { it is ThemeCard && it.contentDescription == a.theme().name }.isSelected)
    }

    @Test fun studioHexCodesAndThePicker() {
        assertEquals(0xFF2459E6.toInt(), parseHex(" #2459e6 ")); assertNull(parseHex("#12345")); assertNull(parseHex("#GGGGGG")); assertEquals("#0B1026", hexOf(0xFF0B1026.toInt()))
        val a = open("studio"); val s = a.screen as StudioScreen
        val hex = views(s.view).filterIsInstance<EditText>().single(); hex.requestFocus(); hex.setText("#FF0000")
        assertEquals(0xFFFF0000.toInt(), s.colors.bg)
        val v = views(s.view).filterIsInstance<HsvPicker>().single()
        v.onTouchEvent(android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_DOWN, 1f, 1f, 0)); assertEquals("top left corner is white", 0xFFFFFFFF.toInt(), s.colors.bg)
        assertEquals("#FFFFFF", hex.text.toString())
        v.set(0xFF808080.toInt()); assertEquals(0xFF808080.toInt(), v.color)
    }

    @Test fun surprisesAndPalettesAreAlwaysReadable() {
        for (i in 0 until 400) { val c = StudioColors.surprise(kotlin.random.Random(i)); assertEquals("seed $i $c", emptyList<Any>(), c.problems()) }
        for ((n, c) in StudioColors.PALETTES) assertEquals(n, emptyList<Any>(), c.problems())
        assertEquals(400, (0 until 400).map { StudioColors.surprise(kotlin.random.Random(it)) }.toSet().size)
    }

    @Test fun fixRemovesEveryProblem() {
        val r = kotlin.random.Random(7); fun c() = r.nextInt() or 0xFF000000.toInt()
        var bad = 0
        repeat(600) { val k = c(); val s = if (it % 3 == 0) StudioColors(k, k, k) else StudioColors(c(), c(), c()); if (s.problems().isNotEmpty()) bad++
            assertEquals("$s", emptyList<Any>(), s.fixed().problems()) }
        assertTrue(bad > 200)
        val fine = StudioColors.PALETTES[1].second; assertEquals("nothing to fix, nothing changes", fine, fine.fixed())
    }

    // ---------- comfort ----------

    @Test fun everythingTappableIsBigEnoughAndHasAName() {
        prefs.saveShortcuts(mapOf("כת" to "כתובת")); UserDictionary(Backup.dictFile(app)).keep("מילה", null)
        sp.edit().putInt("chk_glide", 2).putString("chkn_glide", "לא עובד").commit() // a note on the checklist opens it again
        val dp = app.resources.displayMetrics.density
        for (c in listOf<Cat?>(null) + Cat.values()) for (tab in if (c == Cat.LOOK) 0..3 else 0..0) {
            val a = open(); a.lookTab = tab; if (c != null) a.open(c); idle()
            for (v in views(a.screen.view)) if (v.isClickable && v.hasOnClickListeners() && v.isShown) {
                val words = v.contentDescription ?: views(v).filterIsInstance<TextView>().joinToString(" ") { it.text }
                assertTrue("$c/$tab: ${v.javaClass.simpleName} has no name", words.isNotBlank())
                assertTrue("$c/$tab: \"$words\" is ${v.width / dp} x ${v.height / dp} dp", v.height >= 47.5f * dp && v.width >= 47.5f * dp)
            }
        }
    }

    @Test @Config(sdk = [34]) fun contentStaysClearOfTheBarsAndTheKeyboard() {
        val a = open("words"); val root = a.screen.view.parent as View
        fun dispatch(ime: Int) = root.dispatchApplyWindowInsets(android.view.WindowInsets.Builder()
            .setInsets(android.view.WindowInsets.Type.statusBars(), android.graphics.Insets.of(0, 90, 0, 0))
            .setInsets(android.view.WindowInsets.Type.navigationBars(), android.graphics.Insets.of(0, 0, 0, 72))
            .setInsets(android.view.WindowInsets.Type.ime(), android.graphics.Insets.of(0, 0, 0, ime)).build())
        dispatch(0); assertEquals(90, root.paddingTop); assertEquals(0, root.paddingBottom); assertEquals("scrolls under the navigation bar", 72, a.screen.scroll.paddingBottom)
        dispatch(900); assertEquals("above the open keyboard", 900, root.paddingBottom); assertEquals(0, a.screen.scroll.paddingBottom)
        dispatch(0); a.open(Cat.CLIP); idle(); assertEquals("also on the next screen", 72, a.screen.scroll.paddingBottom)
    }

    @Test fun textColorsAreReadable() {
        for (q in listOf("+notnight", "+night")) {
            RuntimeEnvironment.setQualifiers(q); val u = Ui(app)
            for ((n, f, b) in listOf(Triple("text", u.text, u.card), Triple("sub/card", u.sub, u.card), Triple("sub/bg", u.sub, u.bg), Triple("sub/field", u.sub, u.field), Triple("accent", u.accent, u.card),
                Triple("accent/soft", u.accent, u.soft), Triple("onAccent", u.onAccent, u.accent), Triple("ok", u.ok, u.okSoft), Triple("ok/bg", u.ok, u.bg), Triple("warn", u.warn, u.warnSoft),
                Triple("danger", u.danger, u.dangerSoft), Triple("danger/card", u.danger, u.card)))
                assertTrue("$q $n ${Contrast.ratio(f, b)}", Contrast.ratio(f, b) >= 4.5)
        }
    }
}

/** Every screen opens on the oldest supported Android (8.0) and on Android 11. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 30])
class SettingsOldAndroidTest {
    @Test fun everyScreenOpens() {
        val a = open()
        for (c in Cat.values()) { a.open(c); idle(); assertEquals(c, a.screen.cat) }
        for (t in 0..3) { a.lookTab = t; a.open(Cat.LOOK); idle() }
        while (!a.isFinishing) { a.onBackPressed(); idle() }
    }
}
