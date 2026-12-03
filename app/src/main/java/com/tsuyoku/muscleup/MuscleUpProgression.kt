package com.tsuyoku.muscleup

data class ProgressionStep(val id: String, val title: String, val tip: String)

/** A common bar muscle-up progression, easiest first. */
val MuscleUpSteps = listOf(
    ProgressionStep("mu-pullups-10", "10 strict pull-ups", "Dead hang to chin over bar, no kipping."),
    ProgressionStep("mu-dips-15", "15 straight-bar dips", "Lean over the bar, lock out at the top."),
    ProgressionStep("mu-c2b-5", "5 chest-to-bar pull-ups", "Pull until your chest touches the bar."),
    ProgressionStep("mu-high-3", "3 explosive pull-ups to the sternum", "Pull fast and high, bar towards your lower chest."),
    ProgressionStep("mu-falsegrip-30", "30 s false-grip hang", "Wrists over the bar; it makes the transition easier."),
    ProgressionStep("mu-negatives-5", "5 slow negative muscle-ups", "Start on top, lower through the transition in 3–5 s."),
    ProgressionStep("mu-jumping-5", "5 jumping muscle-ups", "Use a low bar or box to practise the turnover."),
    ProgressionStep("mu-band-5", "5 band-assisted muscle-ups", "Reduce the band as you get stronger."),
    ProgressionStep("mu-first", "First strict muscle-up", "Explosive pull, lean forward, punch through."),
    ProgressionStep("mu-clean-3", "3 clean muscle-ups in a row", "Full hang to full lockout every rep."),
)
