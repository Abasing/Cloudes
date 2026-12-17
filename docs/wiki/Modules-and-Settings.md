# Modules and Settings

Cloudes bundles six modules. Every setting lives in the active [[profile|Profiles]] and is edited in the settings screen (**F9**) or with [[/cloude commands|Commands]] - changes apply live and are saved with the profile.

| module | on by default | control |
| --- | --- | --- |
| Armor Repair | yes | repair key (default Y), `/cloude mode ...` |
| Aim Assist | no | toggle G, `/cloude aim on\|off` |
| Bow Helper | yes | hold Left Ctrl with a drawn bow |
| AutoTools | no | `/cloude autotools on` |
| Text Macros | yes (empty list = inert) | [[/cloude macro|Macros]] |
| Input QoL | yes | `/cloude qol chat\|chests\|cinematic` |

The **Enable Cloudes** master switch (first option in the settings, `/cloude off`) stops every module at once - the settings screen and the profile commands keep working so you can re-enable or switch profiles.

## Armor Repair

The core module. It repairs your armor piece by piece, the way manual repair kits on servers work - but the swaps are performed as real input and every step is verified before the next one runs.

**The three modes** (settings screen or `/cloude mode manual|semi|full`):

- **manual** (default) - press the repair key (default **Y**, twice with the double-press safety on) and the mod moves the MOST DAMAGED piece you are wearing into the staging slot (default hotbar **3**) and holds it in your hand. YOU press the macro key (default **TAB**) to run the repair, and the moment the damage drops the piece goes back on your body. The flow never sends a command in this mode - the repair is your own key press.
- **semi** - the key stages and holds the piece, then the flow sends the configured repair command (`/repair hand` by default) twice itself (the exact packet a chat Enter sends; the second send catches the race where the first repaired nothing) and wears the piece back when the damage drops.
- **full** - like semi, and the flow also starts ITSELF when your most damaged worn piece falls under the auto-repair threshold (default 30%), with a chat hint before anything is swapped.

**Safety rules (all modes):**

- The flow never moves an existing hotbar item: the staging slot is used while it is EMPTY. When it holds something, that item first moves to the last free hotbar slot and returns afterwards - and with a completely full hotbar the request is refused before anything is clicked.
- A wear-back is only reported as done when the synced view confirms BOTH sides: the piece back on your body AND the staging slot empty. A wear-back that did not land is reported as the failure it is, a timed-out watch re-equips the piece UNREPAIRED with a warning, and a recovery sweep re-equips anything a failed wear-back strands in the hotbar. You never fight without armor because a repair did not happen.
- While a packet-mode flow grabs armor your keyboard and mouse are LOCKED (default on); Esc always bails, the lock self-releases after 15 s no matter what.

**The bottle drop** - when you are calm (no flow, no fight), the mod drops the empty bottles that drunk potions leave in your hotbar - whole stacks, every bottle slot in one calm window. Potions themselves are never touched.

**The learned press** (`/cloude profiling on|off|reset`) - the flow learns the delay of your own manual repair press and, when on, replays that timing on the next manual repair. Learning continues even when off; the learned samples are part of the active profile.

Keys: repair key **Y**, macro key **TAB** - both rebindable under Options > Controls > Armor Repair. Diagnostics: `/cloude test` (one narrated flow) and `/cloude diagnose` (cursor-only, nothing is pressed or swapped).

## Aim Assist

The aim assist. **G** toggles it, holding **V** pauses it and **B** toggles the crosshair player on the ignore list (all rebindable under the Cloudes AimAssist category), `/cloude aim on|off|add|remove` does the rest. The settings screen (F9) has the strength, the max distance, the targeting cone, the players/mobs filters, the click requirement and the smoothness options.

**How it targets:**

- It picks the closest valid target inside the max distance and the FOV cone - players and/or hostile mobs. Villagers, animals and the player-shaped server NPCs are never targeted.
- One lock at a time: the target only changes when a much closer candidate appears.
- "Only while attacking" (default off) only corrects while you are actually attacking.
- Ignored players are never targeted, and pressing the ignore key drops them as the current target the same tick.

**How it moves the camera** - two paths, chosen automatically:

1. **through the helper exe** (Windows, "Aim through the helper" on by default): the per-tick correction is converted from degrees into raw mouse counts with the game's own sensitivity formula and sent to the exe as one `MLOOK` - a REAL relative mouse move. The vanilla client rotates the camera exactly like a physical mouse move and builds every packet itself.
2. **direct rotation** - the fallback for everything else (non-Windows, an older helper, a refusal because you alt-tabbed, a crashed-and-restarting aim module, the cinematic camera). Same targeting, the correction is applied to the rotation directly. "Aim through the helper" off pins the old direct behavior permanently.

## Bow Helper

The bow boost replay: you draw the bow ONCE yourself, the helper records the draw duration, and while the activation key (default **Left Ctrl**) is held together with a held bow it repeats that draw for you - the helper exe presses and releases the REAL right mouse button for exactly the recorded time, at your own observed rhythm.

- **fresh** (default) - repeat the most recent valid manual draw of this session.
- **best** - repeat the stored duration, persisted in the profile.

A burst is always armed by ONE manual draw: the key alone never fires anything. Your aim and camera are never touched - the helper only presses the right button, and the release is always sent. Commands: `/cloude bow on|off|mode fresh|best|reset`.

## AutoTools

Hotbar tool selection: the mod decides which tool fits what you are doing and the helper exe selects it with a real digit-key press. **Hotbar only** - the mod never moves items in your inventory and never selects a slot itself. Off by default (`/cloude autotools on`) so enabling it is always your choice.

| you are... | it selects | notes |
| --- | --- | --- |
| attacking a player | the best **sword** | no sword in the hotbar: the best **axe** |
| mining stone/ore | the best **pickaxe** that can harvest the block | obsidian needs the diamond pickaxe - a weaker one is never selected |
| breaking wool | the **shears** | |
| breaking wood | the best **axe** | |
| breaking dirt/sand/gravel | the best **shovel** | |
| breaking grass/flowers/leaves | the **shears** if they are in the hotbar | otherwise the durability rule below |

**No suitable tool in the hotbar keeps whatever you are holding.**

**The durability option** (`/cloude autotools durability on|off`, default off) - scoped exactly to the toolless blocks: off keeps your current tool when there are no shears; on lets an empty hotbar slot take over so the held tool keeps its durability. Never mixed into the other selection logic.

Edge cases handled: the best tier wins (ties go to the first slot), the desired tool already in hand requests nothing, repeat requests are throttled, alt-tabbed refusals (`ERR FOCUS`) skip the tick, a repair flow or bow burst stands AutoTools down, and an older helper exe that predates the `HOTBAR` command keeps the module idle with a note.

Windows + the helper exe running required; on other systems AutoTools stays idle.

## Input QoL

Three small input guards, all on by default, all in the settings screen and switchable with `/cloude qol chat|chests|cinematic [on|off]`:

- **Double-tap chat** - chat opens on the SECOND press of T within a short window. A single accidental T press mid-fight opens nothing. The slash key, command links and every other chat-open source are untouched.
- **Double-click chests** - chests, trapped chests and ender chests open on the SECOND right-click within the window. An accidental right-click while PvPing can never expose the chest inventory. Sneak-clicks keep working on the first click, and holding the button never sneaks an open through.
- **Block cinematic camera** - the cinematic (smooth) camera is forced back off the moment anything turns it on - the F8-style toggle and other mods included. Turn the option off when you actually want the cinematic camera.

All three read vanilla state and cancel vanilla events - no packets of their own, nothing the server can see.

## How the settings and the helper exe fit in

Every setting is part of the active profile and applies live (see [[Profiles]]). The repair flows, the aim assist, the bow helper and AutoTools never fake input inside the mod: they ask the helper exe (`config/armorrepair/CloudesHelper.exe`) over a line protocol, and the exe performs the real cursor move / key press / mouse button at the OS level. The vanilla client then sees exactly what it would see if you did it yourself and builds every packet itself.

The exe is owned by the mod: unpacked from the jar, started with the game, killed with the game (three independent mechanisms). Inside, it hosts isolated modules behind a supervisor - if one module crashes it is restarted automatically and the others never notice. See [[Troubleshooting]] for what the `ERR` answers mean when something refuses.
