package mcbot.forge.entity.vision;

import java.awt.image.BufferedImage;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** One scan for moments and one for the nearest owned pixel to each visible centroid.
 * Disconnected silhouettes and holes must never put an anchor in a gap. */
final class ForgeVisionMask {
    @InfoParam(ParamTag.EVIDENCE)
    private final int[] owners;
    private final int width, height;
    @InfoParam(ParamTag.VISIBILITY)
    final int[] counts, anchorX, anchorY, top;

    ForgeVisionMask(@InfoParam(ParamTag.EVIDENCE) int[] pixels, int width, int height, int samples) {
        this.width = width;
        this.height = height;
        owners = pixels;
        counts = new int[samples + 1];
        top = new int[counts.length];
        anchorX = new int[counts.length];
        anchorY = new int[counts.length];
        double[] cx = new double[counts.length], cy = new double[counts.length], best = new double[counts.length];
        for (int i = 0; i < pixels.length; i++) {
            int rgb = pixels[i];
            int id = rgb & 0xffff;
            if (rgb >>> 16 != 0xffad || id > samples) id = 0;
            owners[i] = id;
            if (id == 0) continue;
            int y = height - 1 - i / width;
            cx[id] += i % width;
            cy[id] += y;
            counts[id]++;
            top[id] = y;
        }
        for (int id = 1; id <= samples; id++) {
            if (counts[id] == 0) continue;
            cx[id] /= counts[id];
            cy[id] /= counts[id];
            best[id] = Double.POSITIVE_INFINITY;
        }
        for (int i = 0; i < pixels.length; i++) {
            int id = owners[i];
            if (id == 0) continue;
            int x = i % width, y = height - 1 - i / width;
            double dx = x - cx[id], dy = y - cy[id];
            double distance = dx * dx + dy * dy;
            if (distance >= best[id]) continue;
            anchorX[id] = x;
            anchorY[id] = y;
            best[id] = distance;
        }
    }

    /** Inside edge only, never outline the hidden portion of the body or paint across a wall. */
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    void outline(@InfoParam(ParamTag.EVIDENCE) BufferedImage image, @InfoParam(ParamTag.THREAT) int[] colors) {
        for (int i = 0; i < owners.length; i++) {
            int id = owners[i];
            if (id == 0 || colors[id] == 0) continue;
            int x = i % width;
            if (x == 0 || x == width - 1 || i < width || i >= owners.length - width
                    || owners[i - 1] != id || owners[i + 1] != id
                    || owners[i - width] != id || owners[i + width] != id) {
                image.setRGB(x, height - 1 - i / width, colors[id]);
            }
        }
    }
}
