package mcbot.forge.ui;

import com.ldtteam.blockui.BOGuiGraphics;
import com.ldtteam.blockui.PaneParams;
import com.ldtteam.blockui.controls.TextFieldVanilla;
import net.minecraft.client.gui.screens.Screen;

/** BlockUI measures and draws the protected text field directly. Use the same mask for both. */
final class ForgePasswordInput extends TextFieldVanilla {
    ForgePasswordInput(PaneParams params) {
        super(params);
    }

    @Override
    public void drawSelf(BOGuiGraphics target, double mx, double my) {
        String value = text;
        try {
            text = "*".repeat(value.length());
            super.drawSelf(target, mx, my);
        } finally {
            text = value;
        }
    }

    @Override
    public boolean handleClick(double mx, double my) {
        String value = text;
        try {
            text = "*".repeat(value.length());
            return super.handleClick(mx, my);
        } finally {
            text = value;
        }
    }

    @Override
    public void setSelectionEnd(int pos) {
        String value = text;
        try {
            text = "*".repeat(value.length());
            super.setSelectionEnd(pos);
        } finally {
            text = value;
        }
    }

    @Override
    public boolean onKeyTyped(char ch, int key) {
        return Screen.isCopy(key) || Screen.isCut(key) || super.onKeyTyped(ch, key);
    }
}
