#!/usr/bin/env bash
# Use desktop Java for JPEG and image transforms. No Android graphics stubs.
set -euo pipefail
cd "$(dirname "$0")/../.."
cache="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
function dependency_jar() {
    local jars=("$cache/$1"/*/"$2.jar")
    if [[ ! -f "${jars[0]}" ]]; then
        echo "Resolve Android test dependencies with ./gradlew testDebugUnitTest first." >&2
        return 1
    fi
    printf %s "${jars[0]}"
}
core=$(dependency_jar com.google.zxing/core/3.5.3 core-3.5.3)
junit=$(dependency_jar junit/junit/4.13.2 junit-4.13.2)
hamcrest=$(dependency_jar org.hamcrest/hamcrest-core/1.3 hamcrest-core-1.3)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
classpath="$core:$junit:$hamcrest:$out"
javac -d "$out" -cp "$classpath" app/src/main/java/app/calmcast/codes/*.java \
    app/src/test/java/app/calmcast/WaveTest.java tests/desktop/WaveImageTest.java
java -Djava.awt.headless=true -cp "$classpath" org.junit.runner.JUnitCore app.calmcast.WaveTest app.calmcast.WaveImageTest
