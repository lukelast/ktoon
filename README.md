# <img src="docs/mark.svg" alt="" width="32" height="32" align="absmiddle"> ktoon

[![Maven Central](https://img.shields.io/maven-central/v/com.lukelast.ktoon/ktoon)](https://central.sonatype.com/artifact/com.lukelast.ktoon/ktoon/versions)
[![Build](https://img.shields.io/github/actions/workflow/status/lukelast/ktoon/gradle.yml?branch=main&label=Build)](https://github.com/lukelast/ktoon/actions/workflows/gradle.yml)
[![Built with Kotlin 2.4.21](https://img.shields.io/badge/Built_with_Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)](gradle/libs.versions.toml)
![Java 21+ recommended](https://img.shields.io/badge/Java-21%2B_recommended-3572A5?logo=openjdk&logoColor=white)
[![TOON spec 4.4.0](https://img.shields.io/badge/TOON_spec-4.4.0-6533df)](https://github.com/toon-format/spec/blob/v4.4.0/SPEC.md)
[![MIT license](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

**[TOON](https://toonformat.dev/) for Kotlin Multiplatform.**

Send structured data to LLMs using fewer tokens than JSON. When records share the same fields,
TOON writes the field names once for the whole table. ktoon uses `kotlinx.serialization` to
encode your existing `@Serializable` classes directly into TOON.

[**See Kotlin, JSON and TOON side by side**](https://lukelast.github.io/ktoon/)

## Quick start

Enable the [Kotlin serialization plugin](https://github.com/Kotlin/kotlinx.serialization#setup)
and add ktoon from Maven Central to your `build.gradle.kts`. For JVM projects, we recommend Java 21 or newer.

```kotlin
dependencies {
    implementation("com.lukelast.ktoon:ktoon:6.0.0")
}
```

[Other installation options](#other-installation-options) include Kotlin Multiplatform, Gradle version catalogs and Maven.

### Encode and decode a list

```kotlin
import com.lukelast.ktoon.Ktoon
import kotlinx.serialization.Serializable

@Serializable
data class User(val id: Int, val name: String, val role: String)

fun main() {
    val users = listOf(
        User(1, "Ada", "admin"),
        User(2, "Lin", "editor"),
        User(3, "Kai", "viewer"),
        User(4, "Mia", "editor")
    )

    val toon = Ktoon.Default.encodeToString(users)
    println(toon)

    val decoded: List<User> = Ktoon.Default.decodeFromString(toon)
    check(decoded == users)
}
```

TOON (Token-Oriented Object Notation) writes the field names once for the whole table.
Each row contains just the values.

```text
[4]{id,name,role}:
  1,Ada,admin
  2,Lin,editor
  3,Kai,viewer
  4,Mia,editor
```

### Convert JSON without a data class

`encodeJsonToToon` accepts a JSON string or a `JsonElement`. `decodeToonToJson` returns a `JsonElement`.

```kotlin
val json = """{"id":1,"name":"Ada","role":"admin"}"""
val toon = Ktoon.Default.encodeJsonToToon(json)
val user = Ktoon.Default.decodeToonToJson(toon)
```

## Why ktoon?

- **Kotlin Multiplatform.** Share code across JVM, Android, JavaScript, WebAssembly, iOS, macOS, Linux and Windows.
- **Minimal dependencies.** Beyond the Kotlin standard library, ktoon depends only on `kotlinx.serialization`.
- **Fast encoding.** See how the development build handles nested objects, lists and tables in the [JVM benchmark](DEV.md#encoding-performance).
- **Configurable output.** Choose commas, tabs or pipes, adjust indentation and control whether to include default values.

## Other installation options

<details>
<summary>Kotlin Multiplatform</summary>

Add ktoon to the shared source set in `build.gradle.kts`.

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("com.lukelast.ktoon:ktoon:6.0.0")
        }
    }
}
```

</details>

<details>
<summary>Gradle version catalog</summary>

In `gradle/libs.versions.toml`, add the version and library alias.

```toml
[versions]
ktoon = "6.0.0"

[libraries]
ktoon = { module = "com.lukelast.ktoon:ktoon", version.ref = "ktoon" }
```

Use the alias in `build.gradle.kts`.

```kotlin
dependencies {
    implementation(libs.ktoon)
}
```

</details>

<details>
<summary>Maven (JVM)</summary>

Add the JVM artifact to the dependencies in `pom.xml`.

```xml
<dependency>
    <groupId>com.lukelast.ktoon</groupId>
    <artifactId>ktoon-jvm</artifactId>
    <version>6.0.0</version>
</dependency>
```

</details>

## Spec conformance notes

The `main` branch targets [TOON 4.4](SPEC.md). The [6.0.0 release](https://github.com/lukelast/ktoon/releases/tag/6.0.0)
targets TOON 4.1.1. The [test suite](ktoon/src/jvmTest/kotlin/com/lukelast/ktoon/fixtures/)
checks encoding and decoding against the official fixtures, including tabular arrays,
nested field groups, keyed tables and comments.

- Decoding is strict by default. `strictMode = false` allows only the [five recoveries in §14.4](SPEC.md#144-non-strict-recoveries).
- `sortFields = true` breaks the spec’s field order rule by sorting declared fields alphabetically by their
  unquoted serial names. Map entries and polymorphic wrappers keep their order.
- `maxNestingDepth` limits encoding and decoding to 128 nested containers by default.
- JSON conversion preserves numeric literals beyond `Long` precision. The decoder treats numbers
  that overflow `Double` as strings. Tiny floating-point values can round to zero.
- A custom serializer must write what its descriptor declares. One that declares a primitive but
  writes an object or a list fails with a `KtoonEncodingException` inside a list or table.

## Demos

Both demos print the same company data as JSON and TOON. The JVM demo also shows a keyed table with nested fields.

| Demo | Run from the project root |
|---|---|
| [JVM](demo/) | `./gradlew :demo:run` |
| [Multiplatform](demo-kmp/) (JVM) | `./gradlew :demo-kmp:jvmRun` |
| [Multiplatform](demo-kmp/) (Node.js) | `./gradlew :demo-kmp:jsNodeDevelopmentRun` |

See the [development guide](DEV.md) for build, test and benchmark commands.
