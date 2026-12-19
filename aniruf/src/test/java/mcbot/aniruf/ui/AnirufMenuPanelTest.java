package mcbot.aniruf.ui;

import static mcbot.aniruf.ui.AnirufMenuPanel.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import org.junit.Test;

public class AnirufMenuPanelTest {
    @Test
    public void hungerAndSaturationShareTheFullTwentyPointScale() {
        assertEquals(METER_WIDTH, meterWidth(20, FOOD_MAX));
        assertEquals(Math.round(METER_WIDTH / 4f), saturationWidth(50));
        assertEquals(0, saturationWidth(0));
        assertEquals(Math.round(METER_WIDTH / 2f), meterWidth(10, FOOD_MAX));
        assertEquals(Math.round(METER_WIDTH / 8f), saturationWidth(25));
        assertEquals(1, saturationWidth(1));
        assertEquals(METER_WIDTH, saturationWidth(200));
        assertEquals(0, saturationWidth(-5));
        assertEquals(METER_WIDTH, saturationWidth(250));
    }

    @Test
    public void bothFoodReadingsFitBetweenTheBarAndTheButtons() {
        assertEquals("20 5.0", foodReading(20, 50));
        assertEquals("20 0.0", foodReading(20, 0));
        assertEquals("4 2.5", foodReading(4, 25));
        assertEquals("20 20.0", foodReading(20, 200));
        assertEquals("4 5.0", foodReading(4, 50));
        int width = foodReading(20, 200).length() * 6;
        assertTrue(READING_LEFT + width * readingScale(width) <= SETTINGS_LEFT - 2);
    }

    @Test
    public void eachBackpackCellAppearsOnceAndSelectionOnlyHighlightsTheHotbar() {
        var seen = new HashSet<Integer>();
        var cells = AnirufBackpackPanel.BACKPACK;
        assertEquals(36, cells.size());
        for (int i = 0; i < cells.size(); i++) {
            var cell = cells.get(i);
            assertTrue(seen.add(cell.getInventoryIndex()));
            assertEquals((i + 9) % 36, cell.getInventoryIndex().intValue());
            assertEquals(8 + 18 * (i % 9), cell.getX().intValue());
            assertEquals(i < 27 ? 84 + 18 * (i / 9) : 142, cell.getY().intValue());
            assertFalse(AnirufBackpackPanel.isSelected(i, -1));
            for (int selected = 0; selected < 9; selected++) {
                assertEquals(selected == cell.getInventoryIndex(), AnirufBackpackPanel.isSelected(i, selected));
            }
        }
        assertFalse(AnirufBackpackPanel.isSelected(36, 9));
        assertFalse(AnirufBackpackPanel.isSelected(40, 8));
    }
}
