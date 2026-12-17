//! The supervisor: routes every protocol line to its owning module and
//! guarantees the one-line-in / one-response-out contract the mod's bridge
//! depends on, even when a module crashes.
//!
//! Isolation model (the 5.0.0 requirement):
//!   - each module runs on its OWN worker thread with its OWN state; a
//!     module never holds a lock the other one needs;
//!   - a Rust panic inside a module's command handling is caught
//!     (catch_unwind), answered as `ERR MODULE <name>` - the pipe stays in
//!     sync - and the module is recreated from scratch (a fresh worker with
//!     fresh state, i.e. a restart);
//!   - the OTHER module's worker is never involved: its state, its channel
//!     and its next command are untouched, so one module crashing has no
//!     effect on the other;
//!   - a worker that dies entirely (a panic that escaped catch_unwind) is
//!     rebuilt and the lost command re-dispatched - still one response for
//!     one line;
//!   - a worker that HANGS (a wedged syscall) hits the response budget -
//!     the supervisor then abandons it, rebuilds it and answers NOTHING for
//!     that line, which is exactly what a hung C helper did: the mod's own
//!     2.5 s timeout declares the helper dead, kills the process and starts
//!     a fresh one. The response budget (15 s) is far above every
//!     legitimate command (SLEEP clamps at 10 s).

use crate::aim::AimModule;
use crate::autotools::AutoToolsModule;
use crate::repair::RepairModule;
use std::io::{BufRead, Write};
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::mpsc::{channel, Receiver, RecvTimeoutError, Sender};
use std::thread::JoinHandle;
use std::time::{Duration, Instant};

pub trait Module: Send {
    fn handle(&mut self, line: &str) -> String;
}

/// Every command the mod legitimately spends more than a few ms on is
/// bounded: SLEEP clamps at 10000, MKEY holdMs at 1000, MCHORD ~70 ms,
/// MHOVER settle window 60 ms. 15 s leaves headroom on all of them.
const RESPONSE_BUDGET: Duration = Duration::from_secs(15);

struct Job {
    seq: u64,
    line: String,
}

struct Worker {
    name: &'static str,
    tx: Sender<Job>,
    handle: JoinHandle<()>,
    make: fn() -> Box<dyn Module>,
    out_tx: Sender<(u64, String)>,
}

impl Worker {
    fn spawn(
        name: &'static str,
        make: fn() -> Box<dyn Module>,
        out_tx: &Sender<(u64, String)>,
    ) -> Worker {
        let (tx, rx) = channel::<Job>();
        let out = out_tx.clone();
        let handle = std::thread::Builder::new()
            .name(format!("CloudesHelper-{}", name))
            .spawn(move || {
                let mut module = make();
                while let Ok(job) = rx.recv() {
                    let resp =
                        match catch_unwind(AssertUnwindSafe(|| module.handle(&job.line))) {
                            Ok(resp) => resp,
                            Err(_) => {
                                // the module crashed: recreate it from
                                // scratch (fresh state = a restart) and
                                // answer through the protocol so the pipe
                                // never desyncs and the other module keeps
                                // running untouched
                                module = make();
                                format!("ERR MODULE {}", name)
                            }
                        };
                    if out.send((job.seq, resp)).is_err() {
                        break; // the supervisor is gone
                    }
                }
            })
            .expect("worker thread spawn");
        Worker {
            name,
            tx,
            handle,
            make,
            out_tx: out_tx.clone(),
        }
    }

    /// Rebuild the worker from scratch: a fresh thread with a fresh module
    /// state. Dropping the old sender closes the old inbox, so a merely
    /// slow old worker exits after its current job; one wedged inside a
    /// syscall is abandoned (its eventual response carries a stale seq and
    /// is dropped by the supervisor). The JoinHandle is dropped, not joined
    /// - joining would block behind a hung worker.
    fn rebuild(&mut self) {
        let fresh = Worker::spawn(self.name, self.make, &self.out_tx);
        self.tx = fresh.tx;
        self.handle = fresh.handle;
    }
}

