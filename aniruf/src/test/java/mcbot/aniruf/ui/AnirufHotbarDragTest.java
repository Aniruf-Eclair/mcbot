package mcbot.aniruf.ui;

import org.junit.Test;

import static mcbot.aniruf.ui.AnirufBackpackPanel.*;
import static mcbot.aniruf.ui.AnirufMenuPanel.*;
import static org.junit.Assert.*;

public class AnirufHotbarDragTest {
    @Test
    public void onlyTheTwoPixelBorderOfTheCurrentHotbarItemStartsADrag() {
        int left = GRID_LEFT + 3 * PITCH;
        for (int x = -3; x <= 18; x++) {
            for (int y = -3; y <= 18; y++) {
                boolean outer = x >= -2 && x < 18 && y >= -2 && y < 18;
                boolean item = x >= 0 && x < 16 && y >= 0 && y < 16;
                assertEquals(outer && !item, AnirufHotbarDrag.begin(3, left + x, HOTBAR_TOP + y) != null);
            }
        }
        assertNull(AnirufHotbarDrag.begin(3, GRID_LEFT, HOTBAR_TOP - 1));
        assertNull(AnirufHotbarDrag.begin(3, MAINHAND_LEFT, OFFHAND_TOP - 1));
        assertNull(AnirufHotbarDrag.begin(-1, GRID_LEFT - PITCH, HOTBAR_TOP - 1));
        assertNull(AnirufHotbarDrag.begin(COLUMNS, GRID_LEFT + COLUMNS * PITCH, HOTBAR_TOP - 1));
    }

    @Test
    public void movingTheFrameSelectsAnyOtherCellEvenWhenThePointerIsOutsideTheBar() {
        for (int selected = 0; selected < COLUMNS; selected++) {
            int y = HOTBAR_TOP - 2;
            int x = GRID_LEFT + selected * PITCH + 17;
            var drag = AnirufHotbarDrag.begin(selected, x, y);
            assertNotNull(drag);
            for (int target = 0; target < COLUMNS; target++) {
                int pointer = x + (target - selected) * PITCH;
                assertEquals(GRID_LEFT + target * PITCH - 2, drag.frameLeft(pointer));
                assertEquals(y, drag.frameTop(y));
                // Selection has no dependency on the contents of the target slot.
                assertEquals(selected == target ? -1 : target, drag.destination(selected, pointer, y));
            }
        }
    }

    @Test
    public void frameCenterUsesHalfOpenCellBoundsAndCancelsStaleSelections() {
        var drag = AnirufHotbarDrag.begin(4, GRID_LEFT + 4 * PITCH - 2, HOTBAR_TOP - 2);
        int x = GRID_LEFT - 1 - AnirufHotbarDrag.SIZE / 2;
        int y = HOTBAR_TOP - 1 - AnirufHotbarDrag.SIZE / 2;
        assertEquals(0, drag.destination(4, x, y));
        assertEquals(0, drag.destination(4, x + PITCH - 1, y + PITCH - 1));
        assertEquals(1, drag.destination(4, x + PITCH, y));
        assertEquals(8, drag.destination(4, x + COLUMNS * PITCH - 1, y));
        assertEquals(-1, drag.destination(4, x - 1, y));
        assertEquals(-1, drag.destination(4, x + COLUMNS * PITCH, y));
        assertEquals(-1, drag.destination(4, x, y - 1));
        assertEquals(-1, drag.destination(4, x, y + PITCH));
        assertEquals(-1, drag.destination(3, x, y));
    }

    @Test
    public void mirrorShowsTheSelectedSlotAndFitsBelowTheFourVitals() {
        assertEquals(176, WIDTH);
        assertEquals(166, HEIGHT);
        assertEquals(OFFHAND_LEFT + PITCH, MAINHAND_LEFT);
        assertTrue(SETTINGS_LEFT + SETTINGS_SIZE < WIDTH);
        assertTrue(SETTINGS_TOP + SETTINGS_SIZE <= STATUS_TOP);
        assertTrue(STATUS_TOP + 4 * STATUS_PITCH <= OFFHAND_TOP - 2);
        assertTrue(OFFHAND_TOP + 18 < GRID_TOP - 1);
        for (int i = 0; i < COLUMNS; i++) {
            assertEquals(i, BACKPACK.get(mainHandSlot(i)).getInventoryIndex().intValue());
        }
        assertEquals(-1, mainHandSlot(-1));
        assertEquals(-1, mainHandSlot(COLUMNS));
    }

    @Test
    public void readingsHugTheMetersAndStayClearOfTheActionColumn() {
        assertEquals(12, SETTINGS_SIZE);
        assertEquals(4, WIDTH - SETTINGS_LEFT - SETTINGS_SIZE);
        assertEquals(2, READING_LEFT - (METER_LEFT + METER_WIDTH + 1));
        assertEquals(0.75f, readingScale(24), 0f);
        for (int width = 1; width <= 60; width++) {
            assertTrue(READING_LEFT + width * readingScale(width) <= SETTINGS_LEFT - 2);
        }
        assertEquals(36, PLAYER_PANEL_X - WIDTH);
    }

    @Test
    public void metersClampWhileWaitingForSyncOrWhenStatsExceedVanillaCaps() {
        assertEquals(0, meterWidth(20, 0));
        assertEquals(0, meterWidth(-1, 20));
        assertEquals(METER_WIDTH / 2, meterWidth(100, 200));
        assertEquals(METER_WIDTH, meterWidth(30, 20));
    }
}
