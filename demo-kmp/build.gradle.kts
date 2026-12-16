@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi::class)

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktfmt)
    alias(libs.plugins.detekt)
}

ktfmt { kotlinLangStyle() }

// All demo code is in commonMain, which detektMainJvm checks with type resolution.
tasks.named("detekt") { dependsOn(tasks.named("detektMainJvm")) }

kotlin {
    jvm { mainRun { mainClass.set("com.lukelast.ktoon.demo.MainKt") } }

    js {
        nodejs { binaries.executable() }
        browser()
    }

    sourceSets { commonMain.dependencies { implementation(project(":ktoon")) } }
}
