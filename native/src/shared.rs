//! The pure shared layer of the helper - the exact math the C helper carried
//! in its shared section, ported 1:1 and unit-tested directly (`cargo test`)
//! as well as through the mock protocol commands (DIAGNORM / DIAGDPI).
//!
//! No platform types, no syscalls: both builds (Windows and mock) compile
//! this unchanged, which is what makes the protocol test exercise the REAL
//! math.

/// The virtual desktop metrics as GetSystemMetrics(SM_X/YVIRTUALSCREEN,
/// SM_CX/CYVIRTUALSCREEN) report them: x, y, w, h.
pub type Desktop = (i32, i32, i32, i32);

/// Screen point -> SendInput MOUSEEVENTF_ABSOLUTE|MOUSEEVENTF_VIRTUALDESK
/// 0..65535 normalization over the virtual desktop. Negative virtual-desktop
/// origins (left/above the primary monitor) and multi-monitor layouts are
/// handled by anchoring on the origin, not by clamping. Returns None for
/// points off the virtual desktop - the helper never wanders the cursor
/// off-screen.
pub fn normalize_absolute(sx: i64, sy: i64, desk: Desktop) -> Option<(i64, i64)> {
    let (vx, vy, vw, vh) = desk;
    if vw <= 0 || vh <= 0 {
        return None;
    }
    if sx < vx as i64
        || sy < vy as i64
        || sx >= vx as i64 + vw as i64
        || sy >= vy as i64 + vh as i64
    {
        return None;
    }
    let fx = (sx - vx as i64) as f64 * 65535.0 / (vw as f64 - 1.0);
    let fy = (sy - vy as i64) as f64 * 65535.0 / (vh as f64 - 1.0);
    Some((round_half_away(fx), round_half_away(fy)))
}

/// The C helper's rounding: `(long)(fx >= 0 ? fx + 0.5 : fx - 0.5)` - half
/// away from zero, truncated (as-cast truncates toward zero).
fn round_half_away(f: f64) -> i64 {
    if f >= 0.0 {
        (f + 0.5) as i64
    } else {
        (f - 0.5) as i64
    }
}

/// THE DPI DECISION - pure, unit-tested through DIAGDPI. Given the parent
/// JVM's awareness and (when the Win10 query exists) the Minecraft window's
/// EFFECTIVE awareness, decide:
///   - target: what awareness the helper must live in. The window wins when
///     its query is supported - the window can legally carry its own context
///     and the coordinates must line up with the WINDOW. Otherwise the
///     parent process value is the best available proxy. -1 everywhere
///     (query impossible): assume unaware - the 1.8.9 JVM default.
///   - verifiable: whether a readback can actually verify the target
///     (0/1/2 can; -1 cannot). matched = verifiable && readback == target is
///     computed by the caller - a called-but-ignored setter is NEVER a match.
pub fn dpi_plan(parent: i32, window: i32) -> (i32, bool) {
    let mut target = if window >= 0 { window } else { parent };
    if target < 0 {
        target = 0; // nothing queryable: match the unaware default
    }
    (target, target == 0 || target == 1 || target == 2)
}

/// The HELLO matched verdict: the target must be verifiable and the
/// READBACK must equal it - a setter that was called but ignored is never
/// a match.
pub fn dpi_matched(plan_target: i32, verifiable: bool, readback: i32) -> bool {
    verifiable && plan_target >= 0 && readback == plan_target
}

/// A client rect a real window can produce: the client origin sits on (or a
/// little around) the virtual desktop and the size fits inside it. The live
/// 4.1.0 / 4.2.0-13 runs showed client origins like -1091305472 (stack
/// garbage fed to ClientToScreen); this check stays the last line of
/// defense - a stale/recycled HWND or a DPI-desynced read must never drive
/// a cursor move.
pub fn rect_sane(x: i64, y: i64, w: i64, h: i64, desk: Desktop) -> bool {
    let (vx, vy, vw, vh) = desk;
    if vw <= 0 || vh <= 0 {
        return false;
    }
    if w <= 0 || h <= 0 || w > vw as i64 || h > vh as i64 {
        return false;
    }
    x >= vx as i64 - 128
        && y >= vy as i64 - 128
        && x <= vx as i64 + vw as i64
        && y <= vy as i64 + vh as i64
}

