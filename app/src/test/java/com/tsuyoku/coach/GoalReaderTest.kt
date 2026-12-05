package com.tsuyoku.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Mock person 11: typed goals (TRAINER.md 2b). */
class GoalReaderTest {
    private val today = LocalDate.of(2026, 12, 7) // a Monday

    private fun read(text: String) = GoalReader.keywords(text, today)

    @Test
    fun plainGoals() {
        assertEquals(listOf(GoalId.PULL_UP), read("I want to do my first pull-up").goals)
        assertEquals(listOf(GoalId.PUSH_UP), read("20 push ups").goals)
        assertEquals(20, read("20 push ups").target)
        assertEquals(listOf(GoalId.RUN), read("run 5k").goals)
        assertEquals(listOf(GoalId.MUSCLE_UP), read("Muscle-up!").goals)
        assertEquals(listOf(GoalId.CORE), read("hold a plank").goals)
        assertEquals(listOf(GoalId.SQUAT), read("stronger legs").goals)
        assertEquals(listOf(GoalId.DIP), read("my first dip").goals)
        assertEquals(listOf(GoalId.GENERAL), read("just get fit and strong").goals)
        assertEquals(listOf(GoalId.PULL_UP, GoalId.RUN), read("pullups and running").goals)
    }

    @Test
    fun typos() {
        assertEquals(listOf(GoalId.PULL_UP), read("frist pulup").goals)
        assertEquals(listOf(GoalId.PUSH_UP), read("10 pushpus").goals)
        assertEquals(listOf(GoalId.SQUAT), read("more sqauts").goals)
        assertEquals(listOf(GoalId.MUSCLE_UP), read("musle up").goals)
        assertEquals(listOf(GoalId.RUN), read("runing").goals)
    }

    @Test
    fun hindiAndEnglishMixed() {
        val a = read("mujhe 20 pushups karne hai")
        assertEquals(listOf(GoalId.PUSH_UP), a.goals)
        assertEquals(20, a.target)
        assertEquals(listOf(GoalId.PULL_UP), read("मुझे पुल अप सीखना है").goals)
        assertEquals(listOf(GoalId.RUN), read("5k daudna hai").goals)
        assertEquals(listOf(GoalId.RUN), read("दौड़ना है").goals)
        assertEquals(listOf(GoalId.SQUAT), read("roz baithak lagani hai").goals)
        assertEquals(listOf(GoalId.GENERAL), read("taakat badhani hai").goals)
        val march = read("march tak pull up")
        assertEquals(listOf(GoalId.PULL_UP), march.goals)
        assertEquals(LocalDate.of(2027, 3, 31).toEpochDay(), march.byEpochDay)
        assertEquals(10, read("das pushups").target)
    }

    @Test
    fun nonsenseAsksOneFollowUp() {
        val r = read("asdf qwerty zzz")
        assertTrue(r.goals.isEmpty())
        assertNotNull(r.followUp)
        assertTrue(r.followUp!!.endsWith("?"))
        assertTrue(r.followUp!!.length < 90)
    }

    @Test
    fun weightGoalsGetNoTargets() {
        for (t in listOf("lose 5 kg", "I want to lose weight", "vajan kam karna hai", "get a six pack", "pet kam karna")) {
            val r = read(t)
            assertTrue(t, r.weightGoal)
            assertNull(t, r.target)
            assertEquals(t, listOf(GoalId.GENERAL, GoalId.RUN), r.goals)
            assertTrue(GoalReader.note(r)!!.contains("weight"))
        }
    }

    @Test
    fun fiftyPullUpsByFridayKeepsTheGoalButPromisesNothing() {
        val r = read("50 pull-ups by Friday")
        assertEquals(listOf(GoalId.PULL_UP), r.goals)
        assertEquals(50, r.target)
        assertEquals(today.plusDays(4).toEpochDay(), r.byEpochDay)
        assertTrue(r.dateNotGuaranteed)
        assertTrue(GoalReader.note(r)!!.contains("not guaranteed"))
        // The plan never speeds up for a date.
        val s1 = CoachSetup(r, setOf(Equipment.BAR))
        val s2 = CoachSetup(r.copy(byEpochDay = null, dateNotGuaranteed = false), setOf(Equipment.BAR))
        val a = CoachRules.begin(s1, StartLevel(pullUps = 0), true, today)
        val b = CoachRules.begin(s2, StartLevel(pullUps = 0), true, today)
        assertEquals(a.ladders, b.ladders)
        val wa = (CoachRules.week(a, today, true) as WeekResult.Ready).plan
        val wb = (CoachRules.week(b, today, true) as WeekResult.Ready).plan
        assertEquals(wa, wb)
        // A reasonable date is not flagged.
        assertFalse(read("first pull-up in 6 months").dateNotGuaranteed)
    }

