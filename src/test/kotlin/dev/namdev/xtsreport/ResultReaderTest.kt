package dev.namdev.xtsreport

import dev.namdev.xtsreport.model.ModuleId
import dev.namdev.xtsreport.model.TestStatus
import dev.namdev.xtsreport.parse.ResultFormatException
import dev.namdev.xtsreport.parse.ResultReader
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ResultReaderTest {

    @Test
    fun `reads header, build, modules and every status`() {
        val run = ResultXml(start = 42).module("CtsFooTestCases") {
            case("android.foo.cts.FooTest") {
                pass("testA")
                fail(
                    "testB",
                    "java.lang.AssertionError: expected:<1> but was:<2>",
                    "java.lang.AssertionError: x\n\tat a.B.c(B.java:1)",
                )
                test("testC", "ASSUMPTION_FAILURE")
                test("testD", "IGNORED")
            }
        }.run("in.xml")

        assertEquals("CTS 15_r3", run.title)
        assertEquals(42L, run.startMs)
        assertEquals("brand/product/device:15/ID/1:userdebug/test-keys", run.build.fingerprint)
        assertEquals("35", run.build.sdk)
        val module = run.modules.single()
        assertEquals(ModuleId("CtsFooTestCases", "x86_64"), module.id)
        assertTrue(module.done)
        assertEquals(
            listOf(TestStatus.PASS, TestStatus.FAIL, TestStatus.ASSUMPTION_FAILURE, TestStatus.IGNORED),
            module.tests.map { it.status },
        )
        val failed = module.tests[1]
        assertEquals("android.foo.cts.FooTest#testB", failed.id.testName)
        assertEquals("java.lang.AssertionError: expected:<1> but was:<2>", failed.failure?.message)
        assertEquals("java.lang.AssertionError: x\n\tat a.B.c(B.java:1)", failed.failure?.stackTrace)
        assertNull(module.tests[0].failure)
    }

    @Test
    fun `an unfinished module keeps its reason`() {
        val module = ResultXml().module("CtsBar", done = false, reason = "Process crashed.") {
            case("a.BarTest") { pass("testA") }
        }.run().modules.single()

        assertFalse(module.done)
        assertEquals("Process crashed.", module.incompleteReason)
        assertEquals(1, module.tests.size)
    }

    @Test
    fun `test cases in several modules and ABIs stay apart`() {
        val run = ResultXml()
            .module("CtsA", abi = "x86_64") { case("a.T") { pass("t1", "t2") } }
            .module("CtsA", abi = "x86") { case("a.T") { pass("t1") } }
            .module("CtsB") { case("b.T") { pass("t1") }; case("b.U") { pass("t1") } }
            .run()

        assertEquals(listOf(2, 1, 2), run.modules.map { it.tests.size })
        assertEquals(listOf("b.T", "b.U"), run.modules[2].tests.map { it.id.className })
    }

    @Test
    fun `unknown statuses count as incomplete, older spellings are understood`() {
        assertEquals(TestStatus.PASS, TestStatus.parse("PASSED"))
        assertEquals(TestStatus.FAIL, TestStatus.parse("failure"))
        assertEquals(TestStatus.ASSUMPTION_FAILURE, TestStatus.parse("assumption-failure"))
        assertEquals(TestStatus.IGNORED, TestStatus.parse("skipped"))
        assertEquals(TestStatus.INCOMPLETE, TestStatus.parse("incomplete"))
        assertEquals(TestStatus.INCOMPLETE, TestStatus.parse(""))
    }

    @Test
    fun `very long stack traces are cut`() {
        val stack = "x".repeat(ResultReader.MAX_STACK_CHARS * 2)
        val run = ResultXml().module("CtsA") { case("a.T") { fail("t", "m", stack) } }.run()
        val test = run.modules.single().tests.single()
        assertEquals(ResultReader.MAX_STACK_CHARS, test.failure?.stackTrace?.length)
    }

    @Test
    fun `rejects files that are not results`() {
        val notResult = assertFailsWith<ResultFormatException> {
            ResultReader.read("<testsuites/>".byteInputStream(), "junit.xml")
        }
        assertTrue("no <Result> element" in notResult.message.orEmpty())
        assertFailsWith<ResultFormatException> { ResultReader.read("<Result><Module".byteInputStream(), "cut.xml") }
        assertFailsWith<ResultFormatException> { ResultReader.read("not xml".byteInputStream(), "text.xml") }
    }

    @Test
    fun `does not resolve external entities`() {
        val secret = kotlin.io.path.createTempFile().toFile().apply { writeText("SECRET"); deleteOnExit() }
        val xml = """<?xml version="1.0"?>
            <!DOCTYPE Result [<!ENTITY x SYSTEM "${secret.toURI()}">]>
            <Result suite_name="&x;"/>
        """.trimIndent()
        val result = runCatching { ResultReader.read(xml.byteInputStream(), "evil.xml") }
        assertFalse(result.getOrNull()?.suiteName.orEmpty().contains("SECRET"))
    }
}
