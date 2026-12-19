package mcbot.aniruf.ui;

import org.junit.Test;

import static mcbot.aniruf.ui.AnirufBackpackPanel.*;
import static mcbot.aniruf.ui.AnirufMenuPanel.*;
import static org.junit.Assert.*;

public class AnirufMenuLayoutTest {
    @Test
    public void playerPanelAddsACompactEffectStripAndItsOwnHandMirror() {
        var single = new AnirufMenuLayout(640, 360, false);
        var pair = new AnirufMenuLayout(640, 360, true);
        assertEquals(WIDTH, single.width);
        assertEquals(2 * WIDTH + 2 + 32 + 2, pair.width);
        assertEquals(1f, pair.scale, 0);
        assertEquals((640 - pair.width) / 2, pair.left);
        assertEquals(single.top, pair.top);
        assertTrue(SETTINGS_TOP + SETTINGS_SIZE < TOGGLE_TOP);
        assertTrue(TOGGLE_TOP + SETTINGS_SIZE <= OFFHAND_TOP - 2);
        for (var layout : new AnirufMenuLayout[]{single, pair}) {
            int y = layout.top + OFFHAND_TOP;
            int x = layout.left + MAINHAND_LEFT;
            assertTrue(layout.overMirror(x, y, false));
            assertTrue(layout.overMirror(x - 1, y - 1, false));
            assertFalse(layout.overMirror(x - 2, y, false));
            assertFalse(layout.overMirror(x, y + 17, false));
            assertFalse(layout.overMirror(x, y, true));
            assertEquals(layout.expanded, layout.overMirror(x + PLAYER_PANEL_X, y, true));
            assertFalse(layout.overMirror(x + PLAYER_PANEL_X - 2, y, true));
        }
    }

    @Test
    public void mirrorTargetsStopAtTheOffhandAndNeverCrossPanels() {
        for (boolean expanded : new boolean[]{false, true}) {
            var layout = new AnirufMenuLayout(320, 144, expanded);
            for (int panel : new int[]{0, PLAYER_PANEL_X}) {
                int x = layout.left + panel + MAINHAND_LEFT;
                int y = layout.top + OFFHAND_TOP;
                int slotX = panel + GRID_LEFT;
                boolean visible = panel == 0 || expanded;
                assertEquals(visible, layout.mirrorsSlot(slotX, HOTBAR_TOP, 0, x - 1, y - 1));
                assertEquals(visible, layout.mirrorsSlot(slotX, HOTBAR_TOP, 0, x + 16.99, y + 16.99));
                assertFalse(layout.mirrorsSlot(slotX, HOTBAR_TOP, 0, x - 1.01, y));
                assertFalse(layout.mirrorsSlot(slotX, HOTBAR_TOP, 0, x + 17, y));
                assertFalse(layout.mirrorsSlot(slotX, HOTBAR_TOP, 0, x, y + 17));
                assertFalse(layout.mirrorsSlot(slotX, GRID_TOP, 0, x, y));
                assertFalse(layout.mirrorsSlot(slotX, HOTBAR_TOP, 1, x, y));
                assertFalse(layout.mirrorsSlot(slotX, HOTBAR_TOP, -1, x, y));
                assertFalse(layout.mirrorsSlot(slotX + COLUMNS * PITCH, HOTBAR_TOP, COLUMNS, x, y));
                assertFalse(layout.mirrorsSlot(PLAYER_PANEL_X - panel + GRID_LEFT, HOTBAR_TOP, 0, x, y));
            }
        }
    }

    @Test
    public void narrowScreensKeepBothModelsAndEverySlotAlignedWithInput() {
        for (int width : new int[]{320, 351, 388, 395, 396, 854}) {
            for (int height : new int[]{144, 240, 480}) {
                var layout = new AnirufMenuLayout(width, height, true);
                assertTrue(layout.left >= 4);
                assertTrue(layout.top >= 4);
                assertTrue(layout.screenX(layout.left + layout.width) <= width - 4);
                assertTrue(layout.screenY(layout.top + HEIGHT) <= height - 4);
                assertEquals(width < layout.width + 8 || height < HEIGHT + 8, layout.scale < 1);
                int actionX = layout.screenX(layout.left + SETTINGS_LEFT + SETTINGS_SIZE / 2);
                int actionY = layout.screenY(layout.top + TOGGLE_TOP + SETTINGS_SIZE / 2);
                assertTrue(layout.overActions(layout.menuX(actionX), layout.menuY(actionY)));
                assertFalse(layout.overActions(layout.left + READING_LEFT, layout.menuY(actionY)));
                assertFalse(layout.overActions(layout.left + SETTINGS_LEFT + SETTINGS_SIZE, layout.menuY(actionY)));
                assertFalse(layout.overActions(layout.menuX(actionX), layout.top + TOGGLE_TOP + SETTINGS_SIZE));
                for (int base : new int[]{layout.left, layout.left + PLAYER_PANEL_X}) {
                    assertTrue(layout.screenX(base + 26) < layout.screenX(base + 75));
                    assertTrue(layout.screenY(layout.top + 8) < layout.screenY(layout.top + 78));
                    for (var cell : BACKPACK) {
                        int x = base + cell.getX() + 8;
                        int y = layout.top + cell.getY() + 8;
                        assertEquals(x, layout.menuX(layout.screenX(x)), 0.7);
                        assertEquals(y, layout.menuY(layout.screenY(y)), 0.7);
                    }
                }
            }
        }
    }

    @Test
    public void selectionUsesTheSameTransformAsTheHotbarAndNeverTargetsTheViewer() {
        var layout = new AnirufMenuLayout(320, 240, true);
        double grab = layout.left + (GRID_LEFT - 1) * layout.scale;
        double top = layout.top + (HOTBAR_TOP - 1) * layout.scale;
        int x = (int) Math.round(layout.menuX(grab)) - layout.left;
        int y = (int) Math.round(layout.menuY(top)) - layout.top;
        var drag = AnirufHotbarDrag.begin(0, x, y);
        assertNotNull(drag);
        double target = grab + 8 * PITCH * layout.scale;
        assertEquals(8, drag.destination(0, (int) layout.menuX(target) - layout.left, y));
        double viewer = target + PLAYER_PANEL_X * layout.scale;
        assertEquals(-1, drag.destination(0, (int) layout.menuX(viewer) - layout.left, y));
        assertNull(AnirufHotbarDrag.begin(0, x + PLAYER_PANEL_X, y));
    }
}
