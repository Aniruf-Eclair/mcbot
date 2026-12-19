package mcbot.attention.visual;

import static org.junit.Assert.*;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import mcbot.common.spatial.Vec3d;
import org.junit.Test;

public class ForecastOverlayTest {
    private final float[] projection = {0,0,0,1, 0,1,0,0, 1,0,0,0, 0,0,0,0};
    private final Vec3d point = Vec3d.of(4, 0, 0);
    private final Vec3d movement = Vec3d.of(0, 0, .8);

    @Test public void rejectsMissingProjectionBehindCameraOutOfViewAndUnreadableImage() {
        assertFalse(new ForecastOverlay(512, 288, null).add(256, 144, point, movement));
        var overlay = new ForecastOverlay(512, 288, projection);
        assertFalse(overlay.add(256, 144, point.scale(-1), movement));
        assertFalse(overlay.add(256, 144, point, movement.scale(6)));
        assertFalse(overlay.add(256, 144, point, point.scale(.2)));
        assertFalse(overlay.add(12, 14, point, movement));
        assertTrue(overlay.add(256, 144, point, movement));
        assertFalse(overlay.add(257, 144, point, movement));
        var invalid = new byte[36];
        assertSame(invalid, overlay.draw(invalid));
    }

    @Test public void preservesThreatRedAndDoesNotClaimAnInvisibleRing() throws Exception {
        var overlay = new ForecastOverlay(512, 288, projection);
        assertTrue(overlay.add(256, 144, point, movement));
        var image = new BufferedImage(512, 288, BufferedImage.TYPE_INT_RGB);
        for (int x = 298; x < 316; x++) image.setRGB(x, 144, Color.RED.getRGB());
        var original = encode(image);
        var output = overlay.draw(original);
        assertNotSame(original, output);
        var painted = ImageIO.read(new ByteArrayInputStream(output));
        for (int x = 298; x < 316; x++) assertEquals(Color.RED.getRGB(), painted.getRGB(x, 144));
        for (int x = 298; x < 316; x++) for (int y = 136; y < 154; y++) image.setRGB(x, y, Color.RED.getRGB());
        var blocked = encode(image);
        assertSame(blocked, overlay.draw(blocked));
    }

    private byte[] encode(BufferedImage image) throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
