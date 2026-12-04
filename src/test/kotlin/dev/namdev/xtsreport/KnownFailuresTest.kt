package dev.namdev.xtsreport

import dev.namdev.xtsreport.analysis.KnownFailure
import dev.namdev.xtsreport.analysis.KnownFailuresFormatException
import dev.namdev.xtsreport.analysis.KnownFailuresParser
import dev.namdev.xtsreport.analysis.Snapshot
import dev.namdev.xtsreport.analysis.Triage
import dev.namdev.xtsreport.analysis.TriageState
import dev.namdev.xtsreport.model.ModuleId
import dev.namdev.xtsreport.model.TestId
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KnownFailuresTest {

    private val today = LocalDate.of(2026, 12, 4)

    @Test
    fun `parses globs, options and a free-text note, skipping comments`() {
        val entries = KnownFailuresParser.parse(
            """
            # comment

            CtsMedia*  android.media.cts.Decoder*#testVp9?  bug=MED-1  until=2027-01-31  Firmware fix due
            CtsCar  *  abi=x86  note with bug=words kept
            """.trimIndent(),
        )
        assertEquals(2, entries.size)
        val media = entries[0]
        assertEquals(3, media.line)
        assertEquals("MED-1", media.bug)
        assertEquals(LocalDate.of(2027, 1, 31), media.until)
        assertEquals("Firmware fix due", media.note)
        assertEquals("x86", entries[1].abi)
        assertEquals("note with bug=words kept", entries[1].note)
        assertEquals(null, entries[1].bug)
    }

    @Test
    fun `matches module, test and abi`() {
        val entry = KnownFailure(1, "CtsMedia*", "android.media.cts.Decoder*#testVp9?", abi = "x86_64")
        fun id(module: String, test: String, abi: String = "x86_64") =
            TestId(ModuleId(module, abi), test.substringBefore('#'), test.substringAfter('#'))

        assertTrue(entry.matches(id("CtsMediaDecoderTestCases", "android.media.cts.DecoderTest#testVp9a")))
        assertFalse(entry.matches(id("CtsMediaDecoderTestCases", "android.media.cts.DecoderTest#testVp9ab")))
        assertFalse(entry.matches(id("CtsMediaDecoderTestCases", "android.media.cts.DecoderTest#testVp9a", "x86")))
        assertFalse(entry.matches(id("CtsCar", "android.media.cts.DecoderTest#testVp9a")))
        // Dots and other regex characters in names are literal.
        assertFalse(KnownFailure(1, "Cts.", "*").matches(ModuleId("CtsA", "")))
    }

    @Test
    fun `rejects malformed lines with their line number`() {
        val missing = assertFailsWith<KnownFailuresFormatException> { KnownFailuresParser.parse("\nCtsOnly", "kf.txt") }
        assertEquals("kf.txt:2: expected '<module> <test> [key=value…] [note]'", missing.message)
        val date = assertFailsWith<KnownFailuresFormatException> { KnownFailuresParser.parse("A b until=31-01-2027") }
        assertTrue(date.message.orEmpty().startsWith("known failures:1: until=31-01-2027 is not a yyyy-mm-dd date"))
    }

    @Test
    fun `triage marks known, expired and unknown failures and finds unused entries`() {
        val snapshot = Snapshot.of(
            listOf(
                ResultXml().module("CtsA") {
                    case("a.T") {
                        fail("known")
                        fail("late")
                        fail("other")
                    }
                }.module("CtsCrash", done = false, reason = "crashed").module("CtsLost", done = false).run(),
            ),
        )
        val triage = Triage(
            KnownFailuresParser.parse(
                """
                CtsA a.T#known until=2026-12-04
                CtsA a.T#late until=2026-12-03
                CtsCrash *
                CtsGone *
                """.trimIndent(),
            ),
            today,
        )
        val states = snapshot.failures.associate { it.result.id.method to triage.failure(it).state }
        assertEquals(
            mapOf("known" to TriageState.KNOWN, "late" to TriageState.EXPIRED, "other" to TriageState.UNKNOWN),
            states,
        )
        val modules = snapshot.incompleteModules.associate { it.id.name to triage.module(it).state }
        assertEquals(mapOf("CtsCrash" to TriageState.KNOWN, "CtsLost" to TriageState.UNKNOWN), modules)
        assertEquals(listOf("CtsGone"), triage.unused().map { it.module })
    }
}
