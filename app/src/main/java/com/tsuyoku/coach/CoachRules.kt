package com.tsuyoku.coach

import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * The coach's rules (TRAINER.md 3–8). Pure and tested: the starting level, the week planner,
 * sessions, adapting after each session, breaks, missed sessions and the safety rules. The local
 * AI never changes anything decided here.
 */
object CoachRules {
    const val BUFFER_MIN = 30
    const val SLEEP_GAP_MIN = 60
    const val DAY_START_MIN = 6 * 60
    const val MAX_SETS = 4
    const val TEEN_MAX_REPS = com.tsuyoku.trainer.Coach.TEEN_MAX_REPS
    const val TEEN_MAX_SECONDS = com.tsuyoku.trainer.Coach.TEEN_MAX_SECONDS
    const val ADULT_MAX_REPS = 25
    const val ADULT_MAX_SECONDS = 120
    const val BREAK_DAYS = 14
    const val PAIN_PAUSE_DAYS = 7L
    const val EXAM_MIN = 10
    private const val SLOT_STEP_MIN = 15

    fun mins(sec: Int): String = if (sec % 60 == 0) "${sec / 60} min" else "${sec / 60}:${"%02d".format(sec % 60)} min"

    /** The latest a session may end: an hour before sleep (sleep after midnight counts as late evening). */
    fun sleepLine(sleepMin: Int): Int = min(24 * 60, (if (sleepMin < DAY_START_MIN) sleepMin + 24 * 60 else sleepMin) - SLEEP_GAP_MIN)

    /** Weekly running may rise about 10% at most. */
    fun runCap(lastWeek: Int): Int = if (lastWeek <= 0) UNCAPPED else ceil(lastWeek * 1.1).toInt()

    /** No running last week to grow from: the run ladder's own amounts apply. */
    private const val UNCAPPED = 100_000

    private fun repCap(teen: Boolean) = if (teen) TEEN_MAX_REPS else ADULT_MAX_REPS
    private fun secCap(teen: Boolean) = if (teen) TEEN_MAX_SECONDS else ADULT_MAX_SECONDS
    private fun cap(step: Step, teen: Boolean) = when (step.unit) {
        StepUnit.REPS -> repCap(teen)
        StepUnit.SECONDS -> secCap(teen)
        else -> 20
    }
    private fun inc(step: Step) = if (step.unit == StepUnit.SECONDS) 3 else 1

    /** Where a new step starts: 1–2 sets, a bit under the pass amount. */
    private fun startAt(id: LadderId, index: Int, teen: Boolean, done: Int? = null, sets: Int? = null): LadderState {
        val step = Ladders.steps(id)[index]
        val pass = Ladders.passAmount(step, teen)
        val floor = if (step.unit == StepUnit.SECONDS) 10 else 1
        val amount = when {
            done != null && done > 0 -> (done - if (step.unit == StepUnit.SECONDS) 5 else 2).coerceIn(min(floor, pass), pass)
            step.unit == StepUnit.SECONDS -> max(min(floor, pass), (pass * 0.6).toInt() / 5 * 5)
            else -> max(1, (pass * 0.6).toInt())
        }
        return LadderState(id, index, (sets ?: min(2, step.passSets)).coerceIn(1, MAX_SETS), min(amount, cap(step, teen)), step.restSec)
    }

    /** The first step this equipment allows at or above [index], else [index] (the ladder is locked anyway). */
    private fun place(id: LadderId, index: Int, eq: Set<Equipment>) = Ladders.allowedFrom(id, index, eq) ?: index

