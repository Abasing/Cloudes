# Toolchain - rebuilding the dev environment from zero

This document exists so the development environment can be reconstructed
after ANY reset (new sandbox, new machine, wiped caches). Everything here
was learned the hard way. The short version: Java 8 + Gradle 2.14.1 +
a mingw cross compiler, plus the cache that makes builds fast.

## Quick start (when /home/z/my-project still has `tools/` and `gradle-home/`)

```bash
cd /home/z/my-project/repo
export JAVA_HOME=/home/z/my-project/tools/jdk8u514-b01
export GRADLE_USER_HOME=/home/z/my-project/gradle-home
/home/z/my-project/tools/gradle-2.14.1/bin/gradle -p . --no-daemon build
# jar: build/libs/ArmorRepair-<version>.jar
```

The repo also carries a Gradle wrapper (`./gradlew`) pinned to 2.14.1 - use
it when `tools/gradle-2.14.1` is missing (it downloads Gradle itself).

## From absolute zero

### 1. Java 8 (Temurin)

ForgeGradle 2.1 only works on Java 8. Default `java` on modern systems is
way newer - ALWAYS point `JAVA_HOME` at the JDK 8.

```bash
mkdir -p /home/z/my-project/tools && cd /home/z/my-project/tools
curl -L -o jdk8.tar.gz \
  "https://api.adoptium.net/v3/binary/latest/8/ga/linux/x64/jdk/hotspot/normal/eclipse"
mkdir -p jdk8u514-b01 && tar -xzf jdk8.tar.gz -C jdk8u514-b01 --strip-components=1
jdk8u514-b01/bin/java -version   # must say 1.8.0_xxx
```

### 2. Gradle 2.14.1

```bash
cd /home/z/my-project/tools
curl -L -O https://services.gradle.org/distributions/gradle-2.14.1-bin.zip
unzip -q gradle-2.14.1-bin.zip
```

### 3. mingw cross linker (Windows exe builds)

```bash
cd /home/z/my-project/tools
curl -L -o llvm-mingw.tar.xz \
  "https://github.com/mstorsjo/llvm-mingw/releases/download/20261117/llvm-mingw-20261117-ucrt-ubuntu-22.04-x86_64.tar.xz"
tar -xf llvm-mingw.tar.xz
# llvm-mingw ships no libgcc, but rustc's windows-gnu target passes -lgcc.
# The exe must link the unwinder STATICALLY anyway (native/.cargo/config.toml,
# crt-static): llvm-mingw's dynamic libunwind.dll exists only inside this
# toolchain - no Windows machine has it, and a dynamically linked exe dies
# in the loader before main() ("no answer to HELLO" in every log since the
# helper existed). Satisfy -lgcc with the STATIC libunwind archive:
cp llvm-mingw-*/x86_64-w64-mingw32/lib/libunwind.a llvm-mingw-*/x86_64-w64-mingw32/lib/libgcc.a
cp llvm-mingw-*/x86_64-w64-mingw32/lib/libunwind.a llvm-mingw-*/x86_64-w64-mingw32/lib/libgcc_eh.a
llvm-mingw-20261117-ucrt-ubuntu-22.04-x86_64/bin/x86_64-w64-mingw32-gcc --version
```

(On CI the workflows just `apt-get install gcc-mingw-w64-x86-64` - any
mingw-w64 linker works.)

### 4. Rust (the CloudesHelper crate)

```bash
curl -sSf https://sh.rustup.rs -o /tmp/rustup-init.sh
RUSTUP_HOME=/home/z/tools/rustup CARGO_HOME=/home/z/tools/cargo \
    sh /tmp/rustup-init.sh -y --default-toolchain stable --profile minimal --no-modify-path
export RUSTUP_HOME=/home/z/tools/rustup CARGO_HOME=/home/z/tools/cargo
export PATH=/home/z/tools/cargo/bin:$PATH
rustup target add x86_64-pc-windows-gnu
```

The helper crate lives in `native/` of the repo. On non-Windows it builds
the protocol-test mock automatically (the Win32 layer is cfg-gated).

### 5. Gradle cache (GRADLE_USER_HOME)

Point `GRADLE_USER_HOME` at `/home/z/my-project/gradle-home`.
That cache holds the whole ForgeGradle pipeline (Minecraft client jar,
merged+deobfuscated binaries, MCP stable_22 mappings, generated SRGs) and
makes a full build take ~12 seconds. If the cache is wiped, the first build
re-downloads and re-decompiles everything (~10-20 min) but still succeeds.

### 6. Build + verify

```bash
cd /home/z/my-project/repo
export JAVA_HOME=/home/z/my-project/tools/jdk8u514-b01
export GRADLE_USER_HOME=/home/z/my-project/gradle-home
/home/z/my-project/tools/gradle-2.14.1/bin/gradle -p . --no-daemon build
```

