# Cloudes (Forge 1.8.9)

[![develop build & tests](https://github.com/Abasing/Cloudes/actions/workflows/release.yml/badge.svg?branch=develop)](https://github.com/Abasing/Cloudes/actions/workflows/release.yml?query=branch%3Adevelop)
[![PR validation build & tests](https://github.com/Abasing/Cloudes/actions/workflows/build.yml)](https://github.com/Abasing/Cloudes/actions/workflows/build.yml)
[![latest dev release](https://img.shields.io/github/v/release/Abasing/Cloudes?include_prereleases&sort=semver&label=latest%20release)](https://github.com/Abasing/Cloudes/releases)
[![license MIT](https://img.shields.io/github/license/Abasing/Cloudes)](LICENSE.txt)

**Cloudes** is a client-side Minecraft **1.8.9** mod by **Abasing**: armor repair, an aim assist, a bow helper, text macros, hotbar tool selection and small input quality-of-life guards - all in one mod.

Its defining rule: **the mod never fakes your input.** Every game-visible action - a key press, a cursor move, a mouse click, a hotbar selection - is performed by a small helper executable the mod owns, as real input at the OS level. The vanilla client then sees exactly what it would see if you did it yourself and builds and sends every packet itself. The helper is unpacked from the jar, started with the game and killed with the game; inside, isolated modules behind a supervisor mean one module crashing restarts that module and never touches the others.

**Player documentation lives in the [Wiki](https://github.com/Abasing/Cloudes/wiki)** - installation, every module explained, the full /cloude command reference, profiles and troubleshooting. This README stays short.

## Features

- **Settings screen with profiles** - press **F9** in game: every module and every setting in one place, powered by the embedded [OneConfig](https://polyfrost.org/oneconfig) framework. The whole configuration lives in profiles (create, switch, clone, rename, export, import) managed with `/cloude profile`, and the old config files are migrated automatically. OneConfig is built into the jar - no download, no separate install, no other menu to touch. [Wiki](https://github.com/Abasing/Cloudes/wiki/Profiles)
- **Armor repair** - three modes (manual / semi / full) that move your most damaged piece into a repair slot, repair it and wear it back, with verified swaps, empty-slot-only staging, a recovery sweep that re-equips anything a failed wear-back strands, and the empty bottles potion drinking leaves behind dropped when you are calm. [Wiki](https://github.com/Abasing/Cloudes/wiki/Modules-and-Settings)
- **Aim assist** - closest-target correction inside your FOV, through the helper exe as a real mouse move (the game's own sensitivity math, exact), with a pause key and an ignore list. [Wiki](https://github.com/Abasing/Cloudes/wiki/Modules-and-Settings)
- **Bow helper** - record one manual bow draw and replay its duration as real right-button presses while you hold the activation key. [Wiki](https://github.com/Abasing/Cloudes/wiki/Modules-and-Settings)
- **AutoTools** - hotbar-only tool selection: the mod decides (sword for players, the pickaxe that can harvest the block, shears, axe, shovel) and the helper presses the real digit key. Off by default. [Wiki](https://github.com/Abasing/Cloudes/wiki/Modules-and-Settings)
- **Text macros** - chords of 1-5 keys that send a message (or prefill the chat field), 5zig-style, with placeholders and a list/edit GUI. [Wiki](https://github.com/Abasing/Cloudes/wiki/Macros)
- **Input QoL** - chat and chests on a double-tap, the cinematic camera never turns on. [Wiki](https://github.com/Abasing/Cloudes/wiki/Modules-and-Settings)

Everything is controlled by one command: **/cloude** (**/cloudes** works too) - the complete reference is in the [Wiki](https://github.com/Abasing/Cloudes/wiki/Commands).

## Installation

1. Install Forge 1.8.9 (11.15.1.2318).
2. Drop `Cloudes-<version>.jar` into `mods/`.
3. Play - the settings framework is built into the jar (no download, no separate install) and your previous settings (if any) are migrated into profiles automatically.

Details, first-launch checks and file locations: [Wiki - Getting Started](https://github.com/Abasing/Cloudes/wiki/Getting-Started). Windows gives every feature the helper exe; on other systems the mod runs with its packet-mode and direct-rotation fallbacks.

## Downloads

- **Dev prereleases** - every push to `develop` cuts a numbered build (`armorrepair-1.8.9-N`) automatically after its tests pass: [releases](https://github.com/Abasing/Cloudes/releases). The highest N is the newest code.
- **Stable** - the author merges `develop` into `master`; stable releases carry no number suffix.

## Building from source

Java 8 (ForgeGradle 2.1 needs it), Gradle 2.14.1 (the wrapper works) and, for the helper exe, any mingw-w64 toolchain plus a Rust toolchain with the `x86_64-pc-windows-gnu` target. The exact setup - including the gradle-cache gotchas - is documented in [docs/TOOLCHAIN.md](docs/TOOLCHAIN.md).

```bash
./gradlew --no-daemon build          # build/libs/Cloudes-<version>.jar
(cd native && cargo test)            # helper: shared math + crash-isolation contract
bash native/protocol_test.sh         # helper: full wire-protocol regression
bash headless/run.sh                 # headless END-TO-END test (773 checks)
bash headless/run-oc-probe.sh        # headless config round-trip (real OneConfig, 23 checks)
```

## Development status

Active. Development happens on `develop` (pushes cut dev prereleases); `master` holds what the author has merged as stable. The testing story is tiered and headless: fast helper unit tests per change, the protocol regression, the real-flow headless suite (773 checks, including the profile storage and the config migration) and the config round-trip probe (the real config class against the real OneConfig engine) at checkpoints and in CI - no graphical environment needed for any of it.

## Contributing

Read [CONTRIBUTING.md](CONTRIBUTING.md) and the [architecture docs](docs/ARCHITECTURE.md) before changing the flow code - the mod's core guarantee is that a repair flow can never leave your inventory in a worse state than it found it. Issues and pull requests go to `develop`; keep the safety rules of the flow engine intact.

## License

[MIT](LICENSE.txt) - Copyright (c) 2026 Abasing.

The settings UI and configuration engine are powered by [OneConfig](https://github.com/Polyfrost/OneConfig) by Polyfrost, shipped unmodified inside the Cloudes jar (the exact artifact is recorded in the jar itself) under its [LGPL-3.0 license and Additional Terms](LICENSE-OneConfig.txt) - the full license text rides along in the jar, and the original artifact is available from Polyfrost's maven repository.
