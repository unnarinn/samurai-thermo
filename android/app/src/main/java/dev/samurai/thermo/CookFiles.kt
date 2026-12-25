package dev.samurai.thermo

import java.io.File
import java.util.concurrent.Executors
import kotlin.math.abs

/** One CSV per cook, named after its first reading. A cook can end up in more than one. Older cooks stay on disk. */
class CookFiles(private val dir: File) {
    private val writer = Executors.newSingleThreadExecutor()
    private var continued: Pair<Long, File>? = null     // start of the loaded cook, and its newest file

    private fun start(f: File) = f.nameWithoutExtension.toLongOrNull() ?: 0
    private fun lines(f: File) = runCatching { f.readLines() }.getOrDefault(emptyList())

    /** The cooks in these files, oldest first, each with the files it is in. */
    private fun cooks(wanted: (File) -> Boolean): List<Pair<List<Reading>, List<File>>> {
        val cooks = ArrayList<Pair<List<Reading>, List<File>>>()
        var ended = false
        for (f in dir.listFiles { f -> f.extension == "csv" && wanted(f) }.orEmpty().sortedBy(::start)) {
            val lines = lines(f)
            val points = lines.mapNotNull(::parse).ifEmpty { null } ?: continue
            val last = cooks.lastOrNull()
            // Going back in time, the phone's clock was set back between them.
            if (last == null || ended || points.first().time < last.first.last().time || isNewCook(last.first, points.first())) cooks += points to listOf(f)
            else cooks[cooks.lastIndex] = last.first + points to last.second + f
            ended = END in lines
        }
        return cooks
    }

    /** Every cook, newest first. Without the times the probe was only out of the base. */
    fun past(): List<List<Reading>> = cooks { true }.map { it.first }
        .filter(::isCook).reversed()

    /** The newest cook, unless it was ended or is too old to still be going. */
    fun loadCurrent(now: Long): List<Reading> {
        // No cook began more than three days ago. A file from the future was written while the phone's clock was wrong.
        val (cook, from) = cooks { start(it) in now - 72 * 3_600_000L..now + LONGEST_GAP }.lastOrNull() ?: return emptyList()
        if (END in lines(from.last())) return emptyList()
        val ahead = cook.last().time - now
        if (abs(ahead) > LONGEST_GAP) return emptyList()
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

    fun append(cookStart: Long, r: Reading) = write(cookStart, line(r))

    /** Nothing read later belongs to this cook. */
    fun end(cookStart: Long) = write(cookStart, "$END\n")

    private fun write(cookStart: Long, text: String) {
        val file = continued?.takeIf { it.first == cookStart }?.second ?: File(dir, "$cookStart.csv")
        writer.execute { runCatching { dir.mkdirs(); file.appendText(text) } }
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
        private const val END = "end"
        const val SHORT_GAP = 30 * 60_000L
        const val LONGEST_GAP = 6 * 3_600_000L

        /** Not only the probe out of its base for a moment. */
        fun isCook(c: List<Reading>) = c.isNotEmpty() && c.last().time - c.first().time >= 10 * 60_000 && c.maxOf { it.meat } - c.minOf { it.meat } >= 10

        /** The phone can be out of range for a while, so a gap alone doesn't end a cook. Colder meat after it does. */
        fun isNewCook(cook: List<Reading>, next: Reading): Boolean {
            val gap = next.time - cook.last().time
            return gap > LONGEST_GAP || (gap > SHORT_GAP && next.meat < cook.maxOf { it.meat } - 10)
        }
    }
}
