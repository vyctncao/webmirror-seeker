#!/usr/bin/env bash
# Explicit JVM/Kotlin jar inputs only. Never sources toolchain.env or invokes Android SDK/Gradle.
set -euo pipefail
java=${1:?JDK java executable required}
kotlin_lib=${2:?Directory containing Gradle-bundled Kotlin compiler jars required}
output=${3:?Output directory required}
root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
mkdir -p -- "$output"
"$java" -cp "$kotlin_lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-stdlib -no-reflect -classpath "$kotlin_lib/kotlin-stdlib-2.4.21.jar" \
  -d "$output/independent-adaptation-tests.jar" \
  "$root/app/src/main/java/app/webmirror/android/stream/ThermalPolicy.kt" \
  "$root/app/src/main/java/app/webmirror/android/stream/BitrateController.kt" \
  "$root/app/src/main/java/app/webmirror/android/capture/Preset.kt" \
  "$root/app/src/main/java/app/webmirror/android/independent/Viewport.kt" \
  "$root/app/src/main/java/app/webmirror/android/independent/IndependentAdaptation.kt" \
  "$root/app/src/test/pure/IndependentAdaptationChecks.kt" > "$output/independent-adaptation-compile.log" 2>&1
"$java" -cp "$output/independent-adaptation-tests.jar:$kotlin_lib/kotlin-stdlib-2.4.21.jar" \
  IndependentAdaptationChecksKt | tee "$output/independent-adaptation-results.json"
