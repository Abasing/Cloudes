package net.zaminmc.armorrepair.macro;

import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * The text-macro tick hook - one client-tick subscriber that keeps the
 * macro module a self-contained unit on the event bus, exactly like the
 * input QoL guards.
 */
public final class MacroHandler {

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return; // one run per tick, like the rest of the mod
        }
        Minecraft mc = Minecraft.getMinecraft();
        MacroManager.tick(mc, mc.thePlayer);
    }
}
