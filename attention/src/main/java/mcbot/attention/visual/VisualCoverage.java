package mcbot.attention.visual;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import mcbot.attention.information.domain.Appearance;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.information.domain.VisualSample;
import mcbot.attention.visual.domain.PixelEvidence;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** One question. Only shorten a row that the current image can express without hiding a change. */
public final class VisualCoverage {
    private static final int MIN_PIXELS = 64;
    private static final int MAX_CLOCK_SKEW = 4;
    private Map<SubjectKey, Appearance> prior = Map.of();
    private final Set<SubjectKey> changed = new HashSet<>();
    @InfoParam({ParamTag.SUBJECT, ParamTag.SAMPLE_TICK})
    private final Map<SubjectKey, Long> reported = new HashMap<>();
    private Object binding;
    private long tick = -1;

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    public void observed(@InfoParam(ParamTag.EVIDENCE) VisualSample sample) {
        if (sample == null) return;
        if (binding != sample.getBinding()) {
            binding = sample.getBinding();
            tick = -1;
            prior = Map.of();
            reported.clear();
        }
        reported.keySet().retainAll(sample.getReferences().keySet());
        if (sample.getTick() != tick) changed.clear();
        if (tick >= 0) {
            sample.getOrdinary().forEach((subject, appearance) -> {
                if (!appearance.equals(prior.get(subject))) changed.add(subject);
            });
        }
        tick = sample.getTick();
        prior = sample.getOrdinary();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    public boolean newChange(@InfoParam(ParamTag.SUBJECT) SubjectKey subject,
            @InfoParam(ParamTag.SAMPLE_TICK) long worldTick) {
        if (reported.getOrDefault(subject, -1L) >= worldTick) return false;
        reported.put(subject, worldTick);
        return true;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    public static boolean reliable(@InfoParam(ParamTag.VISIBILITY) PixelEvidence pixels) {
        // Whole-frame caps describe omitted rows. This mark has its own visible-pixel and timing evidence.
        return pixels.getVisiblePixels() != null
                && pixels.getVisiblePixels() >= MIN_PIXELS && pixels.getType() != null && !pixels.getType().isBlank()
                && pixels.getThreat() != null && pixels.getThreatTick() != null && pixels.getThreatTick() >= 0
                && Math.abs(pixels.getThreatTick() - pixels.getFrameTick()) <= MAX_CLOCK_SKEW
                && Math.abs(pixels.getFrameTick() - pixels.getObservationWorldTick()) <= MAX_CLOCK_SKEW;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    public boolean covers(@InfoParam(ParamTag.EVIDENCE) VisualSample sample,
            @InfoParam(ParamTag.VISIBILITY) PixelEvidence pixels) {
        if (sample.getBinding() != binding || sample.getTick() != tick || changed.contains(pixels.getSubject())
                || !reliable(pixels) || pixels.getThreat()) return false;
        var row = sample.getOrdinary().get(pixels.getSubject());
        if (row == null) return false;
        String type = row.getCategory().getType();
        return type == null || type.equals(pixels.getType());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    public static boolean aligned(@InfoParam(ParamTag.EVIDENCE) VisualSample sample,
            @InfoParam(ParamTag.EYE) VecCoords eye, @InfoParam(ParamTag.YAW) Float yaw,
            @InfoParam(ParamTag.PITCH) Float pitch) {
        return aligned(eye, yaw, pitch, sample.getEye(), sample.getYaw(), sample.getPitch());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    public static boolean aligned(@InfoParam(ParamTag.EYE) VecCoords eye, @InfoParam(ParamTag.YAW) Float yaw,
            @InfoParam(ParamTag.PITCH) Float pitch, @InfoParam(ParamTag.ORIGIN) VecCoords origin,
            @InfoParam(ParamTag.YAW) Float originYaw, @InfoParam(ParamTag.PITCH) Float originPitch) {
        if (eye == null || yaw == null || pitch == null || origin == null || originYaw == null || originPitch == null)
            return false;
        double dx = eye.x() - origin.x(), dy = eye.y() - origin.y(), dz = eye.z() - origin.z();
        return dx * dx + dy * dy + dz * dz <= 1.0
                && Math.abs(Math.IEEEremainder(yaw - originYaw, 360)) <= 8
                && Math.abs(pitch - originPitch) <= 8;
    }
}
