//! The platform layer: every OS touch the helper makes, in one place.
//!
//! `cfg(windows)` compiles the REAL Win32 implementation (user32/kernel32/
//! shcore, resolved dynamically so the helper still runs on Win7). Anything
//! else compiles the MOCK: no window system at all, every would-be call
//! logged to stderr (the protocol test greps them) and the AR_MOCK_* env
//! knobs modelling faults - the exact discipline the C helper's
//! `-DHELPER_MOCK` build used.
//!
//! State lives in one global guarded by a mutex - the C helper kept plain
//! globals (g_hwnd, g_savedCursor, ...); the supervisor serializes commands,
//! so the mutex is contention-free and both modules see the same state.

#[cfg(windows)]
mod imp {
    // ============================================================== REAL ==
    use crate::shared::{dpi_matched, dpi_plan, Desktop};
    use std::sync::atomic::{AtomicBool, Ordering};
    use std::sync::Mutex;

    pub const HELPER_VERSION: &str = "5.0.0";

    pub const WM_KEYDOWN: u32 = 256;
    pub const WM_KEYUP: u32 = 257;
    pub const WM_CHAR: u32 = 258;

    pub const MOUSEEVENTF_MOVE: u32 = 0x0001;
    pub const MOUSEEVENTF_LEFTDOWN: u32 = 0x0002;
    pub const MOUSEEVENTF_LEFTUP: u32 = 0x0004;
    pub const MOUSEEVENTF_RIGHTDOWN: u32 = 0x0008;
    pub const MOUSEEVENTF_RIGHTUP: u32 = 0x0010;
    pub const MOUSEEVENTF_MIDDLEDOWN: u32 = 0x0020;
    pub const MOUSEEVENTF_MIDDLEUP: u32 = 0x0040;
    pub const MOUSEEVENTF_ABSOLUTE: u32 = 0x8000;
    pub const MOUSEEVENTF_VIRTUALDESK: u32 = 0x4000;

    pub const SM_XVIRTUALSCREEN: i32 = 76;
    pub const SM_YVIRTUALSCREEN: i32 = 77;
    pub const SM_CXVIRTUALSCREEN: i32 = 78;
    pub const SM_CYVIRTUALSCREEN: i32 = 79;

    type Bool = i32;
    type Dword = u32;
    type Uint = u32;
    type Long = i32;
    type Handle = isize;
    pub type Hwnd = isize;

    #[repr(C)]
    struct Point {
        x: Long,
        y: Long,
    }

    #[repr(C)]
    struct Rect {
        left: Long,
        top: Long,
        right: Long,
        bottom: Long,
    }

    #[repr(C)]
    #[derive(Clone, Copy)]
    struct MouseInput {
        dx: Long,
        dy: Long,
        mouse_data: Dword,
        dw_flags: Dword,
        time: Dword,
        extra_info: usize,
    }

    #[repr(C)]
    union InputUnion {
        mi: MouseInput,
        pad: [u8; 40],
    }

    #[repr(C)]
    struct Input {
        kind: Dword,
        u: InputUnion,
    }

    const INPUT_MOUSE: Dword = 0;

    extern "system" {
        fn PostMessageW(hwnd: Hwnd, msg: Uint, wp: usize, lp: isize) -> Bool;
        fn EnumWindows(cb: unsafe extern "system" fn(Hwnd, isize) -> Bool, lp: isize) -> Bool;
        fn GetWindowThreadProcessId(hwnd: Hwnd, pid: *mut Dword) -> Dword;
        fn IsWindowVisible(hwnd: Hwnd) -> Bool;
        fn GetClassNameA(hwnd: Hwnd, buf: *mut u8, max: i32) -> i32;
        fn GetClientRect(hwnd: Hwnd, rc: *mut Rect) -> Bool;
        fn ClientToScreen(hwnd: Hwnd, pt: *mut Point) -> Bool;
        fn IsIconic(hwnd: Hwnd) -> Bool;
        fn IsWindow(hwnd: Hwnd) -> Bool;
        fn GetSystemMetrics(index: i32) -> i32;
        fn MapVirtualKeyW(vk: Uint, map: Uint) -> Uint;
        fn GetCursorPos(pt: *mut Point) -> Bool;
        fn GetPhysicalCursorPos(pt: *mut Point) -> Bool;
        fn SetCursorPos(x: i32, y: i32) -> Bool;
        fn SendInput(count: Uint, inputs: *const Input, size: i32) -> Uint;
        fn GetForegroundWindow() -> Hwnd;
        fn SetProcessDPIAware() -> Bool;
        // NOTE: GetProcessDPIAware is resolved dynamically below - the
        // llvm-mingw import libraries do not carry it, and dynamic
        // resolution also keeps the Vista+ fallback shape of the C helper.
        fn GetModuleHandleA(name: *const u8) -> Handle;
        fn LoadLibraryA(name: *const u8) -> Handle;
        fn GetProcAddress(module: Handle, name: *const u8) -> Handle;
        fn OpenProcess(access: Dword, inherit: Bool, pid: Dword) -> Handle;
        fn CloseHandle(h: Handle) -> Bool;
        fn WaitForSingleObject(h: Handle, ms: Dword) -> Dword;
        fn GetCurrentProcess() -> Handle;
        fn GetTickCount() -> Dword;
        fn Sleep(ms: Dword);
        fn SetErrorMode(mode: Uint) -> Uint;
        fn ExitProcess(code: Uint) -> !;
    }

