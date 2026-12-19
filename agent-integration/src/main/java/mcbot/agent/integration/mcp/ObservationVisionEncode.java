package mcbot.agent.integration.mcp;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.observation.domain.PassiveVisualFocus;
import mcbot.attention.observation.enums.PassiveVisualReason;
import mcbot.attention.visual.encoding.VisionLayoutKind;
import mcbot.attention.visual.encoding.VisionSceneConstants;
import mcbot.attention.visual.encoding.VisionSceneEncoder;
import mcbot.attention.visual.encoding.VisionSceneGroups;
import mcbot.attention.visual.encoding.domain.VisionSceneFrame;
import mcbot.attention.visual.encoding.domain.VisionSceneGroup;
import mcbot.attention.visual.encoding.domain.VisionSceneMark;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.entity.vision.VisionDeliverLayout;
import mcbot.platform.api.entity.vision.domain.VisionCaptureMark;
import mcbot.platform.api.entity.vision.domain.VisionCaptureResult;

public final class ObservationVisionEncode {
    private ObservationVisionEncode() {}

    public static Map<Integer, Rectangle> paintScene(BufferedImage image, int[] owners, VisionCaptureResult frame,
            VisionLayoutKind layout) {
        if (frame == null) return Map.of();
        return VisionSceneEncoder.paint(image, owners, toSceneFrame(frame, layout));
    }

    public static Map<Integer, Rectangle> paintScene(BufferedImage image, int[] owners, long tick, float yaw,
            float pitch, VecCoords eye, float[] clip, List<VisionCaptureMark> marks, VisionDeliverLayout layout) {
        return paintScene(image, owners, tick, yaw, pitch, eye, clip, marks, layout, null, Set.of());
    }

    public static Map<Integer, Rectangle> paintScene(BufferedImage image, int[] owners, long tick, float yaw,
            float pitch, VecCoords eye, float[] clip, List<VisionCaptureMark> marks, VisionDeliverLayout layout,
            mcbot.platform.api.entity.vision.domain.VisionInventoryOverlay overlay) {
        return paintScene(image, owners, tick, yaw, pitch, eye, clip, marks, layout, overlay, Set.of());
    }

    public static Map<Integer, Rectangle> paintScene(BufferedImage image, int[] owners, long tick, float yaw,
            float pitch, VecCoords eye, float[] clip, List<VisionCaptureMark> marks, VisionDeliverLayout layout,
            mcbot.platform.api.entity.vision.domain.VisionInventoryOverlay overlay, Set<Integer> highAttentionNumbers) {
        return paintScene(image, owners, tick, yaw, pitch, eye, clip, marks, layout, overlay, highAttentionNumbers,
                Set.of());
    }

    public static Map<Integer, Rectangle> paintScene(BufferedImage image, int[] owners, long tick, float yaw,
            float pitch, VecCoords eye, float[] clip, List<VisionCaptureMark> marks, VisionDeliverLayout layout,
            mcbot.platform.api.entity.vision.domain.VisionInventoryOverlay overlay, Set<Integer> highAttentionNumbers,
            Set<SubjectKey> highAttentionSubjects) {
        if (marks == null) return Map.of();
        return VisionSceneEncoder.paint(image, owners, sceneFromDetached(tick, yaw, pitch, eye, clip, marks, layout,
                overlay, highAttentionNumbers, highAttentionSubjects));
    }

    public static Set<Integer> highAttentionNumbers(List<VisionCaptureMark> marks,
            List<PassiveVisualFocus> focuses) {
        if (marks == null || focuses == null || focuses.isEmpty()) return Set.of();
        Set<Integer> out = new HashSet<>();
        for (var focus : focuses) {
            if (focus.getReason() == PassiveVisualReason.THREAT) continue;
            SubjectKey key = focus.getSubject();
            for (var mark : marks) {
                if (mark.getNumber() == null || mark.getEntity() == null) continue;
                if (key.getDimension().equals(mark.getEntity().dimensionKey())
                        && key.getIdentity().equals(mark.getEntity().uuid())) {
                    out.add(mark.getNumber());
                }
            }
        }
        return Set.copyOf(out);
    }