    /** The starting level from the checks (TRAINER.md 3). No max tests; skipped checks start at step 1. */
    fun begin(setup: CoachSetup, start: StartLevel, teen: Boolean, today: LocalDate): CoachState {
        val eq = setup.equipment
        fun at(id: LadderId, index: Int, done: Int? = null, sets: Int? = null) = startAt(id, place(id, index, eq), teen, done, sets)

        val p = start.pullUps ?: 0
        val pull = when {
            p >= 3 -> at(LadderId.PULL_UP, 5, done = p, sets = 3)
            p >= 1 -> at(LadderId.PULL_UP, 5).copy(amount = 1)
            (start.deadHangSec ?: 0) >= 30 -> at(LadderId.PULL_UP, 1)
            else -> at(LadderId.PULL_UP, 0, done = start.deadHangSec?.let { it / 5 * 5 + 5 })
        }
        val push = start.pushUp.let { c ->
            when {
                c == null || c.reps <= 0 -> at(LadderId.PUSH_UP, 0)
                c.variant == PushVariant.WALL -> at(LadderId.PUSH_UP, 0, c.reps)
                c.variant == PushVariant.INCLINE -> at(LadderId.PUSH_UP, if (Ladders.allowed(Ladders.steps(LadderId.PUSH_UP)[1], eq)) 1 else 2, c.reps)
                c.variant == PushVariant.KNEE -> at(LadderId.PUSH_UP, 2, c.reps)
                c.reps >= 15 -> at(LadderId.PUSH_UP, 4, c.reps)
                else -> at(LadderId.PUSH_UP, 3, c.reps)
            }
        }
        val squat = start.squats.let { r ->
            when {
                r == null || r < 5 -> at(LadderId.SQUAT, 0)
                r >= 25 -> at(LadderId.SQUAT, 2, r)
                else -> at(LadderId.SQUAT, 1, r)
            }
        }
        val core = start.plankSec.let { s ->
            when {
                s == null || s < 20 -> at(LadderId.CORE, 0, s)
                s < 45 -> at(LadderId.CORE, 1, s)
                s < 75 -> at(LadderId.CORE, 2, s)
                else -> at(LadderId.CORE, 3)
            }
        }
        val ladders = listOf(pull, push, at(LadderId.DIP, 0), at(LadderId.MUSCLE_UP, 0), squat, core, at(LadderId.RUN, 0))
        return CoachState(setup, ladders, teen, bestPullUps = start.pullUps, measured = start.measured)
    }

    // ---------- the week ----------

    /** Why there is no plan right now (TRAINER.md 8), or null. */
    fun blocked(st: CoachState): String? {
        val l = st.setup.limits
        if (l.doctor && !l.cleared) return "A doctor has told you to limit exercise, so the coach won't plan anything until you say they've cleared you. Your safety comes first."
        if (l.hurtsNow || st.setup.goal.pain) return "Something hurts, so the coach won't plan training yet. Rest it, tell a parent or adult, and see a doctor if it's sharp, swollen or doesn't go away. Tap \"It's fine now\" once it no longer hurts."
        return null
    }

    fun week(st: CoachState, weekStart: LocalDate, teen: Boolean = st.teen): WeekResult {
        blocked(st)?.let { return WeekResult.Blocked(it) }
        val length = if (st.examWeek) EXAM_MIN else st.setup.sessionMin
        val plan = build(st, weekStart, length, teen)
        if (plan.days.any { it.session != null }) return WeekResult.Ready(plan)
        if (length > EXAM_MIN) {
            val offer = build(st, weekStart, EXAM_MIN, teen)
            return WeekResult.NoTime(offer.takeIf { o -> o.days.any { it.session != null } })
        }
        return WeekResult.NoTime(null)
    }

    private fun clear(start: Int, end: Int, blocks: List<BusyBlock>) =
        blocks.all { b -> end + BUFFER_MIN <= b.startMin || start >= b.endMin + BUFFER_MIN }

    private fun window(t: TimeOfDay, sleepMin: Int): IntRange = when (t) {
        TimeOfDay.MORNING -> DAY_START_MIN until 12 * 60
        TimeOfDay.AFTERNOON -> 12 * 60 until 17 * 60
        TimeOfDay.EVENING -> 17 * 60 until sleepLine(sleepMin)
        TimeOfDay.ANY -> DAY_START_MIN until sleepLine(sleepMin)
    }

