package net.zaminmc.armorrepair;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.zaminmc.armorrepair.helper.HelperBridge;

/**
 * /cloude - THE command of the mod (with /cloudes as an alias). Everything
 * the mod can do lives under this one root:
 *
 * <pre>
 * /cloude                     open the settings screen (F9 by default)
 * /cloude on|off              the master switch (persisted in the profile)
 * /cloude status              one-screen state summary
 * /cloude repair              trigger ONE repair flow now (the keybind's job)
 * /cloude mode <manual|semi|full>
 * /cloude safety <on|off>     the double-press requirement
 * /cloude debug <on|off>      verbose logging
 * /cloude profiling <on|off|reset>   the learned manual-mode repair press
 * /cloude log                 the dedicated log file's path
 * /cloude restart             restart the helper exe
 * /cloude aim [on|off|add|remove|status]   the Aim Assist
 * /cloude bow [on|off|mode|reset]          the Bow Helper
 * /cloude autotools [on|off|durability|status]
 * /cloude qol [chat|chests|cinematic] [on|off]
 * /cloude macro               the macro editor GUI
 * /cloude profile ...         the profile system (list/switch/create/clone/
 *                             rename/delete/export/import)
 * </pre>
 *
 * Tab completion suggests subcommands, profile names (from the profile
 * system), export files and import sections dynamically - never filesystem
 * paths.
 */
public class CloudesCommand extends CommandBase {

    private static final String[] IMPORT_SECTIONS = {"macros", "options",
            "aim-assist", "macro-settings", "general-settings"};

    @Override
    public String getCommandName() {
        return "cloude";
    }

