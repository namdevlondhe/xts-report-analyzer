package dev.namdev.xtsreport.model

/** Outcome of one test, as written by Tradefed in the `result` attribute. */
enum class TestStatus(val label: String) {
    PASS("Pass"),
    FAIL("Fail"),
    ASSUMPTION_FAILURE("Assumption failure"),
    IGNORED("Ignored"),
    INCOMPLETE("Incomplete"),
    ;

    val isFailure: Boolean get() = this == FAIL || this == INCOMPLETE

    companion object {
        /** Tradefed has written these in several spellings across report versions. */
        fun parse(value: String): TestStatus = when (value.trim().lowercase().replace('-', '_')) {
            "pass", "passed" -> PASS
            "fail", "failed", "failure" -> FAIL
            "assumption_failure", "assumption failure" -> ASSUMPTION_FAILURE
            "ignored", "skipped", "not_executed" -> IGNORED
            else -> INCOMPLETE
        }
    }
}

/** A module runs once per ABI; Tradefed names it "abi module", e.g. "arm64-v8a CtsMediaTestCases". */
data class ModuleId(val name: String, val abi: String) : Comparable<ModuleId> {
    override fun compareTo(other: ModuleId) = compareValuesBy(this, other, ModuleId::name, ModuleId::abi)
    override fun toString() = if (abi.isEmpty()) name else "$abi $name"
}

data class TestId(val module: ModuleId, val className: String, val method: String) : Comparable<TestId> {
    val testName: String get() = "$className#$method"
    override fun compareTo(other: TestId) =
        compareValuesBy(this, other, TestId::module, TestId::className, TestId::method)
    override fun toString() = "$module $testName"
}

data class Failure(val message: String, val stackTrace: String)

data class TestResult(val id: TestId, val status: TestStatus, val failure: Failure? = null)

data class ModuleResult(
    val id: ModuleId,
    val done: Boolean,
    val runtimeMs: Long,
    /** Why the module did not finish, when [done] is false. */
    val incompleteReason: String?,
    val tests: List<TestResult>,
)

data class BuildInfo(
    val fingerprint: String,
    val device: String,
    val model: String,
    val sdk: String,
    val release: String,
    val type: String,
    val abis: String,
) {
    companion object {
        val UNKNOWN = BuildInfo("unknown", "", "", "", "", "", "")
    }
}

/** One test_result.xml: a whole suite run, a shard, or a retry. */
data class SuiteRun(
    val source: String,
    val suiteName: String,
    val suiteVersion: String,
    val suitePlan: String,
    val startMs: Long,
    val endMs: Long,
    val devices: String,
    val commandLine: String,
    val build: BuildInfo,
    val modules: List<ModuleResult>,
) {
    val title: String get() = listOf(suiteName, suiteVersion).filter { it.isNotEmpty() }.joinToString(" ")
}