    /** The first start in [t]'s window where [length] minutes fit clear of every block and before the sleep line. */
    fun slot(date: LocalDate, setup: CoachSetup, length: Int, t: TimeOfDay = setup.preferred): Int? {
        val blocks = setup.busy.filter { date.dayOfWeek in it.days }
        val line = sleepLine(setup.sleepMin)
        val w = window(t, setup.sleepMin)
        var s = w.first
        while (s <= w.last && s + length <= line) {
            if (clear(s, s + length, blocks)) return s
            s += SLOT_STEP_MIN
        }
        return null
    }

    /** Non-adjacent day sets (the week wraps), best spread first. */
    private fun spreadPick(free: List<Int>, k: Int): List<Int>? {
        if (k <= 0) return emptyList()
        var best: List<Int>? = null
        var bestGap = -1
        fun rec(from: Int, chosen: List<Int>) {
            if (chosen.size == k) {
                val gaps = chosen.indices.map { i -> ((chosen[(i + 1) % k] - chosen[i]) + 7) % 7 }.map { if (it == 0) 7 else it }
                val g = gaps.min()
                if (g >= 2 && g > bestGap) { bestGap = g; best = chosen }
                return
            }
            for (i in from until free.size) rec(i + 1, chosen + free[i])
        }
        rec(0, emptyList())
        return best
    }

    private fun build(st: CoachState, weekStart: LocalDate, length: Int, teen: Boolean): WeekPlan {
        val s = st.setup
        val dates = (0 until 7).map { weekStart.plusDays(it.toLong()) }
        // The preferred time first; when it leaves fewer than two days, any free time.
        var slots = dates.map { slot(it, s, length) }
        if (s.preferred != TimeOfDay.ANY && slots.count { it != null } < 2) {
            val any = dates.map { slot(it, s, length, TimeOfDay.ANY) }
            if (any.count { it != null } > slots.count { it != null }) slots = any
        }
        val free = slots.indices.filter { slots[it] != null }
        val goals = s.goal.goals.ifEmpty { listOf(GoalId.GENERAL) }
        val runner = GoalId.RUN in goals
        val wantStrength = if (goals.all { it == GoalId.RUN }) 2 else 3
        val strength = (wantStrength downTo 1).firstNotNullOfOrNull { spreadPick(free, it) } ?: emptyList()
        // Walks or runs on other days, always leaving at least one full rest day.
        val wantCardio = if (runner) 3 else 2
        val cardio = ArrayList<Int>()
        val taken = strength.toMutableSet()
        // Runs: never back-to-back and at most 3, unless "Run every day anyway" is on.
        if (runner) RunSpacing.days(free, strength, if (s.runDaily) 7 else wantCardio, s.runDaily).let { cardio += it; taken += it }
        if (!runner) repeat(wantCardio) {
            if (taken.size >= 6) return@repeat
            val options = free.filter { it !in taken }
            val pick = options.minByOrNull { d -> listOf((d + 6) % 7, (d + 1) % 7).count { it in taken } * 10 + d } ?: return@repeat
            cardio += pick; taken += pick
        }
        var runBudget = runCap(st.lastWeekRunMinutes)
        val runDays = if (runner) cardio.sorted() else emptyList()
        val days = dates.mapIndexed { i, d ->
            val session = when (i) {
                in strength -> strengthSession(st, length, teen, d, strength.indexOf(i))
                in runDays -> runSession(st, length, runBudget, runDays.size - runDays.indexOf(i)).also { rs -> runBudget -= rs?.moves?.sumOf { it.runSec * it.amount / 60 } ?: 0 }
                in cardio -> walkSession(length)
                else -> null
            }
            PlanDay(d, if (session != null) slots[i] else null, session)
        }
        return WeekPlan(weekStart, days, length)
    }

    // ---------- sessions ----------

