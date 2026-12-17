# Updating

1. Close the game.
2. Delete the old `Cloudes-<version>.jar` from `mods/`, put the new one in.
3. Start the game. Nothing else is needed:

- `armorrepair.cfg`, `macros.json` and the profile file keep their values; new settings get their defaults.
- The helper exe is re-unpacked from the jar on every start, so it always matches the mod version.
- The modid, the config file names and the commands have stayed the same across releases, so scripts and server-side macros that send `/repair hand` etc. keep working.

## Between dev builds

Every push to the `develop` branch cuts a numbered prerelease (`armorrepair-1.8.9-N` on the [releases page](https://github.com/Abasing/Cloudes/releases)). Dev builds are the newest code - the version with the highest N is the most recent one. Stable releases are merged into `master` by the author; they carry no N suffix.

## Note on the release tags

Tags are named `armorrepair-1.8.9-N` for history reasons; the jar inside the release is named `Cloudes-<version>.jar`. Same project, old tag naming.
