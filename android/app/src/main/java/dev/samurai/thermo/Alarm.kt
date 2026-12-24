package dev.samurai.thermo

/**
 * Alarm rules. A target is all it needs: it rings when the meat reaches the target, or when
 * the signal is lost during a cook. Both keep ringing until stopped.
 *
 * A target belongs to one cook. Stopping the alarm at the target ends the cook, and the target
 * clears itself once the probe comes out, so nothing is guessed about the next piece of meat.
 * A target set while the meat is already past it is meant for the next piece, so that one stays.
 */
class Alarm(saved: Saved = Saved(), private val quietAfterRestart: Long = 0) {
    /** Everything that must survive a restart. */
    data class Saved(
        val goal: Double? = null,
        val reached: Boolean = false,       // the meat got there, even if it dipped again since
        val silenced: Boolean = false,      // ... and the user stopped that alarm: the cook is finished
        val watching: Boolean = false,      // a live signal was heard, so losing it matters
        val lostSilenced: Boolean = false,
        val cooked: Boolean = false,        // the meat was below the target at some point since it was set
    ) {
        val finished get() = reached && silenced
    }

    data class Status(
        val stale: Boolean = true,      // no reading for a minute: old numbers must not look live
        val done: Boolean = false,      // live, and the target has been reached
        val ringing: Boolean = false,
        val reached: Boolean = false,
        val finished: Boolean = false,  // reached and stopped, and the target wasn't meant for the next piece
        val stopped: Boolean = false,   // the user silenced it
        val watching: Boolean = false,  // losing the signal would ring
    )

    var saved = saved
        private set
    private var quietUntil = 0L

    fun setGoal(value: Double?, now: Long) {
        val goal = value?.coerceIn(1.0, 100.0)
        if (goal == saved.goal) {
            if (saved.finished) saved = saved.copy(cooked = false)   // the same again, for the next piece
            return
        }
        // A signal that is already gone only matters if it was being watched.
        val watching = goal != null && saved.goal != null && saved.watching && !saved.finished && !saved.lostSilenced
        // Changing the target halfway keeps the same cook. After it was reached, it's for the next piece.
        saved = Saved(goal = goal, watching = watching, cooked = saved.cooked && !saved.reached)
        quietUntil = now + SETTLE   // what it passes while dragging doesn't count
    }

    fun check(latest: Reading?, now: Long): Status {
        val stale = latest == null || now - latest.time > STALE
        saved.goal?.let { goal ->
            if (saved.finished && (if (stale) saved.cooked else latest.meat < goal - 2)) saved = if (saved.cooked) Saved() else Saved(goal)   // the probe came out
            else if (!stale) saved = saved.copy(
                watching = true, lostSilenced = false, cooked = saved.cooked || (!saved.reached && latest.meat < goal && now > quietUntil),
                reached = saved.reached || (latest.meat >= goal && now > quietUntil),
            )
        }
        val s = saved
        val goal = s.goal
        val lost = stale && s.watching && !s.lostSilenced && !s.finished && now >= quietAfterRestart
        return Status(
            stale = stale,
            done = !stale && goal != null && (s.reached || latest.meat >= goal),
            ringing = goal != null && now > quietUntil && ((s.reached && !s.silenced) || lost),
            reached = s.reached,
            finished = s.finished && s.cooked,
            stopped = s.finished || (stale && s.lostSilenced),
            watching = s.watching,
        )
    }

    /** The cook is long over, so there is no signal left to lose. */
    fun forgetSignal() { saved = saved.copy(watching = false, lostSilenced = false) }

    fun stop() {
        saved = if (saved.reached && !saved.silenced) saved.copy(silenced = true) else saved.copy(lostSilenced = true)
    }

    companion object {
        const val STALE = 60_000L
        const val SETTLE = 3_000L
    }
}
