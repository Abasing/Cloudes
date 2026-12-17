#!/bin/bash
# Boot smoke test: runs the REAL boot tweaker (net.zaminmc.ocboot, the
# class that unpacks the built-in OneConfig at launch) OUTSIDE any launch
# environment. Launch.classLoader and the blackboard are null here - the
# test proves the never-crash contract (nothing escapes the constructor,
# every ITweaker call is a safe no-op) and that the embedded OneConfig jar
# is unpacked and checksum-verified from the actual jar resources.
#
# Requirements: `gradle build` ran first (build/libs/Cloudes-*.jar) and a
# JDK 8. launchwrapper/forge/jopt come from the Gradle cache.
#
# Exit 0 = the contract holds.
set -euo pipefail
cd "$(dirname "$0")/.."
REPO="$(pwd)"

JDK8="${JDK8:-/home/z/my-project/tools/jdk8}"
if [ ! -x "$JDK8/bin/javac" ]; then
    JDK8="$(dirname "$(dirname "$(readlink -f "$(which javac)")")")"
fi
echo "JDK: $JDK8 ($("$JDK8/bin/javac" -version 2>&1))"

JAR=$(ls build/libs/Cloudes-*.jar 2>/dev/null | grep -v sources | head -1)
if [ -z "$JAR" ]; then
    echo "build/libs/Cloudes-*.jar missing - run 'gradle build' first" >&2
    exit 2
fi
echo "jar: $JAR"

find_jar() { # find_jar <glob>
    # the CI container runs the gradle wrapper as root (/root/.gradle) while
    # the job's HOME is /github/home - search every plausible gradle home
    for root in "${GRADLE_USER_HOME:-}" "$HOME/.gradle" /root/.gradle \
                /github/home/.gradle ../gradle-home /home/z/my-project/gradle-home; do
        [ -z "$root" ] && continue
        hit=$(command find "$root/caches" -name "$1" ! -name '*sources*' 2>/dev/null | head -1 || true)
        if [ -n "$hit" ]; then echo "$hit"; return; fi
    done
}

LW=$(find_jar 'launchwrapper-*.jar')
FORGE=$(find_jar 'forge-1.8.9-*.jar')
JOPT=$(find_jar 'jopt-simple-*.jar')
LOG4J=$(find_jar 'log4j-api-*.jar')
if [ -z "$LW" ] || [ -z "$FORGE" ] || [ -z "$JOPT" ] || [ -z "$LOG4J" ]; then
    echo "launchwrapper/forge/jopt/log4j not found in the gradle cache" >&2
    exit 2
fi
echo "launchwrapper: $LW"
echo "forge: $FORGE"
echo "jopt: $JOPT"
echo "log4j: $LOG4J"

OUT=build/headless-boot-smoke
rm -rf "$OUT"
mkdir -p "$OUT/stubs"

echo "== compiling the log4j test stub =="
"$JDK8/bin/javac" -encoding UTF-8 -proc:none -d "$OUT/stubs" \
    headless/stubs/org/apache/logging/log4j/LogManager.java \
    headless/stubs/org/apache/logging/log4j/Logger.java \
    headless/stubs/org/apache/logging/log4j/StubLogger.java

echo "== compiling the boot smoke test =="
"$JDK8/bin/javac" -encoding UTF-8 -proc:none \
    -cp "$JAR:$LW:$FORGE:$JOPT:$LOG4J:$OUT/stubs" -d "$OUT" headless/BootSmokeTest.java

echo "== running the boot smoke test =="
# run inside build/ so the unpacked seed lands there (cleaned up below);
# every classpath entry is absolute. The launchwrapper jar is passed to the
# test itself - the negative-cache reproduction needs a REAL LaunchClassLoader.
cd build
"$JDK8/bin/java" -cp "$REPO/build/libs/$(basename "$JAR"):$LW:$FORGE:$JOPT:$LOG4J:$REPO/$OUT/stubs:$REPO/$OUT" \
    BootSmokeTest "$LW"
# the smoke test unpacks a seed next to itself - clean it up
rm -rf config armorrepair
