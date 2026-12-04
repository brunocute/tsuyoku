package com.tsuyoku.data

import com.tsuyoku.trainer.DayPlan
import com.tsuyoku.trainer.PlanItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

/** Files written by earlier versions must keep loading after the v2 data changes. */
class SavedDataCompatTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun <T> load(name: String, json: String, store: (File) -> JsonStore<T>): T {
        val file = File(tmp.root, name).apply { writeText(json) }
        val loaded = store(file).value
        // A broken file would have been moved aside to .corrupt.
        assertFalse("$name was treated as corrupt", File(tmp.root, "$name.corrupt").exists())
        return loaded
    }

    @Test
    fun oldWorkoutsLoadAndAreCameraCounted() {
        val json = """{"sessions":[
            {"id":"a","type":"PUSH_UP","startedAtMs":1000,"endedAtMs":61000,"reps":18,"recording":null},
            {"id":"b","type":"PULL_UP","startedAtMs":2000,"endedAtMs":3000,"reps":5,"recording":"pull_up-1.mp4"},
            {"id":"c","type":"MUSCLE_UP","startedAtMs":4000,"endedAtMs":5000,"reps":1}
        ]}"""
        val log = load("workouts.json", json) { JsonStore(it, WorkoutLog.serializer(), WorkoutLog()) }
        assertEquals(3, log.sessions.size)
        assertEquals(listOf(ExerciseType.PUSH_UP, ExerciseType.PULL_UP, ExerciseType.MUSCLE_UP), log.sessions.map { it.type })
        assertTrue(log.sessions.none { it.byHand })
        assertEquals("pull_up-1.mp4", log.sessions[1].recording)
    }

    @Test
    fun oldWaterRunsAndProgressLoad() {
        val water = load("water.json", """{"goalMl":3000,"entries":[{"id":"w","atMs":5,"ml":250}]}""") {
            JsonStore(it, WaterLog.serializer(), WaterLog())
        }
        assertEquals(3000, water.goalMl)
        assertEquals(250, water.entries.single().ml)

        val runs = load(
            "runs.json",
            """{"runs":[{"id":"r","startedAtMs":1,"endedAtMs":2,"activeDurationMs":1,"distanceM":1234.5,"segments":[[{"lat":51.5,"lon":-0.1,"tMs":1}]]}]}""",
        ) { JsonStore(it, RunLog.serializer(), RunLog()) }
        assertEquals(1234.5, runs.runs.single().distanceM, 1e-9)

        val progress = load(
            "progress.json",
            """{"completedSteps":["pullups10"],"trainer":{"startedOnEpochDay":20000,"pushUpMax":20,"pullUpMax":4,"daysPerWeek":3,"completedDays":[20001]}}""",
        ) { JsonStore(it, ProgressState.serializer(), ProgressState()) }
        assertEquals(setOf("pullups10"), progress.completedSteps)
        assertEquals(20, progress.trainer.pushUpMax)
    }

    @Test
    fun handLoggedSetsRoundTrip() = runBlocking {
        val store = JsonStore(File(tmp.root, "w.json"), WorkoutLog.serializer(), WorkoutLog())
        val repo = WorkoutRepository(store)
        repo.logByHand(ExerciseType.PLANK, 75, atMs = 10)
        repo.logByHand(ExerciseType.SQUAT, 0, atMs = 11) // nothing to save
        val reread = JsonStore(File(tmp.root, "w.json"), WorkoutLog.serializer(), WorkoutLog()).value
        val set = reread.sessions.single()
        assertEquals(ExerciseType.PLANK, set.type)
        assertEquals(75, set.reps)
        assertTrue(set.byHand)
    }

    @Test
    fun missingSettingsMeanSetupRunsOnce() {
        val settings = JsonStore(File(tmp.root, "settings.json"), AppSettings.serializer(), AppSettings()).value
        assertFalse(settings.setupDone)
        assertEquals(listOf(ExerciseType.PUSH_UP, ExerciseType.PULL_UP, ExerciseType.MUSCLE_UP), settings.favourites)
        assertNull(settings.stepSource)
        assertEquals(10_000, settings.stepGoal)
    }

    @Test
    fun settingsRoundTripWithEnumKeyedMaps() = runBlocking {
        val file = File(tmp.root, "settings.json")
        val repo = SettingsRepository(JsonStore(file, AppSettings.serializer(), AppSettings()))
        repo.completeSetup(listOf(ExerciseType.SQUAT, ExerciseType.PUSH_UP, ExerciseType.PLANK), StepSource.PHONE)
        repo.setGoal(ExerciseType.PLANK, 120)
        repo.setSlot(SlotActivity.RUN, 7 * 60 + 30)
        val reread = JsonStore(file, AppSettings.serializer(), AppSettings()).value
        assertTrue(reread.setupDone)
        assertEquals(StepSource.PHONE, reread.stepSource)
        assertEquals(120, reread.goals[ExerciseType.PLANK])
        assertEquals(450, reread.slotMinutes[SlotActivity.RUN])
        assertEquals(ExerciseType.SQUAT, reread.favourites.first())
    }

    @Test
    fun replacingAFavouriteSwapsWhenAlreadyPicked() {
        val picks = listOf(ExerciseType.PUSH_UP, ExerciseType.PULL_UP, ExerciseType.MUSCLE_UP)
        assertEquals(listOf(ExerciseType.SQUAT, ExerciseType.PULL_UP, ExerciseType.MUSCLE_UP), Favourites.replace(picks, 0, ExerciseType.SQUAT))
        // Pull-ups is already in slot 1: putting it in slot 0 swaps the two.
        assertEquals(listOf(ExerciseType.PULL_UP, ExerciseType.PUSH_UP, ExerciseType.MUSCLE_UP), Favourites.replace(picks, 0, ExerciseType.PULL_UP))
        assertEquals(picks, Favourites.replace(picks, 5, ExerciseType.DIP))
    }

    @Test
    fun goalsComeFromPlanThenUserThenDefault() {
        val plan = DayPlan(LocalDate.of(2026, 12, 3), isRest = false, title = "Push focus",
            items = listOf(PlanItem("Push-ups", 5, 6, exercise = ExerciseType.PUSH_UP)), isDone = false)
        val settings = AppSettings(goals = mapOf(ExerciseType.SQUAT to 80))
        assertEquals(30, Goals.daily(ExerciseType.PUSH_UP, settings, plan))
        assertEquals(80, Goals.daily(ExerciseType.SQUAT, settings, plan))
        assertEquals(15, Goals.daily(ExerciseType.PULL_UP, settings, plan))
        assertEquals(90, Goals.daily(ExerciseType.PLANK, settings, null))
        assertEquals(50, Goals.daily(ExerciseType.PUSH_UP, settings, plan.copy(isRest = true)))
    }

    @Test
    fun settingsFromBeforeStrictnessGetStandardAndKeepEverythingElse() {
        // A v2 settings.json written before strictness, weatherOn and setup-again existed.
        val json = """{"setupDone":true,"favourites":["SQUAT","PUSH_UP","PLANK"],"stepSource":"PHONE",
            "goals":{"SQUAT":80},"stepGoal":12000,"slotMinutes":{"RUN":450},"weatherEnabled":true}"""
        val s = load("settings.json", json) { JsonStore(it, AppSettings.serializer(), AppSettings()) }
        assertEquals(Strictness.STANDARD, s.strictness)
        assertTrue(s.weatherOn)
        assertTrue(s.setupDone)
        assertEquals(listOf(ExerciseType.SQUAT, ExerciseType.PUSH_UP, ExerciseType.PLANK), s.favourites)
        assertEquals(12000, s.stepGoal)
        assertEquals(450, s.slotMinutes[SlotActivity.RUN])
    }

    @Test
    fun oldSetsHaveNoStrictnessAndNewOnesRoundTrip() = runBlocking {
        val old = load("workouts.json", """{"sessions":[{"id":"a","type":"PUSH_UP","startedAtMs":1,"endedAtMs":2,"reps":3}]}""") {
            JsonStore(it, WorkoutLog.serializer(), WorkoutLog())
        }
        assertNull(old.sessions.single().strictness)
        val file = File(tmp.root, "workouts2.json")
        val repo = WorkoutRepository(JsonStore(file, WorkoutLog.serializer(), WorkoutLog()))
        repo.add(WorkoutSession(type = ExerciseType.PULL_UP, startedAtMs = 1, endedAtMs = 2, reps = 4, strictness = Strictness.STRICT))
        val reread = JsonStore(file, WorkoutLog.serializer(), WorkoutLog()).value
        assertEquals(Strictness.STRICT, reread.sessions.single().strictness)
    }

    @Test
    fun runningSetupAgainKeepsEverything() = runBlocking {
        val file = File(tmp.root, "settings.json")
        val repo = SettingsRepository(JsonStore(file, AppSettings.serializer(), AppSettings()))
        repo.completeSetup(listOf(ExerciseType.SQUAT, ExerciseType.DIP, ExerciseType.PLANK), StepSource.PHONE, Strictness.STRICT)
        repo.setStepGoal(8000); repo.setSlot(SlotActivity.WALK, 600); repo.setGoal(ExerciseType.DIP, 40)
        val before = repo.value
        repo.runSetupAgain()
        assertEquals(before.copy(setupDone = false), repo.value)
    }

    @Test
    fun runsFromBeforeCaloriesAndLogsStillLoad() {
        val json = """{"runs":[{"id":"r1","startedAtMs":1000,"endedAtMs":601000,"activeDurationMs":600000,"distanceM":1800.0,
            "segments":[[{"lat":51.5,"lon":-0.1,"tMs":1000},{"lat":51.51,"lon":-0.1,"tMs":601000}]]}]}"""
        val log = load("runs.json", json) { JsonStore(it, RunLog.serializer(), RunLog()) }
        val r = log.runs.single()
        assertEquals(1800.0, r.distanceM, 0.0)
        assertEquals(0L, r.movingMs)
        assertTrue(r.speedBuckets.isEmpty())
        assertNull(r.kcal)
        assertNull(r.rawLogFile)
        // FIXES.md item 2: runs saved before walks existed stay runs.
        assertEquals(ActivityKind.RUN, r.kind)
        // Older runs still get a calorie estimate from their average speed (3 m/s for 10 min).
        val p = Profile(ageYears = 30, heightCm = 175, weightKg = 70.0, sex = Sex.MALE, asked = true)
        val day = WorkoutStats.localDate(1000)
        assertTrue(Calories.forDay(day, p, log.runs, emptyList(), 0)!!.runs > 0)
    }

    @Test
    fun checkpointsAndSettingsFromBeforeWalksLoadAsRuns() {
        val cp = com.tsuyoku.run.RunCheckpoint(runId = "x", startedAtWallMs = 1, savedAtWallMs = 2, state = com.tsuyoku.run.RunState.PAUSED,
            activeMs = 3, distanceM = 4.0, movingMs = 0, segments = emptyList())
        val old = AppJson.encodeToString(com.tsuyoku.run.RunCheckpoint.serializer(), cp).replace(Regex(",?\"kind\":\"[A-Z_]+\""), "")
        assertFalse(old.contains("kind"))
        assertEquals(ActivityKind.RUN, AppJson.decodeFromString(com.tsuyoku.run.RunCheckpoint.serializer(), old).kind)
        val walk = cp.copy(kind = ActivityKind.BRISK_WALK)
        assertEquals(walk, AppJson.decodeFromString(com.tsuyoku.run.RunCheckpoint.serializer(), AppJson.encodeToString(com.tsuyoku.run.RunCheckpoint.serializer(), walk)))
        val settings = load("settings.json", """{"setupDone":true}""") { JsonStore(it, AppSettings.serializer(), AppSettings()) }
        assertEquals(ActivityKind.RUN, settings.lastActivityKind)
    }

    @Test
    fun missingProfileMeansNotAskedYet() {
        val p = JsonStore(File(tmp.root, "profile.json"), Profile.serializer(), Profile()).value
        assertFalse(p.asked)
        assertEquals(listOf("age", "sex", "weight", "height"), p.missing())
    }
}
