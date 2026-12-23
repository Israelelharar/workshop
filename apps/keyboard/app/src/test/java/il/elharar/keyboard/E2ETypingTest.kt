package il.elharar.keyboard

import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration
import kotlin.random.Random

/**
 * End-to-end typing: real touches with finger noise on the real keys, through touch resolution and autocorrect,
 * compared with the intended sentence by word error rate (level: JVM behavior).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class E2ETypingTest {
    private val app get() = RuntimeEnvironment.getApplication()
    fun gauss(r: Random) = (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5).toFloat() * 1.4f

    /**
     * @param bias how far this user's touches systematically land from the key they mean (key units, by key x position)
     * @param warmUp sentences typed before measuring starts (the keyboard may learn the user's aim from them)
     */
    fun measure(noise: Float, autocorrect: Boolean, sentences: List<String>, he: Lexicon, next: NextWords,
        bias: (Float) -> Pair<Float, Float> = { 0f to 0f }, warmUp: List<String> = emptyList(), learn: Boolean = true): Pair<Double, Double> {
        // The keyboard of the previous run may still be writing what it learned: let it finish before deleting.
        Thread.getAllStackTraces().keys.filter { it.name == "dict-save" }.forEach { it.join(5000) }
        File(app.filesDir, "touch_aim.txt").delete(); File(app.filesDir, "user_words.txt").delete()
        app.getSharedPreferences("settings", 0).edit().clear().putInt("tips_shown", 99).putBoolean("autocorrect", autocorrect).putBoolean("number_row", true).putBoolean("incognito", !learn).commit()
        val svc = Robolectric.buildService(MyKeyboardService::class.java).create().get()
        val root = svc.onCreateInputView()
        val ic = object : BaseInputConnection(View(app), true) {
            val e: Editable = Editable.Factory.getInstance().newEditable("")
            override fun getEditable() = e
        }
        Selection.setSelection(ic.editable, 0)
        svc.testIc = ic
        svc.suggesterForTest().hebrew = he; svc.suggesterForTest().hebrewNext = next
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }
        svc.testInfo = info
        svc.onStartInputView(info, false)
        root.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2700, View.MeasureSpec.AT_MOST))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val kb = svc.keyboardForTest()
        kb.keyWidthPx()
        val centers = kb.keys.associate { it.key.label to it.rect }
        val space = kb.keys.first { it.key.code == Codes.SPACE }.rect
        val kw = kb.keyWidthPx(); val rh = centers["ש"]!!.height()
        val r = Random(7)
        val looper = shadowOf(Looper.getMainLooper())
        var t = SystemClock.uptimeMillis()
        var right = 0; var total = 0; var charsRight = 0; var chars = 0
        for ((si, sent) in (warmUp + sentences).withIndex()) {
            ic.editable.clear(); Selection.setSelection(ic.editable, 0)
            for (ch in sent) {
                val rect = if (ch == ' ') space else centers[ch.toString()] ?: continue
                val (bx, by) = bias(rect.centerX() / kw)
                val x = rect.centerX() + (if (ch == ' ') 0f else bx) * kw + gauss(r) * noise * kw * (if (ch == ' ') 3f else 1f)
                val y = rect.centerY() + by * rh + gauss(r) * noise * rh * 0.8f
                t += 90
                kb.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
                t += 40
                kb.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_UP, x, y, 0))
                looper.idleFor(Duration.ofMillis(20))
            }
            svc.onKey(kb.layout.rows.flatMap { it.keys }.first { it.code == Codes.SPACE }); looper.idleFor(Duration.ofMillis(20))
            if (si < warmUp.size) continue
            val got = ic.editable.toString().trim().split(Regex("\\s+"))
            val want = sent.trim().split(Regex("\\s+"))
            // word error rate with alignment (Levenshtein over words)
            val d = Array(want.size + 1) { IntArray(got.size + 1) }
            for (i in 0..want.size) d[i][0] = i
            for (j in 0..got.size) d[0][j] = j
            for (i in 1..want.size) for (j in 1..got.size) d[i][j] = minOf(d[i-1][j] + 1, d[i][j-1] + 1, d[i-1][j-1] + if (want[i-1] == got[j-1]) 0 else 1)
            total += want.size; right += maxOf(0, want.size - d[want.size][got.size])
            val g = got.joinToString(" "); val w = want.joinToString(" ")
            chars += w.length; charsRight += w.indices.count { it < g.length && g[it] == w[it] }
        }
        svc.onDestroy()
        return 100.0 * right / total to 100.0 * charsRight / chars
    }

    @Test fun sloppyFastTypingStillGetsMostWordsRight() {
        val he = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) }
        val next = File("src/main/assets/dict/he_next.bin").inputStream().use { NextWords.load(it, he) }
        // The same 60 lines of random common words since v3.2.0 (they used to be drawn from the word list, which has changed).
        val sentences = File("src/test/resources/random_words_he.txt").readLines()
        val (clean, _) = measure(0.25f, true, sentences, he, next)
        val (sloppy, _) = measure(0.4f, true, sentences, he, next)
        println("e2e typing: careful ${"%.1f".format(clean)}%, sloppy ${"%.1f".format(sloppy)}%")
        org.junit.Assert.assertTrue("careful typing $clean%", clean >= 97.0)
        // 27-42% before the space bar reached into 🌐 (v3.1.0), 88% before words were re-read from the touches (v3.2.0),
        // 95.6% in v3.4.0. Random words in a row: no context to go by, so this is the hard case.
        org.junit.Assert.assertTrue("sloppy typing $sloppy%", sloppy >= 93.0)
    }

    /** Everyday sentences (written for this test; the word lists and the language model were built without them). */
    private val chat = """
        היי מה קורה איך היה היום בעבודה
        אני בדרך הביתה תגיע בעוד עשר דקות
        תביא בבקשה חלב ולחם מהסופר בדרך
        לא הספקתי לענות לך הייתי בפגישה
        בוא נדבר מחר בבוקר לפני העבודה
        אמא שאלה אם אתם באים לארוחת ערב בשבת
        איזה סרט אתה רוצה לראות הערב
        שלחתי לך את התמונות מהטיול של אתמול
        אני לא בטוח שאני אוכל להגיע בזמן
        תגיד לי כשאתה יוצא מהבית
        הילדים כבר ישנים אז תכנסו בשקט
        מזל טוב ליום ההולדת שיהיה לך יום מקסים
        נראה לי שהשארתי את המפתחות אצלך
        יש פקקים נוראיים בכביש אני אאחר קצת
        תודה רבה על העזרה אתה פשוט מלך
        מתי מתחיל השיעור של הילדה מחר
        אפשר לקבוע תור לרופא ביום שלישי
        היא אמרה שהיא תתקשר אליך אחר כך
        כמה עולה הכרטיס להופעה הזאת
        אני ממש עייף היום הולך לישון מוקדם
        תשלח לי את הכתובת המדויקת בבקשה
        שכחתי את הארנק במשרד איזה באסה
        הכלב שלנו ברח שוב לשכנים
        בסדר גמור נתראה בשעה שמונה
        """.trimIndent().lines()

    @Test fun everydaySentencesAtThreeLevelsOfCare() {
        val he = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it, File("src/main/assets/dict/he_rare.bin").inputStream()) }
        val next = File("src/main/assets/dict/he_next.bin").inputStream().use { NextWords.load(it, he) }
        val got = listOf(0.25f, 0.35f, 0.45f).map { measure(it, true, chat, he, next).first }
        println("e2e chat: careful %.1f%%, hasty %.1f%%, sloppy %.1f%%".format(got[0], got[1], got[2]))
        org.junit.Assert.assertTrue("careful ${got[0]}", got[0] >= 99.0)
        org.junit.Assert.assertTrue("hasty ${got[1]}", got[1] >= 96.0)
        org.junit.Assert.assertTrue("sloppy ${got[2]}", got[2] >= 85.0)
    }

    @Test fun learnsWhereThisUsersFingersLand() {
        val he = File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it, File("src/main/assets/dict/he_rare.bin").inputStream()) }
        val next = File("src/main/assets/dict/he_next.bin").inputStream().use { NextWords.load(it, he) }
        val low: (Float) -> Pair<Float, Float> = { 0f to 0.25f }                                   // thumbs hit a quarter key low
        val out: (Float) -> Pair<Float, Float> = { x -> (if (x < 5f) -0.25f else 0.25f) to 0f }    // each hand towards its side
        val warm = chat + chat + chat
        for ((name, bias) in listOf("low" to low, "outwards" to out)) {
            val before = measure(0.3f, true, chat, he, next, bias, warm, learn = false).first
            Thread.sleep(100); org.junit.Assert.assertFalse("private mode must not learn the aim", File(app.filesDir, "touch_aim.txt").exists())
            val after = measure(0.3f, true, chat, he, next, bias, warm, learn = true).first
            println("e2e $name aim: %.1f%% -> %.1f%%".format(before, after))
            org.junit.Assert.assertTrue("$name: $before -> $after", after >= 96.0 && after >= before)
        }
        val plain = measure(0.3f, true, chat, he, next, warmUp = warm, learn = false).first
        val same = measure(0.3f, true, chat, he, next, warmUp = warm, learn = true).first
        println("e2e straight aim: %.1f%% -> %.1f%%".format(plain, same))
        org.junit.Assert.assertTrue("a user without a bias loses nothing: $plain -> $same", same >= plain - 0.7)
    }
}

