# Installation

1. **Install Forge 1.8.9.** Run the Forge installer for 11.15.1.2318 (the 1.8.9 recommended build) with the Minecraft 1.8.9 launcher profile selected.
2. **Drop the jar into `mods/`.** Download the latest `Cloudes-<version>.jar` from the [releases page](https://github.com/Abasing/Cloudes/releases) and put it into your `.minecraft/mods/` folder.
3. **Start the game once.** The mod unpacks its helper exe to `config/armorrepair/CloudesHelper.exe` on first start (Windows), writes `config/armorrepair.cfg` and registers the keybinds.

## First launch checks

- The mods list shows **Cloudes**.
- The log line `Cloudes <version> loaded` appears in `latest.log`.
- On Windows the helper starts automatically; `/armorrepair status` shows the input mode and the helper state.

## Where the mod keeps its files

| file | what it is |
| --- | --- |
| `config/armorrepair.cfg` | all module settings |
| `config/armorrepair/macros.json` | your text macros |
| `config/armorrepair/armorrepair-profile.cfg` | the manual-mode repair profile (learned timing) |
| `config/armorrepair/CloudesHelper.exe` | the helper (recreated from the jar if deleted) |
| `logs/cloudes-latest.log` | the client-side debug log (see [[Troubleshooting]]) |
| `logs/armorrepair-YYYY-MM-DD-N.log.gz` | rotated log history |

## Updating

See [[Updating]].
