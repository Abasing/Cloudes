package net.zaminmc.armorrepair.macro;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One text macro - the 5zig text-macro data model, rebuilt for Cloudes:
 * a chord of 1 to 5 keyboard keys and the message it produces.
 *
 * The chord fires once when ALL of its keys are held down at the same
 * time (in game, no screen open) and re-arms when any key is released -
 * the {@code pressed} latch below. {@code autoSend} decides what the
 * message does: sent directly (the exact packet a chat Enter produces)
 * or placed into the chat field un-sent, ready to edit.
 *
 * This class must stay free of Minecraft imports: the headless test rig
 * loads, sanitizes and round-trips it without the game on the classpath.
 * The {@code pressed} latch is transient on purpose - a save must never
 * carry a half-held chord across sessions.
 */
public final class TextMacro {

    /** The chord: 1-5 distinct LWJGL keycodes, kept sorted for display. */
    private List<Integer> keys = new ArrayList<Integer>();

    /** The message (up to 256 characters - the chat field's own limit). */
    private String message = "";

    /** true = send the message like a chat Enter; false = prefill the
     *  chat field and let the player finish it. */
    private boolean autoSend = true;

    /** Runtime latch: true while the chord has fired and no key has been
     *  released yet. Never serialized. */
    public transient boolean pressed;

    public TextMacro() {
    }

    public TextMacro(List<Integer> keys, String message, boolean autoSend) {
        this.keys = new ArrayList<Integer>(keys);
        this.message = message == null ? "" : message;
        this.autoSend = autoSend;
    }

    public List<Integer> getKeys() {
        return keys;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message == null ? "" : message;
    }

    public boolean isAutoSend() {
        return autoSend;
    }

    public void setAutoSend(boolean autoSend) {
        this.autoSend = autoSend;
    }

    /** True when the macro has neither keys nor a message (an unfinished
     *  new entry - the GUIs remove these on Done and Cancel). */
    public boolean isEmpty() {
        return keys.isEmpty() || message.isEmpty();
    }

    /** Defensive copy for storage round-trips. */
    public TextMacro copy() {
        return new TextMacro(new ArrayList<Integer>(keys), message, autoSend);
    }

    /** Sort + dedupe the chord in place (the GUI capture calls this). */
    public void sortKeys() {
        Collections.sort(keys);
    }
}
