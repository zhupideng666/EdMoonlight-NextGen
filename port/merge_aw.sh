#!/usr/bin/env bash
# Rebuilds src/client/resources/edmoonlight.classtweaker from port/aw/*.txt (one fragment per worker),
# then refreshes build/client-classpath.txt (Loom re-applies the class tweaker to the game jar).
set -e
here="$(cd "$(dirname "$0")/.." && pwd)"
{ echo "classTweaker v1 official"; cat "$here"/port/aw/*.txt | grep -v '^classTweaker' | grep -v '^\s*$' | awk '!seen[$0]++'; } > "$here/src/client/resources/edmoonlight.classtweaker"
cd "$here"; JAVA_HOME="C:/Users/Admin/.gradle/jdks/eclipse_adoptium-25-amd64-windows.2" ./gradlew writeClasspath --no-daemon -q --no-configuration-cache
echo "class tweaker: $(grep -vc '^#' src/client/resources/edmoonlight.classtweaker) lines"
