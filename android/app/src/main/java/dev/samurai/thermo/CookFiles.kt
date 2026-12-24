package dev.samurai.thermo

import java.io.File
import java.util.concurrent.Executors
import kotlin.math.abs

/** One CSV per cook, named after its first reading. A cook can end up in more than one. Older cooks stay on disk. */
class CookFiles(private val dir: File) {
    private val writer = Executors.newSingleThreadExecutor()
    private var continued: Pair<Long, File>? = null     // start of the loaded cook, and its newest file

    /** The newest cook, unless it is too old to still be going. */
    fun loadCurrent(now: Long): List<Reading> {
        fun start(f: File) = f.nameWithoutExtension.toLongOrNull() ?: 0
        // A file from the future was written while the phone's clock was wrong.
        val files = dir.listFiles { f -> f.extension == "csv" && start(f) <= now + LONGEST_GAP }.orEmpty().sortedByDescending(::start)
        fun read(f: File) = runCatching { f.readLines() }.getOrDefault(emptyList()).mapNotNull(::parse)
        val parts = ArrayList<Pair<File, List<Reading>>>()      // newest first, up to the first long gap
        for (f in files) {
            val points = read(f).ifEmpty { null } ?: continue
            val gap = (parts.lastOrNull()?.second?.first()?.time ?: now) - points.last().time
            if (if (parts.isEmpty()) abs(gap) > LONGEST_GAP else gap !in 0..LONGEST_GAP) break
            parts += f to points
        }
        // Then forward again, to tell a new piece of meat from the same one the way a running cook does.
        var cook = emptyList<Reading>()
        val from = ArrayList<File>()
        for ((f, points) in parts.asReversed()) {
            if (cook.isNotEmpty() && isNewCook(cook, points.first())) { cook = emptyList(); from.clear() }
            cook = cook + points
            from += f
        }
        if (cook.isEmpty()) return cook
        val ahead = cook.last().time - now
        if (ahead <= 0) {
            continued = cook.first().time to from.last()
            return cook
        }
        // The phone's clock was set back since. Move the cook along, or it would look live and stop recording.
        val moved = cook.map { it.copy(time = it.time - ahead) }
        runCatching {
            val file = File(dir, "${moved.first().time}.csv")
            file.writeText(moved.joinToString("") { line(it) })
            from.forEach { if (it != file) it.delete() }
        }
        return moved
    }

    fun append(cookStart: Long, r: Reading) {
        val file = continued?.takeIf { it.first == cookStart }?.second ?: File(dir, "$cookStart.csv")
        writer.execute { runCatching { dir.mkdirs(); file.appendText(line(r)) } }
    }

    private fun line(r: Reading) = "${r.time},${r.meat},${r.ambient}\n"

    // A line cut short by a crash is skipped.
    private fun parse(line: String): Reading? {
        val c = line.split(",")
        if (c.size != 3) return null
        val r = Reading(c[0].toLongOrNull() ?: return null, c[1].toDoubleOrNull() ?: return null, c[2].toDoubleOrNull() ?: return null)
        return r.takeUnless { it.meat == -17.8 && it.ambient == -17.8 }   // "no value", saved as a reading by the first version
    }

    companion object {
        const val SHORT_GAP = 30 * 60_000L
        const val LONGEST_GAP = 6 * 3_600_000L

        /** The phone can be out of range for a while, so a gap alone doesn't end a cook. Colder meat after it does. */
        fun isNewCook(cook: List<Reading>, next: Reading): Boolean {
            val gap = next.time - cook.last().time
            return gap > LONGEST_GAP || (gap > SHORT_GAP && next.meat < cook.maxOf { it.meat } - 10)
        }
    }
}
