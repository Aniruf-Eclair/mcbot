package mcbot.attention.visual.encoding;

import static mcbot.common.information.enums.ParamTag.*;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import mcbot.attention.visual.encoding.domain.VisualTarget;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;

/** Draw once on the detached image. Ordinary labels stay attached to a verified column
 * of the silhouette. No remote label slots or leaders that could point to a neighbour. */
public final class VisualEncoding {
    public static final int DEFAULT_OPACITY = 166;
    private final BufferedImage image;
    private final int width, height;
    @InfoParam(VISIBILITY)
    private final int[] owners;
    @InfoParam(METADATA)
    private final float[] projection;
    private final int opacity;
    private final Map<Integer, Rectangle> boxes = new HashMap<>();

    public VisualEncoding(@InfoParam(EVIDENCE) BufferedImage image, @InfoParam(VISIBILITY) int[] owners,
            @InfoParam(METADATA) float[] projection, int opacity) {
        this.image = image;
        width = image.getWidth();
        height = image.getHeight();
        this.owners = owners;
        this.projection = projection;
        this.opacity = opacity;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    public Map<Integer, Rectangle> paint(@InfoParam(COLLECTION) List<VisualTarget> targets) {
        if (targets.isEmpty() || owners.length != width * height) return Map.of();
        int limit = targets.stream().mapToInt(VisualTarget::getNumber).max().orElse(0);
        if (limit <= 0 || limit > 65535) return Map.of();
        var byId = new Label[limit + 1];
        var labels = new ArrayList<Label>();
        for (var target : targets) {
            int x = target.getX(), y = target.getY(), id = target.getNumber();
            if (x < 0 || x >= width || y < 0 || y >= height || id <= 0 || byId[id] != null
                    || owners[y * width + x] != id || target.getCenter() == null) continue;
            var c = target.getCenter();
            double distance = Math.sqrt(c.x() * c.x() + c.y() * c.y() + c.z() * c.z());
            if (!Double.isFinite(distance)) continue;
            String type = target.getChineseType();
            String text = type == null || !type.matches("\\p{IsHan}{1,16}") ? null
                    : id + " " + type + " " + Math.round(distance) + "格";
            var label = new Label(target, Boolean.TRUE.equals(target.getThreat()), text);
            labels.add(label);
            byId[id] = label;
        }
        for (int i = 0; i < owners.length; i++) {
            int id = owners[i];
            if (id <= 0 || id > limit || byId[id] == null) continue;
            var label = byId[id];
            label.pixels++;
            if (!label.danger) continue;
            int x = i % width;
            if (x == 0 || x == width - 1 || i < width || i >= owners.length - width
                    || owners[i - 1] != id || owners[i + 1] != id
                    || owners[i - width] != id || owners[i + width] != id) {
                image.setRGB(x, i / width, Color.RED.getRGB());
            }
        }
        labels.sort(Comparator.comparing((Label l) -> !l.danger).thenComparingInt(l -> -l.pixels));
        var g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(12, Math.min(18, height / 40))));
            for (var label : labels) {
                if (label.pixels < 112 || label.text == null || g.getFont().canDisplayUpTo(label.text) >= 0) continue;
                var box = place(g, label);
                if (box != null) boxes.put(label.target.getNumber(), box);
            }
            for (var label : labels) {
                if (boxes.containsKey(label.target.getNumber())) motion(g, label);
            }
            for (var label : labels) {
                var box = boxes.get(label.target.getNumber());
                if (box != null) text(g, label, box);
            }
        } finally {
            g.dispose();
        }
        return Map.copyOf(boxes);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private Rectangle place(Graphics2D g, @InfoParam(EVIDENCE) Label label) {
        var t = label.target;
        int x = t.getX(), y = t.getY(), id = t.getNumber();
        int top = y, bottom = y;
        while (top > 0 && owners[(top - 1) * width + x] == id) top--;
        while (bottom + 1 < height && owners[(bottom + 1) * width + x] == id) bottom++;
        if (bottom - top < 7) return null;
        var metrics = g.getFontMetrics();
        int w = metrics.stringWidth(label.text) + 6;
        int h = metrics.getAscent() + metrics.getDescent() + 2;
        if (w > width) return null;
        for (int row : new int[]{top - h - 1, bottom + 2, top + 1, bottom - h}) {
            if (row < 0 || row + h > height) continue;
            boolean inside = row >= top && row <= bottom;
            if (inside && (bottom - top < h * 2 || (row <= y && y < row + h))) continue;
            for (int shift : new int[]{0, -w / 5, w / 5}) {
                int left = Math.max(0, Math.min(width - w, x - w / 2 + shift));
                var candidate = new Rectangle(left, row, w, h);
                if (boxes.values().stream().anyMatch(candidate::intersects)) continue;
                if (fits(candidate, id, inside)) return candidate;
            }
        }
        return null;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private boolean fits(@InfoParam(POSITION) Rectangle candidate, @InfoParam(REFERENCE) int id, boolean inside) {
        int own = 0;
        for (int y = candidate.y; y < candidate.y + candidate.height; y++) {
            for (int x = candidate.x; x < candidate.x + candidate.width; x++) {
                int pixel = owners[y * width + x];
                if (pixel == id) own++;
                else if (pixel != 0) return false;
            }
        }
        return !inside || own * 2 >= candidate.width * candidate.height;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private void text(Graphics2D g, @InfoParam(EVIDENCE) Label label, @InfoParam(POSITION) Rectangle box) {
        int x = box.x + 3, y = box.y + g.getFontMetrics().getAscent() + 1;
        int ink = ink(box);
        int shadow = 255 - ink;
        g.setColor(new Color(shadow, shadow, shadow, opacity / 3));
        g.drawString(label.text, x + 1, y + 1);
        g.setColor(new Color(ink, ink, ink, opacity));
        g.drawString(label.text, x, y);
    }

    private int ink(Rectangle box) {
        long sum = 0;
        for (int y = box.y; y < box.y + box.height; y++) {
            for (int x = box.x; x < box.x + box.width; x++) {
                int rgb = image.getRGB(x, y);
                sum += 54 * ((rgb >> 16) & 255) + 183 * ((rgb >> 8) & 255) + 19 * (rgb & 255);
            }
        }
        return sum < 128L * 256 * box.width * box.height ? 255 : 0;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private void motion(Graphics2D g, @InfoParam(EVIDENCE) Label label) {
        var t = label.target;
        var c = t.getCenter();
        var v = t.getVelocity();
        if (projection == null || projection.length != 16 || v == null
                || (v.x() == 0 && v.y() == 0 && v.z() == 0)) return;
        double w = row(3, c) + projection[15], dw = row(3, v);
        if (!(w > 0)) return;
        double dx = width * (row(0, v) * w - (row(0, c) + projection[12]) * dw);
        double dy = -height * (row(1, v) * w - (row(1, c) + projection[13]) * dw);
        double norm = Math.hypot(dx, dy);
        int x = t.getX(), y = t.getY();
        int length = 8, head = 3;
        int ink = ink(new Rectangle(x, y, 1, 1));
        g.setColor(new Color(ink, ink, ink, opacity * 3 / 4));
        g.setStroke(new BasicStroke(1, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (norm < 1e-5) {
            g.drawOval(x - head, y - head, head * 2, head * 2);
            if (dw < 0) g.fillOval(x - 1, y - 1, 3, 3);
            else {
                g.drawLine(x - 2, y - 2, x + 2, y + 2);
                g.drawLine(x - 2, y + 2, x + 2, y - 2);
            }
            return;
        }
        double ux = dx / norm, uy = dy / norm;
        int ex = x + (int) Math.round(ux * length), ey = y + (int) Math.round(uy * length);
        g.drawLine(x, y, ex, ey);
        for (int sign : new int[]{-1, 1}) {
            g.drawLine(ex, ey, ex - (int) Math.round(head * (ux + sign * uy * .6)),
                    ey - (int) Math.round(head * (uy - sign * ux * .6)));
        }
    }

    private double row(int i, VecCoords v) {
        return projection[i] * v.x() + projection[i + 4] * v.y() + projection[i + 8] * v.z();
    }

    @RequiredArgsConstructor
    private static final class Label {
        @InfoParam(EVIDENCE)
        final VisualTarget target;
        @InfoParam(THREAT)
        final boolean danger;
        @InfoParam(REFERENCE)
        final String text;
        @InfoParam(VISIBILITY)
        int pixels;
    }
}
