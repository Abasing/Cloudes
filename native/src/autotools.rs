//! The AutoTools Module (protocol 5.1.0, command HOTBAR).
//!
//! The mod decides WHICH hotbar slot fits the player's current activity
//! (the ToolSelector engine) and sends `HOTBAR <slot 1..9>`; this module
//! performs the selection as a REAL digit-key press - WM_KEYDOWN + hold +
//! WM_KEYUP posted to the Minecraft window with a proper scancode lParam,
//! exactly the MKEY path the repair flows use for the macro key. The
//! vanilla client then switches the slot itself; the mod never touches
//! the inventory and never sends a packet for the selection.
//!
//! The module is isolated behind the supervisor like the Armor-Repair
//! Helper Module and the AimAssist Module: its crash is answered
//! `ERR MODULE autotools` and it restarts from scratch - the other two
//! modules never notice.

use crate::repair::post_key;
use crate::sys;

pub struct AutoToolsModule;

impl AutoToolsModule {
    pub fn new_factory() -> Box<dyn super::supervisor::Module> {
        Box::new(AutoToolsModule)
    }
}

impl super::supervisor::Module for AutoToolsModule {
    fn handle(&mut self, line: &str) -> String {
        let mut tokens = line.split_whitespace();
        match tokens.next() {
            Some("HOTBAR") => cmd_hotbar(line),
            Some("DIAGCRASH") => panic!("DIAGCRASH: deliberate autotools-module test crash"),
            _ => "ERR UNKNOWN".to_string(),
        }
    }
}

fn cmd_hotbar(line: &str) -> String {
    // HOTBAR <slot 1..9> -> OK - the real digit-key press.
    // ERR ARGS on anything that is not a slot number 1-9, ERR SEND when
    // the key could not be delivered to the window.
    let mut tokens = line.split_whitespace();
    tokens.next(); // command
    let slot = match tokens.next() {
        Some(s) => match crate::shared::atoi(s) {
            v if v >= 1 && v <= 9 => v,
            _ => return "ERR ARGS".to_string(),
        },
        None => return "ERR ARGS".to_string(),
    };
    // trailing tokens are ignored - the same sscanf tolerance every other
    // protocol command has
    let vk: u32 = 0x30 + slot as u32; // '1' = 0x31 ... '9' = 0x39
    if post_key(vk, false) {
        // the same hold window MKEY uses (18 ms)
        sys::sleep_ms(18);
        if post_key(vk, true) {
            "OK".to_string()
        } else {
            "ERR SEND".to_string()
        }
    } else {
        "ERR SEND".to_string()
    }
}
