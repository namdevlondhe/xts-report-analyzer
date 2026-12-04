package dev.namdev.xtsreport.report

import dev.namdev.xtsreport.analysis.Analysis
import dev.namdev.xtsreport.analysis.Change
import dev.namdev.xtsreport.analysis.FailureCluster
import dev.namdev.xtsreport.analysis.MergedTest
import dev.namdev.xtsreport.analysis.RunDiff
import dev.namdev.xtsreport.analysis.Snapshot
import dev.namdev.xtsreport.analysis.TriageState
import dev.namdev.xtsreport.analysis.Triaged
import dev.namdev.xtsreport.model.TestId
import dev.namdev.xtsreport.model.TestStatus

/** How a test is shown everywhere in the page: its name, its anchor and its triage and change tags. */
internal class TestMarkup(analysis: Analysis) {
    private val triage: Map<TestId, Triaged<MergedTest>> = analysis.failures.associateBy { it.item.result.id }
    private val changes: Map<TestId, Change> = analysis.diff?.changes?.associate { it.id to it.change }.orEmpty()

    fun label(id: TestId): String {
        val name = "${esc(id.className.substringAfterLast('.'))}#${esc(id.method)}"
        return """<span class="test"><code>$name</code><span class="muted">${esc(id.module.toString())}</span></span>"""
    }

    fun link(id: TestId): String = """<a href="#${anchor(id)}">${label(id)}</a>"""

    fun anchor(id: TestId): String = "t-" + Integer.toHexString(id.toString().hashCode())

    fun tags(test: MergedTest): String = buildString {
        triage[test.result.id]?.let { item ->
            val css = when (item.state) {
                TriageState.UNKNOWN -> "bad"
                TriageState.EXPIRED -> "warn"
                TriageState.KNOWN -> "known"
            }
            val bug = item.entry?.bug?.let { " $it" }.orEmpty()
            val note = esc(item.entry?.note.orEmpty())
            append("""<span class="tag $css" title="$note">${item.state.label}${esc(bug)}</span>""")
        }
        changes[test.result.id]?.let {
            append(""" <span class="tag change" title="${esc(it.description)}">${it.label}</span>""")
        }
        if (test.status == TestStatus.INCOMPLETE) append(""" <span class="tag">incomplete</span>""")
    }
}

internal object DiffSection {
    fun render(out: StringBuilder, diff: RunDiff, markup: TestMarkup) = with(out) {
        appendLine("""<section><h2>Against the baseline</h2>""")
        val counts = Change.entries.joinToString(" · ") { "<b>${diff.of(it).size}</b> ${it.plural}" }
        appendLine("""<p class="lead">$counts · <b>${diff.newTests}</b> new tests</p>""")
        if (diff.regressions.isNotEmpty()) {
            appendLine("""<h3>Regressions</h3><ul class="tests">""")
            diff.regressions.forEach { appendLine("<li>${markup.link(it.id)}</li>") }
            appendLine("</ul>")
        }
        if (diff.newlyIncomplete.isNotEmpty()) {
            appendLine("<h3>Finished in the baseline, not now</h3><ul>")
            diff.newlyIncomplete.forEach { appendLine("<li><code>${esc(it.toString())}</code></li>") }
            appendLine("</ul>")
        }
        missing(diff)
        appendLine("</section>")
    }

    private fun StringBuilder.missing(diff: RunDiff) {
        if (diff.missing.isEmpty()) return
        appendLine("<h3>Tests with no result now</h3><table>")
        appendLine("""<thead><tr><th>Module</th><th class="num">Tests</th><th>Why</th></tr></thead><tbody>""")
        diff.missing.forEach {
            val why = if (it.moduleFinished) "removed or filtered out" else "the module did not finish or did not run"
            val module = "<code>${esc(it.module.toString())}</code>"
            appendLine("""<tr><td>$module</td><td class="num">${it.count}</td><td>$why</td></tr>""")
        }
        appendLine("</tbody></table>")
    }
}

internal object ClusterSection {
    fun render(out: StringBuilder, clusters: List<FailureCluster>, markup: TestMarkup) = with(out) {
        if (clusters.isEmpty()) return@with
        appendLine("""<section><h2>Failures by root cause</h2>""")
        append("""<p class="lead">Failures with the same exception, message shape and origin are grouped. """)
        appendLine("""Numbers, IDs and quoted values are masked.</p>""")
        clusters.forEachIndexed { index, cluster -> cluster(cluster, open = index == 0, markup) }
        appendLine("</section>")
    }

    private fun StringBuilder.cluster(cluster: FailureCluster, open: Boolean, markup: TestMarkup) {
        val example = cluster.example.result
        appendLine("""<details class="cluster"${if (open) " open" else ""}>""")
        append("""<summary><span class="count">${cluster.failures.size}</span>""")
        append("<code>${esc(cluster.signature)}</code>")
        appendLine("""<span class="muted">${Format.plural(cluster.modules.size, "module")}</span></summary>""")
        appendLine("""<ul class="tests">""")
        cluster.failures.forEach { appendLine("<li>${markup.link(it.result.id)} ${markup.tags(it)}</li>") }
        appendLine("</ul>")
        example.failure?.let {
            appendLine("""<p class="muted">Example: ${markup.label(example.id)}</p>""")
            appendLine("<pre>${esc(it.stackTrace.ifEmpty { it.message })}</pre>")
        }
        appendLine("</details>")
    }
}

