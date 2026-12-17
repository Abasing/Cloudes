#!/bin/bash
# Headless round-trip probe: loads the REAL CloudesConfig (the shipped
# config class) with the REAL OneConfig jars on the classpath - no
# Minecraft - and verifies the full save/load/profile lifecycle against
# the actual persistence path. This is the test for everything the flow
# rig cannot cover: the OneConfig-facing config class itself.
#
# Requirements: `gradle build` ran first (build/classes/main) and the
# OneConfig jars in the Gradle cache (the build resolves them).
set -euo pipefail
cd "$(dirname "$0")/.."

JDK8="${JDK8:-/home/z/my-project/tools/jdk8}"
if [ ! -x "$JDK8/bin/javac" ]; then
    JDK8="$(dirname "$(dirname "$(readlink -f "$(which javac)")")")"
fi
echo "JDK: $JDK8 ($("$JDK8/bin/javac" -version 2>&1))"

CLASSES=build/classes/main
if [ ! -f "$CLASSES/net/zaminmc/armorrepair/CloudesConfig.class" ]; then
    echo "build/classes/main is missing - run 'gradle build' first" >&2
    exit 2
fi

find_jar() { # find_jar <glob> -- prints the first matching jar from the caches
    for root in "${GRADLE_USER_HOME:-}" "$HOME/.gradle" /home/z/my-project/gradle-home; do
        [ -z "$root" ] && continue
        hit=$(command find "$root/caches" -name "$1" 2>/dev/null | head -1 || true)
        if [ -n "$hit" ]; then echo "$hit"; return; fi
    done
}
find_minecraft_cache() { # find_minecraft_cache <glob> -- forgeBin lives outside modules-2
    command find "${GRADLE_USER_HOME:-/home/z/my-project/gradle-home}/caches" -name "$1" 2>/dev/null | head -1 || true
}

ONECONFIG=$(find_jar 'oneconfig-1.8.9-forge-0.2.2-alpha*.jar')
if [ -z "$ONECONFIG" ]; then
    echo "oneconfig jar not found in the gradle cache - run 'gradle build' first" >&2
    exit 2
fi
echo "oneconfig: $ONECONFIG"

GSON=$(find_jar 'gson-2.*.jar')
if [ -z "$GSON" ]; then
    echo "gson jar not found in the gradle cache" >&2
    exit 2
fi
echo "gson: $GSON"

# OneConfig's classes carry Minecraft types in signatures; the deobf forge
# jar (MCP names) satisfies the loader without a running game
FORGEBIN=$(find_minecraft_cache "forgeBin*.jar")
LWJGL=$(find_jar 'lwjgl-2.9*.jar')
if [ -z "$FORGEBIN" ] || [ -z "$LWJGL" ]; then
    echo "forgeBin/lwjgl not found in the gradle cache" >&2
    exit 2
fi
echo "forgeBin: $FORGEBIN"
echo "lwjgl: $LWJGL"

OUT=build/headless-oc-classes
rm -rf "$OUT"
mkdir -p "$OUT/stubs"

echo "== compiling the log4j test stub =="
"$JDK8/bin/javac" -encoding UTF-8 -proc:none -d "$OUT/stubs" \
    headless/stubs/org/apache/logging/log4j/LogManager.java \
    headless/stubs/org/apache/logging/log4j/Logger.java \
    headless/stubs/org/apache/logging/log4j/StubLogger.java

echo "== compiling the probe =="
"$JDK8/bin/javac" -encoding UTF-8 -proc:none -cp "$CLASSES:$ONECONFIG:$GSON:$FORGEBIN:$LWJGL" -d "$OUT" headless/OcRoundTripProbe.java

echo "== running the round-trip probe =="
"$JDK8/bin/java" -cp "$CLASSES:$ONECONFIG:$GSON:$FORGEBIN:$LWJGL:$OUT/stubs:$OUT" \
    net.zaminmc.armorrepair.helper.OcRoundTripProbe
