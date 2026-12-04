package dev.namdev.xtsreport.parse

import dev.namdev.xtsreport.model.SuiteRun
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.io.path.extension
import kotlin.io.path.inputStream
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.streams.asSequence

/**
 * Finds and reads the result files behind a path given on the command line:
 *  - a test_result.xml (or any XML file),
 *  - a results zip, as Tradefed writes next to each session directory,
 *  - a directory, searched for test_result.xml files (so `android-cts/results` reads every session in it).
 */
object ResultLocator {

    const val RESULT_FILE = "test_result.xml"
    private const val MAX_DEPTH = 4

    fun read(path: Path): List<SuiteRun> = when {
        path.isDirectory() -> findInDirectory(path).map(::readFile).ifEmpty {
            throw ResultFormatException("$path: no $RESULT_FILE found (searched $MAX_DEPTH levels deep)")
        }
        path.isRegularFile() && path.extension.equals("zip", ignoreCase = true) -> readZip(path)
        path.isRegularFile() -> listOf(readFile(path))
        else -> throw ResultFormatException("$path: no such file or directory")
    }

    private fun findInDirectory(dir: Path): List<Path> = Files.walk(dir, MAX_DEPTH).use { paths ->
        paths.asSequence().filter { it.name == RESULT_FILE && it.isRegularFile() }.sorted().toList()
    }

    private fun readFile(path: Path): SuiteRun =
        path.inputStream().buffered().use { ResultReader.read(it, path.toString()) }

    private fun readZip(path: Path): List<SuiteRun> = ZipFile(path.toFile()).use { zip ->
        zip.entries().asSequence()
            .filter { !it.isDirectory && it.name.substringAfterLast('/') == RESULT_FILE }
            .sortedBy { it.name }
            .map { entry -> zip.getInputStream(entry).buffered().use { ResultReader.read(it, "$path!${entry.name}") } }
            .toList()
            .ifEmpty { throw ResultFormatException("$path: the zip holds no $RESULT_FILE") }
    }
}
