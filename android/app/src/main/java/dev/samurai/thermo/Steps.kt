package dev.samurai.thermo

/**
 * Moisture leaving the surface cools large cuts as fast as the oven warms them, somewhere between 60 and 80 degrees, for hours.
 * That is normal, and the moment to wrap them. Anything cooked to less than [Alarm.TENDER] is done before it matters.
 */
fun stalled(points: List<Reading>, goal: Double): Boolean {
    val now = points.lastOrNull() ?: return false
    if (goal < Alarm.TENDER || now.meat !in 60.0..80.0) return false
    val before = points.first { it.time >= now.time - 30 * 60_000 }
    if (before.time >= now.time - 28 * 60_000) return false     // nothing was heard around then
    // With the heat going down it isn't normal.
    return now.meat - before.meat in -1.5..<1.0 && now.ambient > before.ambient - 5
}

/**
 * After the target: whether the probe was pushed into another spot. That shows within seconds, while meat cools slowly.
 * Null until it is clear.
 */
fun moved(points: List<Reading>, goal: Double): Boolean? {
    val left = points.lastOrNull { it.meat >= goal - 2 } ?: return false
    val around = points.asReversed().asSequence().takeWhile { it.time >= left.time - 60_000 }.filter { it.time <= left.time + 60_000 }.map { it.meat }
    return if (around.max() - around.min() >= 3) true else if (points.last().time < left.time + 60_000) null else false
}

/** After the target: large cuts are ready to slice at [Alarm.SLICE], everything else once it has stopped rising. */
fun rested(points: List<Reading>, goal: Double): Boolean {
    val now = points.lastOrNull() ?: return false
    val peak = points.maxOf { it.meat }
    val lately = points.asReversed().asSequence().takeWhile { now.time - it.time < 180_000 }.maxOf { it.meat }
    // Still in the heat, still rising, or falling faster than meat does because the probe came out.
    if (now.ambient > now.meat || lately == peak || lately - now.meat > 2) return false
    return now.meat <= if (goal >= Alarm.TENDER) Alarm.SLICE else peak - 1
}
