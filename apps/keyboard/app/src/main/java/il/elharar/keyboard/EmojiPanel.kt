package il.elharar.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.accessibility.AccessibilityNodeProvider
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

class EmojiData(
    val groups: List<Pair<String, List<Pair<String, String>>>>,
    /** Base emoji -> its 5 skin-tone versions (light ... dark), from Unicode's emoji-test data. */
    val tones: Map<String, List<String>> = emptyMap(),
) {
    /** The names as " lower case words ", so a word can be looked for from its first letter. */
    private val names by lazy { groups.flatMap { it.second }.map { (e, n) -> e to " " + n.lowercase().replace(NOT_WORD, " ").trim() + " " } }

    /** Emoji for an English name or a Hebrew word, the closest first. */
    fun search(q: String, limit: Int = 40): List<String> {
        val query = q.trim().lowercase()
        if (query.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        fun add(term: String) {
            if (out.size >= limit) return
            // A name word may go on after the term ("smil" finds "smiling"), unless it ends with a dot: "car." is not "carrot".
            val t = " " + if (term.endsWith(".")) term.dropLast(1) + " " else term
            val hits = names.filter { it.second.contains(t) }
            hits.forEach { if (it.second.trim() == t.trim()) out += it.first }
            hits.forEach { out += it.first }
        }
        HE_KEYWORDS[query]?.forEach(::add)
        for ((k, terms) in HE_KEYWORDS) if (k != query && k.startsWith(query)) terms.forEach(::add)
        if (query[0] !in 'א'..'ת') query.replace(NOT_WORD, " ").trim().let { if (it.isNotEmpty()) add(it) }
        // "לבבי", "פרחוני": the longest known word it starts with.
        else if (out.isEmpty()) HE_KEYWORDS.keys.filter { it.length > 1 && query.startsWith(it) }.maxByOrNull { it.length }?.let { HE_KEYWORDS.getValue(it).forEach(::add) }
        return out.take(limit)
    }

    companion object {
        /** Group -> [Icons] name in the category bar. */
        val GROUP_ICONS = linkedMapOf(
            "Smileys & Emotion" to "emoji", "People & Body" to "people", "Animals & Nature" to "nature", "Food & Drink" to "food",
            "Travel & Places" to "travel", "Activities" to "activity", "Objects" to "objects", "Symbols" to "heart", "Flags" to "flag",
        )
        val GROUP_NAMES = mapOf(
            "Recent" to "אחרונים", "Most" to "הנפוצים שלי", "Smileys & Emotion" to "פרצופים ורגשות", "People & Body" to "אנשים", "Animals & Nature" to "חיות וטבע",
            "Food & Drink" to "אוכל ושתייה", "Travel & Places" to "מקומות ונסיעות", "Activities" to "פעילויות", "Objects" to "חפצים",
            "Symbols" to "סמלים", "Flags" to "דגלים",
        )
        private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

        /** Hebrew search words -> starts of words in the Unicode names ("car." = the whole word), the best ones first. */
        val HE_KEYWORDS: Map<String, List<String>> by lazy {
            HE_WORDS.trim().lines().flatMap { l ->
                val (words, terms) = l.split(':')
                words.split(',').map { it.trim() to terms.split(',').map { t -> t.trim() } }
            }.toMap()
        }
        private const val HE_WORDS = """
לב, לבבות: red heart, heart
אהבה, אוהב, אוהבת, אהוב: heart, kiss, love you
צחוק, צוחק, צוחקת, מצחיק, חחח: tears of joy, laughing, grinning
חיוך, מחייך, מחייכת, שמח, שמחה: smil, grin, beaming, partying
בכי, בוכה, דמעה, דמעות: crying, tears, with tear.
עצוב, עצובה, עצב: sad, frown, pensive, disappointed, crying
כועס, כועסת, כעס, עצבני: angry, enraged, pouting, steam from
עייף, עייפה, שינה, ישן, ישנה, לילה טוב: sleep, zzz, yawning, tired, weary, bed.
פחד, מפחד, מפחיד: fear, scream, anxious, ghost
הלם, מופתע, וואו: astonished, scream, open mouth, exploding head, star struck
מבולבל, בלבול: confused, dizzy, spiral eyes, woozy
חשיבה, חושב, חושבת: thinking, thought
מתבייש, מתביישת, בושה: flushed, hand over mouth, see no evil
קריצה, קורץ: wink
נשיקה, נשיקות: kiss, blowing a kiss
חיבוק, חיבוקים: open hands, people hugging
מגניב: sunglasses, cool.
משוגע: zany, exploding head, woozy
חולה, מחלה, חום: thermometer, medical mask, sneezing, nauseated, vomiting, head bandage, pill
קורונה: medical mask, microbe
בריאות, רופא, רופאה: health worker, stethoscope, pill, hospital, syringe, ambulance
תרופה, כדור: pill, ball.
חם, חמה: hot face, sun, fire.
קר, קרה: cold face, snow, ice.
שקט: shushing, zipper mouth, muted
שטן: horns
קקי: poo.
רוח: wind., ghost, dashing away
רוח רפאים: ghost
גולגולת, מוות: skull., coffin, headstone
ליצן: clown
רובוט: robot
חייזר: alien
כן: thumbs up, check mark, ok.
לא: cross mark, thumbs down, prohibited, gesturing no
אגודל, לייק: thumbs
אוקיי, אוקי, בסדר: ok., thumbs up
תודה, בבקשה: folded hands, bouquet, heart
תפילה, מתפלל: folded hands, synagogue, star of david, menorah
כפיים, כל הכבוד: clapping, raising hands, trophy, thumbs up
יד, ידיים: hand., hands., waving, fist, finger
אצבע: finger, index
אצבעות: crossed fingers, finger
אגרוף: fist, boxing
שלום, היי, ביי, להתראות: waving, dove, peace
שריר, חזק, חזקה, כוח: biceps, lifting weights
בהצלחה: crossed fingers, four leaf clover, flexed biceps
מזל: four leaf clover, crossed fingers, hamsa
עין הרע, חמסה: nazar, hamsa
עין, עיניים: eye., eyes.
אוזן: ear.
אף: nose
פה: mouth., lips, tongue
לשון: tongue
שן, שיניים: tooth
רגל: leg., foot.
מוח: brain
תינוק, תינוקת: baby
ילד, ילדים: boy., child., children, girl.
ילדה: girl.
איש, גבר: man.
אישה: woman.
סבא: old man
סבתא: old woman
אבא: man feeding baby, family man, man.
אמא: woman feeding baby, family woman, woman.
הריון: pregnant
משפחה: family
זוג: couple, holding hands
חתונה, חתן, כלה, מתחתנים: wedding, veil, tuxedo, ring., bouquet, couple with heart
טבעת: ring.
מלך, כתר: crown
מלכה: crown, princess
נסיכה: princess
שוטר, משטרה: police
חייל: military helmet, saluting
כבאי: firefighter, fire engine
מורה: teacher, school
ריצה, רץ, רצה: running
ריקוד, רוקד, רוקדת: dancing, bunny ears, mirror ball
שחייה, בריכה: swimming, swimsuit, goggles
הליכה: walking, hiking boot
סקי: ski
יוגה: lotus position
אש, מדליק, להבה: fire., heart on fire
כוכב, כוכבים: star., glowing star, shooting star, night with stars, star struck
ניצוץ, נוצץ: sparkle
שמש: sun., sunrise, sunset, sunflower
ירח: moon
ענן, מעונן: cloud
גשם: rain., umbrella, droplet
ברק: lightning, high voltage
שלג, חורף: snow, ski, scarf, coat, gloves
קיץ: sun., beach, ice cream, watermelon, swimsuit
קשת: rainbow, bow and arrow
מטריה: umbrella
ים, חוף: beach, water wave, desert island, sailboat, shell
גל, גלים: water wave, surfing
מים: droplet, potable, sweat droplets, water wave, pouring
הר, הרים: mountain, volcano
מדבר: desert., camel, cactus
עולם, כדור הארץ: globe, world map
פרח, פרחים: bouquet, rose, tulip, flower, blossom, hibiscus, hyacinth
ורד: rose.
עץ, עצים: tree, wood.
עלה, עלים, סתיו: leaf, leafy, herb
קקטוס: cactus
אביב: blossom, tulip, seedling, butterfly
חיה, חיות: paw prints, dog face, cat face, lion, monkey
כלב, כלבה: dog face, dog., poodle, guide dog, service dog, paw prints
חתול, חתולה: cat face, cat., paw prints
סוס: horse
פרה: cow.
חזיר: pig
כבשה: ewe, ram.
עז: goat
גמל: camel
חמור: donkey
אריה: lion
נמר: tiger, leopard
פיל: elephant
קוף: monkey, gorilla
דוב, דובי: bear., panda, koala
ארנב, ארנבת: rabbit
עכבר: mouse, rat.
שועל: fox
זאב: wolf
צפרדע: frog
נחש: snake
צב: turtle
דג, דגים: fish., tropical fish, blowfish, sushi, fishing
כריש: shark
לוויתן: whale
דולפין: dolphin
ציפור, ציפורים: bird, dove, eagle, parrot, owl
יונה: dove
ינשוף: owl
נשר: eagle
תוכי: parrot
תרנגול, תרנגולת, אפרוח: rooster, chicken, chick.
ברווז: duck
פינגווין: penguin
פרפר: butterfly
דבורה: honeybee
נמלה: ant.
עכביש: spider
ג'וק: cockroach
דרקון, דינוזאור: dragon, sauropod, t rex
חד קרן: unicorn
אוכל, רעב, רעבה, טעים, טעימה, בתיאבון, ארוחה: savoring, drooling, fork, pizza, hamburger, falafel, cooking, spaghetti
פיצה: pizza
המבורגר: hamburger
פלאפל: falafel, stuffed flatbread
צ'יפס: french fries
לחם, חלה: bread, baguette, bagel
גבינה: cheese
ביצה, שקשוקה: egg., cooking
בשר, על האש: meat, poultry leg
סלט: salad
מרק: pot of food, bowl with spoon, steaming bowl
פסטה: spaghetti
אורז: rice
סושי: sushi
פרי, פירות: apple, grapes, watermelon, strawberry, banana, orange, tangerine, mango, pear, peach, cherries, pineapple
תפוח: apple
תפוז: tangerine
בננה: banana
ענבים: grapes
אבטיח: watermelon
לימון: lemon
תות: strawberry
אבוקדו: avocado
זית: olive
ירקות, ירק: carrot, cucumber, tomato, broccoli, leafy green, pepper, eggplant
עגבניה: tomato
מלפפון: cucumber
גזר: carrot
חציל: eggplant
תירס: ear of corn
תפוח אדמה: potato
דבש: honey
ראש השנה, שנה טובה: red apple, honey, fish., sparkles
גלידה, ארטיק: ice cream, shaved ice
שוקולד: chocolate
סוכריה, ממתק, ממתקים: candy, lollipop, chocolate
עוגה, עוגות: cake.
עוגיה, עוגיות: cookie
סופגניה: doughnut
פופקורן: popcorn
קפה: hot beverage, teacup
תה: teacup, teapot, hot beverage
חלב: glass of milk, baby bottle
בירה: beer
יין, קידוש: wine
לחיים, שתייה, משקה: clinking, beer, wine, popping cork, tumbler, cocktail, cup with straw, tropical drink
יום הולדת, יומולדת, הולדת: birthday, cake., party, partying, balloon., wrapped gift
מסיבה, חגיגה: party, partying, confetti, balloon., popping cork, mirror ball
מזל טוב: party, partying, confetti, clinking, balloon., bouquet
מתנה, מתנות: wrapped gift, heart with ribbon
בלון, בלונים: balloon.
זיקוקים: fireworks, sparkler
שבת, נר, נרות: candle, wine, bread
חנוכה: menorah, candle, doughnut
פורים: performing arts, clown, crown, disguised
פסח: wine, leafy green, egg.
סוכות: hut, palm tree, lemon
שופר: postal horn, ram.
בית כנסת: synagogue
מגן דוד, יהודי, יהדות: star of david, menorah, synagogue
כיפה: skullcap
ספר תורה, תורה: scroll, open book
ירושלים: synagogue, castle, star of david
כסף: money, coin, dollar, credit card, bank.
שקל: money bag, coin
קניות: shopping, handbag
מוזיקה, שיר, שירים: musical, headphone, microphone, guitar, singer
גיטרה: guitar
פסנתר: musical keyboard
תוף: drum
ספורט: soccer, basketball, tennis, trophy, running, lifting weights
כדורגל: soccer, goal net
כדורסל: basketball
טניס: tennis, ping pong
גביע, מנצח, ניצחון: trophy, 1st place, victory, medal
מדליה: medal
משחק, משחקים: video game, joystick, game die, puzzle, chess, joker
רכב, מכונית, אוטו, נסיעה: automobile, car., taxi, racing car, sport utility
אוטובוס: bus.
רכבת: train, locomotive, station, metro, tram., railway
אופניים: bicycle, biking
אופנוע: motorcycle
קורקינט: kick scooter
משאית: truck, lorry
אמבולנס: ambulance
טרקטור: tractor
מטוס, טיסה, טס, טסה: airplane, helicopter, passport
מסוק: helicopter
אוניה, ספינה, סירה: ship, boat
רקטה, חלל: rocket, astronaut, satellite, ringed planet
חופש, חופשה, טיול: airplane, beach, luggage, camping, desert island, world map
אוהל: camping, tent.
רמזור: traffic light
דלק: fuel
בית: house, houses, hut
בית ספר, לימודים, תלמיד: school, books, backpack, student, pencil, graduation
בית חולים: hospital, ambulance
עבודה, עובד, עובדת: briefcase, office, laptop, construction worker
בניין: building, office building
עיר: cityscape
דלת: door
מיטה: bed.
כיסא: chair
מקלחת, אמבטיה: shower, bathtub, taking bath, soap
שירותים: toilet, restroom, roll of paper
ניקיון, ניקיונות: broom, sponge, soap, bucket
טלפון, נייד: mobile phone, telephone, call me
מחשב: laptop, desktop computer, computer mouse, keyboard
מצלמה, תמונה, צילום: camera, framed picture, selfie
טלוויזיה, סרט, סרטים: television, movie, film, popcorn, clapper
שעון, זמן, שעה: watch., alarm clock, hourglass, o clock
לוח שנה, תאריך: calendar
ספר, ספרים: book., books.
עט, עיפרון, כתיבה: pen., pencil, writing hand, memo
מכתב, דואר, מייל: envelope, e mail, mailbox, love letter
חבילה, משלוח: package, delivery truck
מפתח: key.
מנעול: locked
פטיש, כלים: hammer, wrench, screwdriver, toolbox
נורה, רעיון: light bulb
סוללה: battery
חשמל: high voltage, electric plug, light bulb
פח, זבל: wastebasket, litter
מספריים: scissors
פצצה: bomb, collision
חרב: sword, dagger
משקפיים: glasses., sunglasses, goggles
חולצה, בגדים: shirt, dress., jeans, clothes, coat
שמלה: dress.
נעל, נעליים: shoe, boot, sandal
כובע: hat., cap., top hat
תיק: handbag, backpack, briefcase, purse
לק, ציפורניים: nail polish
איפור: lipstick, nail polish
תספורת, מספרה: haircut, barber, scissors
יהלום: gem stone, diamond
קסם: magic wand, sparkles, crystal ball, mage
100, מאה: hundred
שאלה: question mark, thinking
קריאה: exclamation
אזהרה, זהירות: warning, no entry, stop sign, construction.
עצור: stop sign, raised hand
חץ, חצים: arrow
וי: check mark
איקס: cross mark
דגל, דגלים: flag
ישראל: flag israel, star of david
ארצות הברית, אמריקה: flag united states, statue of liberty
אנגליה, בריטניה: flag united kingdom, flag england
צרפת: flag france
איטליה: flag italy
ספרד: flag spain
גרמניה: flag germany
רוסיה: flag russia
אוקראינה: flag ukraine
יוון: flag greece
אדום: red.
כחול: blue
ירוק: green
צהוב: yellow
שחור: black
לבן: white
סגול: purple
ורוד: pink
כתום: orange
"""

        fun load(context: Context): EmojiData {
            val groups = LinkedHashMap<String, MutableList<Pair<String, String>>>()
            val tones = HashMap<String, List<String>>()
            // Only show emoji this phone's font can draw (older phones lack the newest ones).
            val probe = Paint()
            context.assets.open("emoji.txt").bufferedReader().useLines { lines ->
                lines.forEach { l ->
                    val p = l.split('\t')
                    if (p.size >= 3 && probe.hasGlyph(p[1])) {
                        groups.getOrPut(p[0]) { ArrayList() }.add(p[1] to p[2])
                        if (p.size == 4) p[3].split(' ').filter { it.isNotEmpty() && probe.hasGlyph(it) }.takeIf { it.size == 5 }?.let { tones[p[1]] = it }
                    }
                }
            }
            return EmojiData(groups.entries.map { it.key to it.value }, tones)
        }
    }
}

interface EmojiListener {
    fun onEmoji(e: String)
    fun onEmojiDelete()
    fun onEmojiClose()
    fun onEmojiSearch()
    /** A text face or a ready-made greeting. */
    fun onPhrase(text: String, kaomoji: Boolean) = onEmoji(text)
}

/**
 * The emoji panel: a fixed header (current section, the three tabs, search), a scrolling grid, and a bar with the
 * categories. The tabs are emoji, text faces and Hebrew greetings.
 */
@SuppressLint("ViewConstructor")
class EmojiPanel(context: Context, private val data: EmojiData, private val prefs: Prefs) : View(context) {
    enum class Tab(val icon: String, val label: String) { EMOJI("emoji", "אימוג'י"), FACES("mono", "פרצופי טקסט"), PHRASES("candles", "ברכות") }

    var listener: EmojiListener? = null
    var theme: KbTheme = Themes.ALL[0]; set(v) { if (field != v) { field = v; colors = UiColors(v); invalidate() } }
    private var colors = UiColors(theme)
    var panelHeight = 0; set(v) { field = v; requestLayout() }
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val surface = Surface(dp)
    private val background = PanelBackground(this)
    private val entrance = Entrance(this)
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val ui = Themes.uiFont(context)
    private val medium = Draw.medium(context)
    private val bold = Draw.bold(context)
    private val scroller = OverScroller(context)
    private var vt: VelocityTracker? = null

    var tab = Tab.EMOJI; private set
    private val faces by lazy { Kaomoji.available(Paint().apply { typeface = Typeface.DEFAULT }) }
    private val faceNames by lazy { faces.flatMap { it.second }.toMap() }

    /** [rects] null = a grid of single emoji; otherwise pills that flow right-to-left. */
    private class Section(val id: String, val title: String, val items: List<String>, val pills: Boolean) {
        var top = 0f; var head = 0f; var bottom = 0f
        var rects: List<RectF>? = null
        val gridTop get() = top + head
    }
    private val sections = ArrayList<Section>()
    private var cols = 8
    private var cell = 0f
    private var contentH = 0f
    private var scrollY0 = 0f
    /** Larger emoji, words and icons; the header and the bar grow a little. */
    var big = false; set(v) { if (field != v) { field = v; relayout(); nodes?.changed(); invalidate() } }
    private val grow get() = if (big) 1.2f else 1f
    private val topH get() = (if (big) 46 else 40) * dp
    private val barH get() = (if (big) 54 else 46) * dp
    private val inlineHead get() = 30 * dp * grow

    /** A round / pill button of the header or the bottom bar. */
    private class Spot(val id: String, val icon: String?, val label: String, val rect: RectF, val shown: String = "")
    private val spots = ArrayList<Spot>()
    /** The words of the bottom bar are all as large as the longest of them can be. */
    private var barText = 0f

    private var downX = 0f; private var downY = 0f; private var lastY = 0f; private var dragging = false
    private var pointer = -1
    private var pressedSec: Section? = null; private var pressedIdx = -1
    private var pressedSpot: Spot? = null
    // the emoji that was just typed springs back
    private var popSec: Section? = null; private var popIdx = -1; private var popAt = 0L
    // the moving highlight of the category bar
    private var hiX = -1f; private var hiFrom = 0f; private var hiTo = -1f; private var hiAt = 0L

    /** Remembered skin tone per base emoji ("base\u0001variant" lines). */
    private val chosen: MutableMap<String, String> by lazy {
        prefs.sp.getString("emoji_tones", "")!!.split('\n').mapNotNull { l -> l.split('\u0001').takeIf { it.size == 2 }?.let { it[0] to it[1] } }
            .toMap().toMutableMap()
    }
    private fun remember(base: String, v: String) {
        if (v == base) chosen.remove(base) else chosen[base] = v
        prefs.sp.edit().putString("emoji_tones", chosen.entries.joinToString("\n") { it.key + "\u0001" + it.value }).apply()
    }
    /** What a tap on [base] types: the remembered skin tone if there is one. */
    fun shown(base: String) = chosen[base] ?: base

    // tone picker
    private var pickerBase: String? = null
    private var pickerItems: List<String> = emptyList()
    private val pickerCells = ArrayList<RectF>()
    private var pickerSel = -1
    private var pickerHeld = false
    private var movedSinceOpen = false
    private val longPress = Runnable { openPicker() }
    private val handler = Handler(Looper.getMainLooper())
    private val deleteRepeat = object : Runnable {
        override fun run() { if (pressedSpot?.id == "del") { listener?.onEmojiDelete(); handler.postDelayed(this, 60) } }
    }

    fun recents(): List<String> = prefs.sp.getString("emoji_recent", "")!!.split(' ').filter { it.isNotEmpty() }

    fun addRecent(e: String) {
        val l = (listOf(e) + recents().filter { it != e }).take(32)
        prefs.sp.edit().putString("emoji_recent", l.joinToString(" ")).putString("emoji_counts", EmojiCounts.add(prefs.sp.getString("emoji_counts", "")!!, e)).apply()
    }

    fun rebuild() {
        handler.removeCallbacks(longPress); handler.removeCallbacks(deleteRepeat)
        pickerBase = null; pickerCells.clear(); pickerSel = -1; pickerHeld = false
        clearPressed(); popSec = null
        sections.clear()
        when (tab) {
            Tab.EMOJI -> {
                val r = recents().take(16)
                if (r.isNotEmpty()) sections += Section("Recent", EmojiData.GROUP_NAMES["Recent"]!!, r, false)
                val most = EmojiCounts.top(prefs.sp.getString("emoji_counts", "")!!, 8, except = r.toSet())
                if (most.isNotEmpty()) sections += Section("Most", EmojiData.GROUP_NAMES["Most"]!!, most, false)
                for ((g, list) in data.groups) sections += Section(g, EmojiData.GROUP_NAMES[g] ?: g, list.map { it.first }, false)
            }
            Tab.FACES -> for ((g, l) in faces) sections += Section(g, g, l.map { it.first }, true)
            Tab.PHRASES -> for ((g, l) in Phrases.GROUPS) sections += Section(g, g, l, true)
        }
        hiTo = -1f
        relayout(); nodes?.changed(); invalidate()
    }

    fun open(t: Tab) { tab = t; scroller.forceFinished(true); scrollY0 = 0f; rebuild() }
    fun enter() = entrance.start(Draw.animates(this, prefs.animations))

    private fun pillFont() { text.typeface = if (tab == Tab.FACES) Typeface.DEFAULT else medium; text.textSize = (if (tab == Tab.FACES) 15f else 14f) * dp * grow }

    private fun relayout() {
        if (width == 0 || height == 0) return
        cols = max(if (big) 6 else 8, (width / ((if (big) 66 else 56) * dp)).toInt())
        val side = 6 * dp
        cell = (width - 2 * side) / cols
        glyph.textSize = min(cell * 0.62f, 32 * dp * grow)
        val pad = 10 * dp; val gap = 8 * dp; val ph = 42 * dp * grow
        var y = 0f
        for ((i, s) in sections.withIndex()) {
            s.top = y
            // The first section's name is in the header right above it.
            s.head = if (i == 0) 0f else inlineHead
            y += s.head
            if (!s.pills) y += ceil(s.items.size / cols.toFloat()) * cell
            else {
                pillFont()
                val rows = ArrayList<ArrayList<Float>>()
                for (it in s.items) {
                    val w = min(text.measureText(it) + 28 * dp, width - 2 * pad)
                    val row = rows.lastOrNull()
                    if (row == null || row.sum() + row.size * gap + w > width - 2 * pad) rows += arrayListOf(w) else row += w
                }
                val out = ArrayList<RectF>()
                y += 2 * dp
                for ((ri, row) in rows.withIndex()) {
                    // Rows are stretched to a straight edge, except a short last one.
                    val free = width - 2 * pad - row.sum() - (row.size - 1) * gap
                    val extra = if (ri < rows.size - 1 || free < 60 * dp) free / row.size else 0f
                    var x = width - pad
                    for (w in row) { out += RectF(x - w - extra, y, x, y + ph); x -= w + extra + gap }
                    y += ph + gap
                }
                s.rects = out
            }
            s.bottom = y
        }
        contentH = y + 6 * dp
        scrollY0 = scrollY0.coerceIn(0f, maxScroll())
        layoutSpots()
        hiX = -1f
    }

    private fun layoutSpots() {
        spots.clear()
        // header: search, then the three tabs; the section name is on the right
        val h = 32 * dp; val t = (topH - h) / 2 + dp
        spots += Spot("search", "search", "חיפוש אימוג'י", RectF(8 * dp, t, 48 * dp, t + h))
        var x = 56 * dp
        for (k in Tab.values()) { spots += Spot("tab:$k", k.icon, k.label, RectF(x, t, x + 44 * dp, t + h)); x += 44 * dp }
        // bottom bar
        val y = height - barH; val end = 50 * dp
        spots += Spot("abc", null, "חזרה לאותיות", RectF(0f, y, end, height.toFloat()), "אבג")
        val cats = if (tab == Tab.EMOJI) sections.filter { it.id != "Most" }.map { it.id } else sections.map { it.id }
        val cw = (width - 2 * end) / max(1, cats.size)
        text.typeface = medium; text.textSize = 13 * dp * grow; barText = text.textSize
        if (tab != Tab.EMOJI && cats.isNotEmpty()) barText = (barText * min(1f, (cw - 6 * dp) / cats.maxOf { text.measureText(it) })).coerceAtLeast(10.5f * dp)
        // First category on the right for the Hebrew tabs' words; emoji categories in the same direction.
        for ((i, id) in cats.withIndex()) {
            val r = width - end - i * cw
            spots += Spot("cat:$id", if (tab == Tab.EMOJI) (if (id == "Recent") "clock" else EmojiData.GROUP_ICONS[id] ?: "emoji") else null,
                EmojiData.GROUP_NAMES[id] ?: id, RectF(r - cw, y, r, height.toFloat()), if (tab == Tab.EMOJI) "" else id)
        }
        spots += Spot("del", "delete", "מחיקה", RectF(width - end, y, width.toFloat(), height.toFloat()))
    }

    private fun gridH() = height - barH - topH
    private fun maxScroll() = max(0f, contentH - gridH())

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), panelHeight)
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { if (sections.isEmpty()) rebuild() else relayout() }
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacks(longPress); handler.removeCallbacks(deleteRepeat); clearPressed(); nodes?.reset()
    }
    /** The keyboard was hidden while delete was held. */
    override fun onWindowVisibilityChanged(v: Int) {
        super.onWindowVisibilityChanged(v)
        if (v != VISIBLE) { handler.removeCallbacks(longPress); handler.removeCallbacks(deleteRepeat); clearPressed() }
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) { scrollY0 = scroller.currY.toFloat().coerceIn(0f, maxScroll()); postInvalidateOnAnimation() }
    }

    /** The section at the top of the grid. */
    private fun current(): Section? = sections.lastOrNull { it.top + it.head * 0.5f <= scrollY0 + 1f } ?: sections.firstOrNull()

    // ---------------- drawing ----------------

    /** The user's photo background (null = theme color); [bgOffsetY] = height of the strip above. */
    var bgImage: android.graphics.Bitmap? get() = background.photo; set(v) { background.photo = v }
    var bgOffsetY: Int get() = background.offsetY; set(v) { background.offsetY = v }

    override fun onDraw(c: Canvas) {
        background.draw(c, theme)
        val n = entrance.begin(c, 14 * dp)
        val cur = current()
        c.save()
        c.clipRect(0f, topH, width.toFloat(), topH + gridH())
        c.translate(0f, topH - scrollY0)
        val animating = Draw.animates(this, prefs.animations)
        for (s in sections) {
            if (s.bottom < scrollY0 || s.top > scrollY0 + gridH()) continue
            if (s.head > 0f) {
                text.typeface = bold; text.textSize = 13f * dp * grow; text.color = colors.soft; text.textAlign = Paint.Align.RIGHT
                c.drawText(s.title, width - 14 * dp, Draw.base(s.top + s.head * 0.55f, text), text); text.textAlign = Paint.Align.CENTER
            }
            val rects = s.rects
            if (rects != null) {
                pillFont()
                for ((i, r) in rects.withIndex()) {
                    if (r.bottom < scrollY0 || r.top > scrollY0 + gridH()) continue
                    val k = scale(s, i, animating); val z = 1f + (k - 1f) * 0.25f
                    if (z != 1f) { c.save(); c.scale(z, z, r.centerX(), r.centerY()) }
                    surface.card(c, r, 14 * dp, theme)
                    if (s === pressedSec && i == pressedIdx) surface.fill(c, r, 14 * dp, colors.pressed)
                    text.color = colors.ink
                    c.drawText(s.items[i], r.centerX(), Draw.base(r.centerY(), text), text)
                    if (z != 1f) c.restore()
                }
                continue
            }
            glyph.color = theme.label
            val rows = ceil(s.items.size / cols.toFloat()).toInt()
            val firstRow = max(0, ((scrollY0 - s.gridTop) / cell).toInt())
            val lastRow = min(rows - 1, ((scrollY0 + gridH() - s.gridTop) / cell).toInt())
            for (r in firstRow..lastRow) for (col in 0 until cols) {
                val idx = r * cols + col
                if (idx >= s.items.size) break
                // Right-to-left fill, matching the Hebrew UI.
                val cx = width - 6 * dp - (col + 0.5f) * cell; val cy = s.gridTop + (r + 0.5f) * cell
                val base = s.items[idx]
                val k = scale(s, idx, animating)
                if (s === pressedSec && idx == pressedIdx) { paint.color = colors.pressed; c.drawCircle(cx, cy, cell * 0.47f, paint) }
                if (k != 1f) { c.save(); c.scale(k, k, cx, cy) }
                c.drawText(shown(base), cx, Draw.base(cy, glyph), glyph)
                if (k != 1f) c.restore()
            }
        }
        c.restore()
        drawTop(c, cur)
        drawBar(c, cur, animating)
        drawPicker(c)
        c.restoreToCount(n)
    }

    /** Pressed emoji grow a little and spring back once typed. */
    private fun scale(s: Section, i: Int, animating: Boolean): Float {
        if (s === pressedSec && i == pressedIdx) return 1.18f
        if (s === popSec && i == popIdx) {
            val f = (SystemClock.uptimeMillis() - popAt) / POP_MS
            if (f >= 1f || !animating) { popSec = null; return 1f }
            postInvalidateOnAnimation()
            return 1f + 0.26f * (1f - f) * kotlin.math.cos(f * 4.2f)
        }
        return 1f
    }

    internal fun titleRoom() = width - 24 * dp - spots.filter { it.id == "search" || it.id.startsWith("tab:") }.maxOf { it.rect.right }

    private fun drawTop(c: Canvas, cur: Section?) {
        val u = colors
        if (scrollY0 > 1f) { paint.color = u.line; c.drawRect(0f, topH - max(1f, dp / 2), width.toFloat(), topH, paint) }
        text.typeface = bold; text.textSize = 13.5f * dp * grow; text.color = u.soft; text.textAlign = Paint.Align.RIGHT
        val first = spots.first { it.id == "tab:EMOJI" }.rect; val last = spots.first { it.id == "tab:PHRASES" }.rect
        // On a narrow keyboard the title keeps clear of the tabs.
        if (cur != null) c.drawText(Draw.fitWords(cur.title, titleRoom(), text), width - 14 * dp, Draw.base(topH / 2 + dp, text), text)
        text.textAlign = Paint.Align.CENTER
        pr.set(first.left, first.top, last.right, last.bottom); surface.card(c, pr, pr.height() / 2, theme)
        for (s in spots) when {
            s.id == "search" -> { surface.card(c, s.rect, s.rect.height() / 2, theme); if (s === pressedSpot) surface.fill(c, s.rect, s.rect.height() / 2, u.pressed)
                Icons.draw(c, "search", s.rect.centerX(), s.rect.centerY(), 18 * dp * grow, u.ink) }
            s.id.startsWith("tab:") -> {
                val on = s.id == "tab:$tab"
                pr.set(s.rect); pr.inset(2 * dp, 2 * dp)
                if (on) surface.accent(c, pr, pr.height() / 2, u) else if (s === pressedSpot) surface.fill(c, pr, pr.height() / 2, u.pressed)
                val fg = if (on) u.onAccent else u.ink
                if (s.id == "tab:FACES") { text.typeface = Typeface.DEFAULT_BOLD; text.textSize = 13 * dp * grow; text.color = fg; c.drawText("^_^", s.rect.centerX(), Draw.base(s.rect.centerY(), text) + dp, text) }
                else Icons.draw(c, s.icon!!, s.rect.centerX(), s.rect.centerY(), 18 * dp * grow, fg)
            }
        }
    }
    private val pr = RectF()

    private fun drawBar(c: Canvas, cur: Section?, animating: Boolean) {
        val u = colors; val top = height - barH
        paint.color = KeyboardView.withAlpha(theme.label, if (theme.light) 0x0C else 0x0E); c.drawRect(0f, top, width.toFloat(), height.toFloat(), paint)
        paint.color = u.line; c.drawRect(0f, top, width.toFloat(), top + max(1f, dp / 2), paint)
        val at = "cat:" + if (cur?.id == "Most") "Recent" else cur?.id
        val active = spots.firstOrNull { it.id == at }
        if (active != null) {
            // The highlight glides to the category you scrolled or jumped to.
            val goal = active.rect.centerX()
            if (hiTo != goal) { hiFrom = if (hiX < 0) goal else hiX; hiTo = goal; hiAt = SystemClock.uptimeMillis() }
            val f = if (animating) ((SystemClock.uptimeMillis() - hiAt) / 160f).coerceIn(0f, 1f) else 1f
            hiX = hiFrom + (hiTo - hiFrom) * (1f - (1f - f) * (1f - f))
            if (f < 1f) postInvalidateOnAnimation()
            val hw = if (tab == Tab.EMOJI) min(18 * dp, active.rect.width() / 2 - dp) else { text.typeface = medium; text.textSize = barText; min(text.measureText(active.shown) / 2 + 11 * dp, active.rect.width() / 2 - 2 * dp) }
            pr.set(hiX - hw, top + barH / 2 - 15 * dp, hiX + hw, top + barH / 2 + 15 * dp)
            surface.fill(c, pr, 11 * dp, KeyboardView.withAlpha(theme.accent, if (theme.light) 0x30 else 0x42))
        }
        for (s in spots) {
            val on = s === active; val cx = s.rect.centerX(); val cy = s.rect.centerY()
            when {
                s.id.startsWith("cat:") -> {
                    if (s === pressedSpot && !on) { pr.set(cx - 16 * dp, cy - 15 * dp, cx + 16 * dp, cy + 15 * dp); surface.fill(c, pr, 11 * dp, u.pressed) }
                    val color = if (on) u.accentInk else u.soft
                    if (s.icon != null) Icons.draw(c, s.icon, cx, cy, 20 * dp * grow, color, filled = on && s.icon == "heart")
                    else { text.typeface = medium; text.textSize = barText; text.color = color; c.drawText(Draw.fitWords(s.shown, s.rect.width() - 6 * dp, text), cx, Draw.base(cy, text), text) }
                }
                s.id == "abc" || s.id == "del" -> {
                    if (s === pressedSpot) { pr.set(cx - 20 * dp, cy - 16 * dp, cx + 20 * dp, cy + 16 * dp); surface.fill(c, pr, 11 * dp, u.pressed) }
                    if (s.icon != null) Icons.draw(c, s.icon, cx, cy, 22 * dp * grow, u.ink)
                    else { text.typeface = bold; text.textSize = 14.5f * dp * grow; text.color = u.ink; c.drawText(s.shown, cx, Draw.base(cy, text), text) }
                }
            }
        }
    }

    // ---------------- tests ----------------

    /** Center of [e]'s cell on screen, scrolling to it first (tests). */
    internal fun centerOf(e: String): Pair<Float, Float>? {
        for (s in sections) {
            val idx = s.items.indexOf(e); if (idx < 0) continue
            scrollY0 = (cellRect(s, idx).top - cell).coerceIn(0f, maxScroll())
            val r = cellRect(s, idx)
            return r.centerX() to r.centerY() + topH - scrollY0
        }
        return null
    }
    /** The small header buttons can be tapped a bit above and below their picture. */
    private fun touchRect(s: Spot) = if (s.rect.top >= topH) s.rect else RectF(s.rect.left - 4 * dp, 0f, s.rect.right, topH)
    internal fun spotCenter(id: String) = spots.first { it.id == id }.rect.let { it.centerX() to it.centerY() }
    internal fun sectionsForTest() = sections.map { it.title to it.items }
    internal fun titleForTest() = current()?.title
    internal fun pickerOpen() = pickerBase != null
    internal fun pickerCellCenter(i: Int) = pickerCells[i].let { it.centerX() to it.centerY() }

    // ---------------- skin tones ----------------

    private fun drawPicker(c: Canvas) {
        if (pickerBase == null || pickerCells.isEmpty()) return
        pr.set(pickerCells.first().left - 6 * dp, pickerCells.first().top - 5 * dp, pickerCells.last().right + 6 * dp, pickerCells.first().bottom + 5 * dp)
        val rad = 18 * dp
        for (i in 3 downTo 1) { pr.offset(0f, dp); pr.inset(-i * dp, -i * dp); surface.fill(c, pr, rad + i * dp, 0x16000000); pr.inset(i * dp, i * dp); pr.offset(0f, -dp) }
        surface.fill(c, pr, rad, KeyboardView.blend(colors.tile, if (theme.light) 0xFFFFFFFF.toInt() else theme.label, if (theme.light) 0.7f else 0.10f))
        surface.stroke(c, pr, rad, colors.line, dp)
        for ((i, r) in pickerCells.withIndex()) {
            val sel = i == pickerSel
            if (sel) surface.accent(c, r, 13 * dp, colors)
            if (sel) { c.save(); c.scale(1.1f, 1.1f, r.centerX(), r.centerY()) }
            c.drawText(pickerItems[i], r.centerX(), Draw.base(r.centerY(), glyph), glyph)
            if (sel) c.restore()
        }
    }

    private fun openPicker() {
        val s = pressedSec ?: return
        val base = s.items.getOrNull(pressedIdx) ?: return
        val tones = data.tones[base] ?: return
        val anchor = cellRect(s, pressedIdx).apply { offset(0f, topH - scrollY0) }
        pickerBase = base; pickerItems = listOf(base) + tones; pickerHeld = true
        val w = cell * 0.95f
        val total = w * pickerItems.size
        var left = (anchor.centerX() - total / 2).coerceIn(10 * dp, width - total - 10 * dp)
        var top = anchor.top - w - 10 * dp
        if (top < 8 * dp) top = anchor.bottom + 10 * dp
        pickerCells.clear()
        for (i in pickerItems.indices) { pickerCells += RectF(left, top, left + w, top + w); left += w }
        pickerSel = pickerItems.indexOf(shown(base)).coerceAtLeast(0)
        clearPressed()
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        nodes?.changed(); invalidate()
    }

    private fun pickerIndexAt(x: Float): Int {
        var best = -1; var bd = Float.MAX_VALUE
        for ((i, r) in pickerCells.withIndex()) { val d = abs(r.centerX() - x); if (d < bd) { bd = d; best = i } }
        return best
    }

    private fun closePicker() { pickerBase = null; pickerCells.clear(); pickerSel = -1; pickerHeld = false; nodes?.changed(); invalidate() }

    private fun pickTone(i: Int) {
        val base = pickerBase ?: return
        val v = pickerItems.getOrNull(i) ?: return
        remember(base, v)
        closePicker()
        listener?.onEmoji(v)
    }

    // ---------------- touch ----------------

    /** Item [i] of [s] in content coordinates. */
    private fun cellRect(s: Section, i: Int): RectF = s.rects?.get(i)?.let { RectF(it) } ?: run {
        val right = width - 6 * dp - (i % cols) * cell; val t = s.gridTop + (i / cols) * cell
        RectF(right - cell, t, right, t + cell)
    }

    private fun press(x: Float, y: Float) {
        val yy = y - topH + scrollY0
        val s = sections.firstOrNull { yy >= it.gridTop && yy < it.bottom } ?: return
        val rects = s.rects
        val i = if (rects != null) rects.indexOfFirst { it.contains(x, yy) }
            else ((yy - s.gridTop) / cell).toInt() * cols + ((width - 6 * dp - x) / cell).toInt().coerceIn(0, cols - 1)
        if (i in s.items.indices) { pressedSec = s; pressedIdx = i }
    }
    private fun clearPressed() { pressedSec = null; pressedIdx = -1; pressedSpot = null }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (pickerBase != null) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val hit = pickerCells.indexOfFirst { it.contains(e.x, e.y) }
                    if (hit < 0) closePicker() else { pickerSel = hit; pickerHeld = true; invalidate() }
                    return true
                }
                MotionEvent.ACTION_MOVE -> if (pickerHeld) { val i = pickerIndexAt(e.x); if (i != pickerSel) { pickerSel = i; invalidate() } }
                MotionEvent.ACTION_UP -> if (pickerHeld) {
                    // Released after sliding from the long-press, or tapped a tone: type it. A release on the first press keeps the row open.
                    val onCell = pickerCells.any { it.contains(e.x, e.y) }
                    if (onCell || pickerSel >= 0 && abs(e.y - pickerCells[0].centerY()) < cell * 1.5f && movedSinceOpen) pickTone(pickerSel)
                    pickerHeld = false
                }
                MotionEvent.ACTION_CANCEL -> closePicker()
            }
            if (e.actionMasked == MotionEvent.ACTION_MOVE) movedSinceOpen = true
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val moving = !scroller.isFinished
                scroller.forceFinished(true)
                pointer = e.getPointerId(0)
                downX = e.x; downY = e.y; lastY = e.y; dragging = false
                vt?.recycle(); vt = VelocityTracker.obtain(); vt?.addMovement(e)
                clearPressed()
                movedSinceOpen = false
                pressedSpot = spots.firstOrNull { touchRect(it).contains(e.x, e.y) }
                if (pressedSpot?.id == "del") { tick(); listener?.onEmojiDelete(); handler.postDelayed(deleteRepeat, 400) }
                // A touch that stops a running scroll doesn't type.
                if (pressedSpot == null && !moving && e.y > topH && e.y < topH + gridH()) press(e.x, e.y)
                val s = pressedSec
                if (s != null && !s.pills && data.tones.containsKey(s.items[pressedIdx])) handler.postDelayed(longPress, 380)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val i = e.findPointerIndex(pointer); if (i < 0) return true
                val y = e.getY(i)
                vt?.addMovement(e)
                if (pressedSpot == null) {
                    if (!dragging && abs(y - downY) > 8 * dp) { dragging = true; clearPressed(); handler.removeCallbacks(longPress) }
                    if (dragging) { scrollY0 = (scrollY0 - (y - lastY)).coerceIn(0f, maxScroll()); invalidate() }
                }
                lastY = y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                if (pointer < 0 || e.getPointerId(i) != pointer) return true
                pointer = -1
                handler.removeCallbacks(longPress); handler.removeCallbacks(deleteRepeat)
                val spot = pressedSpot; val s = pressedSec; val idx = pressedIdx
                clearPressed(); invalidate()
                if (spot != null) { if (spot.id != "del" && touchRect(spot).contains(e.getX(i), e.getY(i))) { tick(); onSpot(spot.id) } }
                else if (dragging) {
                    vt?.addMovement(e); vt?.computeCurrentVelocity(1000)
                    scroller.fling(0, scrollY0.toInt(), 0, -(vt?.yVelocity ?: 0f).toInt(), 0, 0, 0, maxScroll().toInt())
                    postInvalidateOnAnimation()
                } else if (s != null) { tick(); popSec = s; popIdx = idx; popAt = SystemClock.uptimeMillis(); type(s, idx) }
                dragging = false; vt?.recycle(); vt = null
            }
            MotionEvent.ACTION_CANCEL -> { handler.removeCallbacks(longPress); handler.removeCallbacks(deleteRepeat); clearPressed(); dragging = false; pointer = -1; invalidate() }
        }
        return true
    }

    private fun tick() = performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)

    private fun type(s: Section, i: Int) {
        val e = s.items.getOrNull(i) ?: return
        if (s.pills) listener?.onPhrase(e, tab == Tab.FACES) else listener?.onEmoji(shown(e))
    }

    private fun onSpot(id: String) {
        when {
            id == "abc" -> listener?.onEmojiClose()
            id == "del" -> listener?.onEmojiDelete()
            id == "search" -> listener?.onEmojiSearch()
            id.startsWith("tab:") -> { val t = Tab.valueOf(id.substring(4)); if (t != tab) { open(t); enter() } }
            else -> sections.firstOrNull { "cat:" + it.id == id }?.let { s ->
                scroller.forceFinished(true)
                val to = s.gridTop.coerceIn(0f, maxScroll())
                // Near: glide there. Far away: jump next to it first, so it is quick and nothing in between has to be drawn.
                if (Draw.animates(this, prefs.animations)) {
                    val far = gridH() * 1.2f
                    if (abs(to - scrollY0) > far) scrollY0 = (if (to > scrollY0) to - far else to + far).coerceIn(0f, maxScroll())
                    scroller.startScroll(0, scrollY0.toInt(), 0, (to - scrollY0.toInt()).toInt(), 180)
                    postInvalidateOnAnimation()
                } else scrollY0 = to
                nodes?.changed(); invalidate()
            }
        }
    }

    // ---------------- TalkBack ----------------

    private var nodes: A11yNodes? = null
    /** What a virtual button stands for: a header / bar button, a visible emoji, or a skin tone. */
    private class Ref(val spot: Spot?, val sec: Section?, val idx: Int)

    private fun visible(): List<Pair<A11yItem, Ref>> {
        val out = ArrayList<Pair<A11yItem, Ref>>()
        fun rect(r: RectF) = Rect().also { r.roundOut(it) }
        if (pickerBase != null) {
            for ((i, r) in pickerCells.withIndex()) out += A11yItem(pickerItems[i] + ", גוון " + (i + 1), rect(r), on = i == pickerSel) to Ref(null, null, i)
            return out
        }
        val cur = current()
        for (s in spots.filter { it.rect.top < topH }) out += A11yItem(s.label, rect(touchRect(s)), on = if (s.id.startsWith("tab:")) s.id == "tab:$tab" else null) to Ref(s, null, 0)
        // Only what is on screen: a screen reader scrolls the panel for the rest.
        for (s in sections) {
            if (s.bottom < scrollY0 || s.top > scrollY0 + gridH()) continue
            for (i in s.items.indices) {
                val r = cellRect(s, i); if (r.centerY() < scrollY0) continue
                if (r.centerY() > scrollY0 + gridH()) break
                r.offset(0f, topH - scrollY0)
                val e = s.items[i]
                out += A11yItem(if (tab == Tab.FACES) faceNames[e] ?: e else if (s.pills) e else shown(e), rect(r),
                    longLabel = if (!s.pills && data.tones.containsKey(e)) "גווני עור" else null) to Ref(null, s, i)
            }
        }
        for (s in spots.filter { it.rect.top > topH }) out += A11yItem(s.label, rect(s.rect), on = if (s.id.startsWith("cat:")) s.id == "cat:${cur?.id}" else null) to Ref(s, null, 0)
        return out
    }

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = nodes ?: object : A11yNodes(this) {
        override fun items() = visible().map { it.first }
        override fun press(index: Int, long: Boolean) {
            val ref = visible().getOrNull(index)?.second ?: return
            when {
                ref.spot != null -> onSpot(ref.spot.id)
                ref.sec == null -> pickTone(ref.idx)
                long -> { pressedSec = ref.sec; pressedIdx = ref.idx; openPicker() }
                else -> type(ref.sec, ref.idx)
            }
        }
        override fun canScroll(forward: Boolean) = if (forward) scrollY0 < maxScroll() - 1 else scrollY0 > 1
        override fun scroll(forward: Boolean): Boolean {
            if (!canScroll(forward)) return false
            scrollY0 = (scrollY0 + (if (forward) 1 else -1) * gridH() * 0.85f).coerceIn(0f, maxScroll()); invalidate(); return true
        }
    }.also { nodes = it }

    override fun dispatchHoverEvent(e: MotionEvent): Boolean =
        (accessibilityNodeProvider as A11yNodes).hover(e) || super.dispatchHoverEvent(e)

    private companion object { const val POP_MS = 220f }
}