    private fun ladderUsable(st: CoachState, id: LadderId, date: LocalDate): Boolean {
        val l = st.ladder(id) ?: return false
        if (l.pausedUntil != null && date.toEpochDay() < l.pausedUntil) return false
        if (Ladders.lockReason(id, st.setup.equipment, st) != null) return false
        return Ladders.allowed(Ladders.steps(id)[l.step], st.setup.equipment)
    }

    private fun ladderOf(g: GoalId): List<LadderId> = when (g) {
        GoalId.PULL_UP -> listOf(LadderId.PULL_UP)
        GoalId.PUSH_UP -> listOf(LadderId.PUSH_UP)
        GoalId.DIP -> listOf(LadderId.DIP)
        GoalId.MUSCLE_UP -> listOf(LadderId.MUSCLE_UP, LadderId.PULL_UP, LadderId.DIP)
        GoalId.CORE -> listOf(LadderId.CORE)
        GoalId.SQUAT -> listOf(LadderId.SQUAT)
        GoalId.RUN -> listOf(LadderId.SQUAT, LadderId.CORE)
        GoalId.GENERAL -> emptyList()
    }

    private fun seconds(m: Move): Int {
        val work = when (m.unit) { StepUnit.SECONDS -> m.amount; StepUnit.REPS -> m.amount * 4; else -> m.amount * 60 }
        return m.sets * work + (m.sets - 1).coerceAtLeast(0) * m.restSec + 30
    }

    private fun moveFor(st: CoachState, id: LadderId, teen: Boolean): Move {
        val l = st.ladder(id)!!
        val step = Ladders.steps(id)[l.step]
        return Move.of(step, l.sets.coerceIn(1, MAX_SETS), min(l.amount, cap(step, teen)), l.restSec.coerceIn(30, 240), step.why)
    }

    /**
     * A strength session: the goal's ladders first, then balancing pull, push, core and legs.
     * 3–5 moves (2 when only 10 minutes) that fit the time, warm-up included.
     */
    fun strengthSession(st: CoachState, length: Int, teen: Boolean, date: LocalDate, nth: Int = 0): Session? {
        val goals = st.setup.goal.goals.ifEmpty { listOf(GoalId.GENERAL) }
        val balance = listOf(LadderId.PULL_UP, LadderId.PUSH_UP, LadderId.CORE, LadderId.SQUAT).let { b -> b.drop(nth % b.size) + b.take(nth % b.size) }
        val order = (goals.flatMap(::ladderOf) + balance).distinct().filter { ladderUsable(st, it, date) }
        val warm = Warmup(if (length <= EXAM_MIN) 3 else 5, "March or jog on the spot, arm circles, 5 easy wall push-ups.")
        val budget = (length - warm.minutes) * 60
        val moves = ArrayList<Move>()
        var used = 0
        for (id in order) {
            if (moves.size >= 5) break
            var m = moveFor(st, id, teen)
            if (used + seconds(m) > budget && moves.size < 2) m = m.copy(sets = 1)
            if (used + seconds(m) > budget) { if (moves.size >= 2) break else continue }
            moves += m; used += seconds(m)
        }
        if (moves.isEmpty()) return null
        val title = when (moves.first().ladder) {
            LadderId.PULL_UP -> "Pull-up day"; LadderId.PUSH_UP -> "Push day"; LadderId.DIP -> "Dip day"
            LadderId.MUSCLE_UP -> "Muscle-up steps"; LadderId.SQUAT -> "Legs and core"; LadderId.CORE -> "Core day"; else -> "Strength"
        }
        val minutes = min(length, warm.minutes + ceil(used / 60.0).toInt())
        return Session(title, SessionKind.STRENGTH, minutes, warm, moves, "Walk slowly and breathe for 2 minutes.")
    }

