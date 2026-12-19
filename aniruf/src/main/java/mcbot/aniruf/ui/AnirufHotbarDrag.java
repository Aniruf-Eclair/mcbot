package mcbot.aniruf.ui;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

import static mcbot.aniruf.ui.AnirufBackpackPanel.*;

/** A drag moves only the selection frame, preserving the original grab point. */
public final class AnirufHotbarDrag {
    public static final int SIZE = 20;
    public static final int TOP = HOTBAR_TOP - 2;
    @InfoParam(ParamTag.IDENTITY)
    private final int source;
    private final int offsetX;
    private final int offsetY;

    private AnirufHotbarDrag(@InfoParam(ParamTag.IDENTITY) int selected, int x, int y) {
        source = selected;
        offsetX = x - left(selected);
        offsetY = y - TOP;
    }

    public static int left(int selected) {
        return GRID_LEFT + selected * PITCH - 2;
    }

    public static boolean onFrame(int selected, int x, int y) {
        if (selected < 0 || selected >= COLUMNS) return false;
        int dx = x - left(selected);
        int dy = y - TOP;
        return dx >= 0 && dx < SIZE && dy >= 0 && dy < SIZE
                && (dx < 2 || dy < 2 || dx >= SIZE - 2 || dy >= SIZE - 2);
    }

    public static AnirufHotbarDrag begin(int selected, int x, int y) {
        return onFrame(selected, x, y) ? new AnirufHotbarDrag(selected, x, y) : null;
    }

    public int frameLeft(int mouseX) {
        return mouseX - offsetX;
    }

    public int frameTop(int mouseY) {
        return mouseY - offsetY;
    }

    /** Resolve the frame center against full cells, including empty ones. */
    @InfoMethod({MethodTag.INVENTORY, MethodTag.ASSESSMENT})
    public int destination(@InfoParam(ParamTag.IDENTITY) int selected, int mouseX, int mouseY) {
        int x = frameLeft(mouseX) + SIZE / 2 - (GRID_LEFT - 1);
        int y = frameTop(mouseY) + SIZE / 2 - (HOTBAR_TOP - 1);
        if (selected != source || x < 0 || x >= PITCH * COLUMNS || y < 0 || y >= PITCH) return -1;
        int target = x / PITCH;
        return target == source ? -1 : target;
    }
}
