# Input-QoL

Three small input guards, all on by default, all switchable in `armorrepair.cfg` (category `qol`) and at runtime with `/armorrepair qol`:

- **doubleTapChat** - chat opens on the SECOND press of T within a short window. A single accidental T press mid-fight opens nothing. The slash key, command links and every other chat-open source are untouched.
- **doubleTapChests** - chests, trapped chests and ender chests open on the SECOND right-click within the window. An accidental right-click while PvPing can never expose the chest inventory. Sneak-clicks (placing blocks against a chest) keep working on the first click, and holding the button never sneaks an open through.
- **blockCinematic** - the cinematic (smooth) camera is forced back off the moment anything turns it on - the F8-style toggle and other mods included. Turn the config off when you actually want the cinematic camera.

All three read vanilla state and cancel vanilla events - no packets of their own, nothing the server can see.
