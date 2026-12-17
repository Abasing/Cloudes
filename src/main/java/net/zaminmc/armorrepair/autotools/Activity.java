package net.zaminmc.armorrepair.autotools;

/**
 * The activity AutoTools makes a tool decision for. ATTACK_PLAYER beats
 * BREAKING whenever both are true in the same tick - hitting a player
 * through grass is a fight, not a harvest.
 */
public enum Activity {
    /** The player is attacking (the attack key is down) on a player. */
    ATTACK_PLAYER,
    /** The player is breaking a block (attack key down, block aimed). */
    BREAKING,
    /** Nothing AutoTools reacts to right now. */
    NONE
}
