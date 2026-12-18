@file:OptIn(
    org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class,
    org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class,
)

import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kmp)
    alias(libs.plugins.maven.publish)
    alias(libs.plugins.ktfmt)
    alias(libs.plugins.detekt)
}

ktfmt { kotlinLangStyle() }

detekt {
    buildUponDefaultConfig = true
    config.from("detekt.yml")
}

// The JVM compilation covers shared sources and nonWasmMain. Check the Wasm parser separately.
tasks.named("detekt") {
    dependsOn(
        tasks.named("detektMainJvm"),
        tasks.named("detektTestJvm"),
        tasks.named("detektWasmJsMainSourceSet"),
    )
}

group = "com.lukelast.ktoon"

version = providers.gradleProperty("version").orElse("0.0.0-SNAPSHOT").get()

kotlin {
    applyDefaultHierarchyTemplate {
        common {
            group("nonWasm") {
                withCompilations { it.target.platformType != KotlinPlatformType.wasm }
            }
            group("nonJvm") {
                withCompilations { it.target.platformType != KotlinPlatformType.jvm }
            }
        }
    }
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.fromTarget(libs.versions.java.runtime.get())) }
        testRuns["test"].executionTask.configure {
            useJUnitPlatform()
            testLogging {
                events("passed", "skipped", "failed")
                showStandardStreams = true
                showExceptions = true
                showCauses = true
                showStackTraces = true
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
        withSourcesJar()
    }

    js {
        browser { testTask { useKarma { useChromeHeadless() } } }
        binaries.library()
    }

    wasmJs {
        browser()
        nodejs()
        binaries.library()
    }

    android {
        namespace = group.toString()
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
    }

    // native target "tiers" here are taken from
    // https://kotlinlang.org/docs/native-target-support.html
    // tier 1
    macosArm64()
    iosSimulatorArm64()
    iosArm64()

    // tier 2
    linuxX64()
    linuxArm64()

    // tier 3
    iosX64()
    mingwX64()

    sourceSets {
        commonMain.dependencies { api(libs.kotlin.serialization) }
        commonTest.dependencies { implementation(kotlin("test")) }
        jvmTest.dependencies {
            implementation(libs.junit.jupiter)
            runtimeOnly(libs.junit.platform)
            runtimeOnly(libs.slf4j.simple)
            implementation(libs.instancio.junit)
            implementation(kotlin("reflect"))
        }
    }
}

mavenPublishing {
    publishToMavenCentral()
    signAllPublications()

    pom {
        name.set("ktoon")
        description.set("TOON format serialization for Kotlin Multiplatform")
        url.set("https://github.com/lukelast/ktoon")
        inceptionYear.set("2025")

        licenses {
            license {
                name.set("MIT License")
                url.set("https://opensource.org/licenses/MIT")
                distribution.set("repo")
            }
        }

        scm {
            url.set("https://github.com/lukelast/ktoon")
            connection.set("scm:git:https://github.com/lukelast/ktoon.git")
            developerConnection.set("scm:git:ssh://git@github.com/lukelast/ktoon.git")
        }

        developers {
            developer {
                id.set("lukelast")
                name.set("Luke Last")
                url.set("https://github.com/lukelast")
            }
        }
    }
}
