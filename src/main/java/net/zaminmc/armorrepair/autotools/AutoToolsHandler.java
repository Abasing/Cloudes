package net.zaminmc.armorrepair.autotools;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemAxe;
import net.minecraft.item.ItemPickaxe;
import net.minecraft.item.ItemShears;
import net.minecraft.item.ItemSpade;
import net.minecraft.item.ItemSword;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import net.zaminmc.armorrepair.ArmorRepair;
import net.zaminmc.armorrepair.CloudesConfig;
import net.zaminmc.armorrepair.ArmorRepairHandler;
import net.zaminmc.armorrepair.DebugLog;
import net.zaminmc.armorrepair.helper.HelperBridge;
import net.zaminmc.armorrepair.helper.HelperBridge.HelperException;

/**
 * 5.1.0: AUTOTOOLS - pick the right tool for what the player is doing
 * and ask the helper exe to select it. The mod is the information
 * provider ONLY: it classifies the current activity and the aimed block,
 * decides the desired hotbar slot through the pure {@link ToolSelector}
 * engine, and sends ONE {@code HOTBAR <1-9>} line to the helper - which
 * presses the REAL digit key. The mod never selects a slot itself, never
 * touches the inventory, never sends a packet for it: hotbar selection
 * is the external executable's operation, like every cursor move and
 * key press.
 *
 * The tool table lives in {@link ToolSelector} (headless-tested); this
 * handler is the game-state glue:
 *
 *   activity detection - the attack key down on an entity that is a
 *   player is ATTACK_PLAYER (it beats breaking: hitting a player through
 *   a plant is a fight); the attack key down on a block is BREAKING with
 *   the block's simplified kind and harvest tier.
 *
 *   request discipline - the pure selector already answers -1 when the
 *   best tool is in hand or nothing suitable exists; on top of that a
 *   same-slot re-request is throttled, so a dead or refusing helper
 *   never gets hammered and the protocol lock stays free for the repair
 *   flows.
 *
 *   safety gates - no screen open, no repair flow running, no BowHelper
 *   burst automating the mouse, helper alive. Everything AutoTools does
 *   is skipped politely when any of these is true.
 */
public final class AutoToolsHandler {

    /** Re-request throttle for the SAME desired slot (a failing helper
     *  or an ignored request must not be retried every tick). */
    private static final long SAME_REQUEST_THROTTLE_MS = 500;

