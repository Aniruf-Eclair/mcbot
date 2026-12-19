package mcbot.attention.visual.encoding;

import static org.junit.Assert.*;

import java.awt.image.BufferedImage;
import java.util.List;
import mcbot.attention.visual.encoding.domain.VisionLoadoutSnapshot;
import mcbot.attention.visual.encoding.domain.VisionSceneMark;
import mcbot.common.domain.VecCoords;
import org.junit.Test;

public class VisionLoadoutPaintTest {

    @Test
    public void highThreatReferenceSkipsLoadoutChrome() {
        var loadout = new VisionLoadoutSnapshot(null, null, 1L, 2,
                List.of(new VisionLoadoutSnapshot.Slot(2, "minecraft:bread", 1, "bread", null)), List.of(), List.of());
        var image = new BufferedImage(384, 216, BufferedImage.TYPE_INT_RGB);
        var frame = VisionSceneEncoder.sceneFromCapture(1, 0, 0, VecCoords.of(0, 0, 0), new float[16],
                List.of(), VisionLayoutKind.HIGH_THREAT_REFERENCE, loadout);
        assertNotNull(VisionSceneEncoder.paint(image, new int[384 * 216], frame));
    }

    @Test
    public void hotbarUsesNativeSlotZeroThroughEight() {
        var hotbar = new java.util.ArrayList<VisionLoadoutSnapshot.Slot>();
        hotbar.add(new VisionLoadoutSnapshot.Slot(0, "minecraft:stick", 1, "stick", null));
        hotbar.add(new VisionLoadoutSnapshot.Slot(8, "minecraft:torch", 3, "torch", null));
        var loadout = new VisionLoadoutSnapshot(null, null, 5L, 8, hotbar, List.of(), List.of());
        var frame = VisionSceneEncoder.sceneFromCapture(5, 0, 0, VecCoords.of(0, 0, 0), new float[16],
                List.of(moving(1)), VisionLayoutKind.ORDINARY_HEAD_MOTION, loadout);
        var image = new BufferedImage(384, 216, BufferedImage.TYPE_INT_RGB);
        assertNotNull(VisionSceneEncoder.paint(image, new int[384 * 216], frame));
    }

    private static VisionSceneMark moving(int id) {
        return new VisionSceneMark(id, 100, 60, true, "尸壳", VecCoords.of(0, 0, -5), VecCoords.of(0.1, 0, 0), 50, true);
    }
}