package net.zaminmc.armorrepair.autotools;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;

import net.zaminmc.armorrepair.ArmorRepair;
import net.zaminmc.armorrepair.ArmorRepairConfig;
import net.zaminmc.armorrepair.DebugLog;
import net.zaminmc.armorrepair.helper.HelperBridge;

/**
 * /autotools [status|on|off|durability on|off] - the client-side control
 * command for the AutoTools module (5.1.0).
 *
 *   on / off            enable or disable the module (persisted)
 *   durability on|off   the durability option for the toolless blocks
 *                       (grass/flowers/leaves with no shears): ON lets an
 *                       empty hotbar slot take over while a tool is held,
 *                       OFF (default) keeps the held tool
 *   status (default)    enabled state, the option states, helper state
 */
public class AutoToolsCommand extends CommandBase {

    @Override
    public String getCommandName() {
        return "autotools";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/autotools [status|on|off|durability on|off]";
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
    public void processCommand(ICommandSender sender, String[] args)
            throws CommandException {
        String sub = args.length == 0 ? "status" : args[0].toLowerCase();
        if ("on".equals(sub) || "off".equals(sub)) {
            boolean on = "on".equals(sub);
            ArmorRepairConfig.autotoolsEnabled = on;
            ArmorRepairConfig.getConfigFile().get(
                    "autotools", "enabled", on).set(on);
            ArmorRepairConfig.getConfigFile().save();
            DebugLog.log("autotools", "autotools -> "
                    + (on ? "ENABLED" : "DISABLED") + " (persisted)");
            say(sender, "AutoTools " + (on
                    ? EnumChatFormatting.GREEN + "ENABLED" + EnumChatFormatting.WHITE
                        + " - the helper picks your tools (hotbar only)"
                    : EnumChatFormatting.RED + "DISABLED" + EnumChatFormatting.WHITE));
            return;
        }
        if ("durability".equals(sub)) {
            if (args.length < 2
                    || (!"on".equalsIgnoreCase(args[1])
                        && !"off".equalsIgnoreCase(args[1]))) {
                throw new WrongUsageException("/autotools durability on|off");
            }
            boolean on = "on".equalsIgnoreCase(args[1]);
            ArmorRepairConfig.autotoolsEmptyHand = on;
            ArmorRepairConfig.getConfigFile().get(
                    "autotools", "emptyHandForToollessBlocks", on).set(on);
            ArmorRepairConfig.getConfigFile().save();
            DebugLog.log("autotools", "empty-hand durability option -> "
                    + (on ? "ON" : "OFF") + " (persisted)");
            say(sender, on
                    ? "On toolless blocks (grass, flowers, leaves - no shears in "
                        + "the hotbar) an " + EnumChatFormatting.YELLOW + "EMPTY SLOT"
                        + EnumChatFormatting.WHITE + " may take over while a tool is"
                        + " held, so the tool keeps its durability."
                    : EnumChatFormatting.GREEN + "The held tool stays"
                        + EnumChatFormatting.WHITE + " on toolless blocks - the empty"
                        + " hand is never selected just to save durability.");
            return;
        }
        if ("status".equals(sub)) {
            say(sender, "AutoTools (in Cloudes "
                    + net.zaminmc.armorrepair.ArmorRepair.VERSION + "): "
                    + (ArmorRepairConfig.autotoolsEnabled
                        ? EnumChatFormatting.GREEN + "ENABLED"
                        : EnumChatFormatting.RED + "DISABLED")
                    + EnumChatFormatting.GRAY + "  enable with /autotools on");
            say(sender, EnumChatFormatting.GRAY + "attacking: sword (axe without a"
                    + " sword) | stone: the pickaxe that can harvest | wool: shears"
                    + " | wood: axe | dirt: shovel | no suitable tool: the held tool"
                    + " stays");
            say(sender, EnumChatFormatting.GRAY + "durability option (empty hand on"
                    + " toolless blocks): "
                    + (ArmorRepairConfig.autotoolsEmptyHand ? "ON" : "OFF (default)"));
            say(sender, EnumChatFormatting.GRAY + "helper: "
                    + (HelperBridge.isWindows()
                        ? (HelperBridge.isAlive()
                            ? "up (v" + HelperBridge.getVersion() + ")"
                            : "not running")
                        : "not Windows - the exe input mode is unavailable"));
            return;
        }
        throw new WrongUsageException(getCommandUsage(sender));
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender,
                                                String[] args, BlockPos pos) {
        if (args.length == 1) {
            List<String> out = new ArrayList<String>();
            for (String s : new String[]{"status", "on", "off", "durability"}) {
                if (s.startsWith(args[0].toLowerCase())) {
                    out.add(s);
                }
            }
            return out;
        }
        if (args.length == 2 && "durability".equals(args[0].toLowerCase())) {
            List<String> out = new ArrayList<String>();
            for (String s : new String[]{"on", "off"}) {
                if (s.startsWith(args[1].toLowerCase())) {
                    out.add(s);
                }
            }
            return out;
        }
        return null;
    }

    private static void say(ICommandSender sender, String text) {
        sender.addChatMessage(new ChatComponentText(
                EnumChatFormatting.AQUA + "[Cloudes] "
                        + EnumChatFormatting.WHITE + text));
    }
}
