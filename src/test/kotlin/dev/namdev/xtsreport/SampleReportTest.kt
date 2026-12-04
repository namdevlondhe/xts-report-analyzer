package dev.namdev.xtsreport

import dev.namdev.xtsreport.cli.XtsReportCommand
import com.github.ajalt.clikt.testing.test
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The committed docs/sample-report must match what the current code makes of samples/. */
class SampleReportTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val samples = File("samples")

    private fun render(out: File, vararg extra: String) = XtsReportCommand().test(
        listOf(
            "samples/candidate", "samples/candidate-retry",
            "--baseline", "samples/baseline",
            "--known-failures", "samples/known-failures.txt",
            "--today", "2026-12-04",
            "--out", out.path,
        ) + extra,
    )

    @Test
    fun `docs sample-report is up to date`() {
        val out = tmp.newFolder("report")
        render(out)
        for (name in listOf("index.html", "summary.md", "junit.xml")) {
            assertEquals(
                File("docs/sample-report", name).readText(),
                out.resolve(name).readText(),
                "docs/sample-report/$name is stale: run ./gradlew sampleReport",
            )
        }
    }

    @Test
    fun `the sample stories come out as intended`() {
        assertTrue(samples.isDirectory)
        val result = render(tmp.newFolder("gate"))
        val out = result.output

        assertEquals(1, result.statusCode)
        assertTrue("Failing       18: 10 unknown, 5 known, 3 expired" in out, out)
        assertTrue("Flaky         3" in out, out)
        assertTrue("Root causes   5" in out, out)
        assertTrue("13 regressions, 1 new, failing, 4 still failing, 2 fixed" in out, out)
    }
}
