package dev.namdev.xtsreport

import dev.namdev.xtsreport.analysis.Analysis
import dev.namdev.xtsreport.analysis.GatePolicy
import dev.namdev.xtsreport.analysis.KnownFailuresParser
import dev.namdev.xtsreport.analysis.Snapshot
import dev.namdev.xtsreport.report.HtmlReport
import dev.namdev.xtsreport.report.JUnitReport
import dev.namdev.xtsreport.report.MarkdownReport
import org.junit.Test
import org.w3c.dom.Element
import java.time.LocalDate
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReportsTest {

    private val hostile = "java.lang.AssertionError: <script>alert(1)</script> & \"quotes\" \u0007bell"

    private val analysis = Analysis(
        Snapshot.of(
            listOf(
                ResultXml().module("CtsA") {
                    case("a.T") {
                        pass("ok")
                        fail("known")
                        fail("hostile", hostile.replace("\u0007", ""), hostile.replace("\u0007", "&#7;"))
                        test("skipped", "IGNORED")
                    }
                }.module("CtsCrash", done = false, reason = "Process crashed.").run(),
            ),
        ),
        null,
        KnownFailuresParser.parse("CtsA a.T#known bug=BUG-1"),
        LocalDate.of(2026, 12, 4),
    )

    @Test
    fun `junit xml is well formed, counts known failures as skipped and unfinished modules as errors`() {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(JUnitReport.render(analysis).byteInputStream())
        val suites = doc.getElementsByTagName("testsuite")
        val a = suites.item(0) as Element
        assertEquals("x86_64 CtsA", a.getAttribute("name"))
        assertEquals("4", a.getAttribute("tests"))
        assertEquals("1", a.getAttribute("failures"))
        assertEquals("2", a.getAttribute("skipped"))
        val crash = suites.item(1) as Element
        assertEquals("1", crash.getAttribute("errors"))
        val skipped = doc.getElementsByTagName("skipped")
        assertEquals("known failure BUG-1", (skipped.item(0) as Element).getAttribute("message"))
        val failure = doc.getElementsByTagName("failure").item(0) as Element
        assertTrue(failure.getAttribute("message").contains("<script>"))
    }

    @Test
    fun `html escapes test output and is self-contained`() {
        val html = HtmlReport(analysis, GatePolicy.UNKNOWN).render()

        assertFalse("<script>alert" in html)
        assertTrue("&lt;script&gt;alert(1)&lt;/script&gt; &amp; &quot;quotes&quot;" in html)
        assertFalse(Regex("""(src|href)="https?://(?!github\.com/namdevlondhe)""").containsMatchIn(html))
        assertTrue("Gate failed" in html)
        assertTrue("Known BUG-1" in html)
        assertTrue("not finished" in html)
    }

    @Test
    fun `markdown summary leads with the gate`() {
        val md = MarkdownReport.render(analysis, GatePolicy.UNKNOWN)
        val lines = md.lines()

        assertTrue(lines[0].startsWith("## CTS 15_r3 on "))
        assertEquals(
            "**Gate failed** (`--fail-on unknown`): " +
                "1 failing test(s) not in the known-failures list; 1 module(s) did not finish",
            lines[2],
        )
        assertTrue("- `x86_64 CtsCrash`: Process crashed." in md)
        assertTrue(MarkdownReport.render(analysis, GatePolicy.NEVER).contains("**Gate passed**"))
    }
}
