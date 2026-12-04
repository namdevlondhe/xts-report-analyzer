package dev.namdev.xtsreport.report

import dev.namdev.xtsreport.analysis.Analysis
import dev.namdev.xtsreport.analysis.Change
import dev.namdev.xtsreport.analysis.GatePolicy
import dev.namdev.xtsreport.analysis.TriageState
import dev.namdev.xtsreport.model.TestStatus

/** A short summary for pull requests, chat and the GitHub Actions job summary. */
object MarkdownReport {

    private const val MAX_ROWS = 15
    private const val MAX_CLUSTERS = 5

    fun render(analysis: Analysis, policy: GatePolicy): String = buildString {
        val run = analysis.candidate
        appendLine("## ${run.suite} on ${run.build.fingerprint}")
        appendLine()
        val gate = analysis.gateFindings(policy)
        appendLine(
            if (gate.isEmpty()) "**Gate passed** (`--fail-on ${policy.cliName}`)"
            else "**Gate failed** (`--fail-on ${policy.cliName}`): ${gate.joinToString("; ")}",
        )
        appendLine()
        appendLine("| Pass rate | Passed | Failed | Assumption failures | Ignored | Modules not finished | Flaky |")
        appendLine("|---|---|---|---|---|---|---|")
        appendLine(
            "| ${Format.percent(run.passRate)} | ${run.count(TestStatus.PASS)} | ${run.failures.size} | " +
                "${run.count(TestStatus.ASSUMPTION_FAILURE)} | ${run.count(TestStatus.IGNORED)} | " +
                "${run.incompleteModules.size} of ${run.modules.size} | ${run.flaky.size} |",
        )
        appendLine()
        analysis.diff?.let { diff ->
            appendLine(
                "Against `${diff.baselineBuild}`: ${Format.signedPoints(diff.passRateDelta)}, " +
                    Change.entries.joinToString(", ") { "${diff.of(it).size} ${it.plural}" } + ".",
            )
            appendLine()
            if (diff.regressions.isNotEmpty()) {
                appendLine("### Regressions")
                diff.regressions.take(MAX_ROWS).forEach { appendLine("- `${it.id}`") }
                more(diff.regressions.size)
                appendLine()
            }
        }
        val unknown = analysis.failures.filter { it.state != TriageState.KNOWN }
        if (unknown.isNotEmpty()) {
            appendLine("### Failures needing triage")
            unknown.take(MAX_ROWS).forEach {
                val note = if (it.state == TriageState.EXPIRED) " (known failure expired ${it.entry?.until})" else ""
                appendLine("- `${it.item.result.id}`$note")
            }
            more(unknown.size)
            appendLine()
        }
        if (analysis.incompleteModules.isNotEmpty()) {
            appendLine("### Modules that did not finish")
            analysis.incompleteModules.forEach {
                appendLine("- `${it.item.id}`: ${it.item.incompleteReason ?: "no reason given"}")
            }
            appendLine()
        }
        if (analysis.clusters.isNotEmpty()) {
            appendLine("### Top failure causes")
            appendLine("| Tests | Modules | Signature |")
            appendLine("|---|---|---|")
            analysis.clusters.take(MAX_CLUSTERS).forEach {
                appendLine("| ${it.failures.size} | ${it.modules.size} | `${it.signature.replace("|", "\\|")}` |")
            }
            appendLine()
        }
        analysis.warnings.forEach { appendLine("> Warning: $it") }
    }

    private fun StringBuilder.more(total: Int) {
        if (total > MAX_ROWS) appendLine("- … and ${total - MAX_ROWS} more (see the HTML report)")
    }
}