/// scancode for a virtual key, keeping the extended (0xE0) prefix. The mock
/// models the few keys the tests press (arrows as "extended", enter); the
/// real build asks MapVirtualKeyW(MAPVK_VK_TO_VSC_EX).
pub fn is_extended_scan(scan: u32) -> bool {
    (scan & 0xE000) != 0
}

/// lParam for a key message with a proper scancode. LWJGL2 maps the posted
/// VIRTUAL KEY (wParam) to the LWJGL keycode; the scancode feeds the L/R
/// disambiguation and the extended flag, and the lParam state bits (30/31)
/// keep the down/up dedup filter of LWJGL's keyboard fed correctly.
pub fn key_lparam(vk: u32, up: bool, scan: u32) -> usize {
    let mut lp: usize = 1usize /* repeat count */
        | (((scan & 0xFF) as usize) << 16);
    if is_extended_scan(scan) {
        lp |= 0x0100_0000; // extended key
    }
    if up {
        lp |= 0xC000_0000; // bit30 previous down, bit31 transition
    }
    let _ = vk;
    lp
}

/// C strtoul(..., base 0) semantics: optional whitespace/sign, 0x hex,
/// leading-0 octal, else decimal; stops at the first invalid digit.
pub fn strtoul_base0(s: &str) -> u64 {
    let s = s.trim_start();
    let (neg, rest) = match s.strip_prefix('-') {
        Some(r) => (true, r),
        None => (false, s.strip_prefix('+').unwrap_or(s)),
    };
    let digits: &str = if let Some(r) = rest.strip_prefix("0x").or(rest.strip_prefix("0X")) {
        r
    } else if rest.len() > 1 && rest.starts_with('0') {
        &rest[1..]
    } else {
        rest
    };
    let radix = if rest.len() > 1 && rest.starts_with('0') && !rest.starts_with("0x") && !rest.starts_with("0X") {
        8
    } else if rest.starts_with("0x") || rest.starts_with("0X") {
        16
    } else {
        10
    };
    let mut value: u64 = 0;
    for c in digits.chars() {
        match c.to_digit(radix) {
            Some(d) => value = value.saturating_mul(radix as u64).saturating_add(d as u64),
            None => break,
        }
    }
    if neg {
        value.wrapping_neg()
    } else {
        value
    }
}

