package mcbot.forge.entity.vision;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import lombok.RequiredArgsConstructor;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.VisionDeliverLayout;
import mcbot.platform.api.entity.vision.constant.VisionLimits;
import mcbot.platform.api.entity.vision.domain.VisionCaptureMark;
import mcbot.platform.api.entity.vision.domain.VisionCaptureParam;
import mcbot.platform.api.entity.vision.domain.VisionCaptureResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** No live world or GL references. Framebuffer attachments use bottom-up coordinates. */
final class ForgeVisionImage {
    @InfoParam(ParamTag.GOAL)
    private final VisionCaptureParam param;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final long tick;
    @InfoParam(ParamTag.EYE)
    private final Vec3 eye;
    @InfoParam(ParamTag.ORIENTATION)
    private final float yaw, pitch;
    private final Matrix4f clip, inverse;
    @InfoParam(ParamTag.COLLECTION)
    private final List<Sample> samples = new ArrayList<>();
    @InfoParam(ParamTag.TRUNCATED)
    private boolean truncated;
    private final int width, height;
    @InfoParam(ParamTag.EVIDENCE)
    final int[] color;
    @InfoParam(ParamTag.EVIDENCE)
    float[] depth;
    @InfoParam(ParamTag.EVIDENCE)
    int[] ids;

