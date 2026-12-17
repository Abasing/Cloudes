# Troubleshooting

First stop for anything odd: `/armorrepair log` - the client-side debug log (`logs/cloudes-latest.log`) records every flow event, click, verification, send, screen change and failure with its reason, always, independent of the debug setting.

## The helper exe

**"could not start the CloudesHelper exe" at startup**
The helper only runs on Windows. Make sure `config/armorrepair/CloudesHelper.exe` exists (deleting it is safe - the mod recreates it from the jar on the next start) and that nothing blocks freshly-written executables. The repair flows fall back to packet mode until it runs.

**A helper command refuses with `ERR FOCUS`**
You alt-tabbed away. Cursor moves that must land on the game, mouse-button presses, aim adjustments and hotbar selections require the Minecraft window to BE the foreground window - a click or an aim move must never land in another application. Bring the game back; the next tick re-requests.

**"helper update required" (bow helper / AutoTools)**
The running helper predates the command the module needs. Restart the game once: the exe is re-unpacked from the jar on every start, so the exe always matches the mod.

**"helper did not answer" / the pipe desynced**
One timeout kills the process and the next use starts a fresh one - nothing to fix manually. If it keeps happening every few seconds, check antivirus logs and `/armorrepair status`.

## Repair flows

**The flow aborts with "the macro key press did not send the command"**
The macro keybind (default TAB) changed, is bound to a mouse button, or a screen swallowed the press. Check Options > Controls > Armor Repair; the flow's abort message names the exact stage. The command still went out through the direct mirror in most cases (semi/full) - read the line.

**"UNREPAIRED" warning / a piece sits in the hotbar**
A wear-back did not land and the watch timed out. The mod re-equips the piece UNREPAIRED on purpose (you never fight without armor because a repair did not happen) and the recovery sweep re-equips any stranded piece with the same verified swap - one piece at a time. If something stays stuck, `/armorrepair diagnose` shows what the flow sees.

**Multiple armor pieces came off during a fight**
That was the old stranded-wear-back bug; the recovery sweep fixes it. Update if you are on an older build.

## Text macros

**A macro never fires**
- A screen is open (chat, inventory...) - macros are in-game only.
- A repair flow is running - macros stand down so they cannot abort the flow's verification.
- The chord needs ALL its keys held at the same time, and the keys must not be consumed by something else first (e.g. a chord containing the chat key opens the chat).
- Check `/macro list` - entries with empty keys or an empty message do not exist.

**My macros are gone and there is a `macros.json.broken`**
The file was unreadable (a crash mid-write or a broken hand edit). The mod quarantined it and started empty. Fix the JSON in the `.broken` file if you want it back, or rebuild the macros in the GUI.

## Aim / bow / AutoTools specifics

- **The aim assist feels off after a settings change**: the GUI clamps its values to the config's ranges; `/armorrepair reload` re-reads the file if you edited it by hand.
- **The bow helper never starts a burst**: a burst is always armed by one manual draw of YOURS - the activation key alone never fires. Draw once, then hold Left Ctrl.
- **AutoTools does nothing**: it is off by default (`/autotools on`), needs Windows + the helper, and only ever changes the slot when the right tool is IN the hotbar and is not already selected. `/autotools status` shows the live state.

## Config problems

**"config was damaged ... restored from the backup"**
The config file was unreadable (crash or power cut) and the `.bak` restored your settings. Nothing to do.

**A setting keeps reverting**
Something rewrote the file while the game runs - edit through the commands or Forge's config GUI instead of editing the file mid-session, or run `/armorrepair reload` after editing.

## Still stuck?

Open an issue on [the tracker](https://github.com/Abasing/Cloudes/issues) with the `logs/cloudes-latest.log` of the session attached - it contains the whole story, and `/armorrepair log` prints where it lives.
