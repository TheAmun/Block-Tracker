package com.example.data.model

enum class PomodoroPhase(val label: String, val defaultMinutes: Int) {
    FOCUS("Focus", 25),
    SHORT_BREAK("Short Break", 5),
    LONG_BREAK("Long Break", 15)
}

data class PomodoroUiState(
    val phase: PomodoroPhase = PomodoroPhase.FOCUS,
    val focusDurationMinutes: Int = 25,
    val totalSeconds: Int = 25 * 60,
    val remainingSeconds: Int = 25 * 60,
    val isRunning: Boolean = false,
    val completedFocusSessions: Int = 0,
    val targetLectureId: Long? = null,
    val sessionNote: String = ""
) {
    val elapsedSeconds: Int
        get() = (totalSeconds - remainingSeconds).coerceAtLeast(0)

    val progressFraction: Float
        get() = if (totalSeconds <= 0) 0f else (elapsedSeconds.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f)

    val formattedTime: String
        get() {
            val mins = remainingSeconds / 60
            val secs = remainingSeconds % 60
            return "%02d:%02d".format(mins, secs)
        }

    val hasStarted: Boolean
        get() = elapsedSeconds > 0

    val canLogEarly: Boolean
        get() = phase == PomodoroPhase.FOCUS && elapsedSeconds > 0 && targetLectureId != null
}
