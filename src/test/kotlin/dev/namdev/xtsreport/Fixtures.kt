package dev.namdev.xtsreport

import dev.namdev.xtsreport.model.SuiteRun
import dev.namdev.xtsreport.parse.ResultReader

/** Builds small test_result.xml documents in the shape Tradefed writes. */
class ResultXml(
    private val start: Long = 1_000,
    private val fingerprint: String = "brand/product/device:15/ID/1:userdebug/test-keys",
    private val suite: String = "CTS",
) {
    private val modules = StringBuilder()

    fun module(
        name: String,
        abi: String = "x86_64",
        done: Boolean = true,
        reason: String? = null,
        body: ModuleXml.() -> Unit = {},
    ): ResultXml = apply {
        val content = ModuleXml().apply(body)
        modules.append("""<Module name="$name" abi="$abi" runtime="1500" done="$done">""")
        reason?.let { modules.append("""<Reason message="$it" error_name="INSTRUMENTATION_CRASH"/>""") }
        modules.append(content.xml).append("</Module>\n")
    }

    fun xml(): String = """<?xml version='1.0' encoding='UTF-8' standalone='no' ?>
        |<Result start="$start" end="${start + 60_000}" suite_name="$suite" suite_version="15_r3" suite_plan="cts" devices="DEV1" command_line_args="cts">
        |<Build build_fingerprint="$fingerprint" build_model="Model" build_device="device" build_version_sdk="35" build_version_release="15" build_type="userdebug" build_abis="x86_64"/>
        |<Summary pass="0" failed="0"/>
        |$modules</Result>
    """.trimMargin()

    fun run(source: String = "test"): SuiteRun = ResultReader.read(xml().byteInputStream(), source)
}

class ModuleXml {
    val xml = StringBuilder()

    fun case(className: String, body: CaseXml.() -> Unit) {
        xml.append("""<TestCase name="$className">""").append(CaseXml().apply(body).xml).append("</TestCase>")
    }
}

class CaseXml {
    val xml = StringBuilder()

    fun pass(vararg methods: String) = methods.forEach { xml.append("""<Test result="pass" name="$it"/>""") }

    fun test(method: String, result: String) = xml.append("""<Test result="$result" name="$method"/>""")

    fun fail(method: String, message: String = "java.lang.AssertionError: boom", stack: String = message) {
        xml.append("""<Test result="fail" name="$method"><Failure message="${esc(message)}">""")
        xml.append("<StackTrace>${esc(stack)}</StackTrace></Failure>")
        xml.append("""<BugReport file_name="b.zip">ignored</BugReport>""")
        xml.append("""<Logcat file_name="l.txt">noise</Logcat></Test>""")
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")
}