    const SYNCHRONIZE: Dword = 0x0010_0000;
    const PROCESS_QUERY_LIMITED_INFORMATION: Dword = 0x1000;
    const SEM_FAILCRITICALERRORS: Uint = 0x0001;
    const MAPVK_VK_TO_VSC_EX: Uint = 4;

    // ---- v4.1.0 DPI-awareness module (dynamically resolved, Win7-safe) ----

    #[derive(Clone, Copy)]
    struct DpiApis {
        get_process_dpi_awareness: Handle,
        set_process_dpi_awareness: Handle,
        get_window_dpi_awareness_context: Handle,
        get_awareness_from_dpi_awareness_context: Handle,
        set_thread_dpi_awareness_context: Handle,
    }

    type GetProcessDpiAwareness_t = unsafe extern "system" fn(Handle, *mut i32) -> Long;
    type SetProcessDpiAwareness_t = unsafe extern "system" fn(i32) -> Long;
    type GetWindowDpiCtx_t = unsafe extern "system" fn(Hwnd) -> Handle;
    type AwarenessFromCtx_t = unsafe extern "system" fn(Handle) -> i32;
    type SetThreadDpiCtx_t = unsafe extern "system" fn(Handle) -> Handle;

    struct DpiState {
        apis: Option<DpiApis>,
        parent_awareness: i32,
        helper_awareness: i32,
        window_awareness: i32,
        matched: bool,
        window_ctx: Handle,
        prev_thread_ctx: Handle,
        in_window_ctx: bool,
    }

    impl Default for DpiState {
        fn default() -> Self {
            DpiState {
                apis: None,
                parent_awareness: -1,
                helper_awareness: -1,
                window_awareness: -1,
                matched: false,
                window_ctx: 0,
                prev_thread_ctx: 0,
                in_window_ctx: false,
            }
        }
    }

    fn proc_addr(module: Handle, name: &str) -> Handle {
        if module == 0 {
            return 0;
        }
        let mut name = name.as_bytes().to_vec();
        name.push(0);
        unsafe { GetProcAddress(module, name.as_ptr()) }
    }

    /// GetProcessDPIAware (Vista+), resolved at startup. 0 = unavailable.
    static GET_PROCESS_DPI_AWARE: std::sync::OnceLock<usize> = std::sync::OnceLock::new();

    fn get_process_dpi_aware_fn() -> usize {
        *GET_PROCESS_DPI_AWARE.get_or_init(|| {
            let u32_ = unsafe { GetModuleHandleA(b"user32.dll\0".as_ptr()) };
            proc_addr(u32_, "GetProcessDPIAware") as usize
        })
    }

type GetProcessDPIAware_t = unsafe extern "system" fn() -> Bool;

    fn resolve_dpi_apis() -> Option<DpiApis> {
        unsafe {
            let mut sh = GetModuleHandleA(b"shcore.dll\0".as_ptr());
            if sh == 0 {
                sh = LoadLibraryA(b"shcore.dll\0".as_ptr()); // stays loaded: the pointers must remain valid
            }
            let u32_ = GetModuleHandleA(b"user32.dll\0".as_ptr());
            if sh == 0 && u32_ == 0 {
                return None;
            }
            Some(DpiApis {
                get_process_dpi_awareness: if sh != 0 {
                    proc_addr(sh, "GetProcessDpiAwareness")
                } else {
                    0
                },
                set_process_dpi_awareness: if sh != 0 {
                    proc_addr(sh, "SetProcessDpiAwareness")
                } else {
                    0
                },
                get_window_dpi_awareness_context: proc_addr(u32_, "GetWindowDpiAwarenessContext"),
                get_awareness_from_dpi_awareness_context: proc_addr(
                    u32_,
                    "GetAwarenessFromDpiAwarenessContext",
                ),
                set_thread_dpi_awareness_context: proc_addr(u32_, "SetThreadDpiAwarenessContext"),
            })
        }
    }

    /// Read a process' awareness: 0/1/2, or -1 when it cannot be determined.
    unsafe fn query_process_awareness(apis: &Option<DpiApis>, process: Handle) -> i32 {
        if let Some(a) = apis {
            if a.get_process_dpi_awareness != 0 {
                let mut value: i32 = -1;
                let f: GetProcessDpiAwareness_t =
                    std::mem::transmute(a.get_process_dpi_awareness);
                if f(process, &mut value) == 0 && (0..=2).contains(&value) {
                    return value;
                }
                return -1;
            }
        }
        // pre-Win8.1: GetProcessDPIAware (Vista+) sees only the CALLING
        // process and only 0/1 exist there
        if process == 0 || process == GetCurrentProcess() {
            let addr = get_process_dpi_aware_fn();
            if addr != 0 {
                let f: GetProcessDPIAware_t = std::mem::transmute(addr);
                return if f() != 0 { 1 } else { 0 };
            }
            return -1;
        }
        -1
    }

