package mcbot.attention.visual.encoding;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.GlyphVector;
import java.awt.Polygon;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import mcbot.attention.visual.encoding.domain.VisionSceneFrame;
import mcbot.attention.visual.encoding.domain.VisionSceneGroup;
import mcbot.attention.visual.encoding.domain.VisionSceneMark;
import mcbot.common.domain.VecCoords;

final class VisionScenePaint {
    private static final int LW = VisionSceneConstants.ORDINARY_WIDTH;
    private static final int LH = VisionSceneConstants.ORDINARY_HEIGHT;
    private static final Color INK = new Color(242, 248, 243);
    private static final Color ALERT = new Color(255, 46, 63);
    private static final Color GUIDE = new Color(180, 222, 208, 71);
    private static final Color SOFT = new Color(176, 209, 197);
    private static final Font UI = pickUiFont();

    public record RadarPick(Rectangle box, int threat, int annotation, double score) {}

    private record ScreenLabel(GlyphVector glyphs, float x, float baseline) {
        Rectangle bounds() {
            var box = glyphs.getOutline(x, baseline).getBounds();
            box.grow(2, 2);
            return box;
        }
    }

    private record SceneArrow(Line2D.Double shaft, double dirX, double dirY, Rectangle bounds) {}

    static Map<Integer, Rectangle> paint(BufferedImage image, int[] owners, VisionSceneFrame frame,
            VisionSceneGroups.Selection selection) {
        if (owners == null || owners.length != image.getWidth() * image.getHeight()) return Map.of();
        double sx = image.getWidth() / (double) LW;
        double sy = image.getHeight() / (double) LH;
        outlineThreats(image, owners, frame.getMarks());
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.scale(sx, sy);
            boolean reference = frame.getLayout() == VisionLayoutKind.HIGH_THREAT_REFERENCE;
            var labels = topLine(g, frame, selection.individuals(), reference, sx, sy);
            var labelBounds = labels.stream().skip(1).map(ScreenLabel::bounds).toList();
            var arrows = headArrows(frame, selection.individuals(), owners, image.getWidth(), image.getHeight(),
                    labelBounds, sx, sy);
            drawHeadArrows(g, arrows);
            for (var label : labels) drawAdaptiveText(g, image, label);
            if (!reference) {
                var radar = pickRadar(owners, frame, labelBounds, arrows, image.getWidth(), image.getHeight());
                drawRadar(g, frame, radar);
                drawGroups(g, frame, frame.getGroups() == null ? List.of() : frame.getGroups());
                VisionLoadoutPaint.paint(g, frame.getLoadout(), false);
            }
            var bounds = new java.util.HashMap<Integer, Rectangle>();
            int i = 0;
            for (var mark : selection.individuals()) {
                if (i < labelBounds.size()) bounds.put(mark.getNumber(), labelBounds.get(i++));
            }
            return Map.copyOf(bounds);
        } finally {
            g.dispose();
        }
    }

    static VecCoords viewUnitFromDegrees(float yawDeg, float pitchDeg) {
        double yaw = Math.toRadians(yawDeg), pitch = Math.toRadians(pitchDeg);
        return VecCoords.of(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    static List<RadarPick> radarCandidatesPublic(byte[] weights, List<Rectangle> labels, List<Rectangle> arrows) {
        return radarCandidates(weights, labels, arrows);
    }

    private static List<ScreenLabel> topLine(Graphics2D g, VisionSceneFrame frame, List<VisionSceneMark> individuals,
            boolean reference, double sx, double sy) {
        var dir = frame.getViewUnitWorld();
        String camera = String.format(Locale.ROOT, "T%d  世界视向 XYZ (%+.3f,%+.3f,%+.3f)",
                frame.getClientTick(), dir.x(), dir.y(), dir.z()).replace('-', '\u2212');
        var labels = new ArrayList<ScreenLabel>();
        var font = UI.deriveFont(Font.BOLD, 9f);
        labels.add(new ScreenLabel(font.createGlyphVector(g.getFontRenderContext(), camera), 6, 13));
        if (reference) {
            g.setFont(UI.deriveFont(Font.BOLD, 11f));
            for (var mark : individuals.stream().filter(VisionSceneMark::isThreat).toList()) {
                String id = Integer.toString(mark.getNumber());
                float x = (float) (mark.getPixelX() / sx - 7);
                float y = (float) (mark.getPixelY() / sy - 16);
                g.setColor(new Color(3, 14, 18, 230));
                g.fillRoundRect((int) x, (int) y, 15, 14, 3, 3);
                g.setColor(INK);
                g.drawString(id, x + (15 - g.getFontMetrics().stringWidth(id)) / 2f, y + 11);
            }
            return labels;
        }
        Font targetFont = UI.deriveFont(Font.BOLD, 10.5f);
        for (var mark : individuals) {
            String text = caption(mark, frame.getEyeWorld());
            if (text == null) continue;
            var glyphs = targetFont.createGlyphVector(g.getFontRenderContext(), text);
            double lx = mark.getPixelX() / sx, ly = mark.getPixelY() / sy;
            float x = (float) Math.max(4, Math.min(LW - glyphs.getLogicalBounds().getWidth() - 4,
                    lx - glyphs.getLogicalBounds().getWidth() / 2));
            labels.add(new ScreenLabel(glyphs, x, (float) ly - 4.5f));
        }
        return labels;
    }

    private static String caption(VisionSceneMark mark, VecCoords eye) {
        String type = mark.getChineseType();
        if (type == null || !type.matches("\\p{IsHan}{1,16}")) return null;
        var c = mark.getCenterWorld();
        double dist = Math.hypot(c.x() - eye.x(), Math.hypot(c.y() - eye.y(), c.z() - eye.z()));
        return mark.getNumber() + " " + type + " " + Math.round(dist) + "格";
    }

    private static void outlineThreats(BufferedImage image, int[] owners, List<VisionSceneMark> marks) {
        int w = image.getWidth(), h = image.getHeight();
        int limit = marks.stream().mapToInt(VisionSceneMark::getNumber).max().orElse(0);
        if (limit <= 0) return;
        boolean[] threat = new boolean[limit + 1];
        marks.forEach(m -> { if (m.isThreat()) threat[m.getNumber()] = true; });
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x, id = owners[i];
            if (id <= 0 || id > limit || !threat[id]) continue;
            if (x == 0 || x == w - 1 || y == 0 || y == h - 1 || owners[i - 1] != id || owners[i + 1] != id
                    || owners[i - w] != id || owners[i + w] != id) image.setRGB(x, y, ALERT.getRGB());
        }
    }

    private static List<SceneArrow> headArrows(VisionSceneFrame frame, List<VisionSceneMark> individuals, int[] owners,
            int sw, int sh, List<Rectangle> labels, double sx, double sy) {
        var arrows = new ArrayList<SceneArrow>();
        var eye = frame.getEyeWorld();
        for (var mark : individuals) {
            var rel = VecCoords.of(mark.getCenterWorld().x() - eye.x(), mark.getCenterWorld().y() - eye.y(),
                    mark.getCenterWorld().z() - eye.z());
            var dir = screenMotion(rel, mark.getVelocityWorld(), frame.getWorldToClip(), sw, sh);
            if (dir == null) continue;
            var head = estimatedHead(owners, sw, sh, mark);
            if (head == null) continue;
            double x = (head[0] + .5) / sx, y = (head[1] + .5) / sy;
            var vel = mark.getVelocityWorld();
            double speed = vel == null ? 0 : Math.sqrt(vel.x() * vel.x() + vel.y() * vel.y() + vel.z() * vel.z());
            if (speed < 1e-5) continue;
            double length = 13 + 205 * Math.min(.08, speed);
            while (length < 34
                    && ownerAt(owners, sw, sh, (x + dir[0] * length) * sx, (y + dir[1] * length) * sy) == mark.getNumber()) {
                length++;
            }
            var shaft = new Line2D.Double(x, y, x + dir[0] * length, y + dir[1] * length);
            var bounds = shaft.getBounds();
            bounds.grow(2, 3);
            if (ownerAt(owners, sw, sh, x * sx, y * sy) != mark.getNumber()) continue;
            if (ownerAt(owners, sw, sh, shaft.x2 * sx, shaft.y2 * sy) == mark.getNumber()) continue;
            if (length < 6 || labels.stream().anyMatch(bounds::intersects)) continue;
            arrows.add(new SceneArrow(shaft, dir[0], dir[1], bounds));
        }
        return arrows;
    }

    private static void drawHeadArrows(Graphics2D g, List<SceneArrow> arrows) {
        g.setColor(new Color(178, 223, 255));
        g.setStroke(new BasicStroke(1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (var arrow : arrows) {
            g.draw(arrow.shaft);
            var s = arrow.shaft;
            g.draw(new Line2D.Double(s.x2, s.y2, s.x2 - arrow.dirX * 4.5 + arrow.dirY * 2.4,
                    s.y2 - arrow.dirY * 4.5 - arrow.dirX * 2.4));
        }
    }

    private static double[] screenMotion(VecCoords centerEyeRelative, VecCoords velocity, float[] clip, int width,
            int height) {
        if (clip == null || clip.length != 16 || velocity == null
                || (velocity.x() == 0 && velocity.y() == 0 && velocity.z() == 0)) return null;
        double w = row(clip, 3, centerEyeRelative) + clip[15], dw = row(clip, 3, velocity);
        if (!(w > 0)) return null;
        double dx = width * (row(clip, 0, velocity) * w - (row(clip, 0, centerEyeRelative) + clip[12]) * dw);
        double dy = -height * (row(clip, 1, velocity) * w - (row(clip, 1, centerEyeRelative) + clip[13]) * dw);
        double norm = Math.hypot(dx, dy);
        if (norm < 1e-4) return null;
        return new double[]{dx / norm / (width / (double) LW), dy / norm / (height / (double) LH)};
    }

    private static double row(float[] m, int i, VecCoords v) {
        return m[i] * v.x() + m[i + 4] * v.y() + m[i + 8] * v.z();
    }

    private static int[] estimatedHead(int[] owners, int sw, int sh, VisionSceneMark mark) {
        int id = mark.getNumber(), column = mark.getPixelX(), top = mark.getPixelY(), bottom = top;
        for (int y = 0; y < sh; y++) for (int x = 0; x < sw; x++) if (owners[y * sw + x] == id) bottom = y;
        int eyeRow = top + (int) Math.round((bottom - top) * .105);
        for (int y = eyeRow; y >= top; y--) {
            int nearest = -1;
            for (int x = 0; x < sw; x++)
                if (owners[y * sw + x] == id && (nearest == -1 || Math.abs(x - column) < Math.abs(nearest - column)))
                    nearest = x;
            if (nearest == -1) continue;
            int left = nearest, right = nearest;
            while (left > 0 && owners[y * sw + left - 1] == id) left--;
            while (right < sw - 1 && owners[y * sw + right + 1] == id) right++;
            return new int[]{(left + right) / 2, y};
        }
        return null;
    }

    private static int ownerAt(int[] owners, int sw, int sh, double x, double y) {
        return owners[Math.max(0, Math.min(sh - 1, (int) y)) * sw + Math.max(0, Math.min(sw - 1, (int) x))];
    }

    private static Rectangle pickRadar(int[] owners, VisionSceneFrame frame, List<Rectangle> labels,
            List<SceneArrow> arrows, int sw, int sh) {
        byte[] weights = new byte[LW * LH];
        int limit = frame.getMarks().stream().mapToInt(VisionSceneMark::getNumber).max().orElse(0);
        boolean[] threat = new boolean[limit + 1];
        frame.getMarks().forEach(m -> threat[m.getNumber()] = m.isThreat());
        for (int ly = 0; ly < LH; ly++) for (int lx = 0; lx < LW; lx++) {
            int id = ownerAt(owners, sw, sh, lx * sw / (double) LW, ly * sh / (double) LH);
            if (id != 0) weights[ly * LW + lx] = (byte) (threat[id] ? 3 : 1);
        }
        return radarCandidates(weights, labels, arrows.stream().map(a -> a.bounds).toList()).get(0).box();
    }

    private static List<RadarPick> radarCandidates(byte[] weights, List<Rectangle> labels, List<Rectangle> arrows) {
        var candidates = new ArrayList<RadarPick>();
        for (int width : new int[]{87, 72}) {
            int height = width == 87 ? 66 : 55;
            for (int x : new int[]{6, 27, 55, LW - width - 55, LW - width - 27, LW - width - 6}) {
                for (int y : new int[]{27, 51, 75, VisionSceneConstants.HOTBAR_BAND_TOP - height - 5}) {
                    var box = new Rectangle(x, y, width, height);
                    int threat = 0, annotation = 0;
                    for (int py = box.y; py < box.y + box.height; py++)
                        for (int px = box.x; px < box.x + box.width; px++)
                            if (py >= VisionSceneConstants.CAMERA_BOTTOM && py < VisionSceneConstants.HOTBAR_BAND_TOP
                                    && weights[py * LW + px] == 3) threat++;
                    for (var label : labels) annotation += intersection(box, label);
                    for (var arrow : arrows) annotation += intersection(box, arrow) * 2;
                    double score = threat * 2.8 + annotation * 6
                            + Math.max(0, 125 - Math.abs(box.getCenterX() - LW / 2.0)) * .4
                            + (width == 87 ? 0 : 28) + (y - VisionSceneConstants.CAMERA_BOTTOM) * .12
                            + (annotation != 0 ? 300 : 0);
                    candidates.add(new RadarPick(box, threat, annotation, score));
                }
            }
        }
        return candidates.stream().sorted(Comparator.comparingDouble(RadarPick::score)).toList();
    }

    private static int intersection(Rectangle a, Rectangle b) {
        var o = a.intersection(b);
        return o.isEmpty() ? 0 : o.width * o.height;
    }

    private static void drawRadar(Graphics2D g, VisionSceneFrame frame, Rectangle radar) {
        g.setColor(new Color(9, 22, 25, 224));
        g.fillRoundRect(radar.x, radar.y, radar.width, radar.height, 8, 8);
        g.setStroke(new BasicStroke(.75f));
        g.setColor(GUIDE);
        g.drawRoundRect(radar.x, radar.y, radar.width, radar.height, 8, 8);
        var eye = frame.getEyeWorld();
        if (eye == null || frame.getMarks() == null || frame.getMarks().isEmpty()) return;
        double panelScale = Math.min(radar.width / 91.0, radar.height / 71.0);
        double cx = radar.getCenterX(), cy = radar.getMaxY() - 9 * panelScale;
        double yaw = Math.toRadians(frame.getYawDegrees());
        double scale = 3.4 * panelScale;
        float[] clip = frame.getWorldToClip();
        double halfFov = clip != null && clip.length == 16
                ? Math.atan(1 / Math.hypot(clip[0], clip[8]))
                : Math.toRadians(35);
        double leg = 45 * panelScale;
        g.draw(new Line2D.Double(cx, cy, cx, radar.y + 14));
        for (int sign : new int[] {-1, 1}) {
            g.draw(new Line2D.Double(cx, cy, cx + sign * leg * Math.sin(halfFov), cy - leg * Math.cos(halfFov)));
        }
        for (int range : new int[] {5, 10}) {
            double forward = cy - range * scale;
            double half = Math.tan(halfFov) * range * scale;
            g.draw(new Line2D.Double(cx - half, forward, cx + half, forward));
        }
        var plotted = frame.getMarks().stream()
                .sorted(Comparator.comparing(VisionSceneMark::isThreat))
                .map(mark -> plotRadarPoint(radar, eye, yaw, cx, cy, scale, mark))
                .filter(p -> p != null).toList();
        for (var point : plotted) {
            double radius = point.threat() ? 2.15 : 1.45;
            g.setColor(point.threat() ? ALERT : INK);
            g.fill(new Ellipse2D.Double(point.x() - radius, point.y() - radius, radius * 2, radius * 2));
        }
        g.setColor(SOFT);
        g.fill(new Polygon(new int[] {(int) cx, (int) cx - 3, (int) cx + 3},
                new int[] {(int) cy - 3, (int) cy + 2, (int) cy + 2}, 3));
        g.setFont(UI.deriveFont(9f));
        g.drawString("前", (float) cx - 4.5f, radar.y + 11);
    }

    private record RadarPoint(double x, double y, boolean threat) {}

    private static RadarPoint plotRadarPoint(Rectangle radar, VecCoords eye, double yaw, double cx, double cy,
            double scale, VisionSceneMark mark) {
        var c = mark.getCenterWorld();
        double dx = c.x() - eye.x(), dz = c.z() - eye.z();
        double right = -Math.cos(yaw) * dx - Math.sin(yaw) * dz;
        double forward = -Math.sin(yaw) * dx + Math.cos(yaw) * dz;
        double px = cx + right * scale, py = cy - forward * scale;
        if (!radar.contains(px, py)) return null;
        return new RadarPoint(px, py, mark.isThreat());
    }

    private static void drawGroups(Graphics2D g, VisionSceneFrame frame, List<VisionSceneGroup> groups) {
        float[] clip = frame.getWorldToClip();
        if (clip == null || groups.isEmpty()) return;
        var eye = frame.getEyeWorld();
        if (eye == null) return;
        for (var group : groups) {
            var center = group.getCenterWorld();
            if (center == null) continue;
            double rx = center.x() - eye.x(), ry = center.y() - eye.y(), rz = center.z() - eye.z();
            double w = clip[3] * rx + clip[7] * ry + clip[11] * rz + clip[15];
            if (w <= 0) continue;
            double px = LW * (1 + (clip[0] * rx + clip[4] * ry + clip[8] * rz + clip[12]) / w) / 2;
            double py = LH * (1 - (clip[1] * rx + clip[5] * ry + clip[9] * rz + clip[13]) / w) / 2;
            g.setColor(INK);
            g.draw(new Ellipse2D.Double(px - 4, py - 4, 8, 8));
            g.drawString("×" + group.getVisibleCount(), (float) px + 6, (float) py + 3);
        }
    }

    static void drawAdaptiveGlyphs(Graphics2D g, BufferedImage scene, GlyphVector glyphs, float x, float baseline) {
        drawAdaptiveText(g, scene, new ScreenLabel(glyphs, x, baseline));
    }

    static void drawAdaptiveText(Graphics2D g, BufferedImage scene, ScreenLabel label) {
        for (int i = 0; i < label.glyphs.getNumGlyphs(); i++) {
            Shape glyph = label.glyphs.getGlyphOutline(i, label.x, label.baseline);
            var bounds = glyph.getBounds();
            if (bounds.isEmpty()) continue;
            int samples = 0, bright = 0;
            double sum = 0;
            for (int y = bounds.y; y < bounds.y + bounds.height; y++) {
                for (int x = bounds.x; x < bounds.x + bounds.width; x++) {
                    if (!glyph.intersects(x + .22, y + .22, .56, .56)) continue;
                    double background = sceneLuminance(scene, x + .5, y + .5);
                    samples++;
                    sum += background;
                    if (1.05 / (background + .05) < 4.5) bright++;
                }
            }
            boolean needsEdge = samples > 0 && bright * 4 >= samples;
            if (needsEdge) {
                g.setStroke(new BasicStroke(.95f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(new Color(10, 20, 22, 226));
                g.draw(glyph);
            }
            g.setColor(samples > 0 && sum / samples < .10 ? new Color(248, 255, 242) : Color.WHITE);
            g.fill(glyph);
        }
    }

    private static double sceneLuminance(BufferedImage image, double x, double y) {
        int sx = Math.max(0, Math.min(image.getWidth() - 1, (int) (x * image.getWidth() / (double) LW)));
        int sy = Math.max(0, Math.min(image.getHeight() - 1, (int) (y * image.getHeight() / (double) LH)));
        int pixel = image.getRGB(sx, sy);
        return .2126 * linearChannel((pixel >> 16) & 255) + .7152 * linearChannel((pixel >> 8) & 255)
                + .0722 * linearChannel(pixel & 255);
    }

    private static double linearChannel(int value) {
        double srgb = value / 255.0;
        return srgb <= .04045 ? srgb / 12.92 : Math.pow((srgb + .055) / 1.055, 2.4);
    }

    private static Font pickUiFont() {
        return java.util.Arrays.stream(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames())
                .map(n -> new Font(n, Font.PLAIN, 11))
                .filter(f -> f.canDisplayUpTo("格尸壳") == -1)
                .findFirst().orElse(new Font(Font.SANS_SERIF, Font.BOLD, 11));
    }
}
