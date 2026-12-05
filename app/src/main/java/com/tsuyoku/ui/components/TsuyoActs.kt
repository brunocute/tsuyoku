package com.tsuyoku.ui.components

import java.time.LocalDate
import java.time.MonthDay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Item 16: Tsuyo's variations and interactions, as data. Each act is a short movement (hop, tilt,
 * wag, squash…), an eye style and an optional little effect in his own colours. His shape and
 * colours never change. Listed in design/TSUYO.md. Workouts still use the plain [Tsuyo] (breathing
 * and blinking only); acts play only outside a set.
 */
enum class TsuyoEyes { READY, FOCUSED, CHEERING, RESTING, WIDE, WINK, LOOK_LEFT, LOOK_RIGHT, LOOK_UP, DIZZY, SQUINT_HAPPY }

/** Small effects drawn around him, in lime, royal blue or white only. */
enum class TsuyoEffect { ZZZ, SPARKLES, NOTE, DROP, RAIN, SNOW, LEAF, STAR, EXCLAIM, QUESTION, HEART, SUN, PUFF, CONFETTI, RIPPLE, STEAM, MOON, BOLT, FOG, WIND, FIREWORK, FLOWER, PUMPKIN_GLOW, GIFT, NUMBER }

/** How he moves. All are short, calm curves; with "remove animations" none of them move. */
enum class TsuyoMotion { NONE, HOP, DOUBLE_HOP, BIG_HOP, BOUNCE, TILT_LEFT, TILT_RIGHT, WAG, EAR_WIGGLE, SHAKE, SQUASH, STRETCH, SWAY, LOOK_AROUND, BOW, NOD, SPIN, SHIVER, FLOP, PEEK, DANCE, WOBBLE, LEAN_BACK, TIPTOE, SCOOT, PROUD }

enum class TsuyoTrigger { TAP, HOLD, DRAG_RELEASE, MANY_TAPS, IDLE, GREET_TIME, WEATHER, STREAK, GOALS, SEASON }

data class TsuyoAct(
    val id: String,
    val name: String,
    val trigger: TsuyoTrigger,
    val motion: TsuyoMotion,
    val eyes: TsuyoEyes,
    val effect: TsuyoEffect? = null,
    val ms: Int = 1_400,
    /** When it fits: a time of day, weather, season or count (checked by [TsuyoSituation.fits]). */
    val tag: String = "",
)

/** What's true right now, so the right acts can play. Nothing here is stored. */
data class TsuyoSituation(
    val hour: Int = 12,
    val date: LocalDate = LocalDate.of(2026, 6, 1),
    /** SkyCondition name or null when the weather is unknown. */
    val weather: String? = null,
    val windy: Boolean = false,
    val night: Boolean = false,
    val streak: Int = 0,
    val goalsMet: Boolean = false,
) {
    val timeTag: String get() = when (hour) {
        in 5..8 -> "dawn"; in 9..11 -> "morning"; in 12..13 -> "noon"; in 14..17 -> "afternoon"; in 18..21 -> "evening"; else -> "night"
    }

    /** Fixed-date and seasonal looks (northern-hemisphere seasons; dates are the same everywhere). */
    val seasonTags: Set<String> get() {
        val md = MonthDay.from(date)
        val t = mutableSetOf<String>()
        if (md == MonthDay.of(1, 1)) t += "new_year"
        if (md == MonthDay.of(2, 14)) t += "valentine"
        if (md == MonthDay.of(3, 14)) t += "pi_day"
        if (md == MonthDay.of(4, 1)) t += "april_fool"
        if (md == MonthDay.of(5, 5)) t += "kodomo"      // Children's Day, Japan
        if (md == MonthDay.of(7, 7)) t += "tanabata"
        if (md == MonthDay.of(10, 31)) t += "halloween"
        if (md == MonthDay.of(12, 24) || md == MonthDay.of(12, 25)) t += "winter_holiday"
        if (md == MonthDay.of(12, 31)) t += "new_year_eve"
        t += when (date.monthValue) { 3, 4, 5 -> "spring"; 6, 7, 8 -> "summer"; 9, 10, 11 -> "autumn"; else -> "winter" }
        return t
    }

    fun fits(a: TsuyoAct): Boolean = when (a.trigger) {
        TsuyoTrigger.GREET_TIME -> a.tag == timeTag
        TsuyoTrigger.WEATHER -> when (a.tag) {
            "windy" -> windy
            "clear_night" -> weather == "CLEAR" && night
            "clear" -> weather == "CLEAR" && !night
            else -> weather != null && a.tag == weather.lowercase()
        }
        TsuyoTrigger.STREAK -> a.tag.toIntOrNull()?.let { streak >= it } ?: false
        TsuyoTrigger.GOALS -> goalsMet
        TsuyoTrigger.SEASON -> a.tag in seasonTags
        else -> true
    }
}

