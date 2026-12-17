//! The Armor-Repair Helper Module - the protocol v4 executor the mod's
//! repair, bottle-drop, diagnose and bow flows drive. Ported 1:1 from the
//! C helper (native/CloudesHelper.c, retired with 5.0.0): every command,
//! refusal and response line is byte-identical.

use crate::shared::{key_lparam, normalize_absolute, rect_sane};
use crate::sys;

pub struct RepairModule {
    version: &'static str,
}

impl RepairModule {
    pub fn new() -> Self {
        RepairModule {
            version: crate::sys::HELPER_VERSION,
        }
    }

    pub fn new_factory() -> Box<dyn super::supervisor::Module> {
        Box::new(RepairModule::new())
    }
}

impl super::supervisor::Module for RepairModule {
    fn handle(&mut self, line: &str) -> String {
        let mut tokens = line.split_whitespace();
        let cmd = match tokens.next() {
            Some(c) => c,
            None => return String::new(), // blank line: no response (like the C helper)
        };
        match cmd {
            "HELLO" => self.hello(),
            "PING" => "PONG".to_string(),
            "WINRECT" => win_rect(),
            "SLEEP" => cmd_sleep(line),
            "MHOVER" => cmd_mhover(line),
            "MSAVE" => cmd_msave(),
            "MREST" => cmd_mrest(),
            "MKEY" => cmd_mkey(line),
            "MCHORD" => cmd_mchord(line),
            "MBTN" => cmd_mbtn(line),
            "MCHAR" => cmd_mchar(line),
            "DIAGCRASH" => panic!("DIAGCRASH: deliberate repair-module test crash"),
            #[cfg(not(windows))]
            "DIAGDPI" => cmd_diagdpi(line),
            #[cfg(not(windows))]
            "DIAGNORM" => cmd_diagnorm(line),
            _ => "ERR UNKNOWN".to_string(),
        }
    }
}

impl RepairModule {
    fn hello(&self) -> String {
        if sys_parent_pid() == 0 {
            return "ERR NOPID".to_string();
        }
        if !sys::find_window(sys_parent_pid()) {
            return "ERR NOWINDOW".to_string();
        }
        #[cfg(windows)]
        {
            // v4.1.0: the handshake carries the full DPI truth - the parent
            // JVM value, the helper's readback, the window's effective value
            // when the Win10 query exists, and the readback-verified match
            // flag - so the mod's log can always tell WHICH awareness levels
            // actually met
            let (pa, ha, wa, matched) = sys::dpi_fields();
            format!(
                "OK {} pA={} hA={} wA={} matched={}",
                self.version,
                pa,
                ha,
                wa,
                if matched { 1 } else { 0 }
            )
        }
        #[cfg(not(windows))]
        {
            format!("OK {}", self.version)
        }
    }
}

fn sys_parent_pid() -> u32 {
    // the parent pid lives in the sys state; the mock seeds it at init
    crate::sys::parent_pid()
}

// ---------------------------------------------------------------- WINRECT --

fn win_rect() -> String {
    // every coordinate read here runs in the Minecraft window's own
    // awareness context when that differs from the helper process default
    sys::enter_window_context();
    let read = read_win_rect_with_retry();
    let vx = sys::get_system_metrics(sys::SM_XVIRTUALSCREEN);
    let vy = sys::get_system_metrics(sys::SM_YVIRTUALSCREEN);
    let vw = sys::get_system_metrics(sys::SM_CXVIRTUALSCREEN);
    let vh = sys::get_system_metrics(sys::SM_CYVIRTUALSCREEN);
    sys::leave_window_context();
    match read {
        Ok((x, y, w, h, mini)) => {
            format!("OK {} {} {} {} {} {} {} {} {}", x, y, w, h, mini, vx, vy, vw, vh)
        }
        Err((x, y, w, h)) => {
            // the refused read goes back to the mod so a corrupted window
            // rect shows up in the mod's log verbatim
            format!("ERR RECT {} {} {} {}", x, y, w, h)
        }
    }
}

