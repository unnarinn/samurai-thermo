package dev.samurai.thermo

/** What can ring, most important first. One at a time, and Stop only stops the one that was shown. */
enum class Why { Target, Over, Lost, Heat }

/** Worth knowing, but not worth waking anyone: told once per cook, with the phone's ordinary notification sound. */
enum class Note { Stuck, Stalled, Rested }

/**
 * Alarm rules. It rings when the meat reaches the target, and when something goes wrong on the way: the signal is lost,
 * or the ambient temperature leaves the limits, if there are any. All of them ring until stopped or put right.
 *
 * A target belongs to one cook. After the alarm at the target is stopped the meat is followed while it rests, and the
 * target clears itself once the probe comes out, so nothing is guessed about the next piece of meat.
 * A target set while the meat is already past it is meant for the next piece, so that one stays.
 */
class Alarm(saved: Saved = Saved(), private val quietAfterRestart: Long = 0) {
    /** Everything that must survive a restart. */
    data class Saved(
        val goal: Double? = null,
        val reached: Boolean = false,       // the meat got there, even if it dipped again since
        val stoppedAt: Long = 0,            // ... and the user stopped that alarm: the cook is finished
        val watching: Boolean = false,      // a live signal was heard, so losing it matters
        val lostStopped: Long = 0,
        val cooked: Boolean = false,        // the meat was below the target at some point since it was set
        val over: Boolean? = null,          // still in the heat after that: true while ringing, false once stopped
        val limits: Limits? = null,
        val told: Set<Note> = emptySet(),
        val probe: String? = null,          // the thermometer that the target is for
    ) {
        val finished get() = reached && stoppedAt > 0
    }

    data class Status(
        val stale: Boolean = true,      // no reading for a minute: old numbers must not look live
        val done: Boolean = false,      // live, and the target has been reached
        val why: Why? = null,           // what is ringing
        val reached: Boolean = false,
        val finished: Boolean = false,  // reached and stopped, and the target wasn't meant for the next piece
        val under: Boolean = false,     // ... but the probe was pushed into another spot, which isn't done
        val stopped: Boolean = false,   // the user silenced it
        val watching: Boolean = false,  // losing the signal would ring
        val limits: Limits? = null,
    ) {
        val ringing get() = why != null
    }

    var saved = saved
        private set
    private var quietUntil = 0L
    private var shown: Why? = null

    fun setGoal(value: Double?, now: Long) {
        val goal = value?.coerceIn(1.0, 100.0)
        if (goal == saved.goal) {
            if (saved.finished) saved = saved.copy(cooked = false)   // the same again, for the next piece
            return
        }
        // Changing the target halfway keeps the same cook, and so does raising it because the meat wasn't done.
        // A lower one after it was reached is for the next piece, in the same oven.
        saved = when {
            goal == null -> Saved()
            !saved.reached -> saved.copy(goal = goal)
            goal > saved.goal!! -> { carryOn(); saved.copy(goal = goal) }
            else -> Saved(goal, limits = saved.limits, probe = saved.probe)
        }
        quietUntil = now + SETTLE   // what it passes while dragging doesn't count
    }

    /** Until the target is gone, it is for this thermometer. A neighbour's meat may be that hot already. */
    fun follow(probe: String?) { if (saved.goal != null && saved.probe == null) saved = saved.copy(probe = probe) }

    fun isFor(probe: String?) = probe == null || saved.probe == null || probe == saved.probe

    /** The probe was pushed into another spot that isn't done yet. */
    fun carryOn() { saved = saved.copy(reached = false, stoppedAt = 0, over = null) }

    fun setLimits(value: Limits?) { saved = saved.copy(limits = value, told = saved.told - Note.Stuck) }

