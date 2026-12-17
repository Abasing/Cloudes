package net.zaminmc.armorrepair.macro;

import java.util.ArrayList;
import java.util.List;

/**
 * The 5zig text-macro trigger state machine, rebuilt for Cloudes and
 * kept free of Minecraft imports so the headless rig can drive it.
 *
 * Every tick each macro checks whether ALL of its chord keys are
 * currently held down. The moment they are - and the macro has not
 * already fired while they were held - the macro fires exactly once and
 * latches ({@code pressed}). The latch re-arms the moment any chord key
 * is released, so a held chord never floods the chat and a re-pressed
 * chord fires again, which is 5zig's behavior exactly.
 *
 * The caller (MacroManager) supplies the key state: the real
 * {@code Keyboard.isKeyDown} in game, a simulated bitmap in the tests.
 */
public final class MacroEngine {

    /** The current key state - one boolean lookup per key. */
    public interface KeyState {
        boolean isDown(int key);
    }

    private MacroEngine() {
    }

    /**
     * One tick over the macros. Every fired macro has its latch set; the
     * returned list contains only the macros that fired THIS tick.
     */
    public static List<TextMacro> tick(List<TextMacro> macros, KeyState state) {
        List<TextMacro> fired = new ArrayList<TextMacro>();
        for (TextMacro macro : macros) {
            if (macro.getKeys().isEmpty()) {
                continue; // an unfinished entry never fires
            }
            boolean allDown = true;
            for (Integer key : macro.getKeys()) {
                if (!state.isDown(key)) {
                    allDown = false;
                    break;
                }
            }
            if (allDown) {
                if (!macro.pressed) {
                    macro.pressed = true; // latch: once per hold
                    fired.add(macro);
                }
            } else {
                macro.pressed = false; // re-arm on any release
            }
        }
        return fired;
    }
}
