package il.elharar.keyboard

import android.content.SharedPreferences
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max

/**
 * How much of the user's Claude credit is left, counted here: Claude has no way for a normal key to read the balance. The user
 * says once how much there is; every answer comes with the number of tokens it took, and their price goes off. Only numbers are
 * kept, only on the phone. What the same credit pays for outside this keyboard is not known here.
 * Amounts are in billionths of a dollar: the cheapest token costs ten of them.
 */
class Credit(private val sp: SharedPreferences, private val now: () -> Long = System::currentTimeMillis) {
    val on get() = sp.contains(LEFT)
    /** The amount that comes every month and the day it comes; 0 = none. */
    val monthly get() = sp.getLong(MONTHLY, 0)
    val day get() = sp.getInt(DAY, 0)
    val left get() = synchronized(LOCK) { roll(); max(0, sp.getLong(LEFT, 0) - sp.getLong(USED, 0)) }
    /** Of the whole amount, 0..1. */
    val part: Float get() { val l = left; val all = max(sp.getLong(LEFT, 0), monthly); return if (all <= 0) 0f else (l.toDouble() / all).toFloat().coerceIn(0f, 1f) }
    val low get() = part < 0.1f
    val last get() = sp.getLong(LAST, 0)
    val today get() = if (sp.getLong(TODAY_IS, -1) == date().toEpochDay()) sp.getLong(TODAY, 0) else 0
    val todayCount get() = if (sp.getLong(TODAY_IS, -1) == date().toEpochDay()) sp.getInt(TODAY_COUNT, 0) else 0
    /** Requests to a model whose price isn't known here. */
    val uncounted get() = sp.getInt(UNKNOWN, 0)

    fun set(left: Long, monthly: Long, day: Int) = synchronized(LOCK) {
        sp.edit().putLong(LEFT, left).putLong(USED, 0).putLong(SINCE, now()).putLong(MONTHLY, if (day > 0) monthly else 0).putInt(DAY, if (monthly > 0) day else 0).remove(UNKNOWN).apply()
    }
    fun off() = synchronized(LOCK) { sp.edit().apply { for (k in ALL) remove(k) }.apply() }
    /** Claude itself says that nothing is left. */
    fun empty() = synchronized(LOCK) { if (on) { roll(); sp.edit().putLong(USED, sp.getLong(LEFT, 0)).apply() } }

    /** Takes the price of an answer off. True: this one brought it under a tenth. */
    fun charge(model: String, usage: JSONObject): Boolean = synchronized(LOCK) {
        if (!on) return false
        roll()
        val c = cost(model, usage.optLong("input_tokens"), usage.optLong("cache_creation_input_tokens"), usage.optLong("cache_read_input_tokens"), usage.optLong("output_tokens"))
        val d = date().toEpochDay(); val same = sp.getLong(TODAY_IS, -1) == d; val was = low; val e = sp.edit()
        if (c == null) e.putInt(UNKNOWN, uncounted + 1)
        e.putLong(USED, sp.getLong(USED, 0) + (c ?: 0)).putLong(LAST, c ?: 0).putLong(TODAY_IS, d)
            .putLong(TODAY, (if (same) sp.getLong(TODAY, 0) else 0) + (c ?: 0)).putInt(TODAY_COUNT, (if (same) sp.getInt(TODAY_COUNT, 0) else 0) + 1).apply()
        !was && low
    }

    private fun date(): LocalDate = Instant.ofEpochMilli(now()).atZone(ZoneId.systemDefault()).toLocalDate()

    /** The month's credit came since the last look: what was left of the old one is gone, as Claude does it. */
    private fun roll() {
        if (!on || monthly <= 0 || day <= 0) return
        val t = date(); fun inMonth(m: LocalDate) = m.withDayOfMonth(minOf(day, m.lengthOfMonth()))
        val came = inMonth(t).let { if (it.isAfter(t)) inMonth(t.withDayOfMonth(1).minusMonths(1)) else it }.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (came > sp.getLong(SINCE, 0)) sp.edit().putLong(LEFT, monthly).putLong(USED, 0).putLong(SINCE, came).apply()
    }

