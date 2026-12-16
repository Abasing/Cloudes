//! The AimAssist Module (protocol v4.4, command MLOOK).
//!
//! The mod computes the exact per-tick camera correction with the SAME
//! targeting math the built-in assist always used (TargetEngine + the
//! strength/smooth factors) and converts the resulting degrees into raw
//! mouse counts with the game's own sensitivity formula. This module only
//! performs the REAL input event: a SendInput relative mouse move - the
//! vanilla client then rotates the camera exactly as it would for a
//! physical mouse, and every packet stays vanilla.
//!
//! The move lands wherever the cursor currently is, so - exactly like an
//! MBTN press - it requires the Minecraft window to BE the foreground
//! window (ERR FOCUS otherwise: an aim adjustment must never spin the
//! camera of another application the user alt-tabbed into).

use crate::sys;

pub struct AimModule;

impl AimModule {
    pub fn new() -> Self {
        AimModule
    }

    pub fn new_factory() -> Box<dyn super::supervisor::Module> {
        Box::new(AimModule)
    }
}

impl super::supervisor::Module for AimModule {
    fn handle(&mut self, line: &str) -> String {
        let mut tokens = line.split_whitespace();
        match tokens.next() {
            Some("MLOOK") => cmd_mlook(line),
            Some("DIAGCRASH") => panic!("DIAGCRASH: deliberate aim-module test crash"),
            _ => "ERR UNKNOWN".to_string(),
        }
    }
}

fn cmd_mlook(line: &str) -> String {
    // MLOOK <dx> <dy> -> OK - a real relative mouse move (raw counts).
    // ERR ARGS on a malformed line, ERR FOCUS when Minecraft is not the
    // foreground window, ERR SEND on a dead window / failed SendInput.
    let mut tokens = line.split_whitespace();
    tokens.next(); // command
    let (dx, dy) = match (tokens.next(), tokens.next()) {
        (Some(a), Some(b)) => match (a.parse::<i32>(), b.parse::<i32>()) {
            (Ok(x), Ok(y)) => (x, y),
            _ => return "ERR ARGS".to_string(),
        },
        _ => return "ERR ARGS".to_string(),
    };
    // trailing tokens are ignored - the same sscanf tolerance every other
    // protocol command has
    match sys::send_mouse_relative(dx, dy) {
        Ok(()) => "OK".to_string(),
        Err(sys::BtnError::Focus) => "ERR FOCUS".to_string(),
        Err(sys::BtnError::Send) => "ERR SEND".to_string(),
    }
}
