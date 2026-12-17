# Contributing

Thanks for considering a contribution. Cloudes is a small, safety-first
mod - most of the code exists to guarantee that a repair flow can never
lose or shuffle the player's items. Please read
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) before changing the flow code,
and [docs/ENGINEERING_LOG.md](docs/ENGINEERING_LOG.md) for the reasoning
behind the current design.

## Ground rules

1. **A repair flow may never leave the inventory in a worse state than it
   found it.** Any change to the swap/restore/rollback paths must preserve
   this: verified hovers, empty-slot-only swaps, misfire detection, and
   rollbacks that only undo what actually applied.
2. **Exe-mode actions are REAL input.** The mod reads state and verifies;
   the helper posts input; the vanilla client builds the packets. Do not
   add packet sends to the exe path (the packet fallback is the place for
   direct controller calls).
3. `RepairBrain` stays Minecraft-free - it is the unit-testable core.

## Development setup

See [docs/TOOLCHAIN.md](docs/TOOLCHAIN.md): Java 8 (Temurin), Gradle 2.14.1
(the wrapper works too), a mingw-w64 compiler for the helper exe. The quick
version once the tools are in place:

```bash
export JAVA_HOME=<path-to-jdk8>
export GRADLE_USER_HOME=<path-to-cache>
./gradlew --no-daemon build
```

## Making changes

- Work on `develop`. Commit style follows LuckPerms: short imperative
  sentence-case subject, body explains the WHY (not the what - the diff
  shows the what). Example subject: `Rework the exe flow around verified
  hovers and guarded screens`.
- Every push to `develop` cuts a numbered dev prerelease automatically
  (`.github/workflows/release.yml`) - small, complete pushes keep the
  release notes readable. Add `[skip ci]` to a commit's subject to postpone
  the release to the next push.
- Helper exe protocol changes: update the Rust crate in `native/`
  (`src/*.rs` + the protocol doc in `docs/HELPER_PROTOCOL.md`), extend
  `native/protocol_test.sh` and `tests/supervisor_test.rs`, and ship the
  rebuilt exe into `src/main/resources/assets/armorrepair/native/`. The
  tests run in CI on every pull request.

## Before opening a pull request

```bash
(cd native && cargo test)             # helper unit + crash-isolation tests
bash native/protocol_test.sh          # helper protocol regression
./gradlew --no-daemon build           # the mod jar
bash headless/run.sh                  # headless end-to-end suite
bash headless/run-oc-probe.sh         # headless config round-trip (real OneConfig)
```

CI runs all of these plus a mingw compile check on every pull request
targeting `develop` (and on pushes to `master`). If you changed flow
behavior, describe how you verified it against a real server
(`/cloude test` prints a full narrated verdict).

## Reporting bugs

Include the mod's log (`logs/cloudes-latest.log`, ideally with verbose
logging on via `/cloude debug on` during the repro) and the exact chat
lines you saw. For exe-mode issues also note: window mode
(windowed/fullscreen), GUI scale, and whether the helper was running
(`/cloude status`).
