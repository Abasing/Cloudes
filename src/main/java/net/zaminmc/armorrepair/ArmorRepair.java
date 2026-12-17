package net.zaminmc.armorrepair;

import java.io.File;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraft.launchwrapper.Launch;
import net.zaminmc.armorrepair.helper.HelperBridge;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * ArmorRepair v4.4.0 - client-side armor repair for Forge 1.8.9.
 *
 * THREE REPAIR MODES (config "mode", /armorrepair mode manual|semi|full),
 * all on the equipped piece with the LOWEST remaining durability (pieces at
 * 100% are never touched):
 *   manual (default) - the repair keybind (default Y, rebindable) or
 *       /armorrepair repair swaps the piece into the configured repair slot
 *       (default hotbar slot 3) and holds it; YOU press the macro key
 *       (default TAB) to repair it and the moment the damage drops the
 *       piece is swapped back onto your body and the held item is restored.
 *       The flow never sends a command.
 *   semi - the keybind stages and holds the piece, then the flow sends the
 *       configured repair command TWICE itself (the exact chat-Enter packet;
 *       the second send catches the ghost-item race where the first repairs
 *       nothing) and wears the piece back when the damage drops.
 *   full - like semi, and the flow also starts ITSELF when the most damaged
 *       worn piece falls under autoRepairBelow (default 30%), with a chat
 *       hint BEFORE anything is swapped, backing off after a run without a
 *       confirmed repair.
 * The staging swap: when the repair slot holds an item, that item first
 * moves to the last empty hotbar slot (announced in chat) and returns after
 * the re-equip - and when NO empty hotbar slot exists, the piece is swapped
 * DIRECTLY with the occupier through the same number-key swap (v4.3.1: no
 * empty-slot requirement - vanilla relocates the occupier to the first free
 * inventory slot and the outcome line names where it went). The wear-back
 * is only a success when the synced view confirms BOTH sides - the piece on
 * the body AND the repair slot empty (v4.3.1); a wear-back that did not
 * land is reported as the failure it is, never a success line, and the
 * piece stays tracked wherever it sits. When the watch times out the piece
 * is re-equipped UNREPAIRED with a clear warning (wearBackOnTimeout) - you
 * never fight without armor because a repair did not happen.
 * When you are calm, the mod drops the empty bottles drunk potions leave in
 * the hotbar - potions are never touched.
 * Spam protection: the keybind drains queued presses, a short cooldown runs
 * after every flow, and the double-press safety (v4.1.0) is on by default.
 *
 * v4.2.0 MACRO KEY: the repair command itself goes out on ONE real key
 * press of the repair-macro keybind (default TAB, rebindable) - a press
 * (the player's own, in manual mode) sends the configured command through
 * the exact chat-Enter code path (Forge's GuiScreen.sendChatMessage mirror,
 * C01PacketChatMessage). No chat screen is opened, nothing is typed. In
 * semi/full mode the flow taps this same key itself through the helper exe
 * (or mirrors the send in packet mode).
 *
 * v4.4.0 also ships the AIM HELPER (the standalone aim-assist feature,
 * /aimhelper, toggle key G, GUI key H) and the input QoL guards
 * (double-tap T to open chat, double-right-click to open chests, the
 * cinematic camera stays off).
 *
 * v4.5.0 adds: the CLIENT-SIDE DEBUG LOG (logs/armorrepair-latest.log +
 * dated .gz history archives, Minecraft-style rotation - every flow event,
 * click, verification, send, screen change, damage marker and failure with
 * its reason, always, independent of /armorrepair debug); MANUAL-MODE
 * PROFILING (/armorrepair profile on|off|reset - the flow learns the delay
 * and key of the player's own repair press and, when on, replays it on the
 * next manual repair; learning never stops, even when off; the profile is
 * persisted in config/armorrepair-profile.cfg); and the RECOVERY SWEEP (a
 * wear-back that did not land mid-fight no longer strands the piece in the
 * hotbar - the flow enqueues it and the idle brain re-equips it with the
 * same verified swap, one piece at a time, which is the fix for the
 * "sometimes multiple armor pieces are unequipped during intense PVP"
 * report).
 * v4.6.0 adds: the RIGHT-CLICK WEAR-BACK (the restore phase no longer opens
 * the inventory - the piece is selected in the staging slot and the helper
 * presses and releases the REAL right mouse button; vanilla equips it onto
 * the empty armor slot, the verified inventory swap stays as the fallback
 * for an occupied slot, an unsafe crosshair or a refused click) and the
 * BOW HELPER (/bowhelper - draw the bow once, the helper records the draw
 * duration and repeats it while the activation key, default Left Ctrl,
 * stays held: the helper exe presses and releases the real right mouse
 * button for exactly the recorded time at the player's own rhythm; fresh
 * repeats the latest recording, best the persisted stored one; the camera
 * and the aim are never touched, a burst is always armed by one manual
 * draw). Both build on the helper protocol's new MBTN mouse-button command
 * (helper build 4.3.0, rebuilt and shipped in the jar).
 *
 * v4.6.4 hardening: the bottle drop re-verifies the clear screen at PRESS
 *   time (a Q pressed into the player's own screen would drop their hovered
 *   item - the same press-time invariant class as the 2026-12 audit), every
 *   config load runs the crash recovery (a /armorrepair reload of a damaged
 *   file used to reset everything AND poison the .bak backup with the
 *   defaults), a restarted helper exe survives the old pump's EOF, and the
 *   aim GUI clamps its Apply values to the ranges the config enforces.
 *
 * v3.0.0 INPUT ARCHITECTURE (Abaser-style, at the server owner's request):
 * by default (inputMode=exe) the swaps and the cursor are performed by the
 * mod's small external helper exe (assets/armorrepair/native/
 * CloudesHelper.exe, unpacked to <gameDir>/config/armorrepair/, started
 * with the JVM pid, auto-killed when Minecraft exits by three independent
 * mechanisms) - real window messages for the E key and the hotbar digit
 * keys, a real SendInput move for the hover. The macro key press is the
 * same kind of real OS-level input; only the command SEND is mod-side
 * (the chat-Enter mirror), because that is the feature: the key press
 * means "send the repair command now".
 *
 * The legacy mode (inputMode=packet) keeps the v2.x behavior: the mod sends
 * the swaps through PlayerControllerMP.windowClick and C09 held-item changes inside a C16/C0D session (guiAssist).
 */
@Mod(modid = ArmorRepair.MODID, name = ArmorRepair.NAME, version = ArmorRepair.VERSION,
     acceptedMinecraftVersions = "[1.8.9]", clientSideOnly = true)
public class ArmorRepair {
    public static final String MODID = "armorrepair";
    public static final String NAME = "Cloudes";
    public static final String VERSION = "5.3.0";

    public static final Logger LOGGER = LogManager.getLogger(NAME);

    private static ArmorRepairHandler handler;
    /** The game config dir, captured in preInit (FMLInitializationEvent has no accessors). */
    private static File configDir;

    /**
     * v4.5.0: a log line from code outside a flow (the brain's idle-time
     * bookkeeping) - the dedicated mod log file keeps the main log clean.
     */
    public static void note(String message) {
        DebugLog.log("brain", message);
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        // v4.5.0: the client-side debug log - logs/cloudes-latest.log,
        // rotated Minecraft-style on every start (the history archives stay)
        configDir = event.getModConfigurationDirectory();
        DebugLog.init(configDir.getParentFile());
        DebugLog.log("mod", "Cloudes " + VERSION + " preInit - config dir "
                + configDir.getAbsolutePath());
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        if (FMLCommonHandler.instance().getSide() == Side.CLIENT) {
            // 5.3.0: OneConfig is BUILT INTO the jar (unpacked by the
            // ocboot tweaker at launch). Report the bootstrap outcome in
            // the dedicated log, then gate the whole mod on it.
            reportBoot();
            boolean configReady = OneConfigGate.available();
            if (configReady) {
                try {
                    CloudesConfig.init(configDir);
                } catch (Throwable t) {
                    configReady = false;
                    DebugLog.log("config", "OneConfig failed to initialize: " + t);
                }
            }

            handler = null;
            if (configReady) {
                handler = new ArmorRepairHandler();
                MinecraftForge.EVENT_BUS.register(handler);
            }
            // THE command of the mod - registered always; when OneConfig is
            // missing every path answers with the one-line explanation
            net.minecraftforge.client.ClientCommandHandler.instance
                    .registerCommand(new CloudesCommand());

            if (!configReady) {
                LOGGER.warn("Cloudes runs without its settings framework: "
                        + "OneConfig could not be loaded this session. It is built "
                        + "into the jar - nothing needs downloading; a restart "
                        + "retries the unpack, and a jar that keeps failing is "
                        + "damaged and needs the released jar reinstalled. The "
                        + "reason is in logs/cloudes-latest.log; /cloude explains "
                        + "it too.");
                DebugLog.log("mod", "OneConfig unavailable - the modules stay "
                        + "inactive this session (no crash, defaults not applied)");
                registerInertNotice();
            } else {
                // v4.0.0: the repair keybind (default Y) - one piece per trigger,
                // double-press safety by default (v4.1.0)
                RepairKeybind.register();

                // v4.2.0: the repair MACRO keybind (default TAB) - one real key
                // press sends the configured command exactly like a chat Enter
                // would; v4.2.2: the player's own manual repair key
                RepairMacro.register();

                // v4.4.0: the AimHelper - toggle G, /cloude aim, the settings
                // screen opens with F9
                net.zaminmc.armorrepair.aim.AimHelper.register();

                // v4.4.0: the input QoL guards - chat on a double-tap, chests on
                // a double right-click, cinematic camera forced off
                MinecraftForge.EVENT_BUS.register(
                        new net.zaminmc.armorrepair.qol.QolHandler());

                // v4.6.0: the BowHelper - draw replay through the helper exe
                // (/cloude bow)
                net.zaminmc.armorrepair.bow.BowHandler.register();
                MinecraftForge.EVENT_BUS.register(
                        new net.zaminmc.armorrepair.bow.BowHandler());

                // 5.1.0: the TEXT MACROS - the 5zig text-macro system, the
                // definitions live in the active profile (/cloude macro)
                net.zaminmc.armorrepair.macro.MacroManager.init();
                MinecraftForge.EVENT_BUS.register(
                        new net.zaminmc.armorrepair.macro.MacroHandler());

                // 5.1.0: AUTOTOOLS - hotbar-only tool selection through the
                // helper exe (/cloude autotools, default off)
                MinecraftForge.EVENT_BUS.register(
                        new net.zaminmc.armorrepair.autotools.AutoToolsHandler());
            }

            // v3.0.0: own the external helper exe for the whole session. It is
            // started in the background (non-blocking) and dies automatically
            // when Minecraft exits (shutdown hook + stdin EOF + pid watch in
            // the exe itself).
            if (configReady && HelperBridge.isWindows()) {
                Thread spawner = new Thread(new Runnable() {
                    public void run() {
                        String err = HelperBridge.ensureAlive();
                        if (err != null) {
                            DebugLog.log("helper", "could not start the CloudesHelper "
                                    + "exe: " + err + " - repair flows will use the "
                                    + "packet fallback");
                        }
                    }
                }, "ArmorRepair-HelperStart");
                spawner.setDaemon(true);
                spawner.start();
            } else if (configReady) {
                DebugLog.log("helper", "not Windows - the exe input mode is "
                        + "unavailable, packet fallback will be used");
            }

            Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
                public void run() {
                    HelperBridge.stop();
                    CloudesConfig.shutdown();
                    DebugLog.close();
                }
            }, "ArmorRepair-Shutdown"));

            if (configReady) {
                DebugLog.log("mod", "Cloudes " + VERSION + " loaded - "
                        + loadedSummary());
            }
        }
    }

    /**
     * 5.3.0: carry the ocboot tweaker's bootstrap outcome (Launch
     * blackboard "cloudes.oneconfig.boot") into the dedicated log - the
     * tweaker itself can only log to the relaunch stage, this is where the
     * reason for an unavailable OneConfig becomes durable.
     */
    private static void reportBoot() {
        try {
            Object raw = Launch.blackboard.get("cloudes.oneconfig.boot");
            if (!(raw instanceof Map)) {
                DebugLog.log("mod", "OneConfig bootstrap: no boot status recorded");
                return;
            }
            Map<?, ?> boot = (Map<?, ?>) raw;
            Object state = boot.get("state");
            Object detail = boot.get("detail");
            DebugLog.log("mod", "OneConfig bootstrap: state=" + state
                    + (detail != null ? " - " + detail : ""));
        } catch (Throwable t) {
            DebugLog.log("mod", "OneConfig bootstrap status unreadable: " + t);
        }
    }

    /**
     * One chat line, once, when the session has to run without OneConfig -
     * the player must never discover a silent, dead mod. The listener
     * removes itself after the message (and never throws).
     */
    private static void registerInertNotice() {
        try {
            FMLCommonHandler.instance().bus().register(new InertNoticeListener());
        } catch (Throwable t) {
            DebugLog.log("mod", "could not register the inert notice: " + t);
        }
    }

    /**
     * The one-shot inert chat notice. EventBus only picks up PUBLIC
     * @SubscribeEvent methods, so this is a real class, not an anonymous one.
     */
    private static class InertNoticeListener {
        private boolean done;

        @net.minecraftforge.fml.common.eventhandler.SubscribeEvent
        public void onTick(TickEvent.ClientTickEvent event) {
            if (done || event.phase != TickEvent.Phase.END) {
                return;
            }
            Minecraft mc = Minecraft.getMinecraft();
            if (mc == null || mc.thePlayer == null) {
                return;
            }
            done = true;
            FMLCommonHandler.instance().bus().unregister(this);
            mc.thePlayer.addChatMessage(new ChatComponentText(
                    EnumChatFormatting.RED + "[Cloudes] " + EnumChatFormatting.RESET
                            + "The settings framework (built into the mod) could not "
                            + "load - the mod stays inactive this session. Nothing "
                            + "needs downloading: a restart retries the built-in copy, "
                            + "and a jar that keeps failing needs a reinstall. "
                            + "Reason: logs/cloudes-latest.log"));
        }
    }

    /** The loaded-settings line for the debug log (null-safe). */
    private static String loadedSummary() {
        try {
            return CloudesConfig.summary();
        } catch (Throwable t) {
            return "(config summary unavailable)";
        }
    }

    public ArmorRepairHandler getHandler() {
        return handler;
    }

    /**
     * The live client handler for static module glue (null before init) -
     * the macro module's flow-busy gate reads the brain state through it.
     */
    public static ArmorRepairHandler activeHandler() {
        return handler;
    }
}
