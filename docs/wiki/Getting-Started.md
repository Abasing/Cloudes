# Getting Started

## Installation

1. **Install Forge 1.8.9.** Run the Forge installer for 11.15.1.2318 (the 1.8.9 recommended build) with the Minecraft 1.8.9 launcher profile selected.
2. **Drop the jar into `mods/`.** Download the latest `Cloudes-<version>.jar` from the [releases page](https://github.com/Abasing/Cloudes/releases) and put it into your `.minecraft/mods/` folder.
3. **Start the game once - with an internet connection.** The settings screen is powered by OneConfig, which downloads itself into the `OneConfig/` folder of your game directory on the first start (verified by checksum). After that first download it works offline forever. No separate OneConfig install is needed and you never interact with it - F9 opens Cloudes' own settings.

## First launch checks

- The mods list shows **Cloudes**.
- **F9 opens the Cloudes settings screen** (all modules, all settings, your keybinds).
- On Windows the helper exe starts automatically; `/cloude status` shows the input mode and the helper state.

## The basics

| what | how |
| --- | --- |
| settings screen | **F9** (rebindable in the settings - see "Open the settings screen") |
| everything as a command | **/cloude** (or /cloudes) - see [[Commands]] |
| master switch | `/cloude off` stops every module, `/cloude on` starts them again |
| repair key | **Y** (press twice - double-press safety) |
| repair command send | **TAB** (the macro key) |
| aim assist toggle | **G** |
| bow boost | hold **Left Ctrl** with a drawn bow |
| pause the aim assist | hold **V** |
| ignore the crosshair player | **B** |

Every one of those keys can be rebound either in the settings screen (the "Open the settings screen" field) or in Minecraft's own Options > Controls menu.

## Updating

1. Close the game.
2. Delete the old `Cloudes-<version>.jar` from `mods/`, put the new one in.
3. Start the game. Nothing else is needed:

- The active profile keeps every value; new settings get their defaults.
- The helper exe is re-unpacked from the jar on every start, so it always matches the mod version.

## Where the mod keeps its files

| file | what it is |
| --- | --- |
| `config/armorrepair/profiles/<Name>.json` | one file per profile - every setting of the mod |
| `config/armorrepair/profile-manager.json` | which profile is active |
| `config/armorrepair/exports/` | exported profiles (see [[Profiles]]) |
| `config/armorrepair/CloudesHelper.exe` | the helper (recreated from the jar if deleted) |
| `logs/cloudes-latest.log` | the mod's own log file (see [[Troubleshooting]]) |
| `logs/armorrepair-YYYY-MM-DD-N.log.gz` | rotated log history |

Older versions stored settings in `config/armorrepair.cfg`, `config/armorrepair/macros.json` and `config/armorrepair-profile.cfg`. Those files are migrated into the profile system on the first start after the update and then left in place untouched as a backup - the mod no longer reads or writes them.

## Between dev builds

Every push to the `develop` branch cuts a numbered prerelease (`armorrepair-1.8.9-N` on the [releases page](https://github.com/Abasing/Cloudes/releases)). Dev builds are the newest code - the version with the highest N is the most recent one. Stable releases are merged into `master` by the author; they carry no N suffix.

## Note on the release tags

Tags are named `armorrepair-1.8.9-N` for history reasons; the jar inside the release is named `Cloudes-<version>.jar`. Same project, old tag naming.
