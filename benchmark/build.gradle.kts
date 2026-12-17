import java.time.LocalDateTime

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlinx.benchmark)
    alias(libs.plugins.ktfmt)
    alias(libs.plugins.detekt)
}

ktfmt { kotlinLangStyle() }

benchmark { targets { register("main") } }

// Use the plugin's generated classes but run JMH directly so benchmark failures fail Gradle.
fun registerBenchmark(suite: String, configure: JavaExec.() -> Unit) {
    val reports = layout.buildDirectory.dir("reports/benchmarks/$suite")
    tasks.register<JavaExec>("${suite}Benchmark") {
        group = "benchmark"
        dependsOn("mainBenchmarkCompile")
        // The aggregate task also packages the JAR. Keep that work out of timed runs.
        mustRunAfter("mainBenchmarkJar")
        classpath(tasks.named<JavaExec>("mainBenchmark").get().classpath)
        mainClass.set("org.openjdk.jmh.Main")
        args("-foe", "true", "-rf", "json")
        configure()

        // Only publish a report after the entire suite succeeds.
        doFirst { args("-rff", temporaryDir.resolve("main.json")) }
        doLast {
            val timestamp = LocalDateTime.now().toString().replace(':', '.')
            val report = reports.get().file("$timestamp/main.json").asFile
            temporaryDir.resolve("main.json").copyTo(report)
            logger.lifecycle("Saved benchmark report to $report")
        }
    }
}

registerBenchmark("smoke") {
    description = "Check every benchmark without warmup or JVM forks."
    args("-f", "0", "-wi", "0", "-i", "1", "-r", "100ms")
}

fun JavaExec.measureEncoding(include: String) {
    args(include, "-f", "1", "-prof", "gc")
    args("-wi", "5", "-w", "1s", "-i", "5", "-r", "1s")
}

// JMH requires exclusive access when Gradle schedules multiple suites together.
registerBenchmark("dev") {
    description = "Check how a change affects typical encoding workloads."
    mustRunAfter("smokeBenchmark")
    measureEncoding("KtoonBenchmark")
}

// Keep routine dev runs short while retaining cases that expose scaling regressions.
registerBenchmark("stress") {
    description = "Look for slowdowns or excessive allocations on unusually wide or deep inputs."
    mustRunAfter("smokeBenchmark", "devBenchmark")
    measureEncoding("MapBenchmark|NestingBenchmark")
}

registerBenchmark("compare") {
    description = "Compare ktoon against other serialization libraries."
    mustRunAfter("smokeBenchmark", "devBenchmark", "stressBenchmark")
    args("ComparisonBenchmark", "-f", "3")
    args("-wi", "4", "-w", "1s", "-i", "5", "-r", "1s")
}

// Keep the plugin's default benchmark command limited to the dev suite.
tasks
    .named { it == "mainBenchmark" }
    .configureEach {
        enabled = false
        dependsOn("devBenchmark")
    }

dependencies {
    implementation(project(":ktoon"))
    implementation(libs.kotlinx.benchmark.runtime)
    implementation(libs.kotlin.serialization)
    implementation(libs.instancio.core)

    // For performance comparison.
    implementation(libs.jtoon)
    implementation(libs.kotlinToon)
    implementation(libs.jsonIo)
}
