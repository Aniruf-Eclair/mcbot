package mcbot.attention.visual.encoding;
import static org.junit.Assert.*;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.font.GlyphVector;
import java.awt.image.BufferedImage;
import java.util.List;
import mcbot.attention.visual.encoding.domain.VisionSceneMark;
import mcbot.common.domain.VecCoords;
import org.junit.Test;
public class HeadMotionVisionEncoderTest {
    @Test public void missingMaskSkipsContourSafely() {
        var image = new BufferedImage(512, 288, BufferedImage.TYPE_INT_RGB);
        assertNotNull(VisionSceneEncoder.paint(image, new int[512 * 288], frame(List.of(moving(1)))));
    }
    @Test public void radarAvoidsThreatAndLabelPixels() {
        var pick = VisionSceneEncoder.radarCandidates(new byte[VisionSceneConstants.ORDINARY_WIDTH * VisionSceneConstants.ORDINARY_HEIGHT],
                List.of(new Rectangle(110, 60, 50, 12)), List.of()).get(0);
        assertEquals(0, pick.threat()); assertEquals(0, pick.annotation());
    }
    @Test public void radarShiftsWhenBlocked() {
        byte[] rightThreats = occupiedHalf(true);
        var left = VisionSceneEncoder.radarCandidates(rightThreats, List.of(), List.of()).get(0).box();
        var shifted = VisionSceneEncoder.radarCandidates(rightThreats, List.of(), List.of(left)).get(0).box();
        assertFalse(shifted.intersects(left));
    }

    @Test public void radarDrawsEntityDotsThatMoveWithWorldXz() {
        if (!hasChineseFont()) return;
        var image = sceneImage();
        var owners = new int[384 * 216];
        for (int y = 80; y < 120; y++) java.util.Arrays.fill(owners, y * 384 + 180, y * 384 + 200, 1);
        var pick = VisionSceneEncoder.radarCandidates(new byte[384 * 216], List.of(), List.of()).get(0).box();
        var frameA = radarFrame(VecCoords.of(5, 0, -10));
        VisionSceneEncoder.paint(image, owners, frameA);
        int litA = litInsideRadar(image, pick);
        assertTrue(litA > 20);
        var imageB = sceneImage();
        VisionSceneEncoder.paint(imageB, owners, radarFrame(VecCoords.of(-12, 0, 4)));
        int litB = litInsideRadar(imageB, pick);
        assertTrue(litB > 20);
        assertFalse(sameRadarPixels(image, imageB, pick));
    }

