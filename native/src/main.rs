//! CloudesHelper - the external helper exe of the Cloudes mod (the mod
//! formerly shipped the C ArmorRepairHelper; 5.0.0 is the Rust rewrite with
//! the AimAssist and AutoTools as further isolated modules).
//!
//! LIFECYCLE (the helper must never outlive Minecraft):
//!   - argv[1] is the Minecraft JVM process id; a watcher thread waits on
//!     the process handle and exits as soon as it is gone;
//!   - stdin/stdout are pipes to the JVM: when the JVM dies the pipes
//!     close, the line reader ends and the helper exits;
//!   - the mod sends QUIT / destroys the process on its own shutdown hook.
//!
//! PROTOCOL: one command per line on stdin, one response line on stdout
//! (see docs/HELPER_PROTOCOL.md). The supervisor routes each line to its
//! owning module (Armor-Repair Helper Module / AimAssist Module) and keeps
//! the response contract intact through module crashes.
//!
//! stderr is part of the mod-side pipe (the bridge merges it into stdout),
//! so the REAL build must never print to it - panics are answered through
//! the protocol instead (ERR MODULE). Only the mock build logs to stderr
//! (the protocol test greps those lines).

mod aim;
mod autotools;
mod repair;
mod shared;
mod supervisor;
mod sys;

fn main() {
    #[cfg(windows)]
    {
        // stderr is merged into the protocol stdout by the mod's bridge -
        // a panic message would corrupt the pipe. Panics surface through
        // the protocol (ERR MODULE) instead; stderr stays silent.
        std::panic::set_hook(Box::new(|_| {}));
    }

    let mut args = std::env::args();
    let _ = args.next(); // the exe name
    let parent_pid: u32 = args.next().and_then(|s| s.parse().ok()).unwrap_or(0);

    sys::init(parent_pid);
    supervisor::run();
}