    private static VisionSceneFrame sceneFromDetached(long tick, float yaw, float pitch, VecCoords eye, float[] clip,
            List<VisionCaptureMark> marks, VisionDeliverLayout layout,
            mcbot.platform.api.entity.vision.domain.VisionInventoryOverlay overlay, Set<Integer> highAttentionNumbers,
            Set<SubjectKey> highAttentionSubjects) {
        var high = new HashSet<Integer>();
        if (highAttentionNumbers != null) high.addAll(highAttentionNumbers);
        if (highAttentionSubjects != null) {
            for (var mark : marks) {
                if (mark.getNumber() == null || mark.getEntity() == null) continue;
                for (SubjectKey key : highAttentionSubjects) {
                    if (key.getDimension().equals(mark.getEntity().dimensionKey())
                            && key.getIdentity().equals(mark.getEntity().uuid())) {
                        high.add(mark.getNumber());
                    }
                }
            }
        }
        var sceneMarks = new ArrayList<VisionSceneMark>();
        for (VisionCaptureMark mark : marks) sceneMarks.add(toSceneMark(mark, high));
        var individuals = VisionSceneGroups.selectIndividuals(sceneMarks, eye == null ? VecCoords.of(0, 0, 0) : eye);
        Set<Integer> labeled = new HashSet<>();
        individuals.individuals().forEach(m -> labeled.add(m.getNumber()));
        List<VisionSceneGroup> groups = ObservationVisionClusters.clusterCaptureMarks(marks, labeled);
        return VisionSceneEncoder.sceneFromCapture(tick, yaw, pitch, eye, clip, sceneMarks, toKind(layout),
                ObservationLoadoutProjection.toPaintSnapshot(overlay), groups);
    }

    private static VisionLayoutKind toKind(VisionDeliverLayout layout) {
        return layout == VisionDeliverLayout.HIGH_THREAT_REFERENCE ? VisionLayoutKind.HIGH_THREAT_REFERENCE
                : VisionLayoutKind.ORDINARY_HEAD_MOTION;
    }

    private static VisionSceneMark toSceneMark(VisionCaptureMark mark, Set<Integer> highAttentionNumbers) {
        var world = mark.getRenderedCenter();
        if (world == null) world = VecCoords.of(0, 0, 0);
        int pixels = mark.getVisiblePixels() == null ? 0 : mark.getVisiblePixels();
        boolean high = Boolean.TRUE.equals(mark.getThreat())
                || mark.getNumber() != null && highAttentionNumbers.contains(mark.getNumber());
        return new VisionSceneMark(mark.getNumber(), mark.getPixelX(), mark.getPixelY(),
                Boolean.TRUE.equals(mark.getThreat()), mark.getChineseType(), world, mark.getVelocity(), pixels, high);
    }

    public static VisionSceneFrame toSceneFrame(VisionCaptureResult frame, VisionLayoutKind layout) {
        long tick = frame.getClientGameTime() == null ? 0 : frame.getClientGameTime();
        var marks = new ArrayList<VisionSceneMark>();
        if (frame.getMarks() != null) {
            for (VisionCaptureMark mark : frame.getMarks()) marks.add(toSceneMark(mark, Set.of()));
        }
        var individuals = VisionSceneGroups.selectIndividuals(marks,
                frame.getEye() == null ? VecCoords.of(0, 0, 0) : frame.getEye());
        Set<Integer> labeled = new HashSet<>();
        individuals.individuals().forEach(m -> labeled.add(m.getNumber()));
        List<VisionSceneGroup> groups = frame.getMarks() == null ? List.of()
                : ObservationVisionClusters.clusterCaptureMarks(frame.getMarks(), labeled);
        return VisionSceneEncoder.sceneFromCapture(tick, frame.getYaw() == null ? 0 : frame.getYaw(),
                frame.getPitch() == null ? 0 : frame.getPitch(), frame.getEye(), frame.getWorldToClip(), marks,
                layout, null, groups);
    }

    public static int ordinaryDeliverWidth() { return VisionSceneConstants.ORDINARY_WIDTH; }
    public static int ordinaryDeliverHeight() { return VisionSceneConstants.ORDINARY_HEIGHT; }
    public static int referenceDeliverWidth() { return VisionSceneConstants.REFERENCE_WIDTH; }
    public static int referenceDeliverHeight() { return VisionSceneConstants.REFERENCE_HEIGHT; }
}