    @Override
    public List<String> getCommandAliases() {
        List<String> aliases = new ArrayList<String>();
        aliases.add("cloudes");
        return aliases;
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/cloude [on|off|status|open|repair|test|diagnose|mode|safety|debug"
                + "|profiling|log|restart|aim|bow|autotools|qol|macro|profile] ...";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public boolean canCommandSenderUseCommand(ICommandSender sender) {
        return true; // client command
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) throws CommandException {
        String sub = args.length == 0 ? "open" : args[0].toLowerCase();
        DebugLog.log("cmd", "/cloude " + joinArgs(args));
        ArmorRepairHandler handler = ArmorRepair.activeHandler();
        RepairBrain brain = handler == null ? null : handler.getBrain();

        if ("open".equals(sub)) {
            requireConfig(sender);
            CloudesConfig.get().openGui();
        } else if ("status".equals(sub)) {
            requireConfig(sender);
            status(sender, brain);
        } else if ("on".equals(sub) || "off".equals(sub)) {
            requireConfig(sender);
            CloudesConfig.setModEnabled("on".equals(sub));
            say(sender, "Cloudes " + ("on".equals(sub)
                    ? EnumChatFormatting.GREEN + "enabled"
                    : EnumChatFormatting.RED + "disabled")
                    + EnumChatFormatting.WHITE + " - saved to the "
                    + CloudesConfig.activeProfile() + " profile.");
        } else if ("repair".equals(sub)) {
            requireHandler(sender);
            Minecraft mc = Minecraft.getMinecraft();
            if (mc == null || mc.thePlayer == null) {
                say(sender, EnumChatFormatting.RED + "Not in game - join a server / world first.");
                return;
            }
            String reason = handler.triggerRepair(mc, mc.thePlayer, false);
            if (reason == null) {
                say(sender, "Repair flow started: the most damaged armor piece is "
                        + "repaired once. (The keybind does the same.)");
            } else if ("busy".equals(reason)) {
                say(sender, EnumChatFormatting.YELLOW + "A repair flow is already running - "
                        + "press nothing, it finishes on its own.");
            } else if ("cooldown".equals(reason)) {
                say(sender, EnumChatFormatting.YELLOW + "Cooling down - ready in "
                        + String.format("%.1f", handler.getBrain().getCooldownRemaining() / 20.0) + "s.");
            }
        } else if ("mode".equals(sub)) {
            requireConfig(sender);
            if (args.length > 1) {
                if (!CloudesConfig.setRepairMode(args[1])) {
                    throw new WrongUsageException("/cloude mode [manual|semi|full]");
                }
                say(sender, "Repair mode " + EnumChatFormatting.GREEN
                        + CloudesConfig.repairModeName() + EnumChatFormatting.WHITE
                        + ": " + modeDescription() + " - saved.");
            } else {
                say(sender, "Repair mode: " + EnumChatFormatting.GREEN
                        + CloudesConfig.repairModeName() + EnumChatFormatting.WHITE
                        + " - switch with /cloude mode manual|semi|full");
            }
        } else if ("safety".equals(sub)) {
            requireConfig(sender);
            boolean on = args.length > 1 ? parseOnOff(args[1]) : !CloudesConfig.requireDoublePress;
            CloudesConfig.setSafety(on);
            say(sender, "Double-press safety " + colored(on)
                    + " - press the repair key TWICE within half a second to start a repair.");
        } else if ("debug".equals(sub)) {
            requireConfig(sender);
            boolean on = args.length > 1 ? parseOnOff(args[1]) : !CloudesConfig.debug;
            CloudesConfig.setDebug(on);
            say(sender, "Verbose logging " + colored(on)
                    + " - the full narrative also goes to " + DebugLog.latestPath());
        } else if ("profiling".equals(sub)) {
            requireConfig(sender);
            requireHandler(sender);
            ManualProfile p = handler.getProfile();
            if (args.length > 1 && "reset".equalsIgnoreCase(args[1])) {
                p.reset();
                CloudesConfig.requestSave();
                say(sender, "Manual-mode profiling reset - everything learned so far is forgotten.");
            } else if (args.length > 1) {
                boolean on = parseOnOff(args[1]);
                CloudesConfig.setManualProfile(on);
                say(sender, "Manual-mode profiling " + colored(on) + (on
                        ? " - the next manual repair replays your learned press ("
                            + p.summary() + ")."
                        : " - nothing is replayed, but the profile keeps learning."));
            } else {
                say(sender, EnumChatFormatting.GRAY + "Manual-mode profiling: "
                        + (CloudesConfig.manualProfile
                            ? EnumChatFormatting.GREEN + "ON (the learned press is replayed)"
                            : EnumChatFormatting.YELLOW + "OFF (learning only)"));
                say(sender, EnumChatFormatting.GRAY + "profile: " + EnumChatFormatting.WHITE
                        + p.summary());
                say(sender, EnumChatFormatting.GRAY + "switch with /cloude profiling on|off,"
                        + " clear with /cloude profiling reset");
            }
        } else if ("log".equals(sub)) {
            say(sender, "Client debug log: " + DebugLog.latestPath());
            say(sender, EnumChatFormatting.GRAY + "history: logs/armorrepair-YYYY-MM-DD-N.log.gz"
                    + " (one archive per game start)");
        } else if ("restart".equals(sub)) {
            HelperBridge.stop();
            String err = HelperBridge.ensureAlive();
            if (err == null) {
                say(sender, EnumChatFormatting.GREEN + "Helper exe restarted (version "
                        + HelperBridge.getVersion() + ").");
            } else {
                say(sender, EnumChatFormatting.RED + "Helper exe failed to start: " + err);
            }
        } else if ("test".equals(sub)) {
            requireHandler(sender);
            Minecraft mc = Minecraft.getMinecraft();
            if (mc == null || mc.thePlayer == null) {
                say(sender, EnumChatFormatting.RED + "TEST not started: join a server / world first.");
                return;
            }
            String err = handler.beginTest(mc, mc.thePlayer);
            if ("busy".equals(err)) {
                say(sender, EnumChatFormatting.RED + "TEST not started: a repair flow is "
                        + "already running - wait for it, then run the test again");
            } else if (err != null) {
                say(sender, EnumChatFormatting.RED + "TEST not started: "
                        + RepairBrain.reasonMessage(err));
            } else {
                say(sender, "TEST queued: ONE narrated repair flow starts now. "
                        + "Watch chat for the [AR-TEST] verdict.");
            }
        } else if ("diagnose".equals(sub)) {
            requireHandler(sender);
            Minecraft mc = Minecraft.getMinecraft();
            if (mc == null || mc.thePlayer == null) {
                say(sender, EnumChatFormatting.RED + "DIAGNOSE not started: join a server / world first.");
                return;
            }
            String err = handler.beginDiagnose(mc, mc.thePlayer);
            if ("no-exe".equals(err)) {
                say(sender, EnumChatFormatting.RED + "DIAGNOSE needs EXE mode on Windows");
            } else if ("busy".equals(err)) {
                say(sender, EnumChatFormatting.RED + "DIAGNOSE not started: a repair flow "
                        + "or another diagnose is already running");
            } else {
                say(sender, "DIAGNOSE queued: the cursor moves to the helmet slot and every "
                        + "coordinate layer is reported (log prefix [AR-DIAG]). Nothing is pressed.");
            }
        } else if ("aim".equals(sub)) {
            aim(sender, args);
        } else if ("bow".equals(sub)) {
            bow(sender, args);
        } else if ("autotools".equals(sub)) {
            autotools(sender, args);
        } else if ("qol".equals(sub)) {
            qol(sender, args);
        } else if ("macro".equals(sub)) {
            requireConfig(sender);
            Minecraft mc = Minecraft.getMinecraft();
            if (mc != null) {
                mc.displayGuiScreen(new net.zaminmc.armorrepair.macro.GuiMacroList(mc.currentScreen));
            }
        } else if ("profile".equals(sub)) {
            requireConfig(sender);
            profile(sender, args);
        } else {
            throw new WrongUsageException(getCommandUsage(sender));
        }
    }

    // ------------------------------------------------------------ sub-trees

    private void status(ICommandSender sender, RepairBrain brain) {
        say(sender, EnumChatFormatting.GRAY + "Cloudes " + ArmorRepair.VERSION
                + EnumChatFormatting.WHITE + " - profile " + EnumChatFormatting.GREEN
                + CloudesConfig.activeProfile() + EnumChatFormatting.GRAY + ", "
                + CloudesConfig.summary());
        if (brain != null) {
            say(sender, EnumChatFormatting.GRAY + "repair state: " + EnumChatFormatting.WHITE
                    + brain.stateName()
                    + (brain.isRuntimeEnabled() ? ""
                        : EnumChatFormatting.RED + " [repair disabled]"));
        }
        String helper;
        if (!CloudesConfig.exeMode()) {
            helper = EnumChatFormatting.GRAY + "input mode: packet (legacy)";
        } else if (HelperBridge.isAlive()) {
            helper = EnumChatFormatting.GREEN + "input mode: exe - helper "
                    + EnumChatFormatting.WHITE + HelperBridge.getVersion()
                    + EnumChatFormatting.GREEN + " running";
        } else if (HelperBridge.isWindows()) {
            helper = EnumChatFormatting.YELLOW + "input mode: exe - helper NOT running "
                    + "(/cloude restart to try now)";
        } else {
            helper = EnumChatFormatting.YELLOW + "input mode: exe - NOT WINDOWS, packet "
                    + "fallback will be used";
        }
        say(sender, helper);
        say(sender, EnumChatFormatting.GRAY + "settings screen: F9 (rebindable in the UI)"
                + " - everything: /cloude help");
    }

    private void aim(ICommandSender sender, String[] args) throws CommandException {
        requireConfig(sender);
        if (args.length == 1) {
            say(sender, EnumChatFormatting.GRAY + "Aim Assist: "
                    + colored(CloudesConfig.aimAssistEnabled)
                    + EnumChatFormatting.GRAY + " strength " + CloudesConfig.aimStrength
                    + ", cone " + (int) CloudesConfig.aimFov + "°, ignored: "
                    + (CloudesConfig.ignoredPlayers.isEmpty() ? "none"
                        : String.join(", ", CloudesConfig.ignoredPlayers))
                    + "  (/cloude aim on|off|add|remove)");
            return;
        }
        String action = args[1].toLowerCase();
        if ("on".equals(action) || "off".equals(action)) {
            boolean on = "on".equals(action);
            CloudesConfig.setAimAssistEnabled(on);
            say(sender, "Aim Assist " + colored(on) + " - toggle in game with G too.");
        } else if ("add".equals(action)) {
            if (args.length < 3) {
                throw new WrongUsageException("/cloude aim add <player>");
            }
            boolean added = CloudesConfig.addIgnoredPlayer(args[2]);
            say(sender, added
                    ? "The Aim Assist will never target " + EnumChatFormatting.WHITE + args[2] + "."
                    : EnumChatFormatting.YELLOW + args[2] + " is already on the ignore list.");
        } else if ("remove".equals(action)) {
            if (args.length < 3) {
                throw new WrongUsageException("/cloude aim remove <player>");
            }
            boolean removed = CloudesConfig.removeIgnoredPlayer(args[2]);
            say(sender, removed
                    ? "Removed " + EnumChatFormatting.WHITE + args[2]
                        + EnumChatFormatting.WHITE + " from the ignore list."
                    : EnumChatFormatting.YELLOW + args[2] + " was not on the ignore list.");
        } else {
            throw new WrongUsageException("/cloude aim [on|off|add|remove] [player]");
        }
    }

    private void bow(ICommandSender sender, String[] args) throws CommandException {
        requireConfig(sender);
        if (args.length == 1) {
            say(sender, EnumChatFormatting.GRAY + "Bow Helper: "
                    + colored(CloudesConfig.bowHelperEnabled)
                    + EnumChatFormatting.GRAY + " mode " + CloudesConfig.bowModeName()
                    + "  (/cloude bow on|off|mode|reset)");
            return;
        }
        String action = args[1].toLowerCase();
        if ("on".equals(action) || "off".equals(action)) {
            CloudesConfig.setBowHelperEnabled("on".equals(action));
            say(sender, "Bow Helper " + colored("on".equals(action)));
        } else if ("mode".equals(action)) {
            if (args.length < 3 || !CloudesConfig.setBowHelperMode(args[2])) {
                throw new WrongUsageException("/cloude bow mode fresh|best");
            }
            say(sender, "Bow Helper mode " + EnumChatFormatting.GREEN
                    + CloudesConfig.bowModeName() + EnumChatFormatting.WHITE
                    + " - every burst is armed by one manual draw.");
        } else if ("reset".equals(action)) {
            CloudesConfig.setBowHelperBest(-1L);
            say(sender, "Stored draw duration cleared - record a new one by drawing your bow.");
        } else {
            throw new WrongUsageException("/cloude bow [on|off|mode|reset]");
        }
    }

    private void autotools(ICommandSender sender, String[] args) throws CommandException {
        requireConfig(sender);
        if (args.length == 1) {
            say(sender, EnumChatFormatting.GRAY + "AutoTools: "
                    + colored(CloudesConfig.autotoolsEnabled)
                    + EnumChatFormatting.GRAY + " empty-hand-for-toolless-blocks: "
                    + colored(CloudesConfig.autotoolsEmptyHand));
            return;
        }
        String action = args[1].toLowerCase();
        if ("on".equals(action) || "off".equals(action)) {
            boolean on = "on".equals(action);
            CloudesConfig.autotoolsEnabled = on;
            CloudesConfig.requestSave();
            say(sender, "AutoTools " + colored(on)
                    + " - the helper exe selects the hotbar slot, hotbar only.");
        } else if ("durability".equals(action)) {
            if (args.length < 3) {
                throw new WrongUsageException("/cloude autotools durability on|off");
            }
            boolean on = parseOnOff(args[2]);
            CloudesConfig.autotoolsEmptyHand = on;
            CloudesConfig.requestSave();
            say(sender, "Empty-hand for toolless blocks " + colored(on)
                    + " - scoped exactly to grass/flowers/leaves with no shears.");
        } else {
            throw new WrongUsageException("/cloude autotools [on|off|durability]");
        }
    }

    private void qol(ICommandSender sender, String[] args) throws CommandException {
        requireConfig(sender);
        if (args.length == 1) {
            say(sender, EnumChatFormatting.GRAY + "Input QoL: chat="
                    + colored(CloudesConfig.doubleTapChat) + EnumChatFormatting.GRAY
                    + " chests=" + colored(CloudesConfig.doubleTapChests)
                    + EnumChatFormatting.GRAY + " block-cinematic="
                    + colored(CloudesConfig.blockCinematic));
            return;
        }
        boolean on = args.length > 2 && parseOnOff(args[2]);
        if (!CloudesConfig.setQolGuard(args[1].toLowerCase(), on)) {
            throw new WrongUsageException("/cloude qol [chat|chests|cinematic] [on|off]");
        }
        say(sender, "QoL guard " + args[1].toLowerCase() + " " + colored(on));
    }

    private void profile(ICommandSender sender, String[] args) throws CommandException {
        requireConfig(sender);
        net.zaminmc.armorrepair.profile.ProfileManager pm = CloudesConfig.profiles();
        if (args.length == 1) {
            StringBuilder sb = new StringBuilder();
            for (String p : pm.listProfiles()) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(p.equalsIgnoreCase(pm.getActive())
                        ? EnumChatFormatting.GREEN + p + EnumChatFormatting.GRAY + " (active)"
                        : p);
            }
            say(sender, "Current profile: " + EnumChatFormatting.GREEN + pm.getActive());
            say(sender, EnumChatFormatting.GRAY + "Available: " + EnumChatFormatting.WHITE + sb);
            say(sender, EnumChatFormatting.GRAY + "list|<name>|create|clone|rename|delete|"
                    + "export|import - see /cloude help");
            return;
        }
        String action = args[1].toLowerCase();
        if ("list".equals(action)) {
            StringBuilder sb = new StringBuilder();
            for (String p : pm.listProfiles()) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(p.equalsIgnoreCase(pm.getActive())
                        ? EnumChatFormatting.GREEN + p + EnumChatFormatting.GRAY + " (active)"
                        : p);
            }
            say(sender, "Profiles: " + EnumChatFormatting.WHITE + sb);
        } else if ("create".equals(action)) {
            String name = args.length > 2 ? args[2]
                    : autoProfileName(pm);
            String created = CloudesConfig.createProfile(name);
            if (created == null) {
                say(sender, EnumChatFormatting.RED + "Could not create '" + name
                        + "': the name must be 1-32 characters (letters, numbers,"
                        + " spaces, - _ ( )) and not already in use.");
                return;
            }
            say(sender, "Profile " + EnumChatFormatting.GREEN + created
                    + EnumChatFormatting.WHITE + " created with the default settings."
                    + " The active profile is still " + pm.getActive()
                    + " - switch with /cloude profile " + created);
        } else if ("clone".equals(action)) {
            if (args.length < 4) {
                throw new WrongUsageException("/cloude profile clone <source-profile> <new-name>");
            }
            String created = CloudesConfig.cloneProfile(args[2], args[3]);
            if (created == null) {
                say(sender, EnumChatFormatting.RED + "Could not clone '" + args[2]
                        + "': check that the source profile exists and the new name"
                        + " is valid and unused.");
                return;
            }
            say(sender, "Cloned " + EnumChatFormatting.WHITE + pm.canonicalName(args[2])
                    + EnumChatFormatting.WHITE + " into " + EnumChatFormatting.GREEN + created
                    + EnumChatFormatting.WHITE + " (independent copy, not activated).");
        } else if ("rename".equals(action)) {
            if (args.length < 4) {
                throw new WrongUsageException("/cloude profile rename <profile> <new-name>");
            }
            String renamed = CloudesConfig.renameProfile(args[2], args[3]);
            if (renamed == null) {
                say(sender, EnumChatFormatting.RED + "Could not rename '" + args[2]
                        + "': check that the profile exists and the new name is"
                        + " valid and unused.");
                return;
            }
            say(sender, "Profile " + EnumChatFormatting.WHITE + args[2]
                    + EnumChatFormatting.WHITE + " renamed to " + EnumChatFormatting.GREEN
                    + renamed + EnumChatFormatting.WHITE + " - all settings kept.");
        } else if ("delete".equals(action)) {
            if (args.length < 3) {
                throw new WrongUsageException("/cloude profile delete <profile>");
            }
            String target = pm.canonicalName(args[2]);
            if (!CloudesConfig.deleteProfile(args[2])) {
                say(sender, EnumChatFormatting.RED + "Could not delete '" + args[2]
                        + "': it may not exist, or it is the last profile (the mod"
                        + " always runs on an active profile).");
                return;
            }
            say(sender, "Profile " + EnumChatFormatting.WHITE + target
                    + EnumChatFormatting.WHITE + " deleted."
                    + (pm.getActive().equalsIgnoreCase(target)
                        ? " The " + EnumChatFormatting.GREEN + pm.getActive()
                            + EnumChatFormatting.WHITE + " profile is active now."
                        : ""));
        } else if ("export".equals(action)) {
            File exported = CloudesConfig.exportProfile(args.length > 2 ? args[2] : null);
            if (exported == null) {
                say(sender, EnumChatFormatting.RED + "Could not export '"
                        + (args.length > 2 ? args[2] : CloudesConfig.activeProfile()) + "'.");
                return;
            }
            say(sender, "Exported to " + EnumChatFormatting.WHITE
                    + exported.getAbsolutePath());
        } else if ("import".equals(action)) {
            if (args.length < 3) {
                throw new WrongUsageException("/cloude profile import <source-profile> [section]");
            }
            String section = args.length > 3 ? args[3].toLowerCase() : null;
            if (section != null && !section.equals("all")
                    && CloudesConfig.sectionFields(section) == null) {
                say(sender, EnumChatFormatting.RED + "Unknown section '" + args[3]
                        + "'. Sections: " + String.join(", ", IMPORT_SECTIONS) + ".");
                return;
            }
            File source = pm.resolveImportSource(args[2]);
            String err = CloudesConfig.importFrom(source, "all".equals(section) ? null : section);
            if (err != null) {
                say(sender, EnumChatFormatting.RED + "Import failed: " + err
                        + EnumChatFormatting.GRAY + " (the active profile is unchanged)");
                return;
            }
            say(sender, "Imported " + EnumChatFormatting.GREEN
                    + ("all".equals(section) ? "everything" : section)
                    + EnumChatFormatting.WHITE + " from " + EnumChatFormatting.WHITE + args[2]
                    + EnumChatFormatting.WHITE + " into the " + pm.getActive()
                    + " profile. The active profile did not change.");
        } else {
            // /cloude profile <name> - switch to an existing profile
            String target = pm.canonicalName(args[1]);
            if (target == null) {
                say(sender, EnumChatFormatting.RED + "There is no profile named '" + args[1]
                        + "'. Available: " + String.join(", ", pm.listProfiles()) + ".");
                return;
            }
            if (target.equalsIgnoreCase(pm.getActive())) {
                say(sender, EnumChatFormatting.YELLOW + target + " is already active.");
                return;
            }
            if (!CloudesConfig.switchProfile(target)) {
                say(sender, EnumChatFormatting.RED + "Could not switch to " + target
                        + " - its file could not be loaded and the active profile"
                        + " is unchanged. Details are in the mod log.");
                return;
            }
            say(sender, "Switched to the " + EnumChatFormatting.GREEN + target
                    + EnumChatFormatting.WHITE + " profile - its complete configuration"
                    + " is applied and saved as active.");
        }
    }

