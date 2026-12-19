package mcbot.attention.visual.encoding;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import mcbot.attention.visual.encoding.domain.VisionLoadoutSnapshot;

final class VisionLoadoutPaint {
    private static final int SLOT = 16;
    private static final Color SLOT_BG = new Color(12, 18, 22, 210);
    private static final Color SLOT_EDGE = new Color(180, 222, 208, 90);
    private static final Color SELECT = new Color(255, 214, 102, 220);
    private static final Color INK = new Color(242, 248, 243);

    private VisionLoadoutPaint() {}

    static void paint(Graphics2D g, VisionLoadoutSnapshot loadout, boolean reference) {
        if (reference || loadout == null) return;
        if (!loadout.paintsHud()) {
            drawGap(g, loadout);
            return;
        }
        drawHotbar(g, loadout);
        drawSide(g, 4, loadout.getSideLeft());
        drawSide(g, VisionSceneConstants.ORDINARY_WIDTH - 4 - SLOT, loadout.getSideRight());
    }

    private static void drawGap(Graphics2D g, VisionLoadoutSnapshot loadout) {
        String text = switch (loadout.getGapStatus() == null ? "" : loadout.getGapStatus()) {
            case "unauthorized" -> "背包未授权";
            case "expired" -> "背包快照过期";
            case "not_sampled" -> "背包未采样";
            default -> "背包不可用";
        };
        if (loadout.getGapReason() != null && !loadout.getGapReason().isBlank()) text += " (" + loadout.getGapReason() + ")";
        g.setFont(g.getFont().deriveFont(Font.BOLD, 8f));
        g.setColor(INK);
        int y = VisionSceneConstants.HOTBAR_BAND_TOP + 10;
        g.drawString(text, 8, y);
    }

    private static void drawHotbar(Graphics2D g, VisionLoadoutSnapshot loadout) {
        int total = SLOT * 9;
        int x0 = (VisionSceneConstants.ORDINARY_WIDTH - total) / 2;
        int y = VisionSceneConstants.HOTBAR_BAND_TOP + 4;
        Integer selected = loadout.getSelectedHotbarSlot();
        for (int i = 0; i < 9; i++) {
            int x = x0 + i * SLOT;
            boolean sel = selected != null && selected == i;
            g.setColor(sel ? SELECT : SLOT_BG);
            g.fillRect(x, y, SLOT, SLOT);
            g.setColor(SLOT_EDGE);
            g.drawRect(x, y, SLOT - 1, SLOT - 1);
            VisionLoadoutSnapshot.Slot slot = hotbarSlot(loadout, i);
            if (slot != null) drawStack(g, slot, x, y, Integer.toString(i));
        }
    }

    private static VisionLoadoutSnapshot.Slot hotbarSlot(VisionLoadoutSnapshot loadout, int index) {
        if (loadout.getHotbar() == null) return null;
        for (var slot : loadout.getHotbar()) if (slot.getNativeSlot() == index) return slot;
        return null;
    }

    private static void drawSide(Graphics2D g, int x, List<VisionLoadoutSnapshot.Slot> slots) {
        if (slots == null || slots.isEmpty()) return;
        int y = 28;
        for (var slot : slots) {
            if (y + SLOT > VisionSceneConstants.HOTBAR_BAND_TOP - 2) break;
            g.setColor(SLOT_BG);
            g.fillRect(x, y, SLOT, SLOT);
            g.setColor(SLOT_EDGE);
            g.drawRect(x, y, SLOT - 1, SLOT - 1);
            drawStack(g, slot, x, y, Integer.toString(slot.getNativeSlot()));
            y += SLOT + 2;
        }
    }

    private static void drawStack(Graphics2D g, VisionLoadoutSnapshot.Slot slot, int x, int y, String slotLabel) {
        if (slot.getIconArgb() != null && slot.getIconArgb().length == SLOT * SLOT) {
            var icon = new BufferedImage(SLOT, SLOT, BufferedImage.TYPE_INT_ARGB);
            icon.setRGB(0, 0, SLOT, SLOT, slot.getIconArgb(), 0, SLOT);
            g.drawImage(icon, x, y, null);
        } else {
            g.setFont(g.getFont().deriveFont(Font.PLAIN, 7f));
            g.setColor(INK);
            String label = slot.getShortLabel() == null ? "?" : slot.getShortLabel();
            if (label.length() > 4) label = label.substring(0, 4);
            g.drawString(label, x + 1, y + 9);
        }
        if (slot.getCount() > 1) {
            g.setFont(g.getFont().deriveFont(Font.BOLD, 7f));
            g.setColor(INK);
            String count = Integer.toString(slot.getCount());
            g.drawString(count, x + SLOT - g.getFontMetrics().stringWidth(count) - 1, y + SLOT - 2);
        }
        g.setFont(g.getFont().deriveFont(Font.PLAIN, 6f));
        g.setColor(new Color(INK.getRed(), INK.getGreen(), INK.getBlue(), 160));
        g.drawString(slotLabel, x + 1, y + 6);
    }
}