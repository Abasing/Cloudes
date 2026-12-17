//! End-to-end supervisor tests: the crash-isolation contract of 5.0.0.
//!
//! A module crash (DIAGCRASH, a deliberate panic inside the module's
//! command handling) must
//!   1. be answered through the protocol (`ERR MODULE <name>`) so the pipe
//!      never desyncs,
//!   2. leave the module fully working afterwards (it is restarted from
//!      scratch),
//!   3. have NO effect on the other module (it never touched the other
//!      worker's thread, channel or state).

use std::io::{BufRead, BufReader, Write};
use std::process::{Child, Command, Stdio};

struct Helper {
    child: Child,
    stdin: std::process::ChildStdin,
    stdout: BufReader<std::process::ChildStdout>,
}

impl Helper {
    fn spawn() -> Helper {
        let mut child = Command::new(env!("CARGO_BIN_EXE_CloudesHelper"))
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .spawn()
            .expect("spawn helper");
        let stdin = child.stdin.take().expect("stdin");
        let stdout = BufReader::new(child.stdout.take().expect("stdout"));
        Helper {
            child,
            stdin,
            stdout,
        }
    }

    /// Send one line, require exactly one response line (the protocol
    /// contract the mod's bridge depends on - it blocks on one response).
    fn exchange(&mut self, line: &str) -> String {
        writeln!(self.stdin, "{}", line).expect("write command");
        self.stdin.flush().expect("flush command");
        let mut resp = String::new();
        self.stdout.read_line(&mut resp).expect("read response");
        resp.trim_end().to_string()
    }

    fn kill(mut self) {
        let _ = self.child.kill();
        let _ = self.child.wait();
    }
}

#[test]
fn protocol_sequential_contract() {
    let mut h = Helper::spawn();
    assert_eq!(h.exchange("PING"), "PONG");
    assert_eq!(h.exchange("BOGUS"), "ERR UNKNOWN");
    assert_eq!(h.exchange("MLOOK 1 1"), "OK");
    assert_eq!(h.exchange("MLOOK"), "ERR ARGS");
    assert_eq!(h.exchange("MLOOK abc 1"), "ERR ARGS");
    assert_eq!(h.exchange("MLOOK 5"), "ERR ARGS");
    h.kill();
}

#[test]
fn aim_crash_is_isolated_and_restarted() {
    let mut h = Helper::spawn();
    // the aim module works
    assert_eq!(h.exchange("MLOOK 3 -2"), "OK");
    // crash it
    assert_eq!(h.exchange("DIAGCRASH aim"), "ERR MODULE aim");
    // it is restarted and works again
    assert_eq!(h.exchange("MLOOK 1 1"), "OK");
    // the REPAIR module never noticed: every repair-module command still
    // answers exactly as before the crash
    assert_eq!(h.exchange("PING"), "PONG");
    assert_eq!(h.exchange("MHOVER 100 200"), "OK 100 200 100 200");
    assert_eq!(h.exchange("MKEY 0x52"), "OK");
    assert_eq!(h.exchange("WINRECT"), "OK 100 50 854 480 0 0 0 1920 1080");
    h.kill();
}

#[test]
fn repair_crash_is_isolated_and_restarted() {
    let mut h = Helper::spawn();
    assert_eq!(h.exchange("PING"), "PONG");
    // crash the repair module
    assert_eq!(h.exchange("DIAGCRASH repair"), "ERR MODULE repair");
    // it is restarted and works again
    assert_eq!(h.exchange("PING"), "PONG");
    assert_eq!(h.exchange("MHOVER 100 200"), "OK 100 200 100 200");
    // the AIM module never noticed: MLOOK keeps answering through the whole
    // sequence, including right after the repair crash
    assert_eq!(h.exchange("MLOOK 2 2"), "OK");
    h.kill();
}

#[test]
fn repeated_crashes_stay_isolated() {
    let mut h = Helper::spawn();
    for _ in 0..5 {
        assert_eq!(h.exchange("DIAGCRASH aim"), "ERR MODULE aim");
        assert_eq!(h.exchange("MLOOK 1 1"), "OK");
        // the other module still answers between the crashes
        assert_eq!(h.exchange("PING"), "PONG");
    }
    h.kill();
}

#[test]
fn autotools_slot_validation() {
    let mut h = Helper::spawn();
    // the valid range 1..9 answers OK (the mock's post_msg always delivers)
    for slot in 1..10 {
        assert_eq!(h.exchange(&format!("HOTBAR {}", slot)), "OK");
    }
    // everything else is ERR ARGS: out of range, garbage, missing
    assert_eq!(h.exchange("HOTBAR 0"), "ERR ARGS");
    assert_eq!(h.exchange("HOTBAR 10"), "ERR ARGS");
    assert_eq!(h.exchange("HOTBAR -3"), "ERR ARGS");
    assert_eq!(h.exchange("HOTBAR abc"), "ERR ARGS");
    assert_eq!(h.exchange("HOTBAR"), "ERR ARGS");
    // trailing tokens are tolerated like every other command
    assert_eq!(h.exchange("HOTBAR 5 extra"), "OK");
    // a repair-module command still answers (routing sanity)
    assert_eq!(h.exchange("PING"), "PONG");
    h.kill();
}

#[test]
fn autotools_crash_is_isolated_and_restarted() {
    let mut h = Helper::spawn();
    // the AutoTools module works
    assert_eq!(h.exchange("HOTBAR 3"), "OK");
    // crash it
    assert_eq!(h.exchange("DIAGCRASH autotools"), "ERR MODULE autotools");
    // it is restarted and works again
    assert_eq!(h.exchange("HOTBAR 5"), "OK");
    // NEITHER of the other two modules noticed
    assert_eq!(h.exchange("PING"), "PONG");
    assert_eq!(h.exchange("MHOVER 100 200"), "OK 100 200 100 200");
    assert_eq!(h.exchange("MLOOK 1 1"), "OK");
    h.kill();
}

#[test]
fn autotools_crash_does_not_touch_repair_or_aim() {
    let mut h = Helper::spawn();
    // interleave: a repair command, the autotools crash, an aim command,
    // another autotools command - the pipe stays in sync throughout
    assert_eq!(h.exchange("WINRECT"), "OK 100 50 854 480 0 0 0 1920 1080");
    assert_eq!(h.exchange("DIAGCRASH autotools"), "ERR MODULE autotools");
    assert_eq!(h.exchange("MLOOK 4 4"), "OK");
    assert_eq!(h.exchange("HOTBAR 9"), "OK");
    assert_eq!(h.exchange("PING"), "PONG");
    h.kill();
}

#[test]
fn quit_exits_cleanly() {
    let mut h = Helper::spawn();
    assert_eq!(h.exchange("QUIT"), "OK");
    let status = h.child.wait().expect("wait after QUIT");
    assert!(status.success());
}
