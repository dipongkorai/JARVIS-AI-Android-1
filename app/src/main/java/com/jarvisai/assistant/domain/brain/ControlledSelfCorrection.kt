package com.jarvisai.assistant.domain.brain

data class Correction(
    val originalInput: String,
    val retryInput: String,
    val reason: String
)

object ControlledSelfCorrection {
    /**
     * Given a failed input and candidate retry inputs, pick the first alternative.
     * Returns null when no correction is warranted.
     */
    fun correct(failedInput: String, candidates: List<String>): Correction? {
        val retry = candidates.firstOrNull { it.isNotEmpty() && it != failedInput }
        if (retry == null) return null
        return Correction(
            originalInput = failedInput,
            retryInput = retry,
            reason = "Failed with '$failedInput'; retrying with a corrected input."
        )
    }
}
