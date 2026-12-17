package net.zaminmc.armorrepair.autotools;

/**
 * The AutoTools decision engine - pure, Minecraft-free, headless-tested.
 *
 * Input: the current activity, the aimed block's simplified kind and its
 * harvest tier, the hotbar as a 9-row view ({@code row[0]} = the
 * {@link ToolSpec} kind, {@code row[1]} = the tier, {@code null} = an
 * empty slot), the selected slot and the durability option.
 *
 * Output: the hotbar slot (0-8) the external executable should select,
 * or -1 for "keep what is in hand" - which is the answer for every
 * "no suitable tool" case. A slot that is already selected is never
 * returned either, so a request can only ever be a CHANGE; the handler's
 * own bookkeeping stops the repeat requests on top of that.
 *
 * The tool table:
 *   attacking a player -> the best sword; no sword -> the best axe
 *                        (the requirement's fallback); neither -> keep
 *   stone-like blocks  -> the best pickaxe that can actually harvest
 *                        (tier >= required; obsidian never gets a stone
 *                        pickaxe)
 *   wool               -> the shears
 *   wood               -> the best axe
 *   dirt-like blocks   -> the best shovel
 *   plants             -> the shears when they exist; otherwise THE EDGE
 *                        CASE: never an empty hand just to save another
 *                        tool's durability - the held tool stays, unless
 *                        the durability option is ON (the player's
 *                        explicit choice), in which case an empty hotbar
 *                        slot may take over while a tool is held.
 */
public final class ToolSelector {

    private ToolSelector() {
    }

    /**
     * Decide the desired hotbar slot.
     *
     * @return the slot to request (0-8) or -1 to keep the held tool
     */
    public static int select(Activity activity, BlockKind kind,
                             int requiredTier, int[][] hotbar,
                             int currentSlot, boolean emptyHandForToolless) {
        switch (activity) {
            case ATTACK_PLAYER:
                int sword = bestSlot(hotbar, ToolSpec.SWORD, 0);
                if (sword >= 0) {
                    return different(sword, currentSlot);
                }
                return different(bestSlot(hotbar, ToolSpec.AXE, 0),
                        currentSlot);
            case BREAKING:
                switch (kind) {
                    case WOOL:
                        return different(
                                bestSlot(hotbar, ToolSpec.SHEARS, 0),
                                currentSlot);
                    case WOOD:
                        return different(
                                bestSlot(hotbar, ToolSpec.AXE, 0),
                                currentSlot);
                    case SHOVELABLE:
                        return different(
                                bestSlot(hotbar, ToolSpec.SHOVEL, 0),
                                currentSlot);
                    case MINEABLE:
                        return different(
                                bestSlot(hotbar, ToolSpec.PICKAXE, requiredTier),
                                currentSlot);
                    case PLANT:
                        int shears = bestSlot(hotbar, ToolSpec.SHEARS, 0);
                        if (shears >= 0) {
                            return different(shears, currentSlot);
                        }
                        if (!emptyHandForToolless) {
                            // the durability edge case: the held tool
                            // stays - an empty hand is never selected
                            // merely to save its durability
                            return -1;
                        }
                        return firstEmpty(hotbar, currentSlot);
                    default:
                        return -1;
                }
            default:
                return -1;
        }
    }

    /** -1 when the best tool already sits in the selected slot. */
    private static int different(int slot, int currentSlot) {
        return slot == currentSlot ? -1 : slot;
    }

    /**
     * The best-tier slot of one tool kind, or -1 when the hotbar has
     * none. Ties go to the first slot found, so the choice is stable.
     */
    private static int bestSlot(int[][] hotbar, int kind, int minTier) {
        int bestSlot = -1;
        int bestTier = -1;
        for (int i = 0; i < hotbar.length && i < 9; i++) {
            int[] spec = hotbar[i];
            if (spec == null || spec[0] != kind || spec[1] < minTier) {
                continue;
            }
            if (spec[1] > bestTier) {
                bestTier = spec[1];
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    /** The first empty hotbar slot (the empty-hand option's target). */
    private static int firstEmpty(int[][] hotbar, int currentSlot) {
        for (int i = 0; i < hotbar.length && i < 9; i++) {
            if (hotbar[i] == null) {
                return i == currentSlot ? -1 : i;
            }
        }
        return -1; // a completely full hotbar keeps the held tool
    }
}