    private static int lastRequestedSlot = -1;
    private static long lastRequestMs;
    /** Set once when the running helper predates HOTBAR. */
    private static boolean warnedOldHelper;

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        tick(Minecraft.getMinecraft());
    }

    private static void tick(Minecraft mc) {
        if (!CloudesConfig.modEnabled && CloudesConfig.autotoolsEnabled) {
            return;
        }
        EntityPlayerSP player = mc.thePlayer;
        if (player == null || mc.currentScreen != null) {
            return;
        }
        // the flows own the hotbar while they run - never fight them
        if (isFlowBusy() || net.zaminmc.armorrepair.bow.BowHandler
                .engine().isBusy()) {
            return;
        }
        if (!HelperBridge.isWindows() || !HelperBridge.isAlive()) {
            return;
        }

        Activity activity = Activity.NONE;
        BlockKind kind = BlockKind.NONE;
        int tier = 0;
        Over over = aim(mc);
        if (mc.gameSettings.keyBindAttack.isKeyDown() && over != null) {
            if (over.entity instanceof EntityPlayer) {
                activity = Activity.ATTACK_PLAYER;
            } else if (over.block != null) {
                activity = Activity.BREAKING;
                kind = over.block.kind;
                tier = over.block.tier;
            }
        }
        if (activity == Activity.NONE) {
            return;
        }

        int desired = ToolSelector.select(activity, kind, tier,
                hotbarView(player), player.inventory.currentItem,
                CloudesConfig.autotoolsEmptyHand);
        if (desired < 0 || desired == player.inventory.currentItem) {
            return; // keep the held tool / already in hand
        }
        long now = System.currentTimeMillis();
        if (desired == lastRequestedSlot
                && now - lastRequestMs < SAME_REQUEST_THROTTLE_MS) {
            return; // a request for exactly this slot just went out
        }
        lastRequestedSlot = desired;
        lastRequestMs = now;
        try {
            HelperBridge.selectHotbarSlot(desired + 1);
            DebugLog.log("autotools", "activity " + activity
                    + (activity == Activity.BREAKING ? " (" + kind
                        + " tier " + tier + ")" : "")
                    + " -> HOTBAR " + (desired + 1) + " (slot "
                    + (desired + 1) + ", was " + (player.inventory.currentItem + 1) + ")");
        } catch (HelperException e) {
            // a refusing (alt-tabbed) or dead helper: skip the tick -
            // the bridge restarts the process and the next activity
            // re-requests when it is back
            DebugLog.log("autotools", "HOTBAR " + (desired + 1)
                    + " refused: " + e.getMessage());
        } catch (Throwable t) {
            DebugLog.log("autotools", "HOTBAR " + (desired + 1)
                    + " failed: " + t);
        }
    }

    /** The aimed entity or block, classified (null when aiming at nothing). */
    private static Over aim(Minecraft mc) {
        MovingObjectPosition mop = mc.objectMouseOver;
        if (mop == null) {
            return null;
        }
        if (mop.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY
                && mop.entityHit != null) {
            return new Over(mop.entityHit, null);
        }
        if (mop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            BlockPos pos = mop.getBlockPos();
            if (pos != null && mc.theWorld != null) {
                return new Over(null, classify(
                        mc.theWorld.getBlockState(pos)));
            }
        }
        return null;
    }

    /**
     * The block's simplified kind + harvest tier from vanilla materials
     * and the Forge harvest-tool patch. The pure selector only ever sees
     * these six kinds.
     */
    static BlockSpec classify(IBlockState state) {
        Block block = state.getBlock();
        Material material = block.getMaterial();
        if (material == Material.cloth || material == Material.carpet) {
            return new BlockSpec(BlockKind.WOOL, 0);
        }
        if (material == Material.plants || material == Material.vine
                || material == Material.leaves) {
            return new BlockSpec(BlockKind.PLANT, 0);
        }
        if (material == Material.wood) {
            return new BlockSpec(BlockKind.WOOD, 0);
        }
        if (material == Material.ground || material == Material.sand
                || material == Material.grass || material == Material.snow
                || material == Material.clay) {
            return new BlockSpec(BlockKind.SHOVELABLE, 0);
        }
        if (material == Material.rock || material == Material.iron
                || material == Material.anvil) {
            return new BlockSpec(BlockKind.MINEABLE,
                    block.getHarvestLevel(state));
        }
        // anything else: the Forge harvest-tool patch answers when the
        // material alone was not conclusive
        String tool = block.getHarvestTool(state);
        if ("pickaxe".equals(tool)) {
            return new BlockSpec(BlockKind.MINEABLE,
                    block.getHarvestLevel(state));
        }
        if ("shovel".equals(tool)) {
            return new BlockSpec(BlockKind.SHOVELABLE, 0);
        }
        if ("axe".equals(tool)) {
            return new BlockSpec(BlockKind.WOOD, 0);
        }
        return new BlockSpec(BlockKind.NONE, 0);
    }

    /** The hotbar as the pure selector's 9-row view. */
    private static int[][] hotbarView(EntityPlayerSP player) {
        int[][] view = new int[9][];
        for (int i = 0; i < 9; i++) {
            view[i] = spec(player.inventory.mainInventory[i]);
        }
        return view;
    }

    /** One stack's tool classification ({@code null} = empty slot). */
    private static int[] spec(ItemStack stack) {
        if (stack == null || stack.getItem() == null) {
            return null;
        }
        Item item = stack.getItem();
        if (item instanceof ItemSword) {
            return new int[]{ToolSpec.SWORD, tier(item)};
        }
        if (item instanceof ItemPickaxe) {
            return new int[]{ToolSpec.PICKAXE, tier(item)};
        }
        if (item instanceof ItemAxe) {
            return new int[]{ToolSpec.AXE, tier(item)};
        }
        if (item instanceof ItemSpade) {
            return new int[]{ToolSpec.SHOVEL, tier(item)};
        }
        if (item instanceof ItemShears) {
            return new int[]{ToolSpec.SHEARS, 0};
        }
        return new int[]{ToolSpec.NONE, 0};
    }

    /** The tool's harvest tier (wood/gold 0, stone 1, iron 2, diamond 3). */
    private static int tier(Item item) {
        if (item instanceof net.minecraft.item.ItemTool) {
            try {
                return ((net.minecraft.item.ItemTool) item).getToolMaterial()
                        .getHarvestLevel();
            } catch (Throwable ignored) {
                return 0;
            }
        }
        return 0;
    }

    private static boolean isFlowBusy() {
        ArmorRepairHandler handler = ArmorRepair.activeHandler();
        return handler != null && handler.getBrain() != null
                && handler.getBrain().isBusy();
    }

    /** One aim result: either an entity or a classified block. */
    private static final class Over {
        final net.minecraft.entity.Entity entity;
        final BlockSpec block;

        Over(net.minecraft.entity.Entity entity, BlockSpec block) {
            this.entity = entity;
            this.block = block;
        }
    }

    /** The classified block: kind + harvest tier. */
    static final class BlockSpec {
        final BlockKind kind;
        final int tier;

        BlockSpec(BlockKind kind, int tier) {
            this.kind = kind;
            this.tier = tier;
        }
    }
}
