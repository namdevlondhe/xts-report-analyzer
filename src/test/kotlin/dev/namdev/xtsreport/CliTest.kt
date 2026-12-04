package dev.namdev.xtsreport

import com.github.ajalt.clikt.testing.test
import dev.namdev.xtsreport.cli.XtsReportCommand
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CliTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun result(xml: ResultXml) = tmp.newFile().apply { writeText(xml.xml()) }.path

    private val green = ResultXml().module("CtsA") { case("a.T") { pass("t") } }
    private val red = ResultXml(start = 2_000).module("CtsA") { case("a.T") { fail("t") } }

    @Test
    fun `writes all three reports and exits 0 when the gate passes`() {
        val out = tmp.newFolder("out")
        val run = XtsReportCommand().test(listOf(result(green), "--out", out.path))

        assertEquals(0, run.statusCode, run.output)
        assertEquals(setOf("index.html", "summary.md", "junit.xml"), out.list()!!.toSet())
        assertTrue("Pass rate     100.00% (1 of 1 executed)" in run.output)
    }

    @Test
    fun `exits 1 when the gate fails and 0 with --fail-on never`() {
        val failing = result(red)
        val out = tmp.newFolder("out").path

        val gated = XtsReportCommand().test(listOf(failing, "--out", out))
        assertEquals(1, gated.statusCode)
        assertTrue("FAILED (--fail-on unknown): 1 failing test(s)" in gated.stderr)
        assertEquals(0, XtsReportCommand().test(listOf(failing, "--out", out, "--fail-on", "never")).statusCode)
    }

    @Test
    fun `regressions policy needs a baseline and compares with it`() {
        val out = tmp.newFolder("out").path
        val noBaseline = XtsReportCommand().test(listOf(result(red), "--out", out, "--fail-on", "regressions"))
        assertEquals(2, noBaseline.statusCode)
        assertTrue("needs a --baseline" in noBaseline.stderr)

        val compared = XtsReportCommand().test(
            listOf(result(red), "--baseline", result(green), "--out", out, "--fail-on", "regressions"),
        )
        assertEquals(1, compared.statusCode)
        assertTrue("1 regression(s) against the baseline" in compared.stderr)
    }

    @Test
    fun `unreadable input exits 2 with the reason`() {
        val bad = tmp.newFile("bad.xml").apply { writeText("<testsuites/>") }
        val run = XtsReportCommand().test(listOf(bad.path, "--out", tmp.newFolder().path))

        assertEquals(2, run.statusCode)
        assertTrue("no <Result> element" in run.stderr)
    }
}