/// C atoi semantics: leading whitespace, optional sign, decimal digits
/// until the first non-digit; anything else parses as 0.
pub fn atoi(s: &str) -> i64 {
    let s = s.trim_start();
    let bytes = s.as_bytes();
    let mut i = 0;
    let neg = if bytes.first() == Some(&b'-') {
        i = 1;
        true
    } else {
        if bytes.first() == Some(&b'+') {
            i = 1;
        }
        false
    };
    let mut value: i64 = 0;
    while i < bytes.len() && bytes[i].is_ascii_digit() {
        value = value
            .saturating_mul(10)
            .saturating_add((bytes[i] - b'0') as i64);
        i += 1;
    }
    if neg {
        -value
    } else {
        value
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const DESK: Desktop = (0, 0, 1920, 1080);

    #[test]
    fn normalize_corners() {
        assert_eq!(normalize_absolute(0, 0, DESK), Some((0, 0)));
        assert_eq!(normalize_absolute(1919, 1079, DESK), Some((65535, 65535)));
        assert_eq!(normalize_absolute(960, 540, DESK), Some((32785, 32798)));
    }

    #[test]
    fn normalize_off_desktop_refused() {
        assert_eq!(normalize_absolute(-1, 540, DESK), None);
        assert_eq!(normalize_absolute(1920, 540, DESK), None);
        assert_eq!(normalize_absolute(960, -1, DESK), None);
        assert_eq!(normalize_absolute(960, 1080, DESK), None);
    }

    #[test]
    fn normalize_negative_origin_anchors() {
        let desk: Desktop = (-1920, 0, 3840, 1080);
        assert_eq!(normalize_absolute(-1920, 0, desk), Some((0, 0)));
        assert_eq!(normalize_absolute(-960, 540, desk), Some((16388, 32798)));
        assert_eq!(normalize_absolute(-1921, 540, desk), None);
    }

    #[test]
    fn degenerate_desktop_refused() {
        assert_eq!(normalize_absolute(0, 0, (0, 0, 0, 1080)), None);
        assert_eq!(normalize_absolute(0, 0, (0, 0, 1920, 0)), None);
    }

    #[test]
    fn dpi_plan_cases() {
        // (parent, window) -> (target, verifiable)
        assert_eq!(dpi_plan(0, -1), (0, true));
        assert_eq!(dpi_plan(1, -1), (1, true));
        assert_eq!(dpi_plan(2, -1), (2, true));
        assert_eq!(dpi_plan(-1, -1), (0, true));
        // the window's effective awareness wins over the process default
        assert_eq!(dpi_plan(2, 0), (0, true));
        assert_eq!(dpi_plan(0, 1), (1, true));
        assert_eq!(dpi_plan(1, 2), (2, true));
    }

    #[test]
    fn dpi_matched_never_lies() {
        // setter called but the readback says otherwise: NOT a match
        assert!(!dpi_matched(2, true, 1));
        assert!(!dpi_matched(1, true, 0));
        assert!(!dpi_matched(0, true, 2));
        assert!(dpi_matched(2, true, 2));
        assert!(!dpi_matched(-1, false, -1));
    }

    #[test]
    fn rect_sane_cases() {
        assert!(rect_sane(100, 50, 854, 480, DESK));
        assert!(!rect_sane(100, 50, 0, 480, DESK));
        assert!(!rect_sane(100, 50, 854, 0, DESK));
        assert!(!rect_sane(100, 50, 4000, 5000, DESK));
        assert!(!rect_sane(-3200, 40, 854, 480, DESK));
        assert!(rect_sane(-3200, 40, 854, 480, (-3840, 0, 7680, 1080)));
    }

    #[test]
    fn key_lparam_bits() {
        // 'R': vk 0x52, scancode 0x13 (mock vkToScan: vk itself)
        let down = key_lparam(0x52, false, 0x13);
        let up = key_lparam(0x52, true, 0x13);
        assert_eq!(down & 0xFF, 1); // repeat count
        assert_eq!((down >> 16) & 0xFF, 0x13);
        assert_eq!(down & 0xC000_0000, 0); // down: previous up, transition to down
        assert_eq!(up & 0xC000_0000, 0xC000_0000); // up: previous down, transition
        // extended key (arrow): bit 24 set from the 0xE000 scancode prefix
        let ext = key_lparam(0x25, false, 0xE047);
        assert_eq!(ext & 0x0100_0000, 0x0100_0000);
        assert_eq!((ext >> 16) & 0xFF, 0x47); // scancode truncated to 8 bits
    }

    #[test]
    fn strtoul_semantics() {
        assert_eq!(strtoul_base0("0x52"), 0x52);
        assert_eq!(strtoul_base0("82"), 82);
        assert_eq!(strtoul_base0("010"), 8); // octal
        assert_eq!(strtoul_base0("0x999"), 0x999);
        assert_eq!(strtoul_base0("12abc"), 12); // stops at the first bad digit
        assert_eq!(strtoul_base0("zzz"), 0);
        assert_eq!(strtoul_base0(""), 0);
        assert_eq!(strtoul_base0("0"), 0);
    }

    #[test]
    fn atoi_semantics() {
        assert_eq!(atoi("18"), 18);
        assert_eq!(atoi("12abc"), 12);
        assert_eq!(atoi("abc"), 0);
        assert_eq!(atoi("-5"), -5);
        assert_eq!(atoi(""), 0);
    }
}
