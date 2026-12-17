package net.zaminmc.armorrepair.helper;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;

import net.zaminmc.armorrepair.ManualProfile;
import net.zaminmc.armorrepair.profile.ProfileIo;
import net.zaminmc.armorrepair.profile.ProfileManager;
import net.zaminmc.armorrepair.RepairBrain;
import net.zaminmc.armorrepair.aim.AimMouseMath;
import net.zaminmc.armorrepair.aim.TargetEngine;
import net.zaminmc.armorrepair.autotools.Activity;
import net.zaminmc.armorrepair.autotools.BlockKind;
import net.zaminmc.armorrepair.autotools.ToolSelector;
import net.zaminmc.armorrepair.autotools.ToolSpec;
import net.zaminmc.armorrepair.bow.BowHelper;
import net.zaminmc.armorrepair.bow.BowPort;
import net.zaminmc.armorrepair.macro.MacroEngine;
import net.zaminmc.armorrepair.macro.MacroKeys;
import net.zaminmc.armorrepair.macro.MacroPlaceholders;
import net.zaminmc.armorrepair.macro.MacroStore;
import net.zaminmc.armorrepair.macro.TextMacro;

/**
 * THE HEADLESS LIVE TEST - runs the REAL exe-flow engine ({@link NativeFlow},
 * the exact class that ships in the jar) end to end against the
 * {@link SimGame} vanilla-mechanics simulator, through every scenario that
 * ever failed live. v4.2.2: the whole suite is re-pointed at the HOLD-ONLY
 * contract - the flow moves the piece into the staging slot, holds it, and
 * STOPS; no command is ever sent, nothing is swapped back and no potion is
 * selected, in EVERY scenario, exe mode AND packet mode:
 *
 *   1. happy hold            - the piece ends HELD in the staging slot,
 *                              damage untouched, no command, no macro press
 *   2. garbage WINRECT       - the live 4.2.0-13 regression: insane window
 *                              geometry must be refused before anything moves
 *   3. POTION SHIFT          - the live 4.2.0-14 regression: the verified
 *                              hover must land on the REAL (shifted) slot
 *  3b. legacy centering      - the deliberately-wrong transform must fail
 *                              safely (no digit pressed, nothing moved)
 *   4. HOVER DRIFT           - the v3 live bug: wrong coordinates must mean
 *                              a hard abort, never a pressed digit
 *  4b. HOVER REFUSAL         - the live "ERR MOVE" transient: re-aim and
 *                              retry, never die on the first refusal
 *   5. helper dies mid-flow  - restart + rollback through the exe
 *   6. player dies mid-flow  - deterministic death right after the unequip:
 *                              catastrophic path with a manual-action note
 *   7. STAGING OCCUPIED      - a pickup fills the staging slot before the
 *                              unequip digit: hard abort, NOTHING pressed
 *   8. RESTORE SLOT OCCUPIED - the rollback's restore finds the armor slot
 *                              filled: no press, no displacement, manual note
 *   9. PUMP SEMANTICS        - the OS/LWJGL layer itself (WinPump): merged
 *                              key events, WM_CHAR-only typing, dedup, the
 *                              rejected keyed-char design
 *  10. MACRO KEYBIND         - the player's own MANUAL repair key: one TAB
 *                              press, one merged event, one C01, no chat
 *                              screen ever opened
 *  11. DIAGNOSE              - the cursor-only diagnostic: the real pipeline
 *                              aims the (shifted!) helmet slot and NOTHING
 *                              may be pressed, swapped or sent
 *  12. brain gating          - piece selection, no-empty-hotbar refusal, and
 *                              the held-piece no-retrigger pin (a HELD piece
 *                              never re-triggers a flow - only worn pieces
 *                              are scanned)
 *  13. PACKET HOLD           - the packet-mode brain end to end: one swap
 *                              click, the piece HELD, sendChat NEVER called
 *  14. PACKET REJECT         - the packet-mode brain under a refused swap:
 *                              rollback, held slot restored, clean failure
 *
 * The click-safety invariant is asserted after EVERY scenario: a digit key
 * may only ever be pressed while the game itself reports the TARGET armor
 * slot as hovered, and nothing but the staging slot and the armor slot may
 * ever change.
 *
 * Run:  bash headless/run.sh   (exit 0 = all green)
 */
public final class HeadlessTest {

    private static int checks;
    private static int failures;
    private static final List<String> failureLines = new ArrayList<String>();