    /** A run from the run ladder, inside the session length and what's left of this week's running budget. */
    private fun runSession(st: CoachState, length: Int, budget: Int, runsLeft: Int): Session? {
        val l = st.ladder(LadderId.RUN) ?: return null
        val step = Ladders.steps(LadderId.RUN)[l.step]
        val warm = Warmup(5, "Walk briskly for 5 minutes.")
        val round = step.runSec + step.walkSec
        val fit = ((length - warm.minutes) * 60) / round
        val unlimited = budget >= UNCAPPED
        val share = if (unlimited) Int.MAX_VALUE else (budget / max(1, runsLeft) * 60) / max(1, step.runSec)
        val rounds = minOf(l.amount, fit, share)
        if (rounds < 1) {
            // Continuous steps that don't fit: run what fits, inside the budget.
            if (step.walkSec != 0) return null
            val runMin = minOf((length - warm.minutes), if (unlimited) Int.MAX_VALUE else budget / max(1, runsLeft))
            if (runMin < 5) return null
            val m = Move("run_custom_$runMin", "Easy run", 1, 1, StepUnit.INTERVALS, 60, step.why, "GPS", ladder = LadderId.RUN, runSec = runMin * 60)
            return Session("Run", SessionKind.RUN, warm.minutes + runMin, warm, listOf(m), "Walk for 3 minutes to cool down.")
        }
        val m = Move.of(step, 1, rounds, 60, step.why)
        return Session("Run", SessionKind.RUN, warm.minutes + ceil(rounds * round / 60.0).toInt(), warm, listOf(m), "Walk for 3 minutes to cool down.")
    }

    private fun walkSession(length: Int): Session {
        val m = Move(null, "Brisk walk", 1, length, StepUnit.MINUTES, 60, "Easy movement on the days between strength: it helps you recover.", "GPS")
        return Session("Walk", SessionKind.WALK, length, Warmup(0, "Start at an easy pace."), listOf(m))
    }

    /** Make it easier: one ladder step down where there is one, else one set less. */
    fun easier(st: CoachState, move: Move, teen: Boolean = st.teen): Move {
        val id = move.ladder ?: return move.copy(sets = max(1, move.sets - 1))
        val l = st.ladder(id) ?: return move
        val below = Ladders.allowedBelow(id, l.step, st.setup.equipment)
        if (below != null) {
            val s = startAt(id, below, teen, sets = move.sets)
            val step = Ladders.steps(id)[below]
            return Move.of(step, s.sets, s.amount, s.restSec, step.why)
        }
        return move.copy(sets = max(1, move.sets - 1))
    }

    /** Short on time: keep the first two moves. */
    fun shortOnTime(s: Session): Session = s.copy(moves = s.moves.take(2), minutes = min(s.minutes, s.warmup.minutes + s.moves.take(2).sumOf { seconds(it) } / 60 + 1))

    /** Another move for the same muscles, from a ladder you can use, or null. */
    fun swap(st: CoachState, session: Session, move: Move, date: LocalDate, teen: Boolean = st.teen): Move? {
        val used = session.moves.mapNotNull { it.ladder }.toSet()
        val muscle = move.step?.muscle
        val pool = LadderId.entries.filter { it != LadderId.RUN && it !in used && ladderUsable(st, it, date) }
        val same = pool.firstOrNull { id -> Ladders.steps(id)[st.ladder(id)!!.step].muscle == muscle } ?: pool.firstOrNull() ?: return null
        return moveFor(st, same, teen)
    }

    // ---------- after the session ----------