/// One GetClientRect + ClientToScreen read of the cached window. Err
/// carries the raw (possibly garbage) read - exactly what the C helper's
/// readWindowRect wrote through its out pointers before returning FALSE.
fn read_window_rect() -> Result<(i32, i32, i32, i32, i32), (i32, i32, i32, i32)> {
    let hwnd = sys::cached_hwnd();
    let rc = match sys::get_client_rect(hwnd) {
        Some(rc) => rc,
        None => return Err((0, 0, 0, 0)),
    };
    // ClientToScreen transforms the point SUPPLIED in pt - it does not
    // write the client origin into it. pt is therefore initialized with
    // the client rect's top-left (GetClientRect always reports (0,0)
    // there) so the call converts the client origin. Feeding it
    // uninitialized turned stack garbage into client origins like
    // -1091305472 next to a perfectly valid 1920x1137 client size - the
    // live 4.2.0-13 "WINRECT: ERR RECT" failures.
    let mut pt = (rc.left, rc.top);
    if !sys::client_to_screen(hwnd, &mut pt) {
        return Err((0, 0, 0, 0));
    }
    let x = pt.0 as i32;
    let y = pt.1 as i32;
    let w = (rc.right - rc.left) as i32;
    let h = (rc.bottom - rc.top) as i32;
    if w <= 0 || h <= 0 {
        return Err((x, y, w, h));
    }
    let mini = if sys::is_iconic(hwnd) { 1 } else { 0 };
    Ok((x, y, w, h, mini))
}

fn rect_ok(x: i32, y: i32, w: i32, h: i32) -> bool {
    rect_sane(
        x as i64,
        y as i64,
        w as i64,
        h as i64,
        sys::virtual_desktop(),
    )
}

/// The cached window is tried first; an implausible rect (stale/recycled
/// HWND or a DPI-desynced read) re-discovers the window once and retries,
/// mirroring how postMsg retries its PostMessage. Err carries the raw
/// (possibly garbage) read verbatim for the ERR RECT reply.
fn read_win_rect_with_retry() -> Result<(i32, i32, i32, i32, i32), (i32, i32, i32, i32)> {
    let mut last_err: Option<(i32, i32, i32, i32)> = None;
    if sys::hwnd_valid() {
        match read_window_rect() {
            Ok((x, y, w, h, mini)) => {
                if rect_ok(x, y, w, h) {
                    return Ok((x, y, w, h, mini));
                }
                last_err = Some((x, y, w, h)); // implausible: rediscover once, retry
            }
            Err(raw) => {
                if raw.2 > 0 && raw.3 > 0 {
                    // a readable but implausible rect: rediscover once, retry
                    last_err = Some(raw);
                }
            }
        }
    }
    let pid = sys_parent_pid();
    if sys::find_window(pid) {
        match read_window_rect() {
            Ok((x, y, w, h, mini)) => {
                if rect_ok(x, y, w, h) {
                    return Ok((x, y, w, h, mini));
                }
                last_err = Some((x, y, w, h));
            }
            Err(raw) => {
                if last_err.is_none() || raw.2 > 0 {
                    last_err = Some(raw);
                }
            }
        }
    }
    Err(last_err.unwrap_or((0, 0, 0, 0)))
}

// ------------------------------------------------------------------ SLEEP --

fn cmd_sleep(line: &str) -> String {
    let mut tokens = line.split_whitespace();
    tokens.next(); // command
    let mut ms: i64 = 50;
    if let Some(rest) = tokens.next() {
        ms = crate::shared::atoi(rest);
    }
    if ms < 0 {
        ms = 0;
    }
    if ms > 10000 {
        ms = 10000;
    }
    sys::sleep_ms(ms as u64);
    "OK".to_string()
}

// ----------------------------------------------------------------- MHOVER --

fn cmd_mhover(line: &str) -> String {
    let mut tokens = line.split_whitespace();
    tokens.next(); // command
    let (x, y) = match (tokens.next(), tokens.next()) {
        (Some(a), Some(b)) => match (a.parse::<i64>(), b.parse::<i64>()) {
            (Ok(x), Ok(y)) => (x, y),
            _ => return "ERR ARGS".to_string(),
        },
        _ => return "ERR ARGS".to_string(),
    };
    sys::enter_window_context();
    let readback = sys::hover_absolute(x, y);
    sys::leave_window_context();
    match readback {
        None => "ERR SEND".to_string(),
        Some((ax, ay, px, py)) => {
            if (ax - x).abs() <= 1 && (ay - y).abs() <= 1 {
                // v4.1.0: the cursor actually arrived (1 px of slack covers
                // the 0..65535 normalization rounding) - the actual +
                // physical positions go back for the mod's diagnostics
                format!("OK {} {} {} {}", ax, ay, px, py)
            } else {
                // submission succeeded but the cursor is somewhere else:
                // report BOTH points so the failure is attributable
                format!("ERR MOVE {} {} {} {}", x, y, ax, ay)
            }
        }
    }
}

// ------------------------------------------------------------- MSAVE/MREST --

fn cmd_msave() -> String {
    sys::enter_window_context();
    let pt = sys::get_cursor_pos();
    sys::leave_window_context();
    match pt {
        Some((x, y)) => {
            sys::save_cursor(x, y);
            "OK".to_string()
        }
        None => "ERR CURSOR".to_string(),
    }
}

