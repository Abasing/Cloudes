# AutoTools

Hotbar tool selection: the mod decides which tool fits what you are doing and the helper exe selects it with a real digit-key press. **Hotbar only** - the mod never moves items in your inventory and never selects a slot itself.

Turn it on with `/autotools on` (it is off by default so updating never changes your hotbar behavior without asking).

## The tool table

| you are... | it selects | notes |
| --- | --- | --- |
| attacking a player | the best **sword** | no sword in the hotbar: the best **axe** |
| mining stone/ore | the best **pickaxe** that can harvest the block | obsidian needs the diamond pickaxe - a weaker one is never selected |
| breaking wool | the **shears** | |
| breaking wood | the best **axe** | |
| breaking dirt/sand/gravel | the best **shovel** | |
| breaking grass/flowers/leaves | the **shears** if they are in the hotbar | otherwise see the durability rule below |

**No suitable tool in the hotbar keeps whatever you are holding.** Nothing is switched away just because a "better" slot exists somewhere else.

## The durability option (`/autotools durability on|off`)

This is the grass rule, as its own setting (default **off**, never mixed into the other selection logic):

- **off (default)** - breaking grass, flowers or leaves with no shears in the hotbar keeps your current tool. The mod never switches to an empty hand merely to save another tool's durability.
- **on** - while a tool is held, an empty hotbar slot may take over on those toolless blocks, so the tool keeps its durability. Your explicit choice.

## Edge cases the module handles

- Multiple candidate tools: the best tier wins (ties go to the first slot, so the choice is stable).
- The desired tool is already in hand: no request at all.
- A request for the same slot is throttled, so a slow or refusing helper is never hammered.
- You alt-tabbed away: the exe refuses the digit press (`ERR FOCUS`) and the module simply skips the tick.
- A repair flow or a bow-helper burst running: AutoTools stands down until they are done.
- Config changes (`/autotools ...`, `/armorrepair reload`) apply live.
- An older helper exe that predates the `HOTBAR` command: the module notes "helper update required" and stays idle instead of erroring.

## Requirements

Windows + the helper exe running (the same helper the repair flows use). On other systems AutoTools stays idle.
