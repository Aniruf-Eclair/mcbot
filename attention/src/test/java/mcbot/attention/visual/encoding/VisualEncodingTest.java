package mcbot.attention.visual.encoding;

import static org.junit.Assert.*;

import java.awt.Color;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;
import mcbot.attention.visual.encoding.domain.VisualTarget;
import mcbot.common.domain.VecCoords;
import org.junit.Test;

public class VisualEncodingTest {
    private static VisualTarget target(int number, int x, boolean threat) {
        return new VisualTarget(number, x, 47, threat, "牛", VecCoords.of(0, 0, 5), VecCoords.of(.1, 0, 0));
    }

    @Test public void adaptiveInkAndStableGeometryWithNoOrdinaryContour() {
        var owners = new int[200 * 100];
        var targets = List.of(target(1, 40, false), target(2, 160, false));
        var image = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 100; y++) {
            for (int x = 100; x < 200; x++) image.setRGB(x, y, Color.WHITE.getRGB());
            if (y < 30 || y > 60) continue;
            Arrays.fill(owners, y * 200 + 30, y * 200 + 51, 1);
            Arrays.fill(owners, y * 200 + 150, y * 200 + 171, 2);
        }
        var boxes = new VisualEncoding(image, owners, null, 160).paint(targets);
        if (new Font(Font.SANS_SERIF, Font.BOLD, 12).canDisplayUpTo("牛格") >= 0) {
            assertTrue(boxes.isEmpty());
            return;
        }
        assertEquals(2, boxes.size());
        assertEquals(boxes, new VisualEncoding(image, owners, null, 240).paint(targets));
        for (int id : boxes.keySet()) {
            var box = boxes.get(id);
            int background = id == 1 ? 0 : 255;
            assertEquals(background, image.getRGB(box.x, box.y) & 255);
            assertEquals(background, image.getRGB(id == 1 ? 30 : 150, 30) & 255);
            boolean changed = false;
            for (int y = box.y; y < box.y + box.height; y++) {
                for (int x = box.x; x < box.x + box.width; x++) {
                    if ((image.getRGB(x, y) & 255) != background) changed = true;
                }
            }
            assertTrue(changed);
        }
    }

    @Test public void tinyAndMismatchedPixelsAreNotLabelsAndOnlyConfirmedThreatIsOutlined() {
        var owners = new int[200 * 100];
        var image = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        owners[47 * 200 + 40] = 1;
        for (int y = 30; y < 60; y++) Arrays.fill(owners, y * 200 + 140, y * 200 + 171, 2);
        var boxes = new VisualEncoding(image, owners, null, 166)
                .paint(List.of(target(1, 40, false), target(2, 160, true), target(3, 162, true)));
        if (new Font(Font.SANS_SERIF, Font.BOLD, 12).canDisplayUpTo("牛格") < 0) {
            assertEquals(List.of(2), List.copyOf(boxes.keySet()));
        } else assertTrue(boxes.isEmpty());
        assertEquals(Color.RED.getRGB(), image.getRGB(140, 30));
        assertEquals(Color.BLACK.getRGB(), image.getRGB(139, 30));
        assertEquals(Color.BLACK.getRGB(), image.getRGB(40, 47));
    }

    @Test public void onlyOwnedThreatEdgesAreRedAndUnknownTypeIsNotLabelled() {
        var owners = new int[200 * 100];
        var image = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        for (int y = 30; y < 60; y++) {
            Arrays.fill(owners, y * 200 + 30, y * 200 + 61, 1);
            Arrays.fill(owners, y * 200 + 140, y * 200 + 171, 2);
        }
        var unlocalized = new VisualTarget(2, 155, 45, false, null, VecCoords.of(0, 0, 5), VecCoords.of(0, 0, 0));
        float[] identity = {1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1};
        var boxes = new VisualEncoding(image, owners, identity, 166)
                .paint(List.of(target(1, 40, true), unlocalized));
        assertFalse(boxes.containsKey(2));
        for (int y = 0; y < 100; y++) {
            for (int x = 0; x < 200; x++) {
                int rgb = image.getRGB(x, y);
                if (owners[200 * y + x] == 1 && (x == 30 || x == 60 || y == 30 || y == 59)) {
                    assertEquals(Color.RED.getRGB(), rgb);
                } else {
                    assertEquals(rgb & 255, (rgb >> 16) & 255);
                }
            }
        }
    }
}
