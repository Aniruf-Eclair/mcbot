package mcbot.platform.api.entity.vision;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VisionConeTest {
    @Test
    public void fullFovWhenHalfAnglesNull() {
        assertTrue(VisionCone.withinFov(0f, 0f, 0, 0, 0, 10, 0, 10, null, null));
    }

    @Test
    public void horizontalConeRejectsWideOffset() {
        assertFalse(VisionCone.withinFov(0f, 0f, 0, 0, 0, 10, 0, 0, 10f, null));
        assertTrue(VisionCone.withinFov(0f, 0f, 0, 0, 0, 1, 0, 20, 10f, null));
    }
}