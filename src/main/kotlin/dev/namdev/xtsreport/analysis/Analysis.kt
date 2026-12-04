package dev.namdev.xtsreport.analysis

import java.time.LocalDate

/** Which findings fail the build (exit status 1). */
enum class GatePolicy(val cliName: String, val description: String) {
    UNKNOWN("unknown", "failures and unfinished modules that are not in the known-failures list, or are expired"),
    REGRESSIONS("regressions", "regressions against the baseline and modules that finished there but not now"),
    ANY("any", "any failure or unfinished module"),
    NEVER("never", "nothing; always exit 0"),
}

/** Everything the reports show, computed once. */
class Analysis(
    val candidate: Snapshot,
    val baseline: Snapshot?,
    knownFailures: List<KnownFailure>,
    val today: LocalDate,
) {
    val failures: List<Triaged<MergedTest>>
    val incompleteModules: List<Triaged<ModuleState>>
    val unusedKnownFailures: List<KnownFailure>
    val clusters: List<FailureCluster> = FailureClusters.of(candidate.failures)
    val diff: RunDiff? = baseline?.let { RunDiff(it, candidate) }
    val warnings: List<String>

    init {
        val triage = Triage(knownFailures, today)
        failures = candidate.failures.map(triage::failure)
        incompleteModules = candidate.incompleteModules.map(triage::module)
        unusedKnownFailures = triage.unused()
        warnings = candidate.warnings + baselineWarnings()
    }

    fun failures(state: TriageState): List<Triaged<MergedTest>> = failures.filter { it.state == state }

    /** Why the gate fails; empty when it passes. */
    fun gateFindings(policy: GatePolicy): List<String> = buildList {
        when (policy) {
            GatePolicy.NEVER -> Unit
            GatePolicy.ANY -> {
                if (failures.isNotEmpty()) add("${failures.size} failing test(s)")
                if (incompleteModules.isNotEmpty()) add("${incompleteModules.size} module(s) did not finish")
            }
            GatePolicy.UNKNOWN -> {
                val unknown = failures(TriageState.UNKNOWN).size
                val expired = failures(TriageState.EXPIRED).size
                val modules = incompleteModules.count { it.state != TriageState.KNOWN }
                if (unknown > 0) add("$unknown failing test(s) not in the known-failures list")
                if (expired > 0) add("$expired known failure(s) past their fix-by date")
                if (modules > 0) add("$modules module(s) did not finish")
            }
            GatePolicy.REGRESSIONS -> {
                val diff = requireNotNull(diff) { "--fail-on regressions needs a --baseline" }
                if (diff.regressions.isNotEmpty()) add("${diff.regressions.size} regression(s) against the baseline")
                if (diff.newlyIncomplete.isNotEmpty()) {
                    add("${diff.newlyIncomplete.size} module(s) finished in the baseline but not now")
                }
            }
        }
    }

    private fun baselineWarnings(): List<String> = buildList {
        val baseline = baseline ?: return@buildList
        addAll(baseline.warnings.map { "Baseline: $it" })
        if (baseline.build.fingerprint == candidate.build.fingerprint) {
            add("The baseline and the candidate are the same build (${candidate.build.fingerprint})")
        }
        if (baseline.suite != candidate.suite) {
            add("The baseline ran ${baseline.suite}, the candidate ${candidate.suite}: some tests differ by design")
        }
    }
}
