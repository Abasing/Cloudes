package net.zaminmc.armorrepair.macro;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraftforge.client.ClientCommandHandler;

import org.lwjgl.input.Keyboard;

import net.zaminmc.armorrepair.ArmorRepair;
import net.zaminmc.armorrepair.DebugLog;

/**
 * The text-macro manager - Cloudes' rebuilt 5zig text-macro system.
 *
 * Lifecycle: {@link #init(File)} loads config/armorrepair/macros.json
 * once at mod init; {@link #tick(Minecraft, EntityPlayerSP)} runs every
 * client tick from {@link MacroHandler} and drives the chord state
 * machine; every change from the GUIs or the command goes straight back
 * to disk through {@link MacroStore}.
 *
 * Trigger gates (5zig's, kept exact): the player must exist and NO
 * screen may be open - a chord pressed into a chat field or an inventory
 * never fires. One Cloudes addition: while a repair flow runs, text
 * macros do not fire either - a user macro's chat send mid-flow would be
 * exactly the "foreign send" that the flow's verification rightly aborts
 * on (and FlowInputLock already means the keys are not the player's).
 *
 * Execution: autoSend=true sends the message through the EXACT chat-Enter
 * mirror the repair macro uses (chat history + ClientCommandHandler +
 * C01PacketChatMessage - the same three steps, in the same order), so a
 * server sees nothing but a typed line. autoSend=false opens the chat
 * screen with the message placed in the field, un-sent, ready to edit -
 * vanilla's own GuiChat prefill constructor.
 *
 * Placeholders: the 5zig text placeholders that map onto vanilla client
 * data (${username}, ${uuid}, ${uuid-stripped}, ${time-min},
 * ${time-sec}, ${server-ip}, ${server-port}). The 5zig server-plugin
 * placeholders (${server-lobby}, ${server-gamemode}) are deliberately
 * not ported - they need 5zig's own server integration.
 */
public final class MacroManager {

    /** The live macro list (shared with the GUIs and the command). */
    public static final List<TextMacro> macros =
            new ArrayList<TextMacro>();

    private static File storeFile;

    private MacroManager() {
    }

    /** Load the store (once, from the mod's init phase). */
    public static void init(File configDir) {
        storeFile = new File(configDir, "macros.json");
        macros.clear();
        macros.addAll(MacroStore.load(storeFile));
        DebugLog.log("macro", "text macros loaded: " + macros.size()
                + " from " + storeFile.getName());
    }

    /** Persist the live list (called after every change). */
    public static boolean save() {
        return MacroStore.save(storeFile, macros);
    }

    /**
     * One client tick: run the chord state machine and fire whatever
     * latched. Called from {@link MacroHandler} on the client thread.
     */
    public static void tick(Minecraft mc, EntityPlayerSP player) {
        if (storeFile == null || macros.isEmpty()) {
            return;
        }
        if (mc.currentScreen != null || player == null) {
            return; // in game only - the 5zig gate
        }
        if (isFlowBusy()) {
            return; // never fire under a repair flow (see class comment)
        }
        List<TextMacro> fired = MacroEngine.tick(macros, new MacroEngine.KeyState() {
            public boolean isDown(int key) {
                return Keyboard.isKeyDown(key);
            }
        });
        for (int i = 0; i < fired.size(); i++) {
            fire(mc, player, fired.get(i));
        }
    }

    /** True while a repair flow (or its input lock) owns the input. */
    private static boolean isFlowBusy() {
        net.zaminmc.armorrepair.ArmorRepairHandler handler =
                ArmorRepair.activeHandler();
        return handler != null && handler.getBrain() != null
                && handler.getBrain().isBusy();
    }

    /** Execute one fired macro (the send or the prefill). */
    private static void fire(Minecraft mc, EntityPlayerSP player,
                             TextMacro macro) {
        String text = replacePlaceholders(macro.getMessage());
        if (text.isEmpty()) {
            return;
        }
        if (macro.isAutoSend()) {
            // the exact mirror of GuiScreen.sendChatMessage(msg, true) -
            // the same three steps a chat Enter runs, in the same order
            mc.ingameGUI.getChatGUI().addToSentMessages(text);
            if (ClientCommandHandler.instance.executeCommand(player, text) == 0) {
                player.sendChatMessage(text);
            }
            DebugLog.log("macro", "fired " + MacroKeys.display(macro.getKeys(),
                    KEY_NAMES) + " -> sent: " + text);
        } else {
            // prefill, never send - the vanilla chat constructor does it
            mc.displayGuiScreen(new GuiChat(text));
            DebugLog.log("macro", "fired " + MacroKeys.display(macro.getKeys(),
                    KEY_NAMES) + " -> chat prefilled: " + text);
        }
    }

    /**
     * The 5zig text placeholders over vanilla client data. Unknown
     * placeholders are left untouched (they are just text).
     */
    static String replacePlaceholders(String text) {
        if (text.contains("${username}")) {
            EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
            if (player != null) {
                text = text.replace("${username}",
                        player.getGameProfile().getName());
            }
        }
        if (text.contains("${uuid}")) {
            EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
            if (player != null) {
                text = text.replace("${uuid}",
                        player.getGameProfile().getId().toString());
            }
        }
        if (text.contains("${uuid-stripped}")) {
            EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
            if (player != null) {
                text = text.replace("${uuid-stripped}",
                        player.getGameProfile().getId().toString()
                                .replace("-", ""));
            }
        }
        if (text.contains("${time-min}")) {
            text = text.replace("${time-min}", now("HH:mm"));
        }
        if (text.contains("${time-sec}")) {
            text = text.replace("${time-sec}", now("HH:mm:ss"));
        }
        if (text.contains("${server-ip}") || text.contains("${server-port}")) {
            ServerData server = Minecraft.getMinecraft().getCurrentServerData();
            String[] hostPort = MacroPlaceholders.splitHostPort(
                    server == null ? null : server.serverIP, "25565");
            text = text.replace("${server-ip}", hostPort[0]);
            text = text.replace("${server-port}", hostPort[1]);
        }
        return text;
    }

    private static String now(String format) {
        return new java.text.SimpleDateFormat(format, java.util.Locale.ROOT)
                .format(new java.util.Date());
    }

    /** The LWJGL key-name lookup shared by the debug lines and the GUIs. */
    public static final MacroKeys.KeyNames KEY_NAMES = new MacroKeys.KeyNames() {
        public String nameOf(int key) {
            return Keyboard.getKeyName(key);
        }
    };
}