    fun title() = if (left == 0L) "הקרדיט כנראה נגמר" else "נשארו בערך ${dollars(left)}"
    fun todayLine() = if (todayCount == 0) "היום עוד לא היה שימוש" else "היום: ${price(today)}, " + if (todayCount == 1) "בקשה אחת" else "$todayCount בקשות"
    /** Under an answer. */
    fun line() = "הבקשה האחרונה: ${price(last)} · ${title()}"

    private class Price(val input: Long, val output: Long, val read: Long)

    companion object {
        private val LOCK = Any()
        private const val LEFT = "credit_left"; private const val USED = "credit_used"; private const val SINCE = "credit_since"; private const val MONTHLY = "credit_monthly"; private const val DAY = "credit_day"
        private const val LAST = "credit_last"; private const val TODAY = "credit_today"; private const val TODAY_IS = "credit_today_is"; private const val TODAY_COUNT = "credit_today_count"; private const val UNKNOWN = "credit_unknown"
        private val ALL = listOf(LEFT, USED, SINCE, MONTHLY, DAY, LAST, TODAY, TODAY_IS, TODAY_COUNT, UNKNOWN)
        const val DOLLAR = 1_000_000_000L
        const val BALANCE_PAGE = "https://platform.claude.com/spending/billing"

        /** Billionths of a dollar for one token, from Claude's price list of December 2026. A model that isn't here isn't guessed. */
        private val PRICES = mapOf(
            "claude-haiku-5-5" to Price(100, 500, 10), "claude-haiku-4-5" to Price(1000, 5000, 100),
            "claude-sonnet-5-6" to Price(2000, 10_000, 100), "claude-sonnet-5-5" to Price(2000, 10_000, 100), "claude-sonnet-5" to Price(2000, 10_000, 200), "claude-sonnet-4-6" to Price(3000, 15_000, 300),
            "claude-opus-5-6" to Price(4000, 20_000, 200), "claude-opus-5-5" to Price(4000, 20_000, 200), "claude-opus-5" to Price(5000, 25_000, 500),
            "claude-opus-4-8" to Price(5000, 25_000, 500), "claude-opus-4-7" to Price(5000, 25_000, 500), "claude-opus-4-6" to Price(5000, 25_000, 500),
            "claude-fable-5-2" to Price(8000, 40_000, 200), "claude-fable-5-1" to Price(10_000, 50_000, 1000), "claude-fable-5" to Price(10_000, 50_000, 1000),
        )

        fun cost(model: String, input: Long, written: Long, read: Long, output: Long): Long? {
            val p = PRICES[model.replace(Regex("-\\d{8}$"), "")] ?: return null
            val long = if (model.startsWith("claude-haiku-5-5") && input + written + read > 100_000) 5 else 1
            return (input * p.input + written * p.input * 5 / 4 + read * p.read + output * p.output) * long
        }

        /** Rounded down: never more than there is. */
        fun dollars(n: Long) = "$" + "%d.%02d".format(java.util.Locale.ROOT, n / DOLLAR, n % DOLLAR / (DOLLAR / 100))
        fun price(n: Long) = when { n == 0L -> "בלי עלות"; n < DOLLAR / 100 -> "פחות מסנט"; n < DOLLAR / 50 -> "סנט אחד"; n < DOLLAR -> "${n / (DOLLAR / 100)} סנט"; else -> dollars(n) }

        /** What the user typed: "200", "$187.42", "187,42"; null = not an amount. */
        fun amount(s: String): Long? {
            val t = s.filter { it.isDigit() || it == '.' || it == ',' }.replace(Regex(",(?=\\d{3}(\\D|$))"), "").replace(',', '.')
            return t.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 && it < java.math.BigDecimal(1_000_000) }?.multiply(java.math.BigDecimal(DOLLAR))?.toLong()
        }
    }
}
