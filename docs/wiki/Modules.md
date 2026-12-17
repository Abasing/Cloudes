# Modules

Cloudes bundles six modules. Each has its own page; the table is the map.

| module | page | on by default | control |
| --- | --- | --- | --- |
| Armor Repair | [[Armor-Repair]] | yes | repair key (default Y), `/armorrepair` |
| Aim Helper | [[Aim-Helper]] | yes | toggle G, GUI H, `/aimhelper` |
| Bow Helper | [[Bow-Helper]] | no | hold Left Ctrl with a drawn bow, `/bowhelper` |
| AutoTools | [[AutoTools]] | no | `/autotools on` |
| Text Macros | [[Text-Macros]] | yes (empty) | `/macro` |
| Input QoL | [[Input-QoL]] | yes | `/armorrepair qol` |

## How the helper exe fits in

The repair flows, the aim assist, the bow helper and AutoTools never fake input inside the mod. They ask the helper exe (`config/armorrepair/CloudesHelper.exe`) over a line protocol, and the exe performs the real cursor move / key press / mouse button at the OS level. The vanilla client then sees exactly what it would see if you did it yourself and builds every packet itself.

The exe is owned by the mod: unpacked from the jar, started with the game, killed with the game (three independent mechanisms). Inside, it hosts isolated modules behind a supervisor - if one module crashes it is restarted automatically and the others never notice. See [[Troubleshooting]] for what the `ERR` answers mean when something refuses.
