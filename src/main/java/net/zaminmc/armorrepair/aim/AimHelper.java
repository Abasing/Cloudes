package net.zaminmc.armorrepair.aim;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent.KeyInputEvent;

import org.lwjgl.input.Keyboard;

import net.zaminmc.armorrepair.ArmorRepairConfig;

/**
 * The AimHelper - the standalone aim-assist feature that ships inside
 * ArmorRepair (v4.4.0, one jar instead of two mods). The aim behaviour is
 * the original one: toggle key G, GUI key H, and while the assist is
 * enabled the closest living target inside the FOV and distance (players
 * and/or hostile mobs) is aimed at with the configured strength - while the
 * attack key is held, or always with requireClick off. Only in-game
 * (v4.4.1): while any screen is open - inventory, a chest, chat - the
 * assist does nothing, like every other keybind. Only in clear sight
 * (v4.6.1): a target with no clear line of sight is never tracked - a
 * wall, a floor, any block in between hides it, and the closest target
 * you can actually see is aimed at instead. Only real players and
 * hostile mobs (v4.6.2): villagers, animals and the player-shaped server
 * NPCs (lobby dummies, shopkeepers) are never targeted - the players and
 * mobs toggles include their type, both off targets nothing, and
 * players-only is the default. One lock at a time (v4.7.0): the current
 * target is kept while it stays valid and only switches for a meaningful
 * reason - see {@link TargetEngine}.
 *
 * v4.7.0 THE PAUSE KEY (default V, rebindable): hold it and the assist
 * lets go of the camera for as long as it is held - nothing is toggled,
 * nothing is persisted, releasing the key is the whole restore. That is
 * the answer to the crowded-spawn problem: hold V, walk through the
 * crowd, release - instead of disabling the whole feature and forgetting
 * to re-enable it when the fight starts. A small HUD indicator shows the
 * paused state while the key is held.
 *
 * v4.7.0 THE IGNORE KEY (default B, rebindable): press it while pointing
 * at a player and that player is toggled on the ignore list - no command
 * typing mid-fight. The chat answers with what happened; the list itself
 * is unchanged (/aimhelper add|remove|list, persisted).
 *
 * The two additions on top of the original feature:
 *   - the player IGNORE LIST: /aimhelper add|remove <player-name> - players
 *     on the list are never targeted (AimAssistHandler filters them out)
 *   - PERSISTENCE: every setting, the enabled state and the ignore list
 *     live in config/armorrepair.cfg (category "aimhelper") and survive
 *     restarts; the GUI's Apply button saves too
 */
public final class AimHelper {

    public static KeyBinding toggleKey;
    public static KeyBinding guiKey;
    /** v4.7.0: hold to let go of the camera (nothing is toggled). */
    public static KeyBinding pauseKey;
    /** v4.7.0: toggle the crosshair player on the ignore list. */
    public static KeyBinding ignoreKey;
    public static boolean aimAssistEnabled = false;
    public static AimAssistConfig config = new AimAssistConfig();

    private AimHelper() {
    }

    /**
     * Registers the keybinds (G toggle, H GUI, V hold-to-pause, B ignore
     * crosshair player), the event handlers and the /aimhelper command.
     * Called once from the mod's init phase.
     */
    public static void register() {
        toggleKey = new KeyBinding("Toggle Aim Assist", Keyboard.KEY_G, "Cloudes AimAssist");
        guiKey = new KeyBinding("Open Aim Assist GUI", Keyboard.KEY_H, "Cloudes AimAssist");
        pauseKey = new KeyBinding("Hold to pause the aim assist", Keyboard.KEY_V,
                "Cloudes AimAssist");
        ignoreKey = new KeyBinding("Toggle ignore for the player in your crosshair",
                Keyboard.KEY_B, "Cloudes AimAssist");
        ClientRegistry.registerKeyBinding(toggleKey);
        ClientRegistry.registerKeyBinding(guiKey);
        ClientRegistry.registerKeyBinding(pauseKey);
        ClientRegistry.registerKeyBinding(ignoreKey);
        aimAssistEnabled = ArmorRepairConfig.aimAssistEnabled;
        MinecraftForge.EVENT_BUS.register(new AimAssistHandler());
        MinecraftForge.EVENT_BUS.register(new AimHelper());
        net.minecraftforge.client.ClientCommandHandler.instance
                .registerCommand(new AimHelperCommand());
    }

    /**
     * v4.7.0: true while the pause key is physically held - the assist
     * lets go of the camera and drops its lock; releasing the key restores
     * everything. In-game only, like the assist itself.
     */
    public static boolean isSuppressed() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null || mc.currentScreen != null) {
            return false;
        }
        return pauseKey.isKeyDown();
    }

    @SubscribeEvent
    public void onKeyInput(KeyInputEvent event) {
        if (toggleKey.isPressed()) {
            aimAssistEnabled = !aimAssistEnabled;
            ArmorRepairConfig.setAimAssistEnabled(aimAssistEnabled);
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.thePlayer != null) {
                mc.thePlayer.addChatMessage(new ChatComponentText(aimAssistEnabled
                        ? EnumChatFormatting.GREEN + "[Cloudes] Aim Assist ENABLED"
                        : EnumChatFormatting.RED + "[Cloudes] Aim Assist DISABLED"));
            }
        }

        if (guiKey.isPressed()) {
            Minecraft.getMinecraft().displayGuiScreen(new AimAssistGui());
        }
    }
}
