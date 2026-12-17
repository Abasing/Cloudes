# AGENTS.md

Instructions for anyone (human or agent) developing the Cloudes mod.

**Last updated:** 2026-12-17 (UTC) - macro + AutoTools release, wiki, README
**Last reviewed:** 2026-12-17 (UTC)

Maintenance rule: read this file at the start of every session and check it
against the current state of the repository. Before finishing a session,
update it with durable discoveries (architecture changes, new modules,
testing instructions, changed workflows) and correct anything outdated. The
`Last updated` date changes only when the content changes; `Last reviewed`
changes every time the file is reviewed, even with no edits. Both dates are
UTC. Keep the file factual and short - a reference, not a diary.

## Project identity

- Repository: `Abasing/Cloudes` (https://github.com/Abasing/Cloudes)
- Canonical mod name: **Cloudes** - use it consistently in the jar name, the
  mods list, chat prefixes, documentation and badges.
- Project author: **Abasing** (`zaminmc.armorrepair` packages, config and
  commands keep the historical `armorrepair` names for compatibility).
- Git author for every commit: `Abasing <zaminpro2.0@gmail.com>`.
- License: MIT (the 5zig-derived macro module is a reimplementation from
  behavior study, not copied GPL code; see "Macro system" below).
- Target: Minecraft Forge **1.8.9**, client-side only, Java 8.

## Branch model

- `develop` - the working branch. All development happens here; every push
  cuts a dev prerelease through `.github/workflows/release.yml` (which
  appends its own `[skip ci]` version-bump commit - ALWAYS fetch and rebase
  before pushing, a plain push collides with it).
- `master` - the stable branch (created 2026-12-17 at the 4.7.0-56 release
  state). Only Abasing merges `develop` into `master`; never push development
  work to `master`, never merge it yourself, and never configure automation
  that merges into it. Force pushes and branch deletion are blocked by GitHub
  branch protection on both branches (configured via the API).
- Never force-push. Commit author identity is always Abasing.

## Wiki and README

- Player usage documentation lives in `docs/wiki/*.md` in THIS repository
  (Home, Installation, Updating, Configuration, Modules, Armor-Repair,
  Aim-Helper, Bow-Helper, AutoTools, Text-Macros, Input-QoL, Commands,
  Troubleshooting) and is published to the GitHub Wiki by
  `.github/workflows/wiki-sync.yml` (workflow_dispatch + docs/wiki pushes).
- ONE-TIME manual step: the wiki git repo materializes only when the first
  page is created in the web UI (no API exists). Until then wiki-sync warns
  and exits green. After that first save the sync is automatic.
- README.md stays a short project overview with real badges (release.yml on
  develop, build.yml for PRs/master, latest release, license) and links to
  the Wiki for all usage documentation.

## Commit and push policy

Every completed, verified unit of work is committed and pushed to
`origin/develop` immediately - the development environment resets and
unpushed work is lost. Stage only the files belonging to the change, verify
`git status`/`git diff`, commit, push, and confirm the remote contains the
commit. Commit subjects are short, specific and developer-written (see the
LuckPerms history for tone); no AI attribution, no unrelated changes bundled
into one commit.

## Toolchain

`docs/TOOLCHAIN.md` documents the full rebuild-from-zero procedure. Summary:

- Java 8 (Temurin) + Gradle 2.14.1 (`/home/z/my-project/tools/...`), with
  `JAVA_HOME` and `GRADLE_USER_HOME` set - Java 21 breaks ForgeGradle 2.1.
- Run gradle detached with output to a log file; piping its output hangs the
  shell. `GRADLE_USER_HOME=/home/z/my-project/gradle-home` holds the whole
  ForgeGradle cache (~12 s builds when warm).
- Rust (stable + `x86_64-pc-windows-gnu` target) for the helper exe; llvm-mingw
  supplies the cross linker (empty libgcc stub archives + `-C link-arg=-lunwind`,
  see TOOLCHAIN.md).
- Decompiled vanilla sources live in the forgeBin jar inside the gradle cache
  (`tools/cfr.jar` decompiles single classes) - verify 1.8.9 APIs against them,
  never from memory.

## Architecture

Client mod + external helper exe, split by responsibility:

- The **mod** (`src/main/java/net/zaminmc/armorrepair/`) detects game state,
  decides, and communicates. It never synthesizes OS input and never selects
  hotbar slots or moves the cursor itself.
- The **helper exe** (`native/`, Rust crate `CloudesHelper` 5.x, protocol
  documented in `docs/HELPER_PROTOCOL.md`) performs the real operations:
  window messages for keys, `SendInput` for cursor moves and mouse buttons.
  Unpacked from the jar to `config/armorrepair/` and owned by the mod.
- The exe hosts isolated modules behind a supervisor (`native/src/supervisor.rs`):
  the Armor-Repair Helper Module, the AimAssist Module and the AutoTools
  Module. A module crash is answered `ERR MODULE <name>` and that module
  restarts; the other modules are untouched. New input-performing features
  become new protocol commands in their own module - never a second,
  mod-side implementation.
- **Exception:** the macro send. The repair flow's chat-Enter mirror
  (`RepairMacro` + `MacroSend`) is mod-side by design: the exe taps the
  repair macro key, the vanilla client ticks the keybind, and the mod sends
  the configured command exactly like a chat Enter. This is the established
  macro architecture; do not move it into the exe.
- Features are modules in the `init()` of `ArmorRepair`: a handler
  (Forge event bus / client tick), a client command, a config section and
  lang entries. Current modules: Armor Repair (with manual/semi/full flows),
  Aim Helper, Bow Helper, Text Macros, AutoTools, input QoL.

## Macro system (5zig-derived)

`net.zaminmc.armorrepair.macro` is a complete reimplementation of The 5zig
Mod's text-macro functionality (chord of 1-5 keys, message, autoSend vs
prefill, per-macro pressed latch, list/edit GUIs, `config/armorrepair/macros.json`
persistence). The 5zig project is GPL-3; this codebase is MIT, so behavior
was ported by study - no GPL source text was copied. Keep it that way.

