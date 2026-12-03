package com.tsuyoku.detect

/**
 * Pure decisions for walk/run detection, so they can be tested. Activity Recognition reports
 * transitions late and sometimes briefly, so a prompt only goes out once the activity has lasted
 * [runConfirmMs] (running) or [walkConfirmMs] (walking; short walks are ignored), and never while
 * a run is being recorded or an interrupted one is waiting.
 */
class WalkRunDetector(
    val runConfirmMs: Long = 60_000,
    val walkConfirmMs: Long = 5 * 60_000,
) {
    enum class Activity { WALKING, RUNNING }

    sealed interface Decision {
        /** Check again after [delayMs]; if [activity] is still going, prompt. */
        data class Confirm(val activity: Activity, val delayMs: Long) : Decision
        /** The activity ended or changed: drop any pending prompt. */
        data object Cancel : Decision
        data object Ignore : Decision
    }

    fun onEnter(activity: Activity, runInProgress: Boolean): Decision =
        if (runInProgress) Decision.Ignore
        else Decision.Confirm(activity, if (activity == Activity.RUNNING) runConfirmMs else walkConfirmMs)

    fun onExit(): Decision = Decision.Cancel

    /** When the confirmation time is up: prompt only if nothing changed meanwhile. */
    fun shouldPrompt(stillGoing: Boolean, runInProgress: Boolean, promptedRecently: Boolean): Boolean =
        stillGoing && !runInProgress && !promptedRecently
}
