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

The [JVM benchmark page](https://lukelast.github.io/ktoon/benchmarks.html) includes the
measured build, setup and results. To refresh it, run `./gradlew :benchmark:compareBenchmark`
from a clean revision. Copy the completed JMH report to `docs/benchmark-results.json` and
update the timings, bar values, versions and run details in `docs/benchmarks.html`.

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