fn cmd_mrest() -> String {
    match sys::saved_cursor() {
        None => "ERR NOSAVE".to_string(),
        Some((x, y)) => {
            // SetCursorPos is enough - this is a courtesy restore, not a
            // game-visible input. Same awareness scope as the save so the
            // coordinates round-trip in one space.
            sys::enter_window_context();
            let ok = sys::set_cursor_pos(x, y);
            sys::leave_window_context();
            if ok {
                "OK".to_string()
            } else {
                "ERR CURSOR".to_string()
            }
        }
    }
}

// ------------------------------------------------------------------- MKEY --

fn cmd_mkey(line: &str) -> String {
    let mut tokens = line.split_whitespace();
    tokens.next(); // command
    let vk_str = match tokens.next() {
        Some(v) => v,
        None => return "ERR ARGS".to_string(),
    };
    let vk = crate::shared::strtoul_base0(vk_str) as u32;
    let mut hold_ms: i64 = 18;
    if let Some(hold) = tokens.next() {
        hold_ms = crate::shared::atoi(hold);
        if hold_ms < 5 {
            hold_ms = 5;
        }
        if hold_ms > 1000 {
            hold_ms = 1000;
        }
    }
    if vk == 0 || vk > 0xFE {
        return "ERR VK".to_string();
    }
    if post_key(vk, false) {
        sys::sleep_ms(hold_ms as u64);
        if post_key(vk, true) {
            "OK".to_string()
        } else {
            "ERR SEND".to_string()
        }
    } else {
        "ERR SEND".to_string()
    }
}

// ----------------------------------------------------------------- MCHORD --

fn cmd_mchord(line: &str) -> String {
    // v4.2.0: MCHORD <modVk> <keyVk> -> OK - hold the modifier, tap the key,
    // release the modifier. The vanilla Ctrl+Q whole-stack drop as ONE real
    // input chord. The modifier stays down ~40 ms after the key's WM_KEYUP
    // so the client tick that drains the key press reads it as held. A
    // failed key post releases the modifier again - a stuck Ctrl would
    // break every later keypress.
    let mut tokens = line.split_whitespace();
    tokens.next(); // command
    let (mod_str, key_str) = match (tokens.next(), tokens.next()) {
        (Some(a), Some(b)) => (a, b),
        _ => return "ERR ARGS".to_string(),
    };
    let mod_vk = crate::shared::strtoul_base0(mod_str) as u32;
    let key_vk = crate::shared::strtoul_base0(key_str) as u32;
    if mod_vk == 0 || mod_vk > 0xFE || key_vk == 0 || key_vk > 0xFE || mod_vk == key_vk {
        return "ERR VK".to_string();
    }
    if !post_key(mod_vk, false) {
        return "ERR SEND".to_string();
    }
    sys::sleep_ms(10);
    if !post_key(key_vk, false) {
        post_key(mod_vk, true); // never leave the modifier down
        return "ERR SEND".to_string();
    }
    sys::sleep_ms(18);
    if !post_key(key_vk, true) {
        post_key(mod_vk, true); // never leave the modifier down
        return "ERR SEND".to_string();
    }
    sys::sleep_ms(40);
    if post_key(mod_vk, true) {
        "OK".to_string()
    } else {
        "ERR SEND".to_string()
    }
}

// ------------------------------------------------------------------- MBTN --

fn cmd_mbtn(line: &str) -> String {
    // v4.3.0: MBTN <L|R|M> <1|0> -> OK - press or release a mouse button
    // with SendInput. A DOWN refused by the focus check answers ERR FOCUS;
    // every other failure is ERR SEND (dead window / SendInput failure).
    let mut tokens = line.split_whitespace();
    tokens.next(); // command
    let (btn, state) = match (tokens.next(), tokens.next()) {
        (Some(a), Some(b)) => (a, b),
        _ => return "ERR ARGS".to_string(),
    };
    let (down, up) = match btn {
        b if b.len() == 1 => match b.as_bytes()[0] {
            b'L' | b'l' => (sys::MOUSEEVENTF_LEFTDOWN, sys::MOUSEEVENTF_LEFTUP),
            b'R' | b'r' => (sys::MOUSEEVENTF_RIGHTDOWN, sys::MOUSEEVENTF_RIGHTUP),
            b'M' | b'm' => (sys::MOUSEEVENTF_MIDDLEDOWN, sys::MOUSEEVENTF_MIDDLEUP),
            _ => return "ERR ARGS".to_string(),
        },
        _ => return "ERR ARGS".to_string(),
    };
    let is_down = if state.len() == 1 {
        match state.as_bytes()[0] {
            b'1' => true,
            b'0' => false,
            _ => return "ERR ARGS".to_string(),
        }
    } else {
        return "ERR ARGS".to_string();
    };
    match sys::send_mouse_button(if is_down { down } else { up }, is_down) {
        Ok(()) => "OK".to_string(),
        Err(sys::BtnError::Focus) => "ERR FOCUS".to_string(),
        Err(sys::BtnError::Send) => "ERR SEND".to_string(),
    }
}