    /// Request an awareness with the API that can actually express it.
    /// target 2 without shcore (pre-Win8.1) falls back to SetProcessDPIAware()
    /// - a DOCUMENTED downgrade to system awareness, and the readback below
    /// will report the truth instead of pretending the per-monitor request
    /// worked. target 0 cannot be set (awareness cannot be un-set).
    unsafe fn apply_awareness(apis: &Option<DpiApis>, target: i32) {
        if target == 1 {
            SetProcessDPIAware();
        } else if target == 2 {
            if let Some(a) = apis {
                if a.set_process_dpi_awareness != 0 {
                    let f: SetProcessDpiAwareness_t =
                        std::mem::transmute(a.set_process_dpi_awareness);
                    f(2 /* PROCESS_PER_MONITOR_DPI_AWARE */);
                    return;
                }
            }
            SetProcessDPIAware(); // downgrade - readback decides the verdict
        }
    }

    /// The window's effective awareness: 0/1/2, or -1 unsupported/unknown.
    unsafe fn query_window_awareness(apis: &Option<DpiApis>, hwnd: Hwnd) -> i32 {
        if let Some(a) = apis {
            if a.get_window_dpi_awareness_context != 0
                && a.get_awareness_from_dpi_awareness_context != 0
            {
                let get: GetWindowDpiCtx_t =
                    std::mem::transmute(a.get_window_dpi_awareness_context);
                let from: AwarenessFromCtx_t =
                    std::mem::transmute(a.get_awareness_from_dpi_awareness_context);
                let ctx = get(hwnd);
                if ctx != 0 {
                    let value = from(ctx);
                    return if (0..=2).contains(&value) { value } else { -1 };
                }
            }
        }
        -1
    }

    // ------------------------------------------------------------- state --

    struct State {
        hwnd: Hwnd,
        parent_pid: u32,
        saved: Option<(i64, i64)>,
        dpi: DpiState,
    }

    static STATE: Mutex<Option<State>> = Mutex::new(None);
    static KNOWN_WINDOW: AtomicBool = AtomicBool::new(false);

    fn with<R>(f: impl FnOnce(&mut State) -> R) -> R {
        let mut guard = STATE.lock().unwrap_or_else(|e| e.into_inner());
        let st = guard.get_or_insert_with(|| State {
            hwnd: 0,
            parent_pid: 0,
            saved: None,
            dpi: DpiState::default(),
        });
        f(st)
    }

    pub fn init(parent_pid: u32) {
        unsafe { SetErrorMode(SEM_FAILCRITICALERRORS) };
        with(|st| {
            st.parent_pid = parent_pid;
            st.dpi.apis = resolve_dpi_apis();
        });
        if parent_pid != 0 {
            // the helper must never outlive Minecraft: watch the parent
            // process handle and exit the moment it is signaled
            let h = unsafe { OpenProcess(SYNCHRONIZE, 0, parent_pid) };
            if h == 0 {
                std::process::exit(0); // the parent is already gone
            }
            std::thread::Builder::new()
                .name("parent-watcher".into())
                .spawn(move || unsafe {
                    WaitForSingleObject(h, 0xFFFF_FFFF);
                    CloseHandle(h);
                    ExitProcess(0);
                })
                .ok();
            // v4.1.0: match the Minecraft window's pixel space BEFORE any
            // DPI-dependent geometry work happens (the verified,
            // readback-backed selection - a descriptive mismatch is reported
            // through the HELLO diagnostic, never silently claimed as success)
            unsafe {
                dpi_init(parent_pid);
            }
        }
    }