    @Test
    fun painWordsGoToTheSafetyRules() {
        for (t in listOf("my shoulder hurts but I want pull-ups", "knee injury, want to run", "kandhe mein dard hai", "back pain")) {
            val r = read(t)
            assertTrue(t, r.pain)
            val st = CoachRules.begin(CoachSetup(r, setOf(Equipment.BAR)), StartLevel(), true, today)
            assertTrue(t, CoachRules.week(st, today, true) is WeekResult.Blocked)
        }
    }

    @Test
    fun unsupportedSkillsOfferTheClosest() {
        val r = read("I want to get better at football")
        assertEquals("football", r.unsupported)
        assertTrue(r.goals.containsAll(listOf(GoalId.RUN)))
        assertTrue(GoalReader.note(r)!!.contains("football"))
        val h = read("handstand")
        assertEquals("handstand", h.unsupported)
        assertTrue(GoalId.PUSH_UP in h.goals)
    }

    @Test
    fun understoodLine() {
        assertEquals("First pull-up", GoalReader.understood(read("my first pull up")))
        assertEquals("20 push-ups", GoalReader.understood(read("20 pushups")))
        assertEquals("Run 5 km + First pull-up", GoalReader.understood(read("5k run and a pull-up")))
    }

    // The local AI's reply must be strict JSON with known ids; anything else falls back to keywords.
    @Test
    fun aiReplyIsValidatedStrictly() {
        val good = """{"goals":["pull_up"],"target":1,"date":"2027-03-01","unclear":false,"unsupported":null,"weight":false,"pain":false}"""
        val r = GoalReader.fromAi(good, "first pull up by march", today)
        assertNotNull(r)
        assertEquals(listOf(GoalId.PULL_UP), r!!.goals)
        assertEquals(GoalSource.AI, r.source)
        assertEquals(LocalDate.of(2027, 3, 1).toEpochDay(), r.byEpochDay)

        val bad = listOf(
            """{"goals":["backflip"],"target":null,"date":null,"unclear":false,"unsupported":null,"weight":false,"pain":false}""",
            """{"goals":["pull_up"],"target":5000,"date":null,"unclear":false,"unsupported":null,"weight":false,"pain":false}""",
            """{"goals":["pull_up"],"target":1,"date":"yesterday","unclear":false,"unsupported":null,"weight":false,"pain":false}""",
            """{"goals":["pull_up"],"target":1,"date":"2020-01-01","unclear":false,"unsupported":null,"weight":false,"pain":false}""",
            """{"goals":["pull_up"],"sets":4,"target":1,"date":null,"unclear":false,"unsupported":null,"weight":false,"pain":false}""",
            """{"goals":"pull_up"}""",
            "",
        )
        for (b in bad) assertNull(b, GoalReader.fromAi(b, "first pull up", today))
        // Small models add a line around the object: the one JSON object is used.
        assertNotNull(GoalReader.fromAi("Sure! Here is the JSON: $good", "first pull up", today))
        // A code fence around valid JSON is fine.
        assertNotNull(GoalReader.fromAi("```json\n$good\n```", "first pull up", today))
        // The AI can't hide a pain word or a weight goal: keyword safety checks always run too.
        val missed = GoalReader.fromAi("""{"goals":["run"],"target":null,"date":null,"unclear":false,"unsupported":null,"weight":false,"pain":false}""", "run but my knee hurts", today)
        assertTrue(missed!!.pain)
        // Weight from the AI: targets are dropped.
        val w = GoalReader.fromAi("""{"goals":["general"],"target":5,"date":null,"unclear":false,"unsupported":null,"weight":true,"pain":false}""", "lose 5 kg", today)
        assertNull(w!!.target)
    }

    @Test
    fun theAiPromptListsOnlySupportedIdsAndKeepsTheTextLocal() {
        val p = GoalReader.prompt("I want 10 pull-ups", today)
        for (g in GoalId.entries) assertTrue(p.contains(g.id))
        assertTrue(p.contains("I want 10 pull-ups"))
        assertTrue(p.contains("JSON"))
    }
}
