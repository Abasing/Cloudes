# AGENTS.md

Instructions for anyone (human or agent) developing the Cloudes mod.

**Last updated:** 2026-12-17 (UTC) - live-launch fixes: boot tweaker seeds before probing (LaunchClassLoader double negative cache), F9 keybind really F9 (0x43), helper exe statically linked (libunwind.dll killed it), silent aim vertical sign fixed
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
- Project author: **Abasing** (`net.zaminmc.armorrepair` packages, the
  `armorrepair` modid, the `config/armorrepair/` data folder and the helper
  unpack path keep the historical names for compatibility).
- Git author for every commit: `Abasing <zaminpro2.0@gmail.com>`.
- License: MIT for the mod; the embedded OneConfig framework is LGPL-3 +
  Polyfrost's Additional Terms (see LICENSE-OneConfig.txt; attribution in
  the README and an "About" section in the settings screen). The 5zig-derived
  macro module is a reimplementation from behavior study, not copied GPL
  code; see "Macro system" below.
- Target: Minecraft Forge **1.8.9**, client-side only, Java 8.

## Branch model

- `develop` - the working branch. All development happens here; every push
  cuts a dev prerelease through `.github/workflows/release.yml` (which
  appends its own `[skip ci]` version-bump commit - ALWAYS fetch and rebase
  before pushing, a plain push collides with it). The release workflow reads
  the BASE version (`X.Y.Z`) from `build.gradle`'s `version` line and only
  manages the trailing build number - a feature bump means editing that
  line (and `ArmorRepair.VERSION`) by hand.
- `master` - the stable branch. Only Abasing merges `develop` into `master`;
  never push development work to `master`, never merge it yourself, and
  never configure automation that merges into it. Force pushes and branch
  deletion are blocked by GitHub branch protection on both branches.
- Never force-push. Commit author identity is always Abasing.

## Configuration stack (OneConfig + profiles)

- The config stack is **OneConfig 0.2.2-alpha230**, BUILT INTO the jar:
  `compileOnly cc.polyfrost:oneconfig-1.8.9-forge:0.2.2-alpha230`
  (+ the same version's `full-dev` classifier for its internal classes at
  compile time) from `repo.polyfrost.org/releases`, and the SAME version's
  `full` runtime artifact embedded as a nested resource
  (`assets/armorrepair/oneconfig/oneconfig-1.8.9-forge-full.jar`, via the
  non-transitive `oneconfigEmbed` configuration, fetched live from the
  repo at build time; sha256/url/version stamped into
  `oneconfig-embed.properties` by `processResources`). The jar manifest
  carries `TweakClass: net.zaminmc.ocboot.OneConfigBootTweaker`,
  `ForceLoadAsMod: true`, `TweakOrder: 0`, `ModSide: CLIENT`. At launch
  that tweaker (its own `net.zaminmc.ocboot` package - the tweaker
  exclusion parent-delegates it; it must never reference mod classes)
  unpacks the embedded jar ONCE into `config/armorrepair/oneconfig/`
  (checksum-verified against the stamp, reused when valid, atomic
  tmp+rename write; that unpack is the ONLY way OneConfig's classes enter
  the game - the boot stage has no network code at all, a jar without the
  embedded copy simply stays inert). There is exactly ONE findClass, and
  it runs AFTER the seed is on the classloader plus a defensive purge of
  launchwrapper's TWO negative caches (`invalidClasses` +
  `negativeResourceCache`) - a findClass before the seed poisons both and
  wedges the bootstrap permanently (the 5.3.0-68/69 live-launch failure;
  the boot smoke tier reproduces it). It then adds
  it to both class loaders, re-registers the Cloudes jar for FML mod
  discovery (a TweakClass jar lands on FML's `ignoredModFiles`; the same
  reparse the real OneConfig bootstrapper does for wrapper jars) and
  delegates to Polyfrost's `OneConfigTweaker` - Polyfrost's download and
  error-exit code never runs, and the tweaker itself never throws or
  exits. If OneConfig still cannot load, the mod stays inert with a clear
  chat/log warning - it must never crash the game;
  `OneConfigGate.available()` is the cheap guard that never touches
  OneConfig classes; the boot outcome reaches the mod through the Launch
  blackboard key `cloudes.oneconfig.boot` (state=ok|reused|external|
  failed, plus detail).