    public static void main(String[] args) throws Exception {
        System.out.println("== ArmorRepair headless live test ==");
        System.out.println("real engine: NativeFlow + InputGuard + WinKeys + RepairBrain"
                + " (the classes from build/classes/main, no stubs of the flow logic)\n");

        scenarioHappyHold();
        scenarioGarbageWinRect();
        scenarioPotionEffectShift();
        scenarioPotionShiftLegacyCentering();
        scenarioHoverDrift();
        scenarioHoverRefusalTransient();
        scenarioHelperDiesMidFlow();
        scenarioPlayerDiesMidFlow();
        scenarioStagingOccupiedAtPress();
        scenarioRestoreSlotOccupied();
        scenarioPumpSemantics();
        scenarioMacroKeybind();
        scenarioDiagnoseHover();
        scenarioBrainGating();
        scenarioPacketHold();
        scenarioPacketReject();
        scenarioExeRepairAndWearBack();
        scenarioExeTimeoutWearBack();
        scenarioExeCombatEarlyWearBack();
        scenarioExeHeldChoiceRespected();
        scenarioExeWearBackFallbackOccupiedSpare();
        scenarioExeWearBackFallbackChestCrosshair();
        scenarioExeWearBackFallbackOldHelper();
        scenarioExeWearBackFallbackClickDropped();
        scenarioBowCtrlNoBow();
        scenarioBowBowNoCtrl();
        scenarioBowFreshRecordAndRepeat();
        scenarioBowFreshUpdateFasterAndSlower();
        scenarioBowBestUsesStoredDuration();
        scenarioBowCtrlReleaseMidDraw();
        scenarioBowScreenInterrupts();
        scenarioBowOldHelperRefused();
        scenarioExePlayerReequips();
        scenarioPacketRepairAndWearBack();
        scenarioPacketTimeout();
        scenarioPacketCombatEarlyWearBack();
        scenarioPacketHeldChoiceRespected();
        scenarioPacketDeathResetRecovery();
        scenarioBrainSlotGating();
        scenarioPacketFullHotbarRefusal();
        scenarioPacketOccupiedSlotStagesFree();
        scenarioPacketRestoreFailure();
        scenarioPacketWatchGone();
        scenarioPacketPausedFlow();
        scenarioBrainExeTruthCheck();
        scenarioPacketBottleDrop();
        scenarioExeBottleDrop();
        scenarioExeWholeStackDrop();
        scenarioExeBottleDropScreenRace();
        scenarioBottleMouseBoundSlot();
        scenarioBrainBottleGating();
        scenarioPacketSemiDoubleSend();
        scenarioPacketSemiFirstSendRepairs();
        scenarioPacketSemiFastGap();
        scenarioSuccessFastRearm();
        scenarioPacketFullAutoTrigger();
        scenarioExeSemiAutoSend();
        scenarioExeSemiDoubleTapTimeout();
        scenarioExeSemiSwallowedPress();
        scenarioExeSemiEatenKeyEvents();
        scenarioExeSemiFallbackRefused();
        scenarioExeSemiForeignCommand();
        scenarioExeSemiMouseBoundMacro();
        scenarioFlowInputLockState();
        scenarioProfileReplay();
        scenarioProfileLearns();
        scenarioProfileOffKeepsLearning();
        scenarioProfilePersistence();
        scenarioRecoverySweep();
        scenarioRecoveryForeignOccupant();
        scenarioInventoryClosedGuarantee();
        scenarioProfileStorage();
        scenarioLegacyMigration();
        scenarioTargetEngine();
        scenarioAimFreezeBracket();
        scenarioAimMouseMath();
        scenarioTextMacros();
        scenarioAutoTools();
        scenarioSeedJar();

        System.out.println();
        for (String f : failureLines) {
            System.out.println("FAILED: " + f);
        }
        System.out.println();
        System.out.println(failures == 0
                ? "== ALL " + checks + " CHECKS PASSED =="
                : "== " + failures + " OF " + checks + " CHECKS FAILED ==");
        System.exit(failures == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------ scenarios

    /**
     * 5.3.0: the OneConfig seed logic (net.zaminmc.ocboot.SeedJar) - the
     * pure file layer the boot tweaker relies on: checksums, the
     * accept/reject decision for an existing unpacked copy, and the atomic
     * write that can never leave a half-written seed behind.
     */
    private static void scenarioSeedJar() {
        System.out.println("\n-- SeedJar (the built-in OneConfig seed layer)");
        File dir = new File("build/headless-seed-test");
        recursiveDelete(dir);
        byte[] data = "cloudes oneconfig seed payload".getBytes(StandardCharsets.UTF_8);
        String sha = net.zaminmc.ocboot.SeedJar.sha256(data);
        check("seed: sha256 of bytes matches the known test vector",
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad".equals(
                        net.zaminmc.ocboot.SeedJar.sha256("abc".getBytes(StandardCharsets.UTF_8))));

        File seed = new File(dir, "oneconfig-1.8.9-forge-full.jar");
        check("seed: missing file is not valid", !net.zaminmc.ocboot.SeedJar.seedValid(seed, sha));
        check("seed: missing file is not valid without an expectation",
                !net.zaminmc.ocboot.SeedJar.seedValid(seed, null));
        check("seed: writeSeed creates the target",
                net.zaminmc.ocboot.SeedJar.writeSeed(seed, data, sha));
        check("seed: written file is valid with the matching checksum",
                net.zaminmc.ocboot.SeedJar.seedValid(seed, sha));
        check("seed: written file is valid without an expectation",
                net.zaminmc.ocboot.SeedJar.seedValid(seed, null));
        check("seed: file sha256 matches the bytes",
                sha.equals(net.zaminmc.ocboot.SeedJar.sha256(seed)));

        String wrong = "0000000000000000000000000000000000000000000000000000000000000000";
        check("seed: writeSeed rejects a checksum mismatch",
                !net.zaminmc.ocboot.SeedJar.writeSeed(seed, "tampered".getBytes(StandardCharsets.UTF_8), wrong));
        check("seed: a rejected write leaves the old target untouched",
                net.zaminmc.ocboot.SeedJar.seedValid(seed, sha));
        check("seed: no tmp file left behind",
                !new File(dir, seed.getName() + ".tmp").exists());

        byte[] v2 = "version two payload".getBytes(StandardCharsets.UTF_8);
        String sha2 = net.zaminmc.ocboot.SeedJar.sha256(v2);
        check("seed: a matching write replaces the seed (new OneConfig version)",
                net.zaminmc.ocboot.SeedJar.writeSeed(seed, v2, sha2));
        check("seed: the replacement is the new content",
                sha2.equals(net.zaminmc.ocboot.SeedJar.sha256(seed)));

        File nested = new File(dir, "a/b/c/seed.jar");
        check("seed: writeSeed creates missing parent dirs",
                net.zaminmc.ocboot.SeedJar.writeSeed(nested, v2, sha2));
        check("seed: the nested seed is valid",
                net.zaminmc.ocboot.SeedJar.seedValid(nested, sha2));
        recursiveDelete(dir);
    }

    private static void recursiveDelete(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) {
                    recursiveDelete(c);
                }
            }
        }
        f.delete();
    }

    /**
     * v4.4.6: the flow input lock's pure state machine (the headless JVM
     * has no Minecraft classes - the screen/mouse layers are exercised in
     * the live game; here the transitions and the decisions are verified:
     * the lock state, the mouse-cancel decision and the valve bookkeeping).
     */
    private static void scenarioFlowInputLockState() {
        FlowInputLock.setActive(false); // start clean
        check("lock: starts inactive", !FlowInputLock.isActive());
        check("lock: no mouse cancel while inactive", !FlowInputLock.shouldCancelMouse());
        FlowInputLock.setActive(true);
        check("lock: active after setActive(true)", FlowInputLock.isActive());
        check("lock: in-game mouse cancel decision ON", FlowInputLock.shouldCancelMouse());
        check("lock: valve not released", !FlowInputLock.isValveReleased());
        FlowInputLock.setActive(false);
        check("lock: released after setActive(false)", !FlowInputLock.isActive());
        check("lock: mouse cancel decision OFF", !FlowInputLock.shouldCancelMouse());
        // re-engage: the valve state resets with the transition
        FlowInputLock.setActive(true);
        check("lock: re-engaged", FlowInputLock.isActive());
        check("lock: valve still not released after re-engage",
                !FlowInputLock.isValveReleased());
        FlowInputLock.setActive(false);
        check("lock: clean end", !FlowInputLock.isActive());
        // the brain's phase decision feeds the lock: IDLE must never lock
        RepairBrain idleBrain = brain(160);
        check("lock: an idle brain never reports a click phase",
                !idleBrain.isPacketClickPhase());
    }

    /** Captures the single result a flow produces. */
    private static final class Capture implements NativeFlow.Listener {
        RepairBrain.NativeResult result;

        public void onNativeFinished(RepairBrain.NativeResult r) {
            this.result = r;
        }
    }

    // ------------------------------------------------- v4.5.0 profiling

    /**
     * v4.5.0 MANUAL-MODE PROFILING, the replay: the profile already holds
     * the player's learned press (~1.5 s = 30 ticks median). The next manual
     * flow must NOT send anything before the learned delay, then send the
     * repair command EXACTLY ONCE (the replay), and when the repair lands
     * wear the piece back and count the replay as successful. No macro
     * press is simulated - the flow's send is the mimicry.
     */
    private static void scenarioProfileReplay() {
        System.out.println("\n--- v4.5.0 profile replay: the learned press is mimicked ---");
        ManualProfile profile = new ManualProfile();
        profile.recordSample(30, "macro");
        profile.recordSample(30, "macro");
        profile.recordSample(31, "macro");
        check("profile replay: the median delay is 30 ticks",
                profile.learnedDelayTicks() == 30);
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainProfiled(160, "(?i)(has been repaired)", 8, 200,
                true, profile);
        String reason = brain.requestManualRepair(sim.snapshot(), sim, false);
        check("profile replay: flow started", reason == null && brain.isBusy());
        int sendAt = -1;
        for (int i = 0; i < 120 && brain.isBusy(); i++) {
            brain.tick(sim.snapshot(), sim);
            if (!sim.sentChats.isEmpty()) {
                sendAt = i;
                break;
            }
        }
        check("profile replay: the replay fired DURING the watch",
                brain.stateName().startsWith("WATCH"));
        check("profile replay: the replay fired at the learned delay (~30 ticks), never before it",
                sendAt >= 29 && sendAt <= 40);
        check("profile replay: exactly ONE send went out", sim.sentChats.size() == 1
                && "/repair hand".equals(sim.sentChats.get(0)));
        check("profile replay: the replay was counted", profile.replaysSent == 1);
        // the server applies the repair (the durability sync after the command)
        sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        runPacketTicks(brain, sim, 300);
        check("profile replay: the brain returned to IDLE", !brain.isBusy());
        check("profile replay: the helmet is back on the body REPAIRED",
                sim.armor[3] != null && sim.armor[3].isPresent()
                        && sim.armor[3].damage == 0);
        check("profile replay: the staging slot is empty",
                sim.hotbar[8] == null || !sim.hotbar[8].isPresent());
        check("profile replay: the replay counted as SUCCESSFUL",
                profile.replaySuccesses == 1);
        check("profile replay: no SECOND send after the repair landed",
                sim.sentChats.size() == 1);
    }

    /**
     * v4.5.0 PROFILING, the learning: an EMPTY profile - nothing is replayed
     * - and the player's own macro press during the watch becomes the first
     * exact sample (source "macro", the delay from the hold to the press).
     */
    private static void scenarioProfileLearns() {
        System.out.println("\n--- v4.5.0 profile learns: the player's press is recorded ---");
        ManualProfile profile = new ManualProfile();
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainProfiled(160, "(?i)(has been repaired)", 8, 200,
                true, profile);
        String reason = brain.requestManualRepair(sim.snapshot(), sim, false);
        check("profile learns: flow started", reason == null && brain.isBusy());
        int ticksToHold = 0;
        while (brain.isBusy() && !brain.stateName().startsWith("WATCH")
                && ticksToHold < 60) {
            brain.tick(sim.snapshot(), sim);
            ticksToHold++;
        }
        check("profile learns: the piece is staged and held",
                brain.stateName().startsWith("WATCH"));
        // the player presses their repair key 40 ticks into the watch
        for (int i = 0; i < 40; i++) {
            brain.tick(sim.snapshot(), sim);
        }
        sim.macroPressed = true;
        brain.tick(sim.snapshot(), sim);
        sim.macroPressed = false;
        check("profile learns: the macro press became ONE sample",
                profile.sampleCount() == 1 && profile.playerSamples == 1
                        && "macro".equals(profile.recentSource(0)));
        check("profile learns: the sample delay is 41 ticks (40 + the press tick)",
                profile.recentDelay(0) == 41);
        check("profile learns: NO command was replayed (the profile was empty at "
                        + "watch start - nothing to mimic)", sim.sentChats.isEmpty());
        // the server-side repair lands, the wear-back runs
        sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        runPacketTicks(brain, sim, 300);
        check("profile learns: the helmet is back on the body",
                sim.armor[3] != null && sim.armor[3].isPresent());
        check("profile learns: still exactly ONE sample (the repair itself did not "
                        + "double-record)", profile.sampleCount() == 1);
    }

    /**
     * v4.5.0 PROFILING off: the learned press is NOT replayed - but the
     * profile STILL learns from the manual repair (the requested "even when
     * off the profiling should still improve it"). The repair here is a
     * typed chat command (no macro press) -> a "chat" source sample.
     */
    private static void scenarioProfileOffKeepsLearning() {
        System.out.println("\n--- v4.5.0 profile off: no replay, learning continues ---");
        ManualProfile profile = new ManualProfile();
        profile.recordSample(30, "macro");
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainProfiled(160, "(?i)(has been repaired)", 8, 200,
                false, profile);
        String reason = brain.requestManualRepair(sim.snapshot(), sim, false);
        check("profile off: flow started", reason == null && brain.isBusy());
        for (int i = 0; i < 100 && brain.isBusy(); i++) {
            brain.tick(sim.snapshot(), sim);
            if (i == 50) {
                // the player types the command themselves - the damage drops
                sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
            }
        }
        check("profile off: the brain returned to IDLE", !brain.isBusy());
        check("profile off: the learned press was NOT replayed",
                sim.sentChats.isEmpty());
        check("profile off: the repair still flowed through (no replay needed)",
                sim.armor[3] != null && sim.armor[3].isPresent()
                        && sim.armor[3].damage == 0);
        check("profile off: the chat repair was STILL recorded (learning continues)",
                profile.sampleCount() == 2 && profile.chatSamples == 1
                        && "chat".equals(profile.recentSource(0)));
    }

    /** v4.5.0: the profile serialization round-trip (the persistence model). */
    private static void scenarioProfilePersistence() {
        System.out.println("\n--- v4.5.0 profile persistence: save/load round-trip ---");
        ManualProfile p = new ManualProfile();
        p.recordSample(20, "macro");
        p.recordSample(40, "chat");
        p.recordSample(30, "macro");
        p.recordSample(22, "macro");
        p.noteReplaySent();
        p.noteReplayResult(true);
        ManualProfile loaded = ManualProfile.load(p.saveDelays(), p.saveSources(),
                p.emaDelayTicks(), p.replaysSent, p.replaySuccesses,
                p.playerSamples, p.chatSamples);
        check("profile persist: the sample count survives",
                loaded.sampleCount() == 4);
        check("profile persist: the median survives", loaded.learnedDelayTicks() == 26);
        check("profile persist: the sources survive (oldest first)",
                "macro".equals(loaded.recentSource(3))
                        && "chat".equals(loaded.recentSource(2)));
        check("profile persist: the counters survive",
                loaded.replaysSent == 1 && loaded.replaySuccesses == 1
                        && loaded.playerSamples == 3 && loaded.chatSamples == 1);
        check("profile persist: a hand-mangled load cannot crash",
                ManualProfile.load(new int[]{10}, new String[]{"weird", "macro"},
                        99, -5, -1, -2, -3).sampleCount() == 1);
    }

    // ------------------------------------------------- v4.5.0 recovery sweep

    /**
     * v4.5.0 THE RECOVERY SWEEP: a wear-back the server dropped (the
     * intense-PvP close-failure chain) leaves the piece stranded in the
     * staging slot - the flow enqueues it and, once idle and clickable, the
     * sweep re-equips it with the same verified swap and clears the record.
     */
    private static void scenarioRecoverySweep() {
        System.out.println("\n--- v4.5.0 recovery: a stranded piece re-equips itself ---");
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainProfiled(160, "(?i)(has been repaired)", 8, 100,
                false, null);
        String reason = brain.requestManualRepair(sim.snapshot(), sim, false);
        check("recovery: flow started", reason == null && brain.isBusy());
        runPacketTicks(brain, sim, 60);          // swap + hold + enter WATCH
        sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        sim.rejectAfter = 1;                      // every wear-back click is dropped
        runPacketTicks(brain, sim, 300);          // the flow fails to restore
        check("recovery: the flow ended with the piece STRANDED in the staging slot",
                !brain.isBusy() && sim.hotbar[8] != null
                        && sim.hotbar[8].id == SimGame.HELMET
                        && (sim.armor[3] == null || !sim.armor[3].isPresent()));
        int clicksAfterFlow = sim.swapClicks.size();
        // the server starts accepting clicks again (the fight moved on)
        sim.rejectAfter = -1;
        runIdleTicks(brain, sim, 120);
        check("recovery: the sweep re-equipped the piece",
                sim.armor[3] != null && sim.armor[3].isPresent()
                        && sim.armor[3].id == SimGame.HELMET);
        check("recovery: the staging slot is empty again",
                sim.hotbar[8] == null || !sim.hotbar[8].isPresent());
        check("recovery: the sweep clicked the SAME swap (one click + re-clicks)",
                sim.swapClicks.size() >= clicksAfterFlow + 1);
        check("recovery: the player was WARNED once about the re-equip",
                sim.chatMessages.toString().contains("recovering"));
        // the sweep is done - more idle ticks change nothing
        int clicksSettled = sim.swapClicks.size();
        runIdleTicks(brain, sim, 60);
        check("recovery: no loop after the sweep finished",
                sim.swapClicks.size() == clicksSettled);
        check("recovery: the held slot ended at the pre-flow item",
                sim.currentItem == 0);
    }

    /**
     * v4.6.4: the recovery sweep never clicks into an occupied armor slot.
     * The stranded piece is enqueued, a FOREIGN stack lands in its armor
     * slot (the player put one on during the fight) - the sweep refuses to
     * displace it (the inviolable rule) and just waits; the moment the slot
     * is free again the same verified swap re-equips the piece.
     */
    private static void scenarioRecoveryForeignOccupant() {
        System.out.println("\n--- v4.6.4 recovery: a foreign occupant blocks, never displaces ---");
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainProfiled(160, "(?i)(has been repaired)", 8, 100,
                false, null);
        brain.requestManualRepair(sim.snapshot(), sim, false);
        runPacketTicks(brain, sim, 60);          // swap + hold + enter WATCH
        sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        sim.rejectAfter = 1;                     // every wear-back click is dropped
        runPacketTicks(brain, sim, 300);         // restore fails, piece stranded + enqueued
        check("recovery occupant: the piece ended STRANDED (restore refused)",
                !brain.isBusy() && sim.hotbar[8] != null
                        && sim.hotbar[8].id == SimGame.HELMET
                        && sim.armor[3].id == -1);
        int clicksStranded = sim.swapClicks.size();
        // a foreign stack lands in the armor slot - the sweep must NOT click
        sim.armor[3] = new RepairBrain.ItemView(777, 1, 0, 0);
        sim.rejectAfter = -1;                    // the server accepts clicks again
        runIdleTicks(brain, sim, 80);
        check("recovery occupant: a FOREIGN stack in the armor slot blocks the sweep",
                sim.swapClicks.size() == clicksStranded
                        && sim.armor[3] != null && sim.armor[3].id == 777
                        && sim.hotbar[8] != null && sim.hotbar[8].id == SimGame.HELMET);
        // the occupant leaves on its own - the sweep proceeds
        sim.armor[3] = new RepairBrain.ItemView(-1, 0, 0, 0);
        runIdleTicks(brain, sim, 120);
        check("recovery occupant: the sweep re-equipped once the slot was free",
                sim.armor[3] != null && sim.armor[3].id == SimGame.HELMET
                        && sim.armor[3].damage == 0);
        check("recovery occupant: the staging slot is empty again",
                sim.hotbar[8].id == -1);
    }

    /**
     * v4.5.0 THE INVENTORY-CLOSED GUARANTEE: every flow terminal path calls
     * ensureInventoryClosed - the "inventory left open after the flow"
     * report can never happen without the mod noticing and closing it.
     */
    private static void scenarioInventoryClosedGuarantee() {
        System.out.println("\n--- v4.5.0 flow ends: the terminal paths close the screen ---");
        // (a) the happy path
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainProfiled(160, "(?i)(has been repaired)", 8, 100,
                false, null);
        brain.requestManualRepair(sim.snapshot(), sim, false);
        runPacketTicks(brain, sim, 60);
        sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        runPacketTicks(brain, sim, 300);
        check("ensure-closed: the terminal paths called ensureInventoryClosed",
                sim.ensureClosedCalls >= 1);
        check("ensure-closed: the happy path leaves NO screen open",
                !sim.invOpen);
        // (b) the failure path (the server rejects the restore)
        PacketSim sim2 = new PacketSim();
        RepairBrain brain2 = brainProfiled(160, "(?i)(has been repaired)", 8, 100,
                false, null);
        brain2.requestManualRepair(sim2.snapshot(), sim2, false);
        runPacketTicks(brain2, sim2, 60);
        sim2.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        sim2.rejectAfter = 1;
        runPacketTicks(brain2, sim2, 300);
        check("ensure-closed: the FAILED flow also called ensureInventoryClosed",
                sim2.ensureClosedCalls >= 1);
        check("ensure-closed: the failed flow leaves NO screen open",
                !sim2.invOpen);
    }

    /**
     * THE v4.2.2 CONTRACT, end to end: the flow moves the most damaged piece
     * into the staging slot and holds it - and STOPS. The helmet must end up
     * in hotbar slot 9 (container slot 44) with its damage UNTOUCHED (no
     * command was ever sent), the armor slot must be empty (nothing was
     * swapped back), the staging slot must be the held one (no potion was
     * selected) and the macro key must never be pressed by the flow.
     */
    private static void scenarioHappyHold() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        NativeFlow flow = new NativeFlow(brain(160), game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("happy hold: success", r != null && r.success);
        check("happy hold: the helmet is HELD in the staging slot - damage UNTOUCHED"
                        + " (no command was ever sent)",
                game.slots[44] != null && game.slots[44].id == SimGame.HELMET
                        && game.slots[44].damage == 200);
        check("happy hold: the armor slot is empty (nothing was swapped back)",
                game.slots[5] == null);
        check("happy hold: the staging slot is the held slot (hotbar 8)",
                game.currentItem == 8);
        check("happy hold: NO command reached the server (v4.2.2 hold-only flow)",
                game.serverReceived.isEmpty());
        check("happy hold: vanilla open packet sent by the real E-key path",
                hasEvent(game, "C16 OPEN_INVENTORY"));
        check("happy hold: vanilla close packet sent ONCE (the unequip screen only)",
                countEvents(game, "C0D CloseWindow(0)") == 1);
        check("happy hold: held-item packet (C09) sent by the real digit path",
                hasEvent(game, "C09 held 8"));
        check("happy hold: no potion was ever selected (the v4.2.1 stage is gone)",
                !hasEvent(game, "C09 held 1"));
        check("happy hold: no command packet (C01) was ever built",
                !hasEvent(game, "C01 ChatMessage"));
        check("happy hold: exactly ONE digit press (the unequip - no restore)",
                game.digitPressesInInventory.size() == 1);
        check("happy hold: the macro key was NEVER pressed by the flow",
                countRawEvents(link, "key=15 down=1") == 0);
        check("happy hold: no standalone keycode-0 event was ever delivered",
                countRawEvents(link, "key=0 down=1") == 0);
        check("happy hold: the player's cursor was restored",
                game.cursorX == 600 && game.cursorY == 400);
        check("happy hold: no screen left open",
                game.screenKind() == GamePort.SCREEN_NONE);
        check("happy hold: no input guard left active",
                !InputGuard.isActive());
        checkSafety(game, 5, "happy hold");
        checkUntouched(game, "happy hold");
        game.shutdown();
    }

    /**
     * THE LIVE 4.1.0/4.2.0-13 WINDOWS REGRESSION: the helper's WINRECT
     * reported garbage client origins (-1141505040 / -1091305472, drifting
     * per query) while the same HWND still delivered the key posts, so the
     * flow aimed the cursor at MHOVER -1141504368 910 and the real
     * helper's SendInput bounds check refused it ("ERR SEND"). Root cause
     * (found in build 14): readWindowRect handed an UNINITIALIZED POINT to
     * ClientToScreen, which transforms the point it is given - the helper
     * converted its own stack garbage into the client origin; the fix
     * initializes the POINT, and the native protocol test now runs the
     * real conversion path with an uninitialized-point tripwire. The
     * layers must STILL refuse such geometry BEFORE anything can move:
     *   - helper side: rectSane bounds the read to the virtual desktop and
     *     re-discovers the window once, and an insane read answers
     *     "ERR RECT <values>" instead of a usable rect;
     *   - mod side: HelperBridge.rectPlausible rejects the reply;
     *   - aim time: hoverTarget refuses a target outside its own client
     *     rect and puts the full geometry into the abort message.
     * NOTHING may move, no digit may be pressed, no command may reach the
     * server, and the failure text must carry the refused coordinates.
     */
    private static void scenarioGarbageWinRect() throws Exception {
        // unit: the mod-side plausibility gate
        check("garbage rect: the live -1141505040 signature is rejected",
                !HelperBridge.rectPlausible(-1141505040, 437, 1920, 1080));
        check("garbage rect: sane maximized window accepted",
                HelperBridge.rectPlausible(0, 0, 1920, 1080));
        check("garbage rect: origin beyond the 16-bit desktop rejected",
                !HelperBridge.rectPlausible(-70000, 0, 1920, 1080));
        check("garbage rect: size beyond the 16-bit desktop rejected",
                !HelperBridge.rectPlausible(0, 0, 70000, 1080));
        check("garbage rect: zero size rejected",
                !HelperBridge.rectPlausible(0, 0, 0, 1080));

        // flow level: garbage fed through the link - the hover must be
        // refused by the simulated SendInput layer and the flow must die
        // safely with the coordinates in the message
        SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        link.winRectOverride = new int[]{-1141505040, 437, 1920, 1080, 0};
        Capture cap = new Capture();
        NativeFlow flow = new NativeFlow(brain(160), game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("garbage rect: flow failed", r != null && !r.success);
        check("garbage rect: the refusal names the MHOVER line and ERR SEND",
                r != null && r.failReason != null && r.failReason.contains("MHOVER")
                        && r.failReason.contains("ERR SEND"));
        check("garbage rect: a hover WAS attempted (the refusal is the guard)",
                anyStartsWith(link.sent, "hover -"));
        check("garbage rect: NO digit was ever pressed in the inventory",
                game.digitPressesInInventory.isEmpty());
        check("garbage rect: no held-item packet (C09) ever sent",
                countEvents(game, "C09 held") == 0);
        check("garbage rect: no /repair hand ever sent",
                !hasEvent(game, "C01 ChatMessage \"/repair hand\""));
        check("garbage rect: armor stayed equipped",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET);
        check("garbage rect: staging hotbar slot untouched", game.slots[44] == null);
        checkUntouched(game, "garbage rect");
        game.shutdown();
    }

    /**
     * THE LIVE 4.2.0-14 WINDOWS REGRESSION (the actual hover-failure root
     * cause, confirmed by pixel measurement on the user's screenshot):
     * vanilla 1.8.9 GuiInventory extends InventoryEffectRenderer, whose
     * initGui re-anchors the whole container RIGHT while ANY potion effect
     * is active (guiLeft = 160 + (width - xSize - 200) / 2; the effect list
     * is drawn at guiLeft - 124). The old slotGuiPoint re-derived
     * (width-176)/2, so with Strength II running every aim landed 60 GUI px
     * left of the real helmet slot - on the vanilla "Strength II" potion
     * panel, where no slot is ever hovered. Live numbers: framebuffer
     * 1920x1137 at GUI scale 2, real helmet center (938,433), mod aim
     * (816,434); the game said "no slot as hovered" and the safety chain
     * (correctly) refused to press. The shift scales with the GUI scale,
     * which is why changing the scale never fixed it.
     *
     * The simulator models the shift INDEPENDENTLY (SimGame.guiLeft), and
     * this scenario proves the fixed pipeline lands the verified hover on
     * the REAL (shifted) slot and completes the HOLD with the effect on.
     */
    private static void scenarioPotionEffectShift() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.potionEffects = true;   // Strength II is running (the live condition)
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        NativeFlow flow = new NativeFlow(brain(160), game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("potion shift: success with the effect active", r != null && r.success);
        check("potion shift: the container really is re-anchored (shifted right)",
                game.guiLeft() == 160 + (SimGame.GUI_W - 176 - 200) / 2);
        check("potion shift: the helmet is HELD in the staging slot (damage untouched)",
                game.slots[44] != null && game.slots[44].id == SimGame.HELMET
                        && game.slots[44].damage == 200);
        check("potion shift: every inventory digit was pressed over the REAL"
                        + " (shifted) helmet slot",
                game.digitPressesInInventory.size() == 1
                        && game.digitPressesInInventory.get(0)[1] == 5);
        check("potion shift: NO command reached the server (hold-only flow)",
                game.serverReceived.isEmpty());
        checkSafety(game, 5, "potion shift");
        checkUntouched(game, "potion shift");
        game.shutdown();
    }

    /**
     * The deliberately-wrong-transform companion of
     * {@link #scenarioPotionEffectShift()}: the port answers with the OLD
     * pre-fix (width-176)/2 centering while the container is really
     * re-anchored - exactly what production did before the fix. The hover
     * then lands on the vanilla potion panel (no slot hovered), and the
     * flow must fail SAFELY: hard abort, no digit pressed, nothing moved,
     * nothing sent, cursor restored, screen closed. A wrong coordinate
     * transform must make this suite fail the flow - never pass it.
     */
    private static void scenarioPotionShiftLegacyCentering() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.potionEffects = true;
        game.legacyCentering = true;   // the old, wrong slotGuiPoint arithmetic
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        NativeFlow flow = new NativeFlow(brain(160), game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("legacy centering: flow failed", r != null && !r.success);
        check("legacy centering: the failure is the verified-hover guard",
                r != null && r.failReason != null && r.failReason.contains("could not aim"));
        check("legacy centering: NO digit was ever pressed in the inventory",
                game.digitPressesInInventory.isEmpty());
        check("legacy centering: no held-item packet (C09) ever sent",
                countEvents(game, "C09 held") == 0);
        check("legacy centering: no /repair hand ever sent",
                !hasEvent(game, "C01 ChatMessage \"/repair hand\""));
        check("legacy centering: armor stayed equipped",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET);
        check("legacy centering: staging hotbar slot untouched", game.slots[44] == null);
        check("legacy centering: the player's cursor was restored",
                game.cursorX == 600 && game.cursorY == 400);
        check("legacy centering: no screen left open",
                game.screen == SimGame.SCREEN_NONE);
        checkUntouched(game, "legacy centering");
        game.shutdown();
    }

    private static void scenarioHoverDrift() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        link.hoverDriftX = 36;   // every hover lands one cell off
        link.hoverDriftY = 36;
        Capture cap = new Capture();
        NativeFlow flow = new NativeFlow(brain(160), game, link, 0, 8, 0,
                game.armorView(0), cap, false);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("drift: flow failed", r != null && !r.success);
        check("drift: hard abort message names the aim failure",
                r != null && r.failReason != null && r.failReason.contains("could not aim"));
        check("drift: NOTHING was pressed, NOTHING was moved",
                game.digitPressesInInventory.isEmpty() && game.slots[44] == null);
        check("drift: armor never left the body",
                game.slots[5] != null && game.slots[5].damage == 200);
        check("drift: no command was sent", game.serverReceived.isEmpty());
        check("drift: the failed flow still closed its screen",
                game.screenKind() == GamePort.SCREEN_NONE);
        checkUntouched(game, "drift");
        game.shutdown();
    }

    private static void scenarioHoverRefusalTransient() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        link.failFirstHovers = 2;   // the first two hovers refuse, live-text shape
        Capture cap = new Capture();
        NativeFlow flow = new NativeFlow(brain(160), game, link, 0, 8, 0,
                game.armorView(0), cap, false);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("hover refusal: the flow SUCCEEDS (transient refusals retried)",
                r != null && r.success);
        check("hover refusal: NO command reached the server (hold-only flow)",
                game.serverReceived.isEmpty());
        check("hover refusal: the helmet is HELD in the staging slot (damage untouched)",
                game.slots[44] != null && game.slots[44].id == SimGame.HELMET
                        && game.slots[44].damage == 200);
        check("hover refusal: the armor slot is empty", game.slots[5] == null);
        check("hover refusal: the staging slot is the held slot",
                game.currentItem == 8);
        checkSafety(game, 5, "hover refusal");
        checkUntouched(game, "hover refusal");
        game.shutdown();
    }

    private static void scenarioHelperDiesMidFlow() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        // die right after the unequip digit: armor is in the hotbar, the
        // screen is still open - the worst moment to lose the helper
        link.failAfterCommands = 5;
        Capture cap = new Capture();
        NativeFlow flow = new NativeFlow(brain(160), game, link, 0, 8, 0,
                game.armorView(0), cap, false);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("helper death: flow failed", r != null && !r.success);
        check("helper death: armor re-equipped through the restarted helper",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 200);
        check("helper death: no command was sent", game.serverReceived.isEmpty());
        check("helper death: held slot restored", game.currentItem == 0);
        check("helper death: rolled back cleanly",
                r != null && r.note != null && r.note.contains("rolled back"));
        check("helper death: screen closed at the end",
                game.screenKind() == GamePort.SCREEN_NONE);
        checkSafety(game, 5, "helper death");
        checkUntouched(game, "helper death");
        game.shutdown();
    }

    /**
     * DETERMINISTIC player death: the player dies the moment the unequip
     * inventory opens (synchronously, inside the hook - no racy timing).
     * The engine's verified-hover loop does not consult the player, so the
     * unequip digit is still pressed and the piece lands in the staging
     * slot; the very next player check (after the swap) aborts, the
     * rollback sees a dead player and must take the catastrophic path:
     * the piece stays in the staging slot (a dead player cannot swap) and
     * the note demands manual action.
     */
    private static void scenarioPlayerDiesMidFlow() throws Exception {
        final SimGame game = new SimGame();
        game.standardBody();
        final SimLink link = new SimLink(game);
        game.onInventoryOpen = new Runnable() {
            public void run() {
                game.playerAlive = false;   // dies while the inventory is open
            }
        };
        Capture cap = new Capture();
        NativeFlow flow = new NativeFlow(brain(20), game, link, 0, 8, 0,
                game.armorView(0), cap, false);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("player death: flow failed", r != null && !r.success);
        check("player death: catastrophic note demands manual action",
                r != null && r.note != null && r.note.startsWith("MANUAL ACTION NEEDED"));
        check("player death: the armor is still in the staging hotbar slot "
                + "(documented behavior - a dead player cannot swap)",
                game.slots[44] != null && game.slots[44].id == SimGame.HELMET);
        check("player death: no command was sent", game.serverReceived.isEmpty());
        game.shutdown();
    }

    /**
     * THE INVARIABLE RULE, at press time: a pickup can fill the staging slot
     * between the flow's snapshot and the digit press (the player is walking
     * over drops while the flow runs). Vanilla mode-2 with a non-empty
     * staging slot relocates the displaced item - the sword jump. The flow
     * must hard-abort with NOTHING pressed and NOTHING displaced.
     */
    private static void scenarioStagingOccupiedAtPress() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        // a pickup lands in the staging slot while the inventory opens for
        // the unequip - before any digit was pressed
        final int[] opens = {0};
        game.onInventoryOpen = new Runnable() {
            public void run() {
                if (++opens[0] == 1) game.slots[44] = new SimGame.Stack(777, 1, 0, 0);
            }
        };
        Capture cap = new Capture();
        NativeFlow flow = new NativeFlow(brain(160), game, link, 0, 8, 0,
                game.armorView(0), cap, false);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("staging occupied: flow failed", r != null && !r.success);
        check("staging occupied: the abort names the filled staging slot",
                r != null && r.failReason != null
                        && r.failReason.contains("no longer empty"));
        check("staging occupied: NOTHING was pressed",
                game.digitPressesInInventory.isEmpty());
        check("staging occupied: the foreign pickup was NOT displaced",
                game.slots[44] != null && game.slots[44].id == 777);
        check("staging occupied: armor never left the body",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 200);
        check("staging occupied: no command was sent", game.serverReceived.isEmpty());
        check("staging occupied: no item was ever relocated",
                !hasEvent(game, "relocated"));
        check("staging occupied: the failed flow still closed its screen",
                game.screenKind() == GamePort.SCREEN_NONE);
        checkUntouched(game, "staging occupied");
        game.shutdown();
    }

    /**
     * The rollback's restore direction: the helper dies right after the
     * unequip, the rollback restarts it - and the armor slot is filled
     * with a FOREIGN item before the restore. The v4.6.0 right-click
     * wear-back declines WITHOUT clicking (an occupied slot makes the
     * equip a vanilla no-op), and the inventory-swap fallback's pre-press
     * check refuses to displace the foreign occupant - the flow ends with
     * an explicit manual-action note and the armor stays in the staging
     * slot, the safe place it already is.
     */
    private static void scenarioRestoreSlotOccupied() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        // the helper dies right after the unequip digit (rollback territory);
        // the foreign item lands exactly when the rollback restarts the
        // helper - BEFORE the wear-back's pre-check reads the armor slot
        SimLink link = new SimLink(game);
        link.failAfterCommands = 5;
        link.onEnsureAlive = () -> {
            if (game.slots[5] == null) {
                game.slots[5] = new SimGame.Stack(777, 1, 0, 0);
            }
        };
        Capture cap = new Capture();
        NativeFlow flow = new NativeFlow(brain(160), game, link, 0, 8, 0,
                game.armorView(0), cap, false);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("restore occupied: flow failed", r != null && !r.success);
        check("restore occupied: MANUAL ACTION NEEDED note",
                r != null && r.note != null && r.note.startsWith("MANUAL ACTION NEEDED"));
        check("restore occupied: NO right-click was sent (the pre-check declined)",
                !hasEvent(game, "MOUSEBTN 1 down"));
        check("restore occupied: exactly ONE digit pressed (the unequip only)",
                game.digitPressesInInventory.size() == 1);
        check("restore occupied: the foreign item was NOT displaced",
                game.slots[5] != null && game.slots[5].id == 777);
        check("restore occupied: the armor stayed in the staging slot",
                game.slots[44] != null && game.slots[44].id == SimGame.HELMET);
        check("restore occupied: no item was ever relocated",
                !hasEvent(game, "relocated"));
        check("restore occupied: no command was sent (hold-only flow)",
                game.serverReceived.isEmpty());
        game.shutdown();
    }

    /**
     * PUMP SEMANTICS - the OS/LWJGL layer itself (WinPump), pinned as
     * assertions: the merged key events (T, TAB, E), the WM_CHAR-only
     * typing, the per-VK auto-repeat dedup, and the rejected keyed-char
     * design doubling every character - the source-level verdict on
     * PostMessageW/TranslateMessage/WM_CHAR. The TAB section doubles as
     * the manual macro key's pump-level contract.
     */
    private static void scenarioPumpSemantics() {
        SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        WinPump pump = link.pump;
        MacroSend.clearSuppression();   // this scenario tests the DRAIN path;
                                        // earlier scenarios' fallback windows
                                        // must not leak into it
        // T opens the chat through runTick's post-batch keybind poll; the
        // merged key event (key 20, char 't') was consumed in-game
        pump.postKey(0x54);
        check("pump: T opened the chat (keybind poll)",
                game.screenKind() == GamePort.SCREEN_CHAT);
        check("pump: T is ONE COMBINED event (key=20 down=1 char=116)",
                countRawEvents(link, "key=20 down=1") == 1
                        && hasRawEvent(link, "key=20 down=1 char=116"));
        check("pump: no standalone 't' char event was ever delivered",
                !hasRawEvent(link, "key=0 down=1 char=116"));
        check("pump: the 't' never typed into the field",
                "".equals(game.chatFieldText()));

        // MCHAR text: pure WM_CHAR, each char exactly once
        pump.postCharRun("/help");
        check("pump: MCHAR text typed exactly once",
                "/help".equals(game.chatFieldText()));

        // the rejected design doubles every character at the pump level
        pump.postKeyedCharRun("ab");
        check("pump: the rejected keyed-char design DOUBLES every character",
                "/helpaabb".equals(game.chatFieldText()));

        // ESC closes as one combined event, nothing sent
        pump.postKey(0x1B);
        check("pump: ESC closed the chat, nothing sent",
                game.screenKind() == GamePort.SCREEN_NONE
                        && game.serverReceived.isEmpty());

        // E opens the inventory; holding it with auto-repeat firing: the
        // per-VK dedup drops every repeated key event, but each repeat's
        // synthesized WM_CHAR lands standalone - and types NOWHERE because
        // the inventory has no text field
        pump.postHeldKey(0x45, 2);
        check("pump: E opened the inventory",
                game.screenKind() == GamePort.SCREEN_INVENTORY);
        check("pump: auto-repeat dropped by the dedup - exactly ONE E key event",
                countRawEvents(link, "key=18 down=1") == 1);
        check("pump: the repeats' synthesized chars landed standalone",
                hasRawEvent(link, "key=0 down=1 char=101"));
        check("pump: the repeat chars typed nothing (no text field in GuiContainer)",
                game.screenKind() == GamePort.SCREEN_INVENTORY);

        // ---- v4.2.0: the MACRO key (TAB) - the same merge semantics, and
        // the same keybind polling the chat opens through; v4.2.2: this is
        // the PLAYER's manual repair key - the flow never presses it
        pump.postKey(0x1B);   // ESC closes the inventory (GuiContainer.keyTyped)
        check("pump: ESC closed the inventory",
                game.screenKind() == GamePort.SCREEN_NONE);
        int openChats = countEvents(game, "open chat");   // only the T test above
        pump.postKey(0x09);   // VK_TAB - the macro key
        check("pump: TAB arrived as ONE merged event (key=15 down=1 char=9)",
                countRawEvents(link, "key=15 down=1") == 1
                        && hasRawEvent(link, "key=15 down=1 char=9"));
        check("pump: the TAB press sent the command through the drain (one C01)",
                game.serverReceived.size() == 1
                        && "/repair hand".equals(game.serverReceived.get(0))
                        && hasEvent(game, "MACRO send \"/repair hand\""));
        check("pump: no chat screen was ever opened by the macro press",
                game.screenKind() == GamePort.SCREEN_NONE
                        && countEvents(game, "open chat") == openChats);
        check("pump: the drain recorded the send (the verification surface)",
                MacroSend.arrivedAfter(0, "/repair hand"));
        pump.postKey(0x09);   // a second press is a second command - vanilla
                              // keybind semantics (like typing it twice)
        check("pump: one press = one send (per-press drain semantics)",
                game.serverReceived.size() == 2);
        game.shutdown();
    }

    /**
     * THE PLAYER'S OWN MANUAL REPAIR KEY (v4.2.2: the flow never presses
     * the macro key - it is YOUR key): one TAB press in game sends the
     * configured command exactly once through the drain, with no chat
     * screen ever opened; a press while a screen is open is swallowed by
     * the vanilla keybind gating, exactly like every other keybind.
     */
    private static void scenarioMacroKeybind() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        WinPump pump = link.pump;
        MacroSend.clearSuppression();   // this scenario tests the DRAIN path;
                                        // earlier scenarios' fallback windows
                                        // must not leak into it
        // in-game (no screen): the press ticks the keybind and the drain sends
        pump.postKey(0x09);
        check("macro: one TAB press sends /repair hand exactly once",
                game.serverReceived.size() == 1
                        && "/repair hand".equals(game.serverReceived.get(0)));
        check("macro: the C01 event carries the exact command",
                hasEvent(game, "C01 ChatMessage \"/repair hand\""));
        check("macro: the marker recorded it (the verification surface)",
                MacroSend.arrivedAfter(0, "/repair hand"));
        check("macro: no chat screen involved", !hasEvent(game, "open chat"));

        // vanilla gating: a press while a screen is open is swallowed -
        // the keybind is only ticked when currentScreen is null
        pump.postKey(0x54);   // T opens the chat (player's own chat)
        pump.postKey(0x09);   // TAB while the chat is open
        check("macro: a press while a screen is open sends NOTHING",
                game.serverReceived.size() == 1);
        check("macro: the swallowed press was not queued",
                countRawEvents(link, "key=15 down=1") == 2);
        // ... and it did not type a tab into the chat field either (the
        // merged event's char 9 never passes GuiTextField's char filter)
        check("macro: the merged TAB char typed nothing into the field",
                "".equals(game.chatFieldText()));
        pump.postKey(0x1B);   // ESC closes the player's chat, nothing sent
        check("macro: chat closed, still exactly one send",
                game.screenKind() == GamePort.SCREEN_NONE
                        && game.serverReceived.size() == 1);
        game.shutdown();
    }

    /**
     * THE CURSOR-ONLY DIAGNOSTIC, end to end against the simulator -
     * with the potion-effect shift ACTIVE (the live failure condition), so
     * a diagnose PASS proves the corrected pipeline lands on the REAL slot.
     * The safety contract is absolute: no digit pressed in the inventory, no
     * mode-2 swap, no C01 to the server, no hotbar change, inventory
     * untouched, cursor restored, screen closed, no guard left active.
     */
    private static void scenarioDiagnoseHover() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.potionEffects = true;   // the live 4.2.0-14 condition
        SimLink link = new SimLink(game);
        final boolean[] done = new boolean[1];
        final boolean[] pass = new boolean[1];
        final List<String> summary = new ArrayList<String>();
        DiagnoseFlow flow = new DiagnoseFlow(game, link, 5, "helmet",
                new DiagnoseFlow.Listener() {
                    public void onDiagnoseFinished(boolean p, List<String> s) {
                        done[0] = true;
                        pass[0] = p;
                        summary.addAll(s);
                    }
                }, true);
        flow.run();

        check("diagnose: finished with a verdict", done[0]);
        check("diagnose: PASS - Minecraft recognizes container slot 5 as hovered",
                pass[0]);
        check("diagnose: the summary names the hovered-slot verdict",
                !summary.isEmpty() && summary.get(0).contains("slot 5"));
        check("diagnose: NO digit was ever pressed in the inventory",
                game.digitPressesInInventory.isEmpty());
        check("diagnose: no mode-2 swap ever sent",
                !hasEvent(game, "C0E click"));
        check("diagnose: no /repair hand ever sent",
                game.serverReceived.isEmpty());
        check("diagnose: the held slot never changed",
                game.currentItem == 0);
        check("diagnose: the inventory is completely untouched",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 200 && game.slots[44] == null);
        check("diagnose: the player's cursor was restored",
                game.cursorX == 600 && game.cursorY == 400);
        check("diagnose: the inventory screen was closed again",
                game.screen == SimGame.SCREEN_NONE);
        check("diagnose: no input guard left active",
                !InputGuard.isActive());
        checkUntouched(game, "diagnose");
        game.shutdown();
    }

    /** Brain-level gating (the pure state machine that starts every flow). */
    private static void scenarioBrainGating() {
        // piece selection: helmet (33% left) must be picked over chest (80%),
        // legs (89%), boots (100% - must never be touched); staging slot = 8
        final List<int[]> started = new ArrayList<int[]>();
        RepairBrain brain = brain(160);
        RepairBrain.Snapshot s = snapshot(standardHotbar(), true);
        RecordingOutput out = new RecordingOutput(started);
        String reason = brain.requestManualRepair(s, out, false);
        check("gating: flow started", reason == null && !started.isEmpty());
        check("gating: most damaged piece picked (helmet, index 0)",
                !started.isEmpty() && started.get(0)[0] == 0);
        check("gating: the EMPTY hotbar slot used as staging",
                !started.isEmpty() && started.get(0)[1] == 8);

        // full hotbar: v4.4.2 REFUSES - no free staging slot exists, so the
        // request is declined BEFORE anything is clicked (the 4.3.1
        // occupied-swap displacement is gone)
        started.clear();
        RepairBrain brain2 = brain(160);
        RepairBrain.Snapshot full = snapshot(standardHotbarFull(), true);
        String reason2 = brain2.requestManualRepair(full, new RecordingOutput(started), false);
        check("gating: full hotbar refuses the request",
                "full hotbar".equals(reason2) && started.isEmpty());

        // everything at 100%: nothing to repair
        RepairBrain.ItemView[] perfect = new RepairBrain.ItemView[9];
        for (int i = 0; i < 9; i++) perfect[i] = emptyView();
        RepairBrain.Snapshot perfectSnap = snapshot(perfect, false);
        String reason3 = brain(160).requestManualRepair(perfectSnap,
                new RecordingOutput(started), false);
        check("gating: perfect armor -> nothing to repair",
                "nothing to repair".equals(reason3));

        // v4.2.2 pin: a HELD piece (sitting in the hotbar after a hold, not
        // worn) never re-triggers a flow - the scan only looks at WORN
        // pieces, so the player can keep repairing it by hand in peace
        started.clear();
        RepairBrain.ItemView[] held = standardHotbar();
        held[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 200, 300);
        RepairBrain.Snapshot heldSnap = snapshot(held, false);
        String reason4 = brain(160).requestManualRepair(heldSnap,
                new RecordingOutput(started), false);
        check("gating: a HELD piece (not worn) never re-triggers - nothing to repair",
                "nothing to repair".equals(reason4) && started.isEmpty());
    }

    /**
     * THE v4.2.2 PACKET-MODE CONTRACT, end to end: the brain (exe mode
     * configured, but no helper available - the packet fallback) swaps the
     * piece into the staging slot with ONE mode-2 click, holds it and
     * STOPS. sendChat must NEVER be called - the hold-only flow has no
     * command stage in packet mode either.
     */
    private static void scenarioPacketHold() {
        PacketSim sim = new PacketSim();
        RepairBrain brain = brain(160);
        String reason = brain.requestManualRepair(sim.snapshot(), sim, false);
        check("packet hold: flow started", reason == null && brain.isBusy());
        runPacketTicks(brain, sim, 200);
        check("packet hold: the brain returned to IDLE", !brain.isBusy());
        check("packet hold: exactly one swap click was sent (mode 2, armor slot)",
                sim.swapClicks.size() == 1 && sim.swapClicks.get(0)[0] == 5
                        && sim.swapClicks.get(0)[1] == 8);
        check("packet hold: the piece is HELD in the staging slot",
                sim.hotbar[8] != null && sim.hotbar[8].id == SimGame.HELMET
                        && sim.currentItem == 8);
        check("packet hold: the brain NEVER called sendChat (hold-only flow)",
                sim.sentChats.isEmpty());
        check("packet hold: the success chat line names the held slot",
                !sim.chatKinds.isEmpty()
                        && "success".equals(sim.chatKinds.get(sim.chatKinds.size() - 1))
                        && sim.chatMessages.get(sim.chatMessages.size() - 1)
                                .contains("hotbar slot 9"));
        check("packet hold: the armor slot is empty in the final view",
                sim.armor[3] != null && sim.armor[3].id == -1);
    }

    /**
     * The packet-mode brain under a REFUSED swap (the server drops the
     * mode-2 click): the brain must retry, give up, roll back to the exact
     * pre-flow state (the armor is still equipped, the held slot restored)
     * and print the failure line - and still never call sendChat.
     */
    private static void scenarioPacketReject() {
        PacketSim sim = new PacketSim();
        sim.rejectSwap = true;   // the server drops the mode-2 click
        RepairBrain brain = brain(160);
        String reason = brain.requestManualRepair(sim.snapshot(), sim, false);
        check("packet reject: flow started", reason == null && brain.isBusy());
        runPacketTicks(brain, sim, 200);
        check("packet reject: the brain returned to IDLE", !brain.isBusy());
        check("packet reject: the armor is still equipped (nothing moved)",
                sim.armor[3] != null && sim.armor[3].id == SimGame.HELMET);
        check("packet reject: the held slot was restored",
                sim.currentItem == 0);
        check("packet reject: the failure chat line was printed",
                !sim.chatKinds.isEmpty() && sim.chatKinds.contains("fail"));
        check("packet reject: the brain NEVER called sendChat",
                sim.sentChats.isEmpty());
        check("packet reject: the staging slot stayed empty",
                sim.hotbar[8] != null && sim.hotbar[8].id == -1);
    }

    /**
     * THE v4.4.2 NO-DISPLACEMENT RULE, exe mode end to end: the CONFIGURED
     * staging slot is occupied (junk in hotbar slot 3), so the brain stages
     * into the last FREE slot (9) instead - and the junk stack NEVER moves.
     * The helmet is swapped into the free slot, held - the player's macro
     * repair lands - and it goes back on. The whole cycle is exactly ONE
     * inventory open (the unequip; the v4.6.0 wear-back is a right-click
     * equip with no inventory screen at all) - the relocation cycles of
     * v4.3.0/v4.3.1 are gone, so an occupied repair slot costs no extra
     * time. The repair is injected at the server level exactly when the
     * piece becomes the held item (the faithful model of the macro key).
     */
    private static void scenarioExeRepairAndWearBack() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        // the player's macro: the moment the helmet becomes the held item,
        // the repair goes out (server-side, 100 ms later)
        game.onHeldChange = () -> {
            if (game.currentItem == 8 && game.slots[44] != null
                    && game.slots[44].id == SimGame.HELMET
                    && game.slots[44].damage == 200) {
                game.scheduleServerRepair(100);
            }
        };
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 2, true, 60, true, 0, 600);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("wear-back: success", r != null && r.success);
        check("wear-back: the note reports the repair and the re-equip",
                r != null && r.note != null && r.note.contains("repaired")
                        && r.note.contains("back on your body"));
        check("wear-back: the helmet is back in its armor slot REPAIRED (0 damage)",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 0);
        check("wear-back: the junk stack NEVER left hotbar slot 3 (container 38)",
                game.slots[38] != null && game.slots[38].id == 52 && game.slots[38].count == 3);
        check("wear-back: the staging slot (container 44) is empty again",
                game.slots[44] == null);
        check("wear-back: the sword is the held item again (slot 1)",
                game.currentItem == 0);
        check("wear-back: no command was sent by the FLOW (the injected repair is "
                        + "server-side only)",
                !hasEvent(game, "C01 ChatMessage"));
        check("wear-back: the server repaired the held helmet once",
                countEvents(game, "SERVER repaired held (slot 44)") == 1);
        check("wear-back: every digit was pressed over the armor slot or the staging "
                        + "slot",
                digitPressesAllOver(game, new int[]{5, 44}));
        check("wear-back: no relocation jump (no getFirstEmptyStack displacement)",
                !hasEvent(game, "displaced hotbar item relocated"));
        check("wear-back: the wear-back was a RIGHT-CLICK equip (one inventory"
                        + " open, no cursor move in the restore)",
                countEvents(game, "USE_ITEM equip armor") == 1
                        && countEvents(game, "C16 OPEN_INVENTORY") == 1
                        && !hasEvent(game, "USE_ITEM refused"));
        check("wear-back: no screen left open", game.screenKind() == GamePort.SCREEN_NONE);
        check("wear-back: the player's cursor was restored",
                game.cursorX == 600 && game.cursorY == 400);
        check("wear-back: no input guard left active", !InputGuard.isActive());
        check("wear-back: chest/leggings/boots untouched",
                game.slots[6] != null && game.slots[6].damage == 100
                        && game.slots[7] != null && game.slots[7].damage == 50
                        && game.slots[8] != null && game.slots[8].damage == 0);
        check("wear-back: sword and potion untouched",
                game.slots[36] != null && game.slots[36].id == 99
                        && game.slots[37] != null && game.slots[37].id == SimGame.POTION);
        game.shutdown();
    }

    /**
     * The watch times out (no repair happened) and wearBackOnTimeout is on:
     * the piece is re-equipped UNREPAIRED with a clear warning, the layout is
     * restored - the player never fights without armor because a repair did
     * not happen, and the message never claims a repair that did not occur.
     */
    private static void scenarioExeTimeoutWearBack() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true, 0, 600);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("timeout wear-back: success (the flow completed its job)", r != null && r.success);
        check("timeout wear-back: the note carries the UNREPAIRED warning",
                r != null && r.note != null && r.note.contains("UNREPAIRED"));
        check("timeout wear-back: the helmet is back in its armor slot, damage UNTOUCHED",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 200);
        check("timeout wear-back: the staging slot is empty", game.slots[44] == null);
        check("timeout wear-back: the sword is the held item again", game.currentItem == 0);
        check("timeout wear-back: no command was sent",
                game.serverReceived.isEmpty() && !hasEvent(game, "C01 ChatMessage"));
        check("timeout wear-back: ONE armor-slot digit press (unequip only - the"
                        + " v4.6.0 wear-back is a right-click, no inventory open)",
                game.digitPressesInInventory.size() == 1);
        check("timeout wear-back: the wear-back was a right-click equip (no second"
                        + " inventory open)",
                countEvents(game, "USE_ITEM equip armor") == 1
                        && countEvents(game, "C16 OPEN_INVENTORY") == 1);
        check("timeout wear-back: no screen left open", game.screenKind() == GamePort.SCREEN_NONE);
        checkUntouched(game, "timeout wear-back");
        game.shutdown();
    }

    /**
     * v4.7.0 COMBAT-AWARE EARLY WEAR-BACK (exe path): the server never
     * repairs (SILENT) and the player is fighting from the start of the
     * watch - after the 4 s safe minimum the piece goes back on UNREPAIRED
     * instead of waiting the full 6 s watch, and the note names the fight.
     */
    private static void scenarioExeCombatEarlyWearBack() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.serverMode = SimGame.ServerMode.SILENT;   // no repair ever lands
        game.combatActive = true;                      // the player is fighting
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 120, true,
                0, 600);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        long startMs = System.currentTimeMillis();
        flow.run();
        long tookMs = System.currentTimeMillis() - startMs;
        RepairBrain.NativeResult r = cap.result;

        check("exe combat early: success (the flow completed)", r != null && r.success);
        check("exe combat early: the note names the fight AND the UNREPAIRED state",
                r != null && r.note != null && r.note.contains("you are fighting")
                        && r.note.contains("UNREPAIRED"));
        check("exe combat early: the helmet is back on the body, damage UNTOUCHED",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 200);
        check("exe combat early: the staging slot is empty", game.slots[44] == null);
        check("exe combat early: it finished around the 4 s minimum, not the 6 s watch ("
                + tookMs + " ms)", tookMs < 5600);
        check("exe combat early: no screen left open", game.screenKind() == GamePort.SCREEN_NONE);
        game.shutdown();
    }

    /**
     * v4.7.0 HELD-CHOICE RESPECT (exe path): the player repairs the piece
     * and scrolls to hotbar slot 4 mid-watch; the wear-back re-selects the
     * staging slot for the equip (its own doing) and then puts the PLAYER's
     * slot 4 back - the pre-flow slot 0 is never forced over their choice.
     */
    private static void scenarioExeHeldChoiceRespected() throws Exception {
        final SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 200, true, 0, 600);
        // mid-watch: the repair lands on the staged piece AND the player
        // scrolls to hotbar slot 4 (their choice for the rest of the fight)
        game.schedule(1200, new Runnable() {
            public void run() {
                if (game.slots[44] != null && game.slots[44].id == SimGame.HELMET) {
                    game.slots[44].damage = 0;
                    game.currentItem = 4;
                }
            }
        });
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("exe held choice: success", r != null && r.success);
        check("exe held choice: the note reports the repair",
                r != null && r.note != null && r.note.contains("repaired"));
        check("exe held choice: the helmet is back on the body REPAIRED",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 0);
        check("exe held choice: the staging slot is empty", game.slots[44] == null);
        check("exe held choice: the PLAYER's slot 4 is selected again (not slot 0)",
                game.currentItem == 4);
        check("exe held choice: the result carries the per-stage timing summary",
                r != null && r.timing != null && r.timing.contains("ARMOR OFF")
                        && r.timing.contains("watch"));
        check("exe held choice: no screen left open", game.screenKind() == GamePort.SCREEN_NONE);
        game.shutdown();
    }

    /**
     * v4.6.0 FALLBACK 1 - the fast right-click wear-back sees a SAME-ID
     * spare already in the armor slot (the player put one on during the
     * watch). The right-click equip would be a vanilla NO-OP against it
     * (the same-id materials compare equal), so the flow goes straight to
     * the verified inventory swap WITHOUT clicking - the pure same-type
     * swap puts the staged piece on the body and the spare in the staging
     * slot, exactly like vanilla mode-2 does.
     */
    private static void scenarioExeWearBackFallbackOccupiedSpare() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        // a same-id spare lands in the helmet slot mid-watch (the player
        // swapped one on themselves - deterministic, mid-watch timing)
        game.schedule(500, () -> {
            if (game.slots[5] == null) {
                game.slots[5] = new SimGame.Stack(SimGame.HELMET, 1, 120, 300);
            }
        });
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true, 0, 600);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("spare wear-back: success", r != null && r.success);
        check("spare wear-back: the staged piece is on the body (the pure swap)",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 200);
        check("spare wear-back: the spare sits in the staging slot",
                game.slots[44] != null && game.slots[44].id == SimGame.HELMET
                        && game.slots[44].damage == 120);
        check("spare wear-back: NO right-click was ever sent (the pre-check"
                        + " refused before any click)",
                !hasEvent(game, "MOUSEBTN 1 down"));
        check("spare wear-back: the inventory swap ran (two opens: unequip +"
                        + " restore)",
                countEvents(game, "C16 OPEN_INVENTORY") == 2);
        check("spare wear-back: both digit presses were over the armor slot",
                game.digitPressesInInventory.size() == 2
                        && game.digitPressesInInventory.get(0)[1] == 5
                        && game.digitPressesInInventory.get(1)[1] == 5);
        check("spare wear-back: no screen left open", game.screenKind() == GamePort.SCREEN_NONE);
        game.shutdown();
    }

    /**
     * v4.6.0 FALLBACK 2 - the crosshair is on an activatable block (a
     * chest) at wear-back time. A right-click there would OPEN the chest
     * instead of equipping the armor, so the pre-check defers to the
     * verified inventory swap. Nothing was clicked, nothing consumed.
     */
    private static void scenarioExeWearBackFallbackChestCrosshair() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.crosshairHitsChest = true;   // the player is looking at a chest
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true, 0, 600);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("chest wear-back: success", r != null && r.success);
        check("chest wear-back: the helmet is back in its armor slot",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET);
        check("chest wear-back: the staging slot is empty", game.slots[44] == null);
        check("chest wear-back: NO click landed (the chest was never opened)",
                !hasEvent(game, "MOUSEBTN 1 down"));
        check("chest wear-back: the inventory swap ran (two opens)",
                countEvents(game, "C16 OPEN_INVENTORY") == 2);
        check("chest wear-back: no screen left open", game.screenKind() == GamePort.SCREEN_NONE);
        checkUntouched(game, "chest wear-back");
        game.shutdown();
    }

    /**
     * v4.6.0 FALLBACK 3 - the helper exe predates protocol 4.3.0 (it
     * answers ERR UNKNOWN to MBTN). The right-click fast path reports the
     * refusal and the verified inventory swap carries the wear-back - a
     * helper update must never strand the piece in the hotbar.
     */
    private static void scenarioExeWearBackFallbackOldHelper() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        link.mouseButtonSupported = false;   // a pre-4.3.0 helper
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true, 0, 600);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("old helper wear-back: success", r != null && r.success);
        check("old helper wear-back: the helmet is back in its armor slot",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET);
        check("old helper wear-back: the staging slot is empty", game.slots[44] == null);
        check("old helper wear-back: the MBTN attempt happened and was refused",
                countEvents(game, "C16 OPEN_INVENTORY") == 2
                        && link.sent.stream().anyMatch(s -> s.contains("ERR UNKNOWN")));
        check("old helper wear-back: no screen left open", game.screenKind() == GamePort.SCREEN_NONE);
        checkUntouched(game, "old helper wear-back");
        game.shutdown();
    }

    /**
     * v4.6.0 FALLBACK 4 - the use packet is dropped (the server ignores
     * the click, or the camera moved onto something interactive in the
     * tiny window between the crosshair read and the click). The flow
     * retries ONCE (re-checking every precondition), then falls back to
     * the verified inventory swap from the clean pre-click state.
     */
    private static void scenarioExeWearBackFallbackClickDropped() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.blockRightClickEquip = true;   // the server drops the use
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true, 0, 600);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("dropped wear-back: success (the fallback carried it)", r != null && r.success);
        check("dropped wear-back: the helmet is back in its armor slot",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET);
        check("dropped wear-back: the staging slot is empty", game.slots[44] == null);
        check("dropped wear-back: exactly TWO click attempts (the retry ran)",
                countEvents(game, "MOUSEBTN 1 down") == 2);
        check("dropped wear-back: both attempts were dropped by the fault",
                countEvents(game, "USE_ITEM equip DROPPED") == 2);
        check("dropped wear-back: the inventory swap ran after the clicks (two opens)",
                countEvents(game, "C16 OPEN_INVENTORY") == 2);
        check("dropped wear-back: the piece never got stuck between the two paths",
                game.currentItem == 0);
        check("dropped wear-back: no screen left open", game.screenKind() == GamePort.SCREEN_NONE);
        checkUntouched(game, "dropped wear-back");
        game.shutdown();
    }

    // ==================================================================
    // THE BOW HELPER (v4.6.0) - the REAL engine against the simulator.
    // The player's own clicks go through SimGame.mouseButtonEvent (the OS
    // delivering a physical click); the engine's automated shots go
    // through the SimLink (the fake exe's MBTN) into the very same model -
    // the sim cannot tell them apart, exactly like vanilla.
    // ==================================================================

    /**
     * The BowPort adapter over the simulator: the reads come from
     * {@link SimGame} (its mouse-button / use-item model), the actions go
     * through {@link SimLink} (the fake exe's MBTN), and the config knobs
     * are plain test fields.
     */
    static final class SimBowPort implements BowPort {
        final SimGame game;
        final SimLink link;
        boolean enabled = true;
        String mode = "fresh";
        boolean keyHeld = false;
        long bestMs = -1;
        final List<String> notes = new ArrayList<String>();
        final List<String> chats = new ArrayList<String>();

        SimBowPort(SimGame game, SimLink link) {
            this.game = game;
            this.link = link;
        }

        public boolean enabled() {
            return enabled;
        }

        public boolean playerActive() {
            return game.playerActive();
        }

        public boolean screenOpen() {
            return game.screenKind() != GamePort.SCREEN_NONE;
        }

        public boolean holdingBow() {
            SimGame.Stack s = game.slots[36 + game.currentItem];
            return s != null && s.id == SimGame.BOW;
        }

        public boolean itemInUse() {
            return game.usingItem;
        }

        public boolean bowKeyHeld() {
            return keyHeld;
        }

        public boolean arrowsAvailable() {
            return game.hasArrows();
        }

        public boolean bowAboutToBreak() {
            SimGame.Stack s = game.slots[36 + game.currentItem];
            return s != null && s.maxDamage > 0 && s.damage >= s.maxDamage - 1;
        }

        public void mouseRightDown() throws BowPort.BowActionException {
            try {
                link.mouseButton(HelperLink.MOUSE_RIGHT, true);
            } catch (HelperLink.Failure e) {
                throw new BowPort.BowActionException(e.getMessage());
            }
        }

        public void mouseRightUp() {
            try {
                link.mouseButton(HelperLink.MOUSE_RIGHT, false);
            } catch (HelperLink.Failure ignored) {
            }
        }

        public void note(String m) {
            notes.add(m);
        }

        public void chat(String kind, String m) {
            chats.add(kind + ": " + m);
        }

        public void persistBest(long ms) {
            bestMs = ms;
        }

        public long loadBest() {
            return bestMs;
        }

        public String mode() {
            return mode;
        }
    }

    /**
     * Ticks the bow engine in real time for {@code ms} milliseconds (one
     * tick per ~10 ms - the engine is tick-based, the durations are real
     * nanotime). Returns after the loop; assertions read the port/game.
     */
    private static void bowRun(SimBowPort port, BowHelper engine, long ms) throws Exception {
        long deadline = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < deadline) {
            engine.tick(port);
            Thread.sleep(10);
        }
        engine.tick(port);
    }

    /**
     * One player draw: physical right-click down, hold (the engine ticks
     * throughout - it must see the use edge), up.
     */
    private static void bowDraw(SimGame game, SimBowPort port, BowHelper engine,
                                long holdMs) throws Exception {
        game.mouseButtonEvent(1, true);
        long deadline = System.currentTimeMillis() + holdMs;
        while (System.currentTimeMillis() < deadline) {
            engine.tick(port);
            Thread.sleep(10);
        }
        game.mouseButtonEvent(1, false);
    }

    /** The charge ms of every "ARROW fired" event, in order. */
    private static List<Long> arrowCharges(SimGame game) {
        List<Long> out = new ArrayList<Long>();
        for (String e : game.events) {
            if (e.startsWith("ARROW fired chargeMs=")) {
                out.add(Long.parseLong(e.substring("ARROW fired chargeMs=".length())));
            }
        }
        return out;
    }

    /**
     * 1. CTRL without a bow does nothing: the activation key held with a
     *    sword in hand - no button command is ever sent, no recording.
     */
    private static void scenarioBowCtrlNoBow() throws Exception {
        SimGame game = new SimGame();
        game.bowBody();
        SimLink link = new SimLink(game);
        SimBowPort port = new SimBowPort(game, link);
        port.keyHeld = true;
        BowHelper engine = new BowHelper();
        bowRun(port, engine, 300);
        check("bow ctrl-no-bow: no mouse button was pressed",
                !link.sent.contains("mouseButton 1 down"));
        check("bow ctrl-no-bow: nothing recorded", engine.getRecordedCount() == 0);
        check("bow ctrl-no-bow: no automation started", engine.getFiredCount() == 0);
        game.shutdown();
    }

    /**
     * 2. The bow without CTRL preserves normal behaviour: a manual draw is
     *    recorded (that is the feature - it never needs the key) but the
     *    automation NEVER fires without the key held after the release.
     */
    private static void scenarioBowBowNoCtrl() throws Exception {
        SimGame game = new SimGame();
        game.bowBody();
        SimLink link = new SimLink(game);
        SimBowPort port = new SimBowPort(game, link);
        BowHelper engine = new BowHelper();
        bowDraw(game, port, engine, 300);
        bowRun(port, engine, 300);
        check("bow bow-no-ctrl: the draw was recorded",
                engine.getLatestDrawMs() >= 250 && engine.getLatestDrawMs() <= 360);
        check("bow bow-no-ctrl: the best was persisted too", port.bestMs == engine.getLatestDrawMs());
        check("bow bow-no-ctrl: no automated shot without the key",
                engine.getFiredCount() == 0
                        && !link.sent.contains("mouseButton 1 down"));
        // and after the grace window the armed burst expires silently
        bowRun(port, engine, 5200);
        check("bow bow-no-ctrl: the burst window expired disarmed",
                engine.getFiredCount() == 0);
        game.shutdown();
    }

    /**
     * 3+4. THE CORE CYCLE (Fresh): the player draws 300 ms and releases
     *      while holding the activation key - the engine repeats the
     *      recorded duration at the manual rhythm, shot after shot, and
     *      none of the automated shots are recorded as new manual draws.
     */
    private static void scenarioBowFreshRecordAndRepeat() throws Exception {
        SimGame game = new SimGame();
        game.bowBody();
        SimLink link = new SimLink(game);
        SimBowPort port = new SimBowPort(game, link);
        BowHelper engine = new BowHelper();
        // the player draws 300 ms and releases WHILE holding the key
        port.keyHeld = true;
        bowDraw(game, port, engine, 300);
        bowRun(port, engine, 1400);   // room for ~3 automated shots
        check("bow fresh: the manual draw was recorded exactly once",
                engine.getRecordedCount() == 1
                        && engine.getLatestDrawMs() >= 250
                        && engine.getLatestDrawMs() <= 360);
        check("bow fresh: automated shots fired at the recorded cadence",
                engine.getFiredCount() >= 2);
        List<Long> charges = arrowCharges(game);
        check("bow fresh: every shot holds ~the recorded duration",
                charges.size() >= 3);
        boolean allClose = true;
        for (int i = 1; i < charges.size(); i++) {
            if (Math.abs(charges.get(i) - engine.getLatestDrawMs()) > 90) {
                allClose = false;
            }
        }
        check("bow fresh: every automated charge is within 90 ms of the recording",
                allClose);
        check("bow fresh: the automated shots were NEVER recorded as manual draws",
                engine.getRecordedCount() == 1);
        // stop the burst deterministically before the input-state assertions
        port.keyHeld = false;
        bowRun(port, engine, 120);
        // no overlapping cycles: between two downs there is always an up
        int downs = 0, ups = 0, overlaps = 0;
        boolean pendingDown = false;
        for (String s : link.sent) {
            if (s.startsWith("mouseButton 1 down")) {
                downs++;
                if (pendingDown) overlaps++;   // a second down with one still held
                pendingDown = true;
            } else if (s.startsWith("mouseButton 1 up")) {
                ups++;
                pendingDown = false;
            }
        }
        check("bow fresh: no overlapping draw cycles (down only after up)",
                downs == ups && overlaps == 0);
        check("bow fresh: the button never stayed stuck",
                !game.mouseButtons[1]);
        game.shutdown();
    }

    /**
     * 5. Fresh accepts BOTH faster and slower new recordings: a second
     *    manual draw of 180 ms replaces the 300 ms one, and the subsequent
     *    automated shots hold ~180 ms.
     */
    private static void scenarioBowFreshUpdateFasterAndSlower() throws Exception {
        SimGame game = new SimGame();
        game.bowBody();
        SimLink link = new SimLink(game);
        SimBowPort port = new SimBowPort(game, link);
        BowHelper engine = new BowHelper();
        port.keyHeld = true;
        bowDraw(game, port, engine, 320);
        bowRun(port, engine, 350);   // one shot fires
        long shotsAt320 = engine.getFiredCount();
        // stop the burst deterministically, then the player draws again -
        // faster this time (180 ms); the new recording replaces the old
        port.keyHeld = false;
        bowRun(port, engine, 60);
        bowDraw(game, port, engine, 180);
        bowRun(port, engine, 60);   // let the release edge process into a recording
        port.keyHeld = true;
        check("bow fresh-update: the faster recording replaced the old one",
                engine.getRecordedCount() == 2
                        && engine.getLatestDrawMs() >= 140
                        && engine.getLatestDrawMs() <= 230);
        // let the automation fire the new duration
        bowRun(port, engine, 700);
        check("bow fresh-update: shots fired after the new recording",
                engine.getFiredCount() > shotsAt320);
        List<Long> charges = arrowCharges(game);
        long lastCharge = charges.get(charges.size() - 1);
        check("bow fresh-update: the latest automated shot holds the NEW duration",
                Math.abs(lastCharge - engine.getLatestDrawMs()) <= 90);
        game.shutdown();
    }

    /**
     * 6-8. Best PERSISTS across a simulated restart: session 1 records
     *      300 ms (stored through the port = the config), session 2's fresh
     *      engine loads it (mode best) - and a NEW recording (450 ms)
     *      updates the stored value, which is Best's defined behavior until
     *      a real boost evaluation exists (Best currently stores the latest
     *      recording; only the persistence differs from Fresh).
     */
    private static void scenarioBowBestUsesStoredDuration() throws Exception {
        SimGame game = new SimGame();
        game.bowBody();
        SimLink link = new SimLink(game);
        SimBowPort port = new SimBowPort(game, link);
        BowHelper engine = new BowHelper();
        // session 1: record 300 ms (Best stores it); the key is up - no burst
        bowDraw(game, port, engine, 300);
        bowRun(port, engine, 80);
        check("bow best: the recording persisted its duration",
                port.bestMs >= 250 && port.bestMs <= 360);
        long stored = port.bestMs;
        // session 2 (the restart): a new engine + best mode loads the stored
        SimBowPort port2 = new SimBowPort(game, link);
        port2.mode = "best";
        port2.bestMs = stored;   // what the config would load
        BowHelper engine2 = new BowHelper();
        port2.keyHeld = true;
        bowDraw(game, port2, engine2, 450);   // a new manual draw arms + records
        bowRun(port2, engine2, 700);
        check("bow best: the stored value was LOADED on the first tick",
                port2.notes.stream().anyMatch(s -> s.contains("Best loaded from the config")));
        check("bow best: the burst fired after the manual draw",
                engine2.getFiredCount() >= 1);
        List<Long> charges = arrowCharges(game);
        long lastCharge = charges.get(charges.size() - 1);
        check("bow best: the automated shot holds the latest recording",
                Math.abs(lastCharge - engine2.getLatestDrawMs()) <= 90);
        check("bow best: a new recording updates the stored value (persisted)",
                port2.bestMs == engine2.getLatestDrawMs()
                        && engine2.getLatestDrawMs() >= 400
                        && engine2.getLatestDrawMs() <= 520);
        game.shutdown();
    }

    /**
     * 13. Releasing CTRL stops automation IMMEDIATELY - even mid-draw: the
     *     simulated button is released the same tick, nothing stays stuck,
     *     and the recorded durations survive for the next burst.
     */
    private static void scenarioBowCtrlReleaseMidDraw() throws Exception {
        SimGame game = new SimGame();
        game.bowBody();
        SimLink link = new SimLink(game);
        SimBowPort port = new SimBowPort(game, link);
        BowHelper engine = new BowHelper();
        port.keyHeld = true;
        bowDraw(game, port, engine, 300);
        // wait until the engine is mid-automated-draw (poll the state)
        long deadline = System.currentTimeMillis() + 800;
        while (System.currentTimeMillis() < deadline
                && !"automated draw in progress".equals(engine.stateName())) {
            engine.tick(port);
            Thread.sleep(5);
        }
        check("bow mid-draw: the engine reached the automated draw",
                "automated draw in progress".equals(engine.stateName()));
        port.keyHeld = false;   // CTRL released mid-draw
        bowRun(port, engine, 120);
        check("bow mid-draw: the state returned to idle immediately",
                "idle".equals(engine.stateName()));
        check("bow mid-draw: the simulated button was released (never stuck)",
                !game.mouseButtons[1]);
        check("bow mid-draw: the recordings survived the interruption",
                engine.getLatestDrawMs() >= 250);
        game.shutdown();
    }

    /**
     * 6 (interruption). A GUI opening mid-burst stops everything at once -
     * the engine releases the button and stays idle while the screen is up.
     */
    private static void scenarioBowScreenInterrupts() throws Exception {
        SimGame game = new SimGame();
        game.bowBody();
        SimLink link = new SimLink(game);
        SimBowPort port = new SimBowPort(game, link);
        BowHelper engine = new BowHelper();
        port.keyHeld = true;
        bowDraw(game, port, engine, 300);
        long deadline = System.currentTimeMillis() + 800;
        while (System.currentTimeMillis() < deadline
                && !"automated draw in progress".equals(engine.stateName())) {
            engine.tick(port);
            Thread.sleep(5);
        }
        game.screen = GamePort.SCREEN_CHAT;   // a GUI opens mid-draw
        bowRun(port, engine, 120);
        check("bow screen: the automation stopped for the screen",
                "idle".equals(engine.stateName()));
        check("bow screen: the button was released", !game.mouseButtons[1]);
        check("bow screen: no shot fired into the closed screen",
                engine.getFiredCount() <= 1);
        game.screen = GamePort.SCREEN_NONE;   // normal play resumes
        game.usingItem = false;   // the GUI consumed the use (vanilla cancels it)
        bowRun(port, engine, 120);
        check("bow screen: no automation while the key is held but unarmed",
                engine.getFiredCount() <= 1);
        game.shutdown();
    }

    /**
     * A helper that predates MBTN (ERR UNKNOWN) stops the automation with a
     * clear chat line instead of retrying blindly - and normal manual bow
     * use still works (the player's own clicks are never touched).
     */
    private static void scenarioBowOldHelperRefused() throws Exception {
        SimGame game = new SimGame();
        game.bowBody();
        SimLink link = new SimLink(game);
        link.mouseButtonSupported = false;
        SimBowPort port = new SimBowPort(game, link);
        BowHelper engine = new BowHelper();
        port.keyHeld = true;
        bowDraw(game, port, engine, 300);
        bowRun(port, engine, 400);
        check("bow old helper: no automated shot fired",
                engine.getFiredCount() == 0);
        check("bow old helper: the refusal was reported in chat",
                !port.chats.isEmpty() && port.chats.get(port.chats.size() - 1)
                        .contains("refused the draw"));
        check("bow old helper: the state is idle (no retry loop)",
                "idle".equals(engine.stateName()));
        check("bow old helper: the manual draw was still recorded",
                engine.getRecordedCount() >= 1);
        // the player's own bow use works untouched
        bowDraw(game, port, engine, 200);
        check("bow old helper: normal manual bow use still fires arrows",
                arrowCharges(game).size() == 2);
        game.shutdown();
    }

    /**
     * The player does it themselves during the watch: they re-equip the
     * piece by hand (hotbar -> armor slot) while the flow is watching. The
     * flow must notice, step aside and NOT swap anything - no double swap,
     * no fight with the player over the item.
     */
    private static void scenarioExePlayerReequips() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        // the player wears the piece back mid-watch (deterministic hook)
        game.onHeldChange = () -> {
            if (game.currentItem == 8 && game.slots[44] != null
                    && game.slots[44].id == SimGame.HELMET) {
                game.schedule(150, () -> {
                    if (game.slots[44] != null && game.slots[44].id == SimGame.HELMET) {
                        game.slots[44] = null;
                        game.slots[5] = new SimGame.Stack(SimGame.HELMET, 1, 200, 300);
                    }
                });
            }
        };
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true, 0, 600);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("player re-equip: success", r != null && r.success);
        check("player re-equip: the note says the player did it",
                r != null && r.note != null && r.note.contains("you re-equipped"));
        check("player re-equip: the helmet is on the body with its original damage",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 200);
        check("player re-equip: the flow did NOT swap anything itself (one unequip "
                        + "digit only)",
                game.digitPressesInInventory.size() == 1);
        check("player re-equip: no command was sent",
                game.serverReceived.isEmpty() && !hasEvent(game, "C01 ChatMessage"));
        check("player re-equip: no screen left open", game.screenKind() == GamePort.SCREEN_NONE);
        game.shutdown();
    }

    /**
     * The v4.3.0 automated cycle in PACKET mode (the helper-unavailable
     * fallback): hold -> the test mutates the synced durability (the repair
     * landed) -> the brain swaps the piece back and restores the held slot.
     */
    private static void scenarioPacketRepairAndWearBack() {
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 100, true, 0, 600);
        String reason = brain.requestManualRepair(sim.snapshot(), sim, false);
        check("packet wear-back: flow started", reason == null && brain.isBusy());
        runPacketTicks(brain, sim, 60);   // swap + hold + enter WATCH
        check("packet wear-back: the piece is HELD in the staging slot",
                sim.hotbar[8] != null && sim.hotbar[8].id == SimGame.HELMET);
        check("packet wear-back: the brain is watching (not idle, no restore yet)",
                brain.isBusy());
        // the repair lands (the server's durability sync)
        sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        runPacketTicks(brain, sim, 200);
        check("packet wear-back: the brain returned to IDLE", !brain.isBusy());
        check("packet wear-back: two armor-slot swap clicks (unequip + restore)",
                sim.swapClicks.size() == 2 && sim.swapClicks.get(0)[0] == 5
                        && sim.swapClicks.get(0)[1] == 8
                        && sim.swapClicks.get(1)[0] == 5 && sim.swapClicks.get(1)[1] == 8);
        check("packet wear-back: the helmet is back on the body REPAIRED",
                sim.armor[3] != null && sim.armor[3].id == SimGame.HELMET
                        && sim.armor[3].damage == 0);
        check("packet wear-back: the staging slot is empty", sim.hotbar[8].id == -1);
        check("packet wear-back: the sword is the held item again", sim.currentItem == 0);
        check("packet wear-back: the success line reports the repair",
                sim.chatKinds.contains("success") && sim.chatMessages.toString().contains("repaired"));
        check("packet wear-back: the brain NEVER called sendChat", sim.sentChats.isEmpty());
    }

    /**
     * Packet mode, watch timeout: the piece is re-equipped UNREPAIRED with a
     * warning (the anti-"left unarmored" rule) and the held slot is restored.
     */
    private static void scenarioPacketTimeout() {
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 80, true, 0, 600);
        String reason = brain.requestManualRepair(sim.snapshot(), sim, false);
        check("packet timeout: flow started", reason == null && brain.isBusy());
        runPacketTicks(brain, sim, 300);   // swap + hold + watch to the timeout + restore
        check("packet timeout: the brain returned to IDLE", !brain.isBusy());
        check("packet timeout: the helmet is back on the body UNREPAIRED",
                sim.armor[3] != null && sim.armor[3].id == SimGame.HELMET
                        && sim.armor[3].damage == 200);
        check("packet timeout: the staging slot is empty", sim.hotbar[8].id == -1);
        check("packet timeout: the held slot was restored", sim.currentItem == 0);
        check("packet timeout: the warning line was printed",
                sim.chatKinds.contains("warn")
                        && sim.chatMessages.toString().contains("no repair detected"));
        check("packet timeout: the brain NEVER called sendChat", sim.sentChats.isEmpty());
    }

    /**
     * v4.7.0 COMBAT-AWARE EARLY WEAR-BACK (packet path): a player fighting
     * while the watch runs gets the piece back on UNREPAIRED after the safe
     * minimum instead of waiting the full patience armorless. Three pins:
     * the early re-equip itself (fight at tick 100, done long before the
     * 200-tick deadline), the not-too-soon rule (a fight before the
     * minimum does NOT fire) and the wearBackOnTimeout=false respect (a
     * fighting player who chose hold-forever keeps holding).
     */
    private static void scenarioPacketCombatEarlyWearBack() {
        // 1. the fight at tick 100 (>= 80 ticks into the watch) fires early
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 200, true, 0, 600);
        String reason = brain.requestManualRepair(sim.snapshot(), sim, false);
        check("combat early: flow started", reason == null && brain.isBusy());
        int idleAtTick = -1;
        for (int i = 0; i < 200; i++) {
            sim.ticksSinceCombat = i == 100 ? 0 : Integer.MAX_VALUE;   // one fighting tick
            brain.tick(sim.snapshot(), sim);
            if (!brain.isBusy() && idleAtTick < 0) {
                idleAtTick = i;
                break;
            }
        }
        check("combat early: the flow ended", idleAtTick >= 0);
        check("combat early: it ended LONG before the 200-tick deadline (tick "
                + idleAtTick + ")", idleAtTick > 0 && idleAtTick < 150);
        check("combat early: the helmet is back on the body UNREPAIRED",
                sim.armor[3] != null && sim.armor[3].id == SimGame.HELMET
                        && sim.armor[3].damage == 200);
        check("combat early: the staging slot is empty", sim.hotbar[8].id == -1);
        check("combat early: the held slot was restored", sim.currentItem == 0);
        check("combat early: the warning names the fight",
                sim.chatKinds.contains("warn")
                        && sim.chatMessages.toString().contains("you are fighting")
                        && sim.chatMessages.toString().contains("UNREPAIRED"));
        check("combat early: no command was ever sent", sim.sentChats.isEmpty());

        // 2. a fight BEFORE the 80-tick minimum must not fire - the watch
        //    keeps its full patience and ends as a plain timeout
        PacketSim sim2 = new PacketSim();
        RepairBrain brain2 = brainFull(160, "(?i)(has been repaired)", 8, true, 200, true, 0, 600);
        brain2.requestManualRepair(sim2.snapshot(), sim2, false);
        for (int i = 0; i < 300; i++) {
            sim2.ticksSinceCombat = i == 20 ? 0 : Integer.MAX_VALUE;  // too early
            brain2.tick(sim2.snapshot(), sim2);
        }
        check("combat early: a fight before the minimum does NOT fire early",
                !brain2.isBusy()
                        && sim2.chatMessages.toString().contains("no repair detected")
                        && !sim2.chatMessages.toString().contains("you are fighting"));
        check("combat early: the too-early fight still ends armored",
                sim2.armor[3] != null && sim2.armor[3].id == SimGame.HELMET
                        && sim2.armor[3].damage == 200);

        // 3. wearBackOnTimeout=false is the player's hold-forever choice -
        //    even a fight keeps the piece in the hand
        PacketSim sim3 = new PacketSim();
        RepairBrain brain3 = brainFull(160, "(?i)(has been repaired)", 8, true, 200, false, 0, 600);
        brain3.requestManualRepair(sim3.snapshot(), sim3, false);
        for (int i = 0; i < 300; i++) {
            sim3.ticksSinceCombat = i == 100 ? 0 : Integer.MAX_VALUE;
            brain3.tick(sim3.snapshot(), sim3);
        }
        check("combat early: wearBackOnTimeout=false keeps holding through the fight",
                !brain3.isBusy()
                        && sim3.armor[3].id == -1
                        && sim3.hotbar[8].id == SimGame.HELMET
                        && sim3.chatMessages.toString().contains("HELD"));
    }

    /**
     * v4.7.0 HELD-CHOICE RESPECT (packet path): a player who scrolled to
     * another hotbar slot during the watch keeps THEIR selection at the end
     * of the flow - the pre-flow slot is only restored when the staging
     * slot is still the held one.
     */
    private static void scenarioPacketHeldChoiceRespected() {
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 200, true,
                0, 600, false, RepairBrain.MODE_SEMI);
        brain.requestManualRepair(sim.snapshot(), sim, false);
        boolean repaired = false;
        boolean scrolled = false;
        int setHeldCallsBeforeScroll = -1;
        for (int i = 0; i < 120 && brain.isBusy(); i++) {
            if (!repaired && sim.sentChats.size() == 1) {
                // the server repairs the held piece, and mid-watch the
                // player scrolls to hotbar slot 4 (their pearls, say)
                sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
                sim.currentItem = 4;
                repaired = true;
                scrolled = true;
                setHeldCallsBeforeScroll = sim.setHeldCalls;
            }
            brain.tick(sim.snapshot(), sim);
        }
        check("held choice: the flow finished", !brain.isBusy());
        check("held choice: the player scrolled mid-watch", scrolled);
        check("held choice: the player's slot 4 STAYS selected (never overridden)",
                sim.currentItem == 4);
        check("held choice: no restore click went out after the scroll",
                sim.setHeldCalls == setHeldCallsBeforeScroll);
        check("held choice: the helmet is back on the body REPAIRED",
                sim.armor[3] != null && sim.armor[3].id == SimGame.HELMET
                        && sim.armor[3].damage == 0);
        // v4.7.0: every flow ends with ONE per-stage timing line
        String timing = null;
        for (String line : sim.logLines) {
            if (line.contains("timing: total")) timing = line;
        }
        check("held choice: the timing summary was logged", timing != null);
        check("held choice: the timing summary carries the ARMOR-OFF span",
                timing != null && timing.contains("ARMOR OFF"));
        check("held choice: the timing summary carries the swap and send stages",
                timing != null && timing.contains("swapConfirm") && timing.contains("send1"));
    }

    /**
     * v4.7.0 DEATH-RESET RECOVERY (packet path): a flow that dies mid-watch
     * with the piece staged (death/world change resets it) now enqueues the
     * recovery sweep - after the respawn the piece goes back on the body
     * without the player doing anything. And when the armor slot filled
     * instead (a fresh kit), the doomed sweep clears itself immediately
     * instead of waiting 60 s.
     */
    private static void scenarioPacketDeathResetRecovery() {
        // 1. death mid-watch -> reset -> sweep re-equips after respawn
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 200, true, 0, 600);
        brain.requestManualRepair(sim.snapshot(), sim, false);
        // run to the watch (piece staged + held)
        for (int i = 0; i < 30 && brain.isBusy(); i++) {
            brain.tick(sim.snapshot(), sim);
        }
        check("death recovery: the piece is staged in the hotbar",
                sim.hotbar[8].id == SimGame.HELMET && sim.armor[3].id == -1);
        // DEATH: the next snapshot says the player is gone
        RepairBrain.Snapshot death = new RepairBrain.Snapshot(false, false, false,
                sim.currentItem, sim.hotbar, sim.main, sim.armor, new String[0]);
        brain.tick(death, sim);
        check("death recovery: the flow reset", !brain.isBusy());
        // respawn: the inventory kept the staged piece (keepInventory)
        for (int i = 0; i < 80 && sim.armor[3].id != SimGame.HELMET; i++) {
            brain.tick(sim.snapshot(), sim);
        }
        check("death recovery: the sweep put the helmet back on the body",
                sim.armor[3].id == SimGame.HELMET && sim.armor[3].damage == 200);
        check("death recovery: the staging slot is empty again", sim.hotbar[8].id == -1);
        check("death recovery: the sweep announced itself",
                sim.chatMessages.toString().contains("recovering"));

        // 2. the armor slot filled instead (a fresh kit on respawn) - the
        //    record clears immediately, no swap is ever clicked
        PacketSim sim2 = new PacketSim();
        RepairBrain brain2 = brainFull(160, "(?i)(has been repaired)", 8, true, 200, true, 0, 600);
        brain2.requestManualRepair(sim2.snapshot(), sim2, false);
        for (int i = 0; i < 30 && brain2.isBusy(); i++) {
            brain2.tick(sim2.snapshot(), sim2);
        }
        RepairBrain.Snapshot death2 = new RepairBrain.Snapshot(false, false, false,
                sim2.currentItem, sim2.hotbar, sim2.main, sim2.armor, new String[0]);
        brain2.tick(death2, sim2);
        // the respawn kit fills the armor slot (a helmet from the kit)
        sim2.armor[3] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        int clicksBefore = sim2.swapClicks.size();
        for (int i = 0; i < 20; i++) {
            brain2.tick(sim2.snapshot(), sim2);
        }
        check("occupied clear: no swap was clicked against the occupied slot",
                sim2.swapClicks.size() == clicksBefore);
        check("occupied clear: the kit helmet stays on the body",
                sim2.armor[3].damage == 0);
        check("occupied clear: the staged piece stays a spare in the hotbar",
                sim2.hotbar[8].id == SimGame.HELMET);
        check("occupied clear: the brain is idle and quiet", !brain2.isBusy());
    }

    /**
     * v4.4.2 brain gating: the CONFIGURED staging slot is used while it is
     * EMPTY; an occupied configured slot stages into the LAST FREE slot and
     * the occupant never moves; a completely full hotbar refuses the request
     * cleanly. Plus the auto trigger (v4.4.0 FULL mode only): fires below
     * the threshold with a hint, stays silent above it and backs off after a
     * flow without a confirmed repair.
     */
    private static void scenarioBrainSlotGating() {
        // configured staging slot 3 (index 2) is occupied (junk), slot 9 is
        // free -> the flow stages into slot 9; the junk never moves
        final List<int[]> started = new ArrayList<int[]>();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 2, false, 60, true, 0, 600);
        RecordingOutput out = new RecordingOutput(started);
        String reason = brain.requestManualRepair(snapshot(standardHotbar(), true), out, false);
        check("slot gating: flow started", reason == null && !started.isEmpty());
        check("slot gating: the flow stages into the FREE last slot (index 8)",
                !started.isEmpty() && started.get(0)[1] == 8);
        check("slot gating: the hint says the occupant stays where it is",
                !out.chats.isEmpty() && out.chats.get(out.chats.size() - 1)
                        .contains("stays where it is"));

        // empty configured slot -> used directly
        started.clear();
        RepairBrain brain2 = brainFull(160, "(?i)(has been repaired)", 8, false, 60, true, 0, 600);
        RecordingOutput out2 = new RecordingOutput(started);
        brain2.requestManualRepair(snapshot(standardHotbar(), true), out2, false);
        check("slot gating: an empty configured slot is used directly",
                !started.isEmpty() && started.get(0)[1] == 8);

        // full hotbar: the staging slot is occupied and no empty hotbar slot
        // exists - v4.4.2 REFUSES the request (v4.3.1's direct occupied swap
        // with its vanilla displacement is gone)
        started.clear();
        RepairBrain brain3 = brainFull(160, "(?i)(has been repaired)", 2, false, 60, true, 0, 600);
        String reason3 = brain3.requestManualRepair(snapshot(standardHotbarFull(), true),
                new RecordingOutput(started), false);
        check("slot gating: a full hotbar refuses the request",
                "full hotbar".equals(reason3) && started.isEmpty());

        // ---- the automatic trigger (v4.4.0: FULL mode only) --------------
        // manual/semi NEVER trigger themselves - even below the threshold
        RepairBrain auto = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true, 30, 600,
                false, RepairBrain.MODE_FULL);
        List<int[]> autoStarts = new ArrayList<int[]>();
        RecordingOutput autoOut = new RecordingOutput(autoStarts);
        String r1 = auto.requestAutoRepair(snapshot(standardHotbar(), true), autoOut);
        check("auto trigger: helmet at 33% is above the 30% threshold - not triggered",
                "busy".equals(r1) && autoStarts.isEmpty() && autoOut.chats.isEmpty());

        // helmet at 25% (225/300): triggered, with the pre-swap hint
        RepairBrain.ItemView[] hb = standardHotbar();
        RepairBrain.Snapshot s25 = snapshotWithHelmetDamage(hb, 225, 300);
        String r2 = auto.requestAutoRepair(s25, autoOut);
        check("auto trigger: helmet at 25% starts the flow", r2 == null && !autoStarts.isEmpty());
        check("auto trigger: the pre-swap hint names the piece and says 'auto:'",
                !autoOut.chats.isEmpty() && autoOut.chats.get(autoOut.chats.size() - 1)
                        .contains("auto:") && autoOut.chats.get(autoOut.chats.size() - 1)
                        .contains("helmet"));
        // the flow is running (exe handoff recorded) - end it without a repair
        // (warn=true: the exe flow reports the timeout as a warning outcome)
        auto.applyNativeResult(new RepairBrain.NativeResult(true, null,
                "WARN: no repair detected - helmet re-equipped UNREPAIRED", true), s25, autoOut);
        check("auto trigger: the flow ended (result applied)", !auto.isBusy());
        // the backoff: the next auto request is silently dropped
        autoStarts.clear();
        String r3 = auto.requestAutoRepair(s25, autoOut);
        check("auto trigger: after an unrepaired auto flow the trigger backs off",
                "busy".equals(r3) && autoStarts.isEmpty());
    }

    /**
     * v4.4.2 THE FULL-HOTBAR REFUSAL, packet mode: every hotbar slot holds
     * an item, so no free staging slot exists - the brain refuses the
     * request BEFORE anything is clicked. Nothing moves, nothing is sent,
     * no hint line - the exact opposite of the 4.3.1 occupied-swap
     * displacement this scenario family used to pin.
     */
    private static void scenarioPacketFullHotbarRefusal() {
        PacketSim sim = new PacketSim();
        sim.hotbar[8] = new RepairBrain.ItemView(58, 3, 0, 0);   // fill the last free slot
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 2, true, 100, true, 0, 600);
        String reason = brain.requestManualRepair(sim.snapshot(), sim, false);
        check("full hotbar: the request is refused", "full hotbar".equals(reason));
        check("full hotbar: no flow started", !brain.isBusy());
        check("full hotbar: NOTHING was clicked", sim.swapClicks.isEmpty());
        check("full hotbar: no command was sent", sim.sentChats.isEmpty());
        check("full hotbar: no chat line was printed", sim.chatMessages.isEmpty());
        check("full hotbar: the helmet is still equipped, untouched",
                sim.armor[3] != null && sim.armor[3].id == SimGame.HELMET
                        && sim.armor[3].damage == 200);
        check("full hotbar: every hotbar item is still in its slot",
                sim.hotbar[2] != null && sim.hotbar[2].id == 52
                        && sim.hotbar[8] != null && sim.hotbar[8].id == 58);
        runPacketTicks(brain, sim, 40);   // an idle brain must stay idle
        check("full hotbar: the brain stays idle", !brain.isBusy());
        check("full hotbar: still nothing was clicked", sim.swapClicks.isEmpty());
        check("full hotbar: the brain NEVER called sendChat", sim.sentChats.isEmpty());
    }

    /**
     * v4.4.2 THE OCCUPIED CONFIGURED SLOT, packet mode end to end: hotbar
     * slot 3 holds junk, so the brain stages into the FREE last slot (9) -
     * the junk stack never moves and the full cycle runs on slot 9 exactly
     * like a free configured slot (one unequip swap, hold, verified
     * wear-back). Two chat lines for the whole cycle.
     */
    private static void scenarioPacketOccupiedSlotStagesFree() {
        PacketSim sim = new PacketSim();   // hotbar[2] = junk (52), hotbar[8] free
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 2, true, 100, true, 0, 600);
        String reason = brain.requestManualRepair(sim.snapshot(), sim, false);
        check("occupied slot: flow started", reason == null && brain.isBusy());
        check("occupied slot: the pre-swap hint names the FREE slot and says the "
                        + "junk stays put",
                sim.chatMessages.size() == 1
                        && sim.chatMessages.get(0).contains("hotbar slot 9")
                        && sim.chatMessages.get(0).contains("stays where it is"));
        runPacketTicks(brain, sim, 60);   // swap + hold + enter WATCH
        check("occupied slot: the helmet is HELD in the FREE slot (index 8)",
                sim.hotbar[8] != null && sim.hotbar[8].id == SimGame.HELMET
                        && sim.currentItem == 8);
        check("occupied slot: the junk stack never moved (still hotbar slot 3)",
                sim.hotbar[2] != null && sim.hotbar[2].id == 52 && sim.hotbar[2].count == 3);
        check("occupied slot: the armor slot is empty",
                sim.armor[3] == null || !sim.armor[3].isPresent());
        check("occupied slot: exactly ONE swap click so far (armor slot 5 with slot 8)",
                sim.swapClicks.size() == 1 && sim.swapClicks.get(0)[0] == 5
                        && sim.swapClicks.get(0)[1] == 8);
        // the repair lands (the server's durability sync)
        sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        runPacketTicks(brain, sim, 200);
        check("occupied slot: the brain returned to IDLE", !brain.isBusy());
        check("occupied slot: two swap clicks total (unequip + wear-back, both "
                        + "against slot 8)",
                sim.swapClicks.size() == 2 && sim.swapClicks.get(0)[0] == 5
                        && sim.swapClicks.get(0)[1] == 8
                        && sim.swapClicks.get(1)[0] == 5 && sim.swapClicks.get(1)[1] == 8);
        check("occupied slot: the helmet is back on the body REPAIRED",
                sim.armor[3] != null && sim.armor[3].id == SimGame.HELMET
                        && sim.armor[3].damage == 0);
        check("occupied slot: the junk stack is STILL in hotbar slot 3",
                sim.hotbar[2] != null && sim.hotbar[2].id == 52 && sim.hotbar[2].count == 3);
        check("occupied slot: the staging slot (9) is empty again (VERIFIED "
                        + "restoration)",
                sim.hotbar[8] != null && !sim.hotbar[8].isPresent());
        check("occupied slot: the sword is the held item again", sim.currentItem == 0);
        check("occupied slot: exactly TWO chat lines for the whole cycle (hint + "
                        + "outcome)",
                sim.chatMessages.size() == 2);
        check("occupied slot: the success line reports the repair",
                sim.chatKinds.contains("success")
                        && sim.chatMessages.get(1).contains("repaired"));
        check("occupied slot: the brain NEVER called sendChat", sim.sentChats.isEmpty());
    }

    /**
     * v4.3.1 THE FAILED RESTORATION, packet mode: the restore swap is
     * rejected by the server after the repair landed. The flow retries a
     * BOUNDED number of times, then reports a FAILED restoration - the
     * piece is still sitting in the repair slot, the outcome line is a
     * failure that names that slot (NEVER a success), and the item stays
     * tracked exactly where it is.
     */
    private static void scenarioPacketRestoreFailure() {
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 100, true, 0, 600);
        String reason = brain.requestManualRepair(sim.snapshot(), sim, false);
        check("restore failure: flow started", reason == null && brain.isBusy());
        runPacketTicks(brain, sim, 60);   // swap + hold + enter WATCH
        sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);   // the repair lands
        sim.rejectAfter = 1;   // the server rejects every click AFTER the unequip
        runPacketTicks(brain, sim, 300);
        check("restore failure: the brain returned to IDLE", !brain.isBusy());
        check("restore failure: the repaired piece is STILL in the repair slot",
                sim.hotbar[8] != null && sim.hotbar[8].id == SimGame.HELMET
                        && sim.hotbar[8].damage == 0);
        check("restore failure: the armor slot is empty (the piece never landed)",
                sim.armor[3] == null || !sim.armor[3].isPresent());
        check("restore failure: bounded swap attempts (1 unequip + 3 restore, no loop)",
                sim.swapClicks.size() == 4);
        check("restore failure: the outcome is a FAIL line naming the slot (never success)",
                sim.chatKinds.contains("fail") && !sim.chatKinds.contains("success")
                        && sim.chatMessages.toString().contains("restoration FAILED")
                        && sim.chatMessages.toString().contains("hotbar slot 9"));
        check("restore failure: the held slot was still handed back",
                sim.currentItem == 0);
        check("restore failure: the brain NEVER called sendChat", sim.sentChats.isEmpty());
    }

    /**
     * v4.6.4: the "gone" watch outcome - the piece leaves the staging slot
     * during the watch without coming back onto the body (the player moved
     * it themselves). The flow gives up WITHOUT touching anything: no
     * restore click, one warn chat line, the held slot stays where the
     * watch left it (the same discipline as the exe flow's WARN note).
     */
    private static void scenarioPacketWatchGone() {
        System.out.println("\n--- v4.6.4 watch: the piece leaves on its own ---");
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainProfiled(160, "(?i)(has been repaired)", 8, 100,
                false, null);
        brain.requestManualRepair(sim.snapshot(), sim, false);
        runPacketTicks(brain, sim, 60);          // swap + hold + enter WATCH
        check("watch gone: the piece is staged and held",
                sim.hotbar[8] != null && sim.hotbar[8].id == SimGame.HELMET
                        && sim.currentItem == 8);
        // the player moves it out of the staging slot themselves mid-watch
        sim.hotbar[8] = new RepairBrain.ItemView(-1, 0, 0, 0);
        runPacketTicks(brain, sim, 40);
        check("watch gone: the brain returned to IDLE", !brain.isBusy());
        check("watch gone: NO restore click was ever sent (swap count stays 1)",
                sim.swapClicks.size() == 1);
        check("watch gone: the warn line names the slot the piece left",
                sim.chatKinds.contains("warn") && sim.chatMessages.toString()
                        .contains("left hotbar slot 9"));
        check("watch gone: the held slot stays where the watch left it"
                        + " (nothing to restore - the piece is the player's now)",
                sim.currentItem == 8);
        check("watch gone: nothing was ever sent", sim.sentChats.isEmpty());
    }

    /**
     * v4.6.4: the PAUSED machinery - a foreign container (chest) open
     * mid-flow suspends the brain without a single click while it is up,
     * resumes exactly where it was when it closes, and a container that
     * stays open past the 60 s bound ends the flow through the emergency
     * abort with the piece handed to the recovery sweep.
     */
    private static void scenarioPacketPausedFlow() {
        System.out.println("\n--- v4.6.4 paused: a chest open mid-flow ---");
        // (a) pause at restore time, resume, complete
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainProfiled(160, "(?i)(has been repaired)", 8, 100,
                false, null);
        brain.requestManualRepair(sim.snapshot(), sim, false);
        runPacketTicks(brain, sim, 60);          // swap + hold + enter WATCH
        sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        int clicksBeforePause = sim.swapClicks.size();
        sim.chestOpen = true;                    // the player opens a chest at restore time
        runPacketTicks(brain, sim, 100);         // paused - no clicks
        check("paused: a chest open mid-flow suspends the brain (no restore click)",
                brain.isBusy() && brain.stateName().startsWith("PAUSED")
                        && sim.swapClicks.size() == clicksBeforePause);
        sim.chestOpen = false;                   // the chest closes
        runPacketTicks(brain, sim, 200);
        check("paused: the flow resumed and completed after the close",
                !brain.isBusy()
                        && sim.armor[3] != null && sim.armor[3].id == SimGame.HELMET
                        && sim.armor[3].damage == 0);
        check("paused: the resumption used the SAME swap (unequip + restore only)",
                sim.swapClicks.size() == clicksBeforePause + 1);
        check("paused: the held slot was handed back", sim.currentItem == 0);

        // (b) the container stays open past the 60 s bound
        PacketSim sim2 = new PacketSim();
        RepairBrain brain2 = brainProfiled(160, "(?i)(has been repaired)", 8, 100,
                false, null);
        brain2.requestManualRepair(sim2.snapshot(), sim2, false);
        runPacketTicks(brain2, sim2, 60);
        sim2.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        sim2.chestOpen = true;
        runPacketTicks(brain2, sim2, 1300);      // past the 1200-tick bound
        check("paused: the stuck container ends the flow (emergency abort)",
                !brain2.isBusy());
        check("paused: the piece stayed in the staging slot (the armor slot untouched)",
                sim2.hotbar[8] != null && sim2.hotbar[8].id == SimGame.HELMET
                        && sim2.armor[3].id == -1);
        int clicksStuck = sim2.swapClicks.size();
        sim2.chestOpen = false;
        runIdleTicks(brain2, sim2, 120);
        check("paused: the recovery sweep picked the piece up afterwards",
                sim2.armor[3] != null && sim2.armor[3].id == SimGame.HELMET
                        && sim2.swapClicks.size() > clicksStuck);
    }

    /**
     * v4.3.1 THE EXE-SIDE TRUTH CHECK: the flow reports worn=true, but the
     * brain verifies against the FRESH synced snapshot before echoing any
     * "back on your body" line. A wear-back that did not land (the piece
     * still in the staging slot) is reported as the failed restoration it
     * is; a verified one keeps its success line.
     */
    private static void scenarioBrainExeTruthCheck() {
        // (a) the flow CLAIMS a re-equip but the piece is still in staging
        final List<int[]> started = new ArrayList<int[]>();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true, 0, 600);
        RecordingOutput out = new RecordingOutput(started);
        brain.requestManualRepair(snapshot(standardHotbar(), true), out, false);
        check("exe truth check: the flow is running (exe handoff)", brain.isBusy());

        RepairBrain.ItemView[] hotbarStale = standardHotbar();
        hotbarStale[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);  // still held
        RepairBrain.Snapshot stale = snapshotWithArmor(emptyArmorSlot(),
                hotbarStale, 8);
        brain.applyNativeResult(new RepairBrain.NativeResult(true, null,
                "helmet repaired (100% left) - back on your body", false, true),
                stale, out);
        check("exe truth check: the stale worn claim becomes a FAILED restoration",
                out.chats.toString().contains("restoration FAILED")
                        && out.chats.toString().contains("hotbar slot 9"));
        check("exe truth check: no success line was printed",
                !out.chats.toString().contains("- back on your body"));

        // (b) the honest result: the piece IS on the body - the success line
        final List<int[]> started2 = new ArrayList<int[]>();
        RepairBrain brain2 = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true, 0, 600);
        RecordingOutput out2 = new RecordingOutput(started2);
        brain2.requestManualRepair(snapshot(standardHotbar(), true), out2, false);
        RepairBrain.Snapshot ok = snapshotWithArmor(repairedArmorSlot(),
                standardHotbar(), 0);
        brain2.applyNativeResult(new RepairBrain.NativeResult(true, null,
                "helmet repaired (100% left) - back on your body", false, true),
                ok, out2);
        check("exe truth check: the verified re-equip keeps its success line",
                out2.chats.toString().contains("back on your body")
                        && !out2.chats.toString().contains("restoration FAILED"));
    }

    /** Armor array with an EMPTY helmet slot (boots-first: index 3 = helmet). */
    private static RepairBrain.ItemView[] emptyArmorSlot() {
        RepairBrain.ItemView[] armor = new RepairBrain.ItemView[4];
        armor[3] = emptyView();
        armor[2] = new RepairBrain.ItemView(SimGame.CHEST, 1, 100, 500);
        armor[1] = new RepairBrain.ItemView(SimGame.LEGS, 1, 50, 450);
        armor[0] = new RepairBrain.ItemView(SimGame.BOOTS, 1, 0, 400);
        return armor;
    }

    /** Armor array with a REPAIRED helmet slot (boots-first: index 3 = helmet). */
    private static RepairBrain.ItemView[] repairedArmorSlot() {
        RepairBrain.ItemView[] armor = emptyArmorSlot();
        armor[3] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        return armor;
    }

    /** Snapshot with custom armor arrays and the held slot. */
    private static RepairBrain.Snapshot snapshotWithArmor(RepairBrain.ItemView[] armor,
                                                          RepairBrain.ItemView[] hotbar,
                                                          int held) {
        RepairBrain.ItemView[] main = new RepairBrain.ItemView[27];
        for (int i = 0; i < 27; i++) main[i] = emptyView();
        boolean[] keyUsable = new boolean[9];
        for (int i = 0; i < 9; i++) keyUsable[i] = true;
        return new RepairBrain.Snapshot(true, true, false, held, hotbar, main, armor,
                new String[0], true, true, keyUsable, 1);
    }

    /**
     * THE v4.3.0 BOTTLE DROP, packet mode: an empty glass bottle sits in the
     * hotbar (the leftover of a drunk potion); when the player is calm the
     * brain selects that slot, presses the drop key (the vanilla C07) and
     * restores the held slot - no inventory screen, no clicks, and the
     * splash potion in slot 2 is NEVER touched (a water bottle is a potion
     * item, not a bottle). v4.4.3: a WHOLE stack drops in one op (the C07
     * DROP_ALL_ITEMS packet, the exact Ctrl+Q code path). v4.4.4: the op
     * then CHAINS to every other hotbar slot that still holds a bottle -
     * one op, the held item restored once at the very end.
     */
    private static void scenarioPacketBottleDrop() {
        PacketSim sim = new PacketSim();
        sim.hotbar[5] = new RepairBrain.ItemView(SimGame.BOTTLE, 1, 0, 0);
        sim.bottleSlot = 5;
        sim.ticksSinceCombat = 1000;   // calm for 50 s
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, false,
                60, true, 0, 600, true);
        for (int i = 0; i < 60 && sim.dropped == 0; i++) {
            brain.tick(sim.snapshot(), sim);
        }
        // let the verify + held-restore steps land before asserting
        for (int i = 0; i < 20 && brain.isBusy(); i++) {
            brain.tick(sim.snapshot(), sim);
        }
        check("bottle drop: the brain returned to IDLE", !brain.isBusy());
        check("bottle drop: exactly ONE drop-key action", sim.dropped == 1);
        check("bottle drop: the bottle is gone from the hotbar",
                sim.hotbar[5] != null && sim.hotbar[5].id == -1);
        check("bottle drop: the sword is the held item again", sim.currentItem == 0);
        check("bottle drop: the splash potion was NEVER touched",
                sim.hotbar[1] != null && sim.hotbar[1].id == SimGame.POTION);
        check("bottle drop: no inventory clicks (a pure Q drop)", sim.swapClicks.isEmpty());
        // v4.3.1: the drop itself is visible in game - the success line lives
        // in the log/console only, the chat stays quiet
        check("bottle drop: the chat stays quiet (console-only success)",
                sim.chatKinds.isEmpty());
        check("bottle drop: the brain NEVER called sendChat", sim.sentChats.isEmpty());

        // v4.4.4: bottles in TWO slots - ONE op chains through both (select,
        // drop, next slot, drop, restore once) - no repeat gap in between.
        // (an auto-repair flow may interleave on idle ticks - the loop ticks
        // through it until both drops landed, exactly like v4.4.3 did)
        sim.hotbar[5] = new RepairBrain.ItemView(SimGame.BOTTLE, 1, 0, 0);
        sim.hotbar[6] = new RepairBrain.ItemView(SimGame.BOTTLE, 1, 0, 0);
        sim.bottleSlot = 5;
        int beforeChain = sim.dropped;
        for (int i = 0; i < 200 && sim.dropped < beforeChain + 2; i++) {
            brain.tick(sim.snapshot(), sim);
        }
        for (int i = 0; i < 20 && brain.isBusy(); i++) {
            brain.tick(sim.snapshot(), sim);
        }
        check("bottle chain: ONE op, TWO drop actions (one per slot)",
                sim.dropped == beforeChain + 2);
        check("bottle chain: slot 5 and slot 6 are both empty",
                sim.hotbar[5] != null && sim.hotbar[5].id == -1
                        && sim.hotbar[6] != null && sim.hotbar[6].id == -1);
        check("bottle chain: the sword is the held item again", sim.currentItem == 0);

        // v4.4.3 whole-stack: a 3-stack drops in ONE op (one DROP_ALL_ITEMS)
        sim.hotbar[5] = new RepairBrain.ItemView(SimGame.BOTTLE, 3, 0, 0);
        sim.bottleSlot = 5;
        int beforeStack = sim.dropped;
        for (int i = 0; i < 200 && sim.dropped < beforeStack + 1; i++) {
            brain.tick(sim.snapshot(), sim);
        }
        for (int i = 0; i < 20 && brain.isBusy(); i++) {
            brain.tick(sim.snapshot(), sim);
        }
        check("whole stack: the 3-stack is gone in ONE op",
                sim.dropped == beforeStack + 1
                        && sim.hotbar[5] != null && sim.hotbar[5].id == -1);
        check("whole stack: the sword is the held item again", sim.currentItem == 0);
        check("whole stack: the potion was never touched",
                sim.hotbar[1] != null && sim.hotbar[1].id == SimGame.POTION);
    }

    /**
     * THE v4.3.0 EXE BOTTLE DROP, end to end against the simulator: the real
     * {@link BottleDropFlow} selects the bottle slot with a real key press,
     * drops it through the vanilla Q path, verifies and restores the held
     * slot. v4.4.4: the whole-stack drop is ONE real Ctrl+Q chord (MCHORD).
     */
    private static void scenarioExeBottleDrop() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.slots[41] = new SimGame.Stack(SimGame.BOTTLE, 1, 0, 0);  // hotbar slot 6
        SimLink link = new SimLink(game);
        final RepairBrain.NativeResult[] cap = new RepairBrain.NativeResult[1];
        BottleDropFlow flow = new BottleDropFlow(game, link, 5,
                new RepairBrain.ItemView(SimGame.BOTTLE, 1, 0, 0), 0, true,
                new BottleDropFlow.Listener() {
                    public void onDropFinished(RepairBrain.NativeResult r) {
                        cap[0] = r;
                    }
                });
        flow.run();
        RepairBrain.NativeResult r = cap[0];

        check("exe bottle drop: success", r != null && r.success);
        check("exe bottle drop: the note names the slot",
                r != null && r.note != null && r.note.contains("slot(s) 6"));
        check("exe bottle drop: the bottle is gone from the hotbar", game.slots[41] == null);
        check("exe bottle drop: the sword is the held item again", game.currentItem == 0);
        check("exe bottle drop: exactly ONE C07 press (the whole stack via the chord)",
                countEvents(game, "C07 DROP_ALL_ITEMS") == 1
                        && countEvents(game, "C07 DROP_ITEM") == 0);
        check("exe bottle drop: no screen was ever opened",
                !hasEvent(game, "C16 OPEN_INVENTORY"));
        check("exe bottle drop: no command was ever sent",
                game.serverReceived.isEmpty() && !hasEvent(game, "C01 ChatMessage"));
        check("exe bottle drop: the potion was never touched",
                game.slots[37] != null && game.slots[37].id == SimGame.POTION);
        game.shutdown();
    }

    /**
     * v4.4.4 THE MULTI-SLOT WHOLE-STACK EXE DROP: bottles in TWO hotbar
     * slots (a 3-stack and a 2-stack) empty in ONE op - one Ctrl+Q chord
     * per stack (two presses total), the held slot restored once at the
     * end. Fallback coverage: with a helper that predates MCHORD the flow
     * taps the drop key once per item (v4.4.3 behaviour), and with
     * whole-stack OFF exactly ONE item drops per op.
     */
    private static void scenarioExeWholeStackDrop() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.slots[41] = new SimGame.Stack(SimGame.BOTTLE, 3, 0, 0);  // hotbar slot 6
        game.slots[42] = new SimGame.Stack(SimGame.BOTTLE, 2, 0, 0);  // hotbar slot 7
        SimLink link = new SimLink(game);
        final RepairBrain.NativeResult[] cap = new RepairBrain.NativeResult[1];
        BottleDropFlow flow = new BottleDropFlow(game, link, 5,
                new RepairBrain.ItemView(SimGame.BOTTLE, 3, 0, 0), 0, true,
                new BottleDropFlow.Listener() {
                    public void onDropFinished(RepairBrain.NativeResult r) {
                        cap[0] = r;
                    }
                });
        flow.run();
        RepairBrain.NativeResult r = cap[0];

        check("exe multi-slot: success", r != null && r.success);
        check("exe multi-slot: the note counts ALL five bottles and BOTH slots",
                r != null && r.note != null && r.note.contains("5 empty bottle(s)")
                        && r.note.contains("slot(s) 6+7"));
        check("exe multi-slot: both slots are EMPTY after ONE op",
                game.slots[41] == null && game.slots[42] == null);
        check("exe multi-slot: exactly TWO chord presses (one per stack)",
                countEvents(game, "C07 DROP_ALL_ITEMS") == 2
                        && countEvents(game, "C07 DROP_ITEM") == 0);
        check("exe multi-slot: the sword is the held item again", game.currentItem == 0);
        check("exe multi-slot: no screen was ever opened",
                !hasEvent(game, "C16 OPEN_INVENTORY"));
        check("exe multi-slot: the potion was never touched",
                game.slots[37] != null && game.slots[37].id == SimGame.POTION);
        game.shutdown();

        // OLD-HELPER FALLBACK: chordSupported=false models a pre-4.2.0 exe
        // (MCHORD answers ERR UNKNOWN) - the flow falls back to per-item taps
        SimGame game2 = new SimGame();
        game2.standardBody();
        game2.slots[41] = new SimGame.Stack(SimGame.BOTTLE, 3, 0, 0);
        SimLink link2 = new SimLink(game2);
        link2.chordSupported = false;
        final RepairBrain.NativeResult[] cap2 = new RepairBrain.NativeResult[1];
        BottleDropFlow flow2 = new BottleDropFlow(game2, link2, 5,
                new RepairBrain.ItemView(SimGame.BOTTLE, 3, 0, 0), 0, true,
                new BottleDropFlow.Listener() {
                    public void onDropFinished(RepairBrain.NativeResult r2) {
                        cap2[0] = r2;
                    }
                });
        flow2.run();
        check("old-helper fallback: success", cap2[0] != null && cap2[0].success);
        check("old-helper fallback: the chord was tried and refused",
                hasItem(link2.sent, "chord 0xa2 0x51 -> ERR UNKNOWN"));
        check("old-helper fallback: THREE real taps empty the stack",
                countEvents(game2, "C07 DROP_ITEM") == 3
                        && countEvents(game2, "C07 DROP_ALL_ITEMS") == 0
                        && game2.slots[41] == null);
        check("old-helper fallback: the sword is the held item again",
                game2.currentItem == 0);
        game2.shutdown();

        // whole-stack OFF: the v4.3.0 one-item behaviour
        SimGame game3 = new SimGame();
        game3.standardBody();
        game3.slots[41] = new SimGame.Stack(SimGame.BOTTLE, 3, 0, 0);
        SimLink link3 = new SimLink(game3);
        final RepairBrain.NativeResult[] cap3 = new RepairBrain.NativeResult[1];
        BottleDropFlow flow3 = new BottleDropFlow(game3, link3, 5,
                new RepairBrain.ItemView(SimGame.BOTTLE, 3, 0, 0), 0, false,
                new BottleDropFlow.Listener() {
                    public void onDropFinished(RepairBrain.NativeResult r3) {
                        cap3[0] = r3;
                    }
                });
        flow3.run();
        check("one-item mode: success", cap3[0] != null && cap3[0].success);
        check("one-item mode: exactly ONE C07 drop", countEvents(game3, "C07 DROP_ITEM") == 1);
        check("one-item mode: TWO bottles stay in the slot",
                game3.slots[41] != null && game3.slots[41].id == SimGame.BOTTLE
                        && game3.slots[41].count == 2);
        game3.shutdown();
    }

    /**
     * v4.6.4 THE PRESS-TIME SCREEN GUARD (the 2026-12 audit's defect class
     * "invariant checked at planning time, not at press time" applied to the
     * bottle op): the op verified ONE clear screen at its start, but its
     * presses run seconds later (the held-slot round trip, up to 64 taps, the
     * final restore). A player who opens their own inventory mid-op would
     * have the flow's next Q land in THAT screen - vanilla
     * GuiContainer.keyTyped drops the hovered item (the sword in this test,
     * cursor parked over its cell). The flow must re-verify the clear screen
     * at PRESS time and abort cleanly: no C07 at all (in-game or from a
     * GUI), the hovered stack untouched, nothing pressed while a screen is
     * up - and the held-slot restore is skipped, never pressed into the GUI.
     */
    private static void scenarioExeBottleDropScreenRace() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.slots[41] = new SimGame.Stack(SimGame.BOTTLE, 3, 0, 0);  // hotbar slot 6
        SimLink link = new SimLink(game);
        // the player opens their inventory the moment the bottle is selected,
        // with the cursor parked over the SWORD (container slot 36)
        game.onHeldChange = () -> {
            if (game.currentItem == 5 && game.screen == SimGame.SCREEN_NONE) {
                game.screen = GamePort.SCREEN_INVENTORY;
                int gx = game.guiLeft() + SimGame.SLOT_X[36] + 8;
                int gy = game.guiTop() + SimGame.SLOT_Y[36] + 8;
                game.cursorX = SimGame.WIN_X + gx * SimGame.WIN_W / SimGame.GUI_W;
                game.cursorY = SimGame.WIN_Y + gy * SimGame.WIN_H / SimGame.GUI_H;
            }
        };
        final RepairBrain.NativeResult[] cap = new RepairBrain.NativeResult[1];
        BottleDropFlow flow = new BottleDropFlow(game, link, 5,
                new RepairBrain.ItemView(SimGame.BOTTLE, 3, 0, 0), 0, true,
                new BottleDropFlow.Listener() {
                    public void onDropFinished(RepairBrain.NativeResult r) {
                        cap[0] = r;
                    }
                });
        flow.run();
        RepairBrain.NativeResult r = cap[0];

        check("drop screen race: the op FAILED cleanly", r != null && !r.success);
        check("drop screen race: the abort names the open screen and the drop key",
                r != null && r.failReason != null
                        && r.failReason.contains("a screen is open")
                        && r.failReason.contains("drop key"));
        check("drop screen race: NO C07 was ever sent (in-game or into a GUI)",
                countEvents(game, "C07") == 0);
        check("drop screen race: the hovered sword was NOT dropped from the GUI",
                game.slots[36] != null && game.slots[36].id == 99
                        && game.slots[36].count == 1);
        check("drop screen race: the bottle stack is untouched",
                game.slots[41] != null && game.slots[41].id == SimGame.BOTTLE
                        && game.slots[41].count == 3);
        check("drop screen race: the held-slot restore was skipped, not pressed"
                        + " into the GUI (the held slot stays on the bottle slot)",
                game.currentItem == 5);
        check("drop screen race: the player's screen is still theirs (never touched)",
                game.screenKind() == GamePort.SCREEN_INVENTORY);
        game.shutdown();
    }

    /**
     * v4.6.4: a bottle slot whose keybind is bound to a MOUSE button cannot
     * be selected by the helper - the op refuses the WHOLE run up front (the
     * scan checks every bottle slot before anything is pressed), so a
     * mouse-bound slot can never strand a half-cleared hotbar.
     */
    private static void scenarioBottleMouseBoundSlot() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.slots[41] = new SimGame.Stack(SimGame.BOTTLE, 3, 0, 0);  // hotbar slot 6
        game.slots[42] = new SimGame.Stack(SimGame.BOTTLE, 2, 0, 0);  // hotbar slot 7
        game.hotbarKeyMouseBound[5] = true;   // slot 6's key is a mouse button
        SimLink link = new SimLink(game);
        final RepairBrain.NativeResult[] cap = new RepairBrain.NativeResult[1];
        BottleDropFlow flow = new BottleDropFlow(game, link, 5,
                new RepairBrain.ItemView(SimGame.BOTTLE, 3, 0, 0), 0, true,
                new BottleDropFlow.Listener() {
                    public void onDropFinished(RepairBrain.NativeResult r) {
                        cap[0] = r;
                    }
                });
        flow.run();
        RepairBrain.NativeResult r = cap[0];

        check("mouse-bound slot: the op is refused up front",
                r != null && !r.success
                        && r.failReason != null && r.failReason.contains("mouse button"));
        check("mouse-bound slot: NO key was ever pressed (nothing selected,"
                        + " nothing dropped)",
                link.sent.isEmpty() && countEvents(game, "C07") == 0);
        check("mouse-bound slot: both bottle stacks are untouched",
                game.slots[41] != null && game.slots[41].count == 3
                        && game.slots[42] != null && game.slots[42].count == 2);
        check("mouse-bound slot: the held slot never changed",
                game.currentItem == 0);
        game.shutdown();
    }

    /**
     * The bottle-drop gates: a recent attack/use keeps the op off (it swaps
     * the held item - it must never fight spam clicking for the hand), no
     * bottle means no op, and the config switch turns the feature off.
     */
    private static void scenarioBrainBottleGating() {
        // recent combat: the op must not start
        PacketSim combat = new PacketSim();
        combat.hotbar[5] = new RepairBrain.ItemView(SimGame.BOTTLE, 1, 0, 0);
        combat.bottleSlot = 5;
        combat.ticksSinceCombat = 5;   // attacked 1/4 s ago
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, false,
                60, true, 0, 600, true);
        runIdleTicks(brain, combat, 40);
        check("bottle gating: a recent attack keeps the drop off",
                combat.dropped == 0 && !brain.isBusy());

        // calm, but the config is off: no op
        PacketSim quiet = new PacketSim();
        quiet.hotbar[5] = new RepairBrain.ItemView(SimGame.BOTTLE, 1, 0, 0);
        quiet.bottleSlot = 5;
        quiet.ticksSinceCombat = 1000;
        RepairBrain brainOff = brainFull(160, "(?i)(has been repaired)", 8, false,
                60, true, 0, 600, false);
        runIdleTicks(brainOff, quiet, 40);
        check("bottle gating: dropEmptyBottles=false keeps the bottles",
                quiet.dropped == 0 && quiet.hotbar[5].id == SimGame.BOTTLE);

        // calm + enabled, but no bottle in the hotbar: no op, no chat noise
        PacketSim none = new PacketSim();
        none.bottleSlot = -1;
        none.ticksSinceCombat = 1000;
        RepairBrain brain3 = brainFull(160, "(?i)(has been repaired)", 8, false,
                60, true, 0, 600, true);
        runIdleTicks(brain3, none, 40);
        check("bottle gating: no bottle - no op, no chat noise",
                none.dropped == 0 && none.chatKinds.isEmpty());

        // the repair flow has priority: a busy brain never starts a drop
        PacketSim busy = new PacketSim();
        busy.hotbar[5] = new RepairBrain.ItemView(SimGame.BOTTLE, 1, 0, 0);
        busy.bottleSlot = 5;
        busy.ticksSinceCombat = 1000;
        RepairBrain brain4 = brainFull(160, "(?i)(has been repaired)", 8, false,
                60, true, 0, 600, true);
        brain4.requestManualRepair(busy.snapshot(), busy, false);
        check("bottle gating: the brain is busy with the repair flow", brain4.isBusy());
        runPacketTicks(brain4, busy, 60);   // the hold completes (autoWearBack off)
        check("bottle gating: the repair hold ran, no drop happened during it",
                busy.hotbar[8] != null && busy.hotbar[8].id == SimGame.HELMET
                        && busy.dropped == 0);
    }

    /**
     * v4.4.0 SEMI mode, packet path: the brain stages + holds the piece and
     * then sends the repair command TWICE itself (the S_SEND phase), then
     * watches the durability and wears the piece back when the repair lands.
     * Every send goes out through the chat-Enter mirror with the piece still
     * verified in the staging slot.
     */
    private static void scenarioPacketSemiDoubleSend() {
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 200, true,
                0, 600, false, RepairBrain.MODE_SEMI);
        String reason = brain.requestManualRepair(sim.snapshot(), sim, false);
        check("semi: flow started", reason == null && brain.isBusy());
        runPacketTicks(brain, sim, 60);   // swap + hold + both sends + enter WATCH
        check("semi: the piece is HELD in the staging slot",
                sim.hotbar[8] != null && sim.hotbar[8].id == SimGame.HELMET
                        && sim.hotbar[8].damage == 200);
        check("semi: the repair command was sent EXACTLY TWICE",
                sim.sentChats.size() == 2
                        && "/repair hand".equals(sim.sentChats.get(0))
                        && "/repair hand".equals(sim.sentChats.get(1)));
        check("semi: the brain is watching after the sends", brain.isBusy());
        // the repair lands (the server's durability sync after the command)
        sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        runPacketTicks(brain, sim, 400);
        check("semi: the brain returned to IDLE", !brain.isBusy());
        check("semi: no THIRD send happened", sim.sentChats.size() == 2);
        check("semi: two armor-slot swap clicks (unequip + restore)",
                sim.swapClicks.size() == 2 && sim.swapClicks.get(1)[0] == 5);
        check("semi: the helmet is back on the body REPAIRED",
                sim.armor[3] != null && sim.armor[3].id == SimGame.HELMET
                        && sim.armor[3].damage == 0);
        check("semi: the staging slot is empty", sim.hotbar[8].id == -1);
        check("semi: the success line reports the repair",
                sim.chatKinds.contains("success")
                        && sim.chatMessages.toString().contains("repaired"));
    }

    /**
     * v4.4.0: the FIRST send already repaired the piece during the gap -
     * the second send is skipped (never a wasted command), the flow goes
     * straight to the verified wear-back.
     */
    private static void scenarioPacketSemiFirstSendRepairs() {
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 200, true,
                0, 600, false, RepairBrain.MODE_SEMI);
        brain.requestManualRepair(sim.snapshot(), sim, false);
        // tick until the FIRST send happened, but not past the send gap
        for (int i = 0; i < 60 && sim.sentChats.isEmpty(); i++) {
            brain.tick(sim.snapshot(), sim);
        }
        check("semi gap: the first send went out", sim.sentChats.size() == 1);
        // the server repaired the held piece before the gap ended
        sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        runPacketTicks(brain, sim, 400);
        check("semi gap: the second send was SKIPPED", sim.sentChats.size() == 1);
        check("semi gap: the helmet is back on the body REPAIRED",
                sim.armor[3] != null && sim.armor[3].id == SimGame.HELMET
                        && sim.armor[3].damage == 0);
        check("semi gap: the brain returned to IDLE", !brain.isBusy());
    }

    /**
     * v4.4.5 THE FASTER SEMI REPAIR: the send gap is POLLED every tick, so
     * when the first send's repair lands mid-gap the flow skips send #2 and
     * starts the wear-back IMMEDIATELY - the restore swap goes out well
     * before the old fixed 15-tick gap would have expired. Same verified
     * end state, none of the dead waiting.
     */
    private static void scenarioPacketSemiFastGap() {
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 200, true,
                0, 600, false, RepairBrain.MODE_SEMI);
        brain.requestManualRepair(sim.snapshot(), sim, false);
        int firstSendAt = -1;
        int restoreAt = -1;
        boolean repaired = false;
        for (int i = 0; i < 200 && !(restoreAt >= 0 && !brain.isBusy()); i++) {
            if (firstSendAt >= 0 && !repaired && sim.sentChats.size() == 1) {
                // the server repairs the held piece on the tick after send #1
                sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
                repaired = true;
            }
            brain.tick(sim.snapshot(), sim);
            if (firstSendAt < 0 && sim.sentChats.size() == 1) firstSendAt = i;
            if (sim.swapClicks.size() == 2 && restoreAt < 0) restoreAt = i;
        }
        check("fast gap: the first send went out", firstSendAt >= 0);
        check("fast gap: the second send was SKIPPED", sim.sentChats.size() == 1);
        check("fast gap: the wear-back started BEFORE the old fixed gap expired",
                restoreAt >= 0 && firstSendAt >= 0
                        && restoreAt - firstSendAt < RepairBrain.SEND_GAP_TICKS);
        check("fast gap: the helmet is back on the body REPAIRED",
                sim.armor[3] != null && sim.armor[3].id == SimGame.HELMET
                        && sim.armor[3].damage == 0);
        check("fast gap: the brain returned to IDLE", !brain.isBusy());
        check("fast gap: the success line reports the repair",
                sim.chatKinds.contains("success")
                        && sim.chatMessages.toString().contains("repaired"));
    }

    /**
     * v4.4.5 THE FAST RE-ARM: after a CONFIRMED repaired re-equip the
     * repair key works again after the short repeat gap (10 ticks) instead
     * of the full cooldown (20) - the whole set repairs one piece after
     * another with none of the old dead second. A FAILED flow keeps the
     * full quiet-down.
     */
    private static void scenarioSuccessFastRearm() {
        // a verified semi repair first (the helmet, sent twice)
        PacketSim sim = new PacketSim();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 200, true,
                0, 600, false, RepairBrain.MODE_SEMI);
        brain.requestManualRepair(sim.snapshot(), sim, false);
        runPacketTicks(brain, sim, 60);   // swap + hold + both sends
        sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        runPacketTicks(brain, sim, 200);
        check("re-arm: the first repair finished verified", !brain.isBusy()
                && sim.armor[3] != null && sim.armor[3].damage == 0);
        // the next piece is refused while the repeat gap runs...
        check("re-arm: refused during the repeat gap",
                "cooldown".equals(brain.requestManualRepair(sim.snapshot(), sim, false)));
        // ...and accepted the tick the gap has passed - the chest (80% left)
        // is now the most damaged piece
        for (int i = 0; i < RepairBrain.REPAIR_REPEAT_GAP_TICKS; i++) {
            brain.tick(sim.snapshot(), sim);
        }
        check("re-arm: accepted right after the gap",
                brain.requestManualRepair(sim.snapshot(), sim, false) == null);
        for (int i = 0; i < 200 && !(!brain.isBusy() && sim.swapClicks.size() >= 4); i++) {
            if (sim.sentChats.size() == 3 && sim.hotbar[8] != null
                    && sim.hotbar[8].id == SimGame.CHEST) {
                // the server repairs the held chest on the tick after send #1
                sim.hotbar[8] = new RepairBrain.ItemView(SimGame.CHEST, 1, 0, 500);
            }
            brain.tick(sim.snapshot(), sim);
        }
        check("re-arm: the chest was staged, repaired and worn back",
                sim.armor[2] != null && sim.armor[2].id == SimGame.CHEST
                        && sim.armor[2].damage == 0 && sim.swapClicks.size() == 4);
        check("re-arm: the success line reports the chest",
                sim.chatKinds.contains("success")
                        && sim.chatMessages.toString().contains("chestplate"));

        // a FAILED flow keeps the full quiet-down: past the repeat gap the
        // next request is STILL refused
        PacketSim fail = new PacketSim();
        fail.rejectSwap = true;
        RepairBrain failBrain = brain(160);
        failBrain.requestManualRepair(fail.snapshot(), fail, false);
        runPacketTicks(failBrain, fail, 200);
        check("re-arm: the failed flow ended", !failBrain.isBusy());
        for (int i = 0; i < RepairBrain.REPAIR_REPEAT_GAP_TICKS; i++) {
            failBrain.tick(fail.snapshot(), fail);
        }
        check("re-arm: a failure keeps the full cooldown",
                "cooldown".equals(failBrain.requestManualRepair(fail.snapshot(), fail, false)));
    }

    /**
     * v4.4.0 FULL mode, packet path: the durability trigger starts the flow
     * ITSELF below the threshold, the double send repairs, the verified
     * wear-back finishes - all without any key press. A manual/semi brain
     * NEVER triggers itself.
     */
    private static void scenarioPacketFullAutoTrigger() {
        // manual mode: the auto trigger is dead even below the threshold
        PacketSim manual = new PacketSim();
        RepairBrain manualBrain = brainFull(160, "(?i)(has been repaired)", 8, true, 200,
                true, 30, 600, false, RepairBrain.MODE_MANUAL);
        manual.armor[3] = new RepairBrain.ItemView(SimGame.HELMET, 1, 225, 300);
        runIdleTicks(manualBrain, manual, 100);
        check("full auto: manual mode NEVER triggers itself",
                !manualBrain.isBusy() && manual.sentChats.isEmpty()
                        && manual.armor[3].damage == 225);

        // full mode: below 30% the flow starts itself and double-sends
        PacketSim sim = new PacketSim();
        sim.armor[3] = new RepairBrain.ItemView(SimGame.HELMET, 1, 225, 300);
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 200, true,
                30, 600, false, RepairBrain.MODE_FULL);
        runIdleTicks(brain, sim, 40);   // auto start + swap + hold + both sends
        check("full auto: the flow started by itself (idle -> busy)", brain.isBusy());
        check("full auto: the pre-swap hint says 'auto:' and names the piece",
                sim.chatMessages.toString().contains("auto:")
                        && sim.chatMessages.toString().contains("helmet"));
        check("full auto: the repair command was sent TWICE", sim.sentChats.size() == 2);
        sim.hotbar[8] = new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        runPacketTicks(brain, sim, 400);
        check("full auto: the brain returned to IDLE", !brain.isBusy());
        check("full auto: the helmet is back on the body REPAIRED",
                sim.armor[3] != null && sim.armor[3].id == SimGame.HELMET
                        && sim.armor[3].damage == 0);
        check("full auto: no third send", sim.sentChats.size() == 2);
    }

    /**
     * v4.4.0 SEMI mode through the REAL exe engine: after the hold the flow
     * taps the MACRO key itself through the helper. The sim's server
     * repairs the held piece on the first command, so the flow's gap poll
     * sees the damage drop and SKIPS the second tap - one C01, one server
     * repair, the verified wear-back.
     */
    private static void scenarioExeSemiAutoSend() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true,
                0, 600, false, RepairBrain.MODE_SEMI);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("exe semi: success", r != null && r.success);
        check("exe semi: the note reports the repair and the re-equip",
                r != null && r.note != null && r.note.contains("repaired")
                        && r.note.contains("back on your body"));
        check("exe semi: the flow tapped the macro key (one command repaired it)",
                countEvents(game, "C01 ChatMessage") == 1);
        check("exe semi: the second tap was skipped",
                countEvents(game, "MACRO send") == 1);
        check("exe semi: the server repaired the held helmet once",
                countEvents(game, "SERVER repaired held (slot 44)") == 1);
        check("exe semi: the helmet is back in its armor slot REPAIRED",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 0);
        check("exe semi: the staging slot is empty again", game.slots[44] == null);
        check("exe semi: the sword is the held item again", game.currentItem == 0);
        check("exe semi: no screen left open", game.screenKind() == GamePort.SCREEN_NONE);
        check("exe semi: no input guard left active", !InputGuard.isActive());
        game.shutdown();
    }

    /**
     * v4.4.0 SEMI mode, silent server: the first command repairs nothing
     * (the ghost-item race), so the flow taps the macro key a SECOND time
     * after the gap - the double-tap is the point - and the watch then
     * times out and wears the piece back UNREPAIRED with the warning.
     */
    private static void scenarioExeSemiDoubleTapTimeout() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.serverMode = SimGame.ServerMode.SILENT;   // no repair ever lands
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true,
                0, 600, false, RepairBrain.MODE_SEMI);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("exe semi x2: the flow completed", r != null && r.success);
        check("exe semi x2: BOTH macro taps went out (the double send)",
                countEvents(game, "C01 ChatMessage") == 2
                        && countEvents(game, "MACRO send") == 2);
        check("exe semi x2: the note carries the UNREPAIRED warning",
                r != null && r.note != null && r.note.contains("UNREPAIRED"));
        check("exe semi x2: the helmet is back on the body UNREPAIRED",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 200);
        check("exe semi x2: no screen left open", game.screenKind() == GamePort.SCREEN_NONE);
        game.shutdown();
    }

    /**
     * v4.4.1 SEMI mode, swallowed press: the macro key press TICKS the
     * keybind but the drain sends nothing (rebound key eaten by another
     * mod, focus oddity). The flow's MacroSend verification must catch the
     * missing send and the direct-mirror fallback must carry it - exactly
     * ONE C01, the server repairs, the second send is skipped.
     */
    private static void scenarioExeSemiSwallowedPress() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.swallowMacroPress = true;
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true,
                0, 600, false, RepairBrain.MODE_SEMI);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("semi swallowed press: success", r != null && r.success);
        check("semi swallowed press: the note reports the repair",
                r != null && r.note != null && r.note.contains("repaired")
                        && r.note.contains("back on your body"));
        check("semi swallowed press: the drain sent NOTHING",
                countEvents(game, "MACRO send") == 0);
        check("semi swallowed press: the fallback carried the send (one C01)",
                countEvents(game, "C01 ChatMessage") == 1
                        && containsEvent(game, "(direct-mirror fallback)"));
        check("semi swallowed press: the server repaired the held helmet once",
                countEvents(game, "SERVER repaired held (slot 44)") == 1);
        check("semi swallowed press: the helmet is back in its armor slot REPAIRED",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 0);
        check("semi swallowed press: no screen left open",
                game.screenKind() == GamePort.SCREEN_NONE);
        check("semi swallowed press: no input guard left active", !InputGuard.isActive());
        game.shutdown();
    }

    /**
     * v4.4.1 SEMI mode, eaten key events: the posted macro key press never
     * reaches the keybind at all (the live 4.2.0-17 environment - OptiFine/
     * 5zig/mkb patch that surface). Every other exe input still works, so
     * the flow must recover through the direct-mirror fallback at the end
     * of the verify window instead of blind-watching a send that never
     * happened - exactly ONE C01, the repair lands, the second send is
     * skipped.
     */
    private static void scenarioExeSemiEatenKeyEvents() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.eatMacroKeyEvents = true;
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true,
                0, 600, false, RepairBrain.MODE_SEMI);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("semi eaten events: success", r != null && r.success);
        check("semi eaten events: the drain saw no press at all",
                countEvents(game, "MACRO send") == 0);
        check("semi eaten events: the fallback carried the send (one C01)",
                countEvents(game, "C01 ChatMessage") == 1
                        && containsEvent(game, "(direct-mirror fallback)"));
        check("semi eaten events: the helmet is back in its armor slot REPAIRED",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 0);
        check("semi eaten events: no screen left open",
                game.screenKind() == GamePort.SCREEN_NONE);
        game.shutdown();
    }

    /**
     * v4.4.1 SEMI mode, the fallback refused too: the press never produces
     * a send AND the direct mirror refuses. The flow must abort CLEANLY -
     * the rollback puts the UNREPAIRED piece back on the body, and not one
     * packet may reach the server. A send the flow could not confirm is a
     * failure, never a silent "UNREPAIRED" watch timeout.
     */
    private static void scenarioExeSemiFallbackRefused() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.swallowMacroPress = true;
        game.refuseDirectSend = true;
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true,
                0, 600, false, RepairBrain.MODE_SEMI);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("semi fallback refused: the flow FAILED (no unconfirmed send)",
                r != null && !r.success);
        check("semi fallback refused: the failure names the send",
                r != null && r.failReason != null
                        && r.failReason.contains("/repair hand"));
        check("semi fallback refused: nothing reached the server",
                game.serverReceived.isEmpty());
        check("semi fallback refused: the helmet is back on the body UNREPAIRED",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 200);
        check("semi fallback refused: the staging slot is empty", game.slots[44] == null);
        check("semi fallback refused: no screen left open",
                game.screenKind() == GamePort.SCREEN_NONE);
        check("semi fallback refused: no input guard left active", !InputGuard.isActive());
        game.shutdown();
    }

    /**
     * v4.4.1 SEMI mode, foreign command: the handler sent a DIFFERENT
     * command than the flow expected (a mid-flow config reload). The
     * exact-string contract refuses to confirm it and the fallback must
     * NOT pile the expected command on top - the flow aborts, the foreign
     * C01 stays the only one, the rollback re-equips the piece.
     */
    private static void scenarioExeSemiForeignCommand() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.macroSendOverride = "/repair other";
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true,
                0, 600, false, RepairBrain.MODE_SEMI);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("semi foreign command: the flow FAILED", r != null && !r.success);
        check("semi foreign command: the failure names the foreign command",
                r != null && r.failReason != null
                        && r.failReason.contains("/repair other"));
        check("semi foreign command: the foreign C01 is the ONLY one"
                + " (no pile-on)",
                game.serverReceived.size() == 1
                        && "/repair other".equals(game.serverReceived.get(0)));
        check("semi foreign command: the helmet is back on the body UNREPAIRED",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 200);
        check("semi foreign command: no screen left open",
                game.screenKind() == GamePort.SCREEN_NONE);
        game.shutdown();
    }

    /**
     * v4.4.1 SEMI mode, mouse-bound macro key: the helper cannot press it
     * ({@code macroKeyVk()} answers -1). The v4.4.0 flow logged a warning
     * and then watched three dead seconds for a repair only the player
     * could make; now the command goes out through the direct-mirror path
     * immediately - one C01, the repair lands, the second send is skipped.
     */
    private static void scenarioExeSemiMouseBoundMacro() throws Exception {
        SimGame game = new SimGame();
        game.standardBody();
        game.macroKeyMouseBound = true;
        SimLink link = new SimLink(game);
        Capture cap = new Capture();
        RepairBrain brain = brainFull(160, "(?i)(has been repaired)", 8, true, 60, true,
                0, 600, false, RepairBrain.MODE_SEMI);
        NativeFlow flow = new NativeFlow(brain, game, link, 0, 8, 0,
                game.armorView(0), cap, true);
        flow.run();
        RepairBrain.NativeResult r = cap.result;

        check("semi mouse-bound macro: success", r != null && r.success);
        check("semi mouse-bound macro: the note reports the repair",
                r != null && r.note != null && r.note.contains("repaired")
                        && r.note.contains("back on your body"));
        check("semi mouse-bound macro: the direct send carried the command (one C01)",
                countEvents(game, "C01 ChatMessage") == 1
                        && containsEvent(game, "(direct-mirror fallback)")
                        && countEvents(game, "MACRO send") == 0);
        check("semi mouse-bound macro: the helmet is back in its armor slot REPAIRED",
                game.slots[5] != null && game.slots[5].id == SimGame.HELMET
                        && game.slots[5].damage == 0);
        check("semi mouse-bound macro: the staging slot is empty", game.slots[44] == null);
        check("semi mouse-bound macro: no screen left open",
                game.screenKind() == GamePort.SCREEN_NONE);
        game.shutdown();
    }

    /** Snapshot with a custom helmet damage (for the auto-trigger thresholds). */
    private static RepairBrain.Snapshot snapshotWithHelmetDamage(RepairBrain.ItemView[] hotbar,
                                                                 int damage, int maxDamage) {
        RepairBrain.ItemView[] main = new RepairBrain.ItemView[27];
        for (int i = 0; i < 27; i++) main[i] = emptyView();
        RepairBrain.ItemView[] armor = new RepairBrain.ItemView[4];
        armor[3] = new RepairBrain.ItemView(SimGame.HELMET, 1, damage, maxDamage);
        armor[2] = new RepairBrain.ItemView(SimGame.CHEST, 1, 100, 500);
        armor[1] = new RepairBrain.ItemView(SimGame.LEGS, 1, 50, 450);
        armor[0] = new RepairBrain.ItemView(SimGame.BOOTS, 1, 0, 400);
        boolean[] keyUsable = new boolean[9];
        for (int i = 0; i < 9; i++) keyUsable[i] = true;
        return new RepairBrain.Snapshot(true, true, false, 0, hotbar, main, armor,
                new String[0], true, true, keyUsable, 1);
    }

    /**
     * Relaxed click-safety check for the v4.3.0 flows: every digit pressed
     * with the inventory open was over one of the EXPECTED slots (the armor
     * slot for the swaps, the staging hotbar slot for the relocation).
     */
    private static boolean digitPressesAllOver(SimGame game, int[] allowedSlots) {
        if (game.digitPressesInInventory.isEmpty()) return false;
        for (int[] p : game.digitPressesInInventory) {
            boolean ok = false;
            for (int allowed : allowedSlots) {
                if (p[1] == allowed) ok = true;
            }
            if (!ok) return false;
        }
        return true;
    }

    // ==================================================================
    // v4.7.0 TARGET PERSISTENCE - the pure TargetEngine, the exact class
    // the AimAssistHandler runs, against deterministic candidate sets.
    // ==================================================================

    /** One engine candidate with a name token (readable failures). */
    private static TargetEngine.Candidate cand(String name, double distance,
                                               double yawDiff, boolean visible) {
        return new TargetEngine.Candidate(name, distance, yawDiff, 0.0, visible);
    }

    private static java.util.List<TargetEngine.Candidate> cands(TargetEngine.Candidate... cs) {
        return java.util.Arrays.asList(cs);
    }

    private static void scenarioTargetEngine() {
        System.out.println("\n-- target engine (v4.7.0 target persistence) --");
        // fov 90 -> strict half-cone 45, retention half-cone 45*1.25+10
        double fov = 90.0;
        double range = 4.0;

        // 1. plain acquisition: the closest visible candidate in cone wins
        TargetEngine e = new TargetEngine();
        TargetEngine.Decision d = e.update(cands(
                cand("far", 3.8, 30, true), cand("near", 2.0, 20, true)), range, fov);
        check("engine: acquires the closest visible candidate",
                d.target == "near" && d.aim);

        // 2. retention: a marginally closer newcomer does NOT steal the lock
        d = e.update(cands(cand("near", 2.0, 20, true), cand("newcomer", 1.9, 25, true)),
                range, fov);
        check("engine: a marginally closer newcomer is ignored (stability)",
                d.target == "near");
        // and the lead keeps trading without a switch
        for (int i = 0; i < 6; i++) {
            boolean nearCloser = i % 2 == 0;
            d = e.update(cands(
                    cand("near", nearCloser ? 1.9 : 2.1, 20, true),
                    cand("newcomer", nearCloser ? 2.1 : 1.9, 25, true)), range, fov);
            if (d.target != "near") break;
        }
        check("engine: the lock survives repeated distance flips",
                d.target == "near");

        // 3. meaningful switch: a newcomer at <= 70% of the distance takes over
        d = e.update(cands(cand("near", 2.0, 20, true), cand("face", 1.3, 10, true)),
                range, fov);
        check("engine: a meaningfully closer newcomer takes over",
                d.target == "face");
        // and the old target being marginally closer again does not win back
        d = e.update(cands(cand("near", 1.2, 20, true), cand("face", 1.3, 10, true)),
                range, fov);
        check("engine: the new lock is not traded back",
                d.target == "face");

        // 4. range retention margin: beyond the strict range but inside
        //    range*1.25 the lock holds; beyond the margin it drops
        e = new TargetEngine();
        d = e.update(cands(cand("a", 3.0, 20, true)), range, fov);
        d = e.update(cands(cand("a", 4.5, 20, true)), range, fov);
        check("engine: the lock holds inside the retention range margin",
                d.target == "a" && d.aim);
        d = e.update(cands(cand("a", 5.2, 20, true)), range, fov);
        check("engine: beyond the retention margin the target is released",
                d.target == null);

        // 5. cone retention margin: just outside the strict cone stays
        //    locked; deep outside the margin drops
        e = new TargetEngine();
        d = e.update(cands(cand("a", 3.0, 40, true)), range, fov);
        d = e.update(cands(cand("a", 3.0, 55, true)), range, fov);
        check("engine: the lock holds just outside the strict cone",
                d.target == "a");
        d = e.update(cands(cand("a", 3.0, 80, true)), range, fov);
        check("engine: far outside the cone margin the target is released",
                d.target == null);

        // 6. line-of-sight grace: a just-obstructed target is KEPT with the
        //    camera frozen (aim=false, never tracked through the wall),
        //    and the grace expiring releases it
        e = new TargetEngine();
        d = e.update(cands(cand("a", 3.0, 20, true)), range, fov);
        d = e.update(cands(cand("a", 3.0, 20, false)), range, fov);
        check("engine: an obstructed target is kept but NOT aimed at (freeze)",
                d.target == "a" && !d.aim);
        for (int i = 0; i < 8; i++) {
            d = e.update(cands(cand("a", 3.0, 20, false)), range, fov);
        }
        check("engine: the freeze holds through the grace window",
                d.target == "a" && !d.aim);
        d = e.update(cands(cand("a", 3.0, 20, false)), range, fov);
        d = e.update(cands(cand("a", 3.0, 20, false)), range, fov);
        check("engine: the grace expiring releases the obstructed target",
                d.target == null);
        // sight returning inside the grace resumes aiming
        e = new TargetEngine();
        e.update(cands(cand("a", 3.0, 20, true)), range, fov);
        e.update(cands(cand("a", 3.0, 20, false)), range, fov);
        d = e.update(cands(cand("a", 3.0, 20, true)), range, fov);
        check("engine: sight returning inside the grace resumes the aim",
                d.target == "a" && d.aim);

        // 7. blocked incumbent vs newcomer: while the incumbent is unseen,
        //    a newcomer must at least match its distance to take over
        e = new TargetEngine();
        e.update(cands(cand("a", 3.0, 20, true)), range, fov);
        d = e.update(cands(cand("a", 3.0, 20, false), cand("far-new", 3.2, 15, true)),
                range, fov);
        check("engine: an unseen incumbent keeps the slot against a farther newcomer",
                d.target == "a" && !d.aim);
        d = e.update(cands(cand("a", 3.0, 20, false), cand("near-new", 2.5, 15, true)),
                range, fov);
        check("engine: an as-close visible newcomer takes over the frozen slot",
                d.target == "near-new" && d.aim);

        // 8. an unseen candidate is never ACQUIRED
        e = new TargetEngine();
        d = e.update(cands(cand("ghost", 2.0, 10, false)), range, fov);
        check("engine: an unseen candidate is never acquired",
                d.target == null);

        // 9. the target vanishing from the candidate list (dead, ignored,
        //    toggled off) drops the lock the same tick - no grace
        e = new TargetEngine();
        d = e.update(cands(cand("a", 3.0, 20, true), cand("b", 3.4, 30, true)),
                range, fov);
        check("engine: sanity - a was acquired", d.target == "a");
        d = e.update(cands(cand("b", 3.4, 30, true)), range, fov);
        check("engine: a vanished target drops instantly and b is acquired",
                d.target == "b" && d.aim);

        // 10. reset clears everything (suppression / world change)
        e.reset();
        d = e.update(cands(cand("a", 3.0, 20, true)), range, fov);
        check("engine: reset clears the lock", d.target == "a"); // re-acquired fresh
        e.reset();
        check("engine: reset clears the token", e.currentTarget() == null);

        // 11. out-of-cone candidates are never acquired even when closest
        e = new TargetEngine();
        d = e.update(cands(cand("behind", 1.0, 80, true), cand("front", 3.5, 10, true)),
                range, fov);
        check("engine: an out-of-cone candidate is never acquired",
                d.target == "front");

        // 12. retention can hold a target that left the strict cone while
        //     nothing else is visible; a strict candidate appearing then
        //     switches only per the meaningful-switch bar
        e = new TargetEngine();
        e.update(cands(cand("a", 3.0, 20, true)), range, fov);
        d = e.update(cands(cand("a", 3.0, 44, true)), range, fov);
        check("engine: the lock holds at the strict cone edge",
                d.target == "a");
    }

    /**
     * v4.7.0 THE AIM FREEZE BRACKET: the wear-back's right-click window
     * freezes the aim assist (a rotation between the crosshair read and
     * the click turns the equip into an interact). The bracket must hold
     * the freeze for exactly its own duration - including through an
     * abort - or the assist would be dead forever.
     */
    private static void scenarioAimFreezeBracket() throws Exception {
        check("aim freeze: idle by default", !NativeFlow.isAimFrozen());
        final boolean[] insideSaw = new boolean[1];
        boolean result = NativeFlow.runWithAimFrozen(new NativeFlow.GuardedAction() {
            public boolean run() {
                insideSaw[0] = NativeFlow.isAimFrozen();
                return true;
            }
        });
        check("aim freeze: frozen inside the bracket", insideSaw[0]);
        check("aim freeze: the bracket returns the action's result", result);
        check("aim freeze: released after the bracket", !NativeFlow.isAimFrozen());
        boolean threw = false;
        try {
            NativeFlow.runWithAimFrozen(new NativeFlow.GuardedAction() {
                public boolean run() throws NativeFlow.Abort {
                    if (NativeFlow.isAimFrozen()) {
                        throw new NativeFlow.Abort("simulated mid-click abort");
                    }
                    return false;
                }
            });
        } catch (NativeFlow.Abort a) {
            threw = true;
        }
        check("aim freeze: a mid-bracket abort propagates", threw);
        check("aim freeze: released after the abort", !NativeFlow.isAimFrozen());
    }

    /**
     * 5.0.0: the external aim's degrees-to-mouse-counts conversion. The
     * vanilla chain (verified against the decompiled stable_22 sources) is
     * EntityRenderer f1 = (sens*0.6+0.2)^3 * 8 -> Entity.setAngles scales by
     * 0.15, yaw ADDS, pitch SUBTRACTS (and clamps to +-90). The conversion
     * must invert exactly that chain so the camera lands where the built-in
     * assist's per-tick correction would have put it.
     */
    private static void scenarioAimMouseMath() {
        System.out.println("\n-- aim mouse math (5.0.0 external aim conversion) --");

        // the count factor at the default sensitivity: (0.5*0.6+0.2)^3*8
        // = 0.5^3 * 8 = 1.0 -> one count = 0.15 camera degrees
        check("aimmath: count factor at sens 0.5 is 1.0",
                AimMouseMath.countFactor(0.5F) == 1.0D);
        check("aimmath: one count = 0.15 degrees at sens 0.5 (yaw)",
                AimMouseMath.yawCounts(0.5F, 0.15) == 1);
        // 10 degrees of yaw correction -> 10/0.15 = 66.66 -> rounds to 67
        check("aimmath: 10 degrees of yaw convert to 67 counts",
                AimMouseMath.yawCounts(0.5F, 10.0) == 67);
        // yaw direction: a positive correction (turn toward increasing yaw)
        // is positive counts; negative is negative counts
        check("aimmath: yaw keeps its sign",
                AimMouseMath.yawCounts(0.5F, -10.0) == -67);

        // pitch: SendInput dy is TOP-DOWN (positive = mouse down) while
        // LWJGL's Mouse Y is bottom-up, so the vanilla chain nets out to:
        // a positive SendInput dy RAISES the pitch (looks down) - which is
        // exactly vanilla (mouse down looks down). A positive pitch
        // correction (target below the crosshair) therefore converts to a
        // POSITIVE dy.
        check("aimmath: positive pitch correction -> positive dy",
                AimMouseMath.pitchCounts(0.5F, false, 10.0) == 67);
        check("aimmath: negative pitch correction -> negative dy",
                AimMouseMath.pitchCounts(0.5F, false, -10.0) == -67);
        // invertMouse flips the dy exactly like the renderer does
        check("aimmath: invertMouse flips the dy sign",
                AimMouseMath.pitchCounts(0.5F, true, 10.0) == -67
                        && AimMouseMath.pitchCounts(0.5F, true, -10.0) == 67);

        // the round trip: counts -> the camera change the vanilla chain
        // produces -> must match the requested degrees within one count of
        // rounding error (0.023 degrees at sens 0.5)
        double sens = 0.3F;
        double f1 = AimMouseMath.countFactor((float) sens);
        double requested = 6.5D;   // degrees of yaw
        int counts = AimMouseMath.yawCounts((float) sens, requested);
        double applied = counts * f1 * 0.15D;
        check("aimmath: yaw round trip within one count (sens 0.3)",
                Math.abs(applied - requested) <= f1 * 0.15D / 2.0D + 1.0E-9);

        // small corrections may round to zero counts - the handler treats
        // that as "nothing to move this tick" and stays on the external path
        check("aimmath: sub-count corrections round to zero counts",
                AimMouseMath.yawCounts(0.5F, 0.05) == 0
                        && AimMouseMath.pitchCounts(0.5F, false, 0.05) == 0);

        // the degenerate sensitivity guard
        check("aimmath: isConvertible true across the slider range",
                AimMouseMath.isConvertible(0.0F) && AimMouseMath.isConvertible(0.5F)
                        && AimMouseMath.isConvertible(1.0F));

        // the silent mode mirrors the built-in setAngles scaling: the
        // silent path applies 0.15 of the correction on yaw, and -0.15 on
        // pitch (the original implementation's direction quirk, kept for
        // 1:1 behavior) - the handler folds the factors in before
        // converting, which is exactly the built-in's effective camera
        // change: setAngles(d) moves yaw by d*0.15 and pitch by -d*0.15.
        double yawSilentCounts = AimMouseMath.yawCounts(0.5F, 2.0 * 0.15);
        double yawSilentApplied = yawSilentCounts * 1.0D * 0.15D;
        check("aimmath: silent yaw applies 0.15x like setAngles",
                Math.abs(yawSilentApplied - 2.0 * 0.15) <= 0.15D / 2.0D);
    }

    // ------------------------------------------------------------ text macros

    /**
     * 5.1.0: the 5zig-derived text-macro module, headless end to end:
     * the store round-trip, sanitization, damaged-file recovery, the
     * chord latch state machine and the key-capture helpers. The MC
     * glue (fire -> send/prefill) runs in the live game only.
     */
    private static void scenarioTextMacros() throws Exception {
        System.out.println();
        System.out.println("== TEXT MACROS (5zig-derived) ==");
        File dir = Files.createTempDirectory("ar-macros").toFile();
        File store = new File(dir, "macros.json");

        // a clean save -> load round trip keeps chords, messages, autoSend
        List<TextMacro> written = new ArrayList<TextMacro>();
        List<Integer> chord = new ArrayList<Integer>();
        chord.add(30); chord.add(18); // A + E, unsorted on purpose
        written.add(new TextMacro(chord, "/kit pvp", true));
        List<Integer> chord2 = new ArrayList<Integer>();
        chord2.add(35);
        written.add(new TextMacro(chord2, "gg", false));
        check("macros: save succeeded", MacroStore.save(store, written));
        List<TextMacro> read = MacroStore.load(store);
        check("macros: round trip keeps both entries", read.size() == 2);
        check("macros: chord re-sorted on save", read.get(0).getKeys().size() == 2
                && read.get(0).getKeys().get(0) == 18
                && read.get(0).getKeys().get(1) == 30);
        check("macros: message kept", "/kit pvp".equals(read.get(0).getMessage()));
        check("macros: autoSend kept", read.get(0).isAutoSend());
        check("macros: prefill flag kept", !read.get(1).isAutoSend());
        check("macros: loaded latches start re-armed", !read.get(0).pressed);

        // sanitization: dups, >5 keys, oversized message, empty entries
        List<Integer> dup = new ArrayList<Integer>();
        dup.add(30); dup.add(30); dup.add(18);
        List<Integer> long_chord = new ArrayList<Integer>();
        for (int k = 60; k < 70; k++) long_chord.add(k);
        String huge = "";
        for (int i = 0; i < 300; i++) huge += "x";
        List<TextMacro> messy = new ArrayList<TextMacro>();
        messy.add(new TextMacro(dup, huge, true));            // capped everywhere
        messy.add(new TextMacro(new ArrayList<Integer>(), "", true)); // empty
        messy.add(new TextMacro(long_chord, "hi", true));     // 10 keys -> 5
        MacroStore.sanitize(messy);
        check("macros: empty entry dropped by sanitize", messy.size() == 2);
        check("macros: duplicate keys deduped", messy.get(0).getKeys().size() == 2);
        check("macros: message capped at the chat limit",
                messy.get(0).getMessage().length() == MacroStore.MAX_MESSAGE);
        check("macros: chord capped at five keys",
                messy.get(1).getKeys().size() == MacroKeys.MAX_KEYS);

        // a damaged file is quarantined, the store starts empty
        Files.write(store.toPath(),
                "{\"macros\":[{\"keys\":[30], \"message\": ".getBytes(StandardCharsets.UTF_8));
        List<TextMacro> broken = MacroStore.load(store);
        check("macros: damaged file loads as empty", broken.isEmpty());
        check("macros: damaged file quarantined as .broken",
                new File(dir, "macros.json.broken").isFile() && !store.isFile());
        new File(dir, "macros.json.broken").delete();

        // the chord state machine: fire once per hold, re-arm on release
        List<TextMacro> live = new ArrayList<TextMacro>();
        List<Integer> c = new ArrayList<Integer>();
        c.add(30); c.add(32); // A + D held together
        TextMacro chordMacro = new TextMacro(c, "hello", true);
        TextMacro single = new TextMacro(new ArrayList<Integer>(), "one", true);
        single.getKeys().add(33);
        TextMacro unfinished = new TextMacro(new ArrayList<Integer>(), "no keys", true);
        live.add(chordMacro); live.add(single); live.add(unfinished);
        MacroEngine.KeyState down = new MacroEngine.KeyState() {
            public boolean isDown(int key) { return key == 30 || key == 32 || key == 33; }
        };
        MacroEngine.KeyState none = new MacroEngine.KeyState() {
            public boolean isDown(int key) { return false; }
        };
        List<TextMacro> fired = MacroEngine.tick(live, none);
        check("macros: no fire while no key is down", fired.isEmpty());
        fired = MacroEngine.tick(live, down);
        check("macros: complete chord fires on the first held tick",
                fired.size() == 2 && fired.contains(chordMacro)
                        && fired.contains(single));
        fired = MacroEngine.tick(live, down);
        check("macros: a held chord does not re-fire (the latch)",
                fired.isEmpty());
        MacroEngine.tick(live, none);
        fired = MacroEngine.tick(live, down);
        check("macros: re-pressed chord fires again after the release",
                fired.size() == 2);
        check("macros: the unfinished entry never fired",
                !unfinished.pressed);

        // key capture: dedupe, sorted, capped, and the stop signal
        List<Integer> captured = new ArrayList<Integer>();
        check("keys: capture stops exactly at five",
                !MacroKeys.addKey(captured, 44) && !MacroKeys.addKey(captured, 20)
                        && !MacroKeys.addKey(captured, 31) && !MacroKeys.addKey(captured, 2)
                        && MacroKeys.addKey(captured, 50));
        check("keys: the chord is sorted", captured.get(0) == 2 && captured.get(4) == 50);
        List<Integer> dupTest = new ArrayList<Integer>(captured);
        MacroKeys.addKey(dupTest, 44); // already in the chord
        check("keys: a duplicate key never enters the chord",
                dupTest.size() == MacroKeys.MAX_KEYS);

        // host:port parsing for the ${server-ip}/${server-port} placeholders
        String[] hp = MacroPlaceholders.splitHostPort("play.example.net:25565", "25565");
        check("placeholders: host:port splits", "play.example.net".equals(hp[0])
                && "25565".equals(hp[1]));
        hp = MacroPlaceholders.splitHostPort("play.example.net", "25565");
        check("placeholders: bare host keeps the default port",
                "play.example.net".equals(hp[0]) && "25565".equals(hp[1]));
        hp = MacroPlaceholders.splitHostPort("[2001:db8::1]:25575", "25565");
        check("placeholders: an IPv6 literal keeps its colons",
                "[2001:db8::1]".equals(hp[0]) && "25575".equals(hp[1]));

        deleteDir(dir);
    }

    // ------------------------------------------------------------- autotools

    /**
     * 5.1.0: the AutoTools decision engine, headless: the tool-for-
     * activity table (sword/axe for players, pickaxe for mining, shears
     * for wool, axe for wood, shovel for dirt), the tier rules, the
     * no-tool keep-current rule, the grass edge case (never an empty
     * hand just to save durability unless the config asks for it), the
     * request suppression and the activity switching.
     */
    private static void scenarioAutoTools() {
        System.out.println();
        System.out.println("== AUTOTOOLS (hotbar-only tool selection) ==");

        // hotbar: 0 empty, 1 iron sword, 2 wooden axe, 3 diamond pickaxe,
        // 4 stone pickaxe, 5 shears, 6 iron shovel, 7 iron axe, 8 bow
        int[] ironSword = {ToolSpec.SWORD, 2};
        int[] woodAxe = {ToolSpec.AXE, 0};
        int[] diaPick = {ToolSpec.PICKAXE, 3};
        int[] stonePick = {ToolSpec.PICKAXE, 1};
        int[] shears = {ToolSpec.SHEARS, 0};
        int[] ironShovel = {ToolSpec.SHOVEL, 2};
        int[] ironAxe = {ToolSpec.AXE, 2};
        int[] bow = {ToolSpec.NONE, 0};
        int[][] hotbar = {null, ironSword, woodAxe, diaPick, stonePick,
                shears, ironShovel, ironAxe, bow};

        // attacking a player: the sword; best tier when several
        check("autotools: attacking a player selects the sword",
                ToolSelector.select(Activity.ATTACK_PLAYER, BlockKind.NONE, 0,
                        hotbar, 5, false) == 1);
        // no sword: the axe answers (the highest tier of them)
        int[][] noSword = {null, null, woodAxe, diaPick, null, null, null, ironAxe, null};
        check("autotools: no sword -> the best axe",
                ToolSelector.select(Activity.ATTACK_PLAYER, BlockKind.NONE, 0,
                        noSword, 3, false) == 7);
        // neither sword nor axe: keep whatever is in hand
        int[][] bare = {null, null, diaPick, null, null, null, null, null, null};
        check("autotools: no sword and no axe keeps the held tool",
                ToolSelector.select(Activity.ATTACK_PLAYER, BlockKind.NONE, 0,
                        bare, 2, false) == -1);

        // mining: the pickaxe that can harvest; stone (tier 0) takes the
        // best pickaxe; obsidian (tier 3) only the diamond one
        check("autotools: stone mining takes the best pickaxe",
                ToolSelector.select(Activity.BREAKING, BlockKind.MINEABLE, 0,
                        hotbar, 1, false) == 3);
        check("autotools: obsidian needs the tier-3 pickaxe",
                ToolSelector.select(Activity.BREAKING, BlockKind.MINEABLE, 3,
                        hotbar, 1, false) == 3);
        int[][] weakPicks = {null, ironSword, null, stonePick, null, null, null, null, null};
        check("autotools: an unsufficient pickaxe is not switched to",
                ToolSelector.select(Activity.BREAKING, BlockKind.MINEABLE, 3,
                        weakPicks, 1, false) == -1);
        int[][] noPick = {null, ironSword, ironAxe, null, null, null, null, null, null};
        check("autotools: no pickaxe keeps the held tool while mining",
                ToolSelector.select(Activity.BREAKING, BlockKind.MINEABLE, 0,
                        noPick, 1, false) == -1);

        // wool: shears
        check("autotools: wool selects the shears",
                ToolSelector.select(Activity.BREAKING, BlockKind.WOOL, 0,
                        hotbar, 1, false) == 5);
        int[][] noShears = {null, ironSword, null, diaPick, null, null, null, ironAxe, null};
        check("autotools: no shears keeps the held tool on wool",
                ToolSelector.select(Activity.BREAKING, BlockKind.WOOL, 0,
                        noShears, 1, false) == -1);

        // wood: the axe
        check("autotools: wood selects the best axe",
                ToolSelector.select(Activity.BREAKING, BlockKind.WOOD, 0,
                        hotbar, 1, false) == 7);
        // dirt: the shovel
        check("autotools: dirt selects the shovel",
                ToolSelector.select(Activity.BREAKING, BlockKind.SHOVELABLE, 0,
                        hotbar, 1, false) == 6);

        // THE GRASS EDGE CASE: no shovel (and no shears) in the hotbar ->
        // the held tool stays, never an empty hand just to save durability
        int[][] grassHotbar = {null, ironSword, null, diaPick, null, null, null, null, null};
        check("autotools: grass without shears keeps the held tool (default)",
                ToolSelector.select(Activity.BREAKING, BlockKind.PLANT, 0,
                        grassHotbar, 1, false) == -1);
        // the durability option ON may trade the held tool's durability
        // for an empty hand - the player's explicit choice
        check("autotools: grass with the durability option ON may empty the hand",
                ToolSelector.select(Activity.BREAKING, BlockKind.PLANT, 0,
                        grassHotbar, 1, true) == 0);
        // with shears in the hotbar, grass is a shears job either way
        check("autotools: grass with shears selects the shears",
                ToolSelector.select(Activity.BREAKING, BlockKind.PLANT, 0,
                        hotbar, 1, false) == 5);

        // the sword is already selected: no repeated request
        check("autotools: the desired slot already in hand requests nothing",
                ToolSelector.select(Activity.ATTACK_PLAYER, BlockKind.NONE, 0,
                        hotbar, 1, false) == -1);
        // an out-of-range held slot never matches
        check("autotools: switching activities re-evaluates (attack -> wool)",
                ToolSelector.select(Activity.BREAKING, BlockKind.WOOL, 0,
                        hotbar, 1, false) == 5);
    }


    // ------------------------------------------------------------- plumbing

    /** Output that records startNativeFlow calls (the brain's exe handoff). */
    private static final class RecordingOutput implements RepairBrain.Output {
        final List<int[]> started;
        final List<String> chats = new ArrayList<String>();

        RecordingOutput(List<int[]> started) {
            this.started = started;
        }

        public boolean startNativeFlow(int armorIndex, int hotbarE,
                                       RepairBrain.Snapshot s) {
            started.add(new int[]{armorIndex, hotbarE});
            return true;
        }

        public void cancelNativeFlow() {
        }

        public boolean startNativeDrop(int bottleSlot, RepairBrain.ItemView bottleView,
                                       int originalHeld, boolean wholeStack,
                                       RepairBrain.Snapshot s) {
            return false;   // no exe drop in the recording world
        }

        public void cancelNativeDrop() {
        }

        public void dropHeldItem(boolean dropAll) {
        }

        public void chatLine(String kind, String message) {
            chats.add(message);
        }

        public void clickSwap(int containerSlot, int hotbarIndex) {
        }

        public void setHeld(int hotbarIndex) {
        }

        public void sendChat(String message) {
        }

        public void openInventory() {
        }

        public void closeInventory() {
        }

        public void log(String level, String message) {
        }

        public void testLine(String kind, String message) {
        }

        public void ensureInventoryClosed(String reason) {
        }
    }

    /**
     * Minimal packet-mode world for the packet scenarios: a snapshot source
     * plus the Output that mutates it. nativeAvailable is always false, so
     * the brain runs its packet path (mode-2 clicks + C09) even though the
     * settings say exe mode - exactly the helper-unavailable fallback.
     */
    private static final class PacketSim implements RepairBrain.Output {
        final RepairBrain.ItemView[] hotbar = standardHotbar();
        final RepairBrain.ItemView[] main = new RepairBrain.ItemView[27];
        final RepairBrain.ItemView[] armor = new RepairBrain.ItemView[4];
        int currentItem = 0;
        boolean invOpen = false;
        boolean rejectSwap = false;
        /** v4.3.1: reject every click AFTER this many recorded clicks (-1 = never). */
        int rejectAfter = -1;
        int dropped = 0;
        /** v4.3.0: the snapshot's empty-bottle slot and combat-calm state. */
        int bottleSlot = -1;
        int ticksSinceCombat = Integer.MAX_VALUE;
        /** v4.5.0: true for the tick the PLAYER's macro key pressed (the
         *  profile watches this through Snapshot.macroKeyPressed). */
        boolean macroPressed;
        /** v4.5.0: screen ownership tracking (mirrors the live handler). */
        boolean flowOwnedScreen;
        /** v4.5.0: how often the terminal paths called ensureInventoryClosed. */
        int ensureClosedCalls;
        /**
         * v4.6.4: a foreign container (chest) is open - canClick goes false
         * and the brain takes its PAUSED path. Used by the pause scenarios.
         */
        boolean chestOpen;
        /** v4.7.0: every brain log line, for the timing assertions. */
        final List<String> logLines = new ArrayList<String>();
        final List<int[]> swapClicks = new ArrayList<int[]>();
        final List<String> sentChats = new ArrayList<String>();
        final List<String> chatKinds = new ArrayList<String>();
        final List<String> chatMessages = new ArrayList<String>();
        /** v4.7.0: how often the flow selected a hotbar slot. */
        int setHeldCalls;

        PacketSim() {
            for (int i = 0; i < 27; i++) main[i] = emptyView();
            armor[3] = new RepairBrain.ItemView(SimGame.HELMET, 1, 200, 300);
            armor[2] = new RepairBrain.ItemView(SimGame.CHEST, 1, 100, 500);
            armor[1] = new RepairBrain.ItemView(SimGame.LEGS, 1, 50, 450);
            armor[0] = new RepairBrain.ItemView(SimGame.BOOTS, 1, 0, 400);
        }

        RepairBrain.Snapshot snapshot() {
            boolean[] keyUsable = new boolean[9];
            for (int i = 0; i < 9; i++) keyUsable[i] = true;
            return new RepairBrain.Snapshot(true, !chestOpen, invOpen, currentItem,
                    hotbar, main, armor, new String[0],
                    !invOpen, false, keyUsable, 1, bottleSlot, ticksSinceCombat,
                    macroPressed);
        }

        public boolean startNativeFlow(int armorIndex, int hotbarE,
                                       RepairBrain.Snapshot s) {
            return false;   // no helper in the packet world
        }

        public boolean startNativeDrop(int bottleSlot, RepairBrain.ItemView bottleView,
                                       int originalHeld, boolean wholeStack,
                                       RepairBrain.Snapshot s) {
            return false;   // the exe bottle drop is tested separately
        }

        public void cancelNativeDrop() {
        }

        public void dropHeldItem(boolean dropAll) {
            dropped++;
            // the vanilla Q path: one item of the HELD stack - v4.4.3
            // whole-stack: dropOneItem(true), the C07 DROP_ALL_ITEMS packet
            // (the exact Ctrl+Q code path) empties the ENTIRE held stack
            RepairBrain.ItemView held = hotbar[currentItem];
            if (held != null && held.isPresent()) {
                hotbar[currentItem] = dropAll || held.count <= 1
                        ? emptyView()
                        : new RepairBrain.ItemView(held.id, held.count - 1, held.damage,
                            held.maxDamage);
            }
        }

        public void cancelNativeFlow() {
        }

        public void clickSwap(int containerSlot, int hotbarIndex) {
            swapClicks.add(new int[]{containerSlot, hotbarIndex});
            if (rejectSwap || (rejectAfter >= 0 && swapClicks.size() > rejectAfter)) {
                return;   // the server drops the click
            }
            if (containerSlot >= 5 && containerSlot <= 8) {
                // v4.3.1 FAITHFUL vanilla mode-2 vs an ARMOR slot: the digit
                // slot receives the body stack first; the displaced digit
                // stack goes INTO the armor slot only when it IS the slot's
                // armor type (ContainerPlayer's armor slots are
                // InventoryPlayer-backed in 1.8.9), otherwise it is
                // relocated to the first free inventory slot (hotbar scanned
                // first); with NO free slot anywhere the click is a clean
                // no-op - nothing moves anywhere
                int armorIdx = 8 - containerSlot;
                int expectedId = armorExpectedId(containerSlot);
                RepairBrain.ItemView body = armor[armorIdx];
                RepairBrain.ItemView digit = hotbar[hotbarIndex];
                boolean digitEmpty = digit == null || !digit.isPresent();
                boolean digitValid = !digitEmpty && digit.id == expectedId;
                boolean flag = digitEmpty || digitValid;
                int free = -1;
                if (!flag) {
                    free = firstEmptyInventory();
                    flag = free >= 0;   // vanilla: flag |= k1 > -1 - a free slot RAISES the flag
                }
                if (body.isPresent() && flag) {
                    hotbar[hotbarIndex] = body;                       // body stack -> digit slot
                    if (digitValid || digitEmpty) {
                        armor[armorIdx] = digitEmpty ? emptyView() : digit;   // pure swap
                    } else if (free >= 0) {
                        placeAt(free, digit);                         // relocate the displaced
                        armor[armorIdx] = emptyView();                // body emptied
                    }
                } else if (!body.isPresent() && !digitEmpty && digitValid) {
                    armor[armorIdx] = digit;                          // the re-equip
                    hotbar[hotbarIndex] = emptyView();
                }
                // else: the vanilla no-op - nothing moves
            } else if (containerSlot >= 36 && containerSlot <= 44) {
                // hotbar<->hotbar mode-2 swap - a pure two-way exchange (both
                // sides are InventoryPlayer slots that accept everything)
                int from = containerSlot - 36;
                RepairBrain.ItemView tmp = hotbar[from];
                hotbar[from] = hotbar[hotbarIndex];
                hotbar[hotbarIndex] = tmp;
            }
        }

        /** The item id an armor container slot accepts (5 helmet .. 8 boots). */
        private static int armorExpectedId(int containerSlot) {
            switch (containerSlot) {
                case 5: return SimGame.HELMET;
                case 6: return SimGame.CHEST;
                case 7: return SimGame.LEGS;
                default: return SimGame.BOOTS;
            }
        }

        /** mainInventory index of the first free slot (0-8 hotbar, 9-35 main), -1 = full. */
        private int firstEmptyInventory() {
            for (int i = 0; i < 9; i++) {
                if (hotbar[i] == null || !hotbar[i].isPresent()) return i;
            }
            for (int m = 0; m < 27; m++) {
                if (main[m] == null || !main[m].isPresent()) return 9 + m;
            }
            return -1;
        }

        /** Writes an ItemView into mainInventory index space (0-8 hotbar, 9-35 main). */
        private void placeAt(int mainIndex, RepairBrain.ItemView stack) {
            if (mainIndex < 9) hotbar[mainIndex] = stack;
            else main[mainIndex - 9] = stack;
        }

        public void setHeld(int hotbarIndex) {
            currentItem = hotbarIndex;
            setHeldCalls++;   // v4.7.0: pins the never-override rule
        }

        public void sendChat(String message) {
            sentChats.add(message);
        }

        public void openInventory() {
            invOpen = true;
            flowOwnedScreen = true; // v4.5.0: the flow owns this screen
        }

        public void closeInventory() {
            invOpen = false;
            flowOwnedScreen = false;
        }

        /** v4.5.0: the terminal-path guarantee (mirrors the live handler). */
        public void ensureInventoryClosed(String reason) {
            ensureClosedCalls++;
            if (flowOwnedScreen && invOpen) {
                invOpen = false;
            }
            flowOwnedScreen = false;
        }

        public void chatLine(String kind, String message) {
            chatKinds.add(kind);
            chatMessages.add(message);
        }

        public void log(String level, String message) {
            logLines.add("[" + level + "] " + message);   // v4.7.0: the timing lines
            if (System.getenv("AR_DEBUG") != null) {
                System.out.println("[brain " + level + "] " + message);
            }
        }

        public void testLine(String kind, String message) {
        }
    }

    /** Drives the packet-mode brain tick by tick over the sim world. */
    private static void runPacketTicks(RepairBrain brain, PacketSim sim, int maxTicks) {
        for (int i = 0; i < maxTicks && brain.isBusy(); i++) {
            brain.tick(sim.snapshot(), sim);
        }
    }

    /**
     * Drives ticks while the brain is IDLE too - the automatic triggers
     * (auto repair, bottle drop) only ever fire from the idle path, so the
     * busy-only loop would skip them entirely.
     */
    private static void runIdleTicks(RepairBrain brain, PacketSim sim, int maxTicks) {
        for (int i = 0; i < maxTicks; i++) {
            brain.tick(sim.snapshot(), sim);
        }
    }

    /** Standard settings (humanize OFF for deterministic timing). */
    private static RepairBrain brain(int repairTimeoutTicks) {
        return brainWithSuccessPattern(repairTimeoutTicks,
                "(?i)(your item in hand has been repaired|has been repaired|repaired your)");
    }

    /**
     * Brain with v4.3.0 knobs. Defaults keep the v4.2.2 hold-only contract
     * (autoWearBack off, no auto trigger, staging slot 9) so the older
     * scenarios keep their exact behaviour; the v4.3.0 scenarios opt in.
     */
    private static RepairBrain brainWithSuccessPattern(int repairTimeoutTicks, String pattern) {
        return brainFull(repairTimeoutTicks, pattern, 8, false, 60, true, 0, 600, false);
    }

    private static RepairBrain brainFull(int repairTimeoutTicks, String pattern,
                                         int repairSlotIndex, boolean autoWearBack,
                                         int repairWaitTicks, boolean wearBackOnTimeout,
                                         int autoRepairBelowPct, int autoRetryTicks) {
        return brainFull(repairTimeoutTicks, pattern, repairSlotIndex, autoWearBack,
                repairWaitTicks, wearBackOnTimeout, autoRepairBelowPct, autoRetryTicks, false);
    }

    private static RepairBrain brainFull(int repairTimeoutTicks, String pattern,
                                         int repairSlotIndex, boolean autoWearBack,
                                         int repairWaitTicks, boolean wearBackOnTimeout,
                                         int autoRepairBelowPct, int autoRetryTicks,
                                         boolean dropEmptyBottles) {
        return brainFull(repairTimeoutTicks, pattern, repairSlotIndex, autoWearBack,
                repairWaitTicks, wearBackOnTimeout, autoRepairBelowPct, autoRetryTicks,
                dropEmptyBottles, RepairBrain.MODE_MANUAL);
    }

    private static RepairBrain brainFull(int repairTimeoutTicks, String pattern,
                                         int repairSlotIndex, boolean autoWearBack,
                                         int repairWaitTicks, boolean wearBackOnTimeout,
                                         int autoRepairBelowPct, int autoRetryTicks,
                                         boolean dropEmptyBottles, int mode) {
        return new RepairBrain(new RepairBrain.Settings(
                true, "/repair hand", pattern,
                new String[]{
                        "do not have permission", "don't have permission",
                        "no permission", "not permitted", "command.notpermitted",
                        "permission denied", "insufficient permission",
                        "unknown command", "invalid command", "unknown or incomplete command",
                        "must be holding", "must hold", "nothing to repair",
                        "cannot repair", "can't repair", "cannot afford", "not enough"},
                repairTimeoutTicks, 20, 4, 1, 1,
                false, // humanize OFF - deterministic
                true, true, true,
                repairSlotIndex, autoWearBack, repairWaitTicks, wearBackOnTimeout,
                autoRepairBelowPct, autoRetryTicks, dropEmptyBottles, true, mode, 15));
    }

    /**
     * v4.5.0: a MANUAL-mode brain with profiling wired to the given profile
     * (null = no profile). The watch reads and records through it.
     */
    private static RepairBrain brainProfiled(int repairTimeoutTicks, String pattern,
                                             int repairSlotIndex, int repairWaitTicks,
                                             boolean manualProfile,
                                             ManualProfile profile) {
        return new RepairBrain(new RepairBrain.Settings(
                true, "/repair hand", pattern,
                new String[]{
                        "do not have permission", "don't have permission",
                        "no permission", "not permitted", "command.notpermitted",
                        "permission denied", "insufficient permission",
                        "unknown command", "invalid command", "unknown or incomplete command",
                        "must be holding", "must hold", "nothing to repair",
                        "cannot repair", "can't repair", "cannot afford", "not enough"},
                repairTimeoutTicks, 20, 4, 1, 1,
                false, // humanize OFF - deterministic
                true, true, true,
                repairSlotIndex, true, repairWaitTicks, true,
                0, 600, false, true, RepairBrain.MODE_MANUAL, 15,
                manualProfile), profile);
    }

    private static RepairBrain.ItemView emptyView() {
        return new RepairBrain.ItemView(-1, 0, 0, 0);
    }

    private static RepairBrain.ItemView[] standardHotbar() {
        RepairBrain.ItemView[] hotbar = new RepairBrain.ItemView[9];
        for (int i = 0; i < 9; i++) hotbar[i] = new RepairBrain.ItemView(50 + i, 3, 0, 0);
        hotbar[0] = new RepairBrain.ItemView(99, 1, 0, 1000);   // sword (held)
        hotbar[1] = new RepairBrain.ItemView(SimGame.POTION, 1, 0, 0);
        hotbar[8] = emptyView();                                 // ONE empty slot
        return hotbar;
    }

    private static RepairBrain.ItemView[] standardHotbarFull() {
        RepairBrain.ItemView[] hotbar = new RepairBrain.ItemView[9];
        for (int i = 0; i < 9; i++) hotbar[i] = new RepairBrain.ItemView(50 + i, 3, 0, 0);
        return hotbar;
    }

    private static RepairBrain.Snapshot snapshot(RepairBrain.ItemView[] hotbar,
                                                 boolean damagedArmor) {
        RepairBrain.ItemView[] main = new RepairBrain.ItemView[27];
        for (int i = 0; i < 27; i++) main[i] = emptyView();
        // Snapshot armor array is BOOTS-first: armor[0]=boots .. armor[3]=helmet
        RepairBrain.ItemView[] armor = new RepairBrain.ItemView[4];
        armor[3] = damagedArmor ? new RepairBrain.ItemView(SimGame.HELMET, 1, 200, 300)
                : new RepairBrain.ItemView(SimGame.HELMET, 1, 0, 300);
        armor[2] = damagedArmor ? new RepairBrain.ItemView(SimGame.CHEST, 1, 100, 500)
                : new RepairBrain.ItemView(SimGame.CHEST, 1, 0, 500);
        armor[1] = damagedArmor ? new RepairBrain.ItemView(SimGame.LEGS, 1, 50, 450)
                : new RepairBrain.ItemView(SimGame.LEGS, 1, 0, 450);
        armor[0] = new RepairBrain.ItemView(SimGame.BOOTS, 1, 0, 400);   // 100% - never touched
        boolean[] keyUsable = new boolean[9];
        for (int i = 0; i < 9; i++) keyUsable[i] = true;
        return new RepairBrain.Snapshot(true, true, false, 0, hotbar, main, armor,
                new String[0], true, true, keyUsable, 1);
    }

    // ------------------------------------------------------------ assertions

    /**
     * THE click-safety invariant: every digit key that was pressed while the
     * inventory was open must have been pressed over the TARGET armor slot
     * (the game's own hovered-slot state said so at press time). This is the
     * property whose absence caused the 3.0.0 live inventory shuffle.
     */
    private static void checkSafety(SimGame game, int targetSlot, String tag) {
        check(tag + ": digit keys pressed with the inventory open: "
                + game.digitPressesInInventory.size(),
                !game.digitPressesInInventory.isEmpty());
        for (int[] p : game.digitPressesInInventory) {
            check(tag + ": digit press (vk 0x" + Integer.toHexString(p[0])
                    + ", hotbar " + p[2] + ") was over the TARGET slot " + targetSlot
                    + " (hovered " + p[1] + ")", p[1] == targetSlot);
        }
        // nothing else may ever have moved: no clicks exist in the protocol,
        // and no swap may touch any slot other than the armor + staging slot
        for (String e : game.events) {
            if (e.startsWith("C0E click")) {
                boolean okSlot = e.contains("slot=" + targetSlot + " ");
                check(tag + ": swap only ever targeted the armor slot (\"" + e + "\")", okSlot);
            }
            if (e.contains("relocated")) {
                check(tag + ": NO item was ever relocated (the sword jump) (\"" + e + "\")",
                        false);
            }
        }
    }

    /** Only the armor slot, the staging slot and the held selection change. */
    private static void checkUntouched(SimGame game, String tag) {
        check(tag + ": chest untouched",
                game.slots[6] != null && game.slots[6].id == SimGame.CHEST
                        && game.slots[6].damage == 100);
        check(tag + ": leggings untouched",
                game.slots[7] != null && game.slots[7].id == SimGame.LEGS
                        && game.slots[7].damage == 50);
        check(tag + ": boots (100%) untouched",
                game.slots[8] != null && game.slots[8].id == SimGame.BOOTS
                        && game.slots[8].damage == 0);
        check(tag + ": sword still in hotbar 0",
                game.slots[36] != null && game.slots[36].id == 99);
        check(tag + ": potion still in hotbar 1",
                game.slots[37] != null && game.slots[37].id == SimGame.POTION);
        boolean junk = true;
        for (int i = 2; i < 8; i++) {
            if (game.slots[36 + i] == null || game.slots[36 + i].id != 50 + i) junk = false;
        }
        check(tag + ": junk hotbar slots 2-7 untouched", junk);
        boolean main = true;
        for (int i = 9; i < 18; i++) {
            if (game.slots[i] == null || game.slots[i].id != 200 + i) main = false;
        }
        check(tag + ": main inventory rows untouched", main);
    }

    private static boolean hasEvent(SimGame game, String prefix) {
        for (String e : game.events) {
            if (e.startsWith(prefix)) return true;
        }
        return false;
    }

    /** The recorded helper command list contains the exact string? */
    private static boolean hasItem(java.util.List<String> sent, String item) {
        return sent.contains(item);
    }

    private static int countEvents(SimGame game, String prefix) {
        int n = 0;
        for (String e : game.events) {
            if (e.startsWith(prefix)) n++;
        }
        return n;
    }

    /** Any recorded event contains the given substring? */
    private static boolean containsEvent(SimGame game, String part) {
        for (String e : game.events) {
            if (e.contains(part)) return true;
        }
        return false;
    }

    /** Any recorded link command starts with the prefix? */
    private static boolean anyStartsWith(java.util.List<String> lines, String prefix) {
        for (String e : lines) {
            if (e.startsWith(prefix)) return true;
        }
        return false;
    }

    /** Raw LWJGL event delivered by the pump ("key=20 down=1 char=116")? */
    private static boolean hasRawEvent(SimLink link, String raw) {
        return link.pump.rawEvents.contains(raw);
    }

    private static int countRawEvents(SimLink link, String prefix) {
        int n = 0;
        for (String e : link.pump.rawEvents) {
            if (e.startsWith(prefix)) n++;
        }
        return n;
    }

    /**
     * v5.2.0 crash-safe profile storage: ProfileIo + ProfileManager (the
     * real ones from build/classes/main) against every corruption shape a
     * sudden power cut produces - the empty file, the torn tail, the
     * garbled write, a foreign document - plus the guarantees that matter
     * around them: writes are atomic (a .tmp never becomes the profile), a
     * damaged profile is never silently deleted (quarantined), the active
     * reference never dangles, and settings keys from a newer build ride
     * along untouched.
     */
    private static void scenarioProfileStorage() throws Exception {
        System.out.println("\n--- v5.2.0 profile storage: crash-safe profiles ---");
        File dir = Files.createTempDirectory("ar-profiles").toFile();
        try {
            ProfileManager pm = new ProfileManager(dir);
            File profiles = pm.profilesDir();

            // ---- atomic write ----------------------------------------------
            JsonObject settings = new JsonObject();
            settings.addProperty("repairEnabled", true);
            settings.addProperty("repairCommand", "/repair hand");
            check("profiles: a fresh create writes a valid document",
                    "PvP".equals(pm.create("PvP", settings))
                            && pm.fileFor("PvP").isFile());
            check("profiles: no .tmp leftovers after the write",
                    !new File(profiles, "PvP.json.tmp").isFile());
            check("profiles: the document carries the metadata",
                    ProfileIo.settingsOf(ProfileIo.readDocument(pm.fileFor("PvP")))
                            .get("repairCommand").getAsString().equals("/repair hand"));

            // ---- validation: every corruption shape ------------------------
            check("profiles: an empty file does not validate (lost page cache)",
                    !validates(new File(profiles, "empty.json"), write(dir, profiles,
                            "empty.json", "")));
            check("profiles: a torn tail does not validate",
                    !validates(null, write(dir, profiles, "torn.json",
                            docText("Torn", settings).substring(0, 60))));
            check("profiles: a garbled file does not validate",
                    !validates(null, write(dir, profiles, "garbled.json",
                            "\u0000\u0000not json\u0000")));
            check("profiles: a foreign modId does not validate",
                    !validates(null, write(dir, profiles, "foreign.json",
                            docText("Foreign", settings).replace(
                                    "armorrepair", "someothermod"))));
            check("profiles: a NEWER schema does not validate",
                    !validates(null, write(dir, profiles, "newer.json",
                            docText("Newer", settings).replace(
                                    "\"schemaVersion\":1", "\"schemaVersion\":99"))));
            check("profiles: a missing settings object does not validate",
                    !validates(null, write(dir, profiles, "nosettings.json",
                        "{\"schemaVersion\": 1, \"modId\": \"armorrepair\"}")));

            // ---- quarantine: corrupted data is moved aside, never deleted --
            File damaged = write(dir, profiles, "Damaged.json",
                    docText("Damaged", settings).substring(0, 40));
            ProfileIo.quarantine(damaged);
            check("profiles: quarantine keeps the bytes (renamed, not deleted)",
                    !damaged.isFile() && countMatching(profiles, "Damaged.json.corrupted-") == 1);

            // ---- active reference: never dangles ---------------------------
            pm.restoreActive();
            check("profiles: restore with no manager file falls back to a real profile",
                    pm.getActive() != null && pm.exists(pm.getActive()));
            pm.setActive("PvP");
            pm.restoreActive();
            check("profiles: the active reference survives a restore",
                    "PvP".equals(pm.getActive()));
            // a dangling reference falls back instead of pointing at nothing
            write(dir, new File(dir, "armorrepair"), "profile-manager.json",
                    "{\"schemaVersion\": 1, \"modId\": \"armorrepair\", \"active\": \"Ghost\"}");
            pm.restoreActive();
            check("profiles: a dangling active reference falls back",
                    pm.getActive() != null && !"Ghost".equals(pm.getActive()));

            // ---- names ------------------------------------------------------
            check("profiles: an invalid name is refused (dot-slash traversal)",
                    pm.create("../escape", settings) == null);
            check("profiles: an invalid name is refused (separator)",
                    pm.create("a/b", settings) == null);
            check("profiles: an empty name is refused", pm.create("  ", settings) == null);
            check("profiles: a duplicate name is refused (case-insensitive)",
                    pm.create("pvp", settings) == null);
            check("profiles: a 33-char name is refused",
                    pm.create("This name is really far far too long ok", settings) == null);

            // ---- clone is independent ---------------------------------------
            String cloned = pm.clone("PvP", "PvP copy");
            check("profiles: clone creates the copy", "PvP copy".equals(cloned));
            JsonObject changed = new JsonObject();
            changed.addProperty("repairEnabled", false);
            pm.rename("PvP copy", "Renamed");
            check("profiles: rename keeps the settings",
                    ProfileIo.settingsOf(ProfileIo.readDocument(pm.fileFor("Renamed")))
                            .get("repairEnabled").getAsBoolean() == true);
            check("profiles: the old file is gone after a rename",
                    !pm.fileFor("PvP copy").isFile());

            // ---- unknown keys ride along ------------------------------------
            JsonObject newer = new JsonObject();
            newer.addProperty("aFutureSetting", "kept");
            newer.addProperty("repairEnabled", true);
            "Future".equals(pm.create("Future", newer));
            Map<String, com.google.gson.JsonElement> unknown = ProfileIo.extractUnknown(
                    ProfileIo.settingsOf(ProfileIo.readDocument(pm.fileFor("Future"))),
                    java.util.Collections.singletonList("repairEnabled"));
            check("profiles: settings from a newer build are detected as unknown",
                    unknown.size() == 1 && unknown.containsKey("aFutureSetting"));

            // ---- export ------------------------------------------------------
            File exported = pm.export("PvP");
            check("profiles: an export lands in exports/ as a full document",
                    exported != null && exported.getParentFile().equals(pm.exportsDir())
                            && ProfileIo.settingsOf(ProfileIo.readDocument(exported))
                                    .get("repairCommand").getAsString().equals("/repair hand"));
            check("profiles: a second export never overwrites the first",
                    pm.export("PvP") != null && countMatching(pm.exportsDir(), "PvP-") == 2);
            check("profiles: import sources include profiles and exports",
                    pm.listImportSources().contains("PvP")
                            && pm.listImportSources().size() >= 3);
            check("profiles: resolveImportSource refuses path traversal",
                    pm.resolveImportSource("../../armorrepair.cfg") == null);
        } finally {
            deleteDir(dir);
        }
    }

    /**
     * v5.2.0 one-time migration: the LegacyMigrator parser (the real one)
     * against the three legacy files - a full armorrepair.cfg (every
     * category the mod ever wrote, quoted strings, string lists), the
     * learned repair profile and the macros. The values must arrive typed
     * and complete; nothing may be lost, and a missing file migrates
     * nothing.
     */
    private static void scenarioLegacyMigration() throws Exception {
        System.out.println("\n--- v5.2.0 migration: the legacy config is preserved ---");
        File dir = Files.createTempDirectory("ar-migrate").toFile();
        try {
            // ---- nothing to migrate on a fresh install ----------------------
            check("migration: a fresh install has nothing to migrate",
                    LegacyMigratorLite.read(dir) == null);

            // ---- a realistic legacy set ------------------------------------
            File cfg = new File(dir, "armorrepair.cfg");
            write(dir, dir, "armorrepair.cfg",
                    "# Configuration file\n\n"
                    + "general {\n"
                    + "    B:enabled=true\n"
                    + "    S:command=\"/repair all\"\n"
                    + "    I:cooldownTicks=40\n"
                    + "    B:guiAssist=false\n"
                    + "    S:inputMode=packet\n"
                    + "    B:requireDoublePress=false\n"
                    + "    I:repairSlot=7\n"
                    + "    S:mode=full\n"
                    + "    B:wearBackOnTimeout=false\n"
                    + "    I:autoRepairBelow=45\n"
                    + "    B:dropEmptyBottles=false\n"
                    + "    B:dropWholeStack=false\n"
                    + "    B:manualProfile=false\n"
                    + "    B:guardInput=false\n"
                    + "    B:lockInputDuringFlow=false\n"
                    + "}\n\n"
                    + "timing {\n"
                    + "    I:repairWaitTicks=400\n"
                    + "    I:autoRetryTicks=900\n"
                    + "    I:repairTimeoutTicks=300\n"
                    + "    I:verifyDelayTicks=8\n"
                    + "    I:stepDelayTicks=2\n"
                    + "    I:settleTicks=3\n"
                    + "    B:humanize=false\n"
                    + "}\n\n"
                    + "detection {\n"
                    + "    S:successPattern=\"has been repaired\"\n"
                    + "    S:failurePatterns <\n"
                    + "        no permission,\n"
                    + "        nothing to repair\n"
                    + "     >\n"
                    + "}\n\n"
                    + "debug {\n"
                    + "    B:debug=true\n"
                    + "    B:debugChat=true\n"
                    + "    B:echoToChat=false\n"
                    + "    B:chatNotifications=false\n"
                    + "}\n\n"
                    + "aimhelper {\n"
                    + "    B:enabled=true\n"
                    + "    D:strength=0.75\n"
                    + "    D:maxDistance=6.5\n"
                    + "    B:onlyMobs=true\n"
                    + "    B:onlyPlayers=true\n"
                    + "    B:smoothAim=false\n"
                    + "    D:smoothFactor=0.6\n"
                    + "    B:requireClick=true\n"
                    + "    D:fov=180.0\n"
                    + "    B:silent=true\n"
                    + "    D:verticalStrength=1.2\n"
                    + "    D:horizontalStrength=0.9\n"
                    + "    B:helperAim=false\n"
                    + "    S:targetingVersion=2\n"
                    + "    S:ignoredPlayers <\n"
                    + "        Steve,\n"
                    + "        Alex\n"
                    + "     >\n"
                    + "}\n\n"
                    + "qol {\n"
                    + "    B:doubleTapChat=false\n"
                    + "    B:doubleTapChests=false\n"
                    + "    B:blockCinematic=false\n"
                    + "}\n\n"
                    + "bowhelper {\n"
                    + "    B:enabled=false\n"
                    + "    S:mode=best\n"
                    + "    I:bestDrawMs=650\n"
                    + "}\n\n"
                    + "autotools {\n"
                    + "    B:enabled=true\n"
                    + "    B:emptyHandForToollessBlocks=true\n"
                    + "}\n");
            write(dir, dir, "armorrepair-profile.cfg",
                    "# Configuration file\n\n"
                    + "profile {\n"
                    + "    I:delays <\n"
                    + "        20,\n"
                    + "        40,\n"
                    + "        30,\n"
                    + "        22\n"
                    + "     >\n"
                    + "    S:sources <\n"
                    + "        macro,\n"
                    + "        chat,\n"
                    + "        macro,\n"
                    + "        macro\n"
                    + "     >\n"
                    + "    I:emaTicks=28\n"
                    + "    I:replaysSent=5\n"
                    + "    I:replaySuccesses=4\n"
                    + "    I:playerSamples=3\n"
                    + "    I:chatSamples=1\n"
                    + "}\n");
            File macroStore = new File(new File(dir, "armorrepair"), "macros.json");
            macroStore.getParentFile().mkdirs();
            java.io.FileOutputStream mo = new java.io.FileOutputStream(macroStore);
            try {
                mo.write(("{\"macros\": ["
                        + "{\"keys\": [20, 30], \"message\": \"/home\", \"autoSend\": true},"
                        + "{\"keys\": [33], \"message\": \"gg\", \"autoSend\": false}"
                        + "]}").getBytes(StandardCharsets.UTF_8));
            } finally {
                mo.close();
            }

            net.zaminmc.armorrepair.profile.LegacyMigrator.LegacyValues v =
                    net.zaminmc.armorrepair.profile.LegacyMigrator.read(dir);
            check("migration: the legacy set is found", v != null && v.any());

            // general + timing + detection
            check("migration: repair enabled", Boolean.TRUE.equals(v.getBool("general", "enabled")));
            check("migration: the command keeps its space",
                    "/repair all".equals(v.getString("general", "command")));
            check("migration: cooldown", Integer.valueOf(40).equals(v.getInt("general", "cooldownTicks")));
            check("migration: guiAssist off", Boolean.FALSE.equals(v.getBool("general", "guiAssist")));
            check("migration: packet input mode",
                    "packet".equals(v.getString("general", "inputMode")));
            check("migration: repair slot", Integer.valueOf(7).equals(v.getInt("general", "repairSlot")));
            check("migration: full mode", "full".equals(v.getString("general", "mode")));
            check("migration: wear-back off", Boolean.FALSE.equals(v.getBool("general", "wearBackOnTimeout")));
            check("migration: auto threshold", Integer.valueOf(45).equals(v.getInt("general", "autoRepairBelow")));
            check("migration: auto retry", Integer.valueOf(900).equals(v.getInt("timing", "autoRetryTicks")));
            check("migration: repair wait", Integer.valueOf(400).equals(v.getInt("timing", "repairWaitTicks")));
            check("migration: legacy timeout key", Integer.valueOf(300).equals(v.getInt("timing", "repairTimeoutTicks")));
            check("migration: verify delay", Integer.valueOf(8).equals(v.getInt("timing", "verifyDelayTicks")));
            check("migration: humanize off", Boolean.FALSE.equals(v.getBool("timing", "humanize")));
            check("migration: success pattern (quoted, with spaces)",
                    "has been repaired".equals(v.getString("detection", "successPattern")));
            List<String> patterns = v.getList("detection", "failurePatterns");
            check("migration: the failure pattern list survives",
                    patterns != null && patterns.size() == 2
                            && "no permission".equals(patterns.get(0)));

            // aim
            check("migration: aim enabled", Boolean.TRUE.equals(v.getBool("aimhelper", "enabled")));
            check("migration: aim strength", Float.valueOf(0.75f).equals(v.getFloat("aimhelper", "strength")));
            check("migration: aim max distance", Float.valueOf(6.5f).equals(v.getFloat("aimhelper", "maxDistance")));
            check("migration: aim fov", Float.valueOf(180.0f).equals(v.getFloat("aimhelper", "fov")));
            check("migration: aim silent", Boolean.TRUE.equals(v.getBool("aimhelper", "silent")));
            check("migration: aim vertical strength", Float.valueOf(1.2f).equals(v.getFloat("aimhelper", "verticalStrength")));
            List<String> ignored = v.getList("aimhelper", "ignoredPlayers");
            check("migration: the ignore list survives",
                    ignored != null && ignored.size() == 2 && "Steve".equals(ignored.get(0)));

            // qol / bow / autotools
            check("migration: qol chat off", Boolean.FALSE.equals(v.getBool("qol", "doubleTapChat")));
            check("migration: bow off + best + stored draw",
                    Boolean.FALSE.equals(v.getBool("bowhelper", "enabled"))
                            && "best".equals(v.getString("bowhelper", "mode"))
                            && Integer.valueOf(650).equals(v.getInt("bowhelper", "bestDrawMs")));
            check("migration: autotools on + durability on",
                    Boolean.TRUE.equals(v.getBool("autotools", "enabled"))
                            && Boolean.TRUE.equals(v.getBool("autotools", "emptyHandForToollessBlocks")));

            // the learned repair profile
            ManualProfile learned = v.manualProfile();
            check("migration: the learned press survives (count + median)",
                    learned != null && learned.sampleCount() == 4
                            && learned.learnedDelayTicks() == 26);
            check("migration: the learned counters survive",
                    learned != null && learned.replaysSent == 5
                            && learned.replaySuccesses == 4
                            && learned.playerSamples == 3 && learned.chatSamples == 1);

            // macros
            check("migration: both macros survive with chords and messages",
                    v.macros().size() == 2
                            && "/home".equals(v.macros().get(0).getMessage())
                            && v.macros().get(0).getKeys().size() == 2
                            && v.macros().get(0).isAutoSend()
                            && !v.macros().get(1).isAutoSend());

            // the legacy files themselves stay untouched (they are the backup)
            check("migration: the legacy files are left in place",
                    cfg.isFile() && new File(dir, "armorrepair-profile.cfg").isFile()
                            && macroStore.isFile());
        } finally {
            deleteDir(dir);
        }
    }

    /** The migrator, imported once so the scenario reads naturally. */
    private static final class LegacyMigratorLite {
        static net.zaminmc.armorrepair.profile.LegacyMigrator.LegacyValues read(File dir) {
            return net.zaminmc.armorrepair.profile.LegacyMigrator.read(dir);
        }
    }

    /** Parses and validates a profile file; true when it is applicable. */
    private static boolean validates(File ignore, File file) {
        try {
            ProfileIo.readDocument(file);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Builds the canonical profile document text (pretty, like ProfileIo). */
    private static String docText(String name, JsonObject settings) {
        JsonObject doc = ProfileIo.buildDocument(name, settings);
        return doc.toString();
    }

    /** Writes a file inside dir (created); returns the file. */
    private static File write(File base, File dir, String name, String text) {
        dir.mkdirs();
        File f = new File(dir, name);
        try {
            java.io.FileOutputStream out = new java.io.FileOutputStream(f);
            try {
                out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } finally {
                out.close();
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return f;
    }

    /** Counts files whose name contains the given fragment. */
    private static int countMatching(File dir, String fragment) {
        String[] names = dir.list();
        int n = 0;
        if (names != null) {
            for (String s : names) {
                if (s.contains(fragment)) n++;
            }
        }
        return n;
    }

    private static void write(File f, String text) throws Exception {
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static void delete(File f) {
        if (f != null && f.isFile() && !f.delete()) {
            f.deleteOnExit();
        }
    }

    private static void deleteDir(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isDirectory()) deleteDir(f); else delete(f);
            }
        }
        if (!dir.delete()) dir.deleteOnExit();
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) {
            failures++;
            failureLines.add(what);
            System.out.println("  FAIL  " + what);
        } else {
            System.out.println("  ok    " + what);
        }
    }

    private HeadlessTest() {
    }
}