Output: `build/libs/ArmorRepair-<version>.jar` (reobfuscated, production
ready) and the `-sources.jar`.

## Gotchas that cost real time - read before debugging

- **Piping Gradle output hangs the sandbox shell.** ForgeGradle leaves file
  handles open; `gradle ... | tail` never sees EOF and the whole tool call
  times out even though the build finished. Run gradle DETACHED, write to a
  log file, and poll the log - or just read the project-local
  `.gradle/gradle.log` (it always contains the full build log).
- **A stale project-local `.gradle/` directory wedges builds** after cache
  states change (e.g. a different GRADLE_USER_HOME). Symptom: setup tasks
  re-run forever or the build fails inside ForgeGradle. Fix: delete
  `ArmorRepair-Forge-1.8.9/.gradle/` and rebuild.
- **Java 21 is the default everywhere** - a build without JAVA_HOME fails
  with cryptic ForgeGradle 2.x errors deep in the setup tasks. Always set
  it.
- **Reobfuscation**: `gradle build` produces the REOBFUSCATED jar (SRG
  names). To check what actually ships, `unzip` the jar and `javap -p` the
  classes - your method names survive, Minecraft references become
  `func_XXXXX_x`/`field_XXXXX_x`.
- **Decompiled vanilla sources for API questions**: the deobfuscated
  binaries live in
  `gradle-home/caches/minecraft/net/minecraftforge/forge/1.8.9-11.15.1.2318-1.8.9/stable/22/forgeBin-*.jar`.
  `javap -p` answers most API questions straight from the jar; for full
  decompiles fetch CFR (https://www.benf.org/other/cfr/) once into tools/
  (`java -jar cfr.jar File.class`).

## Git / GitHub

- Remote: `https://<TOKEN>@github.com/Abasing/Cloudes.git` (the token
  is embedded in the local remote URL; never print it - redact with
  `sed -E 's#ghp_[A-Za-z0-9]+#ghp_***#g'`).
- **Commit authorship is Abasing `<zaminpro2.0@gmail.com>` - never anyone
  else.** Set per-repo: `git config user.name "Abasing" && git config
  user.email "zaminpro2.0@gmail.com"`.
- **Hard rule: commit, then push IMMEDIATELY.** The development environment
  resets every ~2 hours; anything uncommitted is lost. Commit every
  milestone (and every ~30-45 minutes of work as insurance).
- `develop` is the working branch; every push cuts a dev prerelease via
  `.github/workflows/release.yml` (see the workflow header for the rules).
  `main` is for stable releases.
- After an environment reset the local `.git` may be GONE while the working
  tree survives. Recovery:
  ```bash
  cd ArmorRepair-Forge-1.8.9
  git init -b develop
  git remote add origin https://<TOKEN>@github.com/Abasing/Cloudes.git
  git fetch origin develop
  git reset FETCH_HEAD        # index = remote, working tree untouched
  git status                  # shows what was never pushed
  git checkout -- .           # when the local tree is STALE (older than remote)
  ```
- The `ABASING_TOKEN` Actions secret (used by the release pipeline to
  author its commits and releases as Abasing) can be re-set with
  `python3 /home/z/my-project/scripts/set_abasing_secret.py abasing/armorrepair ABASING_TOKEN`.

## The helper exe (Rust)

```bash
export RUSTUP_HOME=/home/z/tools/rustup CARGO_HOME=/home/z/tools/cargo
export PATH=/home/z/tools/cargo/bin:/home/z/tools/llvm-mingw-*/bin:$PATH

# host mock tests (protocol + supervisor + shared math)
(cd native && bash protocol_test.sh)

# real Windows exe (replace the resource copy after protocol changes)
(cd native && cargo build --release --target x86_64-pc-windows-gnu \
    && cp target/x86_64-pc-windows-gnu/release/CloudesHelper.exe \
          ../src/main/resources/assets/armorrepair/native/)
```

With llvm-mingw the link needs its unwind library (empty libgcc stubs +
`-C link-arg=-lunwind`); with gcc-mingw-w64 (CI) no extra flags are needed.

CI runs the same checks (cargo test + protocol test + windows exe compile)
on every pull request and every develop push.

## The headless test rig

`/home/z/my-project/testrig/` (kept as `/home/z/my-project/download/ArmorRepair-test-rig.zip`)
boots a REAL Forge 1.8.9 dedicated server (`forge-1.8.9-11.15.1.2318-1.8.9-universal.jar`)
and drives the shipped `RepairBrain` classes through a hand-written
protocol-47 client, plus a pure-logic model suite. The per-version test
reports (`/home/z/my-project/download/ArmorRepair-*-test-report.md`)
document each version's verification: 1.1.0 = 47/47, 2.0.0 = 215/215,
2.1.0 = 306/306, 2.2.0 = 358/358, 3.0.0 = 377/377 checks. The rig itself
is outside the repository (it carries the server jar); re-create it from
the zip when needed.