- `CloudesConfig extends cc.polyfrost.oneconfig.config.Config` holds EVERY
  setting as a static annotated field (one declaration = UI + persistence +
  runtime value; OneConfig's gson serializes statics). It deliberately does
  NOT register in `ConfigCore.mods`: no card in OneConfig's global mod
  browser, and OneConfig's global profile switching can never touch Cloudes.
  `save()`/`load()` are overridden and redirect persistence to Cloudes' own
  profile storage - OneConfig's `OneConfig/profiles/` is never written.
- **Profiles** (`net.zaminmc.armorrepair.profile`, pure Java, headless
  tested): `config/armorrepair/profiles/<Name>.json` (full settings,
  schema version 1, atomic tmp+rename writes, validated before applied,
  unknown keys pass through), `config/armorrepair/exports/`
  (timestamped, never overwritten) and `profile-manager.json`
  (active name + migrated flag only). Damaged files are quarantined as
  `.corrupted-<timestamp>`, never deleted. Import sections are defined once
  in `CloudesConfig` (`SECTION_*` - every field in exactly one section):
  `macros`, `options`, `aim-assist`, `macro-settings`, `general-settings`.
  F9 opens the settings screen (`openGuiKey`, rebindable, persisted;
  the default is 0x43 = LWJGL KEY_F9 - 0x42 is KEY_F8, the mistake behind
  the "F9 does nothing" report, and normalize() lifts a stored 0x42 to
  0x43); the
  base-class `openGui()` is overridden so OneConfig's own "opening
  behavior" preference can never redirect F9 to the global browser.
- **gson quirk (load-bearing):** the game ships gson 2.2.4 and OneConfig
  uses THAT gson at runtime - custom `ExclusionStrategy`s are silently
  ignored by it. Field-level exclusions must use modifiers (transient) or
  be done in the wrapper (`save()`/`load()` strip the OneConfig base-class
  `enabled`/`canToggle` keys). The `ManualProfile` constants are transient
  static finals so the option gson never writes them.
- The legacy `armorrepair.cfg`, `armorrepair-profile.cfg` and
  `config/armorrepair/macros.json` are migrated ONCE into the first profile
  (`LegacyMigrator`, own .cfg parser - OneConfig's `CfgMigrator` corrupts
  strings with spaces) and then left untouched as the backup. The
  `profile-manager.json` `migrated` flag keeps the migration one-time.

## Commands

- Everything lives under **`/cloude`** (`CloudesCommand`, alias
  `/cloudes`): on/off, status, open, repair, test, diagnose, mode, safety,
  debug, profiling (the learned press), log, restart, aim, bow, autotools,
  qol, macro, profile. Tab completion offers subcommands, profile names,
  export files and import sections dynamically. The old top-level commands
  are gone.
- When OneConfig is unavailable every command path answers with the
  one-line explanation instead of crashing.

## Wiki and README

- Player usage documentation lives in `docs/wiki/*.md` in THIS repository
  (Home, Getting-Started, Commands, Profiles, Modules-and-Settings, Macros,
  Troubleshooting + _Sidebar) and is published to the GitHub Wiki by
  `.github/workflows/wiki-sync.yml` (workflow_dispatch + docs/wiki pushes).
- ONE-TIME manual step: the wiki git repo materializes only when the first
  page is created in the web UI (no API exists). Until then wiki-sync warns
  and exits green. After that first save the sync is automatic.
- README.md stays a short project overview with real badges (release.yml on
  develop, build.yml for PRs/master, latest release, license) and links to
  the Wiki for all usage documentation; it carries the OneConfig
  attribution.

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
  The sandbox's `gradle-home/init.gradle` (not committed) prepends a Maven
  Central mirror because repo1.maven.org rate-limits this IP.
- Run gradle detached with output to a log file; piping its output hangs the
  shell. `GRADLE_USER_HOME=/home/z/my-project/gradle-home` holds the whole
  ForgeGradle cache (~12 s builds when warm).
- Rust (stable + `x86_64-pc-windows-gnu` target) for the helper exe; llvm-mingw
  supplies the cross linker (libgcc.a/libgcc_eh.a as copies of the STATIC
  libunwind.a satisfy rustc's -lgcc, and `native/.cargo/config.toml` pins
  `crt-static` - the shipped exe must link the unwinder statically,
  llvm-mingw's dynamic libunwind.dll exists on no Windows machine and the
  loader killed every exe that needed it; see TOOLCHAIN.md).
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
  Statically linked (crt-static + static unwinder): only Windows' own DLLs
  (kernel32/user32/ws2_32/UCRT) stay imports. Unpacked from the jar to
  `config/armorrepair/` and owned by the mod.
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
- Features are modules registered in the `init()` of `ArmorRepair` behind
  the OneConfig availability gate: a handler (Forge event bus / client
  tick), and settings consumed from `CloudesConfig`'s static fields. Current
  modules: Armor Repair (manual/semi/full), Aim Assist, Bow Helper, Text
  Macros, AutoTools, input QoL.
- Logging: routine mod diagnostics (flows, locks, helper chatter, config
  work) go ONLY to `DebugLog` (`logs/cloudes-latest.log` + rotated .gz
  archives). The main Minecraft logger gets just the mod lifecycle warning
  when OneConfig is missing, real errors from the flow funnel (warn/error),
  the helper-PING loss and the profile-recovery notice. Never
  `System.out`/`System.err`.

## Macro system (5zig-derived)

`net.zaminmc.armorrepair.macro` is a complete reimplementation of The 5zig
Mod's text-macro functionality (chord of 1-5 keys, message, autoSend vs
prefill, per-macro pressed latch, list/edit GUIs). The definitions live in
the ACTIVE PROFILE (`macros` field/section) - `MacroManager.macros` is the
same list object. The 5zig project is GPL-3; this codebase is MIT, so
behavior was ported by study - no GPL source text was copied. Keep it that
way.