/// Route a line to its owning module. Everything the repair flows and the
/// diagnostics use goes to the repair module (unknown commands too - it owns
/// the ERR UNKNOWN response, byte-identical to the C helper); the aim
/// module owns MLOOK; the AutoTools module owns HOTBAR. DIAGCRASH <module>
/// targets a module for the crash-isolation tests.
fn routes_to_aim(line: &str) -> bool {
    let mut tokens = line.split_whitespace();
    match tokens.next() {
        Some("MLOOK") => true,
        Some("DIAGCRASH") => tokens.next() == Some("aim"),
        _ => false,
    }
}

fn routes_to_autotools(line: &str) -> bool {
    let mut tokens = line.split_whitespace();
    match tokens.next() {
        Some("HOTBAR") => true,
        Some("DIAGCRASH") => tokens.next() == Some("autotools"),
        _ => false,
    }
}

pub fn run() {
    let (out_tx, out_rx) = channel::<(u64, String)>();
    // the supervisor keeps one response sender alive for the whole session,
    // so a worker restart can never disconnect the response channel
    let keepalive = out_tx.clone();

    let mut repair = Worker::spawn("repair", RepairModule::new_factory, &out_tx);
    let mut aim = Worker::spawn("aim", AimModule::new_factory, &out_tx);
    let mut autotools = Worker::spawn("autotools", AutoToolsModule::new_factory, &out_tx);
    drop(out_tx); // only keepalive + the workers hold senders now

    let stdin = std::io::stdin();
    let stdout = std::io::stdout();
    let mut out = stdout.lock();
    let mut seq: u64 = 0;

    for line in stdin.lock().lines() {
        let line = match line {
            Ok(l) => l,
            Err(_) => break, // stdin EOF / error: the JVM is gone - exit
        };
        let line = line.trim().to_string();
        if line.is_empty() {
            continue; // blank line: no response (like the C helper)
        }
        if line == "QUIT" {
            let _ = writeln!(out, "OK");
            let _ = out.flush();
            break;
        }
        seq += 1;
        if routes_to_aim(&line) {
            dispatch(&mut aim, seq, &line, &out_rx, &mut out);
        } else if routes_to_autotools(&line) {
            dispatch(&mut autotools, seq, &line, &out_rx, &mut out);
        } else {
            dispatch(&mut repair, seq, &line, &out_rx, &mut out);
        }
    }
    // graceful shutdown: run() returns and the process exits (the workers
    // die with it), exactly like the C helper's main-loop exit on QUIT/EOF.
    drop(keepalive);
}

fn dispatch(
    worker: &mut Worker,
    seq: u64,
    line: &str,
    out_rx: &Receiver<(u64, String)>,
    out: &mut impl Write,
) {
    for _attempt in 0..2 {
        if worker.tx.send(Job { seq, line: line.to_string() }).is_err() {
            // the worker thread died entirely (a panic that escaped
            // catch_unwind): rebuild and re-dispatch - still one response
            // for one line
            worker.rebuild();
            continue;
        }
        let deadline = Instant::now() + RESPONSE_BUDGET;
        loop {
            let now = Instant::now();
            if now >= deadline {
                break;
            }
            match out_rx.recv_timeout(deadline - now) {
                Ok((s, resp)) if s == seq => {
                    let _ = writeln!(out, "{}", resp);
                    let _ = out.flush();
                    return;
                }
                Ok((_, _)) => continue, // stale response from an abandoned job
                Err(RecvTimeoutError::Timeout) => break,
                Err(RecvTimeoutError::Disconnected) => {
                    // every response sender is gone: rebuild and retry once
                    worker.rebuild();
                    break;
                }
            }
        }
        // The worker hung past the response budget (or the channel broke
        // twice). Abandon it, rebuild fresh, and answer NOTHING for this
        // line - a hung helper was silent, and the mod's own timeout kills
        // and respawns the process. The next line gets the fresh worker.
        worker.rebuild();
        return;
    }
}
