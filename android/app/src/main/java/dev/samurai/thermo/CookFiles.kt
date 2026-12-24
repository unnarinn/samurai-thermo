package dev.samurai.thermo

import java.io.File
import java.util.concurrent.Executors
import kotlin.math.abs

/** One CSV per cook, named after its first reading. Older cooks stay on disk. */
class CookFiles(private val dir: File) {
    private val writer = Executors.newSingleThreadExecutor()

    /** The newest cook, unless it is too old to still be going. */
    fun loadCurrent(now: Long): List<Reading> {
        fun start(f: File) = f.nameWithoutExtension.toLongOrNull() ?: 0
        // A file from the future was written while the phone's clock was wrong.
        val file = dir.listFiles { f -> f.extension == "csv" && start(f) <= now + LONGEST_GAP }?.maxByOrNull(::start) ?: return emptyList()
        val points = runCatching { file.readLines() }.getOrDefault(emptyList()).mapNotNull(::parse)
        val last = points.lastOrNull() ?: return emptyList()
        if (abs(now - last.time) > LONGEST_GAP) return emptyList()
        val ahead = last.time - now
        if (ahead <= 0) return points
        // The phone's clock was set back since. Move the cook along, or it would look live and stop recording.
        val moved = points.map { it.copy(time = it.time - ahead) }
        runCatching {
            File(dir, "${moved.first().time}.csv").writeText(moved.joinToString("") { line(it) })
            file.delete()
        }
        return moved
    }

    fun append(cookStart: Long, r: Reading) = writer.execute {
        runCatching {
            dir.mkdirs()
            File(dir, "$cookStart.csv").appendText(line(r))
        }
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
