package dev.namdev.xtsreport

import dev.namdev.xtsreport.analysis.Snapshot
import dev.namdev.xtsreport.model.ModuleId
import dev.namdev.xtsreport.model.TestStatus
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SnapshotTest {

    private val first = ResultXml(start = 1_000).module("CtsA") {
        case("a.T") {
            pass("stable")
            fail("flaky")
            fail("broken")
        }
    }.module("CtsB", done = false, reason = "Process crashed.") { case("b.T") { pass("t1") } }

    private val retry = ResultXml(start = 5_000).module("CtsA") {
        case("a.T") {
            pass("flaky")
            fail("broken")
        }
    }.module("CtsB") { case("b.T") { pass("t1", "t2") } }

    @Test
    fun `a retry replaces earlier outcomes and exposes flaky tests`() {
        val snapshot = Snapshot.of(listOf(first.run(), retry.run()))

        val byName = snapshot.tests.values.associateBy { it.result.id.method }
        assertEquals(TestStatus.PASS, byName.getValue("flaky").status)
        assertTrue(byName.getValue("flaky").isFlaky)
        assertEquals(listOf(TestStatus.FAIL, TestStatus.FAIL), byName.getValue("broken").attempts)
        assertFalse(byName.getValue("broken").isFlaky)
        assertEquals(listOf("broken"), snapshot.failures.map { it.result.id.method })
        assertEquals(5, snapshot.total)
    }

    @Test
    fun `runs merge in the order they started, whatever the argument order`() {
        val snapshot = Snapshot.of(listOf(retry.run("retry"), first.run("first")))

        assertEquals(listOf("first", "retry"), snapshot.runs.map { it.source })
        assertEquals(1, snapshot.failures.size)
        assertEquals(1, snapshot.flaky.size)
    }

    @Test
    fun `a module that finishes on retry is done, and loses its crash reason`() {
        val snapshot = Snapshot.of(listOf(first.run(), retry.run()))
        val b = snapshot.modules.getValue(ModuleId("CtsB", "x86_64"))

        assertTrue(b.done)
        assertEquals(null, b.incompleteReason)
        assertEquals(3_000, b.runtimeMs)
        assertTrue(snapshot.incompleteModules.isEmpty())
    }

    @Test
    fun `a module that never finishes stays unfinished with its reason`() {
        val snapshot = Snapshot.of(listOf(first.run()))

        assertEquals(listOf("Process crashed."), snapshot.incompleteModules.map { it.incompleteReason })
    }

    @Test
    fun `pass rate leaves out tests skipped by design`() {
        val snapshot = Snapshot.of(
            listOf(
                ResultXml().module("CtsA") {
                    case("a.T") {
                        pass("p1", "p2", "p3")
                        fail("f1")
                        test("i1", "IGNORED")
                    }
                }.run(),
            ),
        )
        assertEquals(4, snapshot.executed)
        assertEquals(0.75, snapshot.passRate)
    }

    @Test
    fun `warns when inputs come from different builds or suites`() {
        val other = ResultXml(start = 9_000, fingerprint = "other/build", suite = "VTS").module("VtsA").run()
        val warnings = Snapshot.of(listOf(first.run(), other)).warnings

        assertEquals(2, warnings.size)
        assertTrue(warnings[0].startsWith("Inputs come from 2 different builds"))
        assertTrue(Snapshot.of(listOf(first.run(), retry.run())).warnings.isEmpty())
    }
}
