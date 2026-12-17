package com.jarvisai.assistant.domain

/** Converts observable camera cues into careful language; it never infers identity or inner emotion. */
object VisionContextEngine {
    fun faceSummary(faceCount: Int, smiling: Boolean, eyesClosed: Boolean, bengali: Boolean, variation: Int = 0): String? {
        if (faceCount <= 0) return null
        return when {
            bengali && smiling -> "আপনার মুখে হাসির একটি দৃশ্যমান ইঙ্গিত আছে। এটি অনুভূতি নিশ্চিত করে না।"
            bengali && eyesClosed -> "আপনার চোখ বন্ধ দেখা যাচ্ছে।"
            bengali -> listOf("হ্যালো! আপনাকে ক্যামেরায় দেখতে পাচ্ছি।", "আপনি কি আমাকে কিছু দেখাতে চান?")[variation.mod(2)]
            smiling -> "I can see a visible smile cue. Appearance alone does not tell me how you feel."
            eyesClosed -> "Your eyes appear closed in this frame."
            else -> listOf("Hello, I can see you in the camera.", "Would you like to show me something?")[variation.mod(2)]
        }
    }

    fun cameraState(active: Boolean, analyzing: Boolean): CameraBrainState = when {
        !active -> CameraBrainState.IDLE
        analyzing -> CameraBrainState.ANALYZING
        else -> CameraBrainState.VISION
    }
}

enum class CameraBrainState { IDLE, VISION, ANALYZING }
