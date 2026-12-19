package mcbot.aniruf.ui;

import java.util.ArrayList;
import java.util.List;
import mcbot.aniruf.ui.domain.AnirufSlotView;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Stable menu order: three storage rows, quick access, head to feet and offhand. */
public final class AnirufBackpackPanel {
    public static final int COLUMNS = 9;
    public static final int STORAGE_SIZE = 3 * COLUMNS;
    public static final int PITCH = 18;
    public static final int GRID_LEFT = 8;
    public static final int GRID_TOP = 84;
    public static final int HOTBAR_TOP = 142;
    public static final int EQUIPMENT_LEFT = 8;
    public static final int EQUIPMENT_TOP = 8;
    public static final int OFFHAND_LEFT = 77;
    public static final int OFFHAND_TOP = 62;
    public static final List<AnirufSlotView> BACKPACK = backpack();

    private AnirufBackpackPanel() {}

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    private static List<AnirufSlotView> backpack() {
        var cells = new ArrayList<AnirufSlotView>();
        for (int i = 0; i < STORAGE_SIZE; i++) {
            cells.add(new AnirufSlotView(i + COLUMNS, GRID_LEFT + i % COLUMNS * PITCH,
                    GRID_TOP + i / COLUMNS * PITCH));
        }
        for (int i = 0; i < COLUMNS; i++) {
            cells.add(new AnirufSlotView(i, GRID_LEFT + i * PITCH, HOTBAR_TOP));
        }
        return List.copyOf(cells);
    }

    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    public static boolean isSelected(int menuIndex, @InfoParam(ParamTag.IDENTITY) int selected) {
        return selected >= 0 && selected < COLUMNS && menuIndex == STORAGE_SIZE + selected;
    }
}
