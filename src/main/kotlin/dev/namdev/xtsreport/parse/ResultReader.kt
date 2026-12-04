package dev.namdev.xtsreport.parse

import dev.namdev.xtsreport.model.BuildInfo
import dev.namdev.xtsreport.model.Failure
import dev.namdev.xtsreport.model.ModuleId
import dev.namdev.xtsreport.model.ModuleResult
import dev.namdev.xtsreport.model.SuiteRun
import dev.namdev.xtsreport.model.TestId
import dev.namdev.xtsreport.model.TestResult
import dev.namdev.xtsreport.model.TestStatus
import java.io.InputStream
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants
import javax.xml.stream.XMLStreamException
import javax.xml.stream.XMLStreamReader

class ResultFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Reads a Compatibility Test Suite result (test_result.xml, as written by Tradefed for CTS, VTS, GTS, STS and
 * the other xTS suites). The file is streamed, so result files of hundreds of megabytes are fine: logcat and bug
 * report elements are skipped, and only the start of each stack trace is kept.
 */
object ResultReader {

    /** Long enough for any useful stack trace; a few failing tests sometimes dump megabytes. */
    const val MAX_STACK_CHARS = 8_000

    private val factory: XMLInputFactory = XMLInputFactory.newFactory().apply {
        // The input comes from a device lab, not from us: no DTDs and no external entities.
        setProperty(XMLInputFactory.SUPPORT_DTD, false)
        setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false)
        setProperty(XMLInputFactory.IS_COALESCING, true)
    }

    fun read(input: InputStream, source: String): SuiteRun {
        val reader = try {
            factory.createXMLStreamReader(input)
        } catch (e: XMLStreamException) {
            throw ResultFormatException("$source: not XML (${e.message})", e)
        }
        try {
            return Parser(reader, source).parse()
        } catch (e: XMLStreamException) {
            throw ResultFormatException("$source: malformed XML at line ${e.location?.lineNumber} (${e.message})", e)
        } finally {
            reader.close()
        }
    }

    private class Parser(private val xml: XMLStreamReader, private val source: String) {
        private var run: SuiteRun? = null
        private var build = BuildInfo.UNKNOWN
        private val modules = mutableListOf<ModuleResult>()

        fun parse(): SuiteRun {
            while (xml.hasNext()) {
                if (xml.next() != XMLStreamConstants.START_ELEMENT) continue
                when (xml.localName) {
                    "Result" -> run = readResultAttributes()
                    "Build" -> build = readBuild()
                    "Module" -> modules += readModule()
                }
            }
            val header = run ?: throw ResultFormatException(
                "$source: no <Result> element; is this a Tradefed test_result.xml?",
            )
            return header.copy(build = build, modules = modules.toList())
        }

        private fun attr(name: String): String = xml.getAttributeValue(null, name).orEmpty()

        private fun readResultAttributes() = SuiteRun(
            source = source,
            suiteName = attr("suite_name"),
            suiteVersion = attr("suite_version"),
            suitePlan = attr("suite_plan"),
            startMs = attr("start").toLongOrNull() ?: 0,
            endMs = attr("end").toLongOrNull() ?: 0,
            devices = attr("devices"),
            commandLine = attr("command_line_args"),
            build = BuildInfo.UNKNOWN,
            modules = emptyList(),
        )

        private fun readBuild() = BuildInfo(
            fingerprint = attr("build_fingerprint").ifEmpty { "unknown" },
            device = attr("build_device"),
            model = attr("build_model"),
            sdk = attr("build_version_sdk"),
            release = attr("build_version_release"),
            type = attr("build_type"),
            abis = attr("build_abis"),
        )

        private fun readModule(): ModuleResult {
            val id = ModuleId(attr("name"), attr("abi"))
            val done = attr("done").ifEmpty { "true" }.toBoolean()
            val runtime = attr("runtime").toLongOrNull() ?: 0
            var reason: String? = null
            var className = ""
            val tests = mutableListOf<TestResult>()
            forEachChild { name ->
                when (name) {
                    "Reason" -> reason = attr("message").ifEmpty { attr("error_name") }.ifEmpty { null }
                    "TestCase" -> className = attr("name")
                    "Test" -> tests += readTest(TestId(id, className, attr("name")))
                    else -> Unit
                }
            }
            return ModuleResult(id, done, runtime, reason, tests)
        }

        private fun readTest(id: TestId): TestResult {
            val status = TestStatus.parse(attr("result"))
            var failure: Failure? = null
            var message = ""
            forEachChild { name ->
                when (name) {
                    "Failure" -> {
                        message = attr("message")
                        failure = Failure(message, "")
                    }
                    "StackTrace" -> failure = Failure(message, xml.elementText.take(MAX_STACK_CHARS).trim())
                    else -> skipElement()
                }
            }
            return TestResult(id, status, failure?.takeIf { status != TestStatus.PASS })
        }

        /** Calls [onStart] for every start tag below the current element, until the current element ends. */
        private inline fun forEachChild(onStart: (String) -> Unit) {
            var depth = 1
            while (depth > 0 && xml.hasNext()) {
                when (xml.next()) {
                    XMLStreamConstants.START_ELEMENT -> {
                        depth++
                        onStart(xml.localName)
                        // getElementText and skipElement consume the element, end tag included.
                        if (xml.eventType == XMLStreamConstants.END_ELEMENT) depth--
                    }
                    XMLStreamConstants.END_ELEMENT -> depth--
                }
            }
        }

        private fun skipElement() {
            var depth = 1
            while (depth > 0) {
                when (xml.next()) {
                    XMLStreamConstants.START_ELEMENT -> depth++
                    XMLStreamConstants.END_ELEMENT -> depth--
                }
            }
        }
    }
}
