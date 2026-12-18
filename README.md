# ktoon
[![Maven Central](https://img.shields.io/maven-central/v/com.lukelast.ktoon/ktoon)](https://central.sonatype.com/artifact/com.lukelast.ktoon/ktoon)
[![.github/workflows/gradle.yml](https://github.com/lukelast/ktoon/actions/workflows/gradle.yml/badge.svg)](https://github.com/lukelast/ktoon/actions/workflows/gradle.yml)
[![SPEC v4.4.0](https://img.shields.io/badge/ToonSpec-v4.4.0-fef3c0?labelColor=1b1b1f)](https://github.com/toon-format/spec/blob/v4.4.0/SPEC.md)
[![Kotlin](https://img.shields.io/badge/kotlin-2.4.21-blue.svg?logo=kotlin)](http://kotlinlang.org)
![Kotlin](https://img.shields.io/badge/Java-21+-yellow?logo=java)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)

Kotlin serializer for TOON (Token-Oriented Object Notation).

To learn about the TOON format and why you should use it read the official website:
- https://toonformat.dev/
- TOON specification: https://github.com/toon-format/spec.


## Features

- **TOON 4.4** - Supports tabular arrays, nested field groups, keyed tables, comments, and all three delimiters. Tested against the official fixture suite.
- **Kotlin Multiplatform** - Supports JVM, Android, JavaScript, WebAssembly, and native targets (iOS, macOS, Linux, Windows).
- **Maven Central** - Published to Maven Central for easy dependency management with Gradle and Maven.
- **Fully Featured**
    - Encode Kotlin data classes to TOON
    - Decode TOON to Kotlin data classes
    - Convert JSON to TOON and TOON to JSON
- **Minimal Dependencies** - Only depends on kotlinx.serialization, no additional runtime dependencies.
- **High Performance** - CharArray-based encoding optimized for minimal allocations and fast string operations.
- **Flexible Configuration** - Configurable delimiter, indent size, strict mode, field sorting, and default encoding.

## Add to your project (Maven Central)

Using the Gradle Kotlin DSL:
```kotlin
// build.gradle.kts
dependencies {
    implementation("com.lukelast.ktoon:ktoon:VERSION")
}
```

Using Gradle Version Catalog:
```toml
# gradle/libs.versions.toml
[versions]
ktoon = "VERSION"

[libraries]
ktoon = { module = "com.lukelast.ktoon:ktoon", version.ref = "ktoon" }
```
```kotlin
// build.gradle.kts
dependencies {
    implementation(libs.ktoon)
}
```

For multiplatform projects:
```kotlin
// build.gradle.kts
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("com.lukelast.ktoon:ktoon:VERSION")
        }
    }
}
```

Using Maven:
```xml
<!-- pom.xml -->
<dependency>
    <groupId>com.lukelast.ktoon</groupId>
    <artifactId>ktoon-jvm</artifactId>
    <version>VERSION</version>
</dependency>
```

## Basic usage
```kotlin
import com.lukelast.ktoon.Ktoon
import kotlinx.serialization.Serializable

@Serializable
data class User(val id: Int, val name: String)

fun main() {
    val encoded = Ktoon.Default.encodeToString(User(1, "Alice"))
    println(encoded)
    // id: 1
    // name: Alice

    val decoded: User = Ktoon.Default.decodeFromString(encoded)
}
```

## Spec conformance notes

ktoon targets [TOON 4.4](SPEC.md) and decodes strictly by default.

- `strictMode = false` allows only the [five recoveries in §14.4](SPEC.md#144-non-strict-recoveries).
- `sortFields = true` breaks the spec’s field order rule by sorting declared fields alphabetically by their
  unquoted serial names. Map entries and polymorphic wrappers keep their order.
- `maxNestingDepth` limits encoding and decoding to 128 nested containers by default.
- JSON conversion preserves numeric literals beyond `Long` precision. The decoder treats numbers
  that overflow `Double` as strings. Tiny floating-point values can round to zero.
- A custom serializer must write what its descriptor declares. One that declares a primitive but
  writes an object or a list fails with a `KtoonEncodingException` inside a list or table.

## Dependencies

* This library is built to target Java 21+.
* You need kotlinx serialization which requires a build plugin.
  * https://github.com/Kotlin/kotlinx.serialization

## Demos

| Demo | Run from the project root |
|---|---|
| [JVM](demo/) | `./gradlew :demo:run` |
| [Multiplatform](demo-kmp/) (JVM) | `./gradlew :demo-kmp:jvmRun` |
| [Multiplatform](demo-kmp/) (Node.js) | `./gradlew :demo-kmp:jsNodeDevelopmentRun` |

Both demos print JSON and the following TOON.

```text
name: Tech Corp
employees[5]{id,name,role}:
  1,Alice,admin
  2,Bob,user
  3,Charlie,user
  4,Dana,user
  5,Eve,guest
```

The JVM-only demo also shows a keyed table with nested fields.

## Development
See the [development guide](DEV.md) for how to do development.
