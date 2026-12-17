package net.zaminmc.armorrepair.macro;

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

/**
 * /macro [list] - the text-macro control command (the 5zig macros, at
 * Cloudes' conventions):
 *
 *   (default)            open the macro list GUI
 *   list                 print the macros in chat
 *
 * Macros live in config/armorrepair/macros.json and are edited in the
 * GUI (/macro) - chords, messages and the autoSend switch all live there.
 */
public class MacroCommand extends CommandBase {

    @Override
    public String getCommandName() {
        return "macro";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/macro [list]";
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
        String sub = args.length == 0 ? "gui" : args[0].toLowerCase();
        if ("gui".equals(sub)) {
            Minecraft.getMinecraft().displayGuiScreen(new GuiMacroList(null));
            return;
        }
        if ("list".equals(sub)) {
            List<TextMacro> macros = MacroManager.macros;
            if (macros.isEmpty()) {
                say(sender, EnumChatFormatting.GRAY
                        + "No text macros yet - open the editor with /macro");
                return;
            }
            say(sender, EnumChatFormatting.WHITE + "Text macros ("
                    + macros.size() + "):");
            for (int i = 0; i < macros.size(); i++) {
                TextMacro macro = macros.get(i);
                say(sender, EnumChatFormatting.GRAY + "  " + (i + 1) + ". "
                        + EnumChatFormatting.WHITE
                        + MacroKeys.display(macro.getKeys(), MacroManager.KEY_NAMES)
                        + EnumChatFormatting.GRAY + " -> "
                        + (macro.isAutoSend() ? "send: " : "prefill: ")
                        + macro.getMessage());
            }
            return;
        }
        throw new WrongUsageException(getCommandUsage(sender));
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender,
                                                String[] args, BlockPos pos) {
        if (args.length == 1) {
            List<String> out = new ArrayList<String>();
            for (String s : new String[]{"gui", "list"}) {
                if (s.startsWith(args[0].toLowerCase())) {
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
