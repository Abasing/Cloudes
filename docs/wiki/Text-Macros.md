# Text-Macros

Multiple text macros, each bound to a chord of **1-5 keys** held together. The system follows the design of The 5zig Mod's text macros, rebuilt for Cloudes (the 5zig project is GPL-3 and this mod is MIT, so the behavior was reimplemented, not copied).

## Making one

1. `/macro` opens the list GUI.
2. **Add** creates an entry and opens the editor.
3. Type the message, click **Press keys...** and press the chord (up to five keys, held however you like - they are collected, sorted and de-duplicated).
4. **Auto send** decides what happens when the chord fires:
   - **ON** - the message is sent immediately, through the exact packet a chat Enter produces (commands starting with `/` work like typed commands).
   - **OFF** - the message is placed un-sent into the chat field, ready to edit and send yourself.
5. **Done** saves. An entry with no keys or no message is dropped on Done and Cancel automatically.

In game (no screen open) the chord fires once while ALL its keys are held; releasing any key re-arms it, so a held chord never floods the chat.

## Placeholders

These are replaced at fire time:

| placeholder | becomes |
| --- | --- |
| `${username}` | your player name |
| `${uuid}` | your account UUID |
| `${uuid-stripped}` | the UUID without dashes |
| `${time-min}` | the current time, HH:mm |
| `${time-sec}` | the current time, HH:mm:ss |
| `${server-ip}` | the server address you are on (host part) |
| `${server-port}` | the server port (default 25565) |

(The 5zig server-plugin placeholders `${server-lobby}` / `${server-gamemode}` are not ported - they need 5zig's own server integration.)

## Rules worth knowing

- Macros fire only in game with no screen open - a chord pressed into a chat field or inventory does nothing.
- While a repair flow runs, macros stay quiet: a macro's send could abort a running flow's verification, so the module stands down.
- Everything is saved to `config/armorrepair/macros.json` on every change (atomically). A damaged file is quarantined as `macros.json.broken` and the mod starts with an empty list instead of crashing.
- The repair macro key (default TAB, the repair flow's own key) is not part of this system - see [[Armor-Repair]].

## Commands

`/macro` (GUI), `/macro list` (chat list).