    @Test public void adaptiveGlyphUsesDarkEdgeOnBrightBackgroundOnly() {
        Font font = pickChineseFont();
        if (font == null) return;
        font = font.deriveFont(Font.BOLD, 9f);
        String text = "T99854  世界视向 XYZ (+0.242,−0.098,−0.965)";
        var bright = new BufferedImage(VisionSceneConstants.ORDINARY_WIDTH, VisionSceneConstants.ORDINARY_HEIGHT,
                BufferedImage.TYPE_INT_RGB);
        var dark = new BufferedImage(VisionSceneConstants.ORDINARY_WIDTH, VisionSceneConstants.ORDINARY_HEIGHT,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g1 = bright.createGraphics();
        g1.setColor(Color.WHITE);
        g1.fillRect(0, 0, bright.getWidth(), bright.getHeight());
        g1.dispose();
        Graphics2D g2 = dark.createGraphics();
        g2.setColor(new Color(40, 70, 80));
        g2.fillRect(0, 0, dark.getWidth(), dark.getHeight());
        g2.dispose();
        var context = bright.createGraphics().getFontRenderContext();
        var glyphs = font.createGlyphVector(context, text);
        var glyphBox = glyphs.getOutline(6, 13).getBounds();
        glyphBox.grow(2, 2);
        var brightBefore = copy(bright);
        var darkBefore = copy(dark);
        Graphics2D gb = bright.createGraphics();
        VisionScenePaint.drawAdaptiveGlyphs(gb, bright, glyphs, 6, 13);
        gb.dispose();
        Graphics2D gd = dark.createGraphics();
        VisionScenePaint.drawAdaptiveGlyphs(gd, dark, glyphs, 6, 13);
        gd.dispose();
        int edgeBright = countNewLowLuminance(brightBefore, bright, glyphBox, 0.82);
        int edgeDark = countNewLowLuminance(darkBefore, dark, glyphBox, 0.82);
        assertTrue("edgeBright=" + edgeBright + " edgeDark=" + edgeDark, edgeBright > edgeDark + 4);
    }
    private static byte[] occupiedHalf(boolean right) {
        byte[] weights = new byte[VisionSceneConstants.ORDINARY_WIDTH * VisionSceneConstants.ORDINARY_HEIGHT];
        for (int ly = VisionSceneConstants.CAMERA_BOTTOM; ly < VisionSceneConstants.HOTBAR_BAND_TOP; ly++) {
            int start = right ? VisionSceneConstants.ORDINARY_WIDTH / 2 : 0;
            int end = right ? VisionSceneConstants.ORDINARY_WIDTH : VisionSceneConstants.ORDINARY_WIDTH / 2;
            for (int lx = start; lx < end; lx++) weights[ly * VisionSceneConstants.ORDINARY_WIDTH + lx] = 3;
        }
        return weights;
    }
    private static mcbot.attention.visual.encoding.domain.VisionSceneFrame frame(List<VisionSceneMark> marks) {
        float[] id = {1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1};
        return new mcbot.attention.visual.encoding.domain.VisionSceneFrame(99854, 194f, 5.6f,
                VecCoords.of(-2.5, -58.38, -0.5), VisionScenePaint.viewUnitFromDegrees(194f, 5.6f), id, marks, List.of(),
                VisionLayoutKind.ORDINARY_HEAD_MOTION, null);
    }
    private static VisionSceneMark moving(int id) {
        return new VisionSceneMark(id, 100 + id * 30, 70, true, "尸壳", VecCoords.of(id, 0, -8),
                VecCoords.of(0.06, 0, 0), 400, true);
    }

    private static boolean hasChineseFont() {
        return pickChineseFont() != null;
    }

    private static Font pickChineseFont() {
        for (String name : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()) {
            Font font = new Font(name, Font.PLAIN, 14);
            if (font.canDisplayUpTo("格尸壳") == -1) return font.deriveFont(Font.BOLD, 14f);
        }
        return null;
    }

    private static BufferedImage sceneImage() {
        var image = new BufferedImage(384, 216, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(40, 70, 80));
        g.fillRect(0, 0, 384, 216);
        g.dispose();
        return image;
    }

    private static mcbot.attention.visual.encoding.domain.VisionSceneFrame radarFrame(VecCoords enemy) {
        float[] clip = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, -1, 0, 0, 0, -0.1f, 1};
        var mark = new VisionSceneMark(1, 190, 100, true, "尸壳", enemy, VecCoords.of(0.06, 0, 0), 400, true);
        return new mcbot.attention.visual.encoding.domain.VisionSceneFrame(1, 0f, 0f, VecCoords.of(0, 0, 0),
                VecCoords.of(0, 0, -1), clip, List.of(mark), List.of(), VisionLayoutKind.ORDINARY_HEAD_MOTION, null);
    }

    private static int litInsideRadar(BufferedImage image, Rectangle radar) {
        int lit = 0;
        int bg = image.getRGB(radar.x + 4, radar.y + 4);
        for (int y = radar.y; y < radar.y + radar.height; y++) {
            for (int x = radar.x; x < radar.x + radar.width; x++) {
                if (image.getRGB(x, y) != bg) lit++;
            }
        }
        return lit;
    }

    private static boolean sameRadarPixels(BufferedImage a, BufferedImage b, Rectangle radar) {
        int diff = 0;
        for (int y = radar.y; y < radar.y + radar.height; y++) {
            for (int x = radar.x; x < radar.x + radar.width; x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) diff++;
            }
        }
        return diff < 12;
    }

    private static BufferedImage copy(BufferedImage image) {
        var copy = new BufferedImage(image.getWidth(), image.getHeight(), image.getType());
        Graphics2D g = copy.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return copy;
    }

    private static int countNewLowLuminance(BufferedImage before, BufferedImage after, Rectangle box, double max) {
        int count = 0;
        for (int y = box.y; y < box.y + box.height; y++) {
            for (int x = box.x; x < box.x + box.width; x++) {
                if (before.getRGB(x, y) == after.getRGB(x, y)) continue;
                int rgb = after.getRGB(x, y);
                int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                double lum = (.2126 * r + .7152 * g + .0722 * b) / 255.0;
                if (lum < max) count++;
            }
        }
        return count;
    }
}
