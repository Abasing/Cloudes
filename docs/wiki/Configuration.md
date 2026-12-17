# Configuration

Everything lives in `config/armorrepair.cfg` (Forge's config format, editable in any text editor or through Forge's config GUI), with two extra files: `config/armorrepair/macros.json` for the text macros and `config/armorrepair/armorrepair-profile.cfg` for the learned repair timing. `/armorrepair reload` re-reads the config without restarting.

## Category overview

### general

| setting | default | what it does |
| --- | --- | --- |
| `enabled` | true | the whole mod on/off |
| `command` | `/repair hand` | the repair command the macro key sends (semi/full modes and the macro key press) |
| `inputMode` | `exe` | `exe` = the helper performs the input (Windows); `packet` = the legacy mod-side click path |
| `stagingSlot` | 3 | the hotbar slot the flow stages the armor piece in (1-9) |
| `requireDoublePress` | true | the repair key must be pressed twice within 500 ms |
| `lockInputDuringFlow` | true | your keyboard/mouse are locked while a packet-mode flow swaps armor |
| `autoRepairBelow` | 30 | full mode starts itself when armor drops under this percent |
| `wearBackOnTimeout` | true | re-equip the piece un-repaired when the watch times out |

### timing

Small delays inside the flows (verifyDelay, stepDelay, settle, humanize jitter). Leave them alone unless a server is slow - the defaults are live-tested.

### debug

| setting | default | what it does |
| --- | --- | --- |
| `debug` | false | verbose console logging |
| `debugChat` | false | log every chat line the server sends |
| `echoToChat` | false | mirror the full flow narrative into the chat |
| `chatNotifications` | true | the minimal colored one-liners in chat |

The client-side log file (`logs/cloudes-latest.log`) is written ALWAYS, independent of `debug` - see [[Troubleshooting]].

### aimhelper

All aim assist settings (`maxDistance`, `fov`, `strength`, `smooth`, `onlyPlayers`, `onlyMobs`, `requireClick`, `helperAim`, the ignore list...). Every setting is also visible in the aim GUI (default H). The ignore list is part of this config.

### bowhelper

`enabled` (default false), `mode` (`fresh` / `best`), `bestDrawMs` (persisted recording).

### autotools

| setting | default | what it does |
| --- | --- | --- |
| `enabled` | false | AutoTools on/off (see [[AutoTools]]) |
| `emptyHandForToollessBlocks` | false | the durability option - see [[AutoTools]] |

## Text macros

`config/armorrepair/macros.json` holds the macros ([[Text-Macros]]). Edit them in the GUI (`/macro`) - the file is written atomically on every change, and a damaged file is quarantined as `macros.json.broken` instead of crashing.

## Repair profile

`config/armorrepair-profile.cfg` stores what the manual mode learned about your repair press (delay + key). `/armorrepair profile reset` clears it; see [[Armor-Repair]].