    unsafe fn dpi_init(parent_pid: u32) {
        let apis = with(|st| st.dpi.apis);
        let parent = if parent_pid != 0 {
            let ph = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, parent_pid);
            if ph != 0 {
                let a = query_process_awareness(&apis, ph);
                CloseHandle(ph);
                a
            } else {
                -1
            }
        } else {
            -1
        };
        // the window does not reliably exist yet at startup; the window
        // context is captured at HELLO and re-captured on every rediscovery
        let (target, verifiable) = dpi_plan(parent, -1);
        apply_awareness(&apis, target);
        let helper = query_process_awareness(&apis, GetCurrentProcess());
        let matched = dpi_matched(target, verifiable, helper);
        with(|st| {
            st.dpi.parent_awareness = parent;
            st.dpi.helper_awareness = helper;
            st.dpi.matched = matched;
        });
    }

    pub fn parent_pid() -> u32 {
        with(|st| st.parent_pid)
    }

    pub fn hwnd_valid() -> bool {
        KNOWN_WINDOW.load(Ordering::Relaxed)
            && with(|st| st.hwnd != 0 && unsafe { IsWindow(st.hwnd) } != 0)
    }

    struct EnumCtx {
        pid: Dword,
        best: Hwnd,
        best_area: i64,
        lwjgl: Hwnd,
    }

    /// PANIC-FREE by contract: a panic here would abort the process
    /// (unwinding out of an extern "system" callback). Only plain calls,
    /// no allocation, no unwraps.
    unsafe extern "system" fn enum_proc(hwnd: Hwnd, lp: isize) -> Bool {
        let ctx = &mut *(lp as *mut EnumCtx);
        let mut pid: Dword = 0;
        GetWindowThreadProcessId(hwnd, &mut pid);
        if pid != ctx.pid || IsWindowVisible(hwnd) == 0 {
            return 1;
        }
        let mut cls = [0u8; 64];
        let n = GetClassNameA(hwnd, cls.as_mut_ptr(), 64);
        let cls = if n > 0 {
            core::str::from_utf8(&cls[..n as usize]).unwrap_or("")
        } else {
            ""
        };
        if cls == "LWJGL" && ctx.lwjgl == 0 {
            ctx.lwjgl = hwnd;
            return 1; // exact hit - nothing else to collect
        }
        // fallback candidates: skip console / IME helper windows
        if cls == "ConsoleWindowClass" || cls == "IME" || cls == "MSCTFIME UI" {
            return 1;
        }
        let mut rc = Rect {
            left: 0,
            top: 0,
            right: 0,
            bottom: 0,
        };
        if GetClientRect(hwnd, &mut rc) == 0 {
            return 1;
        }
        let area = (rc.right - rc.left) as i64 * (rc.bottom - rc.top) as i64;
        if area > ctx.best_area {
            ctx.best_area = area;
            ctx.best = hwnd;
        }
        1
    }

    /// Find the Minecraft window belonging to the parent JVM process.
    pub fn find_window(pid: u32) -> bool {
        let mut ctx = EnumCtx {
            pid,
            best: 0,
            best_area: 0,
            lwjgl: 0,
        };
        unsafe {
            EnumWindows(enum_proc, &mut ctx as *mut EnumCtx as isize);
        }
        let found = if ctx.lwjgl != 0 { ctx.lwjgl } else { ctx.best };
        with(|st| st.hwnd = found);
        KNOWN_WINDOW.store(found != 0, Ordering::Relaxed);
        if found != 0 {
            update_window_awareness(); // the context travels with the window
        }
        found != 0
    }

    /// The cached Minecraft window (0 when none is cached yet).
    pub fn cached_hwnd() -> Hwnd {
        with(|st| st.hwnd)
    }

    pub fn get_foreground() -> Hwnd {
        unsafe { GetForegroundWindow() }
    }

    pub fn is_foreground_minecraft() -> bool {
        let fg = unsafe { GetForegroundWindow() };
        fg != 0 && fg == with(|st| st.hwnd)
    }

    /// Post one message into the Minecraft window's queue. If the cached
    /// window died (recreated by a fullscreen toggle), it is re-discovered
    /// once and the post retried.
    pub fn post_msg(msg: u32, wp: u64, lp: i64) -> bool {
        let pid = with(|st| st.parent_pid);
        if !hwnd_valid() && !find_window(pid) {
            return false;
        }
        let hwnd = with(|st| st.hwnd);
        unsafe {
            if PostMessageW(hwnd, msg, wp as usize, lp as isize) != 0 {
                return true;
            }
            if find_window(pid) {
                let hwnd = with(|st| st.hwnd);
                if PostMessageW(hwnd, msg, wp as usize, lp as isize) != 0 {
                    return true;
                }
            }
        }
        false
    }

    pub fn get_system_metrics(index: i32) -> i32 {
        unsafe { GetSystemMetrics(index) }
    }

    pub fn virtual_desktop() -> Desktop {
        (
            get_system_metrics(SM_XVIRTUALSCREEN),
            get_system_metrics(SM_YVIRTUALSCREEN),
            get_system_metrics(SM_CXVIRTUALSCREEN),
            get_system_metrics(SM_CYVIRTUALSCREEN),
        )
    }

    pub fn map_virtual_key(vk: u32) -> u32 {
        unsafe { MapVirtualKeyW(vk, MAPVK_VK_TO_VSC_EX) }
    }

    #[derive(Clone, Copy)]
    pub struct ClientRect {
        pub left: i64,
        pub top: i64,
        pub right: i64,
        pub bottom: i64,
    }

    pub fn get_client_rect(h: Hwnd) -> Option<ClientRect> {
        let mut rc = Rect {
            left: 0,
            top: 0,
            right: 0,
            bottom: 0,
        };
        if unsafe { GetClientRect(h, &mut rc) } != 0 {
            Some(ClientRect {
                left: rc.left as i64,
                top: rc.top as i64,
                right: rc.right as i64,
                bottom: rc.bottom as i64,
            })
        } else {
            None
        }
    }

    pub fn client_to_screen(h: Hwnd, pt: &mut (i64, i64)) -> bool {
        let mut p = Point {
            x: pt.0 as Long,
            y: pt.1 as Long,
        };
        if unsafe { ClientToScreen(h, &mut p) } != 0 {
            pt.0 = p.x as i64;
            pt.1 = p.y as i64;
            true
        } else {
            false
        }
    }

    pub fn is_iconic(h: Hwnd) -> bool {
        unsafe { IsIconic(h) != 0 }
    }

    /// v4: move the cursor to SCREEN coordinates with a REAL input event
    /// (SendInput, absolute, over the whole virtual desktop so multi-monitor
    /// setups work). Refuses anything off the desktop.
    ///
    /// v4.1.0/4.1.1: a successful SendInput() SUBMISSION is not proof the
    /// cursor arrived - the readback (GetCursorPos, the caller's awareness
    /// space + GetPhysicalCursorPos, never virtualized) polls a bounded
    /// settle window instead of sampling exactly once (SendInput only QUEUES
    /// the event); a genuinely stuck cursor still fails the arrival check.
    pub fn hover_absolute(sx: i64, sy: i64) -> Option<(i64, i64, i64, i64)> {
        let pid = with(|st| st.parent_pid);
        if !hwnd_valid() && !find_window(pid) {
            return None;
        }
        let (nx, ny) = crate::shared::normalize_absolute(sx, sy, virtual_desktop())?;
        let input = Input {
            kind: INPUT_MOUSE,
            u: InputUnion {
                mi: MouseInput {
                    dx: nx as Long,
                    dy: ny as Long,
                    mouse_data: 0,
                    dw_flags: MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE | MOUSEEVENTF_VIRTUALDESK,
                    time: 0,
                    extra_info: 0,
                },
            },
        };
        unsafe {
            if SendInput(1, &input, std::mem::size_of::<Input>() as i32) != 1 {
                return None; // exactly one event
            }
            let deadline = (GetTickCount() as u64).wrapping_add(60);
            let mut actual = Point { x: -1, y: -1 };
            let mut physical = Point { x: -1, y: -1 };
            loop {
                GetCursorPos(&mut actual);
                GetPhysicalCursorPos(&mut physical);
                let arrived =
                    (actual.x as i64 - sx).abs() <= 1 && (actual.y as i64 - sy).abs() <= 1;
                if arrived || (GetTickCount() as u64) >= deadline {
                    return Some((
                        actual.x as i64,
                        actual.y as i64,
                        physical.x as i64,
                        physical.y as i64,
                    ));
                }
                Sleep(2);
            }
        }
    }

    pub fn get_cursor_pos() -> Option<(i64, i64)> {
        let mut pt = Point { x: 0, y: 0 };
        if unsafe { GetCursorPos(&mut pt) } != 0 {
            Some((pt.x as i64, pt.y as i64))
        } else {
            None
        }
    }

    pub fn set_cursor_pos(x: i64, y: i64) -> bool {
        unsafe { SetCursorPos(x as i32, y as i32) != 0 }
    }

    pub fn save_cursor(x: i64, y: i64) {
        with(|st| st.saved = Some((x, y)));
    }

    pub fn saved_cursor() -> Option<(i64, i64)> {
        with(|st| st.saved)
    }

    pub enum BtnError {
        Focus,
        Send,
    }

    /// v4.3.0: press or release a mouse button with SendInput - the same
    /// REAL input channel the cursor move uses. The injected BUTTON event is
    /// delivered to the window UNDER THE CURSOR, so a DOWN requires the
    /// Minecraft window to BE the foreground window (a click must never land
    /// in another application the user alt-tabbed into); the UP skips that
    /// check ON PURPOSE so a held button can never stay stuck.
    pub fn send_mouse_button(flags: u32, is_down: bool) -> Result<(), BtnError> {
        let pid = with(|st| st.parent_pid);
        if !hwnd_valid() && !find_window(pid) {
            return Err(BtnError::Send);
        }
        if is_down && !is_foreground_minecraft() {
            return Err(BtnError::Focus);
        }
        let input = Input {
            kind: INPUT_MOUSE,
            u: InputUnion {
                mi: MouseInput {
                    dx: 0,
                    dy: 0,
                    mouse_data: 0,
                    dw_flags: flags,
                    time: 0,
                    extra_info: 0,
                },
            },
        };
        unsafe {
            if SendInput(1, &input, std::mem::size_of::<Input>() as i32) == 1 {
                Ok(())
            } else {
                Err(BtnError::Send)
            }
        }
    }

    /// v4.4 AimAssist Module: a REAL relative mouse move (SendInput,
    /// MOUSEEVENTF_MOVE, raw counts). LWJGL2's grabbed mouse reads these
    /// deltas through WM_INPUT raw input, which Windows passes through
    /// unaccelerated - the mod converts degrees to counts with the game's
    /// own sensitivity formula, so the rotation is exact. Like a button
    /// DOWN, the move lands wherever the cursor currently is - it must
    /// never spin another application's camera, so the Minecraft window
    /// must BE the foreground window.
    pub fn send_mouse_relative(dx: i32, dy: i32) -> Result<(), BtnError> {
        let pid = with(|st| st.parent_pid);
        if !hwnd_valid() && !find_window(pid) {
            return Err(BtnError::Send);
        }
        if !is_foreground_minecraft() {
            return Err(BtnError::Focus);
        }
        let input = Input {
            kind: INPUT_MOUSE,
            u: InputUnion {
                mi: MouseInput {
                    dx,
                    dy,
                    mouse_data: 0,
                    dw_flags: MOUSEEVENTF_MOVE,
                    time: 0,
                    extra_info: 0,
                },
            },
        };
        unsafe {
            if SendInput(1, &input, std::mem::size_of::<Input>() as i32) == 1 {
                Ok(())
            } else {
                Err(BtnError::Send)
            }
        }
    }

    // ---------------------------------------------------- DPI contexts --

    /// Scope EVERY coordinate operation to the Minecraft window's own
    /// awareness context when it differs from the helper's process default.
    /// No-op when the queries are unsupported (pre-1607) or contexts agree -
    /// the operations then run in the process context, which the init step
    /// aligned with the window anyway.
    pub fn enter_window_context() {
        with(|st| {
            st.dpi.in_window_ctx = false;
            if st.dpi.window_ctx == 0 {
                return;
            }
            if let Some(a) = &st.dpi.apis {
                if a.set_thread_dpi_awareness_context != 0 {
                    unsafe {
                        let f: SetThreadDpiCtx_t =
                            std::mem::transmute(a.set_thread_dpi_awareness_context);
                        st.dpi.prev_thread_ctx = f(st.dpi.window_ctx);
                        if st.dpi.prev_thread_ctx != 0 {
                            st.dpi.in_window_ctx = true;
                        }
                    }
                }
            }
        });
    }

    pub fn leave_window_context() {
        with(|st| {
            if st.dpi.in_window_ctx && st.dpi.prev_thread_ctx != 0 {
                if let Some(a) = &st.dpi.apis {
                    if a.set_thread_dpi_awareness_context != 0 {
                        unsafe {
                            let f: SetThreadDpiCtx_t =
                                std::mem::transmute(a.set_thread_dpi_awareness_context);
                            f(st.dpi.prev_thread_ctx);
                        }
                    }
                }
            }
            st.dpi.in_window_ctx = false;
        });
    }

    /// Capture the window context + effective awareness (HELLO / rediscovery).
    fn update_window_awareness() {
        let apis = with(|st| st.dpi.apis);
        let hwnd = with(|st| st.hwnd);
        if hwnd == 0 {
            with(|st| {
                st.dpi.window_awareness = -1;
                st.dpi.window_ctx = 0;
            });
            return;
        }
        let awareness = unsafe { query_window_awareness(&apis, hwnd) };
        let ctx = if let Some(a) = &apis {
            if a.get_window_dpi_awareness_context != 0 {
                unsafe {
                    let get: GetWindowDpiCtx_t =
                        std::mem::transmute(a.get_window_dpi_awareness_context);
                    get(hwnd)
                }
            } else {
                0
            }
        } else {
            0
        };
        with(|st| {
            st.dpi.window_awareness = awareness;
            st.dpi.window_ctx = ctx;
        });
    }

    /// The verbatim HELLO DPI diagnostic fields (pA, hA, wA, matched).
    pub fn dpi_fields() -> (i32, i32, i32, bool) {
        with(|st| {
            (
                st.dpi.parent_awareness,
                st.dpi.helper_awareness,
                st.dpi.window_awareness,
                st.dpi.matched,
            )
        })
    }

    pub fn sleep_ms(ms: u64) {
        unsafe {
            Sleep(ms as u32);
        }
    }
}