The repair macro key (default TAB) is NOT part of the text-macro system: it
is the repair flow's own verified key-press path (see the architecture
exception above) and must stay a real `KeyBinding` with the `MacroSend`
verification contract.

## AutoTools

`net.zaminmc.armorrepair.autotools` decides which hotbar slot fits the
player's current activity (sword for attacking players with axe fallback,
pickaxe for mining, shears for wool, axe for wood) and asks the helper exe
to select the slot (`HOTBAR <1-9>`, a real digit-key press). Hotbar only:
the mod never moves inventory items, and the exe performs the selection.
The toolless-block durability behavior (grass/flowers without a shovel:
keep the current tool instead of switching to empty hand) has its own
config option and is not mixed into the rest of the selection logic.

## Testing (tiered)

Run the relevant tier for the change; all are headless.

1. **Fast, per-change:** `cargo test` in `native/` (shared math + supervisor
   isolation contract) - seconds.
2. **Protocol, per helper change:** `bash native/protocol_test.sh` (drives the
   Rust mock; ~91 assertions over every protocol command incl. MLOOK and
   crash isolation).
3. **Full, before milestones:** `gradle build` (Java 8), then
   `bash headless/run.sh` - drives the REAL shipped flow engine through the
   SimGame simulator (hundreds of checks). The staleness guard fails when
   sources are newer than `build/classes/main`, so build first.
4. CI runs tiers 2-4 on every pull request and every `develop` push (and
   cuts a prerelease on develop pushes) - `.github/workflows/build.yml` and
   `release.yml`.

New logic goes into pure, Minecraft-free classes where possible so the
headless rig can test it (see `MacroStore`, `MacroEngine`, `ToolSelector`).
Report only tests that were actually run, with their real results.

## Documentation

- Player-facing usage documentation lives in the **GitHub Wiki** (Home,
  Installation, Configuration, Modules, Commands, Troubleshooting) - not in
  README.md. The README stays short: what the mod is, features overview,
  install/build, development status, contribution, Wiki links.
- Write documentation as the mod developer writing for players: natural,
  concise, no marketing language, no AI mentions, no feature claims that are
  not actually implemented. `CHANGELOG.md` follows Keep a Changelog.
- Repository health badges in the README must point at real workflows
  (`build.yml` for pull requests, `release.yml` for develop pushes and
  prereleases) or real resources (releases, license).

## Known constraints

- The modid (`armorrepair`), package names, `/armorrepair`, `/aimhelper`,
  `/bowhelper` commands, `config/armorrepair*` file names and the unpack
  folder are frozen for user compatibility - do not rename them.
- `mc.thePlayer` respawn detection, the netty-input architecture and the
  macro key verification are load-bearing; read `docs/ARCHITECTURE.md` and
  `docs/AUDIT_2026-12.md` before touching them.
- The Win32 paths of the helper are compile- and mock-verified in this
  environment; a live Windows/Minecraft run is the honest final check for
  input-path changes.