    /**
     * Adapting (TRAINER.md 7). Too easy: +1 rep a set (or +3 s). Just right: +1 rep on one move.
     * Really hard: same reps, one set less, more rest. Under target two sessions running: one step
     * down. Two pass days move up a step, at most one step a week; low-confidence camera counts
     * never pass on their own. Exam week holds everything.
     */
    fun feedback(st: CoachState, session: Session, feel: Feel, results: List<MoveResult>, date: LocalDate): FeedbackResult {
        val day = date.toEpochDay()
        var s = st.copy(lastSessionDay = day)
        if (feel == Feel.HURT) {
            var msg = ""
            for (id in session.moves.mapNotNull { it.ladder }.distinct()) { val p = reportPain(s, id, date); s = p.state; msg = p.message }
            return FeedbackResult(s, "Those exercises are paused. Do not train through pain.", msg.ifEmpty { "Tell a parent or adult, and see a doctor if it is sharp, swollen or does not go away." })
        }
        if (st.examWeek) return FeedbackResult(s, "Same plan next time.", "Exam week: progress is held. Short sessions keep the habit going.")
        val teen = st.teen
        val notes = ArrayList<String>()
        var grewOne = false
        for ((i, m) in session.moves.withIndex()) {
            val id = m.ladder ?: continue
            val r = results.getOrNull(i)?.takeIf { it.ladder == id } ?: results.firstOrNull { it.ladder == id } ?: continue
            var l = s.ladder(id) ?: continue
            val step = Ladders.steps(id)[l.step]
            val hit = r.done.size >= m.sets && r.done.all { it >= m.amount }
            val pass = !r.lowConfidence && r.done.count { it >= Ladders.passAmount(step, teen) } >= step.passSets
            l = l.copy(belowStreak = if (hit) 0 else l.belowStreak + 1)
            if (step.exercise == com.tsuyoku.data.ExerciseType.PULL_UP && !r.lowConfidence) s = s.copy(bestPullUps = max(s.bestPullUps ?: 0, r.done.maxOrNull() ?: 0))
            if (step.exercise == com.tsuyoku.data.ExerciseType.DIP && !r.lowConfidence) s = s.copy(bestDips = max(s.bestDips ?: 0, r.done.maxOrNull() ?: 0))
            if (l.belowStreak >= 2) {
                val below = Ladders.allowedBelow(id, l.step, s.setup.equipment)
                l = if (below != null) {
                    notes += "${step.name} drops to ${Ladders.steps(id)[below].name}. Struggling twice is normal; this builds you back up."
                    startAt(id, below, teen).copy(lastStepUpDay = l.lastStepUpDay, pausedUntil = l.pausedUntil)
                } else {
                    notes += "${step.name} gets one set less for now. Struggling is normal."
                    l.copy(sets = max(1, l.sets - 1), belowStreak = 0)
                }
                s = s.withLadder(l); continue
            }
            if (pass) {
                val days = (l.passDays + day).distinct()
                val next = Ladders.allowedFrom(id, l.step + 1, s.setup.equipment)
                val weekOk = l.lastStepUpDay == null || day - l.lastStepUpDay!! >= 7
                if (days.size >= 2 && next != null && weekOk) {
                    notes += "${step.name} passed on 2 days: next is ${Ladders.steps(id)[next].name}."
                    s = s.withLadder(startAt(id, next, teen).copy(lastStepUpDay = day, pausedUntil = l.pausedUntil)); continue
                }
                l = l.copy(passDays = days)
            }
            l = when (feel) {
                Feel.TOO_EASY -> grow(l, step, teen).also { if (it != l) notes += "${step.name} goes up a little." }
                Feel.JUST_RIGHT -> if (!grewOne) grow(l, step, teen).also { if (it != l) { grewOne = true; notes += "Try 1 more on ${step.name.lowercase()}." } } else l
                Feel.REALLY_HARD -> l.copy(sets = max(1, l.sets - 1), restSec = min(240, l.restSec + 15)).also { notes += "${step.name}: ${it.sets} sets instead of ${l.sets}, longer rest." }
                Feel.HURT -> l
            }
            s = s.withLadder(l)
        }
        val next = notes.firstOrNull() ?: "Same moves next time."
        val why = when (feel) {
            Feel.TOO_EASY -> "Small jumps only. A new step needs 2 good days."
            Feel.JUST_RIGHT -> "You are on track."
            Feel.REALLY_HARD -> "Holding steady still counts."
            Feel.HURT -> ""
        }
        return FeedbackResult(s, if (notes.size > 1) notes.joinToString(" ") else next, why)
    }

