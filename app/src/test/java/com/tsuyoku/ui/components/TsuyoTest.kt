package com.tsuyoku.ui.components

import com.tsuyoku.ui.components.TsuyoMoods.Moment
import org.junit.Assert.assertEquals
import org.junit.Test

class TsuyoTest {
    @Test fun moodsFollowTheWorkout() {
        assertEquals(TsuyoMood.READY, TsuyoMoods.forMoment(Moment.BEFORE, 10))
        assertEquals(TsuyoMood.FOCUSED, TsuyoMoods.forMoment(Moment.COUNTING, 10))
        assertEquals(TsuyoMood.CHEERING, TsuyoMoods.forMoment(Moment.JUST_FINISHED, 10))
        assertEquals(TsuyoMood.CHEERING, TsuyoMoods.forMoment(Moment.SUMMARY, 10))
        assertEquals(TsuyoMood.RESTING, TsuyoMoods.forMoment(Moment.BREAK, 10))
    }

    @Test fun lateAtNightRestsBeforeStartingButFocusesWhileCounting() {
        assertEquals(TsuyoMood.RESTING, TsuyoMoods.forMoment(Moment.BEFORE, 23))
        assertEquals(TsuyoMood.RESTING, TsuyoMoods.forMoment(Moment.BEFORE, 4))
        assertEquals(TsuyoMood.READY, TsuyoMoods.forMoment(Moment.BEFORE, 5))
        assertEquals(TsuyoMood.FOCUSED, TsuyoMoods.forMoment(Moment.COUNTING, 23))
    }
}
