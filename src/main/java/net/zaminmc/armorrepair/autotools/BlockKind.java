package net.zaminmc.armorrepair.autotools;

/**
 * The simplified block classification the mod-side glue derives from the
 * aimed block state before the pure selector runs. The mapping lives in
 * {@code AutoToolsHandler.classify} (materials + the Forge harvest-tool
 * names); the selector only ever sees these kinds.
 */
public enum BlockKind {
    /** Wool and other cloth blocks - shears. */
    WOOL,
    /** Wood the axe speeds up (logs, planks and friends). */
    WOOD,
    /** Stone-like blocks harvested with a pickaxe (tier matters). */
    MINEABLE,
    /** Dirt, sand, gravel and friends - the shovel. */
    SHOVELABLE,
    /** Grass, flowers, leaves - no tool required (the durability
     *  edge case lives here). */
    PLANT,
    /** Everything the tool table has no opinion on. */
    NONE
}
