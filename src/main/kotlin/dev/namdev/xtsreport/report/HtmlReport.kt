package dev.namdev.xtsreport.report

import dev.namdev.xtsreport.Version
import dev.namdev.xtsreport.analysis.Analysis
import dev.namdev.xtsreport.analysis.Change
import dev.namdev.xtsreport.analysis.GatePolicy
import dev.namdev.xtsreport.analysis.TriageState
import dev.namdev.xtsreport.model.TestStatus

/** A single self-contained HTML page: no scripts or styles from elsewhere, so it can be mailed or archived. */
class HtmlReport(private val analysis: Analysis, private val policy: GatePolicy) {

    private val run = analysis.candidate
    private val markup = TestMarkup(analysis)

    fun render(): String = buildString {
        appendLine("<!doctype html>")
        appendLine("""<html lang="en"><head><meta charset="utf-8">""")
        appendLine("""<meta name="viewport" content="width=device-width, initial-scale=1">""")
        appendLine("<title>${esc(run.suite)} report</title>")
        appendLine("<style>\n${resource("report.css")}</style></head><body><main>")
        header()
        tiles()
        analysis.diff?.let { DiffSection.render(this, it, markup) }
        ClusterSection.render(this, analysis.clusters, markup)
        ModuleSection.render(this, run)
        FailureSection.render(this, analysis.failures, markup)
        FlakySection.render(this, run.flaky, markup)
        KnownFailuresSection.render(this, analysis)
        append("<footer>xts-report ${Version.NAME} · ")
        appendLine("""<a href="https://github.com/namdevlondhe/xts-report-analyzer">source</a></footer>""")
        appendLine("</main><script>\n${resource("report.js")}</script></body></html>")
    }

    private fun StringBuilder.header() {
        val build = run.build
        val plan = run.runs.last().suitePlan.takeIf { it.isNotEmpty() }?.let { " · plan ${esc(it)}" }.orEmpty()
        appendLine("<header>")
        appendLine("""<p class="eyebrow">${esc(run.suite)}$plan</p>""")
        appendLine("<h1>${esc(build.fingerprint)}</h1>")
        appendLine("""<dl class="meta">""")
        meta("Device", listOf(build.model, build.device).filter { it.isNotEmpty() }.distinct().joinToString(" / "))
        val api = build.sdk.takeIf { it.isNotEmpty() }?.let { "API $it" }.orEmpty()
        meta("Android", listOf(build.release, api, build.type).filter { it.isNotEmpty() }.joinToString(" · "))
        meta("ABIs", build.abis)
        meta("Ran", Format.span(run))
        meta("Inputs", run.runs.joinToString("\n") { it.source })
        analysis.baseline?.let { meta("Baseline", it.build.fingerprint) }
        appendLine("</dl>")
        val gate = analysis.gateFindings(policy)
        val flag = "<code>--fail-on ${policy.cliName}</code>"
        if (gate.isEmpty()) {
            appendLine("""<p class="gate ok">Gate passed $flag</p>""")
        } else {
            appendLine("""<p class="gate bad">Gate failed $flag: ${esc(gate.joinToString("; "))}</p>""")
        }
        analysis.warnings.forEach { appendLine("""<p class="warning">${esc(it)}</p>""") }
        appendLine("</header>")
    }

    private fun StringBuilder.meta(term: String, value: String) {
        if (value.isNotBlank()) appendLine("<dt>$term</dt><dd>${esc(value).replace("\n", "<br>")}</dd>")
    }

    private fun StringBuilder.tiles() {
        val diff = analysis.diff
        val unknown = analysis.failures.count { it.state != TriageState.KNOWN }
        val incomplete = run.incompleteModules.size
        appendLine("""<div class="tiles">""")
        tile(
            "Pass rate",
            Format.percent(run.passRate),
            diff?.let { Format.signedPoints(it.passRateDelta) + " vs baseline" }
                ?: "${run.count(TestStatus.PASS)} of ${run.executed} executed",
        )
        tile("Failing tests", run.failures.size.toString(), "$unknown need triage", bad = unknown > 0)
        diff?.let {
            val fixed = "${it.of(Change.FIXED).size} fixed"
            tile("Regressions", it.regressions.size.toString(), fixed, bad = it.regressions.isNotEmpty())
        }
        tile("Modules not finished", incomplete.toString(), "of ${run.modules.size} module runs", bad = incomplete > 0)
        tile("Flaky", run.flaky.size.toString(), "passed only on retry", tone = if (run.flaky.isEmpty()) "" else "warn")
        tile("Root causes", analysis.clusters.size.toString(), "distinct failure signatures")
        appendLine("</div>")
    }

    private fun StringBuilder.tile(
        label: String,
        value: String,
        detail: String,
        bad: Boolean = false,
        tone: String = if (bad) "bad" else "",
    ) {
        append("""<div class="tile $tone"><span class="label">$label</span>""")
        appendLine("""<span class="value">$value</span><span class="detail">${esc(detail)}</span></div>""")
    }

    private fun resource(name: String): String =
        requireNotNull(HtmlReport::class.java.getResource(name)) { "missing resource $name" }.readText()
}

internal fun esc(value: String): String = Xml.attr(value).replace("&#10;", "\n")
