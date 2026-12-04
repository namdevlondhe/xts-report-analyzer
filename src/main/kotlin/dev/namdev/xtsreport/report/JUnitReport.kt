package dev.namdev.xtsreport.report

import dev.namdev.xtsreport.analysis.Analysis
import dev.namdev.xtsreport.analysis.TriageState
import dev.namdev.xtsreport.model.TestStatus

/**
 * JUnit XML, one test suite per module and ABI, for CI servers that chart test results. Known failures are written
 * as skipped with their bug, so the CI view agrees with the gate.
 */
object JUnitReport {

    fun render(analysis: Analysis): String = buildString {
        val triage = analysis.failures.associateBy { it.item.result.id }
        val byModule = analysis.candidate.tests.values.groupBy { it.result.id.module }
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("""<testsuites name="${Xml.attr(analysis.candidate.suite)}">""")
        for ((id, state) in analysis.candidate.modules) {
            val tests = byModule[id].orEmpty()
            val known = tests.count { triage[it.result.id]?.state == TriageState.KNOWN }
            val failed = tests.count { it.status.isFailure } - known
            val skipped = tests.count { !it.status.isFailure && it.status != TestStatus.PASS } + known
            val errors = if (state.done) 0 else 1
            append("""  <testsuite name="${Xml.attr(id.toString())}" tests="${tests.size + errors}" """)
            append("""failures="$failed" errors="$errors" skipped="$skipped" """)
            appendLine("""time="${seconds(state.runtimeMs)}">""")
            if (!state.done) {
                appendLine("""    <testcase classname="${Xml.attr(id.name)}" name="module run">""")
                val reason = Xml.attr(state.incompleteReason ?: "module did not finish")
                appendLine("""      <error message="$reason"/>""")
                appendLine("    </testcase>")
            }
            for (test in tests) {
                val result = test.result
                val names = """classname="${Xml.attr(result.id.className)}" name="${Xml.attr(result.id.method)}""""
                append("""    <testcase $names""")
                val known = triage[result.id]?.takeIf { it.state == TriageState.KNOWN }
                when {
                    known != null -> {
                        val bug = known.entry?.bug?.let { " $it" }.orEmpty()
                        appendLine(">")
                        appendLine("""      <skipped message="known failure$bug"/>""")
                        appendLine("    </testcase>")
                    }
                    test.status.isFailure -> {
                        appendLine(">")
                        val failure = result.failure
                        append("""      <failure message="${Xml.attr(failure?.message ?: test.status.label)}">""")
                        append(Xml.text(failure?.stackTrace.orEmpty()))
                        appendLine("</failure>")
                        appendLine("    </testcase>")
                    }
                    test.status != TestStatus.PASS -> {
                        appendLine(">")
                        appendLine("""      <skipped message="${Xml.attr(test.status.label)}"/>""")
                        appendLine("    </testcase>")
                    }
                    else -> appendLine("/>")
                }
            }
            appendLine("  </testsuite>")
        }
        appendLine("</testsuites>")
    }

    private const val MS_PER_SECOND = 1000

    private fun seconds(ms: Long) = "%d.%03d".format(ms / MS_PER_SECOND, ms % MS_PER_SECOND)
}

internal object Xml {
    fun attr(value: String): String = text(value).replace("\"", "&quot;").replace("\n", "&#10;")

    /** Escapes markup and drops characters XML 1.0 cannot hold (stack traces sometimes carry raw bytes). */
    fun text(value: String): String = buildString(value.length) {
        for (c in value) {
            when {
                c == '&' -> append("&amp;")
                c == '<' -> append("&lt;")
                c == '>' -> append("&gt;")
                c == '\t' || c == '\n' || c == '\r' || c >= ' ' -> append(c)
                else -> append("�")
            }
        }
    }
}
