# Bow-Helper

The bow boost replay: you draw the bow ONCE yourself, the helper records the draw duration, and while the activation key (default **Left Ctrl**) is held together with a held bow it repeats that draw for you - the helper exe presses and releases the REAL right mouse button for exactly the recorded time, at your own observed rhythm.

## Modes (`/bowhelper mode fresh|best`)

- **fresh** (default) - repeat the most recent valid manual draw of this session; every new manual recording replaces it.
- **best** - repeat the stored duration, persisted across restarts.

## Rules

- A burst is always armed by ONE manual draw: the key alone never fires anything.
- Your aim and camera are never touched - the helper only presses the right button.
- A server rejection or a changed state ends the burst cleanly; the button can never stay stuck (the release is always sent).

## Commands

`/bowhelper on|off|mode fresh|best|reset|status`.