    /**
     * [limits] have been checked against the newest readings. [odd]: this reading jumped, so it isn't believed yet.
     * [wait]: how long the signal may be gone. A minute matters for a steak, but not in the middle of the night.
     * [moved]: see moved() in Steps.kt.
     */
    fun check(latest: Reading?, now: Long, limits: Limits? = saved.limits, odd: Boolean = false, wait: Long = STALE, moved: Boolean? = false): Status {
        val silence = if (latest == null) Long.MAX_VALUE else now - latest.time
        val stale = latest == null || silence > STALE
        var under = false
        saved.goal?.let { goal ->
            // Followed while it rests, until it has cooled or the probe comes out. In another spot it can read lower, and it isn't over.
            val cool = !stale && latest.meat < if (goal >= TENDER) SLICE - 5 else goal - 2
            val near = saved.cooked && !stale && latest.meat > goal - 20
            under = cool && near && moved == true
            val out = if (stale) saved.cooked && silence > REST_GAP else cool && !(near && moved != false)
            if (saved.finished && out) saved = if (saved.cooked) Saved() else Saved(goal, probe = saved.probe)
            else if (!stale) saved = saved.copy(
                watching = true, lostStopped = 0, cooked = saved.cooked || (!saved.reached && !hit(latest.meat, goal) && now > quietUntil),
                reached = saved.reached || (hit(latest.meat, goal) && now > quietUntil && !odd),
                over = saved.over?.let { it && latest.ambient > latest.meat }     // until it is taken out
                    ?: true.takeIf { saved.finished && saved.cooked && now - saved.stoppedAt > 600_000 && latest.meat >= goal + 3 && latest.ambient > latest.meat },
                limits = limits,
            )
        }
        val s = saved
        val lost = silence > wait && s.watching && !s.finished && now >= quietAfterRestart && (s.lostStopped == 0L || now - s.lostStopped > LOST_AGAIN)
        shown = when {
            s.goal == null || now <= quietUntil -> null
            s.reached && !s.finished -> Why.Target
            s.over == true && !stale -> Why.Over
            lost -> Why.Lost
            !stale && !s.reached && s.limits?.heat?.rings == true -> Why.Heat
            else -> null
        }
        return Status(
            stale = stale,
            done = !stale && s.goal != null && (s.reached || hit(latest.meat, s.goal)),
            why = shown,
            reached = s.reached,
            finished = s.finished && s.cooked,
            under = s.finished && under,
            stopped = s.finished || (stale && s.lostStopped > 0 && !lost),
            watching = s.watching,
            limits = s.limits.takeIf { !s.reached },
        )
    }

    /** What the ambient sensor showed with the last piece of meat says nothing about this one. */
    fun newPiece(now: Long) { saved = saved.copy(limits = saved.limits?.afresh(now)) }

    /** The cook is long over, so there is no signal left to lose. */
    fun forgetSignal() { saved = saved.copy(watching = false, lostStopped = 0, probe = null) }

    /** Stops [why], which is what the user saw. If something else has started since, that goes on ringing. */
    fun stop(now: Long, why: Why? = shown) {
        saved = when (why) {
            Why.Target -> if (saved.reached && !saved.finished) saved.copy(stoppedAt = now) else saved
            Why.Over -> saved.copy(over = false)
            // Stopped again after it came back is meant. A double tap isn't.
            Why.Lost -> if (saved.lostStopped == 0L) saved.copy(lostStopped = now) else if (now - saved.lostStopped > LOST_AGAIN) saved.copy(lostStopped = NEVER_AGAIN) else saved
            Why.Heat -> saved.copy(limits = saved.limits?.stopped(now))
            null -> saved
        }
    }

    /** True the first time in a cook. */
    fun tell(note: Note): Boolean = (note !in saved.told).also { saved = saved.copy(told = saved.told + note) }

    companion object {
        /** Readings come in tenths of a °C, and a target set in °F can be between two of them. */
        fun hit(meat: Double, goal: Double) = meat >= goal - .05

        const val STALE = 60_000L
        const val SETTLE = 3_000L
        const val LOST_AGAIN = 15 * 60_000L     // stopping it gives time to walk over, not peace for the night
        const val NEVER_AGAIN = Long.MAX_VALUE  // until it has been heard again
        const val REST_GAP = 10 * 60_000L       // it can be hard to hear under foil and towels
        const val TENDER = 85.0                 // cooked for hours until tender, like brisket: from here on it can stall and be wrapped
        const val SLICE = 65.0                  // ... and is rested when it has cooled to this
    }
}
