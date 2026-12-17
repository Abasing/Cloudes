# Troubleshooting

First stop for anything odd: `/cloude log` - the mod's own log file (`logs/cloudes-latest.log`) records every flow event, click, verification, send, screen change, profile operation and failure with its reason, always, independent of the verbose-logging switch. Mod diagnostics never flood Minecraft's own `latest.log` - they belong to this file.

## OneConfig and the settings screen

**The game warns that the settings framework could not load and /cloude explains the mod stays inactive**
OneConfig powers the settings and the profiles; it is built into the Cloudes jar and unpacked once into `config/armorrepair/oneconfig/` (checksum-verified). If even that copy cannot load - a full disk, a locked folder or a damaged jar - the mod stays inactive for the session instead of crashing, and tells you so once in chat. The reason is in `logs/cloudes-latest.log`. Fix the disk/folder problem and restart; a machine without a usable copy repairs itself with one online launch (the jar is fetched once, then works offline forever). Nothing was lost meanwhile: your settings are untouched.

**F9 does nothing**
F9 only opens the settings when no other screen is open (a chat field, an inventory or another mod's GUI swallows it on purpose). Check the "Open the settings screen" keybind in the settings, and check that another mod has not grabbed F9 in Options > Controls. `/cloude` (no arguments) opens the same screen.

**Right Shift opened a different menu**
That is OneConfig's own global menu, a separate thing - Cloudes' screen is F9 and never needs Right Shift.

## Profiles

**"The <name> profile was damaged and could not be loaded"**
The profile file was unreadable (a crash mid-write or a broken hand edit). The mod quarantined it as `profiles/<name>.json.corrupted-<timestamp>` - your data is still there - and rebuilt the settings. To recover the old values, fix the JSON inside the `.corrupted` file or import what you need from another profile; the rebuilt profile is valid either way.

**A profile switch did nothing / refused**
`/cloude profile <name>` only switches to VALID profiles: a file written by a newer Cloudes version is refused (update the mod first), and a load failure leaves the old profile active on purpose - a broken profile is never half-applied.

**A setting keeps reverting**
Settings are saved with the active profile. If you edited a profile file by hand while the game runs, the next in-game change overwrites your edit - edit profiles through the UI or the commands, or reload from disk after editing (the "Reload the active profile" button).

**"There is no profile named..."**
Names are case-insensitive but exact otherwise - `/cloude profile list` shows the real names. Tab completion suggests them, so you never have to type them blind.

## The helper exe

**"could not start the CloudesHelper exe" at startup**
The helper only runs on Windows. Make sure `config/armorrepair/CloudesHelper.exe` exists (deleting it is safe - the mod recreates it from the jar on the next start) and that nothing blocks freshly-written executables. The repair flows fall back to packet mode until it runs.

**A helper command refuses with `ERR FOCUS`**
You alt-tabbed away. Cursor moves that must land on the game, mouse-button presses, aim adjustments and hotbar selections require the Minecraft window to BE the foreground window - a click or an aim move must never land in another application. Bring the game back; the next tick re-requests.

**"helper update required" (bow helper / AutoTools)**
The running helper predates the command the module needs. Restart the game once: the exe is re-unpacked from the jar on every start, so the exe always matches the mod.

**"helper did not answer" / the pipe desynced**
One timeout kills the process and the next use starts a fresh one - nothing to fix manually. If it keeps happening every few seconds, check antivirus logs and `/cloude status`.

## Repair flows

**The flow aborts with "the macro key press did not send the command"**
The macro keybind (default TAB) changed, is bound to a mouse button, or a screen swallowed the press. Check Options > Controls > Armor Repair; the flow's abort message names the exact stage. The command still went out through the direct mirror in most cases (semi/full) - read the line.

**"UNREPAIRED" warning / a piece sits in the hotbar**
A wear-back did not land and the watch timed out. The mod re-equips the piece UNREPAIRED on purpose (you never fight without armor because a repair did not happen) and the recovery sweep re-equips any stranded piece with the same verified swap - one piece at a time. If something stays stuck, `/cloude diagnose` shows what the flow sees.

**Multiple armor pieces came off during a fight**
That was the old stranded-wear-back bug; the recovery sweep fixes it. Update if you are on an older build.

## Text macros

**A macro never fires**
- A screen is open (chat, inventory...) - macros are in-game only.
- The Text macros switch or the master switch is off.
- A repair flow is running - macros stand down so they cannot abort the flow's verification.
- The chord needs ALL its keys held at the same time, and the keys must not be consumed by something else first (e.g. a chord containing the chat key opens the chat).
- Open `/cloude macro` - entries with empty keys or an empty message do not exist.

## Aim / bow / AutoTools specifics

- **The aim assist feels off after a settings change**: every value is clamped to its valid range when a profile loads or imports - check the slider positions in the settings screen.
- **The bow helper never starts a burst**: a burst is always armed by one manual draw of YOURS - the activation key alone never fires. Draw once, then hold Left Ctrl.
- **AutoTools does nothing**: it is off by default (`/cloude autotools on`), needs Windows + the helper, and only ever changes the slot when the right tool is IN the hotbar and is not already selected. `/cloude autotools` shows the live state.

## Compatibility

- **Another mod also uses OneConfig**: that is fine. Cloudes' settings and profiles are fully separate - switching a Cloudes profile never touches another mod's configuration, and Cloudes does not appear in OneConfig's own mod browser.
- **Older Cloudes versions**: the first start after updating migrates `armorrepair.cfg`, `macros.json` and `armorrepair-profile.cfg` into the profile system once, and leaves those files in place as a backup. Nothing is deleted.
- **Linux/macOS**: the mod runs; the exe-backed features fall back (packet-mode flows, direct aim rotation, AutoTools idle).

## Still stuck?

Open an issue on [the tracker](https://github.com/Abasing/Cloudes/issues) with the `logs/cloudes-latest.log` of the session attached - it contains the whole story, and `/cloude log` prints where it lives.
