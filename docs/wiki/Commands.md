# Commands

Everything the mod can do lives under one command root: **/cloude** (**/cloudes** works too). All commands are client-side (they never reach the server) and every change prints a line in chat and is saved to the active profile. Typing `/cloude help` lists every subcommand.

## The basics

| usage | what it does |
| --- | --- |
| `/cloude` | open the settings screen (the F9 key does the same) |
| `/cloude on` / `/cloude off` | the master switch - stops or starts every module, saved in the profile |
| `/cloude status` | one-screen summary: profile, modules, helper exe state |
| `/cloude help` | every subcommand with its arguments |

## Armor repair

| usage | what it does |
| --- | --- |
| `/cloude repair` | start a repair flow like the key press |
| `/cloude mode manual\|semi\|full` | switch the repair mode |
| `/cloude safety on\|off` | the double-press repair key |
| `/cloude profiling on\|off\|reset` | the learned manual-mode repair press |
| `/cloude test` | run a full flow against your real kit (diagnostic) |
| `/cloude diagnose` | cursor-only diagnostic (nothing is pressed or swapped) |

## The other modules

| usage | what it does |
| --- | --- |
| `/cloude aim` | aim assist status |
| `/cloude aim on\|off` | enable/disable (the G key does the same) |
| `/cloude aim add <player>` | never target this player |
| `/cloude aim remove <player>` | take the player off the ignore list |
| `/cloude bow` | bow helper status |
| `/cloude bow on\|off` | enable/disable |
| `/cloude bow mode fresh\|best` | switch the draw source |
| `/cloude bow reset` | forget the stored recording |
| `/cloude autotools` | AutoTools status |
| `/cloude autotools on\|off` | enable/disable |
| `/cloude autotools durability on\|off` | the toolless-block durability option |
| `/cloude qol` | input QoL status |
| `/cloude qol chat\|chests\|cinematic [on\|off]` | toggle one guard |
| `/cloude macro` | open the macro list GUI |

## Settings and logs

| usage | what it does |
| --- | --- |
| `/cloude debug on\|off` | verbose logging mirror (the log file is always complete) |
| `/cloude log` | print the mod's log file path |
| `/cloude restart` | restart the helper exe |

## Profiles

See [[Profiles]] for what a profile is and how imports work.

| usage | what it does |
| --- | --- |
| `/cloude profile` | the active profile + every available one |
| `/cloude profile list` | list all profiles |
| `/cloude profile <name>` | switch to a profile (its complete configuration is applied) |
| `/cloude profile create [name]` | create a profile with the default settings (not activated) |
| `/cloude profile clone <source> <new>` | an independent copy (not activated) |
| `/cloude profile rename <profile> <new>` | rename without changing anything else |
| `/cloude profile delete <profile>` | delete a profile (the last one is protected) |
| `/cloude profile export [name]` | export into `config/armorrepair/exports/` |
| `/cloude profile import <source> [section]` | import a profile or one section into the active profile |

Tab completion suggests subcommands, profile names and import sources - no file paths to type.

## Examples

```
/cloude profile create PvP
/cloude profile PvP                     <- switch to it
/cloude aim add Notch                   <- never aim at Notch
/cloude profile Default                 <- back to your normal settings
/cloude profile import PvP aim-assist   <- take only the aim settings from PvP
/cloude profile export                  <- export the active profile to hand to a friend
```
