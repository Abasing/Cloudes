# CloudesHelper (Rust external helper)

`native/` is the Rust crate behind the external helper exe the mod unpacks
from its jar and drives over stdin/stdout. It exists because Cloudes' exe
input mode performs every game-visible action as REAL input at the OS/window
level - the vanilla client then builds and sends every packet itself. Since
helper 5.1.0 the exe is Rust and hosts THREE isolated modules behind one
supervisor (`src/supervisor.rs`):

- the **Armor-Repair Helper Module** (`src/repair.rs`) - the protocol v4
  executor the repair, bottle-drop, diagnose and bow flows drive
  (HELLO/PING/WINRECT/MHOVER/MSAVE/MREST/MKEY/MCHORD/MBTN/MCHAR/SLEEP);
- the **AimAssist Module** (`src/aim.rs`) - `MLOOK <dx> <dy>`, a real
  SendInput relative mouse move the mod's aim assist drives per tick (the
  mod converts camera degrees into raw mouse counts with the game's own
  sensitivity formula, so the rotation is exact);
- the **AutoTools Module** (`src/autotools.rs`) - `HOTBAR <slot 1-9>`, a
  real digit-key press that selects the hotbar slot the mod's AutoTools
  module asked for (the mod decides, the exe performs - hotbar only).

A module crash is caught by the supervisor, answered as `ERR MODULE <name>`
(the pipe never desyncs) and the module is restarted from scratch - one
module crashing has no effect on the others. The contract is enforced by the
end-to-end tests in `tests/supervisor_test.rs` and `protocol_test.sh`.

The Java side lives in `src/main/java/net/zaminmc/armorrepair/helper/`
(`HelperBridge` owns the process, `NativeFlow` drives a repair flow through
it). The protocol is documented in [../docs/HELPER_PROTOCOL.md](../docs/HELPER_PROTOCOL.md).

## Building

Real Windows x64 exe (shipped in the mod jar):

    cargo build --release --target x86_64-pc-windows-gnu
    # -> target/x86_64-pc-windows-gnu/release/CloudesHelper.exe
    # copy it to src/main/resources/assets/armorrepair/native/

Any mingw-w64 toolchain works as the linker (gcc-mingw-w64 or llvm-mingw;
with llvm-mingw add `-C link-arg=-lunwind`, which its import libraries need
for the unwind symbols). The committed exe is always rebuilt from this tree
whenever the protocol changes.

Mock build for protocol tests (automatic on Linux/macOS - the Win32 layer
is cfg-gated, every would-be Win32 call is logged to stderr, and the
AR_MOCK_* env knobs model faults):

    cargo build
    cargo test
    bash protocol_test.sh

`protocol_test.sh` builds the mock, asserts every response line, the mocked
input calls, the refusal paths, the MLOOK focus/send discipline, and the
supervisor's crash isolation (DIAGCRASH <module> panics a module on
purpose; the test asserts ERR MODULE, the restart and that the other module
never noticed).

## Test hooks (mock build only)

The mock binary reads fault knobs from the environment:

- `AR_MOCK_MISS="dx dy"` - the modelled cursor lands offset, which must
  surface as `ERR MOVE` with both points;
- `AR_MOCK_RECT="l t r b"` / `AR_MOCK_ORIGIN="x y"` / `AR_MOCK_DESK="vx vy vw vh"`
  - the geometry layer (invalid rects, negative multi-monitor origins);
- `AR_MOCK_FOCUS=0` - the Minecraft window is NOT the foreground window:
  every `MBTN <b> 1` (down) and every `MLOOK` must answer `ERR FOCUS`,
  while `MBTN <b> 0` (up) still succeeds (a held button can never stay
  stuck);
- `AR_MOCK_SENDFAIL=1` - SendInput fails (`ERR SEND`).

`DIAGNORM <sx> <sy>` / `DIAGDPI <parent> <window> [readback]` are mock-only
commands that run the shared `normalizeAbsolute()` math and the `dpiPlan()`
decision; `DIAGCRASH <repair|aim>` panics the named module for the
isolation tests. The real build exposes none of these; it verifies itself
at runtime via the HELLO DPI fields and the MHOVER readback.

## Version history

- 5.0.0 - Rust rewrite. Same protocol v4 wire behavior for every existing
  command (the protocol test carries the same assertions), plus `MLOOK` for
  the aim assist and the supervisor model: the exe hosts the Armor-Repair
  Helper Module and the AimAssist Module as isolated workers; a module
  crash answers `ERR MODULE <name>` and restarts that module without
  touching the other one. Panics never reach stderr (the mod's bridge
  merges stderr into the protocol stdout - a stray print would corrupt the
  pipe).
- 4.3.0 (C) - `MBTN <L|R|M> <1|0>`: press/release a mouse button with
  SendInput. A DOWN requires the Minecraft window to be the foreground
  window (ERR FOCUS otherwise); the UP always succeeds so a held button can
  never stay stuck.
- 4.2.0 (C) - `MCHORD <modVk> <keyVk>`: hold modifier, tap key, release
  modifier - the vanilla Ctrl+Q whole-stack drop as ONE input chord.
- 4.1.x (C) - DPI awareness verified by readback, WINRECT virtual-desktop
  metrics, MHOVER arrival readback with a bounded settle poll.
- 4.0.0 (C) - MHOVER moves the cursor with SendInput (absolute, virtual
  desktop, SCREEN coordinates) instead of posting WM_MOUSEMOVE; MSAVE/MREST
  save and restore the player's cursor around a flow.
- 3.0.0 (C) - original protocol.