    /** +1 rep (or +3 s, or one more round) a set up to the pass amount, then sets up to the step's (or 4 on the last step). */
    private fun grow(l: LadderState, step: Step, teen: Boolean): LadderState {
        val pass = Ladders.passAmount(step, teen)
        val last = l.step == Ladders.steps(step.ladder).lastIndex
        return when {
            l.amount < pass -> l.copy(amount = min(pass, l.amount + inc(step)))
            l.sets < step.passSets -> l.copy(sets = l.sets + 1)
            last && step.unit != StepUnit.INTERVALS && l.sets < MAX_SETS && step.passSets > 1 -> l.copy(sets = l.sets + 1)
            last && l.amount < cap(step, teen) && step.unit != StepUnit.INTERVALS -> l.copy(amount = min(cap(step, teen), l.amount + inc(step)))
            else -> l
        }
    }

    /** Pain: that exercise stops and is paused at least a week (TRAINER.md 8). */
    fun reportPain(st: CoachState, id: LadderId, today: LocalDate): PainResult {
        val l = st.ladder(id) ?: return PainResult(st, painMessage(id))
        val until = today.plusDays(PAIN_PAUSE_DAYS).toEpochDay()
        return PainResult(st.withLadder(l.copy(pausedUntil = max(until, l.pausedUntil ?: 0))), painMessage(id))
    }

    private fun painMessage(id: LadderId) =
        "Stop ${id.label.lowercase()} work now. It's paused for at least a week. Tell a parent or adult, and see a doctor if it's sharp, swollen or doesn't go away. Never train through pain."

    /** Two weeks or more away: every ladder restarts one step down at low volume. */
    fun afterBreak(st: CoachState, today: LocalDate): CoachState {
        val last = st.lastSessionDay ?: return st
        if (today.toEpochDay() - last < BREAK_DAYS) return st
        val eq = st.setup.equipment
        return st.copy(
            ladders = st.ladders.map { l ->
                val down = Ladders.allowedBelow(l.ladder, l.step, eq) ?: l.step
                startAt(l.ladder, down, st.teen, sets = 1).copy(pausedUntil = l.pausedUntil, lastStepUpDay = l.lastStepUpDay)
            },
            lastSessionDay = today.toEpochDay(),
        )
    }

    /**
     * A missed session moves once to the next free day this week where it's safe (no strength
     * next to strength, a rest day kept). Missed again, or nowhere safe: it's dropped, never
     * stacked onto another day and never made bigger.
     */
    fun moveMissed(plan: WeekPlan, missed: LocalDate, setup: CoachSetup): WeekPlan {
        val i = plan.days.indexOfFirst { it.date == missed }
        val day = plan.days.getOrNull(i) ?: return plan
        val session = day.session ?: return plan
        val without = plan.days.toMutableList().also { it[i] = PlanDay(day.date) }
        if (day.movedFrom != null) return plan.copy(days = without)
        val origStrength = plan.days.map { it.session?.kind == SessionKind.STRENGTH }
        for (j in i + 1 until without.size) {
            if (without[j].session != null) continue
            if (session.kind == SessionKind.STRENGTH) {
                val prev = if (j == 0) origStrength[6] else without[j - 1].session?.kind == SessionKind.STRENGTH
                val next = if (j == 6) origStrength[0] else without[j + 1].session?.kind == SessionKind.STRENGTH
                if (prev || next) continue
            }
            if (without.count { it.session == null } - 1 < 1) continue
            val start = slot(without[j].date, setup, plan.sessionMin) ?: slot(without[j].date, setup, plan.sessionMin, TimeOfDay.ANY) ?: continue
            without[j] = PlanDay(without[j].date, start, session, movedFrom = missed)
            return plan.copy(days = without)
        }
        return plan.copy(days = without)
    }
}