/** Re-reading a word from where the finger landed (level: JVM behavior, real key geometry and word list). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class TouchDecodeTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val he by lazy { File("src/main/assets/dict/he.txt").inputStream().use { Lexicon.load(it) } }
    private val centers by lazy {
        val kb = KeyboardView(app, null)
        kb.layout = Layouts.hebrew(true)
        kb.measure(View.MeasureSpec.makeMeasureSpec(1236, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        kb.layout(0, 0, kb.measuredWidth, kb.measuredHeight)
        kb.letterCenters()
    }

    /** Touch points for [meant], with letter i moved [frac] of the way toward key [toward][i] (null = dead center). */
    private fun touches(meant: String, toward: List<Char?>, frac: Float = 0.55f) = meant.mapIndexed { i, c ->
        val a = centers[c]!!; val b = toward[i]?.let { centers[it]!! } ?: a
        GlideDecoder.Pt(a.x + (b.x - a.x) * frac, a.y + (b.y - a.y) * frac)
    }

    @Test fun twoNearMissesInOneWordAreFixed() {
        // "תודה" with ת landing just over on צ and ה just over on ב: two wrong letters - one-edit autocorrect can't
        // fix that, the touches can.
        val s = Suggester(he, Lexicon.EMPTY, UserDictionary(null))
        val pts = touches("תודה", listOf('צ', null, null, 'ב'))
        assertNull(s.suggest("צודב", "he").autocorrect)
        assertEquals("תודה", s.suggest("צודב", "he", 4, null, TouchTrace(pts, centers, "צודב")).autocorrect)
    }

    @Test fun carefullyTypedUnknownWordIsKept() {
        // A name the word list doesn't have, every key hit dead center: leave it alone.
        val s = Suggester(he, Lexicon.EMPTY, UserDictionary(null))
        val w = "זלברסקי"
        assertFalse(he.contains(w))
        assertNull(s.suggest(w, "he", 4, null, TouchTrace(touches(w, List(w.length) { null }), centers, w)).autocorrect)
    }

    @Test fun aLetterGuessedWhileTypingFallsBackToTheKeyActuallyHit() {
        // The finger hit ר (dead center) but the keyboard showed ד while typing; the word turned out to be unknown:
        // what was really typed wins.
        val s = Suggester(he, Lexicon.EMPTY, UserDictionary(null))
        val raw = "אלחרר"
        val pts = touches(raw, List(raw.length) { null })
        assertEquals(raw, s.suggest("אלחדר", "he", 4, null, TouchTrace(pts, centers, raw)).autocorrect)
    }
}
