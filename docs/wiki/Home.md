# Cloudes Wiki

Cloudes is a client-side Minecraft **1.8.9** (Forge) mod by **Abasing**: armor repair, aim assist, bow helper, text macros, AutoTools and small input quality-of-life guards. Everything game-visible is performed as real input at the OS level by a small helper executable the mod owns - the vanilla client always builds and sends every packet itself.

All settings live in **profiles** and are managed in the mod's own settings screen (press **F9** in game). The whole mod is controlled by one command: **/cloude** (or /cloudes).

## Pages

- [[Getting-Started]] - installation, first launch and the basics
- [[Commands]] - the complete /cloude command reference
- [[Profiles]] - create, switch, clone, rename, export and import profiles
- [[Modules-and-Settings]] - every module and how the settings are saved
- [[Macros]] - the text macro system
- [[Troubleshooting]] - when something does not work

## Requirements

| what | version |
| --- | --- |
| Minecraft | 1.8.9 |
| Forge | 11.15.1.2318 (the 1.8.9 recommended build) |
| Java | 8 (what Minecraft 1.8.9 runs on anyway) |
| OS | any for the mod itself; Windows for the helper exe features |

The first launch needs an internet connection once: the mod's settings screen is powered by [OneConfig](https://polyfrost.org/oneconfig), which downloads itself into the game folder on the first start and works offline from then on. No separate OneConfig install is needed.

The repair flows, the aim assist, the bow helper and AutoTools perform their actions through the helper exe (Windows). On Linux/macOS the mod still runs: the flows fall back to the packet mode, the aim assist uses its direct rotation, and AutoTools stays idle.