internal object ModuleSection {
    private const val BAR_SCALE = 1000

    fun render(out: StringBuilder, run: Snapshot) = with(out) {
        val byModule = run.tests.values.groupBy { it.result.id.module }
        appendLine("""<section><h2>Modules</h2>""")
        filter("modules", "Filter modules")
        appendLine("""<div class="scroll"><table id="modules" class="sortable"><thead><tr>""")
        append("""<th>Module</th><th>ABI</th><th class="num">Pass</th><th class="num">Fail</th>""")
        appendLine("""<th class="num">Other</th><th>Result</th><th class="num">Time</th></tr></thead><tbody>""")
        for ((id, state) in run.modules) {
            val tests = byModule[id].orEmpty()
            val pass = tests.count { it.status == TestStatus.PASS }
            val fail = tests.count { it.status.isFailure }
            val other = tests.size - pass - fail
            val reason = esc(state.incompleteReason.orEmpty())
            val status = if (state.done) "" else """ <span class="tag bad" title="$reason">not finished</span>"""
            append("<tr><td><code>${esc(id.name)}</code>$status</td><td>${esc(id.abi)}</td>")
            append("""<td class="num">$pass</td><td class="num${if (fail > 0) " bad" else ""}">$fail</td>""")
            append("""<td class="num">$other</td><td>${bar(pass, fail, other)}</td>""")
            val time = Format.duration(state.runtimeMs)
            appendLine("""<td class="num" data-sort="${state.runtimeMs}">$time</td></tr>""")
        }
        appendLine("</tbody></table></div></section>")
    }

    private fun bar(pass: Int, fail: Int, other: Int): String {
        val total = (pass + fail + other).coerceAtLeast(1)
        fun part(n: Int, css: String) =
            if (n == 0) "" else """<span class="$css" style="flex-grow:${n * BAR_SCALE / total}"></span>"""
        val parts = part(pass, "p") + part(fail, "f") + part(other, "o")
        return """<span class="bar" data-sort="${fail * BAR_SCALE / total}">$parts</span>"""
    }
}

internal object FailureSection {
    private const val MESSAGE_PREVIEW = 160

    fun render(out: StringBuilder, failures: List<Triaged<MergedTest>>, markup: TestMarkup) = with(out) {
        if (failures.isEmpty()) return@with
        appendLine("""<section><h2>Failing tests</h2>""")
        filter("failures", "Filter by test, module, bug or message")
        append("""<div class="scroll"><table id="failures"><thead><tr>""")
        appendLine("""<th>Test</th><th>Triage</th><th>Message</th></tr></thead><tbody>""")
        for (item in failures) {
            val result = item.item.result
            val failure = result.failure
            val message = failure?.message?.lineSequence()?.firstOrNull().orEmpty().ifEmpty { item.item.status.label }
            val detail = failure?.stackTrace.orEmpty().ifEmpty { failure?.message.orEmpty() }
            append("""<tr id="${markup.anchor(result.id)}"><td>${markup.label(result.id)}</td>""")
            append("<td>${markup.tags(item.item)}</td>")
            append("<td><details><summary>${esc(message.take(MESSAGE_PREVIEW))}</summary>")
            appendLine("<pre>${esc(detail)}</pre></details></td></tr>")
        }
        appendLine("</tbody></table></div></section>")
    }
}

internal object FlakySection {
    fun render(out: StringBuilder, flaky: List<MergedTest>, markup: TestMarkup) = with(out) {
        if (flaky.isEmpty()) return@with
        appendLine("""<section><h2>Flaky tests</h2>""")
        appendLine("""<p class="lead">These failed, then passed on a later attempt. They count as passed.</p>""")
        appendLine("""<ul class="tests">""")
        flaky.forEach { test ->
            val attempts = test.attempts.joinToString(" → ") { it.label.lowercase() }
            appendLine("""<li>${markup.label(test.result.id)} <span class="muted">$attempts</span></li>""")
        }
        appendLine("</ul></section>")
    }
}

internal object KnownFailuresSection {
    fun render(out: StringBuilder, analysis: Analysis) = with(out) {
        val expired = analysis.failures.filter { it.state == TriageState.EXPIRED }.mapNotNull { it.entry }.distinct()
        val unused = analysis.unusedKnownFailures
        if (expired.isEmpty() && unused.isEmpty()) return@with
        appendLine("""<section><h2>Known-failures list</h2>""")
        if (expired.isNotEmpty()) {
            appendLine("<h3>Past their fix-by date</h3><ul>")
            expired.forEach {
                val bug = esc(it.bug.orEmpty())
                appendLine("<li>line ${it.line}: <code>${esc(it.pattern)}</code> $bug, due ${it.until}</li>")
            }
            appendLine("</ul>")
        }
        if (unused.isNotEmpty()) {
            appendLine("<h3>Matched nothing in this run (fixed, or no longer run?)</h3><ul>")
            unused.forEach {
                appendLine("<li>line ${it.line}: <code>${esc(it.pattern)}</code> ${esc(it.bug.orEmpty())}</li>")
            }
            appendLine("</ul>")
        }
        appendLine("</section>")
    }
}

private fun StringBuilder.filter(table: String, placeholder: String) {
    append("""<input class="filter" type="search" placeholder="$placeholder" """)
    appendLine("""data-filter="$table" aria-label="$placeholder">""")
}
