package dev.namdev.xtsreport

import dev.namdev.xtsreport.analysis.FailureClusters
import dev.namdev.xtsreport.analysis.FailureSignature
import dev.namdev.xtsreport.analysis.Snapshot
import dev.namdev.xtsreport.model.Failure
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class FailureSignatureTest {

    private fun stack(message: String, vararg frames: String) =
        Failure(message, (listOf(message) + frames.map { "\tat $it(File.java:12)" }).joinToString("\n"))

    @Test
    fun `masks the parts of a message that change between runs`() {
        assertEquals(
            "Timed out after <n> ms waiting for property <hex> (area <hex>) " +
                "id <uuid> at <path> in \"…\" '…' obj@<hash>",
            FailureSignature.mask(
                "Timed out after 1500 ms waiting for property 0x11400400 (area 0x31) id " +
                    "123e4567-e89b-12d3-a456-426614174000 at /data/local/tmp/x.apk in \"Car 1\" 'abc' obj@a1b2c3d4",
            ),
        )
        assertEquals("PSNR <n> dB", FailureSignature.mask("PSNR 21.4   dB"))
    }

    @Test
    fun `names the exception and the first frame outside the test harness`() {
        val failure = stack(
            "java.lang.SecurityException: needs android.permission.X",
            "android.os.Parcel.createExceptionOrNull",
            "android.media.AudioManager.setRoute",
            "android.media.cts.AudioTest.testRoute",
        )
        assertEquals(
            "SecurityException: needs android.permission.X @ AudioManager.setRoute",
            FailureSignature.of(failure),
        )
        val assertion = stack(
            "java.lang.AssertionError: expected:<1> but was:<2>",
            "org.junit.Assert.fail", "org.junit.Assert.assertEquals", "a.b.FooTest.testX",
            "java.lang.reflect.Method.invoke",
        )
        assertEquals("AssertionError: expected:<<n>> but was:<<n>> @ FooTest.testX", FailureSignature.of(assertion))
    }

    @Test
    fun `falls back to the stack, then to a placeholder`() {
        assertEquals(
            "IllegalStateException: (empty message)",
            FailureSignature.of(Failure("", "java.lang.IllegalStateException")),
        )
        assertEquals("(no failure message)", FailureSignature.of(Failure("", "")))
        assertEquals("(no failure message)", FailureSignature.of(null))
        assertEquals("Process crashed. @ T.t", FailureSignature.of(stack("Process crashed.", "a.T.t")))
    }

    @Test
    fun `same cause in different tests forms one cluster, largest cluster first`() {
        val run = ResultXml().module("CtsCar") {
            case("car.PropTest") {
                val stack = "java.lang.AssertionError: x\n\tat car.Collector.await(C.java:1)"
                fail("t1", "java.lang.AssertionError: timeout for 0x1140", stack)
                fail("t2", "java.lang.AssertionError: timeout for 0x2240", stack.replace(":1)", ":9)"))
            }
        }.module("CtsOther") {
            case("o.T") { fail("t3", "java.lang.AssertionError: timeout for 0x1", "x\n\tat o.T.t3(T.java:3)") }
        }.run()
        val clusters = FailureClusters.of(Snapshot.of(listOf(run)).failures)

        assertEquals(listOf(2, 1), clusters.map { it.failures.size })
        assertEquals("AssertionError: timeout for <hex> @ Collector.await", clusters[0].signature)
        assertNotEquals(clusters[0].signature, clusters[1].signature)
        assertEquals(setOf("CtsCar"), clusters[0].modules.map { it.name }.toSet())
    }
}
