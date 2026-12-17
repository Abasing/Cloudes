# Aim-Helper

The aim assist. `/aimhelper` controls it, **G** toggles it, **H** opens its settings GUI, holding **V** pauses it and **B** adds the crosshair player to the ignore list (all rebindable under the Cloudes AimAssist category).

## How it targets

- It picks the closest valid target inside `maxDistance` and the FOV cone - players, or mobs when `onlyMobs` is on (`onlyPlayers` covers players; both on by default).
- One lock at a time: the target only changes when a much closer candidate appears.
- `requireClick` (default on) only corrects while you are actually attacking.
- Ignored players (`/aimhelper add <name>`) are never targeted, and pressing the ignore key drops them as the current target the same tick.

## How it moves the camera

Two paths, chosen automatically:

1. **through the helper exe** (Windows, `helperAim: true` - the default): the per-tick correction is converted from degrees into raw mouse counts with the game's own sensitivity formula and sent to the exe as one `MLOOK` - a REAL relative mouse move. The vanilla client rotates the camera exactly like a physical mouse move and builds every packet itself.
2. **direct rotation** - the fallback for everything else (non-Windows, an older helper, a refusal because you alt-tabbed, a crashed-and-restarting aim module, the cinematic camera). Same targeting, the correction is applied to the rotation directly.

`helperAim: false` pins the old direct behavior permanently.

## Settings

The GUI (default H) exposes range, FOV, strength, smooth, the player/mob filters, the click requirement and the helper toggle - all persisted in `armorrepair.cfg` (category `aimhelper`) together with the ignore list.

## Commands

`/aimhelper` (status), `/aimhelper on|off`, `/aimhelper add|remove <player-name>`, `/aimhelper list`.