// ------------------------------------------------------------- mock build --

#[cfg(not(windows))]
mod imp {
    // ============================================================== MOCK ==
    use crate::shared::Desktop;
    use std::sync::atomic::{AtomicBool, Ordering};
    use std::sync::Mutex;

    pub const HELPER_VERSION: &str = "5.0.0-mock";

    pub const WM_KEYDOWN: u32 = 256;
    pub const WM_KEYUP: u32 = 257;
    pub const WM_CHAR: u32 = 258;

    pub const MOUSEEVENTF_LEFTDOWN: u32 = 0x0002;
    pub const MOUSEEVENTF_LEFTUP: u32 = 0x0004;
    pub const MOUSEEVENTF_RIGHTDOWN: u32 = 0x0008;
    pub const MOUSEEVENTF_RIGHTUP: u32 = 0x0010;
    pub const MOUSEEVENTF_MIDDLEDOWN: u32 = 0x0020;
    pub const MOUSEEVENTF_MIDDLEUP: u32 = 0x0040;

    pub const SM_XVIRTUALSCREEN: i32 = 76;
    pub const SM_YVIRTUALSCREEN: i32 = 77;
    pub const SM_CXVIRTUALSCREEN: i32 = 78;
    pub const SM_CYVIRTUALSCREEN: i32 = 79;