The repair macro key (default TAB) is NOT part of the text-macro system: it
is the repair flow's own verified key-press path (see the architecture
exception above) and must stay a real `KeyBinding` with the `MacroSend`
verification contract.

## AutoTools

`net.zaminmc.armorrepair.autotools` decides which hotbar slot fits the
player's current activity (sword for attacking players with axe fallback,
pickaxe for mining, shears for wool, axe for wood, shovel for dirt) and asks
the helper exe to select the slot (`HOTBAR <1-9>`, a real digit-key press).
Hotbar only: the mod never moves inventory items, and the exe performs the
selection. The toolless-block durability behavior (grass/flowers without a
shovel: keep the current tool instead of switching to empty hand) has its
own config option and is not mixed into the rest of the selection logic.

## Testing (tiered)

Run the relevant tier for the change; all are headless.

1. **Fast, per-change:** `cargo test` in `native/` (shared math + supervisor
   isolation contract) - seconds.
2. **Protocol, per helper change:** `bash native/protocol_test.sh` (drives the
   Rust mock; 91 assertions over every protocol command incl. MLOOK and
   crash isolation).
3. **Full, before milestones:** `gradle build` (Java 8), then
   `bash headless/run.sh` - drives the REAL shipped flow engine through the
   SimGame simulator (787 checks, including the profile storage: atomic
   writes, validation, quarantine, name rules, exports; and the legacy
   config migration: every category, quoted strings, lists, the learned
   profile and the macros - plus the SeedJar layer behind the built-in
   OneConfig). The staleness guard fails when sources are
   newer than `build/classes/main`, so build first. Then
   `bash headless/run-oc-probe.sh` - loads the REAL `CloudesConfig` with
   the REAL OneConfig jars on the classpath (no Minecraft) and round-trips
   the whole lifecycle: first-launch creation, setter persistence, disk
   edits on load, create/switch/clone independence, export + section
   imports, corruption recovery (24 checks). Then
   `bash headless/run-boot-smoke.sh` - runs the REAL boot tweaker outside
   any launch environment and verifies the never-crash contract (nothing
   escapes the constructor, every ITweaker call is a safe no-op), that the
   embedded OneConfig jar unpacks and checksum-verifies from the real
   jar resources, that the seed jar CONTAINS the bootstrapper class, that
   the boot classes reference NO network IO (the unpack is the only
   runtime source - scanned in the packaged constant pools), that the
   build stamp (sha256/version/url) is intact and that the LaunchClassLoader
   negative-cache poisoning is real and the boot tweaker's dual purge
   restores the load (reproduced on a real LaunchClassLoader). CI runs
   the same tiers.
4. CI runs tiers 2-4 on every pull request and every `develop` push (and
   cuts a prerelease on develop pushes) - `.github/workflows/build.yml` and
   `release.yml`.

What the headless rig CANNOT test (be honest in reports): the OneConfig UI
itself (NanoVG rendering), the F9 keybind path, command registration
(ClientCommandHandler) and tab completion in chat, the ocboot tweaker's
real FML launch integration (the seeding is covered by tier 3, the
never-crash contract by the boot smoke tier - only the live game launch
stays untested), and the exe on real Windows. `CloudesConfig`'s own save/load
round-trip IS covered by the `run-oc-probe.sh` tier (OneConfig's option
reflection runs headlessly); only the rendering and the key/commands stay
in-game-only.

New logic goes into pure, Minecraft-free classes where possible so the
headless rig can test it (see `MacroStore`, `MacroEngine`, `ToolSelector`,
the whole `profile` package). Report only tests that were actually run,
with their real results.

## Documentation

- Player-facing usage documentation lives in the **GitHub Wiki** (Home,
  Getting-Started, Commands, Profiles, Modules-and-Settings, Macros,
  Troubleshooting) - not in README.md. The README stays short: what the mod
  is, features overview, install/build, development status, contribution,
  Wiki links, OneConfig attribution.
- Write documentation as the mod developer writing for players: natural,
  concise, no marketing language, no AI mentions, no feature claims that are
  not actually implemented. `CHANGELOG.md` follows Keep a Changelog.
- Repository health badges in the README must point at real workflows
  (`build.yml` for pull requests, `release.yml` for develop pushes and
  prereleases) or real resources (releases, license).

## Known constraints

- The modid (`armorrepair`), package names, the `config/armorrepair/` data
  folder and the unpack folder are frozen for user compatibility - do not
  rename them. The COMMANDS are `/cloude`/`/cloudes` now (the old top-level
  commands were retired on purpose in 5.2.0).
- `mc.thePlayer` respawn detection, the netty-input architecture and the
  macro key verification are load-bearing; read `docs/ARCHITECTURE.md` and
  `docs/AUDIT_2026-12.md` before touching them.
- OneConfig 0.2.2-alpha230 is the newest OneConfig that runs on Forge 1.8.9
  (the current OneConfig line dropped Forge-legacy); pin it exactly, both
  compile-time and as the embedded runtime jar.
- The Win32 paths of the helper are compile- and mock-verified in this
  environment; a live Windows/Minecraft run is the honest final check for
  input-path and UI changes.