object TsuyoActs {
    private fun a(id: String, name: String, tr: TsuyoTrigger, m: TsuyoMotion, e: TsuyoEyes, fx: TsuyoEffect? = null, ms: Int = 1_400, tag: String = "") =
        TsuyoAct(id, name, tr, m, e, fx, ms, tag)

    private val T = TsuyoTrigger.TAP
    private val H = TsuyoTrigger.HOLD
    private val D = TsuyoTrigger.DRAG_RELEASE
    private val MT = TsuyoTrigger.MANY_TAPS
    private val I = TsuyoTrigger.IDLE
    private val G = TsuyoTrigger.GREET_TIME
    private val W = TsuyoTrigger.WEATHER
    private val S = TsuyoTrigger.STREAK
    private val GO = TsuyoTrigger.GOALS
    private val SE = TsuyoTrigger.SEASON

    val all: List<TsuyoAct> = listOf(
        // Taps (24)
        a("tap_hop", "Little hop", T, TsuyoMotion.HOP, TsuyoEyes.CHEERING),
        a("tap_double", "Double hop", T, TsuyoMotion.DOUBLE_HOP, TsuyoEyes.CHEERING),
        a("tap_wag", "Tail wag", T, TsuyoMotion.WAG, TsuyoEyes.SQUINT_HAPPY),
        a("tap_ears", "Ear wiggle", T, TsuyoMotion.EAR_WIGGLE, TsuyoEyes.READY),
        a("tap_wink", "Wink", T, TsuyoMotion.TILT_RIGHT, TsuyoEyes.WINK),
        a("tap_surprise", "Surprised", T, TsuyoMotion.BOUNCE, TsuyoEyes.WIDE, TsuyoEffect.EXCLAIM),
        a("tap_curious", "Curious tilt", T, TsuyoMotion.TILT_LEFT, TsuyoEyes.READY, TsuyoEffect.QUESTION),
        a("tap_squish", "Squish", T, TsuyoMotion.SQUASH, TsuyoEyes.RESTING),
        a("tap_spin", "Happy spin", T, TsuyoMotion.SPIN, TsuyoEyes.CHEERING, TsuyoEffect.SPARKLES, 1_600),
        a("tap_nod", "Nod", T, TsuyoMotion.NOD, TsuyoEyes.READY),
        a("tap_shake", "Head shake", T, TsuyoMotion.SHAKE, TsuyoEyes.FOCUSED),
        a("tap_bow", "Polite bow", T, TsuyoMotion.BOW, TsuyoEyes.RESTING),
        a("tap_peek", "Peekaboo", T, TsuyoMotion.PEEK, TsuyoEyes.WIDE),
        a("tap_dance", "Tiny dance", T, TsuyoMotion.DANCE, TsuyoEyes.CHEERING, TsuyoEffect.NOTE, 1_800),
        a("tap_heart", "Fond look", T, TsuyoMotion.SWAY, TsuyoEyes.SQUINT_HAPPY, TsuyoEffect.HEART),
        a("tap_star", "Star hop", T, TsuyoMotion.BIG_HOP, TsuyoEyes.CHEERING, TsuyoEffect.STAR),
        a("tap_look_l", "Looks left", T, TsuyoMotion.NONE, TsuyoEyes.LOOK_LEFT),
        a("tap_look_r", "Looks right", T, TsuyoMotion.NONE, TsuyoEyes.LOOK_RIGHT),
        a("tap_look_up", "Looks up", T, TsuyoMotion.LEAN_BACK, TsuyoEyes.LOOK_UP),
        a("tap_tiptoe", "Tiptoe", T, TsuyoMotion.TIPTOE, TsuyoEyes.READY),
        a("tap_scoot", "Scoot", T, TsuyoMotion.SCOOT, TsuyoEyes.FOCUSED, TsuyoEffect.PUFF),
        a("tap_wobble", "Wobble", T, TsuyoMotion.WOBBLE, TsuyoEyes.WIDE),
        a("tap_proud", "Proud chest", T, TsuyoMotion.PROUD, TsuyoEyes.SQUINT_HAPPY),
        a("tap_ripple", "Ripple", T, TsuyoMotion.SQUASH, TsuyoEyes.CHEERING, TsuyoEffect.RIPPLE),
        // Hold (8)
        a("hold_purr", "Purr", H, TsuyoMotion.SWAY, TsuyoEyes.RESTING, TsuyoEffect.HEART, 1_800),
        a("hold_snuggle", "Snuggle", H, TsuyoMotion.SQUASH, TsuyoEyes.SQUINT_HAPPY, ms = 1_600),
        a("hold_flop", "Flop", H, TsuyoMotion.FLOP, TsuyoEyes.RESTING, ms = 1_800),
        a("hold_sleepy", "Sleepy hold", H, TsuyoMotion.SWAY, TsuyoEyes.RESTING, TsuyoEffect.ZZZ, 2_000),
        a("hold_giggle", "Giggle", H, TsuyoMotion.SHIVER, TsuyoEyes.SQUINT_HAPPY, TsuyoEffect.SPARKLES),
        a("hold_wag_slow", "Slow wag", H, TsuyoMotion.WAG, TsuyoEyes.RESTING, ms = 2_000),
        a("hold_ears_down", "Ears relax", H, TsuyoMotion.BOW, TsuyoEyes.RESTING, ms = 1_600),
        a("hold_glow", "Warm glow", H, TsuyoMotion.NONE, TsuyoEyes.SQUINT_HAPPY, TsuyoEffect.SUN, 1_800),
        // Drag release (6)
        a("drag_boing", "Boing back", D, TsuyoMotion.BOUNCE, TsuyoEyes.WIDE),
        a("drag_dizzy", "Bit dizzy", D, TsuyoMotion.WOBBLE, TsuyoEyes.DIZZY, TsuyoEffect.STAR),
        a("drag_land", "Soft landing", D, TsuyoMotion.SQUASH, TsuyoEyes.CHEERING, TsuyoEffect.PUFF),
        a("drag_shakeoff", "Shake off", D, TsuyoMotion.SHAKE, TsuyoEyes.RESTING),
        a("drag_wheee", "Wheee", D, TsuyoMotion.DOUBLE_HOP, TsuyoEyes.CHEERING, TsuyoEffect.SPARKLES),
        a("drag_huff", "Little huff", D, TsuyoMotion.NOD, TsuyoEyes.FOCUSED, TsuyoEffect.STEAM),
        // Many taps (4)
        a("many_dizzy", "Spinning stars", MT, TsuyoMotion.WOBBLE, TsuyoEyes.DIZZY, TsuyoEffect.STAR, 1_800),
        a("many_giggles", "Ticklish", MT, TsuyoMotion.SHIVER, TsuyoEyes.SQUINT_HAPPY, TsuyoEffect.SPARKLES),
        a("many_hide", "Hides a moment", MT, TsuyoMotion.PEEK, TsuyoEyes.RESTING, ms = 1_800),
        a("many_party", "Party hops", MT, TsuyoMotion.DANCE, TsuyoEyes.CHEERING, TsuyoEffect.CONFETTI, 2_000),
        // Idle moments (14)
        a("idle_yawn", "Yawn", I, TsuyoMotion.STRETCH, TsuyoEyes.RESTING, ms = 1_800),
        a("idle_look", "Looks around", I, TsuyoMotion.LOOK_AROUND, TsuyoEyes.READY, ms = 2_000),
        a("idle_scratch", "Ear flick", I, TsuyoMotion.EAR_WIGGLE, TsuyoEyes.RESTING),
        a("idle_wag", "Lazy wag", I, TsuyoMotion.WAG, TsuyoEyes.READY, ms = 1_800),
        a("idle_sit", "Sits back", I, TsuyoMotion.LEAN_BACK, TsuyoEyes.RESTING),
        a("idle_hum", "Hums", I, TsuyoMotion.SWAY, TsuyoEyes.RESTING, TsuyoEffect.NOTE, 2_000),
        a("idle_daydream", "Daydream", I, TsuyoMotion.NONE, TsuyoEyes.LOOK_UP, TsuyoEffect.STAR, 2_000),
        a("idle_stretch", "Stretch", I, TsuyoMotion.STRETCH, TsuyoEyes.FOCUSED, ms = 1_800),
        a("idle_hop", "Restless hop", I, TsuyoMotion.HOP, TsuyoEyes.READY),
        a("idle_peek_l", "Peeks left", I, TsuyoMotion.TILT_LEFT, TsuyoEyes.LOOK_LEFT),
        a("idle_peek_r", "Peeks right", I, TsuyoMotion.TILT_RIGHT, TsuyoEyes.LOOK_RIGHT),
        a("idle_tiptoe", "On tiptoes", I, TsuyoMotion.TIPTOE, TsuyoEyes.LOOK_UP),
        a("idle_nap", "Tiny nap", I, TsuyoMotion.SWAY, TsuyoEyes.RESTING, TsuyoEffect.ZZZ, 2_400),
        a("idle_shake", "Fur shake", I, TsuyoMotion.SHIVER, TsuyoEyes.RESTING),
        // Time of day greetings (6)
        a("time_dawn", "Dawn stretch", G, TsuyoMotion.STRETCH, TsuyoEyes.RESTING, TsuyoEffect.SUN, 1_800, "dawn"),
        a("time_morning", "Morning hop", G, TsuyoMotion.HOP, TsuyoEyes.CHEERING, TsuyoEffect.SUN, tag = "morning"),
        a("time_noon", "Noon nod", G, TsuyoMotion.NOD, TsuyoEyes.READY, tag = "noon"),
        a("time_afternoon", "Afternoon wag", G, TsuyoMotion.WAG, TsuyoEyes.READY, tag = "afternoon"),
        a("time_evening", "Evening sway", G, TsuyoMotion.SWAY, TsuyoEyes.RESTING, TsuyoEffect.MOON, 1_800, "evening"),
        a("time_night", "Sleepy night", G, TsuyoMotion.SWAY, TsuyoEyes.RESTING, TsuyoEffect.ZZZ, 2_000, "night"),
        // Weather (12)
        a("wx_clear", "Basks in sun", W, TsuyoMotion.LEAN_BACK, TsuyoEyes.SQUINT_HAPPY, TsuyoEffect.SUN, 1_800, "clear"),
        a("wx_clear_night", "Stargazes", W, TsuyoMotion.NONE, TsuyoEyes.LOOK_UP, TsuyoEffect.STAR, 2_000, "clear_night"),
        a("wx_partly", "Cloud watch", W, TsuyoMotion.LOOK_AROUND, TsuyoEyes.LOOK_UP, ms = 1_800, tag = "partly"),
        a("wx_cloudy", "Grey day shrug", W, TsuyoMotion.NOD, TsuyoEyes.RESTING, tag = "cloudy"),
        a("wx_fog", "Lost in fog", W, TsuyoMotion.LOOK_AROUND, TsuyoEyes.WIDE, TsuyoEffect.FOG, 2_000, "fog"),
        a("wx_drizzle", "Catches drizzle", W, TsuyoMotion.LOOK_AROUND, TsuyoEyes.LOOK_UP, TsuyoEffect.DROP, 1_800, "drizzle"),
        a("wx_rain", "Shakes off rain", W, TsuyoMotion.SHIVER, TsuyoEyes.RESTING, TsuyoEffect.RAIN, 1_800, "rain"),
        a("wx_thunder", "Thunder jump", W, TsuyoMotion.BIG_HOP, TsuyoEyes.WIDE, TsuyoEffect.BOLT, tag = "thunder"),
        a("wx_snow", "Snow catch", W, TsuyoMotion.HOP, TsuyoEyes.CHEERING, TsuyoEffect.SNOW, 1_800, "snow"),
        a("wx_wind", "Ears in the wind", W, TsuyoMotion.EAR_WIGGLE, TsuyoEyes.SQUINT_HAPPY, TsuyoEffect.WIND, 1_800, "windy"),
        a("wx_wind_lean", "Leans into wind", W, TsuyoMotion.TILT_RIGHT, TsuyoEyes.FOCUSED, TsuyoEffect.WIND, 1_800, "windy"),
        a("wx_snow_shiver", "Chilly shiver", W, TsuyoMotion.SHIVER, TsuyoEyes.RESTING, TsuyoEffect.SNOW, tag = "snow"),
        // Streaks (6)
        a("streak_3", "Three-day hop", S, TsuyoMotion.DOUBLE_HOP, TsuyoEyes.CHEERING, TsuyoEffect.NUMBER, tag = "3"),
        a("streak_7", "Week streak spin", S, TsuyoMotion.SPIN, TsuyoEyes.CHEERING, TsuyoEffect.SPARKLES, 1_600, "7"),
        a("streak_14", "Two-week proud", S, TsuyoMotion.PROUD, TsuyoEyes.SQUINT_HAPPY, TsuyoEffect.STAR, tag = "14"),
        a("streak_30", "Month streak dance", S, TsuyoMotion.DANCE, TsuyoEyes.CHEERING, TsuyoEffect.CONFETTI, 2_000, "30"),
        a("streak_100", "Hundred-day firework", S, TsuyoMotion.BIG_HOP, TsuyoEyes.CHEERING, TsuyoEffect.FIREWORK, 2_200, "100"),
        a("streak_365", "Year of strength", S, TsuyoMotion.SPIN, TsuyoEyes.SQUINT_HAPPY, TsuyoEffect.FIREWORK, 2_400, "365"),
        // Goals (4)
        a("goal_cheer", "Goals met cheer", GO, TsuyoMotion.DOUBLE_HOP, TsuyoEyes.CHEERING, TsuyoEffect.CONFETTI, 1_800),
        a("goal_bow", "Bows to you", GO, TsuyoMotion.BOW, TsuyoEyes.SQUINT_HAPPY, TsuyoEffect.SPARKLES, 1_600),
        a("goal_proud", "Proud of you", GO, TsuyoMotion.PROUD, TsuyoEyes.CHEERING, TsuyoEffect.STAR),
        a("goal_rest", "Earned a rest", GO, TsuyoMotion.FLOP, TsuyoEyes.RESTING, TsuyoEffect.HEART, 1_800),
        // Seasons and dates (17)
        a("se_new_year", "New year firework", SE, TsuyoMotion.BIG_HOP, TsuyoEyes.CHEERING, TsuyoEffect.FIREWORK, 2_000, "new_year"),
        a("se_nye", "Countdown wiggle", SE, TsuyoMotion.DANCE, TsuyoEyes.WIDE, TsuyoEffect.SPARKLES, 1_800, "new_year_eve"),
        a("se_valentine", "Valentine hearts", SE, TsuyoMotion.SWAY, TsuyoEyes.SQUINT_HAPPY, TsuyoEffect.HEART, 1_800, "valentine"),
        a("se_pi", "Pi day spin", SE, TsuyoMotion.SPIN, TsuyoEyes.LOOK_UP, TsuyoEffect.NUMBER, 1_600, "pi_day"),
        a("se_april", "Backwards hop", SE, TsuyoMotion.SCOOT, TsuyoEyes.WINK, TsuyoEffect.QUESTION, tag = "april_fool"),
        a("se_kodomo", "Children's Day hop", SE, TsuyoMotion.DOUBLE_HOP, TsuyoEyes.CHEERING, TsuyoEffect.WIND, tag = "kodomo"),
        a("se_tanabata", "Wish on a star", SE, TsuyoMotion.TIPTOE, TsuyoEyes.LOOK_UP, TsuyoEffect.STAR, 2_000, "tanabata"),
        a("se_halloween", "Spooky peek", SE, TsuyoMotion.PEEK, TsuyoEyes.WIDE, TsuyoEffect.PUMPKIN_GLOW, 1_800, "halloween"),
        a("se_holiday", "Present wiggle", SE, TsuyoMotion.WOBBLE, TsuyoEyes.CHEERING, TsuyoEffect.GIFT, 1_800, "winter_holiday"),
        a("se_spring", "Spring flower", SE, TsuyoMotion.SWAY, TsuyoEyes.SQUINT_HAPPY, TsuyoEffect.FLOWER, 1_800, "spring"),
        a("se_spring_hop", "Spring bounce", SE, TsuyoMotion.BOUNCE, TsuyoEyes.CHEERING, TsuyoEffect.FLOWER, tag = "spring"),
        a("se_summer", "Summer heat", SE, TsuyoMotion.SQUASH, TsuyoEyes.RESTING, TsuyoEffect.STEAM, tag = "summer"),
        a("se_summer_sun", "Summer sun", SE, TsuyoMotion.LEAN_BACK, TsuyoEyes.SQUINT_HAPPY, TsuyoEffect.SUN, tag = "summer"),
        a("se_autumn", "Falling leaf", SE, TsuyoMotion.LOOK_AROUND, TsuyoEyes.LOOK_UP, TsuyoEffect.LEAF, 1_800, "autumn"),
        a("se_autumn_pounce", "Leaf pounce", SE, TsuyoMotion.BIG_HOP, TsuyoEyes.FOCUSED, TsuyoEffect.LEAF, tag = "autumn"),
        a("se_winter", "Winter shiver", SE, TsuyoMotion.SHIVER, TsuyoEyes.RESTING, TsuyoEffect.SNOW, tag = "winter"),
        a("se_winter_breath", "Frosty breath", SE, TsuyoMotion.NOD, TsuyoEyes.READY, TsuyoEffect.STEAM, tag = "winter"),
    )

