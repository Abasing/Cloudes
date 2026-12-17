package net.zaminmc.armorrepair.autotools;

/**
 * Tool classification constants for the hotbar view. A hotbar slot is a
 * two-int row: index 0 = one of these kinds (or {@link #NONE} for items
 * that are no tool at all), index 1 = the tool's harvest tier
 * (0 wood/gold, 1 stone, 2 iron, 3 diamond). A {@code null} row is an
 * empty slot.
 */
public final class ToolSpec {
    public static final int SWORD = 0;
    public static final int PICKAXE = 1;
    public static final int AXE = 2;
    public static final int SHEARS = 3;
    public static final int SHOVEL = 4;
    /** Items that are no tool (a bow, a block, food...). */
    public static final int NONE = 5;

    private ToolSpec() {
    }
}
