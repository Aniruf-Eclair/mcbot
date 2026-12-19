package mcbot.aniruf.ui;

import static mcbot.aniruf.ui.AnirufBackpackPanel.*;
import static mcbot.aniruf.ui.AnirufMenuPanel.*;

/** Both panels share one logical coordinate system, scaled around the menu's top left. */
public final class AnirufMenuLayout {
    public final boolean expanded;
    public final int width;
    public final int left;
    public final int top;
    public final float scale;

    public AnirufMenuLayout(int screenWidth, int screenHeight, boolean expanded) {
        this.expanded = expanded;
        width = expanded ? PLAYER_PANEL_X + WIDTH : WIDTH;
        scale = Math.min(1f, Math.min(Math.max(1, screenWidth - 8) / (float) width,
                Math.max(1, screenHeight - 8) / (float) HEIGHT));
        left = (screenWidth - Math.round(width * scale)) / 2;
        top = (screenHeight - Math.round(HEIGHT * scale)) / 2;
    }

    public double menuX(double screenX) {
        return left + (screenX - left) / scale;
    }

    public double menuY(double screenY) {
        return top + (screenY - top) / scale;
    }

    public int screenX(int menuX) {
        return left + Math.round((menuX - left) * scale);
    }

    public int screenY(int menuY) {
        return top + Math.round((menuY - top) * scale);
    }

    public boolean overActions(double x, double y) {
        return x >= left + SETTINGS_LEFT && x < left + SETTINGS_LEFT + SETTINGS_SIZE
                && y >= top + SETTINGS_TOP && y < top + TOGGLE_TOP + SETTINGS_SIZE;
    }

    /** The same one-pixel hit margin as a native inventory slot. */
    public boolean overMirror(double x, double y, boolean viewer) {
        if (viewer && !expanded) return false;
        double dx = x - left - (viewer ? PLAYER_PANEL_X : 0) - MAINHAND_LEFT;
        double dy = y - top - OFFHAND_TOP;
        return dx >= -1 && dx < 17 && dy >= -1 && dy < 17;
    }

    /** A second hit area for exactly one native hotbar slot in the same panel. */
    public boolean mirrorsSlot(int slotX, int slotY, int selected, double mouseX, double mouseY) {
        int index = mainHandSlot(selected);
        if (index < 0) return false;
        boolean viewer = slotX >= PLAYER_PANEL_X;
        var hand = BACKPACK.get(index);
        return slotY == hand.getY() && slotX == hand.getX() + (viewer ? PLAYER_PANEL_X : 0)
                && overMirror(mouseX, mouseY, viewer);
    }
}