    val byId: Map<String, TsuyoAct> = all.associateBy { it.id }

    /** 1 in 1000 taps outside a workout (16b). */
    const val RARE_ODDS = 1_000
    fun rareTap(rnd: Random): Boolean = rnd.nextInt(RARE_ODDS) == 0

    /** Taps within this window count toward "many taps". */
    const val MANY_TAPS = 5
    const val MANY_TAPS_MS = 2_500L

    /**
     * The act for [trigger]. Taps sometimes (1 in 4) play something that fits the moment instead
     * (weather, time, season), so the situational looks are found by playing, not only on arrival.
     * Never repeats [last] if anything else fits.
     */
    fun pick(trigger: TsuyoTrigger, s: TsuyoSituation, rnd: Random, last: String? = null): TsuyoAct? {
        val situational = listOf(TsuyoTrigger.WEATHER, TsuyoTrigger.GREET_TIME, TsuyoTrigger.SEASON)
        val pool = when {
            trigger == TsuyoTrigger.TAP && rnd.nextInt(4) == 0 ->
                all.filter { it.trigger in situational && s.fits(it) }.ifEmpty { all.filter { it.trigger == TsuyoTrigger.TAP } }
            else -> all.filter { it.trigger == trigger && s.fits(it) }
        }
        if (pool.isEmpty()) return null
        val fresh = pool.filter { it.id != last }.ifEmpty { pool }
        // Streaks: the biggest milestone reached wins.
        if (trigger == TsuyoTrigger.STREAK) return fresh.maxByOrNull { it.tag.toIntOrNull() ?: 0 }
        return fresh[rnd.nextInt(fresh.size)]
    }

