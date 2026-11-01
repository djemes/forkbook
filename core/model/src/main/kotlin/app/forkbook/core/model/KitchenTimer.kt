package app.forkbook.core.model

/** Stored by enum name, so never rename an entry; add new ones at the end. */
enum class TimerState { RUNNING, PAUSED, RINGING, DONE }

/**
 * One timer in the tray (CK-5). Rows are the source of truth, so a timer survives the app being killed
 * and the phone restarting (planning/ARCHITECTURE.md §8).
 */
data class KitchenTimer(
    val id: String,
    /** Named after its step when it starts ("Bake"). User text, never translated later. */
    val label: String,
    val recipeId: String? = null,
    val stepIndex: Int? = null,
    val durationMs: Long,
    /** When it ends while [TimerState.RUNNING], and when it ended once ringing or done. Null while paused. */
    val endsAt: Long? = null,
    /** Time left while [TimerState.PAUSED]. */
    val remainingMs: Long? = null,
    val state: TimerState = TimerState.RUNNING,
)
