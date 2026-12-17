package net.zaminmc.armorrepair.macro;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSlot;
import net.minecraft.util.EnumChatFormatting;

/**
 * The text-macro list GUI - the 5zig macro list, adapted to vanilla
 * 1.8.9 screens: one row per macro in the 5zig shape ("message :
 * keys"), a single click selects, a double click (or the Edit button)
 * opens the editor, Add creates an empty entry, Delete removes the
 * selected one. Every change is saved to macros.json immediately.
 */
public class GuiMacroList extends GuiScreen {

    private final GuiScreen lastScreen;
    private MacroSlot slot;
    private int selected = -1;

    public GuiMacroList(GuiScreen lastScreen) {
        this.lastScreen = lastScreen;
    }

    public void initGui() {
        this.slot = new MacroSlot();
        this.buttonList.add(new GuiButton(1, this.width / 2 - 190,
                this.height - 38, 90, 20, "Add"));
        this.buttonList.add(new GuiButton(2, this.width / 2 - 95,
                this.height - 38, 90, 20, "Edit"));
        this.buttonList.add(new GuiButton(3, this.width / 2,
                this.height - 38, 90, 20, "Delete"));
        this.buttonList.add(new GuiButton(200, this.width / 2 + 95,
                this.height - 38, 95, 20, "Done"));
    }

    protected void actionPerformed(GuiButton button) throws IOException {
        switch (button.id) {
            case 1:
                // a fresh empty entry - the editor fills it, and Done/
                // Cancel drop it again when it stayed empty
                TextMacro fresh = new TextMacro(new ArrayList<Integer>(), "", true);
                MacroManager.macros.add(fresh);
                openEditor(fresh);
                break;
            case 2:
                TextMacro edit = selectedMacro();
                if (edit != null) {
                    openEditor(edit);
                }
                break;
            case 3:
                TextMacro victim = selectedMacro();
                if (victim != null) {
                    MacroManager.macros.remove(victim);
                    this.selected = -1;
                    MacroManager.save();
                }
                break;
            case 200:
                MacroManager.save();
                this.mc.displayGuiScreen(this.lastScreen);
                break;
        }
    }

    private void openEditor(TextMacro macro) {
        this.mc.displayGuiScreen(new GuiMacroEdit(this, macro));
    }

    private TextMacro selectedMacro() {
        if (this.selected >= 0 && this.selected < MacroManager.macros.size()) {
            return MacroManager.macros.get(this.selected);
        }
        return null;
    }

    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        this.slot.handleMouseInput();
    }

    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        this.slot.drawScreen(mouseX, mouseY, partialTicks);
        this.drawCenteredString(this.fontRendererObj,
                EnumChatFormatting.GOLD + "Cloudes" + EnumChatFormatting.WHITE
                        + " - Text Macros", this.width / 2, 16, 0xFFFFFF);
        // the two things a new user needs to know, in the 5zig list's spirit
        this.drawCenteredString(this.fontRendererObj,
                EnumChatFormatting.GRAY
                        + "A macro fires when ALL of its keys are held at the same time.",
                this.width / 2, 30, 0xFFFFFF);
        this.drawCenteredString(this.fontRendererObj,
                EnumChatFormatting.GRAY + "Click a macro to select it, double-click to edit.",
                this.width / 2, 40, 0xFFFFFF);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    public boolean doesGuiPauseGame() {
        return false;
    }

    /** The 5zig row shape: "message : keys". */
    private class MacroSlot extends GuiSlot {

        MacroSlot() {
            super(GuiMacroList.this.mc, GuiMacroList.this.width,
                    GuiMacroList.this.height, 52,
                    GuiMacroList.this.height - 48, 18);
        }

        protected int getSize() {
            return MacroManager.macros.size();
        }

        protected void elementClicked(int index, boolean doubleClick,
                                      int mouseX, int mouseY) {
            GuiMacroList.this.selected = index;
            if (doubleClick) {
                openEditor(MacroManager.macros.get(index));
            }
        }

        protected boolean isSelected(int index) {
            return index == GuiMacroList.this.selected;
        }

        protected void drawBackground() {
        }

        protected void drawSlot(int index, int x, int y, int rowHeight,
                                int mouseX, int mouseY) {
            TextMacro macro = MacroManager.macros.get(index);
            String msg = macro.getMessage();
            if (msg.length() > 20) {
                msg = msg.substring(0, 20) + "...";
            }
            String keys = MacroKeys.display(macro.getKeys(),
                    MacroManager.KEY_NAMES);
            String line = msg + " : " + keys;
            if (this.mc.fontRendererObj.getStringWidth(line) > 200) {
                // trim from the message side until the row fits
                while (msg.length() > 3 && this.mc.fontRendererObj
                        .getStringWidth(msg + " : " + keys) > 200) {
                    msg = msg.substring(0, msg.length() - 1);
                }
                line = msg + "..." + " : " + keys;
            }
            this.mc.fontRendererObj.drawStringWithShadow(line, x + 4, y + 4,
                    0xFFFFFF);
        }
    }
}
