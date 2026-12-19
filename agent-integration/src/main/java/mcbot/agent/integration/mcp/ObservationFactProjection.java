package mcbot.agent.integration.mcp;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.ToString;
import mcbot.aniruf.perception.survey.domain.ContactView;
import mcbot.aniruf.perception.survey.domain.PerceptionResult;
import mcbot.aniruf.perception.survey.domain.PerceptionResult.VisibleEntityView;
import mcbot.aniruf.perception.survey.domain.PassiveFrame;
import mcbot.aniruf.perception.threat.domain.ThreatResult.Assessment;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.observation.SightWindow;
import mcbot.attention.observation.domain.ObservedContact;
import mcbot.attention.observation.domain.ObservedFrame;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.domain.VisionCaptureMark;

/** Projects already-sampled perception fields; never reads screenshots or renderers. */
public final class ObservationFactProjection {
    private ObservationFactProjection() {}

    @Data
    @AllArgsConstructor
    public static final class Row {
        @InfoParam(ParamTag.STATUS)
        private final ThreatObservationMode mode;
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long sourceTick;
        @InfoParam(ParamTag.TYPE)
        private final String typeKey;
        @InfoParam(ParamTag.REFERENCE)
        private final String referenceId;
        @InfoParam(ParamTag.RISK)
        private final Integer risk;
        @InfoParam(ParamTag.PRIORITY)
        private final Integer vigilance;
        @InfoParam(ParamTag.THREAT)
        private final Boolean hostile;
        @InfoParam(ParamTag.TARGET)
        private final Boolean targetingObserver;
        @InfoParam(ParamTag.LIMITATION)
        private final Boolean rangedReachUnknown;
        @InfoParam(ParamTag.RANGE)
        private final Double meleeReach;
        /** Server intent recheck only; never merged into an earlier observation tick. */
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long intentServerTick;
        @InfoParam({ParamTag.THREAT, ParamTag.CURRENT})
        private final Boolean serverIntentThreat;
        @InfoParam(ParamTag.DISTANCE)
        private final Double distanceBlocks;
        @InfoParam(ParamTag.POSITION)
        private final List<Double> deltaFromEyeWorld;
        @InfoParam(ParamTag.VELOCITY)
        private final List<Double> renderVelocityWorldBlocksPerClientTick;
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long velocitySampleClientTick;
        @InfoParam(ParamTag.STATUS)
        private final String velocityQuality;
        @InfoParam(ParamTag.REFERENCE)
        private final Integer imageId;
        /** Issued for this subject in the current observation. Not copied into the model pack. */
        @ToString.Exclude
        @InfoParam({ParamTag.SUBJECT, ParamTag.IDENTITY})
        private final SubjectKey subject;

        public Row(ThreatObservationMode mode, Long sourceTick, String typeKey, String referenceId,
                Integer risk, Integer vigilance, Boolean hostile, Boolean targeting,
                Boolean rangedReachUnknown, Double meleeReach, Long intentServerTick, Boolean serverIntentThreat) {
            this(mode, sourceTick, typeKey, referenceId, risk, vigilance, hostile, targeting, rangedReachUnknown,
                    meleeReach, intentServerTick, serverIntentThreat, null, null, null, null, null, null, null);
        }
    }

    @Data
    @AllArgsConstructor
    public static final class Snapshot {
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long observationTick;
        @InfoParam(ParamTag.DIMENSION)
        private final String dimension;
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long serverSequenceTick;
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long renderClientWorldTick;
        @InfoParam(ParamTag.SAMPLE_TICK)
        private final Long intentServerWorldTick;
        @InfoParam(ParamTag.EYE)
        private final List<Double> eyeWorldXyz;
        @InfoParam(ParamTag.ORIENTATION)
        private final Double yawDeg;
        @InfoParam(ParamTag.ORIENTATION)
        private final Double pitchDeg;
        @InfoParam(ParamTag.ORIENTATION)
        private final List<Double> viewUnitWorldXyz;
        @InfoParam(ParamTag.COLLECTION)
        private final List<Row> rows;
        @InfoParam(ParamTag.REASON)
        private final String reason;

