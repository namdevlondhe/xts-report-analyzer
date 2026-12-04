package dev.namdev.xtsreport.analysis

import dev.namdev.xtsreport.model.ModuleId
import dev.namdev.xtsreport.model.TestId
import dev.namdev.xtsreport.model.TestStatus

enum class Change(val label: String, val plural: String, val description: String) {
    REGRESSION("Regression", "regressions", "passed in the baseline, fails now"),
    NEW_FAILURE("New, failing", "new, failing", "not in the baseline, fails now"),
    STILL_FAILING("Still failing", "still failing", "failed in the baseline too"),
    FIXED("Fixed", "fixed", "failed in the baseline, passes now"),
}

data class TestChange(val id: TestId, val change: Change, val before: TestStatus?, val after: TestStatus?)

/** Tests of a module that ran in the baseline but have no result now, usually because the module crashed. */
data class MissingTests(val module: ModuleId, val count: Int, val moduleFinished: Boolean)

/** What changed between a baseline build and the candidate. */
class RunDiff(baseline: Snapshot, candidate: Snapshot) {

    val changes: List<TestChange>
    val missing: List<MissingTests>
    val newlyIncomplete: List<ModuleId>
    val newTests: Int
    val passRateDelta: Double = candidate.passRate - baseline.passRate
    val baselineBuild: String = baseline.build.fingerprint

    init {
        changes = (baseline.tests.keys + candidate.tests.keys).sorted().mapNotNull { id ->
            val before = baseline.tests[id]?.status
            val after = candidate.tests[id]?.status
            changeOf(before, after)?.let { TestChange(id, it, before, after) }
        }
        missing = baseline.tests.keys.filter { it !in candidate.tests }
            .groupingBy { it.module }.eachCount()
            .map { (module, count) -> MissingTests(module, count, candidate.modules[module]?.done == true) }
            .sortedBy { it.module }
        newlyIncomplete = candidate.incompleteModules.map { it.id }.filter { baseline.modules[it]?.done == true }
        newTests = candidate.tests.keys.count { it !in baseline.tests }
    }

    fun of(change: Change): List<TestChange> = changes.filter { it.change == change }
    val regressions: List<TestChange> get() = of(Change.REGRESSION)

    private fun changeOf(before: TestStatus?, after: TestStatus?): Change? = when {
        after == null -> null
        after.isFailure && before == TestStatus.PASS -> Change.REGRESSION
        after.isFailure && before == null -> Change.NEW_FAILURE
        after.isFailure && before?.isFailure == true -> Change.STILL_FAILING
        after == TestStatus.PASS && before?.isFailure == true -> Change.FIXED
        else -> null
    }
}
