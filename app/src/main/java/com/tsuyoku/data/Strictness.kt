package com.tsuyoku.data

import kotlinx.serialization.Serializable

/**
 * How clean a rep must be for a camera counter to count it. Applies to every camera counter;
 * [STANDARD] is exactly the thresholds the app used before this setting existed, so installs
 * from before it (no value saved) behave as they always did.
 */
@Serializable
enum class Strictness(val label: String, val about: String) {
    RELAXED("Relaxed", "Slightly soft lockouts and a bit less depth still count."),
    STANDARD("Standard", "Full range of motion. Good for most people."),
    STRICT("Strict", "Full lockout and full depth, or it does not count."),
}
