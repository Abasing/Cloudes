# Profiles

A profile is the complete configuration of the mod: every module's enabled state, every setting of every module (armor repair, aim assist, bow helper, AutoTools, input QoL), your macros, the macro engine switch, the learned repair press and the settings-screen keybind. The mod **always runs on an active profile** - there is no setting that lives outside one.

## Where they live

```
config/armorrepair/
├── profiles/
│   ├── Default.json
│   └── PvP.json
├── exports/
│   └── PvP-20261217-183000.json
└── profile-manager.json          <- only the active profile's name
```

Each profile file is a small JSON document with the profile's name, the mod id and a schema version, plus every setting. Files are written atomically (a half-written file can never become a profile) and validated before anything is applied: a damaged file is quarantined as `.corrupted-<timestamp>` instead of being overwritten, and a profile written by a NEWER Cloudes version is refused instead of misread. Settings keys from a newer version that an older one does not know ride along untouched, so switching versions does not eat settings.

## What each command does

| command | behavior |
| --- | --- |
| `/cloude profile` | shows the active profile and every available one |
| `/cloude profile <name>` | switches: the current settings are saved first, then the destination profile's **complete** configuration is applied. If its file cannot be loaded, you stay where you were |
| `/cloude profile create [name]` | creates a profile with the mod's **default** settings. It is NOT activated - the current profile stays active. Without a name a free one is generated |
| `/cloude profile clone <source> <new>` | an independent copy: editing the clone never changes the source and the other way round |
| `/cloude profile rename <profile> <new>` | renames the file and keeps every setting; the active reference follows when the renamed profile is active |
| `/cloude profile delete <profile>` | deletes a profile. The last remaining profile cannot be deleted (the mod always runs on one); deleting the active profile activates another one |
| `/cloude profile export [name]` | copies a profile (default: the active one) into `exports/` under a timestamped name - never overwriting an earlier export |
| `/cloude profile import <source> [section]` | imports into the **active** profile - see below |

Profile names: 1-32 characters, start with a letter or digit, then letters, digits, spaces, `-`, `_`, `(`, `)`. Names are case-insensitive (`pvp` and `PvP` are the same profile).

## Selective imports

`/cloude profile import <source> [section]` copies configuration from another profile (or an exported file) into the **active** profile. The active profile does not change; importing without a section takes everything; importing a section overwrites ONLY that section - everything else in your active profile stays exactly as it is.

| section | what it carries |
| --- | --- |
| `macros` | the macro definitions (chords, messages, autoSend) |
| `options` | every other module's options: the armor repair settings, bow helper, AutoTools, input QoL and the learned repair press |
| `aim-assist` | the complete aim assist configuration: enabled state, strength, cone, smoothness, the ignore list |
| `macro-settings` | the global macro engine switch |
| `general-settings` | the mod-wide settings: the master switch, the settings-screen keybind, chat and logging options |

The source is validated before anything is applied - if the import fails for any reason, the active profile is completely unchanged.

Sources can be an existing profile name or a file in `exports/` (tab completion suggests both), so a friend's exported `PvP-20261217-183000.json` drops into your `exports/` folder and imports with `/cloude profile import PvP-20261217-183000 aim-assist`.

## Recovery

- A damaged profile file is kept (renamed to `.corrupted-<timestamp>`) and the settings are rebuilt - one chat line tells you when that happened.
- The active-profile reference can never dangle: if the recorded profile is missing, another existing profile activates.
- The old `armorrepair.cfg`-era files are left in place untouched by the migration, so a pre-profile backup of your settings always exists.
