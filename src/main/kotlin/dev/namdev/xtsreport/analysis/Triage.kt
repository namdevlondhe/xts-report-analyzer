package dev.namdev.xtsreport.analysis

import java.time.LocalDate

enum class TriageState(val label: String) {
    /** Nobody has looked at it yet. */
    UNKNOWN("Unknown"),
    /** Listed in the known-failures file, with time left. */
    KNOWN("Known"),
    /** Listed, but the date it should have been fixed by has passed. */
    EXPIRED("Expired"),
}

data class Triaged<T>(val item: T, val state: TriageState, val entry: KnownFailure?)

/** Matches failures and unfinished modules against the known-failures list. */
class Triage(private val entries: List<KnownFailure>, private val today: LocalDate) {

    private val used = mutableSetOf<KnownFailure>()

    fun failure(test: MergedTest): Triaged<MergedTest> =
        classify(test, entries.firstOrNull { it.matches(test.result.id) })

    fun module(module: ModuleState): Triaged<ModuleState> =
        classify(module, entries.firstOrNull { it.coversWholeModule && it.matches(module.id) })

    /** Entries that matched nothing in this run: the test passes now (or no longer runs), so the line can go. */
    fun unused(): List<KnownFailure> = entries.filter { it !in used }

    private fun <T> classify(item: T, entry: KnownFailure?): Triaged<T> {
        if (entry == null) return Triaged(item, TriageState.UNKNOWN, null)
        used += entry
        val state = if (entry.isExpired(today)) TriageState.EXPIRED else TriageState.KNOWN
        return Triaged(item, state, entry)
    }
}
