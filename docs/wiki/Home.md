# Cloudes Wiki

Cloudes is a client-side Minecraft **1.8.9** (Forge) mod by **Abasing**: armor repair, aim assist, bow helper, text macros, AutoTools and small input quality-of-life guards. Everything game-visible is performed as real input at the OS level by a small helper executable the mod owns - the vanilla client always builds and sends every packet itself.

## Pages

- [[Installation]] - get the mod running in 3 steps
- [[Updating]] - update without losing your settings
- [[Configuration]] - every config file and category explained
- [[Modules]] - what each module does, linked to its own page
- [[Armor-Repair]] - the repair flows (manual, semi, full)
- [[Aim-Helper]] - the aim assist
- [[Bow-Helper]] - the bow boost replay
- [[AutoTools]] - hotbar tool selection
- [[Text-Macros]] - the 5zig-style macro system
- [[Input-QoL]] - the small input guards
- [[Commands]] - every command in one table
- [[Troubleshooting]] - when something does not work

## Requirements

| what | version |
| --- | --- |
| Minecraft | 1.8.9 |
| Forge | 11.15.1.2318 (the 1.8.9 recommended build) |
| Java | 8 (what Minecraft 1.8.9 runs on anyway) |
| OS | any for the mod itself; Windows for the helper exe features |

The repair flows, the aim assist, the bow helper and AutoTools perform their actions through the helper exe (Windows). On Linux/macOS the mod still runs: the flows fall back to the packet mode, the aim assist uses its direct rotation, and AutoTools stays idle.
