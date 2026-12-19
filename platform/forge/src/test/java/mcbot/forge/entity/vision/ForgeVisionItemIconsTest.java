package mcbot.forge.entity.vision;

import static org.junit.Assert.*;

import java.util.List;
import mcbot.platform.api.entity.vision.domain.VisionInventoryOverlay;
import org.junit.Test;

public class ForgeVisionItemIconsTest {

    @Test
    public void resourceReloadClearsCache() {
        var entry = new VisionInventoryOverlay.Entry(0, "minecraft:bread", 1, "bread");
        var overlay = new VisionInventoryOverlay(null, null, 1L, 0, List.of(entry), List.of(), List.of(), List.of());
        ForgeVisionItemIcons.attach(overlay);
        assertTrue(ForgeVisionItemIcons.cacheSize() > 0);
        ForgeVisionItemIcons.clearCache();
        assertEquals(0, ForgeVisionItemIcons.cacheSize());
    }
}