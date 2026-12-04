package dev.namdev.xtsreport.report

import dev.namdev.xtsreport.analysis.Snapshot
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

object Format {
    private val utc = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC)
    private const val SECOND = 1000L
    private const val MINUTE = 60L
    private const val HOUR = 3600L

    private const val PERCENT = 100

    fun percent(rate: Double): String = String.format(Locale.ROOT, "%.2f%%", rate * PERCENT)

    /** A change of a percentage, in percentage points. */
    fun signedPoints(delta: Double): String = String.format(Locale.ROOT, "%+.2f pp", delta * PERCENT)

    fun time(epochMs: Long): String = if (epochMs <= 0) "unknown" else utc.format(Instant.ofEpochMilli(epochMs))

    fun duration(ms: Long): String {
        val s = ms / SECOND
        return when {
            s >= HOUR -> "${s / HOUR} h ${(s % HOUR) / MINUTE} min"
            s >= MINUTE -> "${s / MINUTE} min ${s % MINUTE} s"
            else -> "$s s"
        }
    }

    /** Wall-clock span of all runs in the snapshot. */
    fun span(snapshot: Snapshot): String {
        val start = snapshot.runs.minOf { it.startMs }
        val end = snapshot.runs.maxOf { it.endMs }
        return if (start <= 0 || end <= start) "unknown" else "${time(start)}, ${duration(end - start)}"
    }

    fun plural(count: Int, noun: String): String = "$count $noun" + if (count == 1) "" else "s"
}