        public Snapshot(Long observationTick, List<Row> rows) {
            this(observationTick, null, null, observationTick, null, null, null, null, null, rows, null);
        }

        public boolean isEmpty() { return rows.isEmpty(); }
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public static Snapshot withLateRows(@InfoParam(ParamTag.EVIDENCE) Snapshot base,
            @InfoParam(ParamTag.COLLECTION) List<Row> late) {
        if (base == null || late == null || late.isEmpty()) return base;
        var rows = new ArrayList<>(base.getRows());
        rows.addAll(late);
        return new Snapshot(base.getObservationTick(), base.getDimension(), base.getServerSequenceTick(),
                base.getRenderClientWorldTick(), base.getIntentServerWorldTick(), base.getEyeWorldXyz(),
                base.getYawDeg(), base.getPitchDeg(), base.getViewUnitWorldXyz(), List.copyOf(rows), base.getReason());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public static Snapshot fromActive(@InfoParam(ParamTag.RESULT) PerceptionResult result) {
        if (result == null) return empty();
        var header = headerFromActive(result);
        var rows = new ArrayList<Row>();
        var refs = new HashSet<String>();
        Map<String, VisibleEntityView> visibleByRef = result.getVisibleEntities() == null ? Map.of()
                : result.getVisibleEntities().stream()
                        .filter(v -> v.getReferenceId() != null)
                        .collect(Collectors.toMap(VisibleEntityView::getReferenceId, v -> v, (a, b) -> a));
        Long threatTick = result.getThreats() == null ? null : result.getThreats().getSampleTick();
        if (result.getThreats() != null) {
            for (var threat : result.getThreats().getObserved()) {
                var mode = threat.getObservationMode();
                if (mode == null) continue;
                var visible = visibleByRef.get(threat.getReferenceId());
                rows.add(threatRow(mode, threatTick, threat, visible, header.eye()));
                if (threat.getReferenceId() != null) refs.add(threat.getReferenceId());
            }
        }
        if (result.getVisibleEntities() != null) {
            Long visibleTick = result.visionSampleTick();
            for (var visible : result.getVisibleEntities()) {
                var mode = visible.getObservationMode();
                if (mode == null) continue;
                var id = visible.getReferenceId();
                if (id != null && refs.contains(id)) continue;
                rows.add(visibleRow(mode, visibleTick, visible, header.eye()));
            }
        }
        return withRows(header, List.copyOf(rows));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public static Snapshot fromPassive(@InfoParam(ParamTag.EVIDENCE) IdleVision idle,
            @InfoParam(ParamTag.SUBJECT) Object binding,
            @InfoParam(ParamTag.SAMPLE_TICK) Long worldTick) {
        if (idle == null || binding == null) return empty("unbound");
        if (worldTick == null) return empty("missing_request_clock");
        var frames = idle.history.snapshot(binding);
        if (frames.isEmpty()) return empty("binding_mismatch");
        var last = frames.get(frames.size() - 1);
        if (last.getBinding() != binding || last.getWorldTick() == null) return empty("binding_mismatch");
        long elapsed = worldTick - last.getWorldTick();
        if (elapsed < 0 || elapsed > SightWindow.INTERVAL) return empty("stale");
        return fromFrame(last);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public static Snapshot fromFrame(@InfoParam(ParamTag.EVIDENCE) ObservedFrame frame) {
        if (frame == null || frame.getContacts() == null) return empty();
        var rows = new ArrayList<Row>();
        VecCoords eye = frame.getEye() == null ? null
                : VecCoords.of(frame.getEye().x(), frame.getEye().y(), frame.getEye().z());
        for (var entry : frame.getContacts().entrySet()) {
            var contact = entry.getValue();
            var mode = modeFromObserved(contact);
            if (mode == null) continue;
            rows.add(row(mode, frame.getWorldTick(), contact.getType(), null, assessment(contact),
                    contact.getVigilance(), contact.getThreat(), null, contact.getRangedReachUnknown(),
                    contact.getMeleeReach(), null, null, null, delta(eye, contact.getPosition()), null, null,
                    null, null, entry.getKey()));
        }
        return new Snapshot(frame.getTick(), null, frame.getWorldTick(), frame.getTick(), null, xyz(eye),
                null, null, null, List.copyOf(rows), null);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public static Row lateIntentRecheck(@InfoParam(ParamTag.SAMPLE_TICK) long intentServerTick,
            @InfoParam(ParamTag.REFERENCE) VisionCaptureMark mark) {
        return row(ThreatObservationMode.LATE_SERVER_INTENT_RECHECK, null, mark.getTypeKey(), null, null,
                null, null, null, null, null, intentServerTick, mark.getThreat(), null, null, null,
                null, null, mark.getNumber(), null);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public static Snapshot fromPassiveFrame(@InfoParam(ParamTag.EVIDENCE) PassiveFrame frame) {
        if (frame == null || frame.getContacts() == null) return empty();
        var rows = new ArrayList<Row>();
        for (var contact : frame.getContacts()) {
            var mode = contact.getObservationMode();
            if (mode == null) mode = mcbot.aniruf.perception.threat.ThreatObservation.fromContact(contact);
            if (mode == null) continue;
            var assessment = contact.getAssessment();
            var entity = contact.getEntity();
            var subject = entity == null ? null : new SubjectKey(entity.dimensionKey(), entity.uuid(), null);
            rows.add(row(mode, frame.getWorldTick(), contact.getType(), null, assessment,
                    contact.getVigilance(), contact.getHostile(), null,
                    assessment == null ? null : assessment.getRangedReachUnknown(),
                    assessment == null ? null : assessment.getMeleeReach(), null, null,
                    null, delta(frame.getEye(), contact.getPosition()), null, null, null, null, subject));
        }
        return new Snapshot(frame.getTick(), null, frame.getWorldTick(), frame.getTick(), null, xyz(frame.getEye()),
                null, null, null, List.copyOf(rows), null);
    }

    private static Snapshot empty() {
        return empty(null);
    }

    private static Snapshot empty(String reason) {
        return new Snapshot(null, null, null, null, null, null, null, null, null, List.of(), reason);
    }

    private record HeaderContext(Long clientTick, String dimension, Long serverTick, VecCoords eye, Float yaw,
            Float pitch) {}

    private static HeaderContext headerFromActive(PerceptionResult result) {
        String dimension = result.getBody() == null ? null : result.getBody().getDimensionKey();
        Long serverTick = result.getBody() == null ? null : result.getBody().getSampleTick();
        Long clientTick = result.visionSampleTick();
        if (clientTick == null && result.getThreats() != null) clientTick = result.getThreats().getSampleTick();
        var camera = result.visionCamera();
        VecCoords eye = camera == null ? null : camera.eyePosition();
        Float yaw = camera == null ? null : camera.yaw();
        Float pitch = camera == null ? null : camera.pitch();
        if (eye == null && result.getBody() != null && result.getBody().getFeet() != null) {
            var feet = result.getBody().getFeet();
            eye = VecCoords.of(feet.x(), feet.y() + 1.6, feet.z());
        }
        if (yaw == null && result.getBody() != null) yaw = result.getBody().getYaw();
        if (pitch == null && result.getBody() != null) pitch = result.getBody().getPitch();
        return new HeaderContext(clientTick, dimension, serverTick, eye, yaw, pitch);
    }

    private static Snapshot withRows(HeaderContext header, List<Row> rows) {
        return new Snapshot(header.clientTick(), header.dimension(), header.serverTick(), header.clientTick(), null,
                xyz(header.eye()), deg(header.yaw()), deg(header.pitch()), viewUnit(header.yaw(), header.pitch()),
                rows, null);
    }

    private static Row threatRow(ThreatObservationMode mode, Long tick, ContactView.Threat threat,
            VisibleEntityView visible, VecCoords eye) {
        var assessment = threat.getAssessment();
        var velocity = velocitySample(threat.getMeasuredVelocity(), threat.getVelocitySampleClientTick());
        List<Double> delta = xyz(threat.getDeltaFromEye());
        if (delta == null && visible != null) delta = xyz(visible.getDeltaFromEye());
        return row(mode, tick, threat.getTypeKey(), threat.getReferenceId(), assessment, null,
                threat.getHostileToObserver(), threat.getTargetingObserver(), null, null, null, null,
                threat.getDistance(), delta, velocity.vec(), velocity.tick(), velocity.quality(), null, null);
    }

    private static Row visibleRow(ThreatObservationMode mode, Long tick, VisibleEntityView visible, VecCoords eye) {
        var velocity = velocitySample(visible.getMeasuredVelocity(), visible.getVelocitySampleClientTick());
        Assessment assessment = visible.getRisk() == null ? null
                : new Assessment(visible.getRisk(), null, null, null, null, null);
        return row(mode, tick, visible.getTypeKey(), visible.getReferenceId(), assessment, visible.getVigilance(),
                null, null, null, null, null, null, visible.getDistance(), xyz(visible.getDeltaFromEye()),
                velocity.vec(), velocity.tick(), velocity.quality(), null, null);
    }

    private record VelocitySample(List<Double> vec, Long tick, String quality) {
        static VelocitySample none() { return new VelocitySample(null, null, "not_sampled"); }
    }

    private static VelocitySample velocitySample(VecCoords velocity, Long sampleClientTick) {
        if (velocity == null) return VelocitySample.none();
        return new VelocitySample(List.of(velocity.x(), velocity.y(), velocity.z()), sampleClientTick,
                sampleClientTick == null ? "not_sampled" : "sampled");
    }

    private static ThreatObservationMode modeFromObserved(ObservedContact contact) {
        var name = contact.getObservationMode();
        if (name == null) return null;
        try {
            return ThreatObservationMode.valueOf(name);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static Assessment assessment(ObservedContact contact) {
        if (contact.getRisk() == null && contact.getMeleeReach() == null
                && contact.getRangedReachUnknown() == null) return null;
        return new Assessment(contact.getRisk(), null, null, null,
                contact.getMeleeReach(), contact.getRangedReachUnknown());
    }

    private static Row row(ThreatObservationMode mode, Long sourceTick, String typeKey, String referenceId,
            Assessment assessment, Integer vigilance, Boolean hostile, Boolean targeting,
            Boolean rangedReachUnknown, Double meleeReach, Long intentServerTick, Boolean serverIntentThreat,
            Double distanceBlocks, List<Double> deltaFromEye, List<Double> velocity, Long velocitySampleClientTick,
            String velocityQuality, Integer imageId, SubjectKey subject) {
        Integer risk = assessment == null ? null : assessment.getScore();
        if (rangedReachUnknown == null && assessment != null) rangedReachUnknown = assessment.getRangedReachUnknown();
        if (meleeReach == null && assessment != null) meleeReach = assessment.getMeleeReach();
        if (velocityQuality == null) velocityQuality = velocity == null ? "not_sampled" : "sampled";
        return new Row(mode, sourceTick, typeKey, referenceId, risk, vigilance, hostile, targeting,
                rangedReachUnknown, meleeReach, intentServerTick, serverIntentThreat, distanceBlocks, deltaFromEye,
                velocity, velocitySampleClientTick, velocityQuality, imageId, subject);
    }

    private static List<Double> xyz(VecCoords coords) {
        if (coords == null) return null;
        return List.of(coords.x(), coords.y(), coords.z());
    }

    private static List<Double> delta(VecCoords eye, VecCoords target) {
        if (eye == null || target == null) return null;
        return List.of(target.x() - eye.x(), target.y() - eye.y(), target.z() - eye.z());
    }

    private static List<Double> delta(VecCoords eye, mcbot.common.spatial.Vec3d target) {
        if (eye == null || target == null) return null;
        return List.of(target.x() - eye.x(), target.y() - eye.y(), target.z() - eye.z());
    }

    private static Double deg(Float angle) {
        return angle == null ? null : (double) angle;
    }

    private static List<Double> viewUnit(Float yawDeg, Float pitchDeg) {
        if (yawDeg == null || pitchDeg == null) return null;
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        return List.of(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }
}