    ForgeVisionImage(@InfoParam(ParamTag.GOAL) VisionCaptureParam param, @InfoParam(ParamTag.SAMPLE_TICK) long tick,
            @InfoParam(ParamTag.EYE) Vec3 eye, @InfoParam(ParamTag.YAW) float yaw, @InfoParam(ParamTag.PITCH) float pitch,
            Matrix4f clip) {
        this.param = param;
        this.tick = tick;
        this.eye = eye;
        this.yaw = yaw;
        this.pitch = pitch;
        this.clip = clip;
        inverse = new Matrix4f(clip).invert();
        width = param.getWidth();
        height = param.getHeight();
        color = new int[width * height];
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    int sample(@InfoParam(ParamTag.SUBJECT) EntityRef entity, @InfoParam(ParamTag.TYPE) String type,
            @InfoParam(ParamTag.AREA) AABB box, @InfoParam(ParamTag.VELOCITY) Vec3 velocity) {
        if (samples.size() >= VisionLimits.MAX_ENTITY_CANDIDATES) {
            truncated = true;
            return 0;
        }
        samples.add(new Sample(entity, type, box, velocity));
        return samples.size();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    VisionCaptureResult encode() {
        return encode(visible -> ForgeVisionThreats.UNKNOWN);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    VisionCaptureResult encode(Function<List<EntityRef>, ForgeVisionThreats> check) {
        return encode(check, Map.of());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    VisionCaptureResult encode(Function<List<EntityRef>, ForgeVisionThreats> check,
            @InfoParam(ParamTag.TYPE) Map<String, String> names) {
        var pristine = copyFrame();
        var mask = ids == null ? null : new ForgeVisionMask(ids, width, height, samples.size());
        var labels = new ForgeVisionLabels(width, height);
        var painter = param.getPainter();
        boolean customPaint = painter != null;
        var visible = new ArrayList<Integer>();
        for (int i = 0; i < samples.size(); i++) {
            var sample = samples.get(i);
            int id = i + 1;
            if (mask == null) {
                if (!approximate(sample)) continue;
                sample.top = sample.y - 3;
            } else {
                if (mask.counts[id] == 0) continue;
                sample.x = mask.anchorX[id];
                sample.y = mask.anchorY[id];
                sample.top = mask.top[id];
            }
            visible.add(id);
            if (!customPaint) labels.reserve(sample.x, sample.y);
        }
        var intent = check.apply(visible.stream().map(id -> samples.get(id - 1).entity).toList());
        visible.sort(Comparator.comparing(id -> !Boolean.TRUE.equals(
                intent.threats.get(samples.get(id - 1).entity))));
        int[] colors = new int[samples.size() + 1];
        List<VisionCaptureMark> marks = new ArrayList<>();
        List<Vec3> centers = new ArrayList<>();
        int[] numbers = customPaint && mask != null ? new int[colors.length] : null;
        Map<Integer, Rectangle> bounds = null;
        byte[] pngBytes;
        byte[] referencePng = null;
        int outWidth = width;
        int outHeight = height;
        if (customPaint) {
            for (int id : visible) {
                var sample = samples.get(id - 1);
                Boolean threat = intent.threats.get(sample.entity);
                if (Boolean.TRUE.equals(threat)) colors[id] = Color.RED.getRGB();
                int number = marks.size() + 1;
                if (number > VisionLimits.MAX_ENTITY_HITS) {
                    truncated = true;
                    continue;
                }
                var mark = new VisionCaptureMark(number, sample.entity, sample.type, sample.x, sample.y,
                        coords(sample.velocity));
                if (mask != null) {
                    numbers[id] = number;
                    mark.setVisiblePixels(mask.counts[id]);
                    var center = sample.box.getCenter().add(eye);
                    mark.setRenderedCenter(coords(center));
                    mark.setRenderedOrigin(new VecCoords(center.x, sample.box.minY + eye.y, center.z));
                }
                mark.setChineseType(names.get(sample.type));
                mark.setThreat(threat);
                marks.add(mark);
            }
            int[] owners = owners(mask, numbers);
            float[] clipMatrix = clip.get(new float[16]);
            VecCoords eyeCoords = coords(eye);
            List<VisionCaptureMark> frozen = List.copyOf(marks);
            int deliverW = param.getDeliverWidth() == null ? width : param.getDeliverWidth();
            int deliverH = param.getDeliverHeight() == null ? height : param.getDeliverHeight();
            outWidth = deliverW;
            outHeight = deliverH;
            BufferedImage ordinary = copyFrame();
            try {
                bounds = painter.paint(ordinary, owners, frozen, eyeCoords, clipMatrix, tick, yaw, pitch,
                        VisionDeliverLayout.ORDINARY_HEAD_MOTION);
            } catch (RuntimeException paintFailed) {
                ordinary = copyFrame();
                bounds = Map.of();
            }
            pngBytes = encodePng(scale(ordinary, deliverW, deliverH));
            if (param.getReferenceDeliverWidth() != null && param.getReferenceDeliverHeight() != null) {
                BufferedImage reference = copyFrame();
                try {
                    painter.paint(reference, owners, frozen, eyeCoords, clipMatrix, tick, yaw, pitch,
                            VisionDeliverLayout.HIGH_THREAT_REFERENCE);
                } catch (RuntimeException paintFailed) {
                    reference = copyFrame();
                }
                referencePng = encodePng(scale(reference, param.getReferenceDeliverWidth(),
                        param.getReferenceDeliverHeight()));
            }
        } else {
            Graphics2D canvas = pristine.createGraphics();
            try {
                canvas.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                for (int id : visible) {
                    var sample = samples.get(id - 1);
                    Boolean threat = intent.threats.get(sample.entity);
                    if (Boolean.TRUE.equals(threat)) colors[id] = Color.RED.getRGB();
                    int number = marks.size() + 1;
                    if (number > VisionLimits.MAX_ENTITY_HITS
                            || !labels.place(canvas, number, sample.x, sample.y, sample.top)) {
                        truncated = true;
                        continue;
                    }
                    var mark = new VisionCaptureMark(number, sample.entity, sample.type, sample.x, sample.y,
                            coords(sample.velocity));
                    if (mask != null) {
                        mark.setVisiblePixels(mask.counts[id]);
                        var center = sample.box.getCenter().add(eye);
                        mark.setRenderedCenter(coords(center));
                        mark.setRenderedOrigin(new VecCoords(center.x, sample.box.minY + eye.y, center.z));
                        if (colors[id] == 0) colors[id] = Color.WHITE.getRGB();
                    }
                    mark.setChineseType(names.get(sample.type));
                    mark.setThreat(threat);
                    marks.add(mark);
                    centers.add(sample.box.getCenter());
                }
                if (mask != null) mask.outline(pristine, colors);
                for (var mark : marks) labels.leader(canvas, mark);
                for (int i = 0; i < marks.size(); i++) draw(canvas, marks.get(i), centers.get(i));
                for (var mark : marks) labels.label(canvas, mark);
            } finally {
                canvas.dispose();
            }
            pngBytes = encodePng(pristine);
        }
        var result = new VisionCaptureResult(param.getObserver(), tick, coords(eye), yaw, pitch, outWidth, outHeight,
                pngBytes, List.copyOf(marks), truncated);
        if (bounds != null) result.setLabelBounds(Map.copyOf(bounds));
        result.setReferencePng(referencePng);
        result.setThreatGameTime(intent.gameTime);
        result.setWorldToClip(clip.get(new float[16]));
        return result;
    }

    private BufferedImage copyFrame() {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, width, height, color, (height - 1) * width, -width);
        return image;
    }

    private int[] owners(ForgeVisionMask mask, int[] numbers) {
        int[] owners = new int[color.length];
        if (mask == null || numbers == null) return owners;
        for (int y = 0; y < height; y++) {
            int source = (height - 1 - y) * width;
            for (int x = 0; x < width; x++) owners[y * width + x] = numbers[ids[source + x]];
        }
        return owners;
    }

    private static BufferedImage scale(BufferedImage source, int targetWidth, int targetHeight) {
        if (source.getWidth() == targetWidth && source.getHeight() == targetHeight) return source;
        var scaled = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scaled.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(source, 0, 0, targetWidth, targetHeight, null);
        } finally {
            g.dispose();
        }
        return scaled;
    }

    private static byte[] encodePng(BufferedImage image) {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        try (var sink = new MemoryCacheImageOutputStream(png)) {
            if (!ImageIO.write(image, "png", sink)) throw ForgeException.invalidState("PNG encoder unavailable");
        } catch (IOException e) {
            throw ForgeException.invalidState("Could not encode screenshot", e);
        }
        return png.toByteArray();
    }

    // Project the centre first, then an inset grid for partially visible silhouettes. Unproject the
    // actual nearest depth at that pixel. Occluders in front and scenery behind both reject a mark.
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private boolean approximate(@InfoParam(ParamTag.EVIDENCE) Sample sample) {
        var box = sample.box;
        Vec3 center = box.getCenter();
        Vector3f surface = new Vector3f();
        for (int i = 0; i < 27; i++) {
            float x = (float) (center.x + offset(i) * box.getXsize());
            float y = (float) (center.y + offset(i / 3) * box.getYsize());
            float z = (float) (center.z + offset(i / 9) * box.getZsize());
            Vector4f p = clip.transform(new Vector4f(x, y, z, 1));
            if (p.w <= 0 || Math.abs(p.z) > p.w || Math.abs(p.x) > p.w || Math.abs(p.y) > p.w) continue;
            int px = (int) ((p.x / p.w + 1) * 0.5f * width);
            int py = (int) ((p.y / p.w + 1) * 0.5f * height);
            if (px >= width || py >= height) continue;
            float d = depth[py * width + px];
            if (!(d > 0 && d < 1)) continue;
            surface.set((px + 0.5f) * 2 / width - 1, (py + 0.5f) * 2 / height - 1, d * 2 - 1);
            inverse.transformProject(surface);
            if (box.contains(surface.x, surface.y, surface.z)) {
                sample.x = px;
                sample.y = height - 1 - py;
                return true;
            }
        }
        return false;
    }

    private static double offset(int i) {
        return switch (i % 3) {
            case 1 -> -0.32;
            case 2 -> 0.32;
            default -> 0;
        };
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private void draw(Graphics2D g, @InfoParam(ParamTag.EVIDENCE) VisionCaptureMark mark,
            @InfoParam(ParamTag.POSITION) Vec3 center) {
        int x = mark.getPixelX(), y = mark.getPixelY();
        var v = mark.getVelocity();
        // Perspective derivative at the current point. Do not extrapolate an entity position.
        var point = clip.transform(new Vector4f((float) center.x, (float) center.y, (float) center.z, 1));
        var delta = clip.transform(new Vector4f((float) v.x(), (float) v.y(), (float) v.z(), 0));
        double dx = width * (delta.x * point.w - point.x * delta.w);
        double dy = -height * (delta.y * point.w - point.y * delta.w);
        double norm = Math.hypot(dx, dy);
        int length = Math.max(8, Math.min(28, Math.min(width, height) / 12));
        if (v.x() != 0 || v.y() != 0 || v.z() != 0) {
            for (int pass = 0; pass < 2; pass++) {
                g.setColor(pass == 0 ? Color.BLACK : Boolean.TRUE.equals(mark.getThreat()) ? Color.RED : Color.YELLOW);
                g.setStroke(new BasicStroke(pass == 0 ? 4 : 2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                if (norm < 1e-5) {
                    // Motion straight along the view ray: a dot comes out of the screen, a cross goes in.
                    g.drawOval(x - 6, y - 6, 12, 12);
                    if (delta.w < 0) g.fillOval(x - 2, y - 2, 4, 4);
                    else {
                        g.drawLine(x - 3, y - 3, x + 3, y + 3);
                        g.drawLine(x - 3, y + 3, x + 3, y - 3);
                    }
                } else {
                    double ux = dx / norm, uy = dy / norm;
                    int endX = x + (int) Math.round(ux * length);
                    int endY = y + (int) Math.round(uy * length);
                    g.drawLine(x, y, endX, endY);
                    for (int side = -1; side <= 1; side += 2) {
                        g.drawLine(endX, endY, endX - (int) Math.round(ux * 5 + side * uy * 3),
                                endY - (int) Math.round(uy * 5 - side * ux * 3));
                    }
                }
            }
        }
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static VecCoords coords(@InfoParam(ParamTag.DETAIL) Vec3 vector) {
        return new VecCoords(vector.x, vector.y, vector.z);
    }

    @RequiredArgsConstructor
    private static final class Sample {
        @InfoParam(ParamTag.REFERENCE)
        final EntityRef entity;
        @InfoParam(ParamTag.TYPE)
        final String type;
        @InfoParam(ParamTag.AREA)
        final AABB box;
        @InfoParam(ParamTag.VELOCITY)
        final Vec3 velocity;
        @InfoParam(ParamTag.POSITION)
        int x, y, top;
    }
}