// ------------------------------------------------------------------ MCHAR --

fn cmd_mchar(line: &str) -> String {
    // one WM_CHAR per character (minimal UTF-8 decode; command text is
    // ASCII anyway) - invalid bytes decode to '?' exactly like the C helper
    let text = match line.find(char::is_whitespace) {
        Some(i) => line[i..].trim_start_matches([' ', '\t']),
        None => "",
    };
    let mut ok = true;
    let mut chars = text.bytes().peekable();
    while let Some(b0) = chars.next() {
        let ch: u32 = if b0 & 0x80 == 0 {
            b0 as u32
        } else if b0 & 0xE0 == 0xC0 {
            match chars.peek() {
                Some(b1) if b1 & 0xC0 == 0x80 => {
                    let b1 = chars.next().unwrap();
                    (((b0 & 0x1F) as u32) << 6) | (b1 & 0x3F) as u32
                }
                _ => {
                    '?' as u32
                }
            }
        } else if b0 & 0xF0 == 0xE0 {
            let b1 = chars.peek().copied();
            let b2 = if b1.is_some() {
                let mut clone = chars.clone();
                clone.next();
                clone.next()
            } else {
                None
            };
            match (b1, b2) {
                (Some(b1), Some(b2)) if b1 & 0xC0 == 0x80 && b2 & 0xC0 == 0x80 => {
                    chars.next(); // consume b1
                    chars.next(); // consume b2
                    (((b0 & 0x0F) as u32) << 12)
                        | (((b1 & 0x3F) as u32) << 6)
                        | (b2 & 0x3F) as u32
                }
                _ => '?' as u32,
            }
        } else {
            '?' as u32
        };
        if ch == 0 {
            break;
        }
        if !sys::post_msg(sys::WM_CHAR, ch as u64, 1) {
            ok = false;
            break;
        }
    }
    if ok {
        "OK".to_string()
    } else {
        "ERR SEND".to_string()
    }
}

// ------------------------------------------------------------------ keys --

pub(crate) fn post_key(vk: u32, up: bool) -> bool {
    let scan = sys::map_virtual_key(vk);
    let lp = key_lparam(vk, up, scan) as i64;
    sys::post_msg(
        if up { sys::WM_KEYUP } else { sys::WM_KEYDOWN },
        vk as u64,
        lp,
    )
}

// ------------------------------------------- mock-only diagnostic commands --

#[cfg(not(windows))]
fn cmd_diagdpi(line: &str) -> String {
    // mock-only: run the REAL dpiPlan decision over explicit
    // parent/window/readback values and print the verdict
    let mut tokens = line.split_whitespace();
    tokens.next(); // command
    let parent = tokens
        .next()
        .and_then(|v| v.parse::<i32>().ok())
        .unwrap_or(i32::MIN);
    let window = tokens.next().and_then(|v| v.parse::<i32>().ok());
    let (parent, window) = match window {
        Some(w) => (parent, w),
        None => return "ERR ARGS".to_string(),
    };
    let after = tokens.next().and_then(|v| v.parse::<i32>().ok());
    let (target, verifiable) = crate::shared::dpi_plan(parent, window);
    let readback = after.unwrap_or(target);
    let matched = crate::shared::dpi_matched(target, verifiable, readback);
    format!(
        "PLAN target={} verifiable={} readback={} matched={}",
        target,
        if verifiable { 1 } else { 0 },
        readback,
        if matched { 1 } else { 0 }
    )
}

#[cfg(not(windows))]
fn cmd_diagnorm(line: &str) -> String {
    // mock-only: expose the shared SendInput normalization math
    let mut tokens = line.split_whitespace();
    tokens.next(); // command
    match (tokens.next(), tokens.next()) {
        (Some(a), Some(b)) => match (a.parse::<i64>(), b.parse::<i64>()) {
            (Ok(sx), Ok(sy)) => match normalize_absolute(sx, sy, sys::virtual_desktop()) {
                Some((nx, ny)) => format!("N {} {}", nx, ny),
                None => "ERR RANGE".to_string(),
            },
            _ => "ERR ARGS".to_string(),
        },
        _ => "ERR ARGS".to_string(),
    }
}
