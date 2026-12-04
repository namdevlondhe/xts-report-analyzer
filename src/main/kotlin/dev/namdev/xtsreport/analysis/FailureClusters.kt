package dev.namdev.xtsreport.analysis

import dev.namdev.xtsreport.model.Failure
import dev.namdev.xtsreport.model.ModuleId

/**
 * Groups failures that share a root cause. Two failures match when they throw the same exception, with the same
 * message once numbers, addresses, IDs and quoted values are masked, from the same first frame of test or product
 * code. A property ID or a timeout value in the message no longer splits one cause into dozens of rows.
 */
object FailureSignature {

    private val exceptionPrefix = Regex(
        """^((?:[a-zA-Z_$][\w$]*\.)+[A-Z][\w$]*(?:Error|Exception|Throwable|Failure|Failed\w*))(?::\s*|$)""",
    )
    private val frame = Regex("""^\s*at\s+([\w$.]+)\.([\w$<>]+)\(""")
    private val masks = listOf(
        Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""") to "<uuid>",
        Regex("""0x[0-9a-fA-F]+""") to "<hex>",
        Regex("""@[0-9a-fA-F]{6,}\b""") to "@<hash>",
        Regex(""""[^"]*"""") to "\"…\"",
        Regex("""'[^'\s]*'""") to "'…'",
        Regex("""(/[\w.-]+){2,}""") to "<path>",
        Regex("""\b\d+(\.\d+)?\b""") to "<n>",
        Regex("""\s+""") to " ",
    )

    /** Frames that say nothing about the cause: test runners, assertion helpers, reflection, the platform loop. */
    private val noiseFrames = listOf(
        "org.junit.", "junit.framework.", "org.hamcrest.", "com.google.common.truth.", "com.google.common.base.",
        "androidx.test.", "android.test.", "java.lang.reflect.", "jdk.internal.", "sun.reflect.", "dalvik.system.",
        "java.lang.Thread.", "kotlin.", "android.os.Parcel.", "android.os.BinderProxy.",
        "com.android.compatibility.common.util.", "com.android.tradefed.",
    )

    fun of(failure: Failure?): String {
        val firstLine = failure?.let {
            it.message.lineSequence().firstOrNull(String::isNotBlank)
                ?: it.stackTrace.lineSequence().firstOrNull(String::isNotBlank)
        } ?: return NO_MESSAGE
        val exception = exceptionPrefix.find(firstLine.trim())
        val type = exception?.groupValues?.get(1)?.substringAfterLast('.')
        val message = mask(exception?.let { firstLine.trim().substring(it.range.last + 1) } ?: firstLine)
        val origin = firstUsefulFrame(failure.stackTrace)
        return buildString {
            if (type != null) append(type).append(": ")
            append(message.ifEmpty { "(empty message)" })
            if (origin != null) append(" @ ").append(origin)
        }
    }

    fun mask(text: String): String = masks.fold(text.trim().take(MAX_MESSAGE)) { acc, (regex, mask) ->
        regex.replace(acc, mask)
    }.trim()

    private fun firstUsefulFrame(stack: String): String? = stack.lineSequence()
        .mapNotNull { frame.find(it) }
        .map { "${it.groupValues[1]}.${it.groupValues[2]}" }
        .firstOrNull { name -> noiseFrames.none { name.startsWith(it) } }
        ?.let { name -> name.split('.').takeLast(2).joinToString(".") }

    private const val MAX_MESSAGE = 300
    private const val NO_MESSAGE = "(no failure message)"
}

data class FailureCluster(
    val signature: String,
    val failures: List<MergedTest>,
) {
    val modules: Set<ModuleId> get() = failures.mapTo(sortedSetOf()) { it.result.id.module }
    val example: MergedTest get() = failures.first()
}

object FailureClusters {
    /** Largest clusters first: fixing the top few usually clears most of the red. */
    fun of(failures: List<MergedTest>): List<FailureCluster> = failures
        .groupBy { failureSignature(it) }
        .map { (signature, members) -> FailureCluster(signature, members.sortedBy { it.result.id }) }
        .sortedWith(compareByDescending<FailureCluster> { it.failures.size }.thenBy { it.signature })

    private fun failureSignature(test: MergedTest): String =
        test.result.failure?.let(FailureSignature::of) ?: "${test.status.label} (no failure message)"
}
