package mcbot.attention.visual;

import static mcbot.common.information.enums.ParamTag.*;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.Collection;
import java.util.List;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.spatial.Vec3d;

/** Detached query-worker overlay. Reuse the exact render projection, never the player's camera. */
@RequiredArgsConstructor
public final class ForecastOverlay {
    @InfoParam(METADATA)
    private final int width;
    @InfoParam(METADATA)
    private final int height;
    @InfoParam(METADATA)
    private final float[] matrix;
    @InfoParam({POSITION, EXPECTED})
    private final Map<Point, Point> paths = new LinkedHashMap<>();

    @InfoMethod({MethodTag.VISION, MethodTag.PREDICTION})
    public boolean add(@InfoParam(POSITION) int x, @InfoParam(POSITION) int y,
            @InfoParam(POSITION) Vec3d centerFromEye, @InfoParam(EXPECTED) Vec3d displacement) {
        if (matrix == null || matrix.length != 16 || paths.size() >= 8) return false;
        var start = project(centerFromEye);
        var end = project(centerFromEye.add(displacement));
        if (start == null || end == null || start.distance(x, y) > 48) return false;
        // Anchor at the verified visible pixel rather than an occluded part of the bounding box.
        end.translate(x - start.x, y - start.y);
        var anchor = new Point(x, y);
        if (paths.containsKey(anchor) || end.distance(anchor) < 13 || end.distance(anchor) > width / 3.
                || end.x < 8 || end.x >= width - 8 || end.y < 8 || end.y >= height - 8
                || paths.values().stream().anyMatch(p -> p.distance(end) < 16)) return false;
        paths.put(anchor, end);
        return true;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private Point project(@InfoParam(POSITION) Vec3d point) {
        double w = row(3, point);
        double x = row(0, point) / w, y = row(1, point) / w, z = row(2, point) / w;
        if (!(w > 0 && Math.abs(x) <= 1 && Math.abs(y) <= 1 && Math.abs(z) <= 1)) return null;
        return new Point((int) Math.round((1 + x) * width / 2), (int) Math.round((1 - y) * height / 2));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private double row(int n, @InfoParam(POSITION) Vec3d point) {
        return matrix[n] * point.x() + matrix[n + 4] * point.y() + matrix[n + 8] * point.z() + matrix[n + 12];
    }

    /** Return the original by identity when no prediction could be drawn. */
    @InfoMethod({MethodTag.VISION, MethodTag.PREDICTION})
    public byte[] draw(@InfoParam(EVIDENCE) byte[] original) {
        return draw(original, List.of());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.PREDICTION})
    public byte[] draw(@InfoParam(EVIDENCE) byte[] original, @InfoParam(VISIBILITY) Collection<Rectangle> labels) {
        if (paths.isEmpty()) return original;
        var out = new ByteArrayOutputStream();
        try (var source = new MemoryCacheImageInputStream(new ByteArrayInputStream(original));
                var sink = new MemoryCacheImageOutputStream(out)) {
            var reader = ImageIO.getImageReadersByFormatName("png").next();
            BufferedImage image;
            try {
                reader.setInput(source);
                if (reader.getWidth(0) != width || reader.getHeight(0) != height) return original;
                image = reader.read(0);
            } finally {
                reader.dispose();
            }
            var layer = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            var graphics = layer.createGraphics();
            try {
                graphics.setColor(Color.CYAN);
                graphics.setStroke(new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND,
                        1, new float[]{4, 3}, 0));
                for (var path : paths.entrySet()) {
                    var start = path.getKey();
                    var end = path.getValue();
                    double length = start.distance(end);
                    double dx = (end.x - start.x) / length, dy = (end.y - start.y) / length;
                    if (length > 38) graphics.drawLine(start.x + (int) (30 * dx), start.y + (int) (30 * dy),
                            end.x - (int) (7 * dx), end.y - (int) (7 * dy));
                    graphics.drawOval(end.x - 6, end.y - 6, 12, 12);
                }
                graphics.setComposite(java.awt.AlphaComposite.Clear);
                for (var box : labels) graphics.fill(box);
            } finally {
                graphics.dispose();
            }
            // Preserve existing red threat contours, arrows, labels and white silhouettes.
            for (var path : paths.entrySet()) {
                Point start = path.getKey(), end = path.getValue();
                int ring = 0;
                for (int y = Math.min(start.y, end.y - 7); y <= Math.max(start.y, end.y + 7); y++) {
                    for (int x = Math.min(start.x, end.x - 7); x <= Math.max(start.x, end.x + 7); x++) {
                        if (layer.getRGB(x, y) == 0) continue;
                        int color = image.getRGB(x, y);
                        if (color == Color.RED.getRGB() || color == Color.YELLOW.getRGB()
                                || color == Color.WHITE.getRGB()) continue;
                        image.setRGB(x, y, Color.CYAN.getRGB());
                        if (end.distanceSq(x, y) <= 49) ring++;
                    }
                }
                // Do not announce a prediction in the caption if its ring was obscured.
                if (ring < 16) return original;
            }
            if (!ImageIO.write(image, "png", sink)) return original;
            sink.flush();
            return out.toByteArray();
        } catch (IOException | RuntimeException unavailable) {
            return original;
        }
    }
}
