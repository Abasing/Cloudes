# Armor-Repair

The core module. It repairs your armor piece by piece, the way manual repair kits on servers work - but the swaps are performed as real input and every step is verified before the next one runs.

## The three modes (`/armorrepair mode manual|semi|full`)

- **manual** (default) - press the repair key (default **Y**, twice with the double-press safety on) and the mod moves the MOST DAMAGED piece you are wearing into the repair slot (default hotbar **3**) and holds it in your hand. YOU press the macro key (default **TAB**) to run the repair, and the moment the damage drops the piece goes back on your body. The flow never sends a command in this mode - the repair is your own key press.
- **semi** - the key stages and holds the piece, then the flow sends the configured repair command (`/repair hand` by default) twice itself (the exact packet a chat Enter sends; the second send catches the race where the first repaired nothing) and wears the piece back when the damage drops.
- **full** - like semi, and the flow also starts ITSELF when your most damaged worn piece falls under `autoRepairBelow` (default 30%), with a chat hint before anything is swapped.

## Safety rules (all modes)

- The flow never moves an existing hotbar item: the repair slot is used while it is EMPTY. When it holds something, that item first moves to the last free hotbar slot and returns afterwards - and with a completely full hotbar the request is refused before anything is clicked.
- A wear-back is only reported as done when the synced view confirms BOTH sides: the piece back on your body AND the repair slot empty. A wear-back that did not land is reported as the failure it is, a timed-out watch re-equips the piece UNREPAIRED with a warning, and a recovery sweep re-equips anything a failed wear-back strands in the hotbar. You never fight without armor because a repair did not happen.
- While a packet-mode flow grabs armor your keyboard and mouse are LOCKED (`lockInputDuringFlow`, default on); Esc always bails, the lock self-releases after 15 s no matter what.

## The bottle drop

When you are calm (no flow, no fight), the mod drops the empty bottles that drunk potions leave in your hotbar - whole stacks, every bottle slot in one calm window. Potions themselves are never touched.

## Manual mode profiling

`/armorrepair profile on|off|reset` - the flow learns the delay and key of your own repair press and, when on, replays that timing on the next manual repair. Learning continues even when off; the profile is persisted in `armorrepair-profile.cfg`.

## Keys

| key | default | what it does |
| --- | --- | --- |
| repair key | Y | start a repair flow (double-press safety by default) |
| macro key | TAB | send the repair command like a chat Enter (manual mode: your own repair press; also tapped by the flow in semi/full) |

Both are rebindable under Options > Controls > Armor Repair.

## Commands

See [[Commands]] for the full `/armorrepair` syntax (`status`, `mode`, `reload`, `debug`, `log`, `profile`, `safety`, `qol`, `test`, `diagnose`...).
