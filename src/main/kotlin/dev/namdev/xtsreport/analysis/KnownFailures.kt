package dev.namdev.xtsreport.analysis

import dev.namdev.xtsreport.model.ModuleId
import dev.namdev.xtsreport.model.TestId
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * One line of a known-failures file: failures the team has triaged, with a bug and a date by which they must be
 * fixed. Format, whitespace separated:
 *
 *     <module glob> <test glob> [abi=<abi>] [bug=<id>] [until=<yyyy-mm-dd>] [note…]
 *
 * The test glob matches `package.Class#method`; `*` and `?` are wildcards. A test glob of `*` also covers the
 * module not finishing.
 */
data class KnownFailure(
    val line: Int,
    val module: String,
    val test: String,
    val abi: String? = null,
    val bug: String? = null,
    val until: LocalDate? = null,
    val note: String = "",
) {
    private val moduleRegex = globToRegex(module)
    private val testRegex = globToRegex(test)

    val coversWholeModule: Boolean get() = test == "*"

    fun matches(id: TestId): Boolean = matches(id.module) && testRegex.matches(id.testName)

    fun matches(module: ModuleId): Boolean = (abi == null || abi == module.abi) && moduleRegex.matches(module.name)

    fun isExpired(today: LocalDate): Boolean = until != null && today.isAfter(until)

    val pattern: String get() = listOfNotNull(module, test, abi?.let { "abi=$it" }).joinToString(" ")

    private companion object {
        fun globToRegex(glob: String): Regex = Regex(
            glob.split('*').joinToString(".*") { part -> part.split('?').joinToString(".") { Regex.escape(it) } },
        )
    }
}

class KnownFailuresFormatException(message: String) : Exception(message)

object KnownFailuresParser {
    private const val FIELDS = 2

    fun parse(text: String, source: String = "known failures"): List<KnownFailure> =
        text.lineSequence().withIndex().mapNotNull { (index, raw) ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith('#')) null else parseLine(line, index + 1, source)
        }.toList()

    private fun parseLine(line: String, number: Int, source: String): KnownFailure {
        val tokens = line.split(Regex("""\s+"""))
        if (tokens.size < FIELDS) {
            throw KnownFailuresFormatException("$source:$number: expected '<module> <test> [key=value…] [note]'")
        }
        val options = mutableMapOf<String, String>()
        val note = mutableListOf<String>()
        for (token in tokens.drop(FIELDS)) {
            val key = token.substringBefore('=', "")
            if (note.isEmpty() && key in KEYS) options[key] = token.substringAfter('=') else note += token
        }
        val until = options["until"]?.let {
            try {
                LocalDate.parse(it)
            } catch (e: DateTimeParseException) {
                throw KnownFailuresFormatException("$source:$number: until=$it is not a yyyy-mm-dd date (${e.message})")
            }
        }
        return KnownFailure(number, tokens[0], tokens[1], options["abi"], options["bug"], until, note.joinToString(" "))
    }

    private val KEYS = setOf("abi", "bug", "until")
}
