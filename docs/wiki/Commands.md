# Commands

All commands are client-side (they never reach the server). Every change prints a line in chat.

## /armorrepair

| usage | what it does |
| --- | --- |
| `/armorrepair` | status: mode, keys, staging slot, helper state, cooldowns |
| `/armorrepair mode manual\|semi\|full` | switch the repair mode (persisted) |
| `/armorrepair repair` | start a repair flow like the key press |
| `/armorrepair reload` | re-read the config file |
| `/armorrepair debug on\|off` | verbose console logging |
| `/armorrepair log` | print the client-side debug log path and recent entries |
| `/armorrepair profile on\|off\|reset` | the manual-mode learned timing |
| `/armorrepair safety on\|off` | the double-press repair key |
| `/armorrepair qol on\|off\|status` | the input QoL guards |
| `/armorrepair test` | run a full flow against your real kit (diagnostic) |
| `/armorrepair diagnose` | cursor-only diagnostic (nothing is pressed or swapped) |

## /aimhelper

| usage | what it does |
| --- | --- |
| `/aimhelper` | status: enabled, targeting summary, ignore list |
| `/aimhelper on\|off` | enable/disable (persisted) |
| `/aimhelper add <player>` | never target this player |
| `/aimhelper remove <player>` | take the player off the ignore list |
| `/aimhelper list` | show the ignore list |

## /bowhelper

| usage | what it does |
| --- | --- |
| `/bowhelper` | status |
| `/bowhelper on\|off` | enable/disable |
| `/bowhelper mode fresh\|best` | switch the draw source |
| `/bowhelper reset` | forget every recording |

## /autotools

| usage | what it does |
| --- | --- |
| `/autotools` | status: enabled, durability option, helper state |
| `/autotools on\|off` | enable/disable (persisted) |
| `/autotools durability on\|off` | the toolless-block durability option (see [[AutoTools]]) |

## /macro

| usage | what it does |
| --- | --- |
| `/macro` | open the macro list GUI |
| `/macro list` | print your macros in chat |
