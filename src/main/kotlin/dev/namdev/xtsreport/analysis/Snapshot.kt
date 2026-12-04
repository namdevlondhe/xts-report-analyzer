package dev.namdev.xtsreport.analysis

import dev.namdev.xtsreport.model.BuildInfo
import dev.namdev.xtsreport.model.ModuleId
import dev.namdev.xtsreport.model.SuiteRun
import dev.namdev.xtsreport.model.TestId
import dev.namdev.xtsreport.model.TestResult
import dev.namdev.xtsreport.model.TestStatus

/** Final state of one test after all attempts; [attempts] lists every outcome, oldest first. */
data class MergedTest(val result: TestResult, val attempts: List<TestStatus>) {
    val status: TestStatus get() = result.status

    /** Failed at least once and passed at least once. Retries hid a problem that will come back. */
    val isFlaky: Boolean get() = TestStatus.PASS in attempts && attempts.any { it.isFailure }
}

data class ModuleState(val id: ModuleId, val done: Boolean, val incompleteReason: String?, val runtimeMs: Long)

/**
 * The combined view of several runs of one build: shards, retries and re-runs. Runs are applied in the order they
 * started, so a retry's outcome replaces the first attempt's.
 */
class Snapshot private constructor(
    val runs: List<SuiteRun>,
    val tests: Map<TestId, MergedTest>,
    val modules: Map<ModuleId, ModuleState>,
    val warnings: List<String>,
) {
    /** Build of the latest run: when inputs disagree, [warnings] says so. */
    val build: BuildInfo get() = runs.last().build
    val suite: String get() = runs.last().title

    fun count(status: TestStatus): Int = tests.values.count { it.status == status }
    val total: Int get() = tests.size
    val failures: List<MergedTest> get() = tests.values.filter { it.status.isFailure }
    val flaky: List<MergedTest> get() = tests.values.filter { it.isFlaky }
    val incompleteModules: List<ModuleState> get() = modules.values.filter { !it.done }

    /** Tests that are not skipped by design; the pass rate is measured over these. */
    val executed: Int get() = tests.values.count { it.status != TestStatus.IGNORED }
    val passRate: Double get() = if (executed == 0) 0.0 else count(TestStatus.PASS).toDouble() / executed

    companion object {
        fun of(runs: List<SuiteRun>): Snapshot {
            require(runs.isNotEmpty()) { "at least one run is needed" }
            val ordered = runs.withIndex().sortedWith(compareBy({ it.value.startMs }, { it.index })).map { it.value }
            val tests = sortedMapOf<TestId, MergedTest>()
            val modules = sortedMapOf<ModuleId, ModuleState>()
            for (run in ordered) {
                for (module in run.modules) {
                    val previous = modules[module.id]
                    modules[module.id] = ModuleState(
                        id = module.id,
                        // A shard or retry that finishes the module settles it; an earlier crash is history.
                        done = module.done || (previous?.done == true && module.tests.isEmpty()),
                        incompleteReason = module.incompleteReason ?: previous?.incompleteReason,
                        runtimeMs = (previous?.runtimeMs ?: 0) + module.runtimeMs,
                    )
                    for (test in module.tests) {
                        val attempts = tests[test.id]?.attempts.orEmpty() + test.status
                        tests[test.id] = MergedTest(test, attempts)
                    }
                }
            }
            val settled = modules.mapValues { (_, module) ->
                module.copy(incompleteReason = module.incompleteReason.takeUnless { module.done })
            }
            return Snapshot(ordered, tests, settled, warningsFor(ordered))
        }

        private fun warningsFor(runs: List<SuiteRun>): List<String> = buildList {
            val fingerprints = runs.map { it.build.fingerprint }.distinct()
            if (fingerprints.size > 1) {
                add("Inputs come from ${fingerprints.size} different builds: ${fingerprints.joinToString()}")
            }
            val suites = runs.map { it.title }.distinct()
            if (suites.size > 1) add("Inputs come from different suites: ${suites.joinToString()}")
        }
    }
}