    pub type Hwnd = isize;

    #[derive(Clone, Copy)]
    pub struct Rect {
        pub left: i64,
        pub top: i64,
        pub right: i64,
        pub bottom: i64,
    }

    pub struct State {
        hwnd: Hwnd,
        parent_pid: u32,
        cursor: (i64, i64),
        saved: Option<(i64, i64)>,
        // fault knobs (protocol_test.sh sets them per run):
        //   AR_MOCK_MISS="dx dy"      the cursor lands offset - ERR MOVE
        //   AR_MOCK_RECT="l t r b"    GetClientRect reports this
        //   AR_MOCK_ORIGIN="x y"      the client origin on screen
        //   AR_MOCK_DESK="vx vy vw vh" the virtual desktop metrics
        //   AR_MOCK_FOCUS=0           MC window NOT foreground
        //   AR_MOCK_SENDFAIL=1        SendInput fails (ERR SEND)
        miss: (i64, i64),
        rect: Rect,
        origin: (i64, i64),
        desk: Desktop,
        foreground: bool,
        send_fail: bool,
    }

    impl Default for State {
        fn default() -> Self {
            let rect = env_quad("AR_MOCK_RECT").unwrap_or((0, 0, 854, 480));
            let desk64 = env_quad("AR_MOCK_DESK").unwrap_or((0, 0, 1920, 1080));
            let desk: Desktop = (desk64.0 as i32, desk64.1 as i32, desk64.2 as i32, desk64.3 as i32);
            State {
                hwnd: 0x1234,
                parent_pid: 4242,
                cursor: (111, 222),
                saved: None,
                miss: env_pair("AR_MOCK_MISS").unwrap_or((0, 0)),
                rect: Rect {
                    left: rect.0,
                    top: rect.1,
                    right: rect.2,
                    bottom: rect.3,
                },
                origin: env_pair("AR_MOCK_ORIGIN").unwrap_or((100, 50)),
                desk,
                foreground: std::env::var("AR_MOCK_FOCUS")
                    .ok()
                    .map(|v| v != "0")
                    .unwrap_or(true),
                send_fail: std::env::var("AR_MOCK_SENDFAIL")
                    .ok()
                    .map(|v| v == "1")
                    .unwrap_or(false),
            }
        }
    }

