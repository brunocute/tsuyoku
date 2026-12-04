package com.tsuyoku.run

import com.tsuyoku.data.Calories
import com.tsuyoku.data.Profile

/** Live and saved run calories from GPS speed (see [Calories]). Pauses, jumps and standing add nothing. */
object RunCalories {
    fun forRun(speedBuckets: Map<Int, Long>, profile: Profile, kind: com.tsuyoku.data.ActivityKind): Double? =
        Calories.forSpeedBuckets(speedBuckets, profile, kind = kind)
    fun forCheckpoint(cp: RunCheckpoint, profile: Profile): Double? = forRun(cp.speedBuckets, profile, cp.kind)
}
