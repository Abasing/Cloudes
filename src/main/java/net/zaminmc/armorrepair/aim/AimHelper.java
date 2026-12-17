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

import net.zaminmc.armorrepair.CloudesConfig;

/**
 * The AimHelper - the aim-assist feature of Cloudes (v4.4.0). The aim
 * behaviour is the original one: toggle key G, and while the assist is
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
 * is unchanged (/cloude aim add|remove, saved in the profile).
 *
 * v5.2.0: the settings live in the OneConfig configuration (the aim
 * section of the active profile); H opens the mod's settings screen (F9
 * by default), and every setting is persisted in the profile.
 */
public final class AimHelper {

    public static KeyBinding toggleKey;
    /** v5.2.0: opens the mod's settings screen (F9 by default too). */
    public static KeyBinding guiKey;
    /** v4.7.0: hold to let go of the camera (nothing is toggled). */
    public static KeyBinding pauseKey;
    /** v4.7.0: toggle the crosshair player on the ignore list. */
    public static KeyBinding ignoreKey;

    private AimHelper() {
    }

    /**
     * Registers the keybinds (G toggle, H settings, V hold-to-pause, B
     * ignore crosshair player) and the event handlers. Called once from
     * the mod's init phase.
     */
    public static void register() {
        toggleKey = new KeyBinding("Toggle Aim Assist", Keyboard.KEY_G, "Cloudes AimAssist");
        guiKey = new KeyBinding("Open the Cloudes settings", Keyboard.KEY_H, "Cloudes AimAssist");
        pauseKey = new KeyBinding("Hold to pause the aim assist", Keyboard.KEY_V,
                "Cloudes AimAssist");
        ignoreKey = new KeyBinding("Toggle ignore for the player in your crosshair",
                Keyboard.KEY_B, "Cloudes AimAssist");
        ClientRegistry.registerKeyBinding(toggleKey);
        ClientRegistry.registerKeyBinding(guiKey);
        ClientRegistry.registerKeyBinding(pauseKey);
        ClientRegistry.registerKeyBinding(ignoreKey);
        MinecraftForge.EVENT_BUS.register(new AimAssistHandler());
        MinecraftForge.EVENT_BUS.register(new AimHelper());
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
        if (!CloudesConfig.modEnabled) {
            return;
        }
        if (toggleKey.isPressed()) {
            CloudesConfig.setAimAssistEnabled(!CloudesConfig.aimAssistEnabled);
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.thePlayer != null) {
                mc.thePlayer.addChatMessage(new ChatComponentText(CloudesConfig.aimAssistEnabled
                        ? EnumChatFormatting.GREEN + "[Cloudes] Aim Assist ENABLED"
                        : EnumChatFormatting.RED + "[Cloudes] Aim Assist DISABLED"));
            }
        }

        if (guiKey.isPressed()) {
            CloudesConfig cfg = CloudesConfig.get();
            if (cfg != null) {
                cfg.openGui();
            }
        }
    }
}
