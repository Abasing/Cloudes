package net.zaminmc.armorrepair.macro;

import java.util.List;

/**
 * Pure chord helpers shared by the edit GUI's key capture and the
 * headless tests: how a captured key joins a macro's chord, and how a
 * chord is displayed.
 *
 * Minecraft-free by design - the GUI passes LWJGL keycodes in, the test
 * rig passes its own.
 */
public final class MacroKeys {

    /** 5zig's chord limit: five keys held at once is the practical
     *  maximum a human can press and the capture stops there. */
    public static final int MAX_KEYS = 5;

    private MacroKeys() {
    }

    /**
     * Add one captured key to a chord. A key already in the chord is
     * ignored (holding it longer must not duplicate it), the chord stays
     * sorted for display.
     *
     * @return true when the chord is now full and the capture should stop
     */
    public static boolean addKey(List<Integer> keys, int key) {
        if (!keys.contains((Integer) key)) {
            keys.add(key);
            sort(keys);
        }
        return keys.size() >= MAX_KEYS;
    }

    /** Sort + dedupe a chord in place (also repairs hand-edited files). */
    public static void sort(List<Integer> keys) {
        java.util.Collections.sort(keys);
        Integer last = null;
        for (int i = keys.size() - 1; i >= 0; i--) {
            Integer cur = keys.get(i);
            if (cur.equals(last)) {
                keys.remove(i);
            }
            last = cur;
        }
    }

    /**
     * "LMB + R" style display of a chord, via the injected key-name
     * lookup (LWJGL Keyboard.getKeyName in the game, a fixed map in the
     * tests).
     */
    public static String display(List<Integer> keys, KeyNames names) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) {
                sb.append(" + ");
            }
            sb.append(names.nameOf(keys.get(i)));
        }
        return sb.toString();
    }

    /** The key-name lookup the display and the GUI capture share. */
    public interface KeyNames {
        String nameOf(int key);
    }
}
