plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlinx.benchmark) apply false
    alias(libs.plugins.android.kmp) apply false
    alias(libs.plugins.ktfmt)
}

// A minimum instead of a toolchain, so the build runs on whichever newer JDK is installed.
val minBuildJdk = JavaVersion.toVersion(libs.versions.java.build.get())

require(JavaVersion.current() >= minBuildJdk) {
    "ktoon needs JDK $minBuildJdk or newer to build, but Gradle is running on ${JavaVersion.current()}."
}

repositories { mavenCentral() }

ktfmt { kotlinLangStyle() }

subprojects {
    repositories {
        mavenCentral()
        google()
        maven { url = uri("https://jitpack.io") }
    }
}