    fn env_pair(name: &str) -> Option<(i64, i64)> {
        let v = std::env::var(name).ok()?;
        let mut it = v.split_whitespace();
        let x = it.next()?.parse::<i64>().ok()?;
        let y = it.next()?.parse::<i64>().ok()?;
        Some((x, y))
    }

    fn env_quad(name: &str) -> Option<(i64, i64, i64, i64)> {
        let v = std::env::var(name).ok()?;
        let mut it = v.split_whitespace();
        let a = it.next()?.parse::<i64>().ok()?;
        let b = it.next()?.parse::<i64>().ok()?;
        let c = it.next()?.parse::<i64>().ok()?;
        let d = it.next()?.parse::<i64>().ok()?;
        Some((a, b, c, d))
    }

    static STATE: Mutex<Option<State>> = Mutex::new(None);
    static KNOWN_WINDOW: AtomicBool = AtomicBool::new(true);

    fn with<R>(f: impl FnOnce(&mut State) -> R) -> R {
        let mut guard = STATE.lock().unwrap_or_else(|e| e.into_inner());
        let st = guard.get_or_insert_with(State::default);
        f(st)
    }

    pub fn init(_parent_pid: u32) {
        // the mock never parses argv / discovers a window
    }

    pub fn parent_pid() -> u32 {
        with(|st| st.parent_pid)
    }

    pub fn hwnd_valid() -> bool {
        KNOWN_WINDOW.load(Ordering::Relaxed) && with(|st| st.hwnd != 0)
    }

    pub fn find_window(_pid: u32) -> bool {
        KNOWN_WINDOW.store(true, Ordering::Relaxed);
        with(|st| st.hwnd = 0x1234);
        true
    }

    pub fn cached_hwnd() -> Hwnd {
        with(|st| st.hwnd)
    }

    pub fn get_foreground() -> Hwnd {
        with(|st| if st.foreground { st.hwnd } else { 0x9999 })
    }

    pub fn is_foreground_minecraft() -> bool {
        with(|st| st.foreground)
    }

    /// every posted message is logged to stderr for the protocol tests
    pub fn post_msg(msg: u32, wp: u64, lp: i64) -> bool {
        if !hwnd_valid() {
            return false;
        }
        eprintln!("POST msg={} wp={} lp={}", msg, wp, lp);
        true
    }

    pub fn get_system_metrics(index: i32) -> i32 {
        with(|st| match index {
            SM_XVIRTUALSCREEN => st.desk.0,
            SM_YVIRTUALSCREEN => st.desk.1,
            SM_CXVIRTUALSCREEN => st.desk.2,
            SM_CYVIRTUALSCREEN => st.desk.3,
            _ => 0,
        })
    }

    pub fn virtual_desktop() -> Desktop {
        (
            get_system_metrics(SM_XVIRTUALSCREEN),
            get_system_metrics(SM_YVIRTUALSCREEN),
            get_system_metrics(SM_CXVIRTUALSCREEN),
            get_system_metrics(SM_CYVIRTUALSCREEN),
        )
    }

