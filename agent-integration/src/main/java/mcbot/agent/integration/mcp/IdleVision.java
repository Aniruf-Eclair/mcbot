package mcbot.agent.integration.mcp;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import mcbot.aniruf.perception.survey.domain.PassiveFrame;
import mcbot.aniruf.perception.threat.ThreatObservation;
import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.observation.PassiveVisualAttention;
import mcbot.attention.observation.SightWindow;
import mcbot.attention.observation.domain.ObservedContact;
import mcbot.attention.observation.domain.ObservedFrame;
import mcbot.attention.observation.domain.PassiveVisualFocus;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/** Adapts already observed central contacts to the motion forecast window. */
public final class IdleVision {
    private static final long MAX_WALL_AGE = TimeUnit.MILLISECONDS.toNanos(500);
    final SightWindow history = new SightWindow();
    private final PassiveVisualAttention attention = new PassiveVisualAttention();
    private final List<ObservationRequestVision> inflight = new CopyOnWriteArrayList<>();
    private volatile long receivedAt;
    private volatile boolean liveThreat;

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    List<PassiveVisualFocus> select(@InfoParam({ParamTag.PARTICIPANT, ParamTag.IDENTITY}) UUID speaker) {
        var frames = history.snapshot();
        if (frames.isEmpty() || System.nanoTime() - receivedAt > MAX_WALL_AGE) return List.of();
        return attention.select(frames, speaker);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void presented(@InfoParam(ParamTag.EVIDENCE) PassiveVisualFocus focus) {
        attention.presented(focus);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public void accept(@InfoParam(ParamTag.EVIDENCE) PassiveFrame frame) {
        if (frame == null) {
            history.publish(null);
            liveThreat = false;
            return;
        }
        var contacts = new HashMap<SubjectKey, ObservedContact>();
        for (var row : frame.getContacts()) {
            var ref = row.getEntity();
            var assessment = row.getAssessment();
            var mode = ThreatObservation.fromContact(row);
            Boolean rangedUnknown = assessment == null ? null : assessment.getRangedReachUnknown();
            Double reach = assessment == null ? null : assessment.getMeleeReach();
            Integer risk = assessment == null ? null : assessment.getScore();
            contacts.put(new SubjectKey(ref.dimensionKey(), ref.uuid(), null), new ObservedContact(
                    row.getType(), point(row.getPosition()), ThreatObservation.currentAttack(mode),
                    row.getHostile(), risk, row.getVigilance(), rangedUnknown, reach,
                    mode == null ? null : mode.name()));
        }
        receivedAt = System.nanoTime();
        history.publish(new ObservedFrame(frame.getBinding(), frame.getTick(), frame.getWorldTick(),
                point(frame.getEye()), Map.copyOf(contacts)));
        liveThreat = interruptsOrdinaryCapture(frame);
        if (liveThreat) cancelInflightCaptures();
    }

    /** The capture that is blocked in {@code awaitOrdinaryCapture} for this shared idle view. */
    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void watch(@InfoParam(ParamTag.EVIDENCE) ObservationRequestVision association) {
        if (association == null) return;
        if (!inflight.contains(association)) inflight.add(association);
        if (liveThreat) association.onStructuredFirstUpgrade();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void unwatch(@InfoParam(ParamTag.EVIDENCE) ObservationRequestVision association) {
        if (association != null) inflight.remove(association);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private static boolean interruptsOrdinaryCapture(@InfoParam(ParamTag.EVIDENCE) PassiveFrame frame) {
        if (frame == null || frame.getContacts() == null) return false;
        for (var row : frame.getContacts()) {
            if (row == null) continue;
            var mode = ThreatObservation.fromContact(row);
            if (mode == ThreatObservationMode.CURRENT_CONFIRMED) return true;
            if (mode == ThreatObservationMode.LATE_SERVER_INTENT_RECHECK && Boolean.TRUE.equals(row.getHostile())) {
                return true;
            }
        }
        return false;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    private void cancelInflightCaptures() {
        for (var association : inflight) association.onStructuredFirstUpgrade();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static Vec3d point(@InfoParam(ParamTag.POSITION) VecCoords position) {
        return Vec3d.of(position.x(), position.y(), position.z());
    }
}
