package mcbot.aniruf.ui;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

import static mcbot.aniruf.ui.AnirufBackpackPanel.*;

/** Logical pixels in the companion's survival inventory. */
public final class AnirufMenuPanel {
    public static final int WIDTH = 176;
    public static final int HEIGHT = 166;
    public static final int PLAYER_PANEL_X = WIDTH + 36;
    public static final int SETTINGS_SIZE = 12;
    public static final int SETTINGS_TOP = 4;
    public static final int SETTINGS_LEFT = WIDTH - SETTINGS_TOP - SETTINGS_SIZE;
    public static final int TOGGLE_TOP = SETTINGS_TOP + SETTINGS_SIZE + 2;
    public static final int MAINHAND_LEFT = OFFHAND_LEFT + PITCH;
    public static final int STATUS_LEFT = 80;
    public static final int STATUS_TOP = 20;
    public static final int STATUS_PITCH = 10;
    public static final int METER_LEFT = STATUS_LEFT + 13;
    public static final int METER_WIDTH = 42;
    public static final int READING_LEFT = METER_LEFT + METER_WIDTH + 3;
    public static final int FOOD_MAX = 20;
    public static final String SETTINGS = "控制面板";
    public static final String EXPAND = "展开玩家背包";
    public static final String COLLAPSE = "收起玩家背包";
    public static final String SWITCH_HAND = "拖动快捷栏选中框切换主手";

    private AnirufMenuPanel() {}

    /** The hand is a second view of an existing hotbar slot. */
    @InfoMethod({MethodTag.INVENTORY, MethodTag.STATE})
    public static int mainHandSlot(@InfoParam(ParamTag.IDENTITY) int selected) {
        return selected >= 0 && selected < COLUMNS ? STORAGE_SIZE + selected : -1;
    }

    public static int meterWidth(int value, int maximum) {
        if (value <= 0 || maximum <= 0) return 0;
        return Math.round(METER_WIDTH * Math.min(1f, (float) value / maximum));
    }

    /** Both layers use the entire food scale, even when the player is hungry. */
    public static int saturationWidth(int tenths) {
        return tenths <= 0 ? 0 : Math.max(1, meterWidth(tenths, FOOD_MAX * 10));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    public static String foodReading(@InfoParam(ParamTag.HUNGER) int food, int saturationTenths) {
        return food + " " + saturationTenths / 10f;
    }

    public static float readingScale(int textWidth) {
        return Math.min(0.75f, (SETTINGS_LEFT - READING_LEFT - 2f) / Math.max(1, textWidth));
    }
}
