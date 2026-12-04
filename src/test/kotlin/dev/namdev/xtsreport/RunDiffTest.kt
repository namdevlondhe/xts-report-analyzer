package dev.namdev.xtsreport

import dev.namdev.xtsreport.analysis.Analysis
import dev.namdev.xtsreport.analysis.Change
import dev.namdev.xtsreport.analysis.GatePolicy
import dev.namdev.xtsreport.analysis.KnownFailuresParser
import dev.namdev.xtsreport.analysis.RunDiff
import dev.namdev.xtsreport.analysis.Snapshot
import dev.namdev.xtsreport.model.ModuleId
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RunDiffTest {

    private val baseline = Snapshot.of(
        listOf(
            ResultXml(fingerprint = "build/1").module("CtsA") {
                case("a.T") {
                    pass("regressed", "stable")
                    fail("fixed")
                    fail("stillBroken")
                    pass("removed")
                }
            }.module("CtsCrash") { case("c.T") { pass("t1", "t2", "t3") } }.run(),
        ),
    )

    private val candidate = Snapshot.of(
        listOf(
            ResultXml(fingerprint = "build/2").module("CtsA") {
                case("a.T") {
                    fail("regressed")
                    pass("stable", "fixed")
                    fail("stillBroken")
                    fail("brandNew")
                    pass("alsoNew")
                }
            }.module("CtsCrash", done = false, reason = "Process crashed.") { case("c.T") { pass("t1") } }.run(),
        ),
    )

    @Test
    fun `classifies every changed test`() {
        val diff = RunDiff(baseline, candidate)
        fun names(change: Change) = diff.of(change).map { it.id.method }

        assertEquals(listOf("regressed"), names(Change.REGRESSION))
        assertEquals(listOf("brandNew"), names(Change.NEW_FAILURE))
        assertEquals(listOf("stillBroken"), names(Change.STILL_FAILING))
        assertEquals(listOf("fixed"), names(Change.FIXED))
        assertEquals(2, diff.newTests)
    }

    @Test
    fun `reports tests that went missing and modules that stopped finishing`() {
        val diff = RunDiff(baseline, candidate)

        assertEquals(listOf(ModuleId("CtsCrash", "x86_64")), diff.newlyIncomplete)
        val missing = diff.missing.associate { it.module.name to (it.count to it.moduleFinished) }
        assertEquals(mapOf("CtsA" to (1 to true), "CtsCrash" to (2 to false)), missing)
    }

    @Test
    fun `gate policies`() {
        val known = KnownFailuresParser.parse("CtsA a.T#stillBroken\nCtsA a.T#brandNew until=2026-01-01")
        val analysis = Analysis(candidate, baseline, known, LocalDate.of(2026, 12, 4))

        assertEquals(
            listOf(
                "1 failing test(s) not in the known-failures list",
                "1 known failure(s) past their fix-by date",
                "1 module(s) did not finish",
            ),
            analysis.gateFindings(GatePolicy.UNKNOWN),
        )
        assertEquals(
            listOf("1 regression(s) against the baseline", "1 module(s) finished in the baseline but not now"),
            analysis.gateFindings(GatePolicy.REGRESSIONS),
        )
        assertEquals(listOf("3 failing test(s)", "1 module(s) did not finish"), analysis.gateFindings(GatePolicy.ANY))
        assertTrue(analysis.gateFindings(GatePolicy.NEVER).isEmpty())
    }

    @Test
    fun `warns when the baseline is the same build`() {
        val analysis = Analysis(candidate, candidate, emptyList(), LocalDate.of(2026, 12, 4))
        assertEquals(listOf("The baseline and the candidate are the same build (build/2)"), analysis.warnings)
    }
}