    // ------------------------------------------------------------ tab completion

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args,
                                                BlockPos pos) {
        // never touch the config classes when OneConfig is unavailable
        if (!OneConfigGate.available()) {
            return null;
        }
        if (args.length == 1) {
            return filter(new String[]{"on", "off", "status", "open", "repair", "test",
                    "diagnose", "mode", "safety", "debug", "profiling", "log", "restart",
                    "aim", "bow", "autotools", "qol", "macro", "profile"}, args[0]);
        }
        String head = args[0].toLowerCase();
        String[] opts = null;
        if ("profile".equals(head)) {
            net.zaminmc.armorrepair.profile.ProfileManager pm = CloudesConfig.profiles();
            List<String> profiles = pm == null
                    ? new ArrayList<String>() : pm.listProfiles();
            if (args.length == 2) {
                List<String> out = filter(new String[]{"list", "create", "clone",
                        "rename", "delete", "export", "import"}, args[1]);
                // a bare profile name switches - offer those too
                for (String p : profiles) {
                    if (p.toLowerCase().startsWith(args[1].toLowerCase())) {
                        out.add(p);
                    }
                }
                return out;
            }
            if (args.length == 3 && ("clone".equals(args[1].toLowerCase())
                    || "rename".equals(args[1].toLowerCase())
                    || "delete".equals(args[1].toLowerCase()))) {
                return filterList(profiles, args[2]);
            }
            if (args.length == 3 && "export".equals(args[1].toLowerCase())) {
                return filterList(profiles, args[2]);
            }
            if (args.length == 3 && "import".equals(args[1].toLowerCase())) {
                List<String> sources = pm == null
                        ? new ArrayList<String>() : pm.listImportSources();
                return filterList(sources, args[2]);
            }
            if (args.length == 4 && "import".equals(args[1].toLowerCase())) {
                return filter(IMPORT_SECTIONS, args[3]);
            }
            if (args.length == 4 && ("clone".equals(args[1].toLowerCase())
                    || "rename".equals(args[1].toLowerCase()))) {
                return null; // a free name - nothing to complete
            }
            return null;
        }
        if (args.length == 2) {
            if ("mode".equals(head)) {
                opts = new String[]{"manual", "semi", "full"};
            } else if ("safety".equals(head) || "debug".equals(head)
                    || "profiling".equals(head)) {
                opts = "profiling".equals(head)
                        ? new String[]{"on", "off", "reset"} : new String[]{"on", "off"};
            } else if ("bow".equals(head)) {
                opts = new String[]{"on", "off", "mode", "reset"};
            } else if ("autotools".equals(head)) {
                opts = new String[]{"on", "off", "durability"};
            } else if ("qol".equals(head)) {
                opts = new String[]{"chat", "chests", "cinematic"};
            } else if ("aim".equals(head)) {
                opts = new String[]{"on", "off", "add", "remove"};
            }
            if (opts != null) {
                return filter(opts, args[1]);
            }
            return null;
        }
        if (args.length == 3) {
            if ("bow".equals(head) && "mode".equals(args[1].toLowerCase())) {
                return filter(new String[]{"fresh", "best"}, args[2]);
            }
            if ("autotools".equals(head) && "durability".equals(args[1].toLowerCase())) {
                return filter(new String[]{"on", "off"}, args[2]);
            }
            if ("aim".equals(head)
                    && ("add".equals(args[1].toLowerCase()) || "remove".equals(args[1].toLowerCase()))) {
                List<String> out = new ArrayList<String>();
                if (CloudesConfig.get() != null) {
                    for (String n : CloudesConfig.ignoredPlayers) {
                        if (n.toLowerCase().startsWith(args[2].toLowerCase())) {
                            out.add(n);
                        }
                    }
                }
                return out.isEmpty() ? null : out;
            }
            if ("qol".equals(head)) {
                return filter(new String[]{"on", "off"}, args[2]);
            }
        }
        return null;
    }

    // ------------------------------------------------------------ helpers

    private void requireConfig(ICommandSender sender) throws CommandException {
        // the gate first: when OneConfig is missing, the CloudesConfig class
        // itself cannot load and must not be touched
        if (!OneConfigGate.available() || CloudesConfig.get() == null) {
            throw new CommandException(unavailable());
        }
    }

    private void requireHandler(ICommandSender sender) throws CommandException {
        if (!OneConfigGate.available()) {
            throw new CommandException(unavailable());
        }
        if (ArmorRepair.activeHandler() == null) {
            throw new CommandException("Cloudes is still starting up - try again in a moment.");
        }
    }

    /** The message when OneConfig could not be loaded this session. */
    private static String unavailable() {
        return EnumChatFormatting.RED + "OneConfig (built into this mod) could not load, "
                + "so Cloudes stays inactive this session. Nothing needs downloading "
                + "- a restart retries the built-in copy, and a jar that keeps "
                + "failing is damaged and needs a reinstall. The reason is in "
                + "logs/cloudes-latest.log.";
    }

    private String modeDescription() {
        String m = CloudesConfig.repairModeName();
        if ("manual".equals(m)) {
            return "the key stages and holds the piece, YOU repair it (macro key or chat)"
                    + " and it goes back on automatically";
        }
        if ("semi".equals(m)) {
            return "the mod sends the repair command twice itself and the piece goes"
                    + " back on automatically";
        }
        return "like semi, and the flow also starts itself when armor falls under "
                + CloudesConfig.autoRepairBelow + "%";
    }

    /** A free "Profile N" name for /cloude profile create without a name. */
    private String autoProfileName(net.zaminmc.armorrepair.profile.ProfileManager pm) {
        for (int i = 2; i < 100; i++) {
            String candidate = "Profile " + i;
            if (!pm.exists(candidate)) {
                return candidate;
            }
        }
        return "Profile " + (System.currentTimeMillis() % 100000);
    }

    private static boolean parseOnOff(String arg) throws CommandException {
        if ("on".equalsIgnoreCase(arg) || "true".equalsIgnoreCase(arg)
                || "1".equals(arg)) return true;
        if ("off".equalsIgnoreCase(arg) || "false".equalsIgnoreCase(arg)
                || "0".equals(arg)) return false;
        throw new WrongUsageException("Expected on|off, got '" + arg + "'");
    }

    private static String colored(boolean on) {
        return on ? EnumChatFormatting.GREEN + "on" + EnumChatFormatting.WHITE
                : EnumChatFormatting.RED + "off" + EnumChatFormatting.WHITE;
    }

    private static List<String> filter(String[] options, String prefix) {
        List<String> out = new ArrayList<String>();
        for (String o : options) {
            if (o.startsWith(prefix.toLowerCase())) {
                out.add(o);
            }
        }
        return out.isEmpty() ? null : out;
    }

    private static List<String> filterList(List<String> options, String prefix) {
        List<String> out = new ArrayList<String>();
        for (String o : options) {
            if (o.toLowerCase().startsWith(prefix.toLowerCase())) {
                out.add(o);
            }
        }
        return out.isEmpty() ? null : out;
    }

    /** Space-joined args for the debug log (empty -> "open"). */
    private static String joinArgs(String[] args) {
        if (args == null || args.length == 0) return "open";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < args.length; i++) {
            sb.append(i == 0 ? "" : " ").append(args[i]);
        }
        return sb.toString();
    }

    private static void say(ICommandSender sender, String text) {
        sender.addChatMessage(new ChatComponentText(
                EnumChatFormatting.AQUA + "[Cloudes] " + EnumChatFormatting.WHITE + text));
    }
}