    pub fn map_virtual_key(vk: u32) -> u32 {
        // the mock's vkToScan: arrows are "extended", enter 0x1C, else the vk
        if (0x25..=0x28).contains(&vk) {
            0xE047 + (vk - 0x25)
        } else if vk == 0x0D {
            0x1C
        } else {
            vk
        }
    }

    pub fn get_client_rect(_h: Hwnd) -> Option<Rect> {
        with(|st| {
            Some(Rect {
                left: st.rect.left,
                top: st.rect.top,
                right: st.rect.right,
                bottom: st.rect.bottom,
            })
        })
    }

    /// ClientToScreen transforms the point SUPPLIED - it does not write the
    /// client origin. A point that is not the freshly-read client origin
    /// (mock GetClientRect always reports left/top (0,0)) is stack garbage -
    /// exactly the uninitialized-POINT bug behind the live 4.2.0-13
    /// "WINRECT: ERR RECT -1091305472" failures. The mock trips loudly.
    pub fn client_to_screen(_h: Hwnd, pt: &mut (i64, i64)) -> bool {
        if pt.0 != 0 || pt.1 != 0 {
            eprintln!("CLIENTTOSCREEN uninitialized pt {} {}", pt.0, pt.1);
        }
        with(|st| {
            pt.0 += st.origin.0;
            pt.1 += st.origin.1;
        });
        true
    }

    pub fn is_iconic(_h: Hwnd) -> bool {
        false
    }

    /// v4 input layer: SendInput + cursor readback, modelled with the fault
    /// knobs. The requested point is normalized through the SHARED
    /// normalize_absolute() (the real math, compiled into this build too)
    /// and the modelled cursor lands exactly on it - unless AR_MOCK_MISS
    /// offsets the arrival, which must surface as ERR MOVE.
    pub fn hover_absolute(sx: i64, sy: i64) -> Option<(i64, i64, i64, i64)> {
        if crate::shared::normalize_absolute(sx, sy, virtual_desktop()).is_none() {
            return None;
        }
        eprintln!("SENDINPUT move screen {} {}", sx, sy);
        let (mx, my) = with(|st| {
            st.cursor = (sx + st.miss.0, sy + st.miss.1);
            st.cursor
        });
        Some((mx, my, mx, my))
    }

    pub fn get_cursor_pos() -> Option<(i64, i64)> {
        Some(with(|st| st.cursor))
    }

    pub fn set_cursor_pos(x: i64, y: i64) -> bool {
        eprintln!("SETCURSORPOS {} {}", x, y);
        with(|st| st.cursor = (x, y));
        true
    }

    pub fn save_cursor(x: i64, y: i64) {
        with(|st| st.saved = Some((x, y)));
    }

    pub fn saved_cursor() -> Option<(i64, i64)> {
        with(|st| st.saved)
    }

    pub enum BtnError {
        Focus,
        Send,
    }

    /// v4.3.0 mouse-button injection model. AR_MOCK_FOCUS=0 models the user
    /// alt-tabbing away (every DOWN must answer ERR FOCUS, the UP still
    /// succeeds so a held button can never stay stuck);
    /// AR_MOCK_SENDFAIL=1 models a failed SendInput (ERR SEND).
    pub fn send_mouse_button(flags: u32, is_down: bool) -> Result<(), BtnError> {
        let name = if flags == MOUSEEVENTF_RIGHTDOWN || flags == MOUSEEVENTF_RIGHTUP {
            "R"
        } else if flags == MOUSEEVENTF_MIDDLEDOWN || flags == MOUSEEVENTF_MIDDLEUP {
            "M"
        } else {
            "L"
        };
        if with(|st| st.send_fail) {
            return Err(BtnError::Send);
        }
        if is_down && !is_foreground_minecraft() {
            return Err(BtnError::Focus);
        }
        eprintln!("SENDINPUT btn={} {}", name, if is_down { "down" } else { "up" });
        Ok(())
    }

    /// v4.4 AimAssist Module: a REAL relative mouse move (SendInput,
    /// MOUSEEVENTF_MOVE). Like a button DOWN, the move lands wherever the
    /// cursor currently is - it must never spin another application's
    /// camera, so the Minecraft window must BE the foreground window.
    pub fn send_mouse_relative(dx: i32, dy: i32) -> Result<(), BtnError> {
        if with(|st| st.send_fail) {
            return Err(BtnError::Send);
        }
        if !is_foreground_minecraft() {
            return Err(BtnError::Focus);
        }
        eprintln!("SENDINPUT rel {} {}", dx, dy);
        Ok(())
    }

    // The DPI module has nothing to switch in the mock; both are no-ops.
    pub fn enter_window_context() {}
    pub fn leave_window_context() {}
    pub fn dpi_fields() -> (i32, i32, i32, bool) {
        (-1, -1, -1, false)
    }

    pub fn sleep_ms(ms: u64) {
        std::thread::sleep(std::time::Duration::from_millis(ms));
    }
}

pub use imp::*;
