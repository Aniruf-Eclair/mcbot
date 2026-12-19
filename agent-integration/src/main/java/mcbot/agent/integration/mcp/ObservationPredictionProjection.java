package mcbot.agent.integration.mcp;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import mcbot.agent.context.domain.StructuredObservationPack.PredictionSection;
import mcbot.agent.context.domain.StructuredObservationPack.SubjectForecast;
import mcbot.attention.algorithm.spatial.MotionForecast;
import mcbot.attention.algorithm.spatial.domain.ForecastAvailability;
import mcbot.attention.algorithm.spatial.domain.SubjectKinematics;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.observation.domain.ObservedContact;
import mcbot.attention.observation.domain.ObservedFrame;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/** Associates already-sampled sight history with neutral structured prediction fields. */
public final class ObservationPredictionProjection {
    private ObservationPredictionProjection() {}

    public static final class Snapshot {
        private final PredictionSection section;

        Snapshot(PredictionSection section) {
            this.section = section;
        }

        public PredictionSection structured() {
            return section;
        }
    }

    static final Snapshot NO_HISTORY = new Snapshot(
            new PredictionSection(ForecastAvailability.STATUS_UNAVAILABLE, "no_history", List.of()));
    private static final String IDENTITY_UNLINKED = "identity_unlinked";

    @InfoMethod({MethodTag.VISION, MethodTag.PREDICTION})
    public static Snapshot fromSightHistory(@InfoParam(ParamTag.EVIDENCE) IdleVision idle,
            @InfoParam(ParamTag.SUBJECT) Object binding,
            @InfoParam(ParamTag.SAMPLE_TICK) Long frameTick) {
        return fromSightHistory(idle, binding, frameTick, null);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.PREDICTION})
    public static Snapshot fromSightHistory(@InfoParam(ParamTag.EVIDENCE) IdleVision idle,
            @InfoParam(ParamTag.SUBJECT) Object binding,
            @InfoParam(ParamTag.SAMPLE_TICK) Long frameTick,
            @InfoParam(ParamTag.EVIDENCE) ObservationFactProjection.Snapshot facts) {
        if (idle == null) return NO_HISTORY;
        if (binding == null) {
            return new Snapshot(new PredictionSection(ForecastAvailability.STATUS_UNAVAILABLE, "unbound", List.of()));
        }
        if (frameTick == null) {
            return new Snapshot(new PredictionSection(ForecastAvailability.STATUS_UNAVAILABLE,
                    "missing_request_clock", List.of()));
        }
        List<ObservedFrame> frames = idle.history.snapshot(binding);
        if (frames.isEmpty()) return NO_HISTORY;
        var end = frames.get(frames.size() - 1);
        var subjects = new ArrayList<SubjectForecast>();
        for (var entry : end.getContacts().entrySet()) {
            subjects.add(forecastFor(entry.getKey(), entry.getValue(), frames, frameTick, facts));
        }
        return new Snapshot(new PredictionSection(null, null, List.copyOf(subjects)));
    }

    private static SubjectForecast forecastFor(SubjectKey key, ObservedContact contact, List<ObservedFrame> frames,
            Long frameTick, ObservationFactProjection.Snapshot facts) {
        String type = contact.getType();
        Boolean threat = contact.getThreat();
        if (threat == null) threat = false;
        var availability = MotionForecast.availability(frames, key, type, frameTick, null, null, threat);
        var kinematics = MotionForecast.measuredKinematics(frames, key, type);
        var link = linkIssuedReference(key, facts == null ? List.of() : facts.getRows());
        String reason = availability.getReason();
        if (link.referenceId == null && reason == null) reason = IDENTITY_UNLINKED;
        List<Double> displacement = displacement(availability.getDisplacementWorld());
        var ticks = availability.getSourceClientTicks();
        return new SubjectForecast(link.referenceId, type, link.imageId,
                kinematics == null ? null : kinematics.getMeasuredPositionWorld(),
                kinematics == null ? null : kinematics.getMeasuredVelocityWorldBlocksPerClientTick(),
                availability.getStatus(), reason, availability.getHorizonTicks(),
                ticks == null ? null : List.copyOf(ticks), availability.getSourceWorldTickFrom(),
                availability.getSourceWorldTickTo(), availability.getExpiryWorldTick(),
                availability.getConfidenceBasis(), availability.getVerification(), displacement);
    }

    /**
     * A public reference is only a label. It is copied when this observation issued it for the same
     * dimension and UUID. The frame binding is the generation: history for another binding is not in
     * {@code frames}. Position and species never select a row.
     */
    private static IssuedLink linkIssuedReference(SubjectKey key, List<ObservationFactProjection.Row> rows) {
        ObservationFactProjection.Row matched = null;
        for (var row : rows) {
            if (!sameSubject(key, row.getSubject())) continue;
            if (matched != null) return IssuedLink.none();
            matched = row;
        }
        if (matched == null) return IssuedLink.none();
        String reference = matched.getReferenceId();
        if (reference == null || reference.isBlank()) return new IssuedLink(null, matched.getImageId());
        return new IssuedLink(reference, matched.getImageId());
    }

    private static boolean sameSubject(SubjectKey track, SubjectKey issued) {
        return track != null && issued != null && track.getIdentity() != null
                && track.getIdentity().equals(issued.getIdentity())
                && Objects.equals(track.getDimension(), issued.getDimension());
    }

    private static final class IssuedLink {
        private final String referenceId;
        private final Integer imageId;

        private IssuedLink(String referenceId, Integer imageId) {
            this.referenceId = referenceId;
            this.imageId = imageId;
        }

        private static IssuedLink none() {
            return new IssuedLink(null, null);
        }
    }

    private static List<Double> displacement(Vec3d delta) {
        if (delta == null) return null;
        return List.of(delta.x(), delta.y(), delta.z());
    }
}