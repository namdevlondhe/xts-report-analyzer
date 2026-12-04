package dev.namdev.xtsreport

import dev.namdev.xtsreport.parse.ResultFormatException
import dev.namdev.xtsreport.parse.ResultLocator
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ResultLocatorTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val xml = ResultXml().module("CtsA") { case("a.T") { pass("t") } }.xml()

    @Test
    fun `reads a file, every session in a results directory, and a results zip`() {
        val results = tmp.newFolder("results")
        listOf("2026.12.03_10.00.00", "2026.12.03_15.00.00").forEach {
            results.resolve(it).apply { mkdirs() }.resolve(ResultLocator.RESULT_FILE).writeText(xml)
        }
        val zip = tmp.newFile("session.zip")
        ZipOutputStream(zip.outputStream()).use {
            it.putNextEntry(ZipEntry("2026.12.03_10.00.00/logs/readme.txt"))
            it.write("x".toByteArray())
            it.putNextEntry(ZipEntry("2026.12.03_10.00.00/test_result.xml"))
            it.write(xml.toByteArray())
        }

        assertEquals(1, ResultLocator.read(results.resolve("2026.12.03_10.00.00/test_result.xml").toPath()).size)
        assertEquals(2, ResultLocator.read(results.toPath()).size)
        val fromZip = ResultLocator.read(zip.toPath()).single()
        assertEquals("$zip!2026.12.03_10.00.00/test_result.xml", fromZip.source)
        assertEquals(1, fromZip.modules.size)
    }

    @Test
    fun `explains what is missing`() {
        val empty = tmp.newFolder("empty")
        val emptyZip = tmp.newFile("empty.zip")
        ZipOutputStream(emptyZip.outputStream()).use { it.putNextEntry(ZipEntry("a.txt")) }
        assertFailsWith<ResultFormatException> { ResultLocator.read(empty.toPath()) }
        assertFailsWith<ResultFormatException> { ResultLocator.read(emptyZip.toPath()) }
        assertFailsWith<ResultFormatException> { ResultLocator.read(empty.toPath().resolve("nope.xml")) }
    }
}
