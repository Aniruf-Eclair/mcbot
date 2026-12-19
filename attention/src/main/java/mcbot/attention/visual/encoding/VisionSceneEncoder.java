package mcbot.attention.visual.encoding;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Map;
import mcbot.attention.visual.encoding.domain.VisionSceneFrame;
import mcbot.attention.visual.encoding.domain.VisionSceneGroup;
import mcbot.attention.visual.encoding.domain.VisionSceneMark;
import mcbot.common.domain.VecCoords;

public final class VisionSceneEncoder {
    private VisionSceneEncoder() {}

    public static Map<Integer, Rectangle> paint(BufferedImage image, int[] owners, VisionSceneFrame frame) {
        if (image == null || frame == null || frame.getMarks() == null) return Map.of();
        var selection = VisionSceneGroups.selectIndividuals(frame.getMarks(), frame.getEyeWorld());
        return VisionScenePaint.paint(image, owners, frame, selection);
    }

    public static VisionSceneFrame sceneFromCapture(long tick, float yaw, float pitch, VecCoords eye, float[] clip,
            List<VisionSceneMark> marks, VisionLayoutKind layout) {
        return sceneFromCapture(tick, yaw, pitch, eye, clip, marks, layout, null, List.of());
    }

    public static VisionSceneFrame sceneFromCapture(long tick, float yaw, float pitch, VecCoords eye, float[] clip,
            List<VisionSceneMark> marks, VisionLayoutKind layout,
            mcbot.attention.visual.encoding.domain.VisionLoadoutSnapshot loadout) {
        return sceneFromCapture(tick, yaw, pitch, eye, clip, marks, layout, loadout, List.of());
    }

    public static VisionSceneFrame sceneFromCapture(long tick, float yaw, float pitch, VecCoords eye, float[] clip,
            List<VisionSceneMark> marks, VisionLayoutKind layout,
            mcbot.attention.visual.encoding.domain.VisionLoadoutSnapshot loadout, List<VisionSceneGroup> groups) {
        VecCoords view = eye == null ? null : VisionScenePaint.viewUnitFromDegrees(yaw, pitch);
        var detachedGroups = groups == null ? List.<VisionSceneGroup>of() : List.copyOf(groups);
        return new VisionSceneFrame(tick, yaw, pitch, eye, view, clip, marks, detachedGroups, layout, loadout);
    }

    public static List<VisionScenePaint.RadarPick> radarCandidates(byte[] weights, List<Rectangle> labels,
            List<Rectangle> arrows) {
        return VisionScenePaint.radarCandidatesPublic(weights, labels, arrows);
    }
}