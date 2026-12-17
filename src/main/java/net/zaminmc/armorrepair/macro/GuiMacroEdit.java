package net.zaminmc.armorrepair.macro;

import java.io.IOException;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.util.EnumChatFormatting;

import org.lwjgl.input.Keyboard;

/**
 * The text-macro editor - the 5zig macro edit screen, adapted to vanilla
 * 1.8.9 screens: a message field (the chat's 256-character limit), a
 * "press keys" capture button that listens for a chord of up to five
 * keys, and the autoSend toggle (send now vs. prefill the chat field).
 *
 * The 5zig removal rules are kept exactly: Done saves the message and
 * drops the entry when it is still unfinished (no keys or no message),
 * and Cancel does the same - an unfinished new macro can never survive
 * an accidental close.
 */
public class GuiMacroEdit extends GuiScreen {

    private final GuiScreen lastScreen;
    private final TextMacro macro;
    private GuiTextField messageField;
    private GuiButton keysButton;
    private GuiButton autoSendButton;

    /** True while the capture button listens for the chord. */
    private boolean listening;
    /** Blink counter for the listening label. */
    private int tickCount;

    public GuiMacroEdit(GuiScreen lastScreen, TextMacro macro) {
        this.lastScreen = lastScreen;
        this.macro = macro;
    }

    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        this.messageField = new GuiTextField(0, this.fontRendererObj,
                this.width / 2 - 100, this.height / 6 + 20, 200, 20);
        this.messageField.setMaxStringLength(MacroStore.MAX_MESSAGE);
        this.messageField.setFocused(true);
        this.messageField.setText(this.macro.getMessage());

        this.keysButton = new GuiButton(1, this.width / 2 - 100,
                this.height / 6 + 70, 200, 20, "Press keys...");
        this.buttonList.add(this.keysButton);
        this.autoSendButton = new GuiButton(2, this.width / 2 - 100,
                this.height / 6 + 100, 200, 20,
                "Auto send: " + onOff(this.macro.isAutoSend()));
        this.buttonList.add(this.autoSendButton);
        this.buttonList.add(new GuiButton(200, this.width / 2 + 5,
                this.height / 6 + 168, 150, 20, "Done"));
        this.buttonList.add(new GuiButton(100, this.width / 2 - 155,
                this.height / 6 + 168, 150, 20, "Cancel"));

        if (!this.macro.getKeys().isEmpty()) {
            this.keysButton.displayString = MacroKeys.display(
                    this.macro.getKeys(), MacroManager.KEY_NAMES);
        }
    }

    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    protected void actionPerformed(GuiButton button) throws IOException {
        switch (button.id) {
            case 200: // Done
                this.macro.setMessage(this.messageField.getText().trim());
                stopListening(true);
                MacroManager.save(); // the store drops unfinished entries
                this.mc.displayGuiScreen(this.lastScreen);
                break;
            case 100: // Cancel - an unfinished entry does not survive
                stopListening(true);
                if (this.macro.isEmpty()) {
                    MacroManager.macros.remove(this.macro);
                }
                MacroManager.save();
                this.mc.displayGuiScreen(this.lastScreen);
                break;
            case 1: // the chord capture
                this.listening = !this.listening;
                this.tickCount = 0;
                if (this.listening) {
                    // a fresh capture replaces the old chord (5zig's rule)
                    this.macro.getKeys().clear();
                    this.keysButton.displayString = "Listening...";
                } else {
                    stopListening(false);
                }
                break;
            case 2:
                this.macro.setAutoSend(!this.macro.isAutoSend());
                this.autoSendButton.displayString =
                        "Auto send: " + onOff(this.macro.isAutoSend());
                break;
        }
    }

    /** Leave capture mode and show the chord (or the empty prompt). */
    private void stopListening(boolean save) {
        this.listening = false;
        if (this.macro.getKeys().isEmpty()) {
            this.keysButton.displayString = "Press keys...";
        } else {
            this.keysButton.displayString = MacroKeys.display(
                    this.macro.getKeys(), MacroManager.KEY_NAMES);
        }
        if (save) {
            MacroManager.save();
        }
    }

    public void handleKeyboardInput() throws IOException {
        int key = Keyboard.getEventKey();
        if (this.listening) {
            if (Keyboard.getEventKeyState() && key != Keyboard.KEY_NONE) {
                // the capture owns every key - including ESC, which must
                // not close the screen mid-capture (5zig's behavior)
                MacroKeys.addKey(this.macro.getKeys(), key);
                this.keysButton.displayString = "Listening...";
                if (this.macro.getKeys().size() >= MacroKeys.MAX_KEYS) {
                    stopListening(false);
                }
            }
            return; // never fall through to the textfield while listening
        }
        if (key == Keyboard.KEY_ESCAPE && Keyboard.getEventKeyState()) {
            // Cancel semantics on Esc (the unfinished-entry rule applies)
            for (Object b : this.buttonList) {
                if (((GuiButton) b).id == 100) {
                    this.actionPerformed((GuiButton) b);
                    break;
                }
            }
            return;
        }
        super.handleKeyboardInput();
        this.messageField.textboxKeyTyped(Keyboard.getEventCharacter(), key);
    }

    public void updateScreen() {
        this.messageField.updateCursorCounter();
        if (this.listening) {
            this.tickCount++;
            if (this.tickCount / 30 % 2 == 0) {
                this.keysButton.displayString = "Listening...";
            } else {
                this.keysButton.displayString = MacroKeys.display(
                        this.macro.getKeys(), MacroManager.KEY_NAMES);
            }
        }
    }

    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        this.drawCenteredString(this.fontRendererObj,
                EnumChatFormatting.GOLD + "Cloudes" + EnumChatFormatting.WHITE
                        + " - Edit Text Macro", this.width / 2, 16, 0xFFFFFF);
        this.drawString(this.fontRendererObj, "Message",
                this.width / 2 - 100, this.height / 6 + 8, 0xA0A0A0);
        this.drawString(this.fontRendererObj, "Keys",
                this.width / 2 - 100, this.height / 6 + 58, 0xA0A0A0);
        this.messageField.drawTextBox();
        if (this.listening) {
            this.drawCenteredString(this.fontRendererObj,
                    EnumChatFormatting.GRAY + MacroKeys.display(
                            this.macro.getKeys(), MacroManager.KEY_NAMES),
                    this.width / 2, this.height / 6 + 118, 0xFFFFFF);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    public boolean doesGuiPauseGame() {
        return false;
    }

    private static String onOff(boolean b) {
        return b ? "ON" : "OFF";
    }
}
