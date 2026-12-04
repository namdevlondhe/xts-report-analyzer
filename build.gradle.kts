import io.gitlab.arturbosch.detekt.Detekt
import io.gitlab.arturbosch.detekt.getSupportedKotlinVersion
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.detekt)
    application
}

group = "dev.namdev"
version = "0.1.0"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}

val mainClassName = "dev.namdev.xtsreport.cli.MainKt"

application {
    mainClass.set(mainClassName)
    applicationName = "xts-report"
}

dependencies {
    implementation(libs.clikt)
    testImplementation(libs.junit)
    testImplementation(kotlin("test-junit"))
}

tasks.test {
    // SampleReportTest compares docs/sample-report with a fresh render of the samples.
    inputs.files(fileTree("samples"), fileTree("docs/sample-report"))
        .withPropertyName("sampleFiles")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(files("config/detekt/detekt.yml"))
}

tasks.withType<Detekt>().configureEach {
    jvmTarget = "17"
    reports {
        html.required.set(true)
        xml.required.set(false)
    }
}

// detekt 1.23.7 is built against Kotlin 2.0.10; keep its own classpath on that version.
configurations.matching { it.name == "detekt" }.all {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlin") {
            useVersion(getSupportedKotlinVersion())
        }
    }
}

// Regenerates the committed example report in docs/sample-report from the runs in samples/.
tasks.register<JavaExec>("sampleReport") {
    group = "documentation"
    description = "Regenerates docs/sample-report from samples/."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set(mainClassName)
    args(
        "samples/candidate", "samples/candidate-retry",
        "--baseline", "samples/baseline",
        "--known-failures", "samples/known-failures.txt",
        "--today", "2026-12-04",
        "--out", "docs/sample-report",
    )
    // The samples fail the default gate on purpose; the report shows why.
    isIgnoreExitValue = true
}
