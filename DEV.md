# Development Guide

Use the Gradle wrapper (`./gradlew`). It tells you if your JDK is too old to build the project.
Java versions are set in [libs.versions.toml](gradle/libs.versions.toml) and, for CI, [.java-version](.java-version).

## Project Structure

This is a Kotlin Multiplatform project.

```
ktoon/src/
  commonMain/kotlin/    # Main library code (platform-agnostic)
  commonTest/kotlin/    # Cross-platform tests
  jvmTest/kotlin/       # JVM-only tests that use json test files
```

## Building

- `./gradlew :ktoon:build` — build all targets
- `./gradlew :ktoon:compileKotlinJvm` — compile JVM target
- `./gradlew :ktoon:compileKotlinJs` — compile JS target
- `./gradlew kotlinUpgradeYarnLock` — update kotlin-js-store/yarn.lock
- `./gradlew ktfmtFormat` — format all Kotlin sources
- `./gradlew detekt` — static analysis

## Testing

- `./gradlew clean check`
- `./gradlew :ktoon:allTests` — run tests on all targets
- `./gradlew :ktoon:jvmTest` — run JVM tests
- `./gradlew :ktoon:jsBrowserTest` — run JS browser tests

## Benchmarks

- `./gradlew :benchmark:smokeBenchmark` — run every case briefly in CI. Ignore its timings.
- `./gradlew :benchmark:devBenchmark` — check how a change affects typical encoding workloads.
- `./gradlew :benchmark:stressBenchmark` — look for slowdowns or excessive allocations on unusually wide or deep inputs.
- `./gradlew :benchmark:compareBenchmark` — compare encoders on the same data, with three JVM forks per library.

Check the JMH error margin before drawing conclusions from small timing changes.
Dev and stress also report bytes allocated per operation under `gc.alloc.rate.norm`.
Find JSON reports under `benchmark/build/reports/benchmarks/`.

### Encoding performance

In the December 17, 2026 run on OpenJDK 25.0.3, the ktoon development build averaged
23.6 µs per encode. The other TOON encoders averaged 29.3 µs for json-io 4.119.0,
110 µs for JToon 3.0.2 and 414 µs for Kotlin-TOON 1.0.1.

The [benchmark](benchmark/src/main/kotlin/com/lukelast/ktoon/ComparisonBenchmark.kt)
uses a nested object with 200 rows and two 200-item lists. It checks that each result
decodes to the original data before timing. Kotlin-TOON gets a prebuilt map.
Run `./gradlew :benchmark:compareBenchmark` to compare on your machine.

### Running individual benchmarks

Build the standalone JAR once, then run the example you need.

```sh
./gradlew :benchmark:mainBenchmarkJar --no-configuration-cache

# Profile quoted string encoding with Java Flight Recorder.
java -jar benchmark/build/benchmarks/main/jars/benchmark-main-jmh-JMH.jar encodeQuotedStrings -f 1 -prof "jfr:dir=benchmark/build/jfr"

# Measure the quoting decision in isolation.
java -jar benchmark/build/benchmarks/main/jars/benchmark-main-jmh-JMH.jar StringQuotingBenchmark -f 1 -wi 3 -w 1s -i 5 -r 1s
```

## Demo apps

- `./gradlew :demo:run` — JVM-only demo
- `./gradlew :demo-kmp:jvmRun` — KMP demo (JVM)
- `./gradlew :demo-kmp:jsNodeDevelopmentRun` — KMP demo (Node.js)

## Publishing

- `./gradlew :ktoon:publishToMavenLocal` — publish to local Maven repository

## GitHub Pages

Open [docs/index.html](docs/index.html) locally to preview the site. It has no build step.
In **Settings → Pages**, select **Deploy from a branch**, then **main** and **/docs**.
After a release reaches Maven Central, update the version badge and Gradle snippet in `docs/index.html`.