    /** What to play when Home appears: date first, then goals, a new streak, weather, time of day. */
    fun greeting(s: TsuyoSituation, rnd: Random): TsuyoAct? =
        sequenceOf(TsuyoTrigger.SEASON, TsuyoTrigger.GOALS, TsuyoTrigger.STREAK, TsuyoTrigger.WEATHER, TsuyoTrigger.GREET_TIME)
            .mapNotNull { tr ->
                when (tr) {
                    // Special dates always; ordinary seasons (spring…) only sometimes.
                    TsuyoTrigger.SEASON -> {
                        val special = all.filter { it.trigger == tr && s.fits(it) && it.tag !in SEASONS }
                        if (special.isNotEmpty()) special[rnd.nextInt(special.size)]
                        else if (rnd.nextInt(3) == 0) pick(tr, s, rnd) else null
                    }
                    // A streak greets only on the day it reaches a milestone.
                    TsuyoTrigger.STREAK -> if (s.streak in MILESTONES) pick(tr, s, rnd) else null
                    else -> pick(tr, s, rnd)
                }
            }.firstOrNull()

    private val SEASONS = setOf("spring", "summer", "autumn", "winter")
    val MILESTONES = setOf(3, 7, 14, 30, 100, 365)
}

/** Where Tsuyo is at one moment of an act, in his drawing's own units. */
data class TsuyoPose(
    val dx: Float = 0f, val dy: Float = 0f, val rot: Float = 0f,
    val sx: Float = 1f, val sy: Float = 1f,
    val ear: Float = 0f, val tail: Float = 0f,
) {
    companion object {
        val REST = TsuyoPose()

        /** The pose at [t] (0..1) of [m]. Every motion starts and ends at rest, so acts chain smoothly. */
        fun of(m: TsuyoMotion, t: Float): TsuyoPose {
            val e = sin(PI * t).toFloat()             // 0 → 1 → 0
            fun osc(n: Int) = sin(2 * PI * n * t).toFloat() * e
            fun hop(h: Float, n: Int = 1): Float { val p = (t * n) % 1f; return -h * 4 * p * (1 - p) }
            return when (m) {
                TsuyoMotion.NONE -> REST
                TsuyoMotion.HOP -> TsuyoPose(dy = hop(14f), sy = 1f + 0.04f * e, sx = 1f - 0.03f * e)
                TsuyoMotion.DOUBLE_HOP -> TsuyoPose(dy = hop(11f, 2))
                TsuyoMotion.BIG_HOP -> TsuyoPose(dy = hop(24f), rot = 6f * osc(1))
                TsuyoMotion.BOUNCE -> TsuyoPose(sx = 1f + 0.08f * osc(2), sy = 1f - 0.08f * osc(2))
                TsuyoMotion.TILT_LEFT -> TsuyoPose(rot = -12f * e)
                TsuyoMotion.TILT_RIGHT -> TsuyoPose(rot = 12f * e)
                TsuyoMotion.WAG -> TsuyoPose(tail = 18f * osc(3))
                TsuyoMotion.EAR_WIGGLE -> TsuyoPose(ear = 10f * osc(3))
                TsuyoMotion.SHAKE -> TsuyoPose(rot = 7f * osc(3))
                TsuyoMotion.SQUASH -> TsuyoPose(sx = 1f + 0.1f * e, sy = 1f - 0.12f * e)
                TsuyoMotion.STRETCH -> TsuyoPose(sx = 1f - 0.05f * e, sy = 1f + 0.1f * e, ear = -6f * e)
                TsuyoMotion.SWAY -> TsuyoPose(rot = 5f * osc(1), dx = 3f * osc(1))
                TsuyoMotion.LOOK_AROUND -> TsuyoPose(rot = 6f * sin(2 * PI * t).toFloat())
                TsuyoMotion.BOW -> TsuyoPose(rot = 14f * e, dy = 3f * e, ear = 8f * e)
                TsuyoMotion.NOD -> TsuyoPose(rot = 6f * abs(osc(2)))
                TsuyoMotion.SPIN -> TsuyoPose(rot = 360f * MockupEase.transform(t), dy = hop(10f))
                TsuyoMotion.SHIVER -> TsuyoPose(dx = 2f * sin(2 * PI * 9 * t).toFloat() * e)
                TsuyoMotion.FLOP -> TsuyoPose(sy = 1f - 0.22f * e, sx = 1f + 0.14f * e, ear = 14f * e)
                TsuyoMotion.PEEK -> TsuyoPose(dy = 30f * e, sy = 1f - 0.1f * e)
                TsuyoMotion.DANCE -> TsuyoPose(dy = hop(8f, 4), rot = 9f * osc(2))
                TsuyoMotion.WOBBLE -> TsuyoPose(rot = 10f * sin(2 * PI * 2.5 * t).toFloat() * (1 - t))
                TsuyoMotion.LEAN_BACK -> TsuyoPose(rot = -8f * e, dx = -3f * e)
                TsuyoMotion.TIPTOE -> TsuyoPose(dy = -6f * e, sy = 1f + 0.05f * e)
                TsuyoMotion.SCOOT -> TsuyoPose(dx = -14f * e)
                TsuyoMotion.PROUD -> TsuyoPose(sy = 1f + 0.06f * e, rot = -5f * e, dy = -3f * e)
            }
        }
    }
}
