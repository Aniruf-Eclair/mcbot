package mcbot.forge.entity.vision;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.domain.VisionCaptureMark;

/** Reserve anchor pixels before placing labels. Omit an unreadable number rather than stack it. */
@RequiredArgsConstructor
final class ForgeVisionLabels {
    private static final int HEIGHT = 16;
    private final int width, height;
    private final BitSet occupied = new BitSet();
    private final List<Rectangle> boxes = new ArrayList<>();

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    void reserve(@InfoParam(ParamTag.POSITION) int x, @InfoParam(ParamTag.POSITION) int y) {
        occupied.set(y * width + x);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    boolean place(Graphics2D g, @InfoParam(ParamTag.REFERENCE) int number,
            @InfoParam(ParamTag.POSITION) int x, @InfoParam(ParamTag.POSITION) int y, @InfoParam(ParamTag.POSITION) int top) {
        int w = g.getFontMetrics().stringWidth(Integer.toString(number)) + 6;
        if (w > width || HEIGHT > height) return false;
        for (int ring = 0; ring < 5; ring++) {
            for (int sign = -1; sign <= 1; sign += 2) {
                int cy = sign < 0 ? top - HEIGHT - 4 - ring * (HEIGHT + 2) : y + 9 + ring * (HEIGHT + 2);
                if (cy < 0 || cy + HEIGHT > height) continue;
                for (int j = 0; j < 7; j++) {
                    int dx = (j % 2 == 0 ? 1 : -1) * ((j + 1) / 2) * (w + 3);
                    int left = Math.max(0, Math.min(width - w, x + dx - w / 2));
                    if (!free(left, cy, w)) continue;
                    for (int row = cy; row < cy + HEIGHT; row++) {
                        int start = row * width + left;
                        occupied.set(start, start + w);
                    }
                    boxes.add(new Rectangle(left, cy, w, HEIGHT));
                    return true;
                }
            }
        }
        return false;
    }

    private boolean free(int x, int y, int w) {
        int first = Math.max(0, x - 2), end = Math.min(width, x + w + 2);
        for (int row = Math.max(0, y - 2); row < Math.min(height, y + HEIGHT + 2); row++) {
            int start = row * width + first;
            int hit = occupied.nextSetBit(start);
            if (hit >= 0 && hit < row * width + end) return false;
        }
        return true;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    void leader(Graphics2D g, @InfoParam(ParamTag.EVIDENCE) VisionCaptureMark mark) {
        var rect = boxes.get(mark.getNumber() - 1);
        int x = mark.getPixelX(), y = mark.getPixelY();
        int endX = rect.x + rect.width / 2, endY = rect.y > y ? rect.y : rect.y + HEIGHT - 1;
        for (int pass = 0; pass < 2; pass++) {
            g.setColor(pass == 0 ? Color.BLACK : Boolean.TRUE.equals(mark.getThreat()) ? Color.RED : Color.WHITE);
            g.setStroke(new BasicStroke(pass == 0 ? 3 : 1));
            g.drawLine(x, y, endX, endY);
        }
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    void label(Graphics2D g, @InfoParam(ParamTag.EVIDENCE) VisionCaptureMark mark) {
        var rect = boxes.get(mark.getNumber() - 1);
        g.setColor(Boolean.TRUE.equals(mark.getThreat()) ? new Color(196, 0, 0) : Color.BLACK);
        g.fill(rect);
        g.setColor(Color.WHITE);
        g.drawString(mark.getNumber().toString(), rect.x + 3, rect.y + 12);
    }
}
