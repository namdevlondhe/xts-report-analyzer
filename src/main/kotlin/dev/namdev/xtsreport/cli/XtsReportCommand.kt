package dev.namdev.xtsreport.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.enum
import com.github.ajalt.clikt.parameters.types.path
import dev.namdev.xtsreport.Version
import dev.namdev.xtsreport.analysis.Analysis
import dev.namdev.xtsreport.analysis.Change
import dev.namdev.xtsreport.analysis.GatePolicy
import dev.namdev.xtsreport.analysis.KnownFailuresFormatException
import dev.namdev.xtsreport.analysis.KnownFailuresParser
import dev.namdev.xtsreport.analysis.Snapshot
import dev.namdev.xtsreport.analysis.TriageState
import dev.namdev.xtsreport.model.TestStatus
import dev.namdev.xtsreport.parse.ResultFormatException
import dev.namdev.xtsreport.parse.ResultLocator
import dev.namdev.xtsreport.report.Format
import dev.namdev.xtsreport.report.HtmlReport
import dev.namdev.xtsreport.report.JUnitReport
import dev.namdev.xtsreport.report.MarkdownReport
import java.nio.file.Files
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlin.io.path.Path
import kotlin.io.path.readText
import kotlin.io.path.writeText

class XtsReportCommand : CliktCommand(
    name = "xts-report",
    help = """
        Turns Compatibility Test Suite results (CTS, VTS, GTS, STS…) into an HTML dashboard, a Markdown summary and
        JUnit XML, and gates CI on the outcome.

        Each RESULT is a test_result.xml, a results zip, or a directory searched for test_result.xml. Several
        results of one build (shards, retries) are merged in the order they ran: a retry's outcome wins, and tests
        that failed before passing are reported as flaky.
    """.trimIndent(),
    epilog = "Exit status: 0 on success, 1 when the gate (--fail-on) fails, 2 when an input cannot be read.",
) {
    private val results by argument("RESULT", help = "Result of the build under test")
        .path(mustExist = true)
        .multiple(required = true)

    private val baseline by option("-b", "--baseline", help = "Result of an earlier build to compare with (repeatable)")
        .path(mustExist = true)
        .multiple()

    private val knownFailures by option(
        "-k",
        "--known-failures",
        help = "Triaged failures, one per line: module glob, test glob, then optional abi=, bug=, " +
            "until=yyyy-mm-dd and a note",
    )
        .path(mustExist = true, canBeDir = false)

    private val out by option("-o", "--out", help = "Report directory")
        .path(canBeFile = false)
        .default(Path("xts-report"))

    private val failOn by option(
        "--fail-on",
        help = "What fails the gate: " + GatePolicy.entries.joinToString("; ") { "${it.cliName}: ${it.description}" },
    ).enum<GatePolicy> { it.cliName }.default(GatePolicy.UNKNOWN)

    private val today by option("--today", help = "Date used for known-failure expiry, yyyy-mm-dd (default: today)")
        .convert("DATE") {
            try {
                LocalDate.parse(it)
            } catch (e: DateTimeParseException) {
                fail("not a yyyy-mm-dd date: $it (${e.message})")
            }
        }
        .default(LocalDate.now(), defaultForHelp = "today")

    override fun run() {
        val analysis = try {
            analyze()
        } catch (e: ResultFormatException) {
            fail(e.message)
        } catch (e: KnownFailuresFormatException) {
            fail(e.message)
        }
        if (failOn == GatePolicy.REGRESSIONS && analysis.diff == null) fail("--fail-on regressions needs a --baseline")
        writeReports(analysis)
        printSummary(analysis)
        val findings = analysis.gateFindings(failOn)
        if (findings.isNotEmpty()) {
            echo("FAILED (--fail-on ${failOn.cliName}): ${findings.joinToString("; ")}", err = true)
            throw ProgramResult(1)
        }
    }

    private fun fail(message: String?): Nothing {
        echo("xts-report: $message", err = true)
        throw ProgramResult(2)
    }

    private fun analyze(): Analysis {
        val candidate = Snapshot.of(results.flatMap(ResultLocator::read))
        val base = baseline.takeIf { it.isNotEmpty() }?.let { paths -> Snapshot.of(paths.flatMap(ResultLocator::read)) }
        val known = knownFailures?.let { KnownFailuresParser.parse(it.readText(), it.toString()) }.orEmpty()
        return Analysis(candidate, base, known, today)
    }

    private fun writeReports(analysis: Analysis) {
        Files.createDirectories(out)
        out.resolve("index.html").writeText(HtmlReport(analysis, failOn).render())
        out.resolve("summary.md").writeText(MarkdownReport.render(analysis, failOn))
        out.resolve("junit.xml").writeText(JUnitReport.render(analysis))
    }

    private fun printSummary(analysis: Analysis) {
        val run = analysis.candidate
        echo("xts-report ${Version.NAME}: ${run.suite} on ${run.build.fingerprint}")
        echo("  Inputs        ${run.runs.size} result file(s), ${run.modules.size} module runs, ${run.total} tests")
        val passed = run.count(TestStatus.PASS)
        echo("  Pass rate     ${Format.percent(run.passRate)} ($passed of ${run.executed} executed)")
        echo(
            "  Failing       ${run.failures.size}: " +
                TriageState.entries.joinToString(", ") { "${analysis.failures(it).size} ${it.label.lowercase()}" },
        )
        echo("  Not finished  ${run.incompleteModules.size} module run(s)")
        echo("  Flaky         ${run.flaky.size}")
        echo("  Root causes   ${analysis.clusters.size}")
        analysis.diff?.let { diff ->
            echo("  vs baseline   " + Change.entries.joinToString(", ") { "${diff.of(it).size} ${it.plural}" })
        }
        analysis.warnings.forEach { echo("  Warning: $it") }
        echo("Report: ${out.resolve("index.html")}")
    }
